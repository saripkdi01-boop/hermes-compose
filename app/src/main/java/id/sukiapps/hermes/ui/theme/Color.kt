package id.sukiapps.hermes.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// v10 — "Clone Muse AI" design tokens.
//
// SATU SUMBER KEBENARAN WARNA: seluruh layar WAJIB memakai token di file
// ini (atau MaterialTheme.colorScheme yang diturunkan darinya). DILARANG
// hardcode Color(0xFF...) di file layar/komponen lain.
//
// Dark (default): Surface #000000 (pure black), kartu #1C1C1E,
// high #2C2C2E, teks #FFFFFF / sekunder #8E8E93, aksen biru #0A84FF,
// hijau #30D158, bahaya #FF453A, divider putih 8%.
// Light: Surface #F2F2F7, kartu #FFFFFF, teks #000000, sisanya menyesuaikan.

// ---- Dark (default) ----
val AppSurfaceDark = Color(0xFF070708) // black obsidian
val AppCardDark = Color(0xFF141416)
val AppHighDark = Color(0xFF232326)
val AppTextDark = Color(0xFFFFFFFF)
val AppTextSecDark = Color(0xFFC7C9CE) // chrome
val AppDividerDark = Color(0x14FFFFFF) // rgba(255,255,255,0.08)

// ---- Light ----
val AppSurfaceLight = Color(0xFFF7F3EA)
val AppCardLight = Color(0xFFFFFFFF)
val AppHighLight = Color(0xFFEDE4D3)
val AppTextLight = Color(0xFF000000)
val AppTextSecLight = Color(0xFF55555C)
val AppDividerLight = Color(0x14000000) // rgba(0,0,0,0.08)

// ---- Aksen (kedua tema) ----
val AppAccent = Color(0xFFD9A441) // gold amber brand
val AppGreen = Color(0xFFB8BCC4) // chrome silver
val AppDanger = Color(0xFFFF453A) // merah bahaya

/** Bentuk bubble pesan user (dipulihkan 30 Des 2026). */
val UserBubbleShape = RoundedCornerShape(
    topStart = 16.dp, topEnd = 16.dp, bottomEnd = 4.dp, bottomStart = 16.dp
)
/** Bubble assistant padat (koreksi visual 30 Des 2026). */
val AssistantBubbleShape = RoundedCornerShape(
    topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp
)

val DarkColorScheme = darkColorScheme(
    primary = AppAccent,
    onPrimary = Color(0xFF171106),
    primaryContainer = AppHighDark,
    onPrimaryContainer = AppTextDark,
    secondary = AppGreen,
    onSecondary = Color.White,
    tertiary = AppTextSecDark,
    error = AppDanger,
    onError = Color.White,
    background = AppSurfaceDark,
    onBackground = AppTextDark,
    surface = AppCardDark,
    onSurface = AppTextDark,
    surfaceVariant = AppHighDark,
    onSurfaceVariant = AppTextSecDark,
    outline = AppDividerDark,
    outlineVariant = AppDividerDark
)

val LightColorScheme = lightColorScheme(
    primary = AppAccent,
    onPrimary = Color.White,
    primaryContainer = AppHighLight,
    onPrimaryContainer = AppTextLight,
    secondary = AppGreen,
    onSecondary = Color.White,
    tertiary = AppTextSecLight,
    error = AppDanger,
    onError = Color.White,
    background = AppSurfaceLight,
    onBackground = AppTextLight,
    surface = AppCardLight,
    onSurface = AppTextLight,
    surfaceVariant = AppHighLight,
    onSurfaceVariant = AppTextSecLight,
    outline = AppDividerLight,
    outlineVariant = AppDividerLight
)
