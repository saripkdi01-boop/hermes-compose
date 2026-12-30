package id.sukiapps.hermes.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.connectors.UpinConnector
import id.sukiapps.hermes.domain.ApprovalGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Satu entri katalog dari GET /api/tools (isi tools.md server). */
@Serializable
data class ToolCatalogItem(
    val name: String = "",
    val description: String = "",
    val path: String = ""
)

/** Hasil POST /api/tools/run. */
@Serializable
data class ToolRunResult(
    val stdout: String = "",
    val stderr: String = "",
    val exit_code: Int = -1,
    val duration_ms: Long = 0L
)

/**
 * v11 TIER 1 — F1 Tool Synthesis Engine (sisi Android / repository layer).
 *
 * Alur:
 * 1. LLM cek GET /api/tools dulu (syncToolsFromServer).
 * 2. Tool tidak ada → LLM tulis blok <tool_baru> → parseToolBaruBlock
 *    menangkap → TIDAK langsung kirim → queueToolCreate (pending_actions,
 *    tipe TOOL_CREATE) → notifikasi ke user.
 * 3. Disetujui → publishTool (POST /api/tools/) → "Tool siap. Jalankan?"
 * 4. Ditolak → simpan draft ke tools_draft (bisa diminta lagi).
 * 5. Eksekusi → executeTool (POST /api/tools/run) — selalu lewat
 *    ApprovalGate (kategori "tool").
 */
@Singleton
class ToolRepository @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val prefs: AppPrefs,
    private val toolDao: ToolDao,
    private val gate: ApprovalGate
) {
    private val json = Json { ignoreUnknownKeys = true }

    // Client khusus loopback (pola sama seperti UpinConnector: JANGAN lewat proxy sistem).
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS) // server timeout tool = 120s
        .proxy(Proxy.NO_PROXY)
        .build()
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private fun base(): String =
        prefs.upinUrl.trim().trimEnd('/').ifBlank { UpinConnector.DEFAULT_URL }

    private fun secret(): String =
        KeyVault.getSecret(ctx, UpinConnector.SECRET_KEY).orEmpty().trim()

    private fun authed(url: String, method: String, body: String? = null): Request {
        val b = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${secret()}")
        if (body != null) b.method(method, body.toRequestBody(mediaType))
        else if (method == "POST") b.post("".toRequestBody(mediaType))
        else b.get()
        return b.build()
    }

    /**
     * GET /api/tools → simpan ke tools_local (mirror untuk tab Apps offline).
     * @return jumlah tool tersinkron.
     */
    suspend fun syncToolsFromServer(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authed("${base()}/api/tools", "GET")
            val payload = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("Server menolak (HTTP ${resp.code}).")
                resp.body?.string().orEmpty()
            }
            val items = json.decodeFromString<List<ToolCatalogItem>>(payload)
                .filter { it.name.matches(Regex("^[a-z0-9_-]+$")) }
            toolDao.upsertTools(
                items.map {
                    ToolLocalEntity(
                        name = it.name,
                        description = it.description,
                        path = it.path
                    )
                }
            )
            items.size
        }
    }

    /**
     * Tangkap blok <tool_baru nama="..." deskripsi="...">kode</tool_baru>
     * dari teks jawaban LLM. Validasi nama ketat (cegah injection).
     * @return Triple(nama, deskripsi, kode) atau null bila tidak ada / tidak valid.
     */
    fun parseToolBaruBlock(text: String): Triple<String, String, String>? {
        val rx = Regex(
            """<tool_baru\s+nama="([^"]+)"\s+deskripsi="([^"]+)"\s*>(.*?)</tool_baru>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val m = rx.find(text) ?: return null
        val name = m.groupValues[1].trim()
        val desc = m.groupValues[2].trim()
        val code = m.groupValues[3].trim()
        if (!name.matches(Regex("^[a-z0-9_-]+$"))) return null
        if (desc.isEmpty() || code.isEmpty()) return null
        if (code.length > 50_000) return null // batas wajar satu script
        return Triple(name, desc, code)
    }

    /**
     * Antrekan pembuatan tool: TIDAK langsung POST — insert ke pending_actions
     * (tipe TOOL_CREATE) agar user melihat & mengizinkan dulu (F2).
     * @return id pending_actions.
     */
    suspend fun queueToolCreate(name: String, desc: String, code: String): Long {
        val payload = buildMapPayload(
            "title" to "Buat tool '$name'",
            "detail" to desc,
            "name" to name,
            "desc" to desc,
            "code" to code
        )
        return toolDao.insertPending(
            PendingActionEntity(type = "TOOL_CREATE", payloadJson = payload)
        )
    }

    /**
     * POST /api/tools/ — HANYA dipanggil setelah pending_actions TOOL_CREATE
     * disetujui user (via ApprovalScreen → decide). Endpoint ini tidak
     * diekspos tanpa approval.
     */
    suspend fun publishTool(name: String, desc: String, code: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("script", code)
                    putJsonObject("meta") {
                        put("name", name)
                        put("description", desc)
                    }
                }.toString()
                val req = authed("${base()}/api/tools/", "POST", body)
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("Gagal menyimpan tool (HTTP ${resp.code}).")
                }
                // Refresh mirror lokal setelah publish.
                syncToolsFromServer()
                Unit
            }
        }

    /**
     * Eksekusi tool: POST /api/tools/run — SELALU lewat ApprovalGate
     * (kategori "tool") sebelum request dikirim.
     */
    suspend fun executeTool(name: String, args: List<String>): Result<ToolRunResult> {
        if (!name.matches(Regex("^[a-z0-9_-]+$"))) {
            return Result.failure(Exception("Nama tool tidak valid."))
        }
        val allowed = gate.requireApproval(
            category = "tool",
            title = "Jalankan tool '$name'",
            detail = "argumen: ${args.joinToString(" ").take(200)}",
            payloadJson = buildMapPayload(
                "title" to "Jalankan tool '$name'",
                "detail" to "argumen: ${args.joinToString(" ")}",
                "name" to name,
                "args" to args.joinToString("\u0001")
            )
        )
        if (!allowed) return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("name", name)
                    putJsonArray("args") { args.forEach { add(it) } }
                }.toString()
                val req = authed("${base()}/api/tools/run", "POST", body)
                val payload = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("Tool gagal (HTTP ${resp.code}).")
                    resp.body?.string().orEmpty()
                }
                val r = json.decodeFromString<ToolRunResult>(payload)
                // Batasi output yang disimpan/ditampilkan (server sudah batasi 100KB).
                r.copy(stdout = r.stdout.take(100_000), stderr = r.stderr.take(20_000))
            }
        }
    }

    /** Simpan draft tool yang ditolak (bisa diminta lagi nanti). */
    suspend fun saveDraft(name: String, desc: String, code: String): Long =
        toolDao.insertDraft(
            ToolDraftEntity(
                name = name,
                payloadJson = buildMapPayload("desc" to desc, "code" to code),
                status = "draft"
            )
        )

    private fun buildMapPayload(vararg kv: Pair<String, String>): String {
        val escaped = kv.joinToString(",") { (k, v) ->
            "\"$k\":\"${v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")}\""
        }
        return "{$escaped}"
    }
}
