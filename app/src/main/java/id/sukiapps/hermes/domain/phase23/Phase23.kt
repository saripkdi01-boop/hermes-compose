package id.sukiapps.hermes.domain.phase23

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Fase 2/3 (30 Des 2026) — logika murni, unit-testable.
 * Fitur yang butuh provider/server eksternal disediakan sebagai
 * antarmuka + degradasi jujur, bukan klaim palsu.
 */

// ---------- RAG lokal hybrid (keyword BM25-lite + vektor cosine) ----------
data class RagChunk(
    val id: String,
    val source: String,
    val text: String,
    val embedding: FloatArray? = null
)

object RagHybrid {
    fun chunk(source: String, text: String, maxChars: Int = 800): List<RagChunk> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<RagChunk>()
        var i = 0
        var n = 0
        while (i < text.length) {
            val end = minOf(text.length, i + maxChars)
            out += RagChunk("$source#${n++}", source, text.substring(i, end))
            i = end
        }
        return out
    }

    fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
        }
        val den = sqrt(na) * sqrt(nb)
        return if (den == 0.0) 0.0 else dot / den
    }

    /** Skor hybrid: keyword (TF-IDF-lite) + cosine bila embedding ada. */
    fun search(
        chunks: List<RagChunk>,
        query: String,
        queryEmbedding: FloatArray? = null,
        topK: Int = 5
    ): List<Pair<RagChunk, Double>> {
        val terms = query.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }.distinct()
        if (terms.isEmpty() && queryEmbedding == null) return emptyList()
        val df = terms.associateWith { t ->
            chunks.count { it.text.lowercase().contains(t) }.coerceAtLeast(1)
        }
        return chunks.map { c ->
            val lower = c.text.lowercase()
            var kw = 0.0
            for (t in terms) {
                val tf = lower.split(t).size - 1
                if (tf > 0) kw += (1 + ln(tf.toDouble())) *
                    ln(1.0 + chunks.size.toDouble() / df.getValue(t))
            }
            val vec = if (queryEmbedding != null && c.embedding != null)
                cosine(queryEmbedding, c.embedding).coerceAtLeast(0.0) * 3.0 else 0.0
            c to (kw + vec)
        }.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(topK)
    }

    /** Hasil RAG bersitasi chunk sumber. */
    fun citedContext(results: List<Pair<RagChunk, Double>>): String =
        results.mapIndexed { i, (c, _) ->
            "[${i + 1}] (${c.source}) ${c.text.take(600)}"
        }.joinToString("\n")
}

// ---------- Projects/workspace ----------
data class ProjectWorkspace(
    val id: String,
    val name: String,
    val instructions: String = "",
    val conversationIds: Set<Long> = emptySet(),
    val fileNames: Set<String> = emptySet()
) {
    fun withConversation(convId: Long) =
        copy(conversationIds = conversationIds + convId)
    fun systemBlock(): String =
        if (instructions.isBlank()) "" else
            "[Proyek: $name]\n$instructions"
}

// ---------- Branching percakapan ----------
data class BranchNode(
    val messageId: Long,
    val parentId: Long?,
    val branchId: String
)

object ConversationBranching {
    /** Jalur aktif dari akar ke [leafId] mengikuti parent. */
    fun pathTo(nodes: List<BranchNode>, leafId: Long): List<BranchNode> {
        val byId = nodes.associateBy { it.messageId }
        val path = ArrayList<BranchNode>()
        var cur = byId[leafId]
        val seen = HashSet<Long>()
        while (cur != null && seen.add(cur.messageId)) {
            path += cur
            cur = cur.parentId?.let { byId[it] }
        }
        return path.reversed()
    }

    /** Cabang baru dari pesan mana pun; jalur utama tidak berubah. */
    fun fork(nodes: List<BranchNode>, fromMessageId: Long, newBranchId: String):
        List<BranchNode> = nodes + BranchNode(
            messageId = (nodes.maxOfOrNull { it.messageId } ?: 0L) + 1,
            parentId = fromMessageId,
            branchId = newBranchId
        )
}

