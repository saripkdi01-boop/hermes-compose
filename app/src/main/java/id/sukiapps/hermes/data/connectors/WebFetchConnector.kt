package id.sukiapps.hermes.data.connectors

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ambil isi halaman web sebagai teks untuk tombol manual dan tool chat.
 * URL GitHub diarahkan ke API/raw; halaman besar dipotong aman, teks
 * non-HTML (plain/markdown/json/kode) diterima.
 *
 * shortcut: tanpa Jsoup — HTML→teks via regex sederhana. Cukup untuk artikel
 * dan dokumentasi; bisa berantakan pada halaman yang berat JavaScript.
 * Upgrade ke parser beneran bila dibutuhkan.
 */
@Singleton
class WebFetchConnector @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** GET url → teks halaman (respons di-cap 200KB). Hanya http/https. */
    suspend fun fetch(url: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            Result.success(fetchOrThrow(url.trim()))
        } catch (e: Exception) {
            Result.failure(Exception(friendly(e)))
        }
    }

    /**
     * v10: GET url → body MENTAH (untuk RSS/XML). Cap 2MB, menerima
     * content-type xml/rss/atom/teks. Hanya http/https.
     */
    suspend fun fetchRaw(url: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            Result.success(fetchRawOrThrow(url.trim()))
        } catch (e: Exception) {
            Result.failure(Exception(friendly(e)))
        }
    }

    private fun fetchRawOrThrow(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw IllegalArgumentException("scheme")
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "HermesApp/15.6 (+RSS/API publik; atribusi sumber)")
            .header("Accept", "application/rss+xml,application/atom+xml,application/json,text/xml,text/plain,*/*;q=0.5")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("http${resp.code}")
            val bytes = resp.body?.bytes() ?: throw Exception("empty")
            if (bytes.size > MAX_RAW_BYTES) throw Exception("big")
            return bytes.toString(Charsets.UTF_8).ifBlank { throw Exception("empty") }
        }
    }

    private fun fetchOrThrow(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw IllegalArgumentException("scheme")
        }
        if (!isPublicHttpUrl(url)) throw IllegalArgumentException("private")
        val target = rewriteGitHubUrl(url)
        if (!isPublicHttpUrl(target)) throw IllegalArgumentException("private")
        val req = Request.Builder()
            .url(target)
            .header("User-Agent", "HermesApp")
            .header("Accept", "text/html,text/plain,text/markdown,application/json,application/vnd.github.raw+json,*/*;q=0.5")
            .build()
        client.newCall(req).execute().use { resp ->
            // Redirect tidak boleh mendarat ke host privat (SSRF).
            if (!isPublicHttpUrl(resp.request.url.toString())) {
                throw IllegalArgumentException("private")
            }
            if (!resp.isSuccessful) throw Exception("http${resp.code}")
            val ct = resp.header("Content-Type").orEmpty().lowercase()
            if (ct.isNotBlank() && !isTextContentType(ct)) throw Exception("nottext")
            val body = resp.body ?: throw Exception("empty")
            val (bytes, truncated) = readCapped(body.byteStream(), MAX_BYTES)
            if (bytes.any { it == 0.toByte() }) throw Exception("nottext")
            val raw = String(bytes, Charsets.UTF_8)
            val text = decodeTextBody(raw, ct)
            val note = if (truncated) "\n…[halaman besar dipotong aman pada ${MAX_BYTES / 1024}KB]" else ""
            return (text + note).ifBlank { throw Exception("empty") }
        }
    }

    private fun friendly(e: Exception): String = when {
        e is IllegalArgumentException && e.message == "scheme" ->
            "Hanya URL http/https yang didukung."
        e is IllegalArgumentException && e.message == "private" ->
            "URL lokal/privat tidak boleh diambil."
        e is SocketTimeoutException ->
            "Timeout — halaman tidak merespons dalam 15 detik."
        e is UnknownHostException ->
            "Alamat tidak dikenal — periksa URL / koneksi."
        e.message == "nottext" -> "Isi URL bukan teks yang bisa dibaca (mungkin biner/unduhan)."
        e.message == "big" -> "Halaman terlalu besar."
        e.message == "empty" -> "Tidak ada teks yang bisa dibaca."
        e.message?.startsWith("http") == true ->
            "Halaman tidak dapat diambil (${e.message})."
        else -> (e.message ?: "Gagal mengambil halaman.").take(200)
    }

    /** HTML→teks: buang script/style/komentar, strip tag, decode entities umum. */
    internal fun htmlToText(html: String): String {
        var t = html
        t = t.replace(Regex("<script[^>]*>.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
        t = t.replace(Regex("<style[^>]*>.*?</style>", RegexOption.DOT_MATCHES_ALL), " ")
        t = t.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
        t = t.replace(Regex("<[^>]+>"), " ")
        t = t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
        t = t.replace(Regex("&#(\\d+);")) { m ->
            runCatching { m.groupValues[1].toInt().toChar().toString() }
                .getOrDefault(m.value)
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    companion object {
        const val MAX_BYTES = 512 * 1024
        const val MAX_RAW_BYTES = 2 * 1024 * 1024


        /** github.com/owner/repo[/tree|blob/...] -> API/raw yang tepat. */
        fun rewriteGitHubUrl(url: String): String =
            id.sukiapps.hermes.domain.tools.RepoUrl.parse(url)?.fetchUrl() ?: url

        fun isTextContentType(ct: String): Boolean {
            val c = ct.lowercase()
            return c.startsWith("text/") || c.contains("json") || c.contains("xml") ||
                c.contains("markdown") || c.contains("javascript") ||
                c.contains("x-sh") || c.contains("octet-stream") && false
        }

        fun readCapped(input: java.io.InputStream, maxBytes: Int): Pair<ByteArray, Boolean> {
            val buf = ByteArray(maxBytes); var off = 0
            while (off < maxBytes) {
                val n = input.read(buf, off, maxBytes - off)
                if (n < 0) return buf.copyOf(off) to false
                off += n
            }
            val extra = input.read()
            return buf to (extra >= 0)
        }

        /** HTML -> teks; plain/markdown/json/kode dipertahankan barisnya. */
        fun decodeTextBody(raw: String, contentType: String): String {
            val ct = contentType.lowercase()
            val looksHtml = ct.contains("html") ||
                raw.trimStart().startsWith("<!DOCTYPE", true) ||
                raw.trimStart().startsWith("<html", true)
            if (looksHtml) {
                // htmlToText ada di instance; versi statis ringkas di sini.
                var t = raw
                t = t.replace(Regex("<script[^>]*>.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
                t = t.replace(Regex("<style[^>]*>.*?</style>", RegexOption.DOT_MATCHES_ALL), " ")
                t = t.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
                t = t.replace(Regex("<[^>]+>"), " ")
                t = t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                return t.replace(Regex("\\s+"), " ").trim()
            }
            return raw.trim()
        }

        /**
         * true hanya untuk http/https ke host publik. Menolak
         * localhost, *.local, dan literal IP privat/loopback/
         * link-local. (DNS rebinding di luar cakupan cek ini.)
         */
        fun isPublicHttpUrl(url: String): Boolean {
            val uri = try { java.net.URI(url.trim()) } catch (e: Exception) { return false }
            if (uri.scheme != "http" && uri.scheme != "https") return false
            val host = uri.host?.lowercase() ?: return false
            if (host == "localhost" || host.endsWith(".local") ||
                host.endsWith(".internal") || host == "::1"
            ) return false
            val parts = host.split(".")
            if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
                val a = parts[0].toInt(); val b = parts[1].toInt()
                if (a == 10 || a == 127 || a == 0 ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168) ||
                    (a == 169 && b == 254)
                ) return false
            }
            return true
        }
    }
}
