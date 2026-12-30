package id.sukiapps.hermes.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * v11 TIER 1 — DAO untuk tabel F1 (tools_local, tools_draft) dan
 * F2 (pending_actions, approval_trust).
 */
@Dao
interface ToolDao {

    // ---- tools_local (mirror katalog server) ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTools(tools: List<ToolLocalEntity>)

    @Query("SELECT * FROM tools_local ORDER BY name ASC")
    fun toolsLocal(): Flow<List<ToolLocalEntity>>

    @Query("SELECT * FROM tools_local ORDER BY name ASC")
    suspend fun toolsLocalOnce(): List<ToolLocalEntity>

    @Query("SELECT * FROM tools_local WHERE name = :name LIMIT 1")
    suspend fun toolByName(name: String): ToolLocalEntity?

    @Query("DELETE FROM tools_local WHERE name = :name")
    suspend fun deleteTool(name: String)

    @Query("DELETE FROM tools_local")
    suspend fun clearTools()

    // ---- tools_draft (draft tool yang ditolak) ----

    @Insert
    suspend fun insertDraft(d: ToolDraftEntity): Long

    @Query("SELECT * FROM tools_draft ORDER BY created_at DESC")
    fun drafts(): Flow<List<ToolDraftEntity>>

    @Query("UPDATE tools_draft SET status = :status WHERE id = :id")
    suspend fun setDraftStatus(id: Long, status: String)

    @Query("DELETE FROM tools_draft WHERE id = :id")
    suspend fun deleteDraft(id: Long)

    // ---- pending_actions (antrean persetujuan) ----

    @Insert
    suspend fun insertPending(a: PendingActionEntity): Long

    @Query("SELECT * FROM pending_actions ORDER BY created_at DESC")
    fun pendingActions(): Flow<List<PendingActionEntity>>

    @Query("SELECT * FROM pending_actions WHERE status = 'pending' ORDER BY created_at ASC")
    fun pendingOnly(): Flow<List<PendingActionEntity>>

    @Query("SELECT * FROM pending_actions WHERE status = 'pending' ORDER BY created_at ASC")
    suspend fun pendingOnlyOnce(): List<PendingActionEntity>

    @Query("SELECT * FROM pending_actions WHERE id = :id LIMIT 1")
    suspend fun pendingById(id: Long): PendingActionEntity?

    @Query("UPDATE pending_actions SET status = :status, decided_at = :decidedAt WHERE id = :id")
    suspend fun setPendingStatus(id: Long, status: String, decidedAt: Long)

    // ---- approval_trust ("Izin 1 jam") ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrust(t: ApprovalTrustEntity)

    @Query("SELECT * FROM approval_trust WHERE category = :category LIMIT 1")
    suspend fun trustFor(category: String): ApprovalTrustEntity?

    @Query("DELETE FROM approval_trust WHERE category = :category")
    suspend fun clearTrust(category: String)

    @Query("DELETE FROM approval_trust WHERE trust_until < :now")
    suspend fun pruneExpiredTrust(now: Long)
}