// ---------- Canvas/artifacts berversi ----------
data class ArtifactDoc(
    val id: String,
    val title: String,
    val kind: String, // dokumen|kode|html
    val versions: List<String> = emptyList()
) {
    val current: String get() = versions.lastOrNull().orEmpty()
    fun edit(newContent: String): ArtifactDoc =
        copy(versions = (versions + newContent).takeLast(20))
    fun revert(versionIndex: Int): ArtifactDoc =
        if (versionIndex in versions.indices)
            copy(versions = versions + versions[versionIndex]) else this
}

// ---------- Scheduled task (validasi; eksekusi WorkManager) ----------
data class ScheduledTaskSpec(
    val prompt: String,
    val intervalMinutes: Long,
    val requiresNetwork: Boolean = true,
    /** AI hanya dipanggil di latar bila user menyetujui eksplisit per jadwal. */
    val aiApproved: Boolean = false
) {
    /** Anti-runaway: tugas terjadwal tidak boleh membuat jadwal baru. */
    fun validate(): String? = when {
        prompt.isBlank() -> "Prompt kosong."
        prompt.length > 2_000 -> "Prompt terlalu panjang."
        intervalMinutes < 15 -> "Interval minimum 15 menit (batas WorkManager)."
        prompt.lowercase().contains("buat jadwal") ||
            prompt.lowercase().contains("jadwalkan tugas") ->
            "Tugas terjadwal tidak boleh membuat jadwal baru."
        else -> null
    }
}

// ---------- File/image generation: antarmuka + status jujur ----------
sealed interface GenerationResult {
    data class Done(val path: String) : GenerationResult
    data class Unsupported(val reason: String) : GenerationResult
}

interface MediaGenerator {
    val supported: Boolean
    suspend fun generateImage(prompt: String): GenerationResult
    suspend fun generateFile(kind: String, prompt: String): GenerationResult
}

/** Default jujur: provider saat ini belum tentu mendukung. */
object UnsupportedMediaGenerator : MediaGenerator {
    override val supported: Boolean = false
    override suspend fun generateImage(prompt: String): GenerationResult =
        GenerationResult.Unsupported(
            "Provider saat ini tidak menyediakan endpoint gambar yang terverifikasi."
        )
    override suspend fun generateFile(kind: String, prompt: String): GenerationResult =
        GenerationResult.Unsupported(
            "Pembuatan file $kind belum didukung provider; gunakan export MD/JSON/TXT."
        )
}

// ---------- Deep research ----------
data class ResearchSource(val title: String, val url: String, val snippet: String)

data class DeepResearchPlan(
    val question: String,
    val queries: List<String>,
    val maxSources: Int = 12,
    val maxTokens: Int = 16_000
) {
    fun validate(): String? = when {
        question.isBlank() -> "Pertanyaan kosong."
        queries.isEmpty() -> "Tidak ada query."
        queries.size > 8 -> "Maksimal 8 query per riset."
        maxSources !in 1..30 -> "maxSources di luar batas."
        else -> null
    }

    companion object {
        fun fromQuestion(question: String): DeepResearchPlan {
            val q = question.trim()
            return DeepResearchPlan(
                question = q,
                queries = listOf(q, "$q fakta terbaru", "$q sumber resmi")
                    .distinct().take(8)
            )
        }
    }
}

object ResearchReport {
    /** Laporan bersitasi bernomor; tanpa sumber = jujur kosong. */
    fun build(question: String, findings: String, sources: List<ResearchSource>): String {
        if (sources.isEmpty()) {
            return "# Riset: $question\n\nTidak ada sumber yang berhasil " +
                "diambil — kesimpulan tidak dibuat tanpa bukti."
        }
        return buildString {
            append("# Riset: $question\n\n")
            append(findings.trim()).append("\n\n## Sumber\n")
            sources.forEachIndexed { i, s ->
                append("${i + 1}. ${s.title} — ${s.url}\n")
            }
        }
    }
}

