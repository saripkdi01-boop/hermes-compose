package id.sukiapps.hermes

import id.sukiapps.hermes.domain.relay.RelayAgent
import id.sukiapps.hermes.domain.relay.RelayBus
import id.sukiapps.hermes.domain.relay.RelayStatus
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.domain.tools.ToolValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RelayBusTest {

    private fun tempDir(): File = Files.createTempDirectory("relay-test").toFile()

    @Test
    fun registry_defaultAgentsAndRegister() {
        val bus = RelayBus(tempDir())
        assertEquals(
            listOf("hermes-main", "riset", "coding", "browser"),
            bus.agents().map { it.id }
        )
        bus.register(RelayAgent("reviewer", "Agen Review", "review", "cek kualitas"))
        assertTrue(bus.agents().any { it.id == "reviewer" })
    }

    @Test
    fun broadcast_fanOutExcludesSenderAndAntiDobel() {
        val bus = RelayBus(tempDir())
        val msgs = bus.broadcast("hermes-main", "uji", "halo semua", "key-1")
        assertEquals(3, msgs.size)
        assertEquals(setOf("riset", "coding", "browser"), msgs.map { it.to }.toSet())
        assertTrue(msgs.all { it.status == RelayStatus.QUEUED })
        assertTrue(msgs.map { it.groupId }.distinct().size == 1)
        // Idempotency key sama: tidak ada pesan baru.
        val again = bus.broadcast("hermes-main", "uji", "halo semua", "key-1")
        assertEquals(msgs.map { it.id }, again.map { it.id })
        assertEquals(3, bus.outbox(limit = 50).size)
    }

    @Test
    fun send_ackReplyAndInbox() {
        val bus = RelayBus(tempDir())
        val msg = bus.send("hermes-main", "riset", "cari", "cari data", "key-2")
        val dup = bus.send("hermes-main", "riset", "cari", "cari data", "key-2")
        assertEquals(msg.id, dup.id)
        assertEquals(1, bus.pendingFor("riset").size)
        bus.markSent(msg.id)
        val reply = bus.reply(msg.id, "riset", "hasil riset")
        assertEquals("hermes-main", reply.to)
        assertEquals(msg.id, reply.replyTo)
        assertEquals(RelayStatus.ACKED, bus.message(msg.id)?.status)
        assertEquals(listOf(reply.id), bus.inbox().map { it.id })
        // Reply dobel tidak menggandakan inbox.
        bus.reply(msg.id, "riset", "hasil riset")
        assertEquals(1, bus.inbox().size)
    }

    @Test
    fun retry_limitedThenFailed() {
        val bus = RelayBus(tempDir())
        val msg = bus.send("hermes-main", "coding", "fix", "perbaiki", "key-3")
        assertEquals(RelayStatus.QUEUED, bus.markFailed(msg.id, "x")?.status)
        assertEquals(RelayStatus.QUEUED, bus.markFailed(msg.id, "x")?.status)
        val failed = bus.markFailed(msg.id, "x")
        assertEquals(RelayStatus.FAILED, failed?.status)
        assertEquals(3, failed?.attempts)
        assertTrue(bus.pendingFor("coding").isEmpty())
    }

    @Test
    fun persistence_survivesNewInstance() {
        val dir = tempDir()
        val bus = RelayBus(dir)
        bus.register(RelayAgent("reviewer", "Agen Review", "review", "cek"))
        val msgs = bus.broadcast("hermes-main", "persist", "tetap ada", "key-4")
        bus.ack(msgs.first().id)
        val reopened = RelayBus(dir)
        assertTrue(reopened.agents().any { it.id == "reviewer" })
        assertEquals(4, reopened.outbox(limit = 50).size)
        assertEquals(
            RelayStatus.ACKED,
            reopened.message(msgs.first().id)?.status
        )
        assertTrue(File(dir, "relay.json").isFile)
    }

    @Test
    fun multiAccount_isolationAndSwitch() {
        val dir = tempDir()
        val bus = RelayBus(dir)
        bus.broadcast("hermes-main", "a", "pesan akun utama", "acc-a")
        val second = bus.addAccount("Akun Kerja", "kerja@contoh.id", "80%")
        assertEquals("manual", second.quotaSource)
        bus.switchAccount(second.id)
        assertEquals(second.id, bus.activeAccountId())
        // Inbox/outbox akun B bersih dari pesan akun A.
        assertTrue(bus.inbox().isEmpty())
        assertTrue(bus.outbox().isEmpty())
        assertTrue(bus.agents().all { it.accountId == second.id })
        val mainB = bus.mainAgentId()
        val msgsB = bus.broadcast(mainB, "b", "pesan akun kerja", "acc-b")
        assertEquals(3, msgsB.size)
        assertTrue(msgsB.all { it.accountId == second.id })
        bus.reply(msgsB.first().id, msgsB.first().to, "balasan B")
        assertEquals(1, bus.inbox().size)
        // Kembali ke A: tidak ada bocoran B.
        bus.switchAccount("utama")
        assertEquals(3, bus.outbox(limit = 50).size)
        assertTrue(bus.inbox().isEmpty())
        // Persistensi akun aktif + isolasi setelah reopen.
        bus.switchAccount(second.id)
        val reopened = RelayBus(dir)
        assertEquals(second.id, reopened.activeAccountId())
        assertEquals(1, reopened.inbox().size)
        assertEquals(2, reopened.accounts().size)
    }

    @Test
    fun team_commanderReviewRelayFlows() {
        val bus = RelayBus(tempDir())
        val members = bus.teamMembers()
        assertEquals(listOf("riset", "coding", "browser"), members.map { it.id })
        // Commander: tugas dibagi per anggota.
        val assignments = members.map {
            bus.send("hermes-main", it.id, "tim:commander", "bagian ${it.role}")
        }
        assignments.forEach { bus.reply(it.id, it.to, "hasil ${it.to}") }
        assertEquals(3, bus.inbox().size)
        assertTrue(assignments.all {
            bus.message(it.id)?.status == RelayStatus.ACKED
        })
        // Review: hasil pertama diteruskan ke reviewer.
        val first = bus.send("hermes-main", "riset", "tim:review", "draft")
        bus.reply(first.id, "riset", "draft v1")
        val review = bus.send(
            "hermes-main", "coding", "tim:review", "review: draft v1")
        bus.reply(review.id, "coding", "vonis: layak")
        assertTrue(bus.inbox(limit = 50).any { it.body.contains("vonis") })
        // Relay berantai: hasil A jadi input B jadi input C.
        var current = "tugas awal"
        for (member in members) {
            val msg = bus.send("hermes-main", member.id, "tim:relay", current)
            current = "hasil ${member.id} dari: ${msg.body}"
            bus.reply(msg.id, member.id, current)
        }
        assertTrue(current.contains("browser"))
        assertTrue(bus.inbox(limit = 50).any { it.body.contains("hasil browser") })
    }

    @Test
    fun tools_registeredAndGated() {
        val registry = ToolRegistry.hermesDefault()
        assertTrue(registry.spec("relay_broadcast")!!.requiresGate)
        assertTrue(registry.spec("a2a_send")!!.requiresGate)
        assertTrue(registry.spec("a2a_ack")!!.requiresGate)
        assertTrue(!registry.spec("a2a_inbox")!!.requiresGate)
        assertTrue(!registry.spec("account_list")!!.requiresGate)
        assertTrue(registry.spec("account_switch")!!.requiresGate)
        assertTrue(registry.spec("team_task")!!.requiresGate)
        assertTrue(
            registry.validate(
                "team_task", mapOf("mode" to "review", "task" to "cek")
            ) is ToolValidation.Ok
        )
        assertTrue(
            registry.validate(
                "relay_broadcast", mapOf("body" to "halo", "topic" to "uji")
            ) is ToolValidation.Ok
        )
        assertTrue(
            registry.validate("a2a_send", mapOf("to" to "riset"))
                is ToolValidation.Rejected
        )
    }
}
