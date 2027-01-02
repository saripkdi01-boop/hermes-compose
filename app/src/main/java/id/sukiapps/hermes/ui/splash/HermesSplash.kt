package id.sukiapps.hermes.ui.splash
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sukiapps.hermes.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opening Hermes Agent by SUKIAPPS: logo H bersayap perak + titik emas
 * pilihan Surya. Latar hitam 9:16, sayap terbuka halus (scale), cahaya
 * emas menyapu (gradient bergerak), titik inti menyala (glow), tulisan
 * muncul, lalu transisi masuk. Ringan native Compose, ~2 detik,
 * ketuk untuk lewati, tidak menghalangi startup di belakangnya.
 */
@Composable
fun HermesSplashOverlay(content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (visible) {
            val scale = remember { Animatable(0.82f) }
            val alpha = remember { Animatable(0f) }
            val sweep = remember { Animatable(0f) }
            val textAlpha = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                launch { alpha.animateTo(1f, tween(500)) }
                launch { scale.animateTo(1f, tween(1100)) }
                launch { sweep.animateTo(1f, tween(1400)) }
                delay(650)
                textAlpha.animateTo(1f, tween(600))
                delay(750)
                alpha.animateTo(0f, tween(350))
                visible = false
            }
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black)
                    .alpha(alpha.value)
                    .clickable { visible = false },
                contentAlignment = Alignment.Center
            ) {
                // Sapuan cahaya emas diagonal.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFD4AF37).copy(alpha = 0.18f * sweep.value),
                                Color.Transparent
                            ),
                            start = androidx.compose.ui.geometry.Offset(
                                -400f + sweep.value * 1600f, 0f
                            ),
                            end = androidx.compose.ui.geometry.Offset(
                                sweep.value * 1600f, 1200f
                            )
                        )
                    )
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.hermes_emblem),
                        contentDescription = Lang.tr("Logo Hermes Agent"),
                        modifier = Modifier.size(240.dp).scale(scale.value)
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "Hermes Agent",
                        color = Color(0xFFF3E5C3),
                        fontSize = 34.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alpha(textAlpha.value)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "by  S U K I A P P S",
                        color = Color(0xFFD4AF37),
                        fontSize = 15.sp,
                        letterSpacing = 3.sp,
                        modifier = Modifier.alpha(textAlpha.value)
                    )
                }
            }
        }
    }
}
