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
val AppTextLight = Color(0xFF17130A)
val AppTextSecLight = Color(0xFF55555C)
val AppDividerLight = Color(0x14000000) // rgba(0,0,0,0.08)

// ---- Aksen (kedua tema) ----
val AppAccent = Color(0xFFD9A441) // gold amber brand
val AppGreen = Color(0xFFB8BCC4) // chrome silver
val AppDanger = Color(0xFFFF453A) // merah bahaya

/** Bentuk bubble pesan user (dipulihkan 30 Des 2026). */
val UserBubbleShape = RoundedCornerShape(
    topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp
)
/** Bubble assistant padat (koreksi visual 30 Des 2026). */
val AssistantBubbleShape = RoundedCornerShape(
    topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp
)

val DarkColorScheme = darkColorScheme(
    primary = AppAccent,
    onPrimary = Color(0xFF171106),
    primaryContainer = AppHighDark,
    onPrimaryContainer = AppTextDark,
    secondary = AppGreen,
    onSecondary = Color(0xFF17181A),
    secondaryContainer = AppHighDark,
    onSecondaryContainer = AppTextDark,
    tertiary = AppTextSecDark,
    tertiaryContainer = AppHighDark,
    onTertiaryContainer = AppTextDark,
    errorContainer = Color(0xFF4A1512),
    onErrorContainer = Color(0xFFFFDAD6),
    error = AppDanger,
    onError = Color.White,
    background = AppSurfaceDark.copy(alpha = 0.72f),
    onBackground = AppTextDark,
    surface = AppCardDark.copy(alpha = 0.82f),
    onSurface = AppTextDark,
    surfaceVariant = AppHighDark.copy(alpha = 0.78f),
    onSurfaceVariant = AppTextSecDark,
    outline = Color(0xFF3A3A3E),
    outlineVariant = AppDividerDark,
    // Code80: tanpa token ini dialog M3 jatuh ke lavender default.
    surfaceContainer = AppCardDark,
    surfaceContainerLow = AppSurfaceDark,
    surfaceContainerHigh = AppHighDark,
    surfaceContainerHighest = AppHighDark,
    surfaceContainerLowest = AppSurfaceDark,
    surfaceBright = AppHighDark,
    surfaceDim = AppSurfaceDark
)

val LightColorScheme = lightColorScheme(
    primary = Color(0xFF8A5E0E),
    onPrimary = Color.White,
    primaryContainer = AppHighLight,
    onPrimaryContainer = AppTextLight,
    secondary = Color(0xFF4A4E55),
    onSecondary = Color.White,
    secondaryContainer = AppHighLight,
    onSecondaryContainer = AppTextLight,
    tertiary = AppTextSecLight,
    tertiaryContainer = AppHighLight,
    onTertiaryContainer = AppTextLight,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    error = AppDanger,
    onError = Color.White,
    background = AppSurfaceLight.copy(alpha = 0.72f),
    onBackground = AppTextLight,
    surface = AppCardLight.copy(alpha = 0.84f),
    onSurface = AppTextLight,
    surfaceVariant = AppHighLight.copy(alpha = 0.80f),
    onSurfaceVariant = AppTextSecLight,
    outline = Color(0xFFC9BFA9),
    outlineVariant = AppDividerLight,
    surfaceContainer = Color(0xFFFCF7EC),
    surfaceContainerLow = AppSurfaceLight,
    surfaceContainerHigh = AppHighLight,
    surfaceContainerHighest = AppHighLight,
    surfaceContainerLowest = Color.White,
    surfaceBright = Color.White,
    surfaceDim = AppHighLight
)
