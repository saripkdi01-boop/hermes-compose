package id.sukiapps.hermes

import androidx.compose.ui.graphics.Color
import id.sukiapps.hermes.ui.theme.DarkColorScheme
import id.sukiapps.hermes.ui.theme.HermesMotion
import id.sukiapps.hermes.ui.theme.HermesSpacing
import id.sukiapps.hermes.ui.theme.LightColorScheme
import id.sukiapps.hermes.ui.theme.hermesStatusFromLabel
import id.sukiapps.hermes.ui.theme.HermesStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class DesignTokenContrastTest {

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun ratio(fg: Color, bg: Color): Double {
        val l1 = luminance(fg); val l2 = luminance(bg)
        val hi = maxOf(l1, l2); val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun darkScheme_textContrastAtLeast45() {
        val s = DarkColorScheme
        assertTrue(ratio(s.onBackground, s.background) >= 4.5)
        assertTrue(ratio(s.onSurface, s.surface) >= 4.5)
        assertTrue(ratio(s.onSurfaceVariant, s.surface) >= 4.5)
        assertTrue(ratio(s.onPrimary, s.primary) >= 4.5)
        assertTrue(ratio(s.onErrorContainer, s.errorContainer) >= 4.5)
    }

    @Test
    fun lightScheme_textContrastAtLeast45() {
        val s = LightColorScheme
        assertTrue(ratio(s.onBackground, s.background) >= 4.5)
        assertTrue(ratio(s.onSurface, s.surface) >= 4.5)
        assertTrue(ratio(s.onSurfaceVariant, s.surface) >= 4.5)
        assertTrue(ratio(s.onPrimary, s.primary) >= 4.5)
        assertTrue(ratio(s.primary, s.background) >= 4.5)
        assertTrue(ratio(s.onErrorContainer, s.errorContainer) >= 4.5)
    }

    @Test
    fun tokens_touchTargetAndMotionWithinGuideline() {
        assertTrue(HermesSpacing.touchTargetMin.value >= 48f)
        assertTrue(HermesMotion.fastMs in 150..300)
        assertTrue(HermesMotion.standardMs in 150..300)
        assertTrue(HermesMotion.slowMs in 150..400)
    }

    @Test
    fun statusLabels_mapToBadgeStates() {
        assertEquals(HermesStatus.QUEUED, hermesStatusFromLabel("QUEUED"))
        assertEquals(HermesStatus.DONE, hermesStatusFromLabel("ACKED"))
        assertEquals(HermesStatus.FAILED, hermesStatusFromLabel("FAILED"))
        assertEquals(HermesStatus.ONLINE, hermesStatusFromLabel("ONLINE"))
        assertEquals(HermesStatus.NEUTRAL, hermesStatusFromLabel("LAINNYA"))
    }
}
