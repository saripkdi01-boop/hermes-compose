package id.sukiapps.hermes.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Database Room — file "hermes_chat.db".
 *
 * version 7 (naik dari 5) dengan MIGRATION_5_7 eksplisit.
 *
 * MENGAPA ADA MIGRATION (menyimpang dari asumsi "skema persis"):
 * Skema SQL legacy memang identik secara teks, TETAPI Room memvalidasi
 * TableInfo logis saat open. Legacy memakai
 *   `id INTEGER PRIMARY KEY AUTOINCREMENT`  (tanpa NOT NULL eksplisit)
 * dan PRAGMA table_info melaporkannya sebagai notnull=0, sementara Room
 * mengekspektasikan notNull=true untuk PK non-null. Tanpa migration,
 * user yang upgrade dari v8.0 berisiko crash "Room cannot verify the
 * data integrity" tepat saat aplikasi dibuka.
 *
 * Migration(4,5) me-recreate kedua tabel dengan DDL kanonis Room
 * (PK `NOT NULL` eksplisit) dan menyalin seluruh data — deterministik
 * dan tanpa kehilangan data, apa pun perilaku validasi Room.
 *
 * v10: version 7 dengan MIGRATION_5_7 — dua ALTER TABLE ADD COLUMN
 * (replyToId, replyToExcerpt — balas-konteks ala WhatsApp) di messages,
 * lalu CREATE TABLE untuk 9 tabel fitur baru (goals, feed_items,
 * feed_signals, ideas, artifacts, agent_activity, approvals, reminders,
 * identity_meta). Kolom baru nullable murni; data lama utuh.
 * (v10 tidak pernah dirilis sebagai version 6, jadi lompat 5→7 aman.)
 */
@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        GoalEntity::class,
        FeedItemEntity::class,
        FeedSignalEntity::class,
        IdeaEntity::class,
        ArtifactEntity::class,
        AgentActivityEntity::class,
        ApprovalEntity::class,
        ReminderEntity::class,
        IdentityMetaEntity::class,
        // v11 TIER 1 — F1 Tool Synthesis + F2 Approval Queue.
        ToolLocalEntity::class,
        ToolDraftEntity::class,
        PendingActionEntity::class,
        ApprovalTrustEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class HermesDatabase : RoomDatabase() {
    abstract fun dao(): HermesDao
    abstract fun appDao(): AppDao
    abstract fun toolDao(): ToolDao

    companion object {
        const val DB_NAME = "hermes_chat.db"

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Index harus di-drop dulu sebelum tabel di-swap.
                db.execSQL("DROP INDEX IF EXISTS idx_messages_conv")

                db.execSQL(
                    "CREATE TABLE conversations_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL, " +
                        "updated_at INTEGER NOT NULL, " +
                        "pinned INTEGER NOT NULL DEFAULT 0, " +
                        "archived INTEGER NOT NULL DEFAULT 0, " +
                        "persona TEXT)"
                )
                db.execSQL(
                    "INSERT INTO conversations_new " +
                        "(id, title, created_at, updated_at, pinned, archived, persona) " +
                        "SELECT id, title, created_at, updated_at, pinned, archived, persona " +
                        "FROM conversations"
                )
                db.execSQL("DROP TABLE conversations")
                db.execSQL("ALTER TABLE conversations_new RENAME TO conversations")

                db.execSQL(
                    "CREATE TABLE messages_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "conv_id INTEGER NOT NULL, " +
                        "role TEXT NOT NULL, " +
                        "content TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL, " +
                        "attachment_path TEXT)"
                )
                db.execSQL(
                    "INSERT INTO messages_new " +
                        "(id, conv_id, role, content, created_at, attachment_path) " +
                        "SELECT id, conv_id, role, content, created_at, attachment_path " +
                        "FROM messages"
                )
                db.execSQL("DROP TABLE messages")
                db.execSQL("ALTER TABLE messages_new RENAME TO messages")

                db.execSQL("CREATE INDEX idx_messages_conv ON messages(conv_id, id)")
            }
        }

        /**
         * v10 — balas-konteks (2 kolom nullable di messages) + 9 tabel
         * fitur baru. ALTER sederhana + CREATE TABLE; data lama utuh.
         */
        val MIGRATION_5_7 = object : Migration(5, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToId INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToExcerpt TEXT")

                db.execSQL(
                    "CREATE TABLE goals (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        "group_name TEXT NOT NULL, " +
                        "done INTEGER NOT NULL, " +
                        "sort INTEGER NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE feed_items (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "url TEXT NOT NULL, " +
                        "image_url TEXT, " +
                        "topic TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE feed_signals (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "topic TEXT NOT NULL, " +
                        "signal INTEGER NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE ideas (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "source TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE artifacts (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "path TEXT NOT NULL, " +
                        "size INTEGER NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE agent_activity (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "snippet TEXT NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "icon TEXT NOT NULL, " +
                        "ref_id INTEGER, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE approvals (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "connector TEXT NOT NULL, " +
                        "action TEXT NOT NULL, " +
                        "detail TEXT NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE reminders (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "kind TEXT NOT NULL, " +
                        "date TEXT NOT NULL, " +
                        "time TEXT NOT NULL, " +
                        "done INTEGER NOT NULL, " +
                        "source TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE identity_meta (" +
                        "file TEXT NOT NULL PRIMARY KEY, " +
                        "edited_at INTEGER NOT NULL)"
                )
            }
        }

        /**
         * v11 TIER 1 — F1 Tool Synthesis + F2 Approval Queue.
         * 4 tabel baru via CREATE TABLE murni; data lama utuh, tanpa drop.
         */
        /** v8: reaksi emoji + label diteruskan di messages. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN reaction TEXT")
                db.execSQL(
                    "ALTER TABLE messages ADD COLUMN forwarded_from TEXT"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE tools_local (" +
                        "name TEXT NOT NULL PRIMARY KEY, " +
                        "description TEXT NOT NULL DEFAULT '', " +
                        "path TEXT NOT NULL DEFAULT '', " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE tools_draft (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "payload_json TEXT NOT NULL, " +
                        "status TEXT NOT NULL DEFAULT 'draft', " +
                        "created_at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE pending_actions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "payload_json TEXT NOT NULL, " +
                        "status TEXT NOT NULL DEFAULT 'pending', " +
                        "created_at INTEGER NOT NULL, " +
                        "decided_at INTEGER)"
                )
                db.execSQL(
                    "CREATE TABLE approval_trust (" +
                        "category TEXT NOT NULL PRIMARY KEY, " +
                        "trust_until INTEGER NOT NULL)"
                )
            }
        }
    }
}
