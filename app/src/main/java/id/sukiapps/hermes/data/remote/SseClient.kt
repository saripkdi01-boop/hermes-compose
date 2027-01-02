package id.sukiapps.hermes.data.remote

import id.sukiapps.hermes.domain.AIHttpException
import id.sukiapps.hermes.domain.ChatRequest
import id.sukiapps.hermes.domain.tools.ToolParamType
import id.sukiapps.hermes.domain.tools.ToolRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Streaming SSE /chat/completions via OkHttp.
 * Body identik legacy: {model, messages:[system + 20 terakhir + user],
 * temperature?, top_p?, max_tokens?, stream:true}.
 * Gambar → vision parts image_url (data:image/jpeg;base64,...).
 *
 * v10 — pola "selected-context injection" (lihat [buildBody]): bila
 * request membawa selectedContext (balasan berkutipan), urutan messages
 * menjadi [system, <kutipan terpilih>, history ringkas, user] — kutipan
 * yang dipilih user diperlakukan sebagai konteks UTAMA, bukan sekadar
 * menimpa history. Tanpa selectedContext, susunan tetap seperti legacy.
 */
/** Event stream: teks delta atau potongan tool call. */
sealed interface SseEvent {
    data class Text(val delta: String) : SseEvent
    data class Tool(val chunk: ToolCallChunk) : SseEvent
}

