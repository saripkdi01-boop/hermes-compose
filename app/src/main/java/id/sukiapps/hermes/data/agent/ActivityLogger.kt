package id.sukiapps.hermes.data.agent

import id.sukiapps.hermes.data.local.AgentActivityEntity
import id.sukiapps.hermes.data.local.AppDao
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Helper TUNGGAL pencatatan aktivitas agen (tab ① Aktivitas di
 * Layar Agen). Dipanggil dari: ChatRepository.addMessage (kirim/balas
 * pesan), MemoryWriter (tulis memory), TodoSync/goals write, aksi konektor
 * (GitHub/Telegram/Terminal), dan ganti model (SettingsViewModel).
 *
 * Prune otomatis: entri >30 hari dihapus setiap kali log() dipanggil.
 * Semua I/O di Dispatchers.IO oleh pemanggil (ViewModel/Repository).
 */
@Singleton
class ActivityLogger @Inject constructor(
    private val dao: AppDao
) {
    companion object {
        const val STATUS_RUNNING = "running"
        const val STATUS_DONE = "done"
        const val STATUS_ERROR = "error"

        private const val PRUNE_AFTER_MS = 30L * 24 * 60 * 60 * 1000
    }

    suspend fun log(
        title: String,
        snippet: String = "",
        status: String = STATUS_DONE,
        icon: String = "default",
        refId: Long? = null
    ): Long {
        prune()
        return dao.insertActivity(
            AgentActivityEntity(
                title = title,
                snippet = snippet,
                status = status,
                icon = icon,
                refId = refId,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    fun recent(limit: Int = 50): Flow<List<AgentActivityEntity>> =
        dao.recentActivity(limit)

    suspend fun latest(): AgentActivityEntity? = dao.latestActivity()

    private suspend fun prune() {
        try {
            dao.pruneActivity(System.currentTimeMillis() - PRUNE_AFTER_MS)
        } catch (e: Exception) {
            // Prune best-effort — jangan gagalkan pencatatan.
        }
    }
}
