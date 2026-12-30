package id.sukiapps.hermes.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

/**
 * Renderer markdown ringan untuk chat — dirancang untuk streaming incremental:
 * parse() dipanggil ulang tiap token masuk; kompleksitas linear terhadap
 * panjang teks dan tanpa cache global (aman untuk recomposition).
 *
 * Mendukung: heading (#), bold (**), italic (*), inline code (`),
 * code block (```), list (-, *, 1.), quote (>), tabel (| a | b |),
 * link [t](url) → t + anotasi URL agar bisa di-tap (buka browser).
 */
object Markdown {

    sealed interface Block {
        data class Paragraph(val text: AnnotatedString) : Block
        data class Heading(val level: Int, val text: AnnotatedString) : Block
        data class Code(val language: String, val code: String) : Block
        data class ListBlock(val items: List<AnnotatedString>, val ordered: Boolean) : Block
        data class Quote(val text: AnnotatedString) : Block
        data class Table(
            val headers: List<AnnotatedString>,
            val rows: List<List<AnnotatedString>>
        ) : Block
    }

    fun parseBlocks(
        src: String,
        linkColor: Color = Color(0xFF4DD0E1)
    ): List<Block> {
        val blocks = mutableListOf<Block>()
        val lines = src.split("\n")
        var i = 0
        val para = StringBuilder()
        fun flushPara() {
            if (para.isNotEmpty()) {
                blocks.add(Block.Paragraph(inline(para.toString().trim(), linkColor)))
                para.clear()
            }
        }
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trimStart()
            when {
                t.startsWith("```") -> {
                    flushPara()
                    val lang = t.removePrefix("```").trim().take(24)
                    val code = StringBuilder()
                    i++
                    var closed = false
                    while (i < lines.size) {
                        if (lines[i].trimStart().startsWith("```")) {
                            closed = true
                            break
                        }
                        code.append(lines[i]).append('\n')
                        i++
                    }
                    // Fence belum ditutup (streaming) → tetap render sebagai kode.
                    blocks.add(Block.Code(lang, code.toString().trimEnd('\n')))
                    if (!closed) {
                        i = lines.size // sisa teks sudah masuk kode
                    }
                }
                t.matches(Regex("#{1,6}\\s.*")) -> {
                    flushPara()
                    val level = t.takeWhile { it == '#' }.length
                    blocks.add(
                        Block.Heading(
                            level,
                            inline(t.drop(level).trim(), linkColor)
                        )
                    )
                }
                t.startsWith(">") -> {
                    flushPara()
                    blocks.add(Block.Quote(inline(t.removePrefix(">").trim(), linkColor)))
                }
                // v10: tabel markdown — baris berurutan diawali '|'.
                t.startsWith("|") -> {
                    flushPara()
                    val tblLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        tblLines.add(lines[i].trim())
                        i++
                    }
                    val table = parseTable(tblLines, linkColor)
                    if (table != null) {
                        blocks.add(table)
                    } else {
                        // Bukan tabel valid → teks mentah utuh, jangan digeser.
                        blocks.add(Block.Code("tabel-mentah", tblLines.joinToString("\n")))
                    }
                    continue
                }
                t.matches(Regex("([-*+]\\s|\\d+[.)]\\s).*")) -> {
                    flushPara()
                    val items = mutableListOf<AnnotatedString>()
                    var ordered = false
                    while (i < lines.size) {
                        val lt = lines[i].trimStart()
                        val mBullet = Regex("^[-*+]\\s+(.*)").find(lt)
                        val mNum = Regex("^\\d+[.)]\\s+(.*)").find(lt)
                        if (mBullet != null) {
                            items.add(inline(mBullet.groupValues[1], linkColor))
                            i++
                        } else if (mNum != null) {
                            ordered = true
                            items.add(inline(mNum.groupValues[1], linkColor))
                            i++
                        } else break
                    }
                    blocks.add(Block.ListBlock(items, ordered))
                    continue
                }
                t.isBlank() -> flushPara()
                isCodeLikeLine(t) -> {
                    flushPara()
                    val code = StringBuilder()
                    while (i < lines.size && lines[i].isNotBlank() &&
                        (isCodeLikeLine(lines[i].trimStart()) || code.isNotEmpty() &&
                            lines[i].trimStart().startsWith(")"))) {
                        code.append(lines[i]).append('\n'); i++
                        if (!isCodeLikeLine(lines.getOrNull(i)?.trimStart().orEmpty()) &&
                            !lines.getOrNull(i)?.trimStart().orEmpty().startsWith(")")) break
                    }
                    blocks.add(Block.Code("sql", code.toString().trimEnd('\n')))
                    continue
                }
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(t)
                }
            }
            i++
        }
        flushPara()
        return blocks
    }

    /** Inline spans: `code`, **bold**, *italic*, link → teks + anotasi URL. */
    fun inline(
        src: String,
        linkColor: Color = Color(0xFF4DD0E1)
    ): AnnotatedString = buildAnnotatedString {
        appendInline(src, 0, src.length, linkColor)
    }

    private fun AnnotatedString.Builder.appendInline(
        s: String,
        from: Int,
        to: Int,
        linkColor: Color
    ) {
        var i = from
        while (i < to) {
            when {
                s.startsWith("**", i) -> {
                    val end = s.indexOf("**", i + 2)
                    if (end in (i + 2) until to) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        appendInline(s, i + 2, end, linkColor)
                        pop()
                        i = end + 2
                    } else {
                        append(s[i]); i++
                    }
                }
                s.startsWith("__", i) -> {
                    val end = s.indexOf("__", i + 2)
                    if (end in (i + 2) until to) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        appendInline(s, i + 2, end, linkColor)
                        pop()
                        i = end + 2
                    } else {
                        append(s[i]); i++
                    }
                }
                s[i] == '`' -> {
                    val end = s.indexOf('`', i + 1)
                    if (end in (i + 1) until to) {
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                background = Color(0x33000000)
                            )
                        )
                        append(s.substring(i + 1, end))
                        pop()
                        i = end + 1
                    } else {
                        append(s[i]); i++
                    }
                }
                s[i] == '*' || (s[i] == '_' && (i == from || !s[i-1].isLetterOrDigit())) -> {
                    val c = s[i]
                    val end = s.indexOf(c, i + 1)
                    if (end in (i + 1) until to) {
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        appendInline(s, i + 1, end, linkColor)
                        pop()
                        i = end + 1
                    } else {
                        append(s[i]); i++
                    }
                }
                s[i] == '[' -> {
                    val mid = s.indexOf("](", i)
                    if (mid > i) {
                        val close = s.indexOf(')', mid + 2)
                        if (close > mid) {
                            // v10: URL disimpan sebagai anotasi agar bisa di-tap
                            // (MarkdownText membuka browser eksternal).
                            val url = s.substring(mid + 2, close)
                            val annStart = length
                            pushStyle(
                                SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                            appendInline(s, i + 1, mid, linkColor)
                            pop()
                            if (url.isNotBlank()) {
                                addStringAnnotation(
                                    tag = "URL",
                                    annotation = url,
                                    start = annStart,
                                    end = length
                                )
                            }
                            i = close + 1
                            continue
                        }
                    }
                    append(s[i]); i++
                }
                else -> {
                    append(s[i]); i++
                }
            }
        }
    }

    /**
     * v10: parse tabel markdown sederhana.
     * Format valid: baris header '| a | b |', baris pemisah '|---|---|',
     * lalu baris data. Kembalikan null bila bukan tabel valid.
     */
    private fun isCodeLikeLine(t: String): Boolean {
        val u = t.uppercase()
        return u.startsWith("CREATE TABLE") || u.startsWith("INSERT INTO") ||
            u.startsWith("ALTER TABLE") || u.startsWith("DROP TABLE") ||
            u.startsWith("SELECT ") && u.contains(" FROM ")
    }

    private fun splitTableCells(raw: String): List<String> {
        var s = raw.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val out = mutableListOf<String>(); val cur = StringBuilder(); var i = 0
        while (i < s.length) {
            when {
                s.startsWith("\\|", i) -> { cur.append('|'); i += 2 }
                s[i] == '|' -> { out += cur.toString().trim(); cur.clear(); i++ }
                else -> { cur.append(s[i]); i++ }
            }
        }
        out += cur.toString().trim()
        return out
    }

    /** Normalisasi murni untuk tes: buang baris kosong/pemisah, samakan sel. */
    internal fun normalizeTableRows(lines: List<String>): Pair<List<String>, List<List<String>>>? {
        if (lines.size < 2) return null
        val headers = splitTableCells(lines[0]).map { it.ifBlank { "Kolom" } }
        if (headers.isEmpty() || headers.size > 12) return null
        val sep = splitTableCells(lines[1])
        if (sep.isEmpty() || !sep.all { it.matches(Regex(":?-+:?")) }) return null
        val n = headers.size
        val rows = mutableListOf<List<String>>()
        for (line in lines.drop(2)) {
            var cells = splitTableCells(line)
            if (cells.all { it.isBlank() }) continue
            if (cells.all { it.matches(Regex(":?-+:?")) }) continue
            // Baris rusak dengan sel berlebih: gabung kelebihan ke sel terakhir,
            // jangan geser kolom berikutnya. Sel kurang dipad kosong.
            cells = if (cells.size > n) {
                cells.take(n - 1) + cells.drop(n - 1).joinToString(" | ")
            } else cells + List(n - cells.size) { "" }
            rows += cells
        }
        // Tabel tanpa data atau mayoritas sel kosong = rusak, fallback mentah.
        if (rows.isEmpty()) return null
        val total = rows.size * n
        val blank = rows.sumOf { row -> row.count { it.isBlank() } }
        if (total > 0 && blank * 2 > total) return null
        return headers to rows
    }

    private fun parseTable(
        lines: List<String>,
        linkColor: Color
    ): Block.Table? {
        val normalized = normalizeTableRows(lines) ?: return null
        return Block.Table(
            headers = normalized.first.map { inline(it, linkColor) },
            rows = normalized.second.map { row -> row.map { inline(it, linkColor) } }
        )
    }

    /** Estimasi kasar token (~4 karakter/token) untuk indikator header. */
    fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(0)

    /** Bersihkan markdown untuk TTS (fallback bila TtsReader tak dipakai). */
    fun stripForSpeech(md: String): String =
        id.sukiapps.hermes.TtsReader.stripMarkdown(md)
}
