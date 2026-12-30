package id.sukiapps.hermes.domain.tools

import java.net.URI
import java.net.URLEncoder

/** URL GitHub terparse untuk routing web_fetch -> API/raw. */
data class GitHubUrl(
    val owner: String,
    val repo: String,
    val kind: String, // repo | tree | blob | raw
    val ref: String = "",
    val path: String = ""
) {
    fun apiUrl(): String = when (kind) {
        "blob" -> "https://api.github.com/repos/$owner/$repo/contents/" +
            encodePath(path) + if (ref.isNotBlank()) "?ref=${enc(ref)}" else ""
        "tree" -> "https://api.github.com/repos/$owner/$repo/contents" +
            (if (path.isBlank()) "" else "/" + encodePath(path)) +
            if (ref.isNotBlank()) "?ref=${enc(ref)}" else ""
        else -> "https://api.github.com/repos/$owner/$repo"
    }

    fun rawUrl(): String? = if (kind == "blob" && ref.isNotBlank() && path.isNotBlank()) {
        "https://raw.githubusercontent.com/$owner/$repo/${enc(ref)}/${encodePath(path)}"
    } else null

    companion object {
        private val segment = Regex("^[A-Za-z0-9_.-]+$")
        fun enc(s: String): String =
            URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        fun encodePath(p: String): String =
            p.split('/').filter { it.isNotEmpty() }.joinToString("/") { enc(it) }

        fun isValidOwnerRepo(owner: String, repo: String): Boolean =
            segment.matches(owner) && segment.matches(repo.removeSuffix(".git"))

        fun parse(url: String): GitHubUrl? {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "https" && uri.scheme != "http") return null
            val host = uri.host?.lowercase() ?: return null
            val parts = uri.path.split('/').filter { it.isNotEmpty() }
                .map { java.net.URLDecoder.decode(it, "UTF-8") }
            if (host == "raw.githubusercontent.com") {
                if (parts.size < 4) return null
                val owner = parts[0]; val repo = parts[1].removeSuffix(".git")
                if (!isValidOwnerRepo(owner, repo)) return null
                return GitHubUrl(owner, repo, "blob", parts[2], parts.drop(3).joinToString("/"))
            }
            if (host != "github.com" && host != "www.github.com") return null
            if (parts.size < 2) return null
            val owner = parts[0]; val repo = parts[1].removeSuffix(".git")
            if (!isValidOwnerRepo(owner, repo)) return null
            return when {
                parts.size == 2 -> GitHubUrl(owner, repo, "repo")
                parts[2] == "tree" && parts.size >= 4 ->
                    GitHubUrl(owner, repo, "tree", parts[3], parts.drop(4).joinToString("/"))
                parts[2] == "blob" && parts.size >= 5 ->
                    GitHubUrl(owner, repo, "blob", parts[3], parts.drop(4).joinToString("/"))
                parts[2] == "raw" && parts.size >= 5 ->
                    GitHubUrl(owner, repo, "blob", parts[3], parts.drop(4).joinToString("/"))
                else -> GitHubUrl(owner, repo, "repo")
            }
        }
    }
}

object GitHubText {
    const val MAX_FILE_CHARS = 24_000

    fun cap(text: String, maxChars: Int = MAX_FILE_CHARS): String =
        if (text.length <= maxChars) text
        else text.take(maxChars) + "\n…[dipotong aman pada $maxChars karakter]"

    /** Token tidak boleh bocor lewat error/result/log. */
    fun sanitize(text: String, token: String): String =
        if (token.isBlank()) text else text.replace(token, "[token disembunyikan]")

    fun validPath(path: String): Boolean =
        path.isNotBlank() && !path.startsWith("/") && !path.contains("..") &&
            !path.contains("\\") && path.length <= 500
}
