package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.PromptJob
import id.sukiapps.hermes.domain.runtime.PromptJobKind
import id.sukiapps.hermes.domain.runtime.PromptJobStatus
import id.sukiapps.hermes.domain.runtime.PromptQueueCore
import id.sukiapps.hermes.domain.runtime.PromptQueueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V86PromptQueueTest {
    @Test fun klasifikasiPromptSusulan() {
        assertEquals(PromptJobKind.STOP, PromptQueueCore.classifyFallback("berhenti sekarang"))
        assertEquals(PromptJobKind.PRIORITY, PromptQueueCore.classifyFallback("prioritas kerjakan ini"))
        assertEquals(PromptJobKind.CORRECTION, PromptQueueCore.classifyFallback("koreksi, bukan begitu"))
        assertEquals(PromptJobKind.CONTEXT, PromptQueueCore.classifyFallback("tambahan konteks: Vivo Y27s"))
        assertEquals(PromptJobKind.NORMAL, PromptQueueCore.classifyFallback("buatkan ringkasan"))
    }

    @Test fun orderingSteeringPrioritasFifo() {
        val jobs = listOf(
            PromptJob("a", 1, "normal", seq = 1),
            PromptJob("b", 1, "prioritas", PromptJobKind.PRIORITY, 60, seq = 3),
            PromptJob("c", 1, "koreksi", PromptJobKind.CORRECTION, 80, seq = 4,
                status = PromptJobStatus.STEERING),
            PromptJob("d", 1, "normal2", seq = 2)
        )
        assertEquals(listOf("c", "b", "a", "d"), PromptQueueCore.ordered(jobs).map { it.id })
        assertEquals("c", PromptQueueCore.nextRunnable(jobs, 1)?.id)
    }

    @Test fun transisiTerminalTidakBangkit() {
        assertTrue(PromptQueueCore.canTransitionFallback(
            PromptJobStatus.STEERING, PromptJobStatus.RUNNING))
        assertTrue(PromptQueueCore.canTransitionFallback(
            PromptJobStatus.RUNNING, PromptJobStatus.WAITING_APPROVAL))
        assertFalse(PromptQueueCore.canTransitionFallback(
            PromptJobStatus.COMPLETED, PromptJobStatus.RUNNING))
        assertFalse(PromptQueueCore.canTransitionFallback(
            PromptJobStatus.QUEUED, PromptJobStatus.COMPLETED))
    }

    @Test fun storeDurableMultiJobDanRecoveryPaused() {
        val dir = Files.createTempDirectory("hermes-queue").toFile()
        try {
            val file = File(dir, "prompt-queue.json")
            val store = PromptQueueStore(file)
            store.save(listOf(
                PromptJob("1", 7, "pertama", seq = 1),
                PromptJob("2", 7, "kedua", seq = 2,
                    status = PromptJobStatus.RUNNING, attempts = 1),
                PromptJob("3", 7, "koreksi", PromptJobKind.CORRECTION, 80, seq = 3,
                    status = PromptJobStatus.STEERING)
            ))
            val loaded = PromptQueueStore(file).load()
            assertEquals(3, loaded.size)
            assertEquals(PromptJobStatus.PAUSED,
                loaded.first { it.id == "2" }.status)
            assertEquals(PromptJobStatus.STEERING,
                loaded.first { it.id == "3" }.status)
            assertTrue(file.readText().contains("pertama"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
