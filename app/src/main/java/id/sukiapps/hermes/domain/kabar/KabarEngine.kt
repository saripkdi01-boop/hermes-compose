package id.sukiapps.hermes.domain.kabar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Mesin Kabar Hermes (v7.3): template/workflow kabar global yang
 * relevan ke agentic AI + Hermes/Suki Apps. Murni Kotlin agar parser,
 * kategori, deduplikasi, cache-basi, dan search bisa dites unit.
 *
 * Sinkronisasi yang nyata di sini = sinkron sumber publik + cache
 * lokal Room. BUKAN sinkron akun/cloud.
 */
data class KabarItem(
    val id: String,
    val source: String,
    val title: String,
    val body: String,
    val url: String,
    val category: String,
    val createdAt: Long,
    val relevance: Int = 0
)

object KabarEngine {
    val categories = listOf(
        "Semua", "Agentic AI", "Model AI", "Android/Kotlin",
        "Developer Tools", "Open Source", "Keamanan AI"
    )

    const val CACHE_TTL_MS = 3L * 60 * 60 * 1000
    const val MAX_ITEMS = 120

    fun isStale(lastSyncAt: Long, now: Long = System.currentTimeMillis()): Boolean =
        lastSyncAt <= 0L || now - lastSyncAt > CACHE_TTL_MS

    fun classify(title: String, body: String, source: String = ""): String {
        val t = "$title $body $source".lowercase()
        return when {
            listOf("security", "keamanan", "vulnerab", "prompt injection",
                "privacy", "privasi", "malware", "exploit").any { it in t } ->
                "Keamanan AI"
            listOf("agent", "agentic", "multi-agent", "a2a", "mcp",
                "tool calling", "autonomous").any { it in t } ->
                "Agentic AI"
            listOf("android", "kotlin", "jetpack", "compose", "gradle")
                .any { it in t } -> "Android/Kotlin"
            listOf("open source", "github", "gitlab", "repository",
                "repo ", "arxiv", "paper", "preprint").any { it in t } ->
                "Open Source"
            listOf("developer", "devtool", "sdk", "api", "framework",
                "coding", "programming", "software").any { it in t } ->
                "Developer Tools"
            else -> "Model AI"
        }
    }

    /** Skor relevansi Hermes/Suki Apps 0..100, deterministik. */
    fun relevance(title: String, body: String, source: String = ""): Int {
        val t = "$title $body $source".lowercase()
        var score = 10
        val weights = listOf(
            "agentic" to 28, "ai agent" to 26, "multi-agent" to 24,
            "a2a" to 22, "mcp" to 18, "tool calling" to 18,
            "android" to 16, "kotlin" to 16, "llm" to 14,
            "model" to 10, "open source" to 12, "github" to 10,
            "developer" to 8, "security" to 8, "arxiv" to 6
        )
        for ((word, w) in weights) if (word in t) score += w
        return score.coerceAtMost(100)
    }

    fun canonicalUrl(url: String): String {
        var u = url.trim().lowercase()
        u = u.substringBefore("#")
        val q = u.substringAfter("?", "")
        if (q.isNotEmpty()) {
            val kept = q.split("&")
                .filter { !it.startsWith("utm_") && !it.startsWith("ref=") }
                .sorted()
            u = u.substringBefore("?") +
                if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        }
        return u.trimEnd('/')
    }

    fun dedupe(items: List<KabarItem>): List<KabarItem> {
        val byKey = LinkedHashMap<String, KabarItem>()
        for (item in items) {
            if (item.title.isBlank() || item.url.isBlank()) continue
            val key = canonicalUrl(item.url).ifBlank {
                item.title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
            }
            val old = byKey[key]
            if (old == null ||
                item.relevance > old.relevance ||
                item.relevance == old.relevance && item.createdAt > old.createdAt
            ) {
                byKey[key] = item.copy(id = key)
            }
        }
        return byKey.values
            .sortedWith(
                compareByDescending<KabarItem> { it.createdAt }
                    .thenByDescending { it.relevance }
            )
            .take(MAX_ITEMS)
    }

    fun merge(existing: List<KabarItem>, fresh: List<KabarItem>): List<KabarItem> =
        dedupe(fresh + existing)

    fun search(
        items: List<KabarItem>,
        query: String,
        category: String = "Semua"
    ): List<KabarItem> {
        val q = query.trim().lowercase()
        return items.filter { item ->
            (category == "Semua" || item.category == category) &&
                (q.isEmpty() || q in item.title.lowercase() ||
                    q in item.body.lowercase() ||
                    q in item.source.lowercase() ||
                    q in item.category.lowercase())
        }
    }

    fun relativeTime(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return "waktu tidak diketahui"
        val diffMin = ((now - ts) / 60_000L).coerceAtLeast(0)
        return when {
            diffMin < 1 -> "baru saja"
            diffMin < 60 -> "$diffMin mnt lalu"
            diffMin < 24 * 60 -> "${diffMin / 60} jam lalu"
            diffMin < 7 * 24 * 60 -> "${diffMin / (24 * 60)} hari lalu"
            else -> SimpleDateFormat("d MMM yyyy", Locale("id", "ID"))
                .format(java.util.Date(ts))
        }
    }

    // ---------- parser RSS 2.0 + Atom (tanpa Android Xml) ----------

