package id.sukiapps.hermes.domain.chat

import id.sukiapps.hermes.domain.core.HermesCoreNative
import java.io.File
import java.security.MessageDigest

/**
 * code81 v21.7 — mesin composer: Rust hermes-core bila native hidup,
 * fallback Kotlin perilaku sama (tes paritas vektor sama).
 * Estimasi token: ceil(karakter/4), dilabeli perkiraan di UI.
 * Secret tidak masuk Rust.
 */
object ComposerEngine {

    data class Stats(
        val tokens: Int, val words: Int, val chars: Int,
        val links: Int, val code: Int, val mentions: Int, val shortcuts: Int
    )

    fun stats(text: String): Stats {
        HermesCoreNative.composerStats(text)?.let { raw ->
            val p = raw.split("|").mapNotNull { it.toIntOrNull() }
            if (p.size == 7) return Stats(p[0], p[1], p[2], p[3], p[4], p[5], p[6])
        }
        val spans = spans(text)
        fun count(kind: String) = spans.count { it.third == kind }
        return Stats(
            estimateTokens(text), wordCount(text), text.codePointCount(0, text.length),
            count("link"), count("code"), count("mention"), count("shortcut")
        )
    }

    fun estimateTokens(text: String): Int {
        val chars = text.codePointCount(0, text.length)
        return if (chars == 0) 0 else (chars + 3) / 4
    }

    fun wordCount(text: String): Int =
        text.split(Regex("\\s+")).count { it.isNotBlank() }

    /** Span "start:end:kind" indeks karakter (code point). */
    fun spans(text: String): List<Triple<Int, Int, String>> {
        HermesCoreNative.composerSpans(text)?.let { raw ->
            if (raw.isBlank()) return emptyList()
            return raw.lines().mapNotNull { line ->
                val p = line.split(":")
                if (p.size == 3) Triple(p[0].toIntOrNull() ?: return@mapNotNull null,
                    p[1].toIntOrNull() ?: return@mapNotNull null, p[2]) else null
            }
        }
        return fallbackSpans(text)
    }

    private fun fallbackSpans(text: String): List<Triple<Int, Int, String>> {
        val chars = text.codePoints().toArray()
        val out = mutableListOf<Triple<Int, Int, String>>()
        fun str(from: Int) = String(chars, from, chars.size - from)
        var i = 0
        while (i < chars.size) {
            val rest = str(i)
            when {
                rest.startsWith("```") && rest.indexOf("```", 3) >= 0 -> {
                    val end = rest.indexOf("```", 3) + 3
                    val len = rest.substring(0, end).codePointCount(0, end)
                    out += Triple(i, i + len, "code"); i += len
                }
                chars[i] == '`'.code && rest.indexOf('`', 1) >= 0 -> {
                    val end = rest.indexOf('`', 1) + 1
                    val len = rest.substring(0, end).codePointCount(0, end)
                    out += Triple(i, i + len, "code"); i += len
                }
                rest.startsWith("**") && rest.indexOf("**", 2) >= 0 -> {
                    val end = rest.indexOf("**", 2) + 2
                    val len = rest.substring(0, end).codePointCount(0, end)
                    out += Triple(i, i + len, "bold"); i += len
                }
                rest.startsWith("http://") || rest.startsWith("https://") -> {
                    val len = rest.takeWhile { !it.isWhitespace() }
                        .let { it.codePointCount(0, it.length) }
                    out += Triple(i, i + len, "link"); i += len
                }
                (i == 0 || Character.isWhitespace(chars[i - 1])) &&
                    (chars[i] == '@'.code || chars[i] == '/'.code) -> {
                    var len = 1
                    while (i + len < chars.size &&
                        (Character.isLetterOrDigit(chars[i + len]) ||
                            chars[i + len] == '_'.code || chars[i + len] == '-'.code)
                    ) len++
                    if (len > 1) {
                        out += Triple(i, i + len,
                            if (chars[i] == '@'.code) "mention" else "shortcut")
                        i += len
                    } else i++
                }
                else -> i++
            }
        }
        return out
    }

    fun expandShortcut(text: String, table: List<Pair<String, String>>): String {
        val encoded = table.joinToString("\n") { (t, b) ->
            t + "\t" + b.replace("\n", "\\n")
        }
        HermesCoreNative.composerExpand(text, encoded)?.let { return it }
        val trimmed = text.trim()
        if (!trimmed.startsWith("/")) return text
        val parts = trimmed.removePrefix("/").split(Regex("\\s+"), limit = 2)
        val body = table.firstOrNull { it.first.equals(parts[0], true) }?.second
            ?: return text
        val rest = parts.getOrNull(1).orEmpty()
        return if (rest.isBlank()) body else body + "\n\n" + rest
    }

