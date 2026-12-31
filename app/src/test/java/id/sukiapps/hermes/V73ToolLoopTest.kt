package id.sukiapps.hermes

import id.sukiapps.hermes.domain.tools.ToolEvidence
import id.sukiapps.hermes.domain.tools.ToolLoopGuard
import id.sukiapps.hermes.domain.tools.ToolLoopPolicy
import id.sukiapps.hermes.domain.tools.summarizeToolResult
import id.sukiapps.hermes.ui.chat.ToolEventUi
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V73ToolLoopTest {

    @Test
    fun adaptiveRounds_repoExplorationGetsEight_generalSix() {
        assertEquals(200, ToolLoopGuard.maxRoundsForPrompt(
            "ambil repo terbaik buat development a2a protokol"))
        assertEquals(200, ToolLoopGuard.maxRoundsForPrompt("hitung 2+2"))
    }

    @Test
    fun limitReached_stillSynthesizesFromEvidence() {
        val guard = ToolLoopGuard(maxRounds = 2)
        assertTrue(guard.tryAcquire())
        assertTrue(guard.tryAcquire())
        assertTrue(ToolLoopPolicy.shouldSynthesize(guard, modelWantsTools = true))
        val evidence = listOf(
            ToolEvidence("repo_search", true, "kandidat a2aproject/A2"),
            ToolEvidence("repo_readme", false, "404 belum terverifikasi")
        )
        val instruction = ToolLoopPolicy.synthesisInstruction(evidence, incomplete = true)
        assertTrue(instruction.contains("PUTARAN SINTESIS FINAL"))
        assertTrue(instruction.contains("Dilarang menjawab hanya bahwa batas tercapai"))
        assertTrue(instruction.contains("belum terverifikasi"))
        val fallback = ToolLoopPolicy.fallbackSynthesis(evidence)
        assertTrue(fallback.contains("temuan sementaranya"))
        assertTrue(fallback.contains("Lanjutkan eksplorasi"))
        assertFalse(fallback.trim() == "(Batas putaran tool tercapai — jawaban dihentikan di sini.)")
    }

    @Test
    fun deduplication_signatureIgnoresWhitespace() {
        val a = ToolLoopPolicy.signature("repo_info", "{\"owner\":\"a2aproject\",\"repo\":\"A2\"}")
        val b = ToolLoopPolicy.signature("repo_info", "{ \"owner\" : \"a2aproject\", \"repo\" : \"A2\" }")
        assertEquals(a, b)
    }

    @Test
    fun continuation_doesNotRepeatSuccessfulTools() {
        val prompt = ToolLoopPolicy.continuationPrompt(
            "repo A2A terbaik?",
            listOf(
                ToolEvidence("repo_search", true, "Putaran 1/8 · kandidat ditemukan"),
                ToolEvidence("repo_readme", false, "Putaran 2/8 · 404")
            )
        )
        assertTrue(prompt.contains("SUDAH berhasil — jangan ulangi"))
        assertTrue(prompt.contains("repo_search"))
        assertTrue(prompt.contains("hanya coba lagi bila strategi/argumen berubah"))
        assertTrue(prompt.contains("lisensi"))
        assertTrue(prompt.contains("Android/Kotlin"))
    }

    @Test
    fun largeToolResult_summarizedKeepingKeyLines() {
        val big = buildString {
            append("awal ".repeat(2_000))
            append("\nLicense: Apache-2.0\n")
            append("Android Kotlin SDK https://github.com/a2aproject/A2\n")
            append("tengah ".repeat(2_000))
            append("\nakhir penting")
        }
        val out = summarizeToolResult(big, maxChars = 5_000)
        assertTrue(out.length <= 5_000)
        assertTrue(out.contains("Apache-2.0"))
        assertTrue(out.contains("Android Kotlin SDK"))
        assertTrue(out.contains("diringkas/dipotong"))
    }

    @Test
    fun stripMapper_synthesisRoundAndContinue() {
        val running = ToolEventUi(
            "synthesis", "RUNNING", false, 0,
            "Putaran 8/8 · Menyusun jawaban dari bukti terkumpul…", ""
        )
        assertEquals(ToolStripStage.SYNTHESIS, ToolStatusMapper.stageFor(running))
        assertEquals("Menyusun jawaban", ToolStatusMapper.humanName("synthesis"))
        assertEquals("Putaran 8/8", ToolStatusMapper.roundLabel(listOf(running)))
        val cont = running.copy(phase = "CONTINUE", ok = true)
        assertTrue(ToolStatusMapper.canContinue(listOf(cont)))
        assertTrue(ToolStatusMapper.visible(false, listOf(cont)))
    }
}
