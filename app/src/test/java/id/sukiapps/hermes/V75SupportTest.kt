package id.sukiapps.hermes

import id.sukiapps.hermes.domain.support.SupportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V75SupportTest {

    @Test fun teksKartuPersis() {
        assertEquals("Dukung Hermes", SupportCore.TITLE) // code80: emoji UI keluar
        assertEquals(
            "Traktir kopi untuk developer-nya. Hermes tetap gratis, " +
                "dukunganmu membantu server, riset, dan pengembangan " +
                "fitur berikutnya.",
            SupportCore.BODY
        )
        assertEquals("Traktir Kopi", SupportCore.BUTTON)
        assertEquals(
            "Sekali traktir, tanpa langganan. Terima kasih sudah ikut " +
                "membangun Hermes.",
            SupportCore.SUBTEXT
        )
        assertEquals(
            "Tautan dukungan belum diatur", SupportCore.NOT_CONFIGURED
        )
    }

    @Test fun urlHttpsValid() {
        val cases = mapOf(
            "https://buymeacoffee.com/suki" to "buymeacoffee.com",
            "https://ko-fi.com/suki" to "ko-fi.com",
            "https://trakteer.id/suki" to "trakteer.id",
            "https://saweria.co/suki" to "saweria.co",
            "  https://example.com/qris?x=1  " to "example.com"
        )
        for ((raw, host) in cases) {
            val check = SupportCore.validateUrl(raw)
            assertTrue("$raw harus valid: $check",
                check is SupportCore.UrlCheck.Valid)
            check as SupportCore.UrlCheck.Valid
            assertEquals(host, check.host)
            assertEquals(raw.trim(), check.url)
        }
    }

    @Test fun urlBerbahayaDitolak() {
        val invalid = listOf(
            "",
            "   ",
            "http://trakteer.id/suki",
            "javascript:alert(1)",
            "intent://scan#Intent;scheme=zxing;end",
            "file:///etc/passwd",
            "data:text/html,halo",
            "https://",
            "https://localhost/qris",
            "https://127.0.0.1/qris",
            "https://user:pass@trakteer.id/suki",
            "https://trakteer .id/suki",
            "trakteer.id/suki",
            "https://.trakteer.id/suki"
        )
        for (raw in invalid) {
            val check = SupportCore.validateUrl(raw)
            assertTrue("'$raw' harus ditolak: $check",
                check is SupportCore.UrlCheck.Invalid)
            assertTrue(
                (check as SupportCore.UrlCheck.Invalid).reason.isNotBlank()
            )
        }
    }

    @Test fun stateBelumDanSudahDiatur() {
        // v7.6: kosong/rusak jatuh ke tautan permanen Sukidev.
        for (raw in listOf(null, "", "http://tidak-aman.example/x")) {
            val st = SupportCore.stateOf(raw)
            assertTrue(st is SupportCore.State.Configured)
            st as SupportCore.State.Configured
            assertEquals(SupportCore.DEFAULT_URL, st.url)
            assertTrue(st.isDefault)
        }
        val configured = SupportCore.stateOf("https://ko-fi.com/suki")
        assertTrue(configured is SupportCore.State.Configured)
        configured as SupportCore.State.Configured
        assertEquals("https://ko-fi.com/suki", configured.url)
        assertEquals("ko-fi.com", configured.host)
        assertEquals(
            SupportCore.NOT_CONFIGURED,
            SupportCore.statusLabel(SupportCore.State.NotConfigured)
        )
        assertEquals(
            "Tautan aktif: ko-fi.com",
            SupportCore.statusLabel(configured)
        )
    }

    @Test fun platformDanTeksBagikan() {
        assertEquals(
            "Buy Me a Coffee",
            SupportCore.platformName("buymeacoffee.com")
        )
        assertEquals("Ko-fi", SupportCore.platformName("ko-fi.com"))
        assertEquals("Trakteer", SupportCore.platformName("trakteer.id"))
        assertEquals("Saweria", SupportCore.platformName("saweria.co"))
        assertEquals(
            "example.com", SupportCore.platformName("example.com")
        )
        val share = SupportCore.shareText("https://trakteer.id/suki")
        assertTrue(share.contains(SupportCore.TITLE))
        assertTrue(share.contains(SupportCore.BODY))
        assertTrue(share.contains(SupportCore.SUBTEXT))
        assertTrue(share.endsWith("https://trakteer.id/suki"))
    }

    @Test fun tigaPenempatanTerpasang() {
        val root = File("src/main/java/id/sukiapps/hermes")
        fun read(path: String) = File(root, path).readText()

        val agentHub = read("ui/agenthub/AgentHubScreen.kt")
        assertTrue(!agentHub.contains("SupportCard("))
        assertTrue(agentHub.contains("onOpenSupport"))

        val main = read("MainActivity.kt")
        assertTrue(main.contains("composable(Nav.SUPPORT)"))
        assertTrue(main.contains("SupportScreen("))
        // Sheet profil memuat kartu dukungan.
        assertTrue(main.contains("SupportCard("))

        val settings = read("ui/settings/SettingsScreen.kt")
        assertTrue(settings.contains("SupportCard("))
        assertTrue(!settings.contains("\"Tukarkan kode referal\""))
        assertTrue(settings.contains("Nav.SUPPORT"))

        val screen = read("ui/support/SupportScreen.kt")
        assertTrue(screen.contains("SupportCore.validateUrl"))
        assertTrue(screen.contains("prefs.supportUrl"))

        // v7.6: hanya tautan permanen Sukidev yang bawaan.
        val supportCode = read("domain/support/SupportCore.kt") +
            read("ui/support/SupportCard.kt") + screen
        assertTrue(supportCode.contains("https://saweria.co/Sukidev"))
        assertTrue(!supportCode.contains("buymeacoffee.com/suki"))
        assertTrue(!supportCode.contains("trakteer.id/suki"))
    }
}
