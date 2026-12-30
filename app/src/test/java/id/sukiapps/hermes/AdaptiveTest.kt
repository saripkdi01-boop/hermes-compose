package id.sukiapps.hermes

import id.sukiapps.hermes.ui.adaptive.Adaptive
import id.sukiapps.hermes.ui.adaptive.WidthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveTest {
    @Test fun breakpointKelas() {
        assertEquals(WidthClass.COMPACT, Adaptive.widthClass(360))
        assertEquals(WidthClass.COMPACT, Adaptive.widthClass(599))
        assertEquals(WidthClass.MEDIUM, Adaptive.widthClass(600))
        assertEquals(WidthClass.MEDIUM, Adaptive.widthClass(839))
        assertEquals(WidthClass.EXPANDED, Adaptive.widthClass(840))
        assertEquals(WidthClass.EXPANDED, Adaptive.widthClass(1280))
    }
    @Test fun duaPanelHanyaExpanded() {
        assertFalse(Adaptive.twoPane(390))   // Vivo Y27s / fold terlipat
        assertFalse(Adaptive.twoPane(700))   // fold kecil / landscape HP
        assertTrue(Adaptive.twoPane(900))    // fold terbuka / tablet
        assertEquals(320, Adaptive.sidePanelWidthDp(900))
        assertEquals(0, Adaptive.sidePanelWidthDp(390))
    }
    @Test fun bubbleProporsional() {
        assertEquals(304, Adaptive.userBubbleMaxDp(360))
        assertTrue(Adaptive.userBubbleMaxDp(360) < 360)
        assertEquals(440, Adaptive.userBubbleMaxDp(700))
        assertEquals(560, Adaptive.userBubbleMaxDp(1200))
        assertTrue(Adaptive.assistantEndPaddingDp(1200) >
            Adaptive.assistantEndPaddingDp(360))
    }
}

class AgentFilesSyncTest {
    @org.junit.Test fun tandaTanganBerubahSaatFileBerubah() {
        val a = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("soul.md", 10L, 100L), Triple("memory.md", 5L, 50L)))
        val b = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("memory.md", 5L, 50L), Triple("soul.md", 10L, 100L)))
        val c = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("soul.md", 11L, 200L), Triple("memory.md", 5L, 50L)))
        org.junit.Assert.assertEquals(a, b)      // urutan tidak penting
        org.junit.Assert.assertNotEquals(a, c)   // edit -> cache gugur
    }
}

class NextFeaturesTest {
    @org.junit.Test fun pengingatMenitDanJam() {
        val a = id.sukiapps.hermes.domain.next.NextFeatures
            .parseReminder("ingatkan beli semen 30 menit lagi", 600)
        org.junit.Assert.assertEquals("beli semen", a?.text)
        org.junit.Assert.assertEquals(30L, a?.delayMinutes)
        val b = id.sukiapps.hermes.domain.next.NextFeatures
            .parseReminder("ingatkan rapat jam 19:30", 600)
        org.junit.Assert.assertEquals(570L, b?.delayMinutes)
        org.junit.Assert.assertNull(id.sukiapps.hermes.domain.next
            .NextFeatures.parseReminder("halo saja", 600))
    }
    @org.junit.Test fun relayDanRingkasan() {
        val r = id.sukiapps.hermes.domain.next.NextFeatures
            .relayText("uji", "SOULX", "MEMX", "TODOX", "CHATX")
        org.junit.Assert.assertTrue(r.contains("SOULX") && r.contains("CHATX"))
        val s = id.sukiapps.hermes.domain.next.NextFeatures
            .dailySummary("- [ ] beli semen\n- [x] selesai", 3, 2)
        org.junit.Assert.assertTrue(s.contains("beli semen"))
        org.junit.Assert.assertFalse(s.contains("selesai"))
    }
}
