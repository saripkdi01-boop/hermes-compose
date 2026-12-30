package id.sukiapps.hermes.data.mcp

import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.domain.tools.ToolRisk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * MCP client remote Streamable HTTP (Fase 2).
 * JSON-RPC 2.0: initialize, tools/list, tools/call.
 * Keamanan: hanya URL publik https/http (SSRF guard), allowlist server
 * dari user, tool write/sensitif TIDAK dieksekusi di sini — pemanggil
 * wajib lewat PermissionGate. Token tidak pernah dilog.
 */
data class McpServerConfig(
    val name: String,
    val url: String,
    val bearerToken: String? = null
)

data class McpArgField(
    val name: String, val type: String = "string",
    val required: Boolean = false, val description: String = ""
)

data class McpToolInfo(
    val name: String,
    val description: String,
    val risk: ToolRisk,
    val fields: List<McpArgField> = emptyList()
)

class McpClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private var nextId = 1

    fun validateServer(config: McpServerConfig, allowlist: Set<String>): String? =
        when {
            config.name.isBlank() -> "Nama server kosong."
            config.url !in allowlist ->
                "Server tidak ada di allowlist user."
            !WebFetchConnector.isPublicHttpUrl(config.url) ->
                "URL server tidak publik/valid."
            else -> null
        }

    private suspend fun rpc(
        config: McpServerConfig,
        method: String,
        params: JsonObject
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", nextId++)
                put("method", method)
                put("params", params)
            }.toString()
            val req = Request.Builder()
                .url(config.url)
                .header("Accept", "application/json, text/event-stream")
                .apply {
                    config.bearerToken?.let {
                        header("Authorization", "Bearer $it")
                    }
                }
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("MCP HTTP ${resp.code}")
                }
                // Streamable HTTP bisa membalas SSE: ambil baris data: terakhir.
                val jsonText = text.lines()
                    .lastOrNull { it.startsWith("data:") }
                    ?.removePrefix("data:")?.trim()
                    ?: text
                val root = Json.parseToJsonElement(jsonText).jsonObject
                root["error"]?.let { error("MCP error: ${it.toString().take(200)}") }
                root["result"]?.jsonObject ?: JsonObject(emptyMap())
            }
        }
    }

    suspend fun initialize(config: McpServerConfig): Result<String> =
        rpc(
            config, "initialize",
            buildJsonObject {
                put("protocolVersion", "2025-03-26")
                put("capabilities", buildJsonObject {})
                put("clientInfo", buildJsonObject {
                    put("name", "Hermes Compose")
                    put("version", "1.0")
                })
            }
        ).map { it["serverInfo"]?.toString()?.take(200) ?: "ok" }

    suspend fun listTools(config: McpServerConfig): Result<List<McpToolInfo>> =
        rpc(config, "tools/list", buildJsonObject {}).map { result ->
            result["tools"]?.jsonArray.orEmpty().mapNotNull { el ->
                val o = el.jsonObject
                val name = o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val desc = o["description"]?.jsonPrimitive?.content.orEmpty()
                McpToolInfo(name, desc, classifyRisk(name, desc),
                    parseSchema(o["inputSchema"]?.jsonObject))
            }
        }

    /**
     * Panggil tool umum dari form UI. READ_ONLY langsung; WRITE/SENSITIVE
     * hanya bila [gateApproved] true (pemanggil sudah lewat PermissionGate).
     */
    suspend fun callTool(
        config: McpServerConfig, tool: McpToolInfo,
        arguments: JsonObject, gateApproved: Boolean = false
    ): Result<String> {
        if (tool.risk != ToolRisk.READ_ONLY && !gateApproved) {
            return Result.failure(IllegalStateException(
                "Tool MCP '${tool.name}' berisiko ${tool.risk}; " +
                    "wajib izin PermissionGate sebelum dipanggil."))
        }
        return rpc(config, "tools/call", buildJsonObject {
            put("name", tool.name); put("arguments", arguments)
        }).map { it.toString().take(8_000) }
    }

    /** Hanya tool READ_ONLY; write wajib PermissionGate di pemanggil. */
    suspend fun callReadOnlyTool(
        config: McpServerConfig,
        tool: McpToolInfo,
        arguments: JsonObject
    ): Result<String> {
        if (tool.risk != ToolRisk.READ_ONLY) {
            return Result.failure(
                IllegalStateException(
                    "Tool MCP '${tool.name}' berisiko ${tool.risk}; " +
                        "wajib konfirmasi user (PermissionGate)."
                )
            )
        }
        return rpc(
            config, "tools/call",
            buildJsonObject {
                put("name", tool.name)
                put("arguments", arguments)
            }
        ).map { it.toString().take(8_000) }
    }

    companion object {
        /** Parse inputSchema MCP -> field form (nama/tipe/wajib). */
        fun parseSchema(schema: JsonObject?): List<McpArgField> {
            if (schema == null) return emptyList()
            val props = schema["properties"]?.jsonObject ?: return emptyList()
            val required = schema["required"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.toSet() ?: emptySet()
            return props.entries.take(20).map { (name, el) ->
                val o = runCatching { el.jsonObject }.getOrNull()
                McpArgField(
                    name = name,
                    type = o?.get("type")?.let {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    } ?: "string",
                    required = name in required,
                    description = o?.get("description")?.let {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    }.orEmpty().take(120)
                )
            }
        }

        /**
         * Bangun argumen JSON dari nilai form teks + validasi wajib/tipe.
         * @return argumen atau pesan error.
         */
        fun buildArguments(
            fields: List<McpArgField>, values: Map<String, String>
        ): Pair<JsonObject?, String?> {
            val out = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
            for (f in fields) {
                val v = values[f.name]?.trim().orEmpty()
                if (v.isBlank()) {
                    if (f.required) return null to "Argumen wajib '${f.name}' kosong."
                    continue
                }
                if (v.length > 4_000) return null to "Argumen '${f.name}' terlalu panjang."
                out[f.name] = when (f.type) {
                    "number", "integer" -> {
                        val n = v.toDoubleOrNull()
                            ?: return null to "Argumen '${f.name}' harus angka."
                        kotlinx.serialization.json.JsonPrimitive(n)
                    }
                    "boolean" -> when (v.lowercase()) {
                        "true" -> kotlinx.serialization.json.JsonPrimitive(true)
                        "false" -> kotlinx.serialization.json.JsonPrimitive(false)
                        else -> return null to "Argumen '${f.name}' harus true/false."
                    }
                    "object", "array" -> runCatching {
                        Json.parseToJsonElement(v)
                    }.getOrElse {
                        return null to "Argumen '${f.name}' harus JSON valid."
                    }
                    else -> kotlinx.serialization.json.JsonPrimitive(v)
                }
            }
            return JsonObject(out) to null
        }

        private val WRITE_HINTS = listOf(
            "create", "update", "delete", "send", "write", "push",
            "merge", "deploy", "execute", "run", "upload", "post"
        )

        fun classifyRisk(name: String, description: String): ToolRisk {
            val hay = (name + " " + description).lowercase()
            return if (WRITE_HINTS.any { hay.contains(it) })
                ToolRisk.WRITE else ToolRisk.READ_ONLY
        }
    }
}
