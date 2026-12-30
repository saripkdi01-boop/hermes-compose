package id.sukiapps.hermes.data.local

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Repository riwayat persetujuan (tab ② Persetujuan di Layar Agen).
 * Ditulis SETIAP PermissionGate.request selesai — lihat PermissionGate
 * (hook non-breaking via callback opsional) dan call site di
 * ChatViewModel/connector.
 *
 * status: "allowed" (Diizinkan) | "denied" (Ditolak) | "pending" (Menunggu).
 */
@Singleton
class ApprovalRepository @Inject constructor(
    private val dao: AppDao
) {
    fun approvals(): Flow<List<ApprovalEntity>> = dao.approvals()

    suspend fun record(
        connector: String,
        action: String,
        detail: String = "",
        status: String = "allowed"
    ) {
        try {
            dao.insertApproval(
                ApprovalEntity(
                    connector = connector,
                    action = action,
                    detail = detail.take(300),
                    status = status,
                    createdAt = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            // Best-effort — jangan gagalkan alur izin.
        }
    }
}
