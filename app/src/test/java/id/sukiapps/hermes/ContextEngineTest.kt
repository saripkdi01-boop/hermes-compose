package id.sukiapps.hermes

import id.sukiapps.hermes.domain.ChatMessage
import id.sukiapps.hermes.domain.context.ContextBudget
import id.sukiapps.hermes.domain.context.ContextEngine
import id.sukiapps.hermes.domain.context.TokenEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextEngineTest {

    private fun msg(role: String, text: String) = ChatMessage(role, text)

    @Test
    fun shortHistory_allIncluded_noSummary() {
        val history = listOf(msg("user", "halo"), msg("assistant", "hai"))
        val r = ContextEngine.assemble("system", null, history, "lanjut?")
        assertEquals(2, r.includedMessages)
        assertFalse(r.summaryUsed)
        assertEquals("", r.note)
        assertEquals("lanjut?", r.prompt)
    }

    @Test
    fun longHistory_recentKept_oldSummarized_transparent() {
        val history = (1..200).map {
            msg(if (it % 2 == 0) "assistant" else "user",
                "Pesan nomor $it tentang proyek Hermes dan konteks panjang. ".repeat(4))
        }
        val r = ContextEngine.assemble(
            "system prompt", null, history, "ringkas proyek Hermes",
            budget = ContextBudget(contextWindow = 8_192)
        )
        assertTrue(r.summaryUsed)
        assertTrue(r.summarizedMessages > 0)
        assertTrue(r.note.contains("diringkas"))
        // Pesan terbaru harus ikut.
        assertTrue(r.history.any { it.content.contains("nomor 200") })
        // Estimasi tidak melebihi anggaran secara liar.
        assertTrue(r.estimatedTokens <= r.inputBudget + 600)
    }

    @Test
    fun summary_distinguishesCategories() {
        val history = listOf(
            msg("user", "Kita putuskan pakai opsi B untuk database."),
            msg("user", "Saya lebih suka tema gelap, jangan pakai hijau."),
            msg("user", "Tugas nanti: lanjutkan migrasi dan kerjakan backup."),
            msg("assistant", "Apakah server sudah siap?"),
            msg("user", "Fakta: aplikasi dipakai di Kendari.")
        ) + (1..60).map { msg("user", "isi lama $it ".repeat(30)) }
        val summary = ContextEngine.summarize(history, 0, history.lastIndex, 1_200)
        assertTrue(summary.contains("Keputusan"))
        assertTrue(summary.contains("Preferensi user"))
        assertTrue(summary.contains("Tugas terbuka"))
        assertTrue(summary.contains("Belum diketahui"))
        assertTrue(summary.contains("Ringkasan konteks otomatis"))
    }

    @Test
    fun hugePrompt_truncatedMiddle_withMarker_originalUntouched() {
        val prompt = "A".repeat(50_000) + "AKHIR"
        val r = ContextEngine.assemble(
            "system", null, emptyList(), prompt,
            budget = ContextBudget(contextWindow = 4_096)
        )
        assertTrue(r.promptTruncated)
        assertTrue(r.prompt.contains("dipotong"))
        assertTrue(r.prompt.length < prompt.length)
        assertTrue(r.note.contains("dipotong"))
    }

    @Test
    fun relevantOldMessage_preferredOverIrrelevant() {
        val history = listOf(
            msg("user", "Kata sandi wifi kantor adalah rahasia-xyz untuk tamu."),
        ) + (1..40).map { msg("assistant", "obrolan lain $it ".repeat(20)) } +
            listOf(msg("user", "pesan terakhir"))
        val r = ContextEngine.assemble(
            "system", null, history, "apa kata sandi wifi kantor?",
            budget = ContextBudget(contextWindow = 6_144)
        )
        val joined = r.history.joinToString("\n") { it.content }
        assertTrue(joined.contains("rahasia-xyz"))
    }

    @Test
    fun tokenEstimator_conservative() {
        assertEquals(0, TokenEstimator.estimate(""))
        assertTrue(TokenEstimator.estimate("a".repeat(400)) >= 100)
    }

    @Test
    fun budget_reservesOutputAndTools() {
        val b = ContextBudget(contextWindow = 32_768, reserveOutput = 2_048,
            reserveTools = 1_024, safetyMargin = 512)
        assertEquals(32_768 - 2_048 - 1_024 - 512, b.inputBudget)
    }
}
