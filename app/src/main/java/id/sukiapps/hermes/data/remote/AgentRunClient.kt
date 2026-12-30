package id.sukiapps.hermes.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.TimeUnit

/** Klien agent loop backend 8766. Key model tidak pernah dikirim ke backend. */
object AgentRunClient {
    data class Event(val type: String, val data: JSONObject)
    data class ToolPlan(val name: String, val args: JSONObject = JSONObject())

    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(660, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun parseSseLine(event: String, line: String): Event? {
        if (!line.startsWith("data:")) return null
        val raw = line.removePrefix("data:").trim()
        if (raw.isBlank()) return null
        return Event(event.ifBlank { "message" }, JSONObject(raw))
    }

    suspend fun health(baseUrl: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(baseUrl.trimEnd('/') + "/health").build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "HTTP ${resp.code}" }
                JSONObject(body)
            }
        }
    }

    suspend fun run(
        baseUrl: String,
        token: String,
        sessionId: String,
        message: String,
        idempotencyKey: String,
        plan: List<ToolPlan>,
        onEvent: suspend (Event) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val calls = JSONArray()
            plan.take(12).forEach {
                calls.put(JSONObject().put("name", it.name).put("args", it.args))
            }
            val payload = JSONObject()
                .put("message", message)
                .put("session_id", sessionId)
                .put("idempotency_key", idempotencyKey)
                .put("tool_calls", calls)
            val req = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/run")
                .header("Authorization", "Bearer $token")
                .header("Accept", "text/event-stream")
                .post(payload.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(300)}" }
                val source = resp.body?.source() ?: error("Respons kosong")
                var event = "message"
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> parseSseLine(event, line)?.let {
                            withContext(Dispatchers.Main) { onEvent(it) }
                        }
                    }
                }
            }
        }
    }

    suspend fun approve(
        baseUrl: String, token: String, runId: String,
        approvalId: String, decision: String
    ): Result<Unit> = post(baseUrl, token, "/approve", JSONObject()
        .put("run_id", runId).put("approval_id", approvalId).put("decision", decision))

    suspend fun cancel(baseUrl: String, token: String, runId: String): Result<Unit> =
        post(baseUrl, token, "/cancel", JSONObject().put("run_id", runId))

    private suspend fun post(
        baseUrl: String, token: String, path: String, payload: JSONObject
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(baseUrl.trimEnd('/') + path)
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonType)).build()
            client.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "HTTP ${resp.code}" }
            }
        }
    }
}
