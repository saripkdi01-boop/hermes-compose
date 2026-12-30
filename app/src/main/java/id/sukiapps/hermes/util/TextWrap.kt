package id.sukiapps.hermes.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

/** Wrap aman token/URL panjang: sisipkan ZWSP setelah pemisah. */
object TextWrap {
    private const val ZWSP = "\u200B"
    private val separators = setOf('/', '-', '_', '.', '?', '&', '=', '#', ':')

    fun breakLongTokens(text: String, threshold: Int = 24): String {
        if (text.length <= threshold) return text
        val out = StringBuilder(text.length + 16)
        var tokenLen = 0
        for (c in text) {
            out.append(c)
            if (c.isWhitespace()) { tokenLen = 0; continue }
            tokenLen++
            if (tokenLen > threshold && c in separators) {
                out.append(ZWSP); tokenLen = 0
            } else if (tokenLen >= 40) {
                out.append(ZWSP); tokenLen = 0
            }
        }
        return out.toString()
    }

    fun breakAnnotated(input: AnnotatedString): AnnotatedString {
        val plain = input.text
        val wrapped = breakLongTokens(plain)
        if (wrapped == plain) return input
        // Peta offset lama -> baru.
        val map = IntArray(plain.length + 1)
        var oi = 0; var ni = 0
        while (oi < plain.length) {
            map[oi] = ni
            if (wrapped[ni] == plain[oi]) { oi++; ni++ } else { ni++ } // ZWSP
        }
        map[plain.length] = wrapped.length
        return buildAnnotatedString {
            append(wrapped)
            input.spanStyles.forEach { addStyle(it.item, map[it.start], map[it.end]) }
            input.paragraphStyles.forEach { addStyle(it.item, map[it.start], map[it.end]) }
            input.getStringAnnotations(0, plain.length).forEach {
                addStringAnnotation(it.tag, it.item, map[it.start], map[it.end])
            }
        }
    }
}
