package id.sukiapps.hermes.data.agenthub

import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.domain.phase23.GenerationResult
import id.sukiapps.hermes.domain.phase23.MediaGenerator
import id.sukiapps.hermes.domain.phase23.ResearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Provider yang dikonfigurasi USER (putaran 2): endpoint milik user,
 * key milik user dari KeyVault (diteruskan pemanggil, tidak disimpan
 * di sini, tidak dilog). Belum dikonfigurasi = status jujur, bukan
 * hasil karangan.
 */
object SearchProvider {
    const val KEY_SECRET = "search_api_key"

    data class Config(val endpoint: String)

    /** Parse generik: results/items/data[] berisi title/name,url/link,snippet/description. */
    fun parseResults(json: String): List<ResearchSource> = runCatching {
        val root = JSONObject(json)
        val arr: JSONArray = root.optJSONArray("results")
            ?: root.optJSONArray("items")
            ?: root.optJSONArray("data")
            ?: JSONArray()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").ifBlank { o.optString("link") }
            if (!WebFetchConnector.isPublicHttpUrl(url)) return@mapNotNull null
            ResearchSource(
                title = o.optString("title").ifBlank { o.optString("name") }
                    .ifBlank { url },
                url = url,
                snippet = o.optString("snippet")
                    .ifBlank { o.optString("description") }.take(400)
            )
        }.take(12)
    }.getOrDefault(emptyList())

    suspend fun search(
        config: Config?, apiKey: String?, query: String
    ): Result<List<ResearchSource>> {
        if (config == null || config.endpoint.isBlank()) {
            return Result.failure(IllegalStateException(
                "Provider search belum dikonfigurasi. Isi endpoint search " +
                    "API milikmu di Agent Hub → Provider; key disimpan " +
                    "terenkripsi di KeyVault."
            ))
        }
        if (!WebFetchConnector.isPublicHttpUrl(config.endpoint)) {
            return Result.failure(IllegalStateException(
                "Endpoint search tidak publik/valid (guard SSRF)."
            ))
        }
        // Preset Exa/Tavily memakai POST + header khas masing-masing.
        when {
            config.endpoint.contains("api.exa.ai") ->
                return searchPreset("exa", apiKey, query)
            config.endpoint.contains("api.tavily.com") ->
                return searchPreset("tavily", apiKey, query)
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val sep = if (config.endpoint.contains("?")) "&" else "?"
                val url = config.endpoint + sep + "q=" +
                    java.net.URLEncoder.encode(query, "UTF-8")
                val req = Request.Builder().url(url)
                    .header("Accept", "application/json")
                    .apply {
                        if (!apiKey.isNullOrBlank())
                            header("Authorization", "Bearer $apiKey")
                    }.build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Search HTTP ${resp.code}")
                    parseResults(body)
                }
            }
        }
    }

    fun cited(sources: List<ResearchSource>): String =
        sources.mapIndexed { i, s ->
            "[${i + 1}] ${s.title} — ${s.url}\n${s.snippet}"
        }.joinToString("\n\n")

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).build()
}

/**
 * Image generation gaya OpenAI-compatible POST {endpoint}
 * {"prompt":...} → data[].b64_json|url. File generation lokal
 * (txt/md/json/csv) selalu bisa; format lain jujur Unsupported.
 */
