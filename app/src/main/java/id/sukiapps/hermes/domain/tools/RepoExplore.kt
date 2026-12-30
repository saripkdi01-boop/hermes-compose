package id.sukiapps.hermes.domain.tools

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

enum class RepoHost { GITHUB, GITLAB, BITBUCKET, CODEBERG }

data class RepoUrl(
    val host: RepoHost, val owner: String, val repo: String,
    val kind: String = "repo", val ref: String = "", val path: String = ""
) {
    val projectPath: String get() = "$owner/$repo"
    fun webUrl(): String = when (host) {
        RepoHost.GITHUB -> "https://github.com/$projectPath"
        RepoHost.GITLAB -> "https://gitlab.com/$projectPath"
        RepoHost.BITBUCKET -> "https://bitbucket.org/$projectPath"
        RepoHost.CODEBERG -> "https://codeberg.org/$projectPath"
    }
    /** URL API/raw untuk web_fetch. */
    fun fetchUrl(): String = when (host) {
        RepoHost.GITHUB -> GitHubUrl(owner, repo, kind, ref, path).let { it.rawUrl() ?: it.apiUrl() }
        RepoHost.GITLAB -> {
            val id = enc(projectPath)
            when (kind) {
                "blob" -> "https://gitlab.com/api/v4/projects/$id/repository/files/${enc(path)}/raw" +
                    if (ref.isNotBlank()) "?ref=${enc(ref)}" else ""
                "tree" -> "https://gitlab.com/api/v4/projects/$id/repository/tree?per_page=100" +
                    (if (path.isNotBlank()) "&path=${enc(path)}" else "") +
                    (if (ref.isNotBlank()) "&ref=${enc(ref)}" else "")
                else -> "https://gitlab.com/api/v4/projects/$id"
            }
        }
        RepoHost.BITBUCKET -> when (kind) {
            "blob", "tree" -> "https://api.bitbucket.org/2.0/repositories/$projectPath/src/${enc(ref.ifBlank { "HEAD" })}/${GitHubUrl.encodePath(path)}"
            else -> "https://api.bitbucket.org/2.0/repositories/$projectPath"
        }
        RepoHost.CODEBERG -> when (kind) {
            "blob" -> "https://codeberg.org/$projectPath/raw/branch/${enc(ref.ifBlank { "main" })}/${GitHubUrl.encodePath(path)}"
            "tree" -> "https://codeberg.org/api/v1/repos/$projectPath/contents/${GitHubUrl.encodePath(path)}" +
                if (ref.isNotBlank()) "?ref=${enc(ref)}" else ""
            else -> "https://codeberg.org/api/v1/repos/$projectPath"
        }
    }
    companion object {
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        fun parse(url: String): RepoUrl? {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "http" && uri.scheme != "https") return null
            val hostName = uri.host?.lowercase() ?: return null
            val parts = uri.path.split('/').filter { it.isNotEmpty() }
                .map { URLDecoder.decode(it, "UTF-8") }
            if (parts.size < 2) return null
            val host = when (hostName) {
                "github.com", "www.github.com", "raw.githubusercontent.com" -> RepoHost.GITHUB
                "gitlab.com", "www.gitlab.com" -> RepoHost.GITLAB
                "bitbucket.org", "www.bitbucket.org" -> RepoHost.BITBUCKET
                "codeberg.org", "www.codeberg.org" -> RepoHost.CODEBERG
                else -> return null
            }
            if (hostName == "raw.githubusercontent.com") {
                if (parts.size < 4) return null
                return RepoUrl(host, parts[0], parts[1].removeSuffix(".git"), "blob", parts[2], parts.drop(3).joinToString("/"))
            }
            val owner = parts[0]; val repo = parts[1].removeSuffix(".git")
            if (!GitHubUrl.isValidOwnerRepo(owner, repo)) return null
            val rest = parts.drop(2).filter { it != "-" } // GitLab /-/blob/...
            return when {
                rest.isEmpty() -> RepoUrl(host, owner, repo)
                host == RepoHost.CODEBERG && rest.size >= 4 && rest[0] == "src" && rest[1] == "branch" ->
                    RepoUrl(host, owner, repo, "blob", rest[2], rest.drop(3).joinToString("/"))
                rest[0] in setOf("blob", "src", "raw") && rest.size >= 3 ->
                    RepoUrl(host, owner, repo, "blob", rest[1], rest.drop(2).joinToString("/"))
                rest[0] in setOf("tree", "branch") && rest.size >= 2 ->
                    RepoUrl(host, owner, repo, "tree", rest[1], rest.drop(2).joinToString("/"))
                host == RepoHost.CODEBERG && rest[0] == "src" -> RepoUrl(host, owner, repo)
                else -> RepoUrl(host, owner, repo)
            }
        }
        fun fromName(name: String): RepoHost? = when (name.lowercase()) {
            "github" -> RepoHost.GITHUB; "gitlab" -> RepoHost.GITLAB
            "bitbucket" -> RepoHost.BITBUCKET; "codeberg", "gitea" -> RepoHost.CODEBERG
            else -> null
        }
    }
}

/** Logika file raksasa: chunk/range/search tanpa muat semua ke RAM. */
object GiantFile {
    const val MAX_CHUNK_BYTES = 65_536
    const val MAX_SCAN_BYTES = 67_108_864L // 64MB per panggilan, resume via offset
    fun clampChunk(offset: Long, length: Int): Pair<Long, Int> =
        offset.coerceAtLeast(0) to length.coerceIn(1, MAX_CHUNK_BYTES)
    fun rangeHeader(offset: Long, length: Int): String {
        val (o, n) = clampChunk(offset, length)
        return "bytes=$o-${o + n - 1}"
    }
    fun nextOffset(offset: Long, read: Int): Long = offset + read
    /** Cari pola per baris streaming; kembalikan (offset, baris). */
    fun searchLines(lines: Sequence<Pair<Long, String>>, pattern: String, maxHits: Int): List<Pair<Long, String>> {
        if (pattern.isBlank()) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        for ((off, line) in lines) {
            if (line.contains(pattern, ignoreCase = true)) {
                out += off to line.take(300)
                if (out.size >= maxHits.coerceIn(1, 50)) break
            }
        }
        return out
    }
}
