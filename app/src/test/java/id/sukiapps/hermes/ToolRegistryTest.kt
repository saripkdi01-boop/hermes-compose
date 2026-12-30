package id.sukiapps.hermes

import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.domain.tools.ToolLoopGuard
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.domain.tools.ToolValidation
import id.sukiapps.hermes.domain.tools.capToolResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryTest {

    private val registry = ToolRegistry.hermesDefault()

    @Test
    fun validWebFetch_ok() {
        val v = registry.validate("web_fetch", mapOf("url" to "https://example.com"))
        assertTrue(v is ToolValidation.Ok)
    }

    @Test
    fun unknownTool_rejected() {
        val v = registry.validate("rm_rf", mapOf("path" to "/"))
        assertTrue(v is ToolValidation.Rejected)
    }

    @Test
    fun missingRequired_rejected() {
        val v = registry.validate("web_fetch", emptyMap())
        assertTrue(v is ToolValidation.Rejected)
    }

    @Test
    fun wrongType_rejected() {
        val v = registry.validate("web_fetch", mapOf("url" to 123))
        assertTrue(v is ToolValidation.Rejected)
    }

    @Test
    fun unknownArg_rejected() {
        val v = registry.validate(
            "web_fetch",
            mapOf("url" to "https://example.com", "shell" to "id")
        )
        assertTrue(v is ToolValidation.Rejected)
    }

    @Test
    fun oversizedArg_rejected() {
        val v = registry.validate("web_fetch", mapOf("url" to "x".repeat(3_000)))
        assertTrue(v is ToolValidation.Rejected)
    }

    @Test
    fun loopGuard_limitsRounds() {
        val g = ToolLoopGuard(maxRounds = 4)
        repeat(4) { assertTrue(g.tryAcquire()) }
        assertFalse(g.tryAcquire())
    }

    @Test
    fun capToolResult_truncatesWithMarker() {
        val out = capToolResult("a".repeat(20_000), maxChars = 8_000)
        assertTrue(out.length < 8_100)
        assertTrue(out.contains("dipotong"))
    }

    @Test
    fun ssrf_privateUrlsBlocked_publicAllowed() {
        assertFalse(WebFetchConnector.isPublicHttpUrl("http://127.0.0.1/admin"))
        assertFalse(WebFetchConnector.isPublicHttpUrl("http://192.168.1.1/"))
        assertFalse(WebFetchConnector.isPublicHttpUrl("http://10.0.0.5/"))
        assertFalse(WebFetchConnector.isPublicHttpUrl("http://localhost:8766/"))
        assertFalse(WebFetchConnector.isPublicHttpUrl("file:///etc/passwd"))
        assertTrue(WebFetchConnector.isPublicHttpUrl("https://example.com/artikel"))
    }
}
