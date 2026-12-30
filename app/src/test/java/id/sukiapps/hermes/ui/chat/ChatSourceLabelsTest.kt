package id.sukiapps.hermes.ui.chat

import id.sukiapps.hermes.domain.manus.AgentStep
import id.sukiapps.hermes.domain.manus.AgentTask
import id.sukiapps.hermes.domain.manus.StepStatus
import id.sukiapps.hermes.domain.manus.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 14.28 (penanda sumber + B9): setiap blok chat berlabel sumber; chip
 * tool chat membawa jalurnya; ringkasan agen mencantumkan sumber +
 * label rencana + jumlah langkah.
 */
class ChatSourceLabelsTest {

    @Test
    fun label_ringkasanAgen_dariAwalanManusSelesai() {
        assertEquals(
            "Ringkasan agen",
            assistantSourceLabel("🤖 Manus selesai: audit\nStatus: COMPLETED")
        )
    }

    @Test
    fun label_balasanBiasa_adalahBalasanChatLLM() {
        assertEquals("Jawaban Hermes", assistantSourceLabel("Halo, ini jawaban."))
        assertEquals("Jawaban Hermes", assistantSourceLabel(""))
    }

    @Test
    fun chipToolChat_membawaNamaHasilDanJalur() {
        val label = chatToolEventLabel("web_fetch", true, 600)
        assertTrue(label.contains("web_fetch"))
        assertTrue(label.contains("selesai"))
        assertTrue(label.contains("600 ms"))
        assertTrue(label.contains("ms"))
    }

    @Test
    fun chipToolChat_gagal_menandaiSilangDanJalur() {
        val label = chatToolEventLabel("github_read_file", false, 1200)
        assertTrue(label.contains("gagal"))
        assertTrue(label.contains("ms"))
    }

    @Test
    fun ringkasan_mencantumkanSumberRencanaDanJumlahLangkah() {
        val task = AgentTask(
            id = "t1",
            goal = "audit",
            steps = listOf(
                AgentStep(
                    id = "s1",
                    title = "baca",
                    status = StepStatus.DONE,
                    output = "hasil baca"
                ),
                AgentStep(id = "s2", title = "tulis", status = StepStatus.PENDING)
            ),
            status = TaskStatus.COMPLETED,
            planLabel = "LLM"
        )
        val summary = manusSummary(task)
        assertTrue(summary.contains("Ringkasan agen"))
        assertTrue(summary.contains("Rencana: LLM"))
        assertTrue(summary.contains("dari 2 langkah"))
    }
}