class ConfigurableMediaGenerator(
    private val imageEndpoint: String?,
    private val apiKey: String?,
    private val outDir: File
) : MediaGenerator {
    override val supported: Boolean get() = !imageEndpoint.isNullOrBlank()

    override suspend fun generateImage(prompt: String): GenerationResult {
        val ep = imageEndpoint
        if (ep.isNullOrBlank()) return GenerationResult.Unsupported(
            "Endpoint gambar belum dikonfigurasi user di Agent Hub → Provider."
        )
        if (!WebFetchConnector.isPublicHttpUrl(ep)) {
            return GenerationResult.Unsupported(
                "Endpoint gambar tidak publik/valid (guard SSRF)."
            )
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().apply {
                    put("prompt", prompt); put("n", 1)
                }.toString()
                val req = Request.Builder().url(ep)
                    .apply {
                        if (!apiKey.isNullOrBlank())
                            header("Authorization", "Bearer $apiKey")
                    }
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@use GenerationResult.Unsupported(
                            "Provider gambar menolak: HTTP ${resp.code}."
                        )
                    }
                    val data = JSONObject(text).optJSONArray("data")
                    val first = data?.optJSONObject(0)
                    val b64 = first?.optString("b64_json").orEmpty()
                    val url = first?.optString("url").orEmpty()
                    when {
                        b64.isNotBlank() -> {
                            outDir.mkdirs()
                            val f = File(outDir, "gambar-${System.currentTimeMillis()}.png")
                            f.writeBytes(android.util.Base64.decode(b64, 0))
                            GenerationResult.Done(f.absolutePath)
                        }
                        url.isNotBlank() -> GenerationResult.Done(url)
                        else -> GenerationResult.Unsupported(
                            "Respons provider tanpa gambar (b64_json/url kosong)."
                        )
                    }
                }
            }.getOrElse { e ->
                GenerationResult.Unsupported("Gagal: ${e.message?.take(160)}")
            }
        }
    }

    override suspend fun generateFile(kind: String, prompt: String): GenerationResult {
        val ext = kind.lowercase().trim().removePrefix(".")
        if (ext !in setOf("txt", "md", "json", "csv")) {
            return GenerationResult.Unsupported(
                "Format $ext belum didukung lokal; gunakan txt/md/json/csv " +
                    "atau export MD/JSON/TXT dari chat."
            )
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                outDir.mkdirs()
                val f = File(outDir, "hasil-${System.currentTimeMillis()}.$ext")
                f.writeText(prompt)
                GenerationResult.Done(f.absolutePath)
            }.getOrElse { e ->
                GenerationResult.Unsupported("Gagal menulis file: ${e.message?.take(160)}")
            }
        }
    }

    companion object {
        const val KEY_SECRET = "image_api_key"
        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS).build()
    }
}

/**
 * Preset provider $0/BYOK (riset 30 Des 2026). Semua key milik user
 * di KeyVault; tidak ada key developer ditanam di APK.
 */
object ProviderPresets {
    // Search + sitasi
    const val EXA_SEARCH = "https://api.exa.ai/search"
    const val TAVILY_SEARCH = "https://api.tavily.com/search"
    // MCP preset (allowlist; anonim/keyless rate-limited, GitHub PAT user)
    val MCP_PRESETS = listOf(
        "Exa Search" to "https://mcp.exa.ai/mcp",
        "Tavily" to "https://mcp.tavily.com/mcp",
        "GitHub read-only" to "https://api.githubcopilot.com/mcp/readonly",
        "Cloudflare Docs" to "https://docs.mcp.cloudflare.com/mcp"
    )
    // Embedding
    const val VOYAGE_EMBED = "https://api.voyageai.com/v1/embeddings"
    const val VOYAGE_MODEL = "voyage-4-lite"
    fun cloudflareEmbed(accountId: String) =
        "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/@cf/baai/bge-m3"
    fun cloudflareImage(accountId: String) =
        "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/@cf/black-forest-labs/flux-1-schnell"
    const val POLLINATIONS = "https://image.pollinations.ai/prompt/"
    const val KEY_EMBED = "embedding_api_key"
    const val KEY_CLOUDFLARE = "cloudflare_api_token"
}

