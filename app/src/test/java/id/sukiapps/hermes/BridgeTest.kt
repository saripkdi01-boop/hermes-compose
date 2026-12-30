package id.sukiapps.hermes

import id.sukiapps.hermes.domain.bridge.Bridge
import org.junit.Assert.*
import org.junit.Test

class BridgeTest {
    @Test fun statusJujurBelumTersambung() {
        val s = Bridge.statusText(Bridge.Health(true, false, 2, "antrean lokal"))
        assertTrue(s.contains("belum tersambung ke Zoro"))
        assertTrue(Bridge.statusText(Bridge.Health(true, true, 0, "ok"))
            .contains("Tersambung ke Zoro"))
        assertTrue(Bridge.statusText(Bridge.Health(false, false, 0, "refused"))
            .contains("TIDAK jalan"))
    }
    @Test fun portDanTeks() {
        assertTrue(Bridge.validPort(8765)); assertFalse(Bridge.validPort(80))
        assertNotNull(Bridge.validateText("  "))
        assertNull(Bridge.validateText("halo"))
    }
    @Test fun balasanBaruSaja() {
        val msgs = listOf(
            Bridge.Message("1", "ke_zoro", "a", 1, "queued"),
            Bridge.Message("2", "dari_zoro", "b", 2, "received"),
            Bridge.Message("3", "dari_zoro", "c", 3, "received"))
        assertEquals(listOf("3"),
            Bridge.newReplies(msgs, setOf("2")).map { it.id })
    }
    @Test fun sseParseBackoffMergeMode() {
        val m = Bridge.parseSseData(
            "data: {\"id\":\"9\",\"direction\":\"dari_zoro\",\"text\":\"siap\",\"at\":5,\"status\":\"received\"}")
        assertEquals("9", m?.id); assertEquals("siap", m?.text)
        assertNull(Bridge.parseSseData(": ping"))
        assertNull(Bridge.parseSseData("data: bukan-json"))
        assertEquals(1000L, Bridge.backoffMs(0))
        assertEquals(16000L, Bridge.backoffMs(4))
        assertEquals(30000L, Bridge.backoffMs(9))
        val merged = Bridge.merge(listOf(m!!), m)
        assertEquals(1, merged.size) // dedup id
        assertTrue(Bridge.modeText(true, true).contains("REAL-TIME"))
        assertTrue(Bridge.modeText(false, false).contains("cadangan polling"))
    }
    @Test fun perintahTermux() {
        assertTrue(Bridge.startCommand(8765).contains("BRIDGE_PORT=8765"))
        assertTrue(Bridge.stopCommand().contains("zoro_bridge.py"))
    }
}