// ---------- Subagent read-only terbatas ----------
class SubagentBudget(
    val maxConcurrent: Int = 3,
    val maxTokensPerAgent: Int = 8_000
) {
    private var active = 0
    @Synchronized fun tryStart(readOnly: Boolean): Boolean {
        if (!readOnly) return false
        if (active >= maxConcurrent) return false
        active++
        return true
    }
    @Synchronized fun finish() { if (active > 0) active-- }
    @Synchronized fun activeCount(): Int = active
}

// ---------- Voice STT + barge-in (state machine) ----------
enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }

class VoiceSession {
    var state: VoiceState = VoiceState.IDLE
        private set
    fun startListening() { state = VoiceState.LISTENING }
    fun onFinalTranscript() { state = VoiceState.THINKING }
    fun onReplyReady() { state = VoiceState.SPEAKING }
    /** Barge-in: user bicara saat TTS → berhenti, kembali mendengar. */
    fun onBargeIn(): Boolean =
        if (state == VoiceState.SPEAKING) {
            state = VoiceState.LISTENING; true
        } else false
    fun stop() { state = VoiceState.IDLE }
}

// ---------- Sandbox workspace guard ----------
object SandboxGuard {
    /** Path harus di dalam workspace; traversal ditolak. */
    fun isInsideWorkspace(workspace: String, requested: String): Boolean {
        val ws = java.io.File(workspace).canonicalPath
        val target = java.io.File(requested).canonicalPath
        return target == ws || target.startsWith(ws + java.io.File.separator)
    }

    private val BLOCKED = listOf(
        "rm -rf /", "mkfs", "dd if=", ":(){", "chmod -R 777 /",
        "curl", "wget"
    )

    /** Allowlist kasar perintah sandbox; sisanya butuh izin user. */
    fun commandAllowed(command: String): Boolean {
        val c = command.trim().lowercase()
        if (BLOCKED.any { c.contains(it) }) return false
        val first = c.split(Regex("\\s+")).firstOrNull().orEmpty()
        return first in setOf(
            "ls", "cat", "echo", "pwd", "grep", "head", "tail", "wc", "date"
        )
    }
}

// ---------- Observability trace ekspor ----------
data class TraceEvent(
    val at: Long,
    val kind: String,
    val detail: String,
    val durationMs: Long = 0,
    val ok: Boolean = true
)

object TraceExport {
    fun toJson(events: List<TraceEvent>): String = buildString {
        append("{\"events\":[")
        events.forEachIndexed { i, e ->
            if (i > 0) append(",")
            append("{\"at\":${e.at},\"kind\":\"${esc(e.kind)}\",")
            append("\"detail\":\"${esc(e.detail.take(300))}\",")
            append("\"durationMs\":${e.durationMs},\"ok\":${e.ok}}")
        }
        append("]}")
    }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n")
}

// ---------- Subagent executor terbatas (read-only, budget) ----------
data class SubagentTask(val id: String, val prompt: String, val readOnly: Boolean = true)
data class SubagentResult(val id: String, val ok: Boolean, val output: String)

/**
 * Executor subagent: maks [SubagentBudget.maxConcurrent] konkuren,
 * hanya tugas read-only, output dipotong budget token kasar
 * (4 char/token), timeout per tugas. Runner disuntik pemanggil
 * (mis. chat provider / web_fetch) — executor tidak punya akses
 * tulis apa pun sendiri.
 */
