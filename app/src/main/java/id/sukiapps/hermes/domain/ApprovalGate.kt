package id.sukiapps.hermes.domain

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.local.ApprovalTrustEntity
import id.sukiapps.hermes.data.local.PendingActionEntity
import id.sukiapps.hermes.data.local.ToolDao
import id.sukiapps.hermes.util.ApprovalNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ApprovalGate — chokepoint sentral v11 untuk semua aksi sensitif agen.
 *
 * Kategori: termux | telegram | github | file_jiwa | tool
 *
 * Alur:
 * 1. Cek trust_until per kategori → kalau masih berlaku, auto-approve + catat riwayat.
 * 2. Kalau tidak, insert pending_actions (status=pending) + kirim notifikasi HIGH.
 * 3. Suspend sampai user putuskan via UI (ApprovalScreen) → decide().
 *    Timeout 30 menit → otomatis tolak (jangan gantung selamanya).
 *
 * Berbasis notifikasi sehingga bekerja dari background worker,
 * berbeda dengan PermissionGate dialog yang butuh foreground activity.
 */
@Singleton
class ApprovalGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val toolDao: ToolDao,
    private val notifier: ApprovalNotifier
) {
    private val mutex = Mutex()
    private val waiters = mutableMapOf<Long, CompletableDeferred<Boolean>>()

    companion object {
        const val TRUST_ONE_HOUR_MS = 3_600_000L
        const val DECISION_TIMEOUT_MS = 30 * 60 * 1000L // 30 menit

        val CATEGORIES = listOf("termux", "telegram", "github", "file_jiwa", "tool")
    }

    /**
     * Minta persetujuan user. Return true = diizinkan, false = ditolak/timeout.
     */
    suspend fun requireApproval(
        category: String,
        title: String,
        detail: String,
        payloadJson: String
    ): Boolean {
        // 1. Cek trust
        val trust = toolDao.trustFor(category)
        val now = System.currentTimeMillis()
        if (trust != null && trust.trustUntil > now) {
            // Auto-approve tapi tetap catat ke riwayat
            toolDao.insertPending(
                PendingActionEntity(
                    type = category.uppercase(),
                    payloadJson = payloadJson,
                    status = "allowed",
                    createdAt = now,
                    decidedAt = now
                )
            )
            return true
        }
        // Bersihkan trust kedaluwarsa
        toolDao.pruneExpiredTrust(now)

        // 2. Insert pending + notifikasi
        val actionId = toolDao.insertPending(
            PendingActionEntity(
                type = category.uppercase(),
                payloadJson = payloadJson,
                status = "pending",
                createdAt = now,
                decidedAt = null
            )
        )
        notifier.notifyPending(actionId, category, title, detail)

        // 3. Tunggu keputusan
        val deferred = CompletableDeferred<Boolean>()
        mutex.withLock { waiters[actionId] = deferred }
        return try {
            withTimeout(DECISION_TIMEOUT_MS) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            // Timeout → tolak otomatis
            toolDao.setPendingStatus(actionId, "denied", System.currentTimeMillis())
            notifier.cancel(actionId)
            false
        } finally {
            mutex.withLock { waiters.remove(actionId) }
        }
    }

    /**
     * Dipanggil dari UI saat user tekan Izin/Tolak.
     */
    suspend fun decide(actionId: Long, allowed: Boolean) {
        val now = System.currentTimeMillis()
        toolDao.setPendingStatus(
            actionId,
            if (allowed) "allowed" else "denied",
            now
        )
        notifier.cancel(actionId)
        mutex.withLock {
            waiters[actionId]?.complete(allowed)
        }
    }

    /**
     * "Izin 1 jam" — auto-approve kategori ini selama 1 jam ke depan.
     */
    suspend fun trustForOneHour(category: String) {
        toolDao.upsertTrust(
            ApprovalTrustEntity(
                category = category,
                trustUntil = System.currentTimeMillis() + TRUST_ONE_HOUR_MS
            )
        )
    }

    fun revokeTrust(category: String) {
        // Dijalankan via coroutine scope pemanggil; DAO suspend — bungkus di repo/VM.
    }

    suspend fun revokeTrustSuspend(category: String) {
        toolDao.clearTrust(category)
    }

    suspend fun getTrustRemainingMs(category: String): Long {
        val trust = toolDao.trustFor(category) ?: return 0L
        val remaining = trust.trustUntil - System.currentTimeMillis()
        return if (remaining > 0) remaining else 0L
    }
}
