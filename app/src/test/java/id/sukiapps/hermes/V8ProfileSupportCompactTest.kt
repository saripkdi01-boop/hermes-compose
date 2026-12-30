package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ProfileCore
import id.sukiapps.hermes.domain.support.SupportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V8ProfileSupportCompactTest {
    @Test fun sheetAvatarTerlihatDanBadgePensilKecil() {
        assertTrue(ProfileCore.SHEET_AVATAR_DP >= 72)
        assertTrue(ProfileCore.EDIT_BADGE_DP in 24..32)
        assertTrue(ProfileCore.EDIT_BADGE_DP < ProfileCore.SHEET_AVATAR_DP / 2)
    }

    @Test fun pensilTogglePanelEdit() {
        assertTrue(ProfileCore.toggleEdit(false))
        assertFalse(ProfileCore.toggleEdit(true))
    }

    @Test fun aksiEditProfilLengkapRingkas() {
        assertEquals(
            listOf("Ubah avatar", "Edit nama", "Reset profil", "Layar Agen"),
            ProfileCore.EDIT_ACTIONS
        )
    }

    @Test fun telegramDiscordWebsiteMini() {
        assertEquals(null, SupportCore.telegramUrlOrNull(""))
        assertEquals(
            "https://t.me/komunitas",
            SupportCore.telegramUrlOrNull("https://t.me/komunitas")
        )
        assertEquals(null, SupportCore.telegramUrlOrNull("https://example.com/x"))
        assertEquals("https://discord.gg/Rmqaunb2cF", SupportCore.discordUrlOrNull(""))
        assertEquals(
            "https://discord.gg/abc",
            SupportCore.discordUrlOrNull("https://discord.gg/abc")
        )
        assertEquals(
            "https://discord.com/invite/abc",
            SupportCore.discordUrlOrNull("https://discord.com/invite/abc")
        )
        assertEquals("https://discord.gg/Rmqaunb2cF", SupportCore.discordUrlOrNull("https://discord.com/abc"))
        assertEquals(
            "https://sukiapps.web.id", SupportCore.effectiveWebsiteUrl("")
        )
        assertEquals(
            "https://contoh.id", SupportCore.effectiveWebsiteUrl("https://contoh.id")
        )
    }

    @Test fun dukunganCompactSatuBarisPermanen() {
        assertEquals("Hermes gratis · traktir seikhlasnya", SupportCore.COMPACT_SUBTEXT)
        assertEquals("https://saweria.co/Sukidev", SupportCore.effectiveUrl(""))
        assertEquals("Traktir Kopi", SupportCore.BUTTON)
    }
}
