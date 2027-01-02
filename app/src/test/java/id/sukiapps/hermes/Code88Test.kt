package id.sukiapps.hermes

import id.sukiapps.hermes.domain.code88.CrdtEntry
import id.sukiapps.hermes.domain.code88.CrdtSync
import id.sukiapps.hermes.domain.code88.LocalBrain
import id.sukiapps.hermes.domain.code88.PluginEval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Code88Test {
    @Test fun crdtMergeLww() {
        val merged = CrdtSync.merge(
            listOf(CrdtEntry("a", "lama", 1, "x")),
            listOf(CrdtEntry("a", "baru", 2, "y"), CrdtEntry("b", "b", 1, "y"))
        )
        assertEquals("baru", merged.first { it.key == "a" }.value)
        assertEquals(2, merged.size)
        assertTrue(CrdtSync.conflicts(
            listOf(CrdtEntry("a", "1", 1, "x")),
            listOf(CrdtEntry("a", "2", 2, "y"))
        ).isNotEmpty())
    }

    @Test fun localBrainRamAndSummary() {
        assertTrue(LocalBrain.ramOk(8L * 1024 * 1024 * 1024))
        assertTrue(!LocalBrain.ramOk(2L * 1024 * 1024 * 1024))
        assertTrue(LocalBrain.summarizeOffline(
            "KPR subsidi membantu developer. Developer membangun rumah. Bank menyalurkan KPR subsidi."
        ).isNotBlank())
    }

    @Test fun evalHarness() {
        val results = PluginEval.runEval()
        assertEquals(results.size, results.count { it.passed })
    }
}
