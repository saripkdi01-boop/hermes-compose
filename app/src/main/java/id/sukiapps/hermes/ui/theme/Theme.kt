package id.sukiapps.hermes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Tema Hermes code76 liquid glass. Backdrop gradient-mesh + orb ter-blur
 * selalu di belakang konten; permukaan scaffold/kartu tembus cahaya di
 * atasnya. dark-default mengikuti preferensi legacy.
 */
@Composable
fun HermesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    // Code77: ikon status/nav bar adaptif — gelap di light (sebelumnya
    // putih di atas krem, tidak terbaca di screenshot), terang di dark.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = HermesTypography,
        shapes = HermesShapes
    ) {
        // Code88: warna konten default selalu kontras latar tema,
        // judul/teks tanpa color eksplisit tidak jatuh ke hitam.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides
                colorScheme.onBackground
        ) {
            Box(
                Modifier.fillMaxSize().background(colorScheme.background)
            ) {
                HermesBackdrop(darkTheme)
                content()
            }
        }
    }
}
