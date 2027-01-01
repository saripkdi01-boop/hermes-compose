package id.sukiapps.hermes.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Token ikon + label Hermes code77 (modernisasi atas perintah Kapten).
 * Keluarga ikon: Material Rounded (garis membulat, ketebalan seragam);
 * aktif = Rounded terisi aksen emas, nonaktif = Rounded chrome redup.
 * Emoji dilarang sebagai ikon UI. Label: 11sp, letter-spacing 0.4sp,
 * SemiBold saat aktif / Medium saat nonaktif, tidak pernah kepotong.
 */
object HermesIcons {
    val glyph = 22.dp
    val glyphSmall = 20.dp
    val navGlyph = 23.dp
    val emptyGlyph = 34.dp
    val touchTarget = 48.dp
    val container = 48.dp
    val iconTextGap = 12.dp
    val navIconLabelGap = 3.dp
    val navLabelSize = 11.sp
    val navLabelSpacing = 0.4.sp
}
