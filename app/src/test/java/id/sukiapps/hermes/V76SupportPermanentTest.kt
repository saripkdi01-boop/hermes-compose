package id.sukiapps.hermes

import id.sukiapps.hermes.domain.support.SupportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V76SupportPermanentTest {

    @Test fun defaultPermanenSukidev() {
        assertEquals("https://saweria.co/Sukidev", SupportCore.DEFAULT_URL)
        assertTrue(
            SupportCore.validateUrl(SupportCore.DEFAULT_URL)
                is SupportCore.UrlCheck.Valid
        )
        for (raw in listOf(null, "", "  ", "http://rusak.example/x")) {
            assertEquals(
                SupportCore.DEFAULT_URL, SupportCore.effectiveUrl(raw)
            )
            val st = SupportCore.stateOf(raw)
                as SupportCore.State.Configured
            assertTrue(st.isDefault)
            assertEquals("saweria.co", st.host)
            assertEquals(
                SupportCore.DEFAULT_LABEL, SupportCore.statusLabel(st)
            )
            assertFalse(SupportCore.isOverride(raw))
        }
    }

    @Test fun overrideDanReset() {
        val override = "https://trakteer.id/suki"
        assertTrue(SupportCore.isOverride(override))
        assertEquals(override, SupportCore.effectiveUrl(override))
        val st = SupportCore.stateOf(override)
            as SupportCore.State.Configured
        assertFalse(st.isDefault)
        assertEquals("Tautan aktif: trakteer.id", SupportCore.statusLabel(st))
        // Reset = override dikosongkan -> permanen lagi.
        assertEquals(
            SupportCore.DEFAULT_URL, SupportCore.effectiveUrl("")
        )
        // Menyimpan URL permanen eksplisit bukan override.
        assertFalse(SupportCore.isOverride(SupportCore.DEFAULT_URL))
        assertTrue(
            (SupportCore.stateOf(SupportCore.DEFAULT_URL)
                as SupportCore.State.Configured).isDefault
        )
    }

    @Test fun kartuCompactMotionRingan() {
        val root = File("src/main/java/id/sukiapps/hermes")
        val card = File(root, "ui/support/SupportCard.kt").readText()
        assertTrue(card.contains("COMPACT_SUBTEXT"))
        assertTrue(card.contains("rememberInfiniteTransition"))
        assertTrue(card.contains("ANIMATOR_DURATION_SCALE"))
        assertTrue(card.contains("reducedMotion"))
        assertTrue(card.contains(".height(36.dp)"))
        assertTrue(card.contains("MiniLink"))
        val screen = File(root, "ui/support/SupportScreen.kt").readText()
        assertTrue(screen.contains("DEFAULT_URL"))
        assertTrue(screen.contains("Reset ke tautan permanen"))
        assertTrue(screen.contains("isOverride"))
    }
}
