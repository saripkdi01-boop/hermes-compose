package id.sukiapps.hermes.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.remote.RssFetcher
import id.sukiapps.hermes.domain.kabar.KabarEngine
import id.sukiapps.hermes.domain.kabar.KabarItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Status sinkron Kabar yang jujur untuk UI. */
data class KabarSyncState(
    val lastSyncAt: Long = 0L,
    val status: String = "Cache lokal",
    val message: String = "Belum sinkron pada sesi ini.",
    val sourcesOk: List<String> = emptyList(),
    val sourcesFailed: List<String> = emptyList()
)

/**
 * Repository Kabar v7.3.
 *
 * Sinkronisasi NYATA = ambil data terbaru dari RSS/API publik
 * internasional, gabung + deduplikasi ke cache Room, offline tetap
 * baca cache. Ini BUKAN sinkron akun/cloud — batas itu disebut di UI.
 * Cache tidak pernah dihapus sebelum fetch berhasil.
 */
@Singleton
class FeedRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: AppDao,
    private val rss: RssFetcher
) {
    private val prefs = context.getSharedPreferences(
        "hermes_kabar_sync", Context.MODE_PRIVATE
    )

    private val _syncState = MutableStateFlow(
        KabarSyncState(
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC, 0L),
            status = if (prefs.getLong(KEY_LAST_SYNC, 0L) > 0L) {
                "Cache lokal"
            } else {
                "Belum sinkron"
            },
            message = "Sinkron sumber publik + cache lokal (bukan akun/cloud)."
        )
    )
    val syncState: StateFlow<KabarSyncState> = _syncState.asStateFlow()

    fun items(): Flow<List<FeedItemEntity>> = dao.feedItems()

    fun topicScores(): Flow<Map<String, Int>> =
        dao.topicScores().map { list -> list.associate { it.topic to it.score } }

    /**
     * Refresh bila cache basi (>3 jam) atau [force].
     * @return Result jumlah item hasil gabungan (0 bila memakai cache).
     */
    suspend fun refresh(force: Boolean = false): Result<Int> {
        val lastSync = prefs.getLong(KEY_LAST_SYNC, 0L)
        if (!force && !KabarEngine.isStale(lastSync)) {
            _syncState.value = _syncState.value.copy(
                lastSyncAt = lastSync,
                status = "Cache lokal",
                message = "Cache masih segar. Sinkron sumber publik + cache lokal (bukan akun/cloud)."
            )
            return Result.success(0)
        }
        _syncState.value = _syncState.value.copy(
            status = "Sinkron online…",
            message = "Mengambil kabar terbaru dari sumber publik…"
        )
        return try {
            val fetched = rss.fetchAllWithStatus()
            if (fetched.items.isEmpty()) {
                val hasCache = dao.feedItemsOnce().isNotEmpty()
                _syncState.value = KabarSyncState(
                    lastSyncAt = lastSync,
                    status = if (hasCache) "Offline · cache lokal" else "Gagal sinkron",
                    message = "Semua sumber gagal/tidak memberi item relevan" +
                        if (hasCache) "; menampilkan cache terakhir." else ". Coba lagi saat online.",
                    sourcesOk = fetched.sourcesOk,
                    sourcesFailed = fetched.sourcesFailed
                )
                return Result.failure(
                    Exception("Sumber kabar tidak terjangkau; cache lokal tetap dipakai.")
                )
            }
            val existing = dao.feedItemsOnce().map { it.toKabarItem() }
            val fresh = fetched.items.map { it.toKabarItem() }
            val merged = KabarEngine.merge(existing, fresh)
            val mergedEntities = merged.map { it.toEntity() }
            dao.upsertFeedItems(mergedEntities)
            val keepIds = mergedEntities.map { it.id }.toSet()
            val staleIds = existing.map { it.id }.filter { it !in keepIds }
            if (staleIds.isNotEmpty()) dao.deleteFeedItems(staleIds)

            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_SYNC, now).apply()
            _syncState.value = KabarSyncState(
                lastSyncAt = now,
                status = "Online · tersinkron",
                message = "${mergedEntities.size} kabar dari " +
                    "${fetched.sourcesOk.size} sumber" +
                    if (fetched.sourcesFailed.isEmpty()) "."
                    else "; gagal: ${fetched.sourcesFailed.joinToString(", ")}.",
                sourcesOk = fetched.sourcesOk,
                sourcesFailed = fetched.sourcesFailed
            )
            Result.success(mergedEntities.size)
        } catch (e: Exception) {
            val hasCache = runCatching { dao.feedItemsOnce().isNotEmpty() }
                .getOrDefault(false)
            _syncState.value = KabarSyncState(
                lastSyncAt = lastSync,
                status = if (hasCache) "Offline · cache lokal" else "Gagal sinkron",
                message = (e.message ?: "Jaringan gagal") +
                    if (hasCache) " — cache terakhir tetap ditampilkan." else ""
            )
            Result.failure(e)
        }
    }

    /** 👍 (+1) / 👎 (-1) pada sebuah kategori/topik. */
    suspend fun signal(topic: String, delta: Int) {
        val t = topic.trim()
        if (t.isEmpty() || (delta != 1 && delta != -1)) return
        try {
            dao.insertSignal(FeedSignalEntity(topic = t, signal = delta))
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    private fun FeedItemEntity.toKabarItem(): KabarItem = KabarItem(
        id = id, source = source, title = title, body = body, url = url,
        category = topic.ifBlank { KabarEngine.classify(title, body, source) },
        createdAt = createdAt,
        relevance = KabarEngine.relevance(title, body, source)
    )

    private fun KabarItem.toEntity(): FeedItemEntity = FeedItemEntity(
        id = id, source = source, title = title, body = body, url = url,
        topic = category, createdAt = createdAt
    )

    companion object {
        private const val KEY_LAST_SYNC = "last_sync_at"
    }
}
