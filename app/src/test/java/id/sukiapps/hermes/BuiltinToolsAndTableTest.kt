package id.sukiapps.hermes

import id.sukiapps.hermes.data.remote.SseClient
import id.sukiapps.hermes.domain.ChatRequest
import id.sukiapps.hermes.domain.tools.AgentFileGuard
import id.sukiapps.hermes.domain.tools.MemoryRecall
import id.sukiapps.hermes.domain.tools.SafeCalculator
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.domain.tools.ToolValidation
import id.sukiapps.hermes.ui.chat.MarkdownTableLayout
import id.sukiapps.hermes.ui.chat.TableCellAlignment
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BuiltinToolsAndTableTest {

    @Test
    fun registry_defaultReadOnlyToolsAndValidation() {
        val registry = ToolRegistry.hermesDefault()
        assertEquals(
            setOf(
                "web_fetch", "web_search", "current_time", "calculator",
                "memory_recall", "agent_files_list", "agent_files_read",
                "github_repos", "github_repo", "github_readme", "github_tree",
                "github_file", "github_build_status", "vercel_projects",
                "vercel_deployments", "vercel_domains", "vercel_logs",
                "github_write_file", "github_create_branch", "github_create_issue",
                "github_create_pr", "vercel_redeploy", "vercel_promote", "vercel_rollback",
                "repo_search", "repo_info", "repo_readme", "repo_tree", "repo_file",
                "repo_refs", "repo_issues", "file_info", "file_range", "file_search",
                "hermes_self_status", "python_isolated_run", "wasm_run", "memory_search_local", "python_compile", "python_analyze", "python_run", "repo_install",
                "tool_install", "tool_list", "tool_remove", "tool_propose",
                "dynamic_tool_run", "browser_extract", "browser_backend",
                "self_upgrade_plan", "self_upgrade_execute", "self_upgrade_status",
                "self_upgrade_rollback", "research_collect", "research_export",
                "research_recheck", "manus_task", "a2a_card", "shell_run", "js_run", "sql_run", "subagent_parallel", "a2a_fanout", "checkpoint_save", "checkpoint_resume", "observability_status", "browser_verify", "subagent_full", "relay_broadcast", "a2a_send", "a2a_inbox", "a2a_ack", "account_list", "account_switch", "team_task", "account_add", "agent_list", "group_create", "group_list", "broadcast", "quota_status", "quota_update", "notebook_list", "notebook_save", "notebook_delete", "shortcut_list", "shortcut_save", "shortcut_use", "isolated_site_list", "isolated_site_add", "api_agent_list", "api_agent_add", "sync_status", "activity_list", "share_file", "design_brief", "design_analyze", "penpot_task", "code_task", "ui_test", "model_status", "project_status"
            ),
            registry.names()
        )
        assertTrue(registry.specs.filter { it.name in setOf("github_write_file","github_create_branch","github_create_issue","github_create_pr","vercel_redeploy","vercel_promote","vercel_rollback") }.all { it.requiresGate })
        assertTrue(
            registry.validate("web_search", mapOf("query" to "hermes", "limit" to 5.0))
                is ToolValidation.Ok
        )
        assertTrue(
            registry.validate("web_search", mapOf("query" to "hermes", "limit" to 99.0))
                is ToolValidation.Rejected
        )
        assertTrue(
            registry.validate("calculator", mapOf("expression" to "2+2"))
                is ToolValidation.Ok
        )
        assertTrue(
            registry.validate("agent_files_read", mapOf("name" to "memory.md"))
                is ToolValidation.Ok
        )
    }

    @Test
    fun sseBuildBody_containsAllRegistryTools() {
        val client = SseClient(OkHttpClient())
        val body = client.buildBody(
            ChatRequest(
                model = "deepseek-1214-unrestricted",
                systemPrompt = "system",
                history = emptyList(),
                prompt = "halo"
            ),
            withTools = true
        )
        val tools = body["tools"]!!.jsonArray
        val names = tools.map {
            it.jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content
        }
        assertEquals(ToolRegistry.hermesDefault().specs.map { it.name }, names)
        val search = tools.first {
            it.jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content ==
                "web_search"
        }.jsonObject["function"]!!.jsonObject
        val params = search["parameters"]!!.jsonObject
        assertTrue(params["properties"]!!.jsonObject.containsKey("query"))
        assertTrue(params["properties"]!!.jsonObject.containsKey("limit"))
        assertEquals(
            listOf("query"),
            params["required"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
    }

    @Test
    fun calculator_safeArithmetic() {
        assertEquals(20.0, SafeCalculator.evaluate("(12,5 + 2.5) * 4 / 3").getOrThrow(), 0.0001)
        assertEquals(1.0, SafeCalculator.evaluate("10 % 3").getOrThrow(), 0.0001)
        assertTrue(SafeCalculator.evaluate("1/0").isFailure)
        assertTrue(SafeCalculator.evaluate("sqrt(4)").isFailure)
        assertTrue(SafeCalculator.evaluate("2; rm -rf").isFailure)
        assertTrue(SafeCalculator.evaluate("1+".repeat(150)).isFailure)
    }

    @Test
    fun agentFileGuard_blocksTraversal() {
        val dir = Files.createTempDirectory("hermes-agent").toFile()
        try {
            assertTrue(AgentFileGuard.isAllowedName("memory.md"))
            assertTrue(AgentFileGuard.isAllowedName("SKILL.md"))
            assertFalse(AgentFileGuard.isAllowedName("../memory.md"))
            assertFalse(AgentFileGuard.isAllowedName("sub/memory.md"))
            assertFalse(AgentFileGuard.isAllowedName("secret.txt"))
            assertEquals(
                File(dir, "todo.md").canonicalFile,
                AgentFileGuard.resolve(dir, "todo.md")
            )
            assertEquals(null, AgentFileGuard.resolve(dir, "../todo.md"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun memoryRecall_findsRankedSnippets() {
        val hits = MemoryRecall.search(
            docs = listOf(
                "memory-v2.md" to "Suki fokus Vivo Y27s.\n\nBARUGA untuk penjual Kendari.",
                "todo.md" to "Uji Hermes di Vivo Y27s dan SearXNG lokal."
            ),
            query = "Vivo Y27s",
            limit = 5
        )
        assertEquals(2, hits.size)
        assertTrue(MemoryRecall.format(hits).contains("Vivo Y27s"))
    }

    @Test
    fun tableLayout_masterpromptTwoColumnsFitsPhone() {
        val widths = MarkdownTableLayout.columnWidthsDp(
            headers = listOf("Komponen", "Fakta"),
            rows = listOf(
                listOf("APK", "Hermes Android native Kotlin, id.sukiapps.hermes, Room/SQLite, SSE streaming ke Jerouter, lampiran, TTS, persona, backup ZIP, konektor GitHub/Telegram/Termux."),
                listOf("Backend", "muse-vm port 8766 via SSH forward; Tanya Upin one-shot, jawaban 1-2 menit, tanpa tool."),
                listOf("Provider", "Jerouter OpenAI-compatible; dukungan tools belum terverifikasi.")
            ),
            availableDp = 340
        )
        assertEquals(2, widths.size)
        assertTrue(widths.all { it >= 96 })
        assertTrue(widths.sum() <= 340)
        assertTrue(widths[1] > widths[0])
    }

    @Test
    fun tableLayout_numericAndManyColumns() {
        val headers = listOf("Produk", "Harga", "Qty", "Diskon", "Total", "Tanggal")
        val rows = listOf(
            listOf("Landing Page", "Rp99.000", "2", "10%", "Rp178.200", "2026-12-30"),
            listOf("Company Profile", "Rp299.000", "1", "0%", "Rp299.000", "2026-12-31")
        )
        val widths = MarkdownTableLayout.columnWidthsDp(headers, rows, availableDp = 340)
        assertEquals(6, widths.size)
        assertTrue(widths.all { it >= 92 })
        assertTrue(widths.sum() > 340) // scroll horizontal di dalam bubble
        assertEquals(
            TableCellAlignment.RIGHT,
            MarkdownTableLayout.alignmentForColumn("Harga", rows.map { it[1] })
        )
        assertEquals(
            TableCellAlignment.RIGHT,
            MarkdownTableLayout.alignmentForColumn("Diskon", rows.map { it[3] })
        )
        assertEquals(
            TableCellAlignment.CENTER,
            MarkdownTableLayout.alignmentForColumn("Tanggal", rows.map { it[5] })
        )
    }

    @Test
    fun tableTsv_readyForExcel() {
        val tsv = MarkdownTableLayout.toTsv(
            listOf("Nama", "Total"),
            listOf(listOf("A\tB", "Rp99.000"), listOf("C\nD", "Rp299.000"))
        )
        assertEquals("Nama\tTotal\nA B\tRp99.000\nC D\tRp299.000", tsv)
    }
}

class SyncContractTest {
    @org.junit.Test fun probeCacheBoundToBaseUrlAndModel() {
        val raw = id.sukiapps.hermes.data.local.AppPrefs.encodeToolSupport(
            "", "https://je.jerouter.web.id/v1/", "deepseek-1214-unrestricted", "SUPPORTED")
        org.junit.Assert.assertEquals("SUPPORTED",
            id.sukiapps.hermes.data.local.AppPrefs.decodeToolSupport(
                raw, "https://je.jerouter.web.id/v1", "deepseek-1214-unrestricted"))
        // Ganti provider/model = UNKNOWN, tidak memakai cache basi.
        org.junit.Assert.assertEquals("UNKNOWN",
            id.sukiapps.hermes.data.local.AppPrefs.decodeToolSupport(
                raw, "https://lain.example/v1", "deepseek-1214-unrestricted"))
        org.junit.Assert.assertEquals("UNKNOWN",
            id.sukiapps.hermes.data.local.AppPrefs.decodeToolSupport(
                raw, "https://je.jerouter.web.id/v1", "model-lain"))
        // Entri lama tanpa base URL tidak dipercaya.
        org.junit.Assert.assertEquals("UNKNOWN",
            id.sukiapps.hermes.data.local.AppPrefs.decodeToolSupport(
                "deepseek-1214-unrestricted=SUPPORTED",
                "https://je.jerouter.web.id/v1", "deepseek-1214-unrestricted"))
    }

    @org.junit.Test fun agentFileSignatureChangesOnEdit() {
        val a = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("todo.md", 10L, 100L)))
        val b = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("todo.md", 11L, 100L)))
        val c = id.sukiapps.hermes.data.agent.AgentFiles.signatureOf(
            listOf(Triple("todo.md", 10L, 200L)))
        org.junit.Assert.assertNotEquals(a, b)
        org.junit.Assert.assertNotEquals(a, c)
    }
}