class SubagentExecutor(
    private val budget: SubagentBudget = SubagentBudget(),
    private val timeoutMs: Long = 60_000,
    private val runner: suspend (SubagentTask) -> String
) {
    suspend fun runAll(tasks: List<SubagentTask>): List<SubagentResult> =
        coroutineScope {
            tasks.take(12).map { task ->
                async {
                    if (!task.readOnly) {
                        return@async SubagentResult(task.id, false,
                            "Ditolak: subagent hanya read-only.")
                    }
                    if (!budget.tryStart(readOnly = true)) {
                        return@async SubagentResult(task.id, false,
                            "Ditolak: budget subagent penuh " +
                                "(maks ${budget.maxConcurrent} konkuren).")
                    }
                    try {
                        val out = withTimeoutOrNull(timeoutMs) {
                            runner(task)
                        } ?: return@async SubagentResult(task.id, false,
                            "Timeout ${timeoutMs}ms.")
                        val cap = budget.maxTokensPerAgent * 4
                        SubagentResult(task.id, true,
                            if (out.length > cap) out.take(cap) + "\n[terpotong budget]"
                            else out)
                    } catch (e: Exception) {
                        SubagentResult(task.id, false,
                            "Gagal: ${e.message?.take(160)}")
                    } finally {
                        budget.finish()
                    }
                }
            }.map { it.await() }
        }
}

// ---------- Info launching: changelog, privasi, checklist Play ----------
object LaunchInfo {
    const val VERSION_NAME = "15.2"
    const val VERSION_CODE = 54
    val CHANGELOG = listOf(
        "15.2 — Jembatan Zoro auto-respon real-time (SSE + layanan latar), polling hanya cadangan",
        "15.1 — Jembatan Zoro via Termux: antrean pesan lokal, status jujur",
        "15.0 — MCP form panggil tool umum (write lewat PermissionGate)",
        "15.0 — RAG embedding BYOK Voyage/Cloudflare untuk ranking " +
            "(TF-IDF lokal tetap default offline)",
        "15.0 — Gambar Cloudflare FLUX satu ketuk BYOK",
        "15.0 — Subagent executor read-only maks 3 + budget",
        "15.0 — Jadwal boleh memanggil AI hanya dengan persetujuan " +
            "eksplisit per jadwal",
        "15.0 — Onboarding Jerouter/KeyVault/SearXNG, ikon adaptif, " +
            "splash, changelog + privasi dalam app",
        "14.28 — Bubble padat adaptif, Agent Hub, SearXNG lokal, OCR"
    )
    val PRIVACY_DRAFT = listOf(
        "Data chat, memory, skill, dan dokumen RAG disimpan lokal di HP.",
        "API key disimpan terenkripsi Android Keystore (KeyVault); " +
            "tidak ditanam di APK, tidak dikirim ke developer.",
        "Prompt dikirim hanya ke provider pilihan user (default Jerouter) " +
            "dan tool yang user aktifkan (SearXNG lokal, MCP allowlist).",
        "Tidak ada iklan/analytics pihak ketiga di build ini.",
        "Backup aplikasi dimatikan (allowBackup=false); ekspor manual " +
            "oleh user, api_key dikecualikan dari backup.",
        "Izin: Internet, mikrofon (suara, saat dipakai), notifikasi, " +
            "Termux RUN_COMMAND (aksi manual berizin)."
    )
    val PLAY_CHECKLIST = listOf(
        "Target SDK 36 (syarat Play sejak 31 Agu 2026) — SUDAH",
        "AAB release ditandatangani keystore resmi (di VM, bukan CI) — BELUM",
        "Kebijakan privasi URL publik — DRAF dalam app, URL BELUM",
        "Formulir Data safety sesuai PRIVACY_DRAFT — BELUM diisi",
        "Ikon 512px + feature graphic + screenshot HP/tablet — BELUM",
        "Deskripsi ID/EN + kategori + rating konten (IARC) — BELUM",
        "Uji fisik Vivo Y27s + perangkat lemah — BELUM",
        "Catatan rilis hanya bila semua fase penuh (keputusan Suki)"
    )
}
