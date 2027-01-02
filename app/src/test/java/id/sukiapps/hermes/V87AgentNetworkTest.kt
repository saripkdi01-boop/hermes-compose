package id.sukiapps.hermes

import id.sukiapps.hermes.domain.network.AgentNetworkCore
import id.sukiapps.hermes.domain.network.AgentNetworkStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Calendar

class V87AgentNetworkTest {
    private fun tempStore(): Pair<AgentNetworkStore, File> {
        val dir = Files.createTempDirectory("hermes-net").toFile()
        val file = File(dir, "agent-network.json")
        return AgentNetworkStore(file) to file
    }

    @Test fun cronParseDanSlot() {
        assertNotNull(AgentNetworkCore.parseCron("30 7 * * *"))
        assertNotNull(AgentNetworkCore.parseCron("*/15 7-18 * * 1-5"))
        assertNull(AgentNetworkCore.parseCron("61 * * * *"))
        assertNull(AgentNetworkCore.parseCron("* * *"))
        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 2, 7, 30, 0)
        }
        assertEquals("2027-01-02T07:30", AgentNetworkCore.slotKey("30 7 * * *", cal))
        cal.set(Calendar.MINUTE, 31)
        assertNull(AgentNetworkCore.slotKey("30 7 * * *", cal))
    }

    @Test fun claimIdempotenDurableDanAudit() {
        val (store, file) = tempStore()
        assertNull(store.addAccount("muse", "Surya utama"))
        assertNotNull(store.addAccount("muse", "cookie import"))
        assertNull(store.addAgent("mr X", "commander"))
        assertNull(store.addSchedule("Brief pagi", "30 7 * * *", false))
        val cal = Calendar.getInstance().apply { set(2027, Calendar.JANUARY, 2, 7, 30, 0) }
        assertEquals(1, store.claimDue(cal).size)
        assertEquals(0, store.claimDue(cal).size)
        val reopened = AgentNetworkStore(file)
        assertEquals(0, reopened.claimDue(cal).size)
        assertEquals(1, reopened.state.jobs.size)
        assertTrue(reopened.verifyAudit())
    }

    @Test fun approvalBerisiko() {
        val (store, _) = tempStore()
        assertNull(store.addSchedule("Berisiko", "0 9 * * *", true))
        val cal = Calendar.getInstance().apply { set(2027, Calendar.JANUARY, 2, 9, 0, 0) }
        val jobs = store.claimDue(cal)
        assertEquals(1, jobs.size)
        assertEquals("waiting_approval", jobs[0].status)
        val apr = store.state.approvals.single()
        store.decideApproval(apr.id, true)
        assertEquals("queued", store.state.jobs.single().status)
        assertTrue(store.verifyAudit())
    }
}
