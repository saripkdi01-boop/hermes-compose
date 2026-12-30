package id.sukiapps.hermes.domain.runtime

/** v7.4 Riset Web terstruktur. Murni, dites JVM. Data tak terverifikasi ditandai. */

data class ResearchRow(
    val name: String = "",
    val developer: String = "",
    val location: String = "",
    val price: String = "",
    val units: String = "",
    val source: String,
    val checkedAt: Long = System.currentTimeMillis(),
    val status: String = "BELUM_TERVERIFIKASI",
    val note: String = ""
)

object ResearchCore {
    val columns = listOf(
        "Nama perumahan", "Pengembang", "Alamat/Lokasi", "Harga",
        "Jumlah unit", "Sumber", "Tanggal diperiksa", "Status verifikasi"
    )

    fun parseUrls(text: String, max: Int = 10): List<String> =
        Regex("""https?://[^\s,;]+""").findAll(text)
            .map { it.value.trimEnd('.', ')', ']') }
            .distinct().take(max).toList()

    fun dedupe(rows: List<ResearchRow>): List<ResearchRow> =
        rows.distinctBy { it.source.trim().lowercase() }

    /** Ekstrak heuristik jujur: hanya yang benar-benar ada di teks. */
    fun extractHousing(
        title: String, text: String, source: String,
        checkedAt: Long = System.currentTimeMillis()
    ): ResearchRow {
        val clean = text.replace(Regex("\\s+"), " ")
        fun find(vararg patterns: String): String {
            for (p in patterns) {
                val m = Regex(p, RegexOption.IGNORE_CASE).find(clean)
                if (m != null) return m.groupValues.getOrElse(1) { m.value }
                    .trim().take(120)
            }
            return ""
        }
        return ResearchRow(
            name = title.trim().take(120),
            developer = find(
                """(?:pengembang|developer|oleh)\s*[:\-]?\s*(PT\.?\s+[A-Za-z0-9 .&]{3,60})""",
                """(PT\.?\s+[A-Z][A-Za-z0-9 .&]{3,50})"""
            ),
            location = find(
                """(?:alamat|lokasi)\s*[:\-]\s*([^.;]{5,120})""",
                """(Jl\.?\s+[^.;]{5,100}Kendari[^.;]{0,40})""",
                """(Kec\.?\s+[A-Za-z ]{3,40},?\s*Kendari)"""
            ),
            price = find(
                """(Rp\.?\s*[\d.,]+\s*(?:juta|jt|miliar|M)?)""",
                """(?:harga)\s*[:\-]?\s*([\d.,]+\s*(?:juta|jt))"""
            ),
            units = find(
                """(\d[\d.,]*)\s*(?:unit|rumah|kavling)""",
                """(?:jumlah unit|total unit)\s*[:\-]?\s*(\d[\d.,]*)"""
            ),
            source = source,
            checkedAt = checkedAt,
            status = "BELUM_TERVERIFIKASI",
            note = clean.take(240)
        )
    }

    private fun csvCell(v: String): String =
        "\"" + v.replace("\"", "\"\"").replace("\n", " ") + "\""

    private fun date(ms: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(ms))

    fun toCsv(rows: List<ResearchRow>): String = buildString {
        appendLine(columns.joinToString(",") { csvCell(it) })
        dedupe(rows).forEach { r ->
            appendLine(listOf(
                r.name, r.developer, r.location, r.price, r.units,
                r.source, date(r.checkedAt), r.status
            ).joinToString(",") { csvCell(it) })
        }
    }.trim()

    fun toMarkdown(rows: List<ResearchRow>): String = buildString {
        appendLine("| " + columns.joinToString(" | ") + " |")
        appendLine("|" + columns.joinToString("|") { "---" } + "|")
        dedupe(rows).forEach { r ->
            fun c(v: String) = v.replace("|", "\\|").replace("\n", " ")
                .ifBlank { "-" }
            appendLine("| ${c(r.name)} | ${c(r.developer)} | " +
                "${c(r.location)} | ${c(r.price)} | ${c(r.units)} | " +
                "[sumber](${r.source}) | ${date(r.checkedAt)} | ${c(r.status)} |")
        }
    }.trim()

    /** Diff snapshot: baris baru/berubah, sorot harga/stok. */
    fun diffSnapshot(oldText: String, newText: String): List<String> {
        fun lines(t: String) = t.lineSequence()
            .map { it.trim() }.filter { it.length >= 4 }.toSet()
        val oldLines = lines(oldText)
        val changed = lines(newText) - oldLines
        return changed.sortedWith(
            compareByDescending<String> {
                Regex("(?i)harga|rp\\.|stok|unit|tersedia|sold|terjual")
                    .containsMatchIn(it)
            }.thenBy { it }
        ).take(50)
    }

    fun filter(rows: List<ResearchRow>, query: String): List<ResearchRow> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return rows
        return rows.filter { r ->
            listOf(r.name, r.developer, r.location, r.price, r.status, r.source)
                .any { q in it.lowercase() }
        }
    }
}
