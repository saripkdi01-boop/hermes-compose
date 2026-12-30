package id.sukiapps.hermes

import id.sukiapps.hermes.data.remote.SseDecoder
import id.sukiapps.hermes.data.remote.ToolCallAssembler
import id.sukiapps.hermes.domain.ChatErrorKind
import id.sukiapps.hermes.domain.ChatErrors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class StreamingAndErrorsTest {

    @Test
    fun toolCallChunks_assembledAcrossDeltas() {
        val a = ToolCallAssembler()
        val lines = listOf(
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"web_fetch","arguments":"{\"url\":"}}]}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"https://example.com\"}"}}]}}]}"""
        )
        lines.forEach { line ->
            SseDecoder.extractToolCalls(line).forEach { a.accept(it) }
        }
        val calls = a.build()
        assertEquals(1, calls.size)
        assertEquals("web_fetch", calls[0].name)
        assertEquals("""{"url":"https://example.com"}""", calls[0].argumentsJson)
    }

    @Test
    fun malformedStreamLines_neverCrash() {
        assertEquals(null, SseDecoder.extractDelta("{rusak"))
        assertTrue(SseDecoder.extractToolCalls("bukan json").isEmpty())
        assertTrue(SseDecoder.extractToolCalls("").isEmpty())
        assertTrue(SseDecoder.extractToolCalls("[DONE]").isEmpty())
    }

    @Test
    fun httpErrors_classified_retryOnlyWhenWorthIt() {
        assertEquals(ChatErrorKind.AUTH, ChatErrors.fromHttp(401, "").kind)
        assertFalse(ChatErrors.fromHttp(401, "").retryable)
        assertFalse(ChatErrors.fromHttp(404, "").retryable)
        assertTrue(ChatErrors.fromHttp(429, "").retryable)
        assertTrue(ChatErrors.fromHttp(503, "").retryable)
        assertTrue(ChatErrors.fromHttp(504, "").retryable)
    }

    @Test
    fun throwableErrors_classified() {
        assertEquals(
            ChatErrorKind.TIMEOUT,
            ChatErrors.fromThrowable(SocketTimeoutException()).kind
        )
        assertTrue(ChatErrors.fromThrowable(IOException("putus")).retryable)
    }

    @Test
    fun sanitize_neverLeaksSecrets() {
        val dirty = "gagal Bearer abcdefgh12345678 api_key=sk-1234567890abcdef"
        val clean = ChatErrors.sanitize(dirty)
        assertFalse(clean.contains("abcdefgh12345678"))
        assertFalse(clean.contains("sk-1234567890abcdef"))
    }
}
