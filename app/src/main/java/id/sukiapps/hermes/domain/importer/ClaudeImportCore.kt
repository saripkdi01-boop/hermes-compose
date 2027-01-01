package id.sukiapps.hermes.domain.importer

import java.security.MessageDigest

/** Code83 — Impor Data Muse AI aditif: menambah, tidak mengganti. */
object ClaudeImportCore {
    data class Entry(val name: String, val text: String)
    data class Preview(val chats: Int, val memories: Int, val files: Int, val notes: Int, val rejected: Int, val accepted: List<Entry>)
    data class MergeResult(val added: Int, val duplicates: Int, val rejected: Int, val merged: List<Entry>)

    private val secretName = Regex("(?i)(keystore|\\.jks|\\.p12|\\.env|token|secret|credential|password|api[_-]?key)")
    private val secretBody = Regex("(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|sk-[A-Za-z0-9]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----)")

    fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun isRejected(e: Entry): Boolean =
        secretName.containsMatchIn(e.name) || secretBody.containsMatchIn(e.text) ||
            e.name.endsWith(".apk", true) || e.text.isBlank()

    fun preview(entries: List<Entry>): Preview {
        val ok = entries.filterNot { isRejected(it) }
        fun count(vararg keys: String) = ok.count { e -> keys.any { e.name.lowercase().contains(it) } }
        return Preview(
            chats = count("chat", "conversation", "transcript"),
            memories = count("memory", "memori", "MEMORY".lowercase()),
            files = ok.size,
            notes = count("note", "catatan", ".md"),
            rejected = entries.size - ok.size,
            accepted = ok
        )
    }

    /** Gabung aditif: lama utuh, baru ditambah, dedupe hash isi,
        konflik nama sama isi beda disimpan dua-duanya berpenanda. */
    fun merge(existing: List<Entry>, incoming: List<Entry>, source: String, date: String): MergeResult {
        val hashes = existing.map { hash(it.text) }.toMutableSet()
        val names = existing.map { it.name }.toMutableSet()
        val merged = existing.toMutableList()
        var added = 0; var dup = 0; var rejected = 0
        for (e in incoming) {
            if (isRejected(e)) { rejected++; continue }
            val h = hash(e.text)
            if (h in hashes) { dup++; continue }
            val name = if (e.name in names) "${e.name} [impor $source $date]" else e.name
            merged += Entry(name, e.text); hashes += h; names += name; added++
        }
        return MergeResult(added, dup, rejected, merged)
    }
}
