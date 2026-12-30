package id.sukiapps.hermes

import id.sukiapps.hermes.data.agenthub.attachEmbeddings
import id.sukiapps.hermes.data.agenthub.parseFluxBase64
import id.sukiapps.hermes.data.mcp.McpClient
import id.sukiapps.hermes.domain.phase23.LaunchInfo
import id.sukiapps.hermes.domain.phase23.RagChunk
import id.sukiapps.hermes.domain.phase23.RagHybrid
import id.sukiapps.hermes.domain.phase23.ScheduledTaskSpec
import id.sukiapps.hermes.domain.phase23.SubagentExecutor
import id.sukiapps.hermes.domain.phase23.SubagentTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchingTest {
    @Test fun mcpSchemaFormDanValidasi() {
        val schema = Json.parseToJsonElement(
            """{"type":"object","properties":{
              "query":{"type":"string","description":"kata kunci"},
              "limit":{"type":"integer"},
              "exact":{"type":"boolean"}},"required":["query"]}"""
        ).jsonObject
        val fields = McpClient.parseSchema(schema)
        assertEquals(3, fields.size)
        assertTrue(fields.first { it.name == "query" }.required)
        val (args, err) = McpClient.buildArguments(fields,
            mapOf("query" to "hermes", "limit" to "5", "exact" to "true"))
        assertNull(err); assertNotNull(args)
        assertTrue(args.toString().contains("\"limit\":5.0"))
        val (_, err2) = McpClient.buildArguments(fields, mapOf("limit" to "x"))
        assertNotNull(err2) // query wajib kosong
        val (_, err3) = McpClient.buildArguments(fields,
            mapOf("query" to "a", "limit" to "bukan-angka"))
        assertNotNull(err3)
    }

    @Test fun embeddingRankingDanDegradasi() {
        val chunks = listOf(
            RagChunk("a#0", "a", "kucing tidur di rumah"),
            RagChunk("b#0", "b", "harga properti kendari naik"))
        val withEmb = attachEmbeddings(chunks, listOf(
            floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)))
        val hits = RagHybrid.search(withEmb, "properti",
            floatArrayOf(0f, 1f), topK = 2)
        assertEquals("b#0", hits.first().first.id)
        // Jumlah embedding tidak sama -> chunk apa adanya (TF-IDF jalan).
        val degraded = attachEmbeddings(chunks, listOf(floatArrayOf(1f)))
        assertNull(degraded[0].embedding)
    }

    @Test fun fluxParse() {
        assertEquals("QUJD", parseFluxBase64(
            """{"success":true,"result":{"image":"QUJD"}}"""))
        assertNull(parseFluxBase64("""{"success":false}"""))
    }

    @Test fun subagentReadOnlyBudgetTimeout() = runBlocking {
        val ex = SubagentExecutor(timeoutMs = 5_000) { "hasil ${it.id}" }
        val r = ex.runAll(listOf(
            SubagentTask("1", "baca a"),
            SubagentTask("2", "tulis b", readOnly = false)))
        assertTrue(r[0].ok); assertTrue(!r[1].ok)
        val slow = SubagentExecutor(timeoutMs = 50) {
            kotlinx.coroutines.delay(500); "lambat" }
        assertTrue(!slow.runAll(listOf(SubagentTask("3", "x")))[0].ok)
    }

    @Test fun scheduledAiDefaultTidakDisetujui() {
        assertTrue(!ScheduledTaskSpec("ringkas", 60).aiApproved)
        assertNull(ScheduledTaskSpec("ringkas", 60, aiApproved = true).validate())
    }

    @Test fun launchInfoKonsisten() {
        assertEquals(54, LaunchInfo.VERSION_CODE)
        assertTrue(LaunchInfo.CHANGELOG.isNotEmpty())
        assertTrue(LaunchInfo.PLAY_CHECKLIST.any { it.contains("SDK 36") })
        assertTrue(LaunchInfo.PRIVACY_DRAFT.any { it.contains("KeyVault") })
    }
}
