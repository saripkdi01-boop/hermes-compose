package id.sukiapps.hermes.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * v11 TIER 1 — F1 Tool Synthesis Engine.
 *
 * Tiga tabel baru (+ satu tabel trust untuk F2), dibuat via MIGRATION_7_8.
 * Data user tidak pernah di-drop: semua CREATE TABLE, tanpa ALTER destruktif.
 */

/**
 * Mirror katalog tool server (~/hermes-tools/tools.md) untuk tab Apps offline.
 * name = nama_tool (unik, dari tools.md). Diisi ulang tiap syncToolsFromServer().
 */
@Entity(tableName = "tools_local")
data class ToolLocalEntity(
    @PrimaryKey
    val name: String,
    val description: String = "",
    val path: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Draft script tool yang DITOLAK user di antrean persetujuan.
 * Disimpan agar bisa diminta lagi nanti — tidak hilang.
 * status: "draft" | "queued".
 * payloadJson: {"desc": "...", "code": "..."}.
 */
@Entity(tableName = "tools_draft")
data class ToolDraftEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    val status: String = "draft",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * v11 TIER 1 — F2 Approval Queue (human-in-the-loop).
 * type: "TOOL_CREATE" | "TOOL_RUN" | "TERMUX" | "TELEGRAM" | "GITHUB" | "FILE_JIWA".
 * status: "pending" | "allowed" | "denied".
 * payloadJson selalu memuat "title" dan "detail" + field spesifik tipe.
 */
@Entity(tableName = "pending_actions")
data class PendingActionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val type: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    val status: String = "pending",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "decided_at")
    val decidedAt: Long? = null
)

/**
 * v11 TIER 1 — F2 "Izin 1 jam" per kategori.
 * Tabel terpisah (bukan kolom di approvals) karena trust bersifat
 * per-kategori, bukan per-baris-riwayat. Paling minimal: satu CREATE TABLE.
 * category: "termux" | "telegram" | "github" | "file_jiwa" | "tool".
 */
@Entity(tableName = "approval_trust")
data class ApprovalTrustEntity(
    @PrimaryKey
    val category: String,
    @ColumnInfo(name = "trust_until")
    val trustUntil: Long
)
