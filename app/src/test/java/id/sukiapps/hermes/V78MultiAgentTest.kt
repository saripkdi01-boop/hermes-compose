package id.sukiapps.hermes

import id.sukiapps.hermes.data.notif.NotifGrouping
import id.sukiapps.hermes.domain.multiagent.MultiAgentStore
import id.sukiapps.hermes.domain.multiagent.PlatformAccount
import id.sukiapps.hermes.domain.multiagent.QuotaCalc
import id.sukiapps.hermes.domain.multiagent.SyncCrypto
import id.sukiapps.hermes.domain.tools.ToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** code78 — multiagent database, kuota, sync, notifikasi, tools. */
class V78MultiAgentTest {

    private fun store(): MultiAgentStore {
        val dir = Files.createTempDirectory("hermes78").toFile()
        return MultiAgentStore(File(dir, "runtime"))
    }

    @Test
    fun seedAccountAndShortcutsExist() {
        val s = store()
        assertTrue(s.accounts().any { it.platform.contains("Muse") })
        assertNull(s.accounts().first().quotaUsedPct) // jujur, tidak dikarang
        assertTrue(s.shortcuts().any { it.trigger == "audit" })
        assertEquals("Audit mendetail", s.shortcuts().first { it.trigger == "audit" }.title)
    }

    @Test
    fun accountQuotaGroupNotebookShortcutCrud() {
        val s = store()
        val a = s.addAccount(PlatformAccount("", "Akun Kedua", "Gemini · Google"))
        val updated = s.updateQuota(a.id, 90, 12, "Senin 12 Jan", "3 video", "Paket gratis")
        assertEquals(90, updated.quotaUsedPct)
        assertTrue(QuotaCalc.nearLimit(updated.quotaUsedPct))
        assertEquals(10, QuotaCalc.remainingPct(90))

        val g = s.addGroup("Tim Riset", listOf("riset", "coding"), "review")
        assertEquals(2, g.memberIds.size)
        s.setGroupPinned(g.id, true)
        assertTrue(s.groups().first().pinned)
        s.touchGroup(g.id, "halo", unreadDelta = 2)
        assertEquals(2, s.groups().first { it.id == g.id }.unread)
        s.markGroupRead(g.id)
        assertEquals(0, s.groups().first { it.id == g.id }.unread)

        val note = s.saveNote("", "Ide", "# Isi", "kerja")
        assertEquals("Ide", s.notes().first { it.id == note.id }.title)
        assertTrue(s.deleteNote(note.id))

        val shortcut = s.saveShortcut("/cek", "Cek", "Periksa ini")
        assertEquals("cek", shortcut.trigger)
        assertTrue(s.expandShortcut("/cek sekarang").contains("sekarang"))
        assertEquals("/tidakada", s.expandShortcut("/tidakada"))
    }

    @Test
    fun siteApiShareActivityInviteAndIsolation() {
        val s = store()
        val site = s.addSite("ChatGPT", "https://chatgpt.com", "Akun Utama")
        assertEquals("ChatGPT", s.sites().first { it.id == site.id }.label)
        var rejected = false
        try { s.addSite("X", "http://example.com", "") } catch (e: Exception) { rejected = true }
        assertTrue(rejected)

        val api = s.addApiAgent("Agen CLI", "https://api.example.com/v1", "model-x")
        assertEquals("model-x", s.apiAgents().first { it.id == api.id }.model)

        val share = s.share("Ren", "Kapten", "file", "laporan.txt", "/tmp/laporan.txt")
        assertEquals(1, s.shares().count { it.id == share.id })
        assertTrue(s.unreadActivity() >= 1)
        assertTrue(s.activities().any { it.title == "laporan.txt" })
        s.markActivityRead()
        assertEquals(0, s.unreadActivity())

        val code = s.inviteCode()
        assertTrue(code.startsWith("HERMES-"))
        assertTrue(s.rotateInvite().startsWith("HERMES-"))
    }

    @Test
    fun quotaCalcHonestUnknown() {
        assertNull(QuotaCalc.usedPct(null, 100))
        assertNull(QuotaCalc.usedPct(10, 0))
        assertEquals(25, QuotaCalc.usedPct(25, 100))
        assertFalse(QuotaCalc.nearLimit(84))
        assertTrue(QuotaCalc.nearLimit(85))
    }

    @Test
    fun syncCryptoRoundtripAndPayloadHasNoSecret() {
        val s = store()
        s.saveNote("", "Rahasia kerja", "isi", "")
        val payload = s.syncPayloadJson()
        assertTrue(payload.contains("Rahasia kerja"))
        val encrypted = SyncCrypto.encrypt(payload, "secret-keyvault")
        assertFalse(encrypted.contains("Rahasia kerja"))
        assertEquals(payload, SyncCrypto.decrypt(encrypted, "secret-keyvault"))
    }

    @Test
    fun notificationGroupingAndQuotaTrigger() {
        val one = NotifGrouping.broadcastSummary(1, listOf("riset"))
        assertTrue(one.second.contains("riset"))
        val many = NotifGrouping.broadcastSummary(5, listOf("a", "b", "c", "d", "e"))
        assertTrue(many.first.contains("5"))
        assertTrue(many.second.contains("dan lainnya"))
        assertFalse(NotifGrouping.shouldNotifyQuota(90, 91))
        assertTrue(NotifGrouping.shouldNotifyQuota(80, 86))
        assertTrue(NotifGrouping.shouldNotifyQuota(90, 96))
        assertFalse(NotifGrouping.shouldNotifyQuota(null, 50))
    }

    @Test
    fun multiAgentToolsRegistered() {
        val registry = ToolRegistry.hermesDefault()
        listOf(
            "account_list", "account_add", "account_switch", "agent_list",
            "group_create", "group_list", "broadcast", "relay_broadcast",
            "a2a_send", "a2a_inbox", "a2a_ack", "quota_status",
            "quota_update", "notebook_list", "notebook_save",
            "notebook_delete", "shortcut_list", "shortcut_save",
            "shortcut_use", "isolated_site_list", "isolated_site_add",
            "api_agent_list", "api_agent_add", "sync_status",
            "activity_list", "share_file"
        ).forEach { name ->
            assertNotNull("tool $name belum terdaftar", registry.spec(name))
        }
    }
}
