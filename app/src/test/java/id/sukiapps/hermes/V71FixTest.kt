package id.sukiapps.hermes

import id.sukiapps.hermes.data.remote.AgentRunClient
import id.sukiapps.hermes.domain.tools.SafeCalculator
import id.sukiapps.hermes.ui.chat.ToolEventUi
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import id.sukiapps.hermes.util.Markdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V71FixTest {
    @Test fun brokenTableNormalizedNoShiftEmptyRowsDropped() {
        val md = """
            | # | Agen | Peran |
            | --- | --- | --- |
            | 1 | Alpha | Python |
            | | | |
            | 2 | Beta | Kotlin | ekstra |
            | 3 | Gamma |
        """.trimIndent()
        val table = Markdown.parseBlocks(md).filterIsInstance<Markdown.Block.Table>().single()
        assertEquals(listOf("#", "Agen", "Peran"), table.headers.map { it.text })
        assertEquals(3, table.rows.size)
        assertEquals(listOf("1", "Alpha", "Python"), table.rows[0].map { it.text })
        assertEquals(listOf("2", "Beta", "Kotlin | ekstra"), table.rows[1].map { it.text })
        assertEquals(listOf("3", "Gamma", ""), table.rows[2].map { it.text })
    }

    @Test fun invalidTableFallsBackRaw() {
        val blocks = Markdown.parseBlocks("| A | B |\n| bukan separator |\n| 1 | 2 |")
        assertTrue(blocks.any { it is Markdown.Block.Code && it.language == "tabel-mentah" })
    }

    @Test fun sqlAndUnderscoreStayCode() {
        val blocks = Markdown.parseBlocks(
            "CREATE TABLE model_data (id INTEGER, status TEXT);\n" +
                "SELECT model_data FROM agent_files;")
        assertTrue(blocks.any {
            it is Markdown.Block.Code && it.code.contains("model_data") &&
                it.code.contains("agent_files")
        })
        val para = Markdown.parseBlocks("Kolom model_data dan agent_files tetap utuh.")
            .filterIsInstance<Markdown.Block.Paragraph>().single()
        assertTrue(para.text.text.contains("model_data"))
        assertTrue(para.text.text.contains("agent_files"))
    }

    @Test fun calculatorNoFloatingNoise() {
        val v = SafeCalculator.evaluate(
            "(1000000 * 0.25 * 70000000 * 500000000) / 1000000000").getOrThrow()
        assertEquals("8.750.000.000.000", SafeCalculator.format(v))
    }

    @Test fun stripMapperStagesAndVisibility() {
        val search = ToolEventUi("web_search", "RUNNING", false, 0, "", "Cari web")
        assertEquals(ToolStripStage.SEARCH, ToolStatusMapper.stageFor(search))
        assertTrue(ToolStatusMapper.visible(false, listOf(
            search.copy(phase = "FAILED", ok = false))))
        assertFalse(ToolStatusMapper.visible(false, listOf(
            search.copy(phase = "SUCCESS", ok = true, durationMs = 123))))
        assertEquals("Hitung", ToolStatusMapper.humanName("calculator"))
    }

    @Test fun agentSseParse() {
        val ev = AgentRunClient.parseSseLine(
            "approval_request", "data: {\"run_id\":\"r1\",\"tool\":\"todo_add\"}")
        assertEquals("approval_request", ev?.type)
        assertEquals("r1", ev?.data?.optString("run_id"))
    }
}