    fun searchMentions(query: String, names: List<String>): List<String> {
        HermesCoreNative.composerMentions(query, names.joinToString(","))
            ?.let { return if (it.isBlank()) emptyList() else it.split(",") }
        val q = query.trim().removePrefix("@").lowercase()
        val prefix = names.filter { q.isEmpty() || it.lowercase().startsWith(q) }
        val substr = names.filter {
            it !in prefix && it.lowercase().contains(q)
        }
        return (prefix + substr).take(8)
    }

    fun searchHistory(query: String, corpus: List<Pair<String, String>>): List<String> {
        val encoded = corpus.joinToString("\n") { (id, t) ->
            id + "\t" + t.replace("\n", " ")
        }
        HermesCoreNative.composerHistorySearch(query, encoded)
            ?.let { return if (it.isBlank()) emptyList() else it.split(",") }
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return corpus.map { (id, t) ->
            id to words.sumOf { w -> t.lowercase().split(w).size - 1 }
        }.filter { it.second > 0 }.sortedByDescending { it.second }
            .take(20).map { it.first }
    }

    fun draftEncode(text: String): String =
        HermesCoreNative.composerDraftEncode(text) ?: run {
            val hex = MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            "HERMESDRAFT1\n$hex\n$text"
        }

    fun draftDecode(payload: String): String? {
        if (HermesCoreNative.available) {
            return HermesCoreNative.composerDraftDecode(payload)
        }
        val parts = payload.split("\n", limit = 3)
        if (parts.size < 3 || parts[0] != "HERMESDRAFT1") return null
        val hex = MessageDigest.getInstance("SHA-256")
            .digest(parts[2].toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return if (hex == parts[1]) parts[2] else null
    }

    /** Draft atomik per percakapan: tulis temp lalu rename. */
    fun saveDraft(dir: File, conversationKey: String, text: String) {
        runCatching {
            dir.mkdirs()
            val safe = conversationKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val tmp = File(dir, "draft-$safe.tmp")
            val dst = File(dir, "draft-$safe.txt")
            if (text.isBlank()) {
                tmp.delete(); dst.delete(); return
            }
            tmp.writeText(draftEncode(text))
            if (!tmp.renameTo(dst)) {
                dst.writeText(draftEncode(text)); tmp.delete()
            }
        }
    }

    fun loadDraft(dir: File, conversationKey: String): String {
        val safe = conversationKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val dst = File(dir, "draft-$safe.txt")
        if (!dst.exists()) return ""
        return runCatching { draftDecode(dst.readText()) }.getOrNull().orEmpty()
    }

    /** 0 aman, 1 besar >10MB, 2 sangat besar. */
    fun attachmentWarning(sizeBytes: Long, kind: String): Int {
        HermesCoreNative.composerAttachmentWarning(sizeBytes, kind)?.let { return it }
        val mb = 1024L * 1024
        val huge = if (kind.equals("VIDEO", true)) 100 * mb else 50 * mb
        return when {
            sizeBytes > huge -> 2
            sizeBytes > 10 * mb -> 1
            else -> 0
        }
    }

    /** Riwayat undo/redo; state ter-encode sama dengan Rust. */
    class EditHistory {
        var state: String = ""
            private set
        val canUndo: Boolean get() = index() > 0
        val canRedo: Boolean get() = index() < entries().size - 1
        private fun index(): Int =
            state.substringBefore("\u001E").toIntOrNull() ?: 0
        private fun entries(): List<String> {
            val e = state.substringAfter("\u001E", "")
                .substringBefore("|")
            return if (e.isEmpty()) emptyList() else e.split("\u001F")
        }
        private fun op(op: Int, value: String): String {
            val rawState = state.substringBefore("|")
            val result = HermesCoreNative.composerHistoryOp(rawState, op, value)
                ?: fallbackHistoryOp(rawState, op, value)
            state = result
            return result.substringAfter("|", "")
        }
        fun push(value: String) { op(0, value) }
        fun undo(): String = op(1, "")
        fun redo(): String = op(2, "")
    }

    fun fallbackHistoryOp(state: String, op: Int, value: String): String {
        var index = state.substringBefore("\u001E").toIntOrNull() ?: 0
        var entries = state.substringAfter("\u001E", "")
            .let { if (it.isEmpty()) mutableListOf() else it.split("\u001F").toMutableList() }
        when (op) {
            0 -> {
                entries = entries.take((index + 1).coerceAtLeast(0)).toMutableList()
                if (entries.lastOrNull() != value) entries.add(value)
                if (entries.size > 50) entries = entries.drop(entries.size - 50).toMutableList()
                index = entries.size - 1
            }
            1 -> index = (index - 1).coerceAtLeast(0)
            2 -> index = (index + 1).coerceAtMost(entries.size - 1).coerceAtLeast(0)
        }
        if (entries.isEmpty()) return "0\u001E|"
        index = index.coerceIn(0, entries.size - 1)
        return "$index\u001E" + entries.joinToString("\u001F") + "|" + entries[index]
    }
}
