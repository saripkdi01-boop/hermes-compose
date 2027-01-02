package id.sukiapps.hermes.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Hasil agregat sinyal per topik (untuk re-rank Kabar). */
data class TopicScore(
    val topic: String,
    val score: Int
)

/**
 * v10 — DAO untuk tabel fitur baru. HermesDao tidak diubah
 * (kontrak percakapan/pesan lama tetap utuh).
 */
@Dao
interface AppDao {

    // ---- goals (Sasaran) ----

    @Query("SELECT * FROM goals ORDER BY `sort` ASC, created_at DESC")
    fun goals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY `sort` ASC, created_at DESC")
    suspend fun goalsOnce(): List<GoalEntity>

    @Insert
    suspend fun insertGoal(g: GoalEntity): Long

    @Update
    suspend fun updateGoal(g: GoalEntity)

    @Query("UPDATE goals SET done = :done WHERE id = :id")
    suspend fun setGoalDone(id: Long, done: Boolean)

    @Query("UPDATE goals SET group_name = :group WHERE id = :id")
    suspend fun moveGoal(id: Long, group: String)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun deleteGoal(id: Long)

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun goalById(id: Long): GoalEntity?

    // ---- feed_items + feed_signals (Kabar) ----

    @Query("SELECT * FROM feed_items ORDER BY created_at DESC")
    fun feedItems(): Flow<List<FeedItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedItems(items: List<FeedItemEntity>)

    @Query("DELETE FROM feed_items")
    suspend fun clearFeedItems()

    @Query("SELECT MAX(created_at) FROM feed_items")
    suspend fun feedNewestAt(): Long?

    @Query("SELECT * FROM feed_items ORDER BY created_at DESC")
    suspend fun feedItemsOnce(): List<FeedItemEntity>

    @Query("DELETE FROM feed_items WHERE id IN (:ids)")
    suspend fun deleteFeedItems(ids: List<String>)

    @Insert
    suspend fun insertSignal(s: FeedSignalEntity)

    @Query("SELECT topic, SUM(signal) AS score FROM feed_signals GROUP BY topic")
    fun topicScores(): Flow<List<TopicScore>>

    // ---- ideas (Ide) ----

    @Query("SELECT * FROM ideas ORDER BY created_at DESC")
    fun ideas(): Flow<List<IdeaEntity>>

    @Insert
    suspend fun insertIdea(i: IdeaEntity): Long

    @Query("DELETE FROM ideas WHERE id = :id")
    suspend fun deleteIdea(id: Long)

    // ---- artifacts (Apps) ----

    @Query(
        "SELECT * FROM artifacts " +
            "WHERE (:type IS NULL OR type = :type) " +
            "ORDER BY created_at DESC"
    )
    fun artifacts(type: String?): Flow<List<ArtifactEntity>>

    @Insert
    suspend fun insertArtifact(a: ArtifactEntity): Long

    @Query("SELECT * FROM artifacts WHERE id = :id")
    suspend fun artifactById(id: Long): ArtifactEntity?

    @Query("SELECT * FROM artifacts WHERE path = :path LIMIT 1")
    suspend fun artifactByPath(path: String): ArtifactEntity?

    @Query("SELECT * FROM artifacts")
    suspend fun allArtifactsOnce(): List<ArtifactEntity>

    @Query("DELETE FROM artifacts WHERE id = :id")
    suspend fun deleteArtifact(id: Long)

    // ---- agent_activity (Layar Agen) ----

    @Query("SELECT * FROM agent_activity ORDER BY created_at DESC LIMIT :limit")
    fun recentActivity(limit: Int): Flow<List<AgentActivityEntity>>

    @Query("SELECT * FROM agent_activity ORDER BY created_at DESC LIMIT 1")
    suspend fun latestActivity(): AgentActivityEntity?

    @Insert
    suspend fun insertActivity(a: AgentActivityEntity): Long

    @Query("DELETE FROM agent_activity WHERE created_at < :before")
    suspend fun pruneActivity(before: Long)

    // ---- approvals (Layar Agen) ----

    @Query("SELECT * FROM approvals ORDER BY created_at DESC")
    fun approvals(): Flow<List<ApprovalEntity>>

    @Insert
    suspend fun insertApproval(a: ApprovalEntity): Long

    // ---- reminders (Layar Agen) ----

    @Query("SELECT * FROM reminders ORDER BY date ASC, time ASC")
    fun reminders(): Flow<List<ReminderEntity>>

    @Insert
    suspend fun insertReminder(r: ReminderEntity): Long

    @Update
    suspend fun updateReminder(r: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    @Query("SELECT * FROM reminders WHERE done = 0")
    suspend fun pendingReminders(): List<ReminderEntity>

    @Query(
        "SELECT COUNT(*) FROM reminders " +
            "WHERE title = :title AND date = :date AND time = :time"
    )
    suspend fun reminderExists(title: String, date: String, time: String): Int

    // ---- identity_meta (Layar Agen) ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIdentityMeta(m: IdentityMetaEntity)

    @Query("SELECT * FROM identity_meta WHERE file = :file")
    suspend fun identityMeta(file: String): IdentityMetaEntity?

    // ---- kuota AI harian (Layar Agen → Sistem) ----

    @Query("SELECT COUNT(*) FROM messages WHERE created_at >= :since")
    suspend fun messageCountSince(since: Long): Int

    @Query("SELECT content FROM messages WHERE created_at >= :since")
    suspend fun messageContentsSince(since: Long): List<String>
}
