package id.sukiapps.hermes.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Token non-warna Hermes code76 — satu sumber spacing/radius/motion. */
object HermesSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val screenHorizontal = 16.dp
    val touchTargetMin = 48.dp
}

object HermesRadius {
    val input = 16.dp
    val button = 16.dp
    val card = 24.dp
    val dialog = 28.dp
    val bubble = 16.dp
}

object HermesMotion {
    const val fastMs = 150
    const val standardMs = 220
    const val slowMs = 400
}

val HermesShapes = Shapes(
    extraSmall = RoundedCornerShape(HermesRadius.input),
    small = RoundedCornerShape(HermesRadius.input),
    medium = RoundedCornerShape(HermesRadius.card),
    large = RoundedCornerShape(HermesRadius.dialog),
    extraLarge = RoundedCornerShape(HermesRadius.dialog)
)
