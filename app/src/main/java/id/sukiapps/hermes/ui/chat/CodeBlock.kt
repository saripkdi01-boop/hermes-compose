package id.sukiapps.hermes.ui.chat
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v10 (revisi "Clone Muse AI") — Blok kode: bg surfaceVariant (#2C2C2E
 * dark — satu tingkat lebih terang dari bubble agar terlihat),
 * radius 12dp, header tipis berisi label bahasa + tombol salin
 * kanan-atas. Wrap selebar HP, tidak terpotong kanan. Tanpa hardcode warna.
 */
@Composable
fun CodeBlock(
    language: String,
    code: String,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val lines = remember(code) { code.lines() }
    var expanded by remember(code) { mutableStateOf(false) }
    val shown = if (expanded || lines.size <= 20) code
        else lines.take(12).joinToString("\n")
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val fg = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = language.ifBlank { "kode" },
                style = MaterialTheme.typography.labelMedium,
                color = fg.copy(alpha = 0.6f)
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(code)) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = Lang.tr("Salin kode"),
                    tint = fg.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        SelectionContainer {
            Text(
                text = id.sukiapps.hermes.util.TextWrap.breakLongTokens(shown),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = fg,
                // Wrap rapi selebar HP; token sangat panjang diberi titik patah.
                softWrap = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
        if (lines.size > 20) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Lipat kode (${lines.size} baris)"
                    else "Lihat semua ${lines.size} baris")
            }
        }
        Spacer(Modifier.width(4.dp))
    }
}
