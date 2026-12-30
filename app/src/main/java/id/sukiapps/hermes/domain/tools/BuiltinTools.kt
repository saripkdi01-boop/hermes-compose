package id.sukiapps.hermes.domain.tools

import java.io.File
import kotlin.math.abs

/** Kalkulator aritmetika aman: parser rekursif, tanpa eval/script. */
object SafeCalculator {
    private const val MAX_LENGTH = 200

    fun evaluate(expression: String): Result<Double> = runCatching {
        val src = expression.trim().replace(',', '.')
        require(src.isNotEmpty()) { "Ekspresi kosong." }
        require(src.length <= MAX_LENGTH) { "Ekspresi terlalu panjang (maks $MAX_LENGTH karakter)." }
        require(src.all { it.isDigit() || it in ".+-*/%() \t" }) {
            "Ekspresi hanya boleh berisi angka dan operator + - * / % ( )."
        }
        val parser = Parser(src)
        val value = parser.parseExpression()
        parser.skipSpaces()
        require(parser.atEnd()) { "Ekspresi tidak valid di posisi ${parser.pos + 1}." }
        require(value.isFinite()) { "Hasil tidak hingga." }
        value
    }

    fun format(value: Double): String {
        val rounded = kotlin.math.round(value)
        val tolerance = maxOf(1e-9, abs(value) * 1e-12)
        if (abs(value - rounded) <= tolerance && abs(rounded) < 9e15) {
            return groupThousands(rounded.toLong())
        }
        val plain = "%.10f".format(java.util.Locale.US, value)
            .trimEnd('0').trimEnd('.')
        val parts = plain.split(".")
        return groupThousands(parts[0].toLongOrNull() ?: 0L) +
            if (parts.size > 1) "," + parts[1] else ""
    }

    private fun groupThousands(value: Long): String {
        val sign = if (value < 0) "-" else ""
        val digits = abs(value).toString()
        return sign + digits.reversed().chunked(3).joinToString(".").reversed()
    }

    private class Parser(private val src: String) {
        var pos = 0
        fun atEnd() = pos >= src.length
        fun skipSpaces() { while (!atEnd() && src[pos].isWhitespace()) pos++ }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipSpaces()
                if (atEnd()) return value
                when (src[pos]) {
                    '+' -> { pos++; value += parseTerm() }
                    '-' -> { pos++; value -= parseTerm() }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (true) {
                skipSpaces()
                if (atEnd()) return value
                when (src[pos]) {
                    '*' -> { pos++; value *= parseFactor() }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        require(divisor != 0.0) { "Pembagian dengan nol." }
                        value /= divisor
                    }
                    '%' -> {
                        pos++
                        val divisor = parseFactor()
                        require(divisor != 0.0) { "Modulo dengan nol." }
                        value %= divisor
                    }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double {
            skipSpaces()
            require(!atEnd()) { "Ekspresi berakhir tiba-tiba." }
            return when (val c = src[pos]) {
                '+' -> { pos++; parseFactor() }
                '-' -> { pos++; -parseFactor() }
                '(' -> {
                    pos++
                    val value = parseExpression()
                    skipSpaces()
                    require(!atEnd() && src[pos] == ')') { "Kurung tutup hilang." }
                    pos++
                    value
                }
                else -> {
                    require(c.isDigit() || c == '.') { "Karakter tidak valid: $c" }
                    val start = pos
                    var dots = 0
                    while (!atEnd() && (src[pos].isDigit() || src[pos] == '.')) {
                        if (src[pos] == '.') dots++
                        pos++
                    }
                    require(dots <= 1) { "Angka desimal tidak valid." }
                    src.substring(start, pos).toDoubleOrNull()
                        ?: throw IllegalArgumentException("Angka tidak valid.")
                }
            }
        }
    }
}

/** Guard file .md agent: hanya nama file polos di folder agent. */
object AgentFileGuard {
    private val allowedName = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*\\.md$")

    fun isAllowedName(name: String): Boolean =
        allowedName.matches(name) && !name.contains("..")

    fun resolve(baseDir: File, name: String): File? {
        if (!isAllowedName(name)) return null
        val base = runCatching { baseDir.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { File(base, name).canonicalFile }.getOrNull() ?: return null
        return target.takeIf { it.parentFile == base }
    }
}

/** Pencarian cuplikan memory lokal murni (tanpa Android), mudah dites. */
object MemoryRecall {
    data class Hit(val source: String, val snippet: String, val score: Int)

    fun search(
        docs: List<Pair<String, String>>,
        query: String,
        limit: Int = 5
    ): List<Hit> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}_-]+"))
            .filter { it.length >= 2 }
            .distinct()
        if (terms.isEmpty()) return emptyList()
        val hits = ArrayList<Hit>()
        for ((source, text) in docs) {
            val paragraphs = text.split(Regex("\\n\\s*\\n"))
                .map { it.trim() }.filter { it.isNotEmpty() }
            for (paragraph in paragraphs) {
                val lower = paragraph.lowercase()
                var score = 0
                for (term in terms) {
                    var from = 0
                    while (true) {
                        val idx = lower.indexOf(term, from)
                        if (idx < 0) break
                        score++
                        from = idx + term.length
                    }
                }
                if (score > 0) {
                    hits += Hit(source, paragraph.replace(Regex("\\s+"), " ").take(600), score)
                }
            }
        }
        return hits.sortedWith(
            compareByDescending<Hit> { it.score }.thenBy { it.source }
        ).take(limit.coerceIn(1, 10))
    }

    fun format(hits: List<Hit>): String =
        hits.joinToString("\n\n") { "[${it.source}] ${it.snippet}" }
}
