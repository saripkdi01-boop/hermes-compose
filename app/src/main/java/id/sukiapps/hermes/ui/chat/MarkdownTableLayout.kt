package id.sukiapps.hermes.ui.chat

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TableCellAlignment { LEFT, CENTER, RIGHT }

/** Helper murni layout tabel Markdown ala spreadsheet. */
object MarkdownTableLayout {

    fun columnWidthsDp(
        headers: List<String>,
        rows: List<List<String>>,
        availableDp: Int
    ): List<Int> {
        if (headers.isEmpty()) return emptyList()
        val available = availableDp.coerceAtLeast(240)
        val desired = headers.indices.map { col ->
            val cells = rows.mapNotNull { it.getOrNull(col) }
            val longest = max(
                headers[col].length,
                cells.maxOfOrNull { it.length } ?: 0
            )
            val alignment = alignmentForColumn(headers[col], cells)
            val firstIsNumber = col == 0 && (headers[col].trim() in setOf("#", "No", "No.", "Nomor") ||
                cells.all { it.isBlank() || it.trim().all(Char::isDigit) })
            val minWidth = when {
                firstIsNumber -> 52
                col == 0 && headers.size > 1 -> 104
                alignment == TableCellAlignment.RIGHT -> 92
                else -> 104
            }
            val maxWidth = when {
                firstIsNumber -> 72
                alignment == TableCellAlignment.RIGHT -> 148
                col == 0 -> 190
                else -> 252
            }
            // Perkiraan kasar 13sp: teks panjang butuh kolom lebih lebar,
            // tetapi dibatasi agar satu sel tidak menguasai bubble.
            (if (firstIsNumber) 44 + longest * 4 else 72 + longest * 3).coerceIn(minWidth, maxWidth)
        }.toMutableList()

        val total = desired.sum()
        if (total <= available) {
            // Lebarkan kolom teks terpanjang agar tabel memenuhi bubble.
            var extra = available - total
            val order = desired.indices.sortedByDescending { col ->
                rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0
            }
            for (col in order) {
                if (extra <= 0) break
                val cap = if (col == 0) 210 else 280
                val add = min(extra, cap - desired[col]).coerceAtLeast(0)
                desired[col] += add
                extra -= add
            }
            return desired
        }

        if (headers.size <= 2) {
            // Dua kolom harus muat di HP sempit tanpa scroll: kecilkan
            // proporsional, teks wrap di dalam sel.
            val scale = available.toFloat() / total.toFloat()
            val scaled = desired.map { max(104, (it * scale).roundToInt()) }
                .toMutableList()
            var diff = available - scaled.sum()
            var idx = scaled.lastIndex
            while (diff != 0 && scaled.isNotEmpty()) {
                val step = if (diff > 0) 1 else -1
                if (scaled[idx] + step >= 96) {
                    scaled[idx] += step
                    diff -= step
                }
                idx = if (idx == 0) scaled.lastIndex else idx - 1
                if (scaled.all { it <= 96 } && diff < 0) break
            }
            return scaled
        }

        // Banyak kolom: pertahankan lebar terbaca, scroll horizontal
        // hanya di dalam tabel/bubble.
        return desired
    }

    fun alignmentForColumn(header: String, cells: List<String>): TableCellAlignment {
        val values = cells.map { it.trim() }.filter { it.isNotEmpty() }
        if (values.isEmpty()) return TableCellAlignment.LEFT
        val numeric = values.count { isNumericLike(it) }
        if (numeric >= max(1, (values.size * 2 + 2) / 3)) {
            return TableCellAlignment.RIGHT
        }
        val dates = values.count { isDateLike(it) }
        if (dates >= max(1, (values.size * 2 + 2) / 3)) {
            return TableCellAlignment.CENTER
        }
        val shortCodes = values.count { it.length <= 12 && !it.contains(' ') }
        if (header.length <= 14 && shortCodes == values.size && values.size > 1) {
            return TableCellAlignment.CENTER
        }
        return TableCellAlignment.LEFT
    }

    fun isNumericLike(raw: String): Boolean {
        val s = raw.trim()
            .removePrefix("Rp").removePrefix("rp")
            .removePrefix("$").removePrefix("€").removePrefix("£")
            .trim().removeSuffix("%").trim()
        if (s.isEmpty()) return false
        // 1.234,56 / 1,234.56 / -42 / (1.000) / 12,5
        return s.matches(
            Regex("^[+-]?\\(?\\d{1,3}([.,]\\d{3})*([.,]\\d+)?\\)?$")
        ) || s.matches(Regex("^[+-]?\\d+([.,]\\d+)?$"))
    }

    fun isDateLike(raw: String): Boolean {
        val s = raw.trim()
        return s.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) ||
            s.matches(Regex("^\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}$")) ||
            s.matches(Regex("^\\d{1,2}\\s+[A-Za-z]{3,9}\\s+\\d{4}$"))
    }

    /** TSV siap tempel ke Excel/Google Sheets. */
    fun toTsv(headers: List<String>, rows: List<List<String>>): String {
        fun clean(value: String): String = value
            .replace("\t", " ")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
        return buildString {
            append(headers.joinToString("\t") { clean(it) })
            for (row in rows) {
                append('\n')
                append(headers.indices.joinToString("\t") { clean(row.getOrElse(it) { "" }) })
            }
        }
    }
}
