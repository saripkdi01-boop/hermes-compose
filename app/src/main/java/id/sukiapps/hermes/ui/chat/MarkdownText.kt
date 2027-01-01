package id.sukiapps.hermes.ui.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sukiapps.hermes.util.Markdown

/**
 * v10 — Render markdown per blok.
 * - Body 15sp / lineHeight 22sp (tidak pernah di bawah 14sp).
 * - Link: warna aksen + underline tipis; TAP membuka browser eksternal
 *   (via anotasi "URL" dari Markdown.inline).
 * - Tabel: card transparan, header row bg #151A21 (dark) / surfaceVariant.
 * - Blok kode: bg #0E1319 (dark), radius 12dp, header bahasa + tombol salin.
 *
 * Dipanggil ulang tiap token saat streaming — parse linear, tanpa state
 * global. CATATAN: teks body memakai Text + pointerInput (tanpa
 * SelectionContainer) agar link bisa di-tap; salin seluruh pesan tetap
 * via menu tekan-lama bubble.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onDarkBubble: Boolean = false
) {
    val ctx = LocalContext.current
    val linkColor = MaterialTheme.colorScheme.primary
    val blocks = remember(text, linkColor) { Markdown.parseBlocks(text, linkColor) }
    // v10: body 15sp/22sp sesuai spek (min 14sp — jangan pernah turun).
    val bodyStyle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = textColor
    )
    fun openUrl(url: String) {
        val fixed = if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "https://$url"
        }
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(fixed)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            Toast.makeText(ctx, "Tidak bisa membuka tautan.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = modifier) {
        for (b in blocks) {
            when (b) {
                is Markdown.Block.Paragraph -> {
                    LinkText(
                        annotated = b.text,
                        style = bodyStyle,
                        onOpenUrl = ::openUrl
                    )
                    Spacer(Modifier.height(6.dp))
                }
                is Markdown.Block.Heading -> {
                    val style = when (b.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp)
                        else -> MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    }.copy(color = textColor)
                    LinkText(
                        annotated = b.text,
                        style = style,
                        onOpenUrl = ::openUrl
                    )
                    Spacer(Modifier.height(6.dp))
                }
                is Markdown.Block.Code -> {
                    CodeBlock(
                        language = b.language,
                        code = b.code
                    )
                    Spacer(Modifier.height(6.dp))
                }
                is Markdown.Block.ListBlock -> {
                    Column(Modifier.padding(start = 4.dp)) {
                        b.items.forEachIndexed { idx, item ->
                            val marker = if (b.ordered) "${idx + 1}." else "•"
                            val combined = buildAnnotatedString {
                                append(marker)
                                append("  ")
                                append(item)
                            }
                            LinkText(
                                annotated = combined,
                                style = bodyStyle,
                                onOpenUrl = ::openUrl,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                is Markdown.Block.Quote -> {
                    LinkText(
                        annotated = b.text,
                        style = bodyStyle.copy(
                            color = textColor.copy(alpha = 0.75f)
                        ),
                        onOpenUrl = ::openUrl,
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                }
                // Tabel Markdown ala Excel: grid jelas, header tegas,
                // zebra ringan, alignment angka, scroll horizontal hanya
                // di dalam bubble. JANGAN weight di dalam horizontalScroll:
                // lebar tak terbatas membuat kolom kolaps/blank raksasa.
                is Markdown.Block.Table -> {
                    MarkdownTable(
                        table = b,
                        textColor = textColor,
                        onDarkBubble = onDarkBubble
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}


@Composable
private fun MarkdownTable(
    table: Markdown.Block.Table,
    textColor: Color,
    onDarkBubble: Boolean
) {
    val ctx = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var expanded by androidx.compose.runtime.remember(table) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val headers = table.headers.map { it.text }
    val rows = table.rows.map { row -> row.map { it.text } }
    val alignments = headers.indices.map { col ->
        MarkdownTableLayout.alignmentForColumn(
            headers[col],
            rows.mapNotNull { it.getOrNull(col) }
        )
    }
    val borderColor = if (onDarkBubble) {
        Color.White.copy(alpha = 0.38f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    }
    val headerBg = if (onDarkBubble) {
        Color.White.copy(alpha = 0.20f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val zebraBg = if (onDarkBubble) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (headers.size > 2) "Tabel · geser menyamping →" else "Tabel",
                style = MaterialTheme.typography.labelMedium,
                color = textColor.copy(alpha = 0.75f),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Salin TSV",
                style = MaterialTheme.typography.labelMedium,
                color = if (onDarkBubble) textColor
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .clickable {
                        clipboard.setText(
                            AnnotatedString(
                                MarkdownTableLayout.toTsv(headers, rows)
                            )
                        )
                        Toast.makeText(
                            ctx,
                            "Tabel disalin (TSV, siap tempel ke Excel/Sheets)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val availableDp = maxWidth.value.toInt().coerceAtLeast(240)
            val widths = MarkdownTableLayout.columnWidthsDp(
                headers, rows, availableDp
            )
            val totalWidth = widths.sum().dp
            val scrollModifier = if (widths.sum() > availableDp) {
                Modifier.horizontalScroll(rememberScrollState())
            } else {
                Modifier
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth().then(scrollModifier)
            ) {
                Column(modifier = Modifier.width(totalWidth)) {
                    Row(modifier = Modifier.background(headerBg)) {
                        table.headers.forEachIndexed { col, header ->
                            Text(
                                text = header,
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor,
                                    textAlign = when (alignments[col]) {
                                        TableCellAlignment.RIGHT -> TextAlign.Right
                                        TableCellAlignment.CENTER -> TextAlign.Center
                                        TableCellAlignment.LEFT -> TextAlign.Left
                                    }
                                ),
                                modifier = Modifier
                                    .width(widths[col].dp)
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                        }
                    }
                    val shownRows = if (expanded || table.rows.size <= 12) table.rows
                        else table.rows.take(8)
                    shownRows.forEachIndexed { rowIndex, row ->
                        Row(
                            modifier = if (rowIndex % 2 == 1) {
                                Modifier.background(zebraBg)
                            } else {
                                Modifier
                            }
                        ) {
                            headers.indices.forEach { col ->
                                val cell = row.getOrElse(col) {
                                    AnnotatedString("")
                                }
                                Text(
                                    text = cell,
                                    style = TextStyle(
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        color = textColor,
                                        textAlign = when (alignments[col]) {
                                            TableCellAlignment.RIGHT -> TextAlign.Right
                                            TableCellAlignment.CENTER -> TextAlign.Center
                                            TableCellAlignment.LEFT -> TextAlign.Left
                                        }
                                    ),
                                    modifier = Modifier
                                        .width(widths[col].dp)
                                        .border(0.5.dp, borderColor)
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (rowIndex != table.rows.lastIndex) {
                            HorizontalDivider(color = borderColor, thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
        if (table.rows.size > 12) {
            Text(
                text = if (expanded) "Lipat tabel (${table.rows.size} baris)"
                    else "Lihat semua ${table.rows.size} baris",
                style = MaterialTheme.typography.labelMedium,
                color = if (onDarkBubble) textColor
                    else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            )
        }
    }
}

/**
 * Teks biasa yang hanya bereaksi pada tap di rentang beranotasi "URL"
 * (API stabil — tanpa ClickableText yang deprecated).
 * Tanpa anotasi → tap tidak melakukan apa-apa.
 */
@Composable
private fun LinkText(
    annotated: AnnotatedString,
    style: TextStyle,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val wrapped = remember(annotated) { id.sukiapps.hermes.util.TextWrap.breakAnnotated(annotated) }
    Text(
        text = wrapped,
        softWrap = true,
        style = style,
        onTextLayout = { layout = it },
        modifier = modifier.fillMaxWidth().pointerInput(wrapped) {
            detectTapGestures { pos ->
                layout?.let { lr ->
                    val offset = lr.getOffsetForPosition(pos)
                    wrapped.getStringAnnotations("URL", offset, offset)
                        .firstOrNull()
                        ?.let { onOpenUrl(it.item) }
                }
            }
        }
    )
}
