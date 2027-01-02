package id.sukiapps.hermes.domain.observability

import org.json.JSONObject
import java.io.File

/**
 * Code87: observability gaya OpenTelemetry, lokal saja.
 * Span job/error/performa ditulis JSONL di filesDir (traceId/spanId,
 * nama, durasi, status, atribut teredaksi). Tanpa pengiriman keluar,
 * tanpa secret. Ekspor OTLP tahap berikut bila Surya mau.
 */
object LocalTracer {
    @Volatile private var file: File? = null

    fun init(filesDir: File) {
        file = File(filesDir, "hermes-runtime/traces.jsonl")
            .apply { parentFile?.mkdirs() }
    }

    fun span(name: String, status: String, durationMs: Long, detail: String = "") {
        val f = file ?: return
        runCatching {
            val clean = if (detail.lowercase().contains("token=") ||
                detail.lowercase().contains("password")
            ) "[diredaksi]" else detail.take(200)
            f.appendText(
                JSONObject()
                    .put("traceId", java.util.UUID.randomUUID().toString().replace("-", ""))
                    .put("spanId", java.util.UUID.randomUUID().toString().take(16))
                    .put("name", name).put("status", status)
                    .put("durationMs", durationMs)
                    .put("at", System.currentTimeMillis())
                    .put("detail", clean).toString() + "\n"
            )
        }
    }

    inline fun <T> traced(name: String, block: () -> T): T {
        val t0 = System.currentTimeMillis()
        return try {
            val result = block()
            span(name, "ok", System.currentTimeMillis() - t0)
            result
        } catch (e: Exception) {
            span(name, "error", System.currentTimeMillis() - t0, e.message ?: "")
            throw e
        }
    }
}