/** Search preset Exa (x-api-key) / Tavily (Bearer), POST JSON. */
suspend fun SearchProvider.searchPreset(
    kind: String, apiKey: String?, query: String
): Result<List<ResearchSource>> {
    if (apiKey.isNullOrBlank()) {
        return Result.failure(IllegalStateException(
            "Key $kind belum diisi. Daftar gratis lalu tempel key milikmu " +
                "di Agent Hub → Provider (tersimpan di KeyVault)."
        ))
    }
    return withContext(Dispatchers.IO) {
        runCatching {
            val (url, body) = when (kind.lowercase()) {
                "exa" -> ProviderPresets.EXA_SEARCH to JSONObject().apply {
                    put("query", query); put("numResults", 8)
                    put("contents", JSONObject().put("text", true))
                }
                else -> ProviderPresets.TAVILY_SEARCH to JSONObject().apply {
                    put("query", query); put("max_results", 8)
                }
            }
            val req = Request.Builder().url(url)
                .apply {
                    if (kind.lowercase() == "exa") header("x-api-key", apiKey)
                    else header("Authorization", "Bearer $apiKey")
                }
                .post(body.toString()
                    .toRequestBody("application/json".toMediaType()))
                .build()
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("$kind HTTP ${resp.code}")
                    // Exa: results[].text; Tavily: results[].content
                    val normalized = text
                        .replace("\"content\"", "\"snippet\"")
                        .replace("\"text\"", "\"snippet\"")
                    parseResults(normalized)
                }
        }
    }
}

/** Embedding Voyage (OpenAI-style) atau Cloudflare bge-m3. */
object EmbeddingProvider {
    suspend fun embed(
        endpoint: String, apiKey: String?, model: String?,
        texts: List<String>
    ): Result<List<FloatArray>> {
        if (apiKey.isNullOrBlank()) {
            return Result.failure(IllegalStateException(
                "Key embedding belum diisi; RAG TF-IDF lokal tetap jalan offline."
            ))
        }
        if (!WebFetchConnector.isPublicHttpUrl(endpoint)) {
            return Result.failure(IllegalStateException("Endpoint embedding tidak valid."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().apply {
                    if (!model.isNullOrBlank()) put("model", model)
                    put("input", org.json.JSONArray(texts))
                    put("text", org.json.JSONArray(texts)) // bentuk Cloudflare
                }.toString()
                val req = Request.Builder().url(endpoint)
                    .header("Authorization", "Bearer $apiKey")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS).build()
                    .newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("Embedding HTTP ${resp.code}")
                        parseEmbeddings(text)
                    }
            }
        }
    }

    /** OpenAI-style data[].embedding atau Cloudflare result.data[][]. */
    fun parseEmbeddings(json: String): List<FloatArray> {
        val root = JSONObject(json)
        val data = root.optJSONArray("data")
            ?: root.optJSONObject("result")?.optJSONArray("data")
            ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val item = data.optJSONObject(i)
            val arr = item?.optJSONArray("embedding") ?: data.optJSONArray(i)
                ?: return@mapNotNull null
            FloatArray(arr.length()) { j -> arr.optDouble(j).toFloat() }
        }
    }
}

/** Pollinations tanpa akun (fallback gambar, rate-limited). */
suspend fun pollinationsImage(prompt: String, outDir: File): GenerationResult =
    withContext(Dispatchers.IO) {
        runCatching {
            val url = ProviderPresets.POLLINATIONS +
                java.net.URLEncoder.encode(prompt, "UTF-8")
            val req = Request.Builder().url(url).build()
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@use GenerationResult.Unsupported(
                            "Pollinations HTTP ${resp.code} (mungkin rate limit)."
                        )
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    if (bytes.isEmpty()) {
                        return@use GenerationResult.Unsupported(
                            "Pollinations mengembalikan gambar kosong."
                        )
                    }
                    outDir.mkdirs()
                    val f = File(outDir, "pollinations-${System.currentTimeMillis()}.jpg")
                    f.writeBytes(bytes)
                    GenerationResult.Done(f.absolutePath)
                }
        }.getOrElse { GenerationResult.Unsupported("Pollinations gagal: ${it.message?.take(140)}") }
    }

/**
 * SearXNG self-host (preset sejajar Exa/Tavily): base URL instance
 * milik user, GET /search?q=…&format=json. format=json harus
 * diaktifkan di settings.yml instance (search.formats), bila tidak
 * instance membalas 403 — dilaporkan jujur, bukan hasil karangan.
 * Dok: https://docs.searxng.org/ (API: dev/search_api).
 */
