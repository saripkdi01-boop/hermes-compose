package id.sukiapps.hermes.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * v10 — Entitas fitur baru (tabel dibuat di MIGRATION_5_7):
 * goals (Sasaran), feed_items + feed_signals (Kabar), ideas (Ide),
 * artifacts (Apps), agent_activity + approvals + reminders + identity_meta
 * (Layar Agen). Semua jujur: tidak ada backend server — data lokal Room.
 */

/** Sasaran: target yang dilacak user (tab Sasaran). */
@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val note: String = "",
    @ColumnInfo(name = "group_name")
    val group: String = "Lainnya",
    val done: Boolean = false,
    @ColumnInfo(name = "sort")
    val sort: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Kabar: cache item RSS (offline-first, refresh 24 jam). */
@Entity(tableName = "feed_items")
data class FeedItemEntity(
    @PrimaryKey
    val id: String, // link artikel (stabil)
    val source: String,
    val title: String,
    val body: String,
    val url: String,
    @ColumnInfo(name = "image_url")
    val imageUrl: String? = null,
    val topic: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Kabar: sinyal suka/tidak-suka per topik (untuk re-rank). */
@Entity(tableName = "feed_signals")
data class FeedSignalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val topic: String,
    val signal: Int, // +1 suka, -1 tidak suka
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Ide: daftar ide user / hasil generate AI (tab Ide). */
@Entity(tableName = "ideas")
data class IdeaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val body: String,
    val source: String = "", // "manual" | "ai"
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Apps: file artefak & media (tab Apps). */
@Entity(tableName = "artifacts")
data class ArtifactEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: String, // "artefak" | "media"
    val path: String, // path file di penyimpanan app
    val size: Long = 0L,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Layar Agen — aktivitas: jejak aksi agen (kirim pesan, tulis memory,
 * konektor, ganti model). status: "running" | "done" | "error".
 */
@Entity(tableName = "agent_activity")
data class AgentActivityEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val snippet: String = "",
    val status: String = "done",
    val icon: String = "default",
    @ColumnInfo(name = "ref_id")
    val refId: Long? = null, // id percakapan terkait (bila ada)
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Layar Agen — riwayat persetujuan PermissionGate. */
@Entity(tableName = "approvals")
data class ApprovalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val connector: String, // "Termux" | "GitHub" | "Telegram" | ...
    val action: String,
    val detail: String = "",
    val status: String = "allowed", // allowed | denied | pending
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Layar Agen — pengingat. kind: "sekali" | "harian". */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val kind: String = "sekali",
    val date: String = "", // "yyyy-MM-dd"
    val time: String = "", // "HH:mm"
    val done: Int = 0,
    val source: String = "manual", // manual | todo | chat
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/** Layar Agen — tanggal edit terakhir file jiwa (soul/memory/agents/todo). */
@Entity(tableName = "identity_meta")
data class IdentityMetaEntity(
    @PrimaryKey
    val file: String, // "soul.md" | "memory.md" | ...
    @ColumnInfo(name = "edited_at")
    val editedAt: Long = System.currentTimeMillis()
)
