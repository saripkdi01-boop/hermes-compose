package id.sukiapps.hermes.data.connectors

import android.util.Base64
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.domain.ApprovalGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import id.sukiapps.hermes.domain.tools.GitHubText
import id.sukiapps.hermes.domain.tools.GitHubUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Info satu workflow run GitHub Actions. */
data class GhRun(
    val name: String,
    val status: String,
    val conclusion: String?,
    val url: String
)

/**
 * Konektor GitHub. Baca (repo/readme/tree/file/runs) boleh dipanggil
 * tool chat read-only; tulis/push/trigger tetap manual + PermissionGate.
 * Auth: PAT user terenkripsi KeyVault "github_pat"; repo publik bisa
 * dibaca tanpa token. Token tidak pernah masuk result/error/log.
 */
@Singleton
class GitHubConnector @Inject constructor(
    // v11 TIER 1 F2 — gate notifikasi sentral; PermissionGate dialog tetap
    // sebagai lapisan kedua untuk aksi foreground.
    private val approvalGate: ApprovalGate
) {

    /** Helper: ApprovalGate v11 sebelum PermissionGate dialog. */
    private suspend fun v11approve(title: String, detail: String): Boolean =
        approvalGate.requireApproval(
            "github",
            title,
            detail,
            "{\"title\":\"${title.replace("\"", "'")}\",\"detail\":\"${detail.take(200).replace("\"", "'")}\"}"
        )
    // Client sendiri TANPA AuthInterceptor (interceptor itu untuk Jerouter).
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private fun authed(url: String, pat: String): Request.Builder {
        val b = Request.Builder().url(url)
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .addHeader("User-Agent", "HermesApp")
        if (pat.isNotBlank()) b.addHeader("Authorization", "Bearer $pat")
        return b
    }

    /** Tes koneksi: list repo milik user (butuh scope `repo`). */
    suspend fun listRepos(pat: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authed(
                    "https://api.github.com/user/repos?per_page=100&sort=updated",
                    pat
                ).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception(mapError(resp.code))
                    val body = resp.body?.string() ?: "[]"
                    json.decodeFromString<List<GhRepo>>(body).map { it.full_name }
                }
            }
        }

    /**
     * Trigger workflow_dispatch (butuh scope `workflow`). Mentah — hanya
     * dipanggil via [triggerDispatchGated].
     * @param workflowFile nama file workflow, mis. "build.yml".
     */
    private suspend fun triggerDispatch(
        pat: String,
        owner: String,
        repo: String,
        workflowFile: String,
        ref: String = "main"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url =
                "https://api.github.com/repos/$owner/$repo/actions/workflows/$workflowFile/dispatches"
            val body = "{\"ref\":\"$ref\"}".toRequestBody(mediaType)
            val req = authed(url, pat).post(body).build()
            client.newCall(req).execute().use { resp ->
                // Sukses = 204 No Content.
                if (resp.code != 204) throw Exception(mapError(resp.code))
            }
        }
    }

    /** Chokepoint publik: trigger workflow — ApprovalGate v11 dulu, lalu PermissionGate (MEDIUM). */
    suspend fun triggerDispatchGated(
        gate: PermissionGate,
        pat: String,
        owner: String,
        repo: String,
        workflowFile: String,
        ref: String = "main"
    ): Result<Unit> {
        val detail = "Jalankan workflow $workflowFile ($ref) di $owner/$repo"
        if (!v11approve("Trigger workflow GitHub", detail)) {
            return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        }
        val ok = gate.request("GitHub", detail, DangerLevel.MEDIUM)
        if (!ok) return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        return triggerDispatch(pat, owner, repo, workflowFile, ref)
    }

    /**
     * SHA file di repo via Contents API. null bila file belum ada (404) —
     * artinya operasi berikutnya = create, bukan update.
     */
    suspend fun getFileSha(
        pat: String,
        owner: String,
        repo: String,
        path: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.github.com/repos/$owner/$repo/contents/$path"
            val req = authed(url, pat).build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.code == 404 -> null
                    !resp.isSuccessful -> throw Exception(mapError(resp.code))
                    else -> json.decodeFromString<GhContent>(
                        resp.body?.string() ?: "{}"
                    ).sha.ifBlank { null }
                }
            }
        }
    }

    /**
     * Buat/update file via Contents API. Mentah — hanya dipanggil via
     * [putContentsGated]/[pushFilesGated]. Butuh scope `repo`.
     */
    private suspend fun putContents(
        pat: String,
        owner: String,
        repo: String,
        path: String,
        content: String,
        message: String,
        branch: String = "main"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sha = getFileSha(pat, owner, repo, path).getOrThrow()
            val url = "https://api.github.com/repos/$owner/$repo/contents/$path"
            val body = buildJsonObject {
                put("message", message)
                put(
                    "content",
                    Base64.encodeToString(
                        content.toByteArray(Charsets.UTF_8),
                        Base64.NO_WRAP
                    )
                )
                if (sha != null) put("sha", sha)
                put("branch", branch)
            }.toString().toRequestBody(mediaType)
            val req = authed(url, pat).put(body).build()
            client.newCall(req).execute().use { resp ->
                // Sukses = 200 (update) / 201 (create).
                if (resp.code != 200 && resp.code != 201) {
                    throw Exception(mapError(resp.code))
                }
            }
        }
    }

    /** Chokepoint publik: tulis 1 file — ApprovalGate v11 dulu, lalu PermissionGate (MEDIUM). */
    suspend fun putContentsGated(
        gate: PermissionGate,
        pat: String,
        owner: String,
        repo: String,
        path: String,
        content: String,
        message: String,
        branch: String = "main"
    ): Result<Unit> {
        val detail = "Tulis file GitHub\nRepo: $owner/$repo\nBranch: $branch\nPath: $path\n" +
            "Pesan commit: $message\nIsi: ${content.length} karakter\n---\n" +
            content.take(1200) + if (content.length > 1200) "\n…[pratinjau dipotong]" else ""
        if (!v11approve("Tulis file GitHub", detail)) {
            return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        }
        val ok = gate.request("GitHub", detail, DangerLevel.HIGH)
        if (!ok) return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        return putContents(pat, owner, repo, path, content, message, branch)
    }

    /**
     * Chokepoint publik: push N file sekaligus — SATU popup untuk semuanya
     * (bukan N popup). Dipakai layar "Minta Fitur".
     */
    suspend fun pushFilesGated(
        gate: PermissionGate,
        pat: String,
        owner: String,
        repo: String,
        files: List<Pair<String, String>>,
        message: String
    ): Result<Int> {
        val listing = files.joinToString("\n") { (p, _) -> "• $p" }
        val detail = "Push ${files.size} file ke $owner/$repo@main:\n$listing\n\n$message"
        if (!v11approve("Push file GitHub", detail)) {
            return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        }
        val ok = gate.request("GitHub", detail, DangerLevel.MEDIUM)
        if (!ok) return Result.failure(Exception("Ditolak — dicatat di Riwayat Izin."))
        var n = 0
        for ((path, content) in files) {
            putContents(pat, owner, repo, path, content, message).getOrThrow()
            n++
        }
        return Result.success(n)
    }

    /** 5 workflow run terakhir sebuah repo. */
    suspend fun latestRuns(
        pat: String,
        owner: String,
        repo: String
    ): Result<List<GhRun>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.github.com/repos/$owner/$repo/actions/runs?per_page=5"
            val req = authed(url, pat).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception(mapError(resp.code))
                val body = resp.body?.string() ?: "{}"
                json.decodeFromString<GhRunsResponse>(body).workflow_runs
                    .map { GhRun(it.name, it.status, it.conclusion, it.html_url) }
            }
        }
    }


    // ---------- READ-ONLY untuk tool chat (v7.2) ----------
    private fun getText(pat: String, url: String, accept: String? = null, maxBytes: Int = 1_048_576): String {
        val b = authed(url, pat)
        if (accept != null) b.header("Accept", accept)
        client.newCall(b.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception(mapReadError(resp.code, pat.isNotBlank()))
            val body = resp.body ?: throw Exception("Respons GitHub kosong.")
            val bytes = body.byteStream().use { input ->
                val buf = ByteArray(maxBytes); var off = 0
                while (off < maxBytes) {
                    val n = input.read(buf, off, maxBytes - off)
                    if (n < 0) break; off += n
                }
                buf.copyOf(off)
            }
            if (bytes.any { it == 0.toByte() }) throw Exception("File biner tidak bisa dibaca sebagai teks.")
            return GitHubText.sanitize(String(bytes, Charsets.UTF_8), pat)
        }
    }

    private fun obj(pat: String, url: String): JsonObject =
        json.parseToJsonElement(getText(pat, url)) as? JsonObject
            ?: throw Exception("Respons GitHub tidak dikenali.")

    private fun JsonObject.str(k: String): String =
        (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun requireRepo(owner: String, repo: String) {
        require(GitHubUrl.isValidOwnerRepo(owner, repo)) { "Owner/repo GitHub tidak valid." }
    }

    suspend fun readRepos(pat: String, owner: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 50)
            val url = if (owner.isBlank()) {
                if (pat.isBlank()) throw Exception("Token GitHub belum terhubung. Hubungkan di Pengaturan → Konektor, atau sebut owner publik.")
                "https://api.github.com/user/repos?per_page=$n&sort=updated"
            } else {
                require(GitHubUrl.isValidOwnerRepo(owner, "x")) { "Owner GitHub tidak valid." }
                "https://api.github.com/users/${GitHubUrl.enc(owner)}/repos?per_page=$n&sort=updated"
            }
            val arr = json.parseToJsonElement(getText(pat, url)) as? JsonArray
                ?: throw Exception("Respons GitHub tidak dikenali.")
            if (arr.isEmpty()) "Tidak ada repo ditemukan."
            else arr.take(n).joinToString("\n") { el ->
                val o = el as? JsonObject
                "- ${o?.str("full_name")} (${if (o?.str("private") == "true") "privat" else "publik"}, " +
                    "${(o?.str("language") ?: "").ifBlank { "-" }}) ${o?.str("description")}".trim()
            }
        } }

    suspend fun readRepo(pat: String, owner: String, repo: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            requireRepo(owner, repo)
            val o = obj(pat, "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}")
            listOf(
                "Repo: ${o.str("full_name")}", "URL: ${o.str("html_url")}",
                "Deskripsi: ${o.str("description").ifBlank { "-" }}",
                "Visibilitas: ${if (o.str("private") == "true") "privat" else "publik"}",
                "Bahasa utama: ${o.str("language").ifBlank { "-" }}",
                "Branch default: ${o.str("default_branch")}",
                "Stars: ${o.str("stargazers_count")} · Forks: ${o.str("forks_count")} · Issues terbuka: ${o.str("open_issues_count")}",
                "Update terakhir: ${o.str("updated_at")}"
            ).joinToString("\n")
        } }

    suspend fun readReadme(pat: String, owner: String, repo: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            requireRepo(owner, repo)
            val text = getText(pat, "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}/readme",
                accept = "application/vnd.github.raw+json", maxBytes = 262_144)
            "[README $owner/$repo]\n" + GitHubText.cap(text)
        } }

    suspend fun readTree(pat: String, owner: String, repo: String, path: String, ref: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            requireRepo(owner, repo)
            if (path.isNotBlank()) require(GitHubText.validPath(path)) { "Path GitHub tidak valid." }
            val base = "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}/contents" +
                if (path.isBlank()) "" else "/" + GitHubUrl.encodePath(path)
            val url = base + if (ref.isNotBlank()) "?ref=${GitHubUrl.enc(ref)}" else ""
            val el = json.parseToJsonElement(getText(pat, url))
            val arr = el as? JsonArray ?: return@runCatching "Path itu file, bukan folder. Pakai github_file untuk membacanya."
            val n = limit.coerceIn(1, 200)
            val lines = arr.take(n).map { item ->
                val o = item as? JsonObject
                val type = o?.str("type").orEmpty()
                "- ${if (type == "dir") "📁" else "📄"} ${o?.str("path")} (${o?.str("size")} byte)"
            }
            "Isi ${path.ifBlank { "root" }} $owner/$repo (${arr.size} item" +
                (if (arr.size > n) ", ditampilkan $n" else "") + "):\n" + lines.joinToString("\n")
        } }

    suspend fun readFile(pat: String, owner: String, repo: String, path: String, ref: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            requireRepo(owner, repo)
            require(GitHubText.validPath(path)) { "Path file GitHub tidak valid." }
            val url = "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}/contents/" +
                GitHubUrl.encodePath(path) + if (ref.isNotBlank()) "?ref=${GitHubUrl.enc(ref)}" else ""
            val text = getText(pat, url, accept = "application/vnd.github.raw+json", maxBytes = 262_144)
            "[File $owner/$repo/$path]\n" + GitHubText.cap(text)
        } }

    suspend fun readRuns(pat: String, owner: String, repo: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            requireRepo(owner, repo)
            val n = limit.coerceIn(1, 20)
            val o = obj(pat, "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}/actions/runs?per_page=$n")
            val runs = o["workflow_runs"] as? JsonArray ?: JsonArray(emptyList())
            if (runs.isEmpty()) "Belum ada workflow run di $owner/$repo."
            else runs.joinToString("\n") { el ->
                val r = el as? JsonObject
                "- ${r?.str("name")}: ${r?.str("status")}/${(r?.str("conclusion") ?: "").ifBlank { "-" }} ${r?.str("html_url")}"
            }
        } }

    private fun mapReadError(code: Int, hasToken: Boolean): String = when (code) {
        401 -> "Token GitHub salah/kedaluwarsa. Perbarui di Pengaturan → Konektor."
        403 -> "GitHub menolak (403): rate limit atau scope token kurang."
        404 -> if (hasToken) "Repo/file tidak ditemukan atau token tidak punya akses (404)."
               else "Repo/file tidak ditemukan, privat, atau butuh token. Hubungkan GitHub di Pengaturan → Konektor (404)."
        else -> "GitHub menolak (HTTP $code)."
    }


    // Payload murni untuk tes.
    fun issuePayload(title: String, body: String): String = buildJsonObject {
        put("title", title); if (body.isNotBlank()) put("body", body)
    }.toString()
    fun prPayload(title: String, body: String, head: String, base: String): String = buildJsonObject {
        put("title", title); if (body.isNotBlank()) put("body", body)
        put("head", head); put("base", base)
    }.toString()
    fun branchPayload(branch: String, sha: String): String = buildJsonObject {
        put("ref", "refs/heads/$branch"); put("sha", sha)
    }.toString()

    private suspend fun postJson(pat: String, url: String, payload: String): String =
        withContext(Dispatchers.IO) {
            val req = authed(url, pat).post(payload.toRequestBody(mediaType)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw Exception(mapReadError(resp.code, pat.isNotBlank()))
                GitHubText.sanitize(body, pat)
            }
        }

    suspend fun createBranchGated(gate: PermissionGate, pat: String, owner: String, repo: String,
        branch: String, fromRef: String): Result<String> {
        requireRepo(owner, repo)
        require(branch.isNotBlank() && !branch.contains("..") && !branch.startsWith("/")) { "Nama branch tidak valid." }
        val detail = "Buat branch GitHub\nRepo: $owner/$repo\nBranch baru: $branch\nDari: ${fromRef.ifBlank { "branch default" }}"
        if (!gate.request("GitHub", detail, DangerLevel.HIGH))
            return Result.failure(Exception("Ditolak user — dicatat di Riwayat Izin."))
        return runCatching {
            val ref = fromRef.ifBlank {
                obj(pat, "https://api.github.com/repos/$owner/$repo").str("default_branch").ifBlank { "main" }
            }
            val refObj = obj(pat, "https://api.github.com/repos/$owner/$repo/git/ref/heads/${GitHubUrl.encodePath(ref)}")
            val sha = (refObj["object"] as? JsonObject)?.str("sha").orEmpty()
            require(sha.isNotBlank()) { "SHA branch asal tidak ditemukan." }
            postJson(pat, "https://api.github.com/repos/$owner/$repo/git/refs", branchPayload(branch, sha))
            "Branch $branch dibuat di $owner/$repo dari $ref."
        }
    }

    suspend fun createIssueGated(gate: PermissionGate, pat: String, owner: String, repo: String,
        title: String, body: String): Result<String> {
        requireRepo(owner, repo); require(title.isNotBlank()) { "Judul issue wajib." }
        val detail = "Buat issue GitHub\nRepo: $owner/$repo\nJudul: $title\n---\n${body.take(1200)}"
        if (!gate.request("GitHub", detail, DangerLevel.HIGH))
            return Result.failure(Exception("Ditolak user — dicatat di Riwayat Izin."))
        return runCatching {
            val out = postJson(pat, "https://api.github.com/repos/$owner/$repo/issues", issuePayload(title, body))
            val o = json.parseToJsonElement(out) as? JsonObject
            "Issue dibuat: #${o?.str("number")} ${o?.str("html_url")}"
        }
    }

    suspend fun createPrGated(gate: PermissionGate, pat: String, owner: String, repo: String,
        title: String, body: String, head: String, base: String): Result<String> {
        requireRepo(owner, repo)
        require(title.isNotBlank() && head.isNotBlank() && base.isNotBlank()) { "Judul/head/base PR wajib." }
        val detail = "Buat pull request GitHub (tanpa merge)\nRepo: $owner/$repo\n$head → $base\nJudul: $title\n---\n${body.take(1200)}"
        if (!gate.request("GitHub", detail, DangerLevel.HIGH))
            return Result.failure(Exception("Ditolak user — dicatat di Riwayat Izin."))
        return runCatching {
            val out = postJson(pat, "https://api.github.com/repos/$owner/$repo/pulls", prPayload(title, body, head, base))
            val o = json.parseToJsonElement(out) as? JsonObject
            "PR dibuat: #${o?.str("number")} ${o?.str("html_url")}"
        }
    }

    private fun mapError(code: Int): String = when (code) {
        401 -> "PAT salah/kedaluwarsa (401)."
        403 -> "Scope PAT kurang (403). Butuh repo + workflow."
        404 -> "Repo/workflow tidak ditemukan (404)."
        422 -> "Validasi GitHub gagal (422) — cek path file."
        else -> "GitHub menolak (HTTP $code)."
    }

    @Serializable
    private data class GhContent(val sha: String = "")

    @Serializable
    private data class GhRepo(val full_name: String = "")

    @Serializable
    private data class GhRunsResponse(val workflow_runs: List<GhRunDto> = emptyList())

    @Serializable
    private data class GhRunDto(
        val name: String = "",
        val status: String = "",
        val conclusion: String? = null,
        val html_url: String = ""
    )
}