suspend fun SearchProvider.searchSearxng(
    baseUrl: String, query: String
): Result<List<ResearchSource>> {
    val base = baseUrl.trim().trimEnd('/')
    if (base.isBlank()) {
        return Result.failure(IllegalStateException(
            "Base URL SearXNG belum diisi (instance milikmu sendiri)."
        ))
    }
    val loopback = base.startsWith("http://127.0.0.1") ||
        base.startsWith("http://localhost")
    if (!loopback && !WebFetchConnector.isPublicHttpUrl(base)) {
        return Result.failure(IllegalStateException(
            "Base URL SearXNG tidak valid. Default: SearXNG lokal " +
                "Termux di HP ini (http://127.0.0.1:8888)."
        ))
    }
    return withContext(Dispatchers.IO) {
        runCatching {
            val url = base + "/search?q=" +
                java.net.URLEncoder.encode(query, "UTF-8") +
                "&format=json"
            val req = Request.Builder().url(url)
                .header("Accept", "application/json").build()
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.code == 403) {
                        error("SearXNG 403: aktifkan format json di " +
                            "settings.yml instance (search.formats: [html, json]).")
                    }
                    if (!resp.isSuccessful) error(
                        "SearXNG HTTP ${resp.code}. Bila lokal: pastikan " +
                            "SearXNG di Termux menyala.")
                    // results[] berisi title/url/content
                    parseResults(text.replace("\"content\"", "\"snippet\""))
                }
        }.recoverCatching { e ->
            throw IllegalStateException(
                "SearXNG tidak terjangkau di $base. Nyalakan SearXNG " +
                    "di Termux HP ini dulu, lalu coba lagi. " +
                    "(${e.message?.take(100)})"
            )
        }
    }
}

/**
 * Fallback otomatis antar provider search: coba berurutan sampai ada
 * hasil; kegagalan/kuota habis di satu provider lanjut ke berikutnya.
 * Semua gagal = error gabungan jujur.
 */
suspend fun SearchProvider.searchWithFallback(
    attempts: List<suspend () -> Result<List<ResearchSource>>>
): Result<List<ResearchSource>> {
    val errors = ArrayList<String>()
    for (attempt in attempts) {
        val r = attempt()
        val value = r.getOrNull()
        if (!value.isNullOrEmpty()) return Result.success(value)
        errors += r.exceptionOrNull()?.message ?: "hasil kosong"
    }
    return Result.failure(IllegalStateException(
        "Semua provider search gagal/kosong: " + errors.joinToString(" | ")
    ))
}

/**
 * Cloudflare Workers AI FLUX.1 schnell satu ketuk BYOK:
 * account id + API token milik user (token di KeyVault).
 * Respons: result.image (base64) atau result[] — keduanya ditangani.
 */
suspend fun cloudflareFluxImage(
    accountId: String, apiToken: String?, prompt: String, outDir: File
): GenerationResult {
    if (accountId.isBlank() || apiToken.isNullOrBlank()) {
        return GenerationResult.Unsupported(
            "Isi Account ID Cloudflare + API token milikmu dulu " +
                "(token tersimpan di KeyVault).")
    }
    if (prompt.isBlank()) return GenerationResult.Unsupported("Prompt gambar kosong.")
    return withContext(Dispatchers.IO) {
        runCatching {
            val url = ProviderPresets.cloudflareImage(accountId.trim())
            val body = JSONObject().put("prompt", prompt.take(2_000)).toString()
            val req = Request.Builder().url(url)
                .header("Authorization", "Bearer $apiToken")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@use GenerationResult.Unsupported(
                            "Cloudflare FLUX HTTP ${resp.code} " +
                                "(cek token/kuota Neuron).")
                    }
                    val b64 = parseFluxBase64(text)
                        ?: return@use GenerationResult.Unsupported(
                            "Respons FLUX tanpa gambar base64.")
                    outDir.mkdirs()
                    val f = File(outDir, "flux-${System.currentTimeMillis()}.jpg")
                    f.writeBytes(android.util.Base64.decode(b64, 0))
                    GenerationResult.Done(f.absolutePath)
                }
        }.getOrElse {
            GenerationResult.Unsupported("FLUX gagal: ${it.message?.take(140)}")
        }
    }
}

