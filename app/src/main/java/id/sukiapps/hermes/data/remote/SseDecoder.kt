package id.sukiapps.hermes.data.remote

import kotlinx.serialization.json.Json

/** Satu potongan tool_call dari delta SSE. */
data class ToolCallChunk(
    val index: Int,
    val id: String?,
    val name: String?,
    val argumentsDelta: String?
)

/** Tool call utuh hasil rakitan potongan streaming. */
data class AssembledToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

/**
 * Dekoder satu baris "data:" SSE menjadi teks delta / tool call.
 * Murni Kotlin (tanpa Android) → bisa di-unit-test di JVM.
 * Data rusak → null/kosong, tidak pernah crash.
 */
object SseDecoder {
    private val json = Json { ignoreUnknownKeys = true }

    fun extractDelta(data: String): String? {
        if (data == "[DONE]") return null
        return try {
            val chunk = json.decodeFromString<ChatChunk>(data)
            chunk.choices.firstOrNull()?.delta?.content
                ?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    /** Potongan tool_calls pada baris ini; kosong bila tidak ada/rusak. */
    fun extractToolCalls(data: String): List<ToolCallChunk> {
        if (data == "[DONE]") return emptyList()
        return try {
            val chunk = json.decodeFromString<ChatChunk>(data)
            chunk.choices.firstOrNull()?.delta?.tool_calls.orEmpty().map {
                ToolCallChunk(
                    index = it.index,
                    id = it.id,
                    name = it.function?.name,
                    argumentsDelta = it.function?.arguments
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/**
 * Perakit tool call streaming: gabungkan potongan per index.
 * Argumen dibatasi ukuran agar model nakal tidak meledakkan memori.
 */
class ToolCallAssembler(private val maxArgsChars: Int = 16_384) {
    private class Partial {
        var id: String = ""
        var name: String = ""
        val args = StringBuilder()
    }

    private val partials = sortedMapOf<Int, Partial>()

    fun accept(chunk: ToolCallChunk) {
        val p = partials.getOrPut(chunk.index) { Partial() }
        chunk.id?.takeIf { it.isNotBlank() }?.let { p.id = it }
        chunk.name?.takeIf { it.isNotBlank() }?.let { p.name = it }
        chunk.argumentsDelta?.let {
            if (p.args.length < maxArgsChars) {
                p.args.append(it.take(maxArgsChars - p.args.length))
            }
        }
    }

    fun isEmpty(): Boolean = partials.isEmpty()

    /** Tool call bernama saja; tanpa nama = rusak, dibuang. */
    fun build(): List<AssembledToolCall> = partials.values
        .filter { it.name.isNotBlank() }
        .map {
            AssembledToolCall(
                id = it.id.ifBlank { "call_${it.name}" },
                name = it.name,
                argumentsJson = it.args.toString().ifBlank { "{}" }
            )
        }
}