@Singleton
class SseClient @Inject constructor(
    private val client: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * v10: retry 1× (total 2 percobaan) KHUSUS IOException dengan jitter
     * 400–1300 ms. HTTP error (AIHttpException, termasuk 4xx) TIDAK
     * di-retry — langsung diteruskan ke downstream.
     */
    fun stream(baseUrl: String, req: ChatRequest): Flow<String> =
        streamEvents(baseUrl, req, emptyList(), withTools = false)
            .let { flow ->
                kotlinx.coroutines.flow.flow {
                    flow.collect { if (it is SseEvent.Text) emit(it.delta) }
                }
            }

    /**
     * Stream dengan event tool call. [extraMessages] = pesan
     * assistant(tool_calls)/tool hasil putaran sebelumnya.
     * Retry 1x hanya IOException sebelum token apa pun terkirim.
     */
    fun streamEvents(
        baseUrl: String,
        req: ChatRequest,
        extraMessages: List<JsonObject>,
        withTools: Boolean
    ): Flow<SseEvent> = callbackFlow {
        var currentCall: okhttp3.Call? = null
        var attempt = 0
        var lastError: IOException? = null
        while (attempt < 2) {
            try {
                produceOnce(baseUrl, req, extraMessages, withTools) { currentCall = it }
                lastError = null
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                attempt++
                if (attempt < 2) delay(400L + kotlin.random.Random.nextLong(900))
            }
        }
        if (lastError != null) close(lastError!!) else close()
        awaitClose { currentCall?.cancel() }
    }

    /**
     * Satu percobaan stream. Melempar IOException bila koneksi gagal di
     * tengah jalan (di-retry pemanggil) atau AIHttpException untuk HTTP
     * error (tidak di-retry).
     */
    private suspend fun ProducerScope<SseEvent>.produceOnce(
        baseUrl: String,
        req: ChatRequest,
        extraMessages: List<JsonObject>,
        withTools: Boolean,
        onCall: (okhttp3.Call) -> Unit
    ) {
        val bodyJson = buildBody(req, extraMessages, withTools).toString()
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat/completions")
            .addHeader("Accept", "text/event-stream")
            .addHeader("Cache-Control", "no-cache")
            .post(bodyJson.toRequestBody(mediaType))
            .build()
        val call = client.newCall(request)
        onCall(call)
        val resp = try {
            call.execute()
        } catch (e: IOException) {
            // Dibatalkan manual (tombol Stop) → anggap selesai normal.
            if (call.isCanceled()) return
            throw e
        }
        if (!resp.isSuccessful) {
            val errBody = try {
                resp.body?.string()?.take(300) ?: ""
            } catch (e: Exception) { "" }
            resp.close()
            throw AIHttpException(mapHttpError(resp.code, errBody))
        }
        val body = resp.body
        if (body == null) {
            resp.close()
            throw AIHttpException("Respon server kosong.")
        }
        try {
            val source = body.source()
            // v10: retry hanya aman bila BELUM ada token terkirim (stream
            // ulang dari awal tidak menduplikasi teks). Putus di tengah
            // jalan → akhiri normal, teks parsial tersimpan seperti legacy.
            var sentAny = false
            while (true) {
                val line = try {
                    source.readUtf8Line()
                } catch (e: IOException) {
                    if (call.isCanceled() || sentAny) return
                    throw e
                } ?: break // EOF
                val t = line.trim()
                if (t.isEmpty() || t.startsWith(":")) continue
                if (!t.startsWith("data:")) continue
                val data = t.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val delta = SseDecoder.extractDelta(data)
                if (delta != null) {
                    trySend(SseEvent.Text(delta))
                    sentAny = true
                }
                for (tc in SseDecoder.extractToolCalls(data)) {
                    trySend(SseEvent.Tool(tc))
                    sentAny = true
                }
            }
        } finally {
            resp.close()
        }
    }

    /**
     * Susun body OpenAI-style — 1:1 dengan legacy buildBody().
     *
     * v10 — "selected-context injection": bila [ChatRequest.selectedContext]
     * non-null (user membalas pesan lama via reply quote), blok itu
     * disisipkan sebagai pesan "user" TEPAT setelah system prompt dan
     * SEBELUM history. Ini pola hemat-token: bukan full-history replay —
     * hanya kutipan terpilih + konteks sekitarnya yang dikirim eksplisit,
     * sehingga AI menjawab DENGAN konteks yang dipilih user, bukan
     * sekadar N pesan terakhir.
     */
    internal fun buildBody(
        req: ChatRequest,
        extraMessages: List<JsonObject> = emptyList(),
        withTools: Boolean = false
    ): JsonObject {
        val msgs = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", req.systemPrompt)
            })
            // v10: kutipan terpilih = konteks utama, sebelum history.
            req.selectedContext?.takeIf { it.isNotBlank() }?.let { ctx ->
                add(buildJsonObject {
                    put("role", "user")
                    put("content", ctx)
                })
            }
            // Upgrade 30 Des 2026: batas "20 terakhir" dihapus — ukuran
            // history kini dianggarkan ContextEngine (token), bukan
            // jumlah pesan. Pemanggil lama tetap aman: history pendek
            // terkirim apa adanya.
            val hist = req.history
            for (m in hist) {
                add(buildJsonObject {
                    put("role", m.role)
                    put("content", m.content)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                if (req.imageBase64s.isNotEmpty()) {
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put(
                                "text",
                                if (req.prompt.isBlank()) "Jelaskan isi gambar/dokumen ini."
                                else req.prompt
                            )
                        })
                        for (b64 in req.imageBase64s) {
                            add(buildJsonObject {
                                put("type", "image_url")
                                put(
                                    "image_url",
                                    buildJsonObject {
                                        put("url", "data:image/jpeg;base64,$b64")
                                    }
                                )
                            })
                        }
                    })
                } else {
                    put("content", req.prompt)
                }
            })
            // Anggaran konteks hemat Vivo: riwayat maks ±24k char,
            // pesan terbaru diprioritaskan.
            var budget = 24_000
            val kept = ArrayDeque<kotlinx.serialization.json.JsonObject>()
            for (m in extraMessages.asReversed()) {
                val len = m.toString().length
                if (len > budget && kept.isNotEmpty()) break
                budget -= len; kept.addFirst(m)
            }
            for (m in kept) add(m)
        }
        return buildJsonObject {
            put("model", req.model)
            put("messages", msgs)
            put("stream", true)
            if (withTools) {
                // ToolRegistry = sumber kebenaran definisi tools.
                put("tools", buildJsonArray {
                    for (spec in ToolRegistry
                        .specsForPrompt(req.prompt,
                            id.sukiapps.hermes.domain.Edition
                                .isDeveloper)) {
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", spec.name)
                                put("description", spec.description)
                                put("parameters", buildJsonObject {
                                    put("type", "object")
                                    put("properties", buildJsonObject {
                                        for (param in spec.params) {
                                            put(param.name, buildJsonObject {
                                                put(
                                                    "type",
                                                    when (param.type) {
                                                        ToolParamType.STRING -> "string"
                                                        ToolParamType.NUMBER -> "number"
                                                        ToolParamType.BOOLEAN -> "boolean"
                                                    }
                                                )
                                                if (param.description.isNotBlank()) {
                                                    put("description", param.description)
                                                }
                                            })
                                        }
                                    })
                                    val required = spec.params.filter { it.required }
                                    if (required.isNotEmpty()) {
                                        put("required", buildJsonArray {
                                            required.forEach { add(JsonPrimitive(it.name)) }
                                        })
                                    }
                                })
                            })
                        })
                    }
                })
            }
            req.temperature?.let { put("temperature", it) }
            req.topP?.let { put("top_p", it) }
            req.maxTokens?.let { if (it > 0) put("max_tokens", it) }
            req.reasoningEffort?.takeIf { it in setOf("low", "medium", "high") }
                ?.let { put("reasoning_effort", it) }
        }
    }

    /** Mapping error HTTP → pesan Indonesia (dipertahankan dari legacy). */
    internal fun mapHttpError(code: Int, errBody: String): String =
        id.sukiapps.hermes.domain.ChatErrors.fromHttp(code, errBody).userMessage
}
