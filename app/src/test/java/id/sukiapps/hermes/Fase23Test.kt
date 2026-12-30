package id.sukiapps.hermes

import id.sukiapps.hermes.data.mcp.McpClient
import id.sukiapps.hermes.data.mcp.McpServerConfig
import id.sukiapps.hermes.domain.phase23.ArtifactDoc
import id.sukiapps.hermes.domain.phase23.BranchNode
import id.sukiapps.hermes.domain.phase23.ConversationBranching
import id.sukiapps.hermes.domain.phase23.DeepResearchPlan
import id.sukiapps.hermes.domain.phase23.GenerationResult
import id.sukiapps.hermes.domain.phase23.ProjectWorkspace
import id.sukiapps.hermes.domain.phase23.RagChunk
import id.sukiapps.hermes.domain.phase23.RagHybrid
import id.sukiapps.hermes.domain.phase23.ResearchReport
import id.sukiapps.hermes.domain.phase23.ResearchSource
import id.sukiapps.hermes.domain.phase23.SandboxGuard
import id.sukiapps.hermes.domain.phase23.ScheduledTaskSpec
import id.sukiapps.hermes.domain.phase23.SubagentBudget
import id.sukiapps.hermes.domain.phase23.TraceEvent
import id.sukiapps.hermes.domain.phase23.TraceExport
import id.sukiapps.hermes.domain.phase23.UnsupportedMediaGenerator
import id.sukiapps.hermes.domain.phase23.VoiceSession
import id.sukiapps.hermes.domain.phase23.VoiceState
import id.sukiapps.hermes.domain.tools.ToolRisk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fase23Test {

    @Test
    fun mcp_allowlistAndRiskClassification() {
        val client = McpClient()
        val cfg = McpServerConfig("x", "https://mcp.example.com/mcp")
        assertNotNull(client.validateServer(cfg, emptySet()))
        assertNull(client.validateServer(cfg, setOf(cfg.url)))
        assertEquals(
            ToolRisk.WRITE,
            McpClient.classifyRisk("create_issue", "membuat issue")
        )
        assertEquals(
            ToolRisk.READ_ONLY,
            McpClient.classifyRisk("search_docs", "mencari dokumen")
        )
    }

    @Test
    fun rag_hybridKeywordAndVector_cited() {
        val chunks = RagHybrid.chunk("catatan", "Harga rumah subsidi Kendari. ".repeat(50)) +
            listOf(
                RagChunk("a#0", "a", "resep rendang sapi", floatArrayOf(1f, 0f)),
                RagChunk("b#0", "b", "harga rumah Kendari", floatArrayOf(0f, 1f))
            )
        val kw = RagHybrid.search(chunks, "harga rumah kendari")
        assertTrue(kw.isNotEmpty())
        assertTrue(RagHybrid.citedContext(kw).contains("[1]"))
        val vec = RagHybrid.search(
            chunks, "xyz", queryEmbedding = floatArrayOf(1f, 0f)
        )
        assertEquals("a#0", vec.first().first.id)
    }

    @Test
    fun project_branching_artifact() {
        val p = ProjectWorkspace("1", "BARUGA", "Fokus tawar-menawar.")
            .withConversation(7L)
        assertTrue(p.systemBlock().contains("BARUGA"))
        assertTrue(7L in p.conversationIds)

        val nodes = listOf(
            BranchNode(1, null, "main"),
            BranchNode(2, 1, "main"),
            BranchNode(3, 2, "main")
        )
        val forked = ConversationBranching.fork(nodes, 2, "cabang-a")
        assertEquals(3, ConversationBranching.pathTo(nodes, 3).size)
        assertEquals(
            listOf(1L, 2L, 4L),
            ConversationBranching.pathTo(forked, 4).map { it.messageId }
        )

        var doc = ArtifactDoc("d1", "Laporan", "dokumen")
        doc = doc.edit("v1").edit("v2")
        assertEquals("v2", doc.current)
        assertEquals("v1", doc.revert(0).current)
    }

    @Test
    fun scheduled_antiRunaway_andGenerationHonest() = runBlocking {
        assertNull(ScheduledTaskSpec("ringkas berita", 60).validate())
        assertNotNull(ScheduledTaskSpec("buat jadwal baru tiap jam", 60).validate())
        assertNotNull(ScheduledTaskSpec("x", 5).validate())
        val r = UnsupportedMediaGenerator.generateImage("kucing")
        assertTrue(r is GenerationResult.Unsupported)
        assertFalse(UnsupportedMediaGenerator.supported)
    }

    @Test
    fun deepResearch_subagent_voice_sandbox_trace() {
        val plan = DeepResearchPlan.fromQuestion("Harga emas hari ini?")
        assertNull(plan.validate())
        val empty = ResearchReport.build("q", "klaim", emptyList())
        assertTrue(empty.contains("tanpa bukti"))
        val report = ResearchReport.build(
            "q", "Temuan [1].",
            listOf(ResearchSource("Sumber", "https://example.com", "s"))
        )
        assertTrue(report.contains("https://example.com"))

        val budget = SubagentBudget()
        assertFalse(budget.tryStart(readOnly = false))
        assertTrue(budget.tryStart(true)); assertTrue(budget.tryStart(true))
        assertTrue(budget.tryStart(true)); assertFalse(budget.tryStart(true))
        budget.finish(); assertEquals(2, budget.activeCount())

        val voice = VoiceSession()
        voice.startListening(); voice.onFinalTranscript(); voice.onReplyReady()
        assertEquals(VoiceState.SPEAKING, voice.state)
        assertTrue(voice.onBargeIn())
        assertEquals(VoiceState.LISTENING, voice.state)

        assertTrue(SandboxGuard.isInsideWorkspace("/tmp/ws", "/tmp/ws/a.txt"))
        assertFalse(SandboxGuard.isInsideWorkspace("/tmp/ws", "/tmp/ws/../etc/passwd"))
        assertTrue(SandboxGuard.commandAllowed("ls -la"))
        assertFalse(SandboxGuard.commandAllowed("rm -rf /"))
        assertFalse(SandboxGuard.commandAllowed("curl https://x.com"))

        val json = TraceExport.toJson(
            listOf(TraceEvent(1L, "tool", "web_fetch \"ok\"", 12, true))
        )
        assertTrue(json.contains("\\\"ok\\\""))
    }
}