    fun parseFeed(
        xml: String,
        source: String,
        now: Long = System.currentTimeMillis(),
        limit: Int = 20
    ): List<KabarItem> {
        val blocks = Regex(
            "<(item|entry)\\b[^>]*>(.*?)</\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(xml).map { it.groupValues[2] }.toList()
        return blocks.mapNotNull { block ->
            val title = clean(tagText(block, "title"))
            val link = clean(tagText(block, "link")).ifBlank {
                Regex(
                    "<link\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']",
                    RegexOption.IGNORE_CASE
                ).find(block)?.groupValues?.get(1)?.trim().orEmpty()
            }.ifBlank { clean(tagText(block, "id")) }
            if (title.isBlank() || !link.startsWith("http")) return@mapNotNull null
            val body = clean(
                tagText(block, "description")
                    .ifBlank { tagText(block, "summary") }
                    .ifBlank { tagText(block, "content") }
            ).take(600)
            val dateText = tagText(block, "pubDate")
                .ifBlank { tagText(block, "published") }
                .ifBlank { tagText(block, "updated") }
                .ifBlank { tagText(block, "date") }
            KabarItem(
                id = canonicalUrl(link),
                source = source,
                title = title,
                body = body,
                url = link,
                category = classify(title, body, source),
                createdAt = parseDate(dateText) ?: now,
                relevance = relevance(title, body, source)
            )
        }.take(limit)
    }

    // ---------- parser JSON Hacker News Algolia ----------

    fun parseHackerNews(jsonText: String, limit: Int = 20): List<KabarItem> {
        val root = runCatching {
            Json.parseToJsonElement(jsonText).jsonObject
        }.getOrNull() ?: return emptyList()
        val hits = (root["hits"] as? JsonArray) ?: return emptyList()
        return hits.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = o.str("title").ifBlank { o.str("story_title") }
            val url = o.str("url").ifBlank {
                val id = o.str("objectID")
                if (id.isBlank()) "" else "https://news.ycombinator.com/item?id=$id"
            }
            if (title.isBlank() || url.isBlank()) return@mapNotNull null
            val points = o.str("points")
            val comments = o.str("num_comments")
            val body = listOf(
                o.str("story_text").let { clean(it) },
                if (points.isNotBlank()) "$points poin Hacker News" else "",
                if (comments.isNotBlank()) "$comments komentar" else ""
            ).filter { it.isNotBlank() }.joinToString(" · ").take(600)
            val created = o.str("created_at_i").toLongOrNull()
                ?.times(1000L)
                ?: parseDate(o.str("created_at"))
                ?: System.currentTimeMillis()
            KabarItem(
                id = canonicalUrl(url), source = "Hacker News",
                title = clean(title), body = body, url = url,
                category = classify(title, body, "Hacker News"),
                createdAt = created,
                relevance = relevance(title, body, "Hacker News")
            )
        }.take(limit)
    }

    // ---------- parser JSON GitHub Search Repositories ----------

    fun parseGitHubRepos(jsonText: String, limit: Int = 15): List<KabarItem> {
        val root = runCatching {
            Json.parseToJsonElement(jsonText).jsonObject
        }.getOrNull() ?: return emptyList()
        val items = (root["items"] as? JsonArray) ?: return emptyList()
        return items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o.str("full_name").ifBlank { o.str("name") }
            val url = o.str("html_url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            val desc = clean(o.str("description"))
            val lang = o.str("language")
            val stars = o.str("stargazers_count")
            val license = (o["license"] as? JsonObject)?.str("spdx_id").orEmpty()
            val body = listOf(
                desc,
                if (lang.isNotBlank()) "Bahasa: $lang" else "",
                if (stars.isNotBlank()) "★ $stars" else "",
                if (license.isNotBlank() && license != "NOASSERTION") {
                    "Lisensi: $license"
                } else ""
            ).filter { it.isNotBlank() }.joinToString(" · ").take(600)
            val title = "Repo: $name"
            KabarItem(
                id = canonicalUrl(url), source = "GitHub",
                title = title, body = body, url = url,
                category = classify(title, body, "GitHub"),
                createdAt = parseDate(o.str("pushed_at"))
                    ?: parseDate(o.str("updated_at"))
                    ?: System.currentTimeMillis(),
                relevance = relevance(title, body, "GitHub")
            )
        }.take(limit)
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun tagText(block: String, tag: String): String {
        val m = Regex(
            "<(?:[A-Za-z0-9_-]+:)?$tag\\b[^>]*>(.*?)</(?:[A-Za-z0-9_-]+:)?$tag>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(block) ?: return ""
        return m.groupValues[1]
            .replace(Regex("(?s)<!\\[CDATA\\[(.*?)]]>"), "$1")
            .trim()
    }

    fun clean(html: String): String {
        var t = html.replace(Regex("(?is)<[^>]+>"), " ")
        val entities = mapOf(
            "&amp;" to "&", "&lt;" to "<", "&gt;" to ">",
            "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'",
            "&nbsp;" to " ", "&#x27;" to "'", "&#8217;" to "’",
            "&#8211;" to "–", "&#8212;" to "—"
        )
        for ((k, v) in entities) t = t.replace(k, v)
        t = Regex("&#(\\d+);").replace(t) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: " "
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    fun parseDate(text: String): Long? {
        val t = text.trim()
        if (t.isBlank()) return null
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            runCatching {
                val f = SimpleDateFormat(pattern, Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                f.isLenient = false
                return f.parse(t)?.time
            }
        }
        return null
    }
}
