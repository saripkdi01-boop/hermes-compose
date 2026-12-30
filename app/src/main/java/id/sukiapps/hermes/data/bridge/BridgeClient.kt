package id.sukiapps.hermes.data.bridge

import id.sukiapps.hermes.domain.bridge.Bridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Klien HTTP ke server jembatan Termux di 127.0.0.1. Token dari KeyVault. */
object BridgeClient {
    private fun request(port: Int, token: String, method: String,
                        path: String, body: JSONObject? = null): JSONObject {
        val conn = URL(Bridge.baseUrl(port) + path)
            .openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 3000
        conn.readTimeout = 5000
        if (token.isNotBlank()) conn.setRequestProperty("X-Bridge-Token", token)
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) throw IllegalStateException(
            "HTTP $code: ${text.take(200)}")
        return JSONObject(text.ifBlank { "{}" })
    }

    suspend fun health(port: Int, token: String): Bridge.Health =
        withContext(Dispatchers.IO) {
            runCatching {
                val o = request(port, token, "GET", "/health")
                Bridge.Health(true, o.optBoolean("gateway_connected"),
                    o.optInt("queued"), o.optString("detail", "ok"))
            }.getOrElse { Bridge.Health(false, false, 0, it.message ?: "gagal") }
        }

    suspend fun send(port: Int, token: String, text: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val o = request(port, token, "POST", "/messages",
                    JSONObject().put("text", text))
                o.optString("status", "queued")
            }
        }

    /**
     * Langganan SSE /events: balasan didorong server seketika.
     * Reconnect otomatis backoff 1-30 dtk sampai coroutine dibatalkan.
     * onState(true) saat tersambung, false saat putus/mencoba lagi.
     */
    suspend fun events(port: Int, token: String, sinceMs: Long,
                       onState: (Boolean) -> Unit,
                       onMessage: (Bridge.Message) -> Unit) {
        var attempt = 0
        var since = sinceMs
        while (currentCoroutineContext().isActive) {
            try {
                withContext(Dispatchers.IO) {
                    val conn = URL(Bridge.baseUrl(port) + "/events?since=" + since)
                        .openConnection() as HttpURLConnection
                    conn.connectTimeout = 3000
                    conn.readTimeout = 0 // SSE: heartbeat server tiap 15 dtk
                    conn.setRequestProperty("Accept", "text/event-stream")
                    if (token.isNotBlank())
                        conn.setRequestProperty("X-Bridge-Token", token)
                    if (conn.responseCode !in 200..299)
                        throw IllegalStateException("HTTP " + conn.responseCode)
                    onState(true); attempt = 0
                    val ctx = currentCoroutineContext()
                    conn.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            ctx.ensureActive()
                            Bridge.parseSseData(line)?.let { m ->
                                if (m.at > since) since = m.at
                                onMessage(m)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
            onState(false)
            delay(Bridge.backoffMs(attempt++))
        }
    }

    suspend fun messages(port: Int, token: String): Result<List<Bridge.Message>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = request(port, token, "GET", "/messages")
                    .optJSONArray("messages")
                buildList {
                    if (arr != null) for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(Bridge.Message(o.optString("id"),
                            o.optString("direction"), o.optString("text"),
                            o.optLong("at"), o.optString("status")))
                    }
                }
            }
        }
}