/** Ambil base64 gambar dari respons Workers AI (result.image / image). */
fun parseFluxBase64(json: String): String? = runCatching {
    val root = JSONObject(json)
    root.optJSONObject("result")?.optString("image")?.takeIf { it.isNotBlank() }
        ?: root.optString("image").takeIf { it.isNotBlank() }
}.getOrNull()

/**
 * Pasang embedding ke chunk RAG untuk ranking hybrid.
 * Jumlah harus sama; bila tidak, chunk dikembalikan apa adanya
 * (TF-IDF tetap jalan — degradasi jujur, bukan error).
 */
fun attachEmbeddings(
    chunks: List<id.sukiapps.hermes.domain.phase23.RagChunk>,
    embeddings: List<FloatArray>
): List<id.sukiapps.hermes.domain.phase23.RagChunk> =
    if (embeddings.size != chunks.size) chunks
    else chunks.mapIndexed { i, c -> c.copy(embedding = embeddings[i]) }

/**
 * Code87: search native di Hermes (OkHttp -> DuckDuckGo HTML),
 * tanpa Termux/SearXNG wajib hidup terus (hemat baterai).
 * Cache memori 10 menit per query. Termux/SearXNG hanya fallback
 * eksplisit bila dikonfigurasi user.
 */
private val nativeSearchCache =
    java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ResearchSource>>>()

suspend fun SearchProvider.searchNative(
    query: String
): Result<List<ResearchSource>> {
    val key = query.trim().lowercase()
    nativeSearchCache[key]?.let { (at, cached) ->
        if (System.currentTimeMillis() - at < 600_000L) {
            return Result.success(cached)
        }
    }
    return withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://html.duckduckgo.com/html/?q=" +
                java.net.URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder().url(url)
                .header("Accept", "text/html")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android) Hermes")
                .build()
            val html = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Search native HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
            val results = parseDuckDuckGoHtml(html)
            if (results.isEmpty()) error("Search native tidak menemukan hasil.")
            nativeSearchCache[key] = System.currentTimeMillis() to results
            results
        }
    }
}

fun parseDuckDuckGoHtml(html: String): List<ResearchSource> {
    val out = mutableListOf<ResearchSource>()
    val linkRegex = Regex(
        """<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""",
        RegexOption.DOT_MATCHES_ALL
    )
    val snippetRegex = Regex(
        """<a[^>]+class="result__snippet"[^>]*>(.*?)</a>""",
        RegexOption.DOT_MATCHES_ALL
    )
    val snippets = snippetRegex.findAll(html).map { stripHtml(it.groupValues[1]) }.toList()
    linkRegex.findAll(html).forEachIndexed { i, m ->
        var href = m.groupValues[1].replace("&amp;", "&")
        // DDG membungkus tujuan di parameter uddg.
        val uddg = Regex("""[?&]uddg=([^&]+)""").find(href)?.groupValues?.get(1)
        if (uddg != null) {
            href = java.net.URLDecoder.decode(uddg, "UTF-8")
        } else if (href.startsWith("//")) {
            href = "https:$href"
        }
        if (WebFetchConnector.isPublicHttpUrl(href)) {
            out.add(
                ResearchSource(
                    title = stripHtml(m.groupValues[2]).ifBlank { href },
                    url = href,
                    snippet = snippets.getOrElse(i) { "" }.take(400)
                )
            )
        }
    }
    return out.take(12)
}

private fun stripHtml(s: String): String = s
    .replace(Regex("<[^>]+>"), "")
    .replace("&amp;", "&").replace("&quot;", "\"")
    .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">")
    .replace(Regex("\\s+"), " ").trim()
