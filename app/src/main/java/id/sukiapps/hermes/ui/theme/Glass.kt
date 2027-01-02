package id.sukiapps.hermes.ui.theme
import id.sukiapps.hermes.domain.Language as Lang

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Liquid glass Hermes code76 — batas HP kentang dicabut atas perintah Kapten.
 *
 * Lapisan backdrop: gradient mesh obsidian/gold + orb cahaya yang benar-benar
 * di-blur (RenderEffect via Modifier.blur, API 31+; di bawahnya orb tetap
 * tampil lembut tanpa blur). Permukaan kaca di atasnya tembus cahaya dengan
 * tepi highlight dan bayangan berlapis, sehingga blur backdrop terlihat
 * menembus kaca. Scrim token menjaga kontras teks >= 4.5:1.
 */

@Composable
fun HermesBackdrop(darkTheme: Boolean, modifier: Modifier = Modifier) {
    // Code77: satu kanvas full-screen. Orb = radial gradient yang memudar
    // ke transparan jauh sebelum tepi kanvas, TANPA kotak blur terpisah —
    // kotak blur code76 terpotong batas layer-nya dan meninggalkan seam
    // persegi/vertikal di screenshot Vivo (dark & light).
    val baseTop = if (darkTheme) Color(0xFF0D0B08) else Color(0xFFFCF7EC)
    val baseMid = if (darkTheme) Color(0xFF070708) else Color(0xFFF7F3EA)
    val baseBot = if (darkTheme) Color(0xFF100D07) else Color(0xFFF0E5CE)
    val gold = if (darkTheme) Color(0xFFD9A441).copy(alpha = 0.30f)
    else Color(0xFFD9A441).copy(alpha = 0.26f)
    val chrome = if (darkTheme) Color(0xFF8E939E).copy(alpha = 0.18f)
    else Color(0xFFB9C0CC).copy(alpha = 0.30f)
    val ember = if (darkTheme) Color(0xFF7A4A12).copy(alpha = 0.26f)
    else Color(0xFFE8C98A).copy(alpha = 0.40f)
    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                listOf(baseTop, baseMid, baseBot),
                startY = 0f, endY = size.height
            )
        )
        fun orb(cx: Float, cy: Float, r: Float, c: Color) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c, c.copy(alpha = c.alpha * 0.45f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(cx, cy),
                    radius = r
                ),
                radius = r,
                center = androidx.compose.ui.geometry.Offset(cx, cy)
            )
        }
        val w = size.width; val h = size.height
        orb(w * 0.08f, h * 0.02f, w * 0.95f, gold)
        orb(w * 1.02f, h * 0.30f, w * 0.85f, chrome)
        orb(w * 0.30f, h * 0.98f, w * 1.05f, ember)
        orb(w * 0.85f, h * 0.72f, w * 0.70f, gold.copy(alpha = gold.alpha * 0.55f))
    }
}

/** Brush permukaan kaca: highlight atas, badan tembus cahaya, scrim bawah. */
@Composable
fun hermesGlassBrush(): Brush {
    val surface = MaterialTheme.colorScheme.surface
    val variant = MaterialTheme.colorScheme.surfaceVariant
    return Brush.verticalGradient(
        // Code82: gradasi hampir datar. Gradasi curam code76-81
        // (0.90->0.80 + variant krem) terbaca sebagai garis putih
        // horizontal + kartu atas putih bawah krem pekat di Vivo.
        listOf(
            surface.copy(alpha = 0.96f),
            surface.copy(alpha = 0.94f),
            surface.copy(alpha = 0.93f)
        )
    )
}

@Composable
fun hermesGlassBorderBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    return Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.22f),
            primary.copy(alpha = 0.35f),
            outline.copy(alpha = 0.25f)
        )
    )
}

/** Modifier kaca siap pakai untuk kartu/panel/dialog/bottom bar. */
@Composable
fun Modifier.hermesGlass(radius: androidx.compose.ui.unit.Dp = HermesRadius.card): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(elevation = 2.dp, shape = shape, clip = false)
        .clip(shape)
        .background(hermesGlassBrush())
        .border(1.dp, hermesGlassBorderBrush(), shape)
}

@Composable
fun HermesGlassSurface(
    modifier: Modifier = Modifier,
    radius: androidx.compose.ui.unit.Dp = HermesRadius.card,
    content: @Composable () -> Unit
) {
    Box(modifier.fillMaxWidth().hermesGlass(radius)) { content() }
}

/** True bila pengguna mematikan animasi sistem (reduced-motion). */
@Composable
fun hermesReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            Settings.Global.getFloat(
                ctx.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Scroll-storytelling: konten muncul berurutan (fade + naik + skala halus)
 * dengan spring premium. Index menentukan jeda antar babak.
 */
@Composable
fun HermesStoryReveal(index: Int = 0, content: @Composable () -> Unit) {
    val reduced = hermesReducedMotion()
    var shown by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay((index.coerceIn(0, 8) * 70).toLong())
            shown = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (reduced) tween(0) else spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = Lang.tr("storyReveal")
    )
    Box(
        Modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 42f
            val s = 0.97f + 0.03f * progress
            scaleX = s
            scaleY = s
        }
    ) { content() }
}

/** Hero editorial: eyebrow uppercase berjarak + judul display serif besar. */
@Composable
fun HermesEditorialHero(
    eyebrow: String,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().padding(top = 0.dp, bottom = HermesSpacing.md)) {
        Text(
            eyebrow.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.displayMedium)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
