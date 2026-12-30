package id.sukiapps.hermes.data.connectors

import id.sukiapps.hermes.domain.tools.GiantFile
import id.sukiapps.hermes.domain.tools.GitHubText
import id.sukiapps.hermes.domain.tools.GitHubUrl
import id.sukiapps.hermes.domain.tools.RepoHost
import id.sukiapps.hermes.domain.tools.RepoUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Eksplorasi repo publik lintas host + baca file raksasa streaming.
 * Privat hanya bila token host tersedia di KeyVault. Hasil dibatasi,
 * sumber URL selalu disertakan pemanggil.
 */
@Singleton
class RepoExploreConnector @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true).build()
    private val json = Json { ignoreUnknownKeys = true }

    private fun auth(req: Request.Builder, host: RepoHost, token: String) {
        if (token.isBlank()) return
        when (host) {
            RepoHost.GITLAB -> req.addHeader("PRIVATE-TOKEN", token)
            else -> req.addHeader("Authorization", "Bearer $token")
        }
    }

    private fun get(host: RepoHost, token: String, url: String, maxBytes: Int = 524_288): String {
        val b = Request.Builder().url(url).header("User-Agent", "HermesApp")
            .header("Accept", "application/json,text/plain,text/markdown,*/*;q=0.5")
        auth(b, host, token)
        client.newCall(b.build()).execute().use { resp ->
            if (!WebFetchConnector.isPublicHttpUrl(resp.request.url.toString()))
                throw Exception("Redirect ke host privat ditolak.")
            if (!resp.isSuccessful) throw Exception(mapError(host, resp.code, token.isNotBlank()))
            val body = resp.body ?: throw Exception("Respons kosong.")
            val (bytes, truncated) = WebFetchConnector.readCapped(body.byteStream(), maxBytes)
            if (bytes.any { it == 0.toByte() }) throw Exception("Isi biner, bukan teks.")
            val text = GitHubText.sanitize(String(bytes, Charsets.UTF_8), token)
            return text + if (truncated) "\n…[dipotong aman pada ${maxBytes / 1024}KB]" else ""
        }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject?.s(k: String): String = this?.str(k).orEmpty()
    private fun arr(text: String, key: String? = null): JsonArray {
        val el = json.parseToJsonElement(text)
        return when {
            el is JsonArray -> el
            el is JsonObject && key != null -> el[key] as? JsonArray ?: JsonArray(emptyList())
            el is JsonObject -> el["values"] as? JsonArray ?: el["data"] as? JsonArray ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
    }

    suspend fun search(host: RepoHost, token: String, query: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 30); val q = RepoUrl.enc(query)
            val url = when (host) {
                RepoHost.GITHUB -> "https://api.github.com/search/repositories?q=$q&per_page=$n"
                RepoHost.GITLAB -> "https://gitlab.com/api/v4/projects?search=$q&per_page=$n&order_by=last_activity_at"
                RepoHost.BITBUCKET -> "https://api.bitbucket.org/2.0/repositories?q=" +
                    RepoUrl.enc("name~\"$query\"") + "&pagelen=$n&sort=-updated_on"
                RepoHost.CODEBERG -> "https://codeberg.org/api/v1/repos/search?q=$q&limit=$n"
            }
            val items = arr(get(host, token, url), if (host == RepoHost.GITHUB) "items" else "data")
            if (items.isEmpty()) "Tidak ada repo ditemukan di $host untuk \"$query\"."
            else items.take(n).joinToString("\n") { el ->
                val o = el as? JsonObject
                val full = o.s("full_name").ifBlank { o.s("path_with_namespace") }
                    .ifBlank { o.s("full_name") }
                val web = o.s("html_url").ifBlank { o.s("web_url") }
                    .ifBlank { (o?.get("links") as? JsonObject)?.let { l ->
                        ((l["html"] as? JsonObject)?.str("href")).orEmpty() } }
                "- $full ${o.s("description")}\n  $web"
            }
        } }

    suspend fun info(host: RepoHost, token: String, owner: String, repo: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val u = RepoUrl(host, owner, repo)
            val text = get(host, token, u.fetchUrl())
            val o = json.parseToJsonElement(text) as? JsonObject
                ?: return@runCatching GitHubText.cap(text, 8000)
            listOf(
                "Repo: ${o.str("full_name").ifBlank { o.str("path_with_namespace") }.ifBlank { u.projectPath }}",
                "URL: ${u.webUrl()}",
                "Deskripsi: ${o.str("description").ifBlank { "-" }}",
                "Branch default: ${o.str("default_branch").ifBlank { o.str("mainbranch").ifBlank { "-" } }}",
                "Bahasa: ${o.str("language").ifBlank { "-" }}",
                "Update: ${o.str("updated_at").ifBlank { o.str("last_activity_at") }.ifBlank { o.str("updated_on") }}"
            ).joinToString("\n")
        } }

    suspend fun readme(host: RepoHost, token: String, owner: String, repo: String, ref: String): Result<String> =
        file(host, token, owner, repo, "README.md", ref)

    suspend fun tree(host: RepoHost, token: String, owner: String, repo: String, path: String, ref: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val u = RepoUrl(host, owner, repo, "tree", ref, path)
            val text = get(host, token, u.fetchUrl())
            val items = arr(text, "values")
            val n = limit.coerceIn(1, 200)
            if (items.isEmpty()) GitHubText.cap(text, 8000)
            else "Isi ${path.ifBlank { "root" }} ${u.projectPath} (${items.size} item):\n" +
                items.take(n).joinToString("\n") { el ->
                    val o = el as? JsonObject
                    "- ${o.s("type").ifBlank { o.s("kind") }} ${o.s("path").ifBlank { o.s("name") }} (${o.s("size")} byte)"
                } + "\nSumber: ${u.webUrl()}"
        } }

    suspend fun file(host: RepoHost, token: String, owner: String, repo: String, path: String, ref: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            require(GitHubText.validPath(path)) { "Path file tidak valid." }
            val u = RepoUrl(host, owner, repo, "blob", ref, path)
            val text = get(host, token, u.fetchUrl(), maxBytes = 262_144)
            // GitHub/Codeberg contents JSON bisa berisi base64 bila bukan raw.
            val decoded = decodeContentsJson(text)
            "[File ${u.projectPath}/$path]\nSumber: ${u.webUrl()}\n" + GitHubText.cap(decoded)
        } }

    private fun decodeContentsJson(text: String): String {
        val o = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return text
        val content = o.str("content"); val enc = o.str("encoding")
        if (content.isBlank() || enc != "base64") return text
        return runCatching {
            String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault(text)
    }

    suspend fun refs(host: RepoHost, token: String, owner: String, repo: String, kind: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 50); val p = "$owner/$repo"; val id = RepoUrl.enc(p)
            val url = when (host) {
                RepoHost.GITHUB -> "https://api.github.com/repos/$p/" + if (kind == "commits") "commits?per_page=$n" else "branches?per_page=$n"
                RepoHost.GITLAB -> "https://gitlab.com/api/v4/projects/$id/repository/" +
                    if (kind == "commits") "commits?per_page=$n" else "branches?per_page=$n"
                RepoHost.BITBUCKET -> "https://api.bitbucket.org/2.0/repositories/$p/" +
                    if (kind == "commits") "commits?pagelen=$n" else "refs/branches?pagelen=$n"
                RepoHost.CODEBERG -> "https://codeberg.org/api/v1/repos/$p/" +
                    if (kind == "commits") "commits?limit=$n" else "branches?limit=$n"
            }
            val items = arr(get(host, token, url), "values")
            if (items.isEmpty()) "Tidak ada $kind ditemukan."
            else items.take(n).joinToString("\n") { el ->
                val o = el as? JsonObject
                val commit = o?.get("commit") as? JsonObject
                "- ${o.s("name").ifBlank { o.s("sha").take(10) }.ifBlank { o.s("id").take(10) }} " +
                    (commit.s("message")?.lineSequence()?.firstOrNull() ?: o.s("title").ifBlank { o.s("message").lineSequence().firstOrNull().orEmpty() })
            }
        } }

    suspend fun issues(host: RepoHost, token: String, owner: String, repo: String, kind: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 50); val p = "$owner/$repo"; val id = RepoUrl.enc(p)
            val pr = kind in setOf("pr", "mr", "pulls", "merge_requests")
            val url = when (host) {
                RepoHost.GITHUB -> "https://api.github.com/repos/$p/" + if (pr) "pulls?per_page=$n" else "issues?per_page=$n"
                RepoHost.GITLAB -> "https://gitlab.com/api/v4/projects/$id/" + if (pr) "merge_requests?per_page=$n" else "issues?per_page=$n"
                RepoHost.BITBUCKET -> "https://api.bitbucket.org/2.0/repositories/$p/" + if (pr) "pullrequests?pagelen=$n" else "issues?pagelen=$n"
                RepoHost.CODEBERG -> "https://codeberg.org/api/v1/repos/$p/" + if (pr) "pulls?limit=$n" else "issues?limit=$n&type=issues"
            }
            val items = arr(get(host, token, url), "values")
            if (items.isEmpty()) "Tidak ada ${if (pr) "PR/MR" else "issue"} ditemukan."
            else items.take(n).joinToString("\n") { el ->
                val o = el as? JsonObject
                "- #${o.s("number").ifBlank { o.s("iid") }.ifBlank { o.s("id") }} " +
                    "[${o.s("state")}] ${o.s("title")} ${o.s("html_url").ifBlank { o.s("web_url") }}"
            }
        } }

    // ---------- File raksasa streaming ----------
    suspend fun fileInfo(url: String): Result<String> = withContext(Dispatchers.IO) { runCatching {
        require(WebFetchConnector.isPublicHttpUrl(url)) { "URL lokal/privat ditolak." }
        val target = WebFetchConnector.rewriteGitHubUrl(url)
        val req = Request.Builder().url(target).head().header("User-Agent", "HermesApp").build()
        client.newCall(req).execute().use { resp ->
            "URL: $url\nStatus: ${resp.code}\nUkuran: ${resp.header("Content-Length") ?: "tidak diketahui"} byte\n" +
                "Tipe: ${resp.header("Content-Type") ?: "-"}\nRange: ${resp.header("Accept-Ranges") ?: "tidak diumumkan"}\n" +
                "Catatan: file >10GB dijelajahi per chunk, tidak dimuat sekaligus ke konteks/RAM."
        }
    } }

    suspend fun fileRange(url: String, offset: Long, length: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            require(WebFetchConnector.isPublicHttpUrl(url)) { "URL lokal/privat ditolak." }
            val (off, n) = GiantFile.clampChunk(offset, length)
            val target = WebFetchConnector.rewriteGitHubUrl(url)
            val req = Request.Builder().url(target).header("User-Agent", "HermesApp")
                .header("Range", GiantFile.rangeHeader(off, n)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) throw Exception("HTTP ${resp.code} saat baca chunk.")
                val body = resp.body ?: throw Exception("Respons kosong.")
                if (resp.code == 200 && off > 0) {
                    // Server abaikan Range: jangan unduh raksasa diam-diam.
                    throw Exception("Server tidak mendukung HTTP Range (balas 200). " +
                        "Chunk offset $off tidak diambil agar tidak mengunduh seluruh file; " +
                        "pakai file_search streaming dari awal atau raw host yang mendukung range.")
                }
                val (bytes, _) = WebFetchConnector.readCapped(body.byteStream(), n)
                val text = String(bytes, Charsets.UTF_8)
                "[Chunk offset=$off dibaca=${bytes.size} next_offset=${GiantFile.nextOffset(off, bytes.size)} " +
                    "range=${if (resp.code == 206) "206" else "200-awal"}]\nSumber: $url\n" +
                    GitHubText.cap(text, 16_000)
            }
        } }

    suspend fun fileSearch(url: String, pattern: String, startOffset: Long, maxHits: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            require(WebFetchConnector.isPublicHttpUrl(url)) { "URL lokal/privat ditolak." }
            require(pattern.isNotBlank()) { "Pola pencarian kosong." }
            val target = WebFetchConnector.rewriteGitHubUrl(url)
            val b = Request.Builder().url(target).header("User-Agent", "HermesApp")
            if (startOffset > 0) b.header("Range", "bytes=$startOffset-")
            client.newCall(b.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) throw Exception("HTTP ${resp.code} saat cari file.")
                if (resp.code == 200 && startOffset > 0)
                    throw Exception("Server tidak mendukung Range untuk resume offset $startOffset; mulai dari 0.")
                val body = resp.body ?: throw Exception("Respons kosong.")
                val hits = ArrayList<Pair<Long, String>>()
                var scanned = 0L; var offset = startOffset
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    while (scanned < GiantFile.MAX_SCAN_BYTES && hits.size < maxHits.coerceIn(1, 50)) {
                        val line = reader.readLine() ?: break
                        val bytes = line.toByteArray(Charsets.UTF_8).size + 1L
                        if (line.contains(pattern, ignoreCase = true)) hits += offset to line.take(300)
                        offset += bytes; scanned += bytes
                    }
                }
                val resume = if (scanned >= GiantFile.MAX_SCAN_BYTES) offset else -1L
                buildString {
                    append("Cari \"$pattern\" mulai offset $startOffset, dipindai $scanned byte, ${hits.size} hasil.\n")
                    hits.forEach { append("- offset ${it.first}: ${it.second}\n") }
                    if (resume >= 0) append("Lanjut/resume: file_search start_offset=$resume\n")
                    append("Sumber: $url")
                }
            }
        } }

    private fun mapError(host: RepoHost, code: Int, hasToken: Boolean): String = when (code) {
        401 -> "Token $host salah/kedaluwarsa atau repo butuh login (401)."
        403 -> "$host menolak (403): rate limit/scope token kurang."
        404 -> if (hasToken) "Repo/file $host tidak ditemukan atau token tanpa akses (404)."
               else "Repo/file $host tidak ditemukan/privat. Repo privat butuh token konektor (404)."
        429 -> "Rate limit $host tercapai (429). Coba lagi nanti."
        else -> "$host menolak (HTTP $code)."
    }
}
