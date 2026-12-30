package id.sukiapps.hermes.domain.memory

/**
 * Memory v2 (Fase 1, 30 Des 2026) — logika murni:
 * pisah MEMORY (fakta proyek/aplikasi) vs USER (preferensi user),
 * cap ukuran per bagian, snapshot, edit/hapus per entri.
 * Penyimpanan file tetap lapisan data (AgentFiles/memory.md);
 * format entri: satu baris "- teks" per entri di bawah heading.
 */
enum class MemorySection { MEMORY, USER }

data class MemoryDoc(
    val memory: List<String> = emptyList(),
    val user: List<String> = emptyList()
) {
    fun entries(section: MemorySection): List<String> =
        if (section == MemorySection.MEMORY) memory else user
}

object MemoryV2 {
    const val MAX_ENTRIES_PER_SECTION = 100
    const val MAX_ENTRY_CHARS = 500
    const val MAX_TOTAL_CHARS = 20_000

    fun parse(markdown: String): MemoryDoc {
        var section = MemorySection.MEMORY
        val mem = ArrayList<String>()
        val usr = ArrayList<String>()
        for (raw in markdown.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("## USER", ignoreCase = true) ->
                    section = MemorySection.USER
                line.startsWith("## MEMORY", ignoreCase = true) ->
                    section = MemorySection.MEMORY
                line.startsWith("- ") -> {
                    val entry = line.removePrefix("- ").trim()
                        .take(MAX_ENTRY_CHARS)
                    if (entry.isNotBlank()) {
                        if (section == MemorySection.MEMORY) mem += entry
                        else usr += entry
                    }
                }
            }
        }
        return MemoryDoc(mem, usr)
    }

    fun render(doc: MemoryDoc): String = buildString {
        append("## MEMORY\n")
        doc.memory.forEach { append("- $it\n") }
        append("\n## USER\n")
        doc.user.forEach { append("- $it\n") }
    }

    /** Tambah entri dengan dedup + cap (tertua keluar, tercatat). */
    fun add(doc: MemoryDoc, section: MemorySection, entry: String): MemoryDoc {
        val clean = entry.replace(Regex("\\s+"), " ").trim()
            .take(MAX_ENTRY_CHARS)
        if (clean.isBlank()) return doc
        fun updated(list: List<String>): List<String> {
            if (list.any { it.equals(clean, ignoreCase = true) }) return list
            return (list + clean).takeLast(MAX_ENTRIES_PER_SECTION)
        }
        val next = if (section == MemorySection.MEMORY)
            doc.copy(memory = updated(doc.memory))
        else doc.copy(user = updated(doc.user))
        return enforceTotalCap(next)
    }

    fun edit(
        doc: MemoryDoc, section: MemorySection, index: Int, newText: String
    ): MemoryDoc {
        val clean = newText.trim().take(MAX_ENTRY_CHARS)
        if (clean.isBlank()) return doc
        fun updated(list: List<String>) =
            if (index in list.indices) list.toMutableList()
                .also { it[index] = clean } else list
        return if (section == MemorySection.MEMORY)
            doc.copy(memory = updated(doc.memory))
        else doc.copy(user = updated(doc.user))
    }

    fun delete(doc: MemoryDoc, section: MemorySection, index: Int): MemoryDoc {
        fun updated(list: List<String>) =
            if (index in list.indices) list.filterIndexed { i, _ -> i != index }
            else list
        return if (section == MemorySection.MEMORY)
            doc.copy(memory = updated(doc.memory))
        else doc.copy(user = updated(doc.user))
    }

    /** Snapshot = render saat ini (untuk backup/rollback manual). */
    fun snapshot(doc: MemoryDoc): String = render(doc)

    private fun enforceTotalCap(doc: MemoryDoc): MemoryDoc {
        var current = doc
        while (render(current).length > MAX_TOTAL_CHARS &&
            (current.memory.isNotEmpty() || current.user.isNotEmpty())
        ) {
            current = if (current.memory.size >= current.user.size &&
                current.memory.isNotEmpty()
            ) current.copy(memory = current.memory.drop(1))
            else current.copy(user = current.user.drop(1))
        }
        return current
    }
}
