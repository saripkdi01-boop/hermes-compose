package id.sukiapps.hermes.data.connectors

import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.domain.tools.GitHubText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Konektor Vercel. Read boleh tool chat; write (redeploy/promote/rollback)
 * hanya lewat PermissionGate HIGH, satu aksi satu izin, peringatan kuota.
 * Token KeyVault "vercel_token", teamId opsional KeyVault "vercel_team_id".
 * Tidak ada delete/billing/env secret.
 */
@Singleton
class VercelConnector @Inject constructor() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val media = "application/json; charset=utf-8".toMediaType()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun teamQ(teamId: String, sep: String = "?") =
        if (teamId.isBlank()) "" else sep + "teamId=" + enc(teamId)

    private fun request(token: String, url: String): Request.Builder {
        require(token.isNotBlank()) {
            "Token Vercel belum terhubung. Hubungkan di Pengaturan → Konektor."
        }
        return Request.Builder().url(url)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Accept", "application/json")
            .addHeader("User-Agent", "HermesApp")
    }

    private fun getText(token: String, url: String, maxBytes: Int = 524_288): String {
        client.newCall(request(token, url).build()).execute().use { resp ->
            val body = resp.body?.byteStream()?.use { input ->
                val buf = ByteArray(maxBytes); var off = 0
                while (off < maxBytes) {
                    val n = input.read(buf, off, maxBytes - off)
                    if (n < 0) break; off += n
                }
                String(buf, 0, off, Charsets.UTF_8)
            }.orEmpty()
            if (!resp.isSuccessful) throw Exception(mapError(resp.code))
            return GitHubText.sanitize(body, token)
        }
    }

    private fun obj(token: String, url: String): JsonObject =
        json.parseToJsonElement(getText(token, url)) as? JsonObject
            ?: throw Exception("Respons Vercel tidak dikenali.")
    private fun JsonObject.str(k: String) =
        (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

    suspend fun readProjects(token: String, teamId: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 50)
            val o = obj(token, "https://api.vercel.com/v9/projects?limit=$n" + teamQ(teamId, "&"))
            val arr = o["projects"] as? JsonArray ?: JsonArray(emptyList())
            if (arr.isEmpty()) "Tidak ada project Vercel ditemukan."
            else arr.joinToString("\n") { el ->
                val p = el as? JsonObject
                "- ${p?.str("name")} (id=${p?.str("id")}, framework=${(p?.str("framework") ?: "").ifBlank { "-" }})"
            }
        } }

    suspend fun readDeployments(token: String, teamId: String, projectId: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            val n = limit.coerceIn(1, 30)
            var url = "https://api.vercel.com/v6/deployments?limit=$n"
            if (projectId.isNotBlank()) url += "&projectId=" + enc(projectId)
            url += teamQ(teamId, "&")
            val o = obj(token, url)
            val arr = o["deployments"] as? JsonArray ?: JsonArray(emptyList())
            if (arr.isEmpty()) "Belum ada deployment Vercel."
            else arr.joinToString("\n") { el ->
                val d = el as? JsonObject
                "- ${d?.str("name")} ${(d?.str("state") ?: "").ifBlank { d?.str("readyState") ?: "" }} " +
                    "target=${(d?.str("target") ?: "").ifBlank { "-" }} id=${(d?.str("uid") ?: "").ifBlank { d?.str("id") ?: "" }} " +
                    "https://${d?.str("url")}"
            }
        } }

    suspend fun readDomains(token: String, teamId: String, projectId: String): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            require(projectId.isNotBlank()) { "project_id Vercel wajib untuk daftar domain." }
            val o = obj(token, "https://api.vercel.com/v9/projects/${enc(projectId)}/domains?limit=50" + teamQ(teamId, "&"))
            val arr = o["domains"] as? JsonArray ?: JsonArray(emptyList())
            if (arr.isEmpty()) "Tidak ada domain pada project itu."
            else arr.joinToString("\n") { el ->
                val d = el as? JsonObject
                "- ${d?.str("name")} verified=${d?.str("verified")}"
            }
        } }

    suspend fun readLogs(token: String, teamId: String, deploymentId: String, limit: Int): Result<String> =
        withContext(Dispatchers.IO) { runCatching {
            require(deploymentId.isNotBlank()) { "deployment_id Vercel wajib untuk log." }
            val n = limit.coerceIn(1, 100)
            val text = getText(token,
                "https://api.vercel.com/v3/deployments/${enc(deploymentId)}/events?limit=$n&direction=backward" + teamQ(teamId, "&"),
                maxBytes = 262_144)
            val el = runCatching { json.parseToJsonElement(text) }.getOrNull()
            val arr = el as? JsonArray
            val out = if (arr != null) arr.joinToString("\n") { item ->
                val e = item as? JsonObject
                val payload = e?.get("payload") as? JsonObject
                (payload?.str("text") ?: e?.str("text")).orEmpty()
            }.trim() else text.trim()
            GitHubText.cap(out.ifBlank { "Log deployment kosong." }, 16_000)
        } }

    // Payload murni agar bisa dites tanpa jaringan.
    fun redeployPayload(deploymentId: String, name: String): String = buildJsonObject {
        put("deploymentId", deploymentId)
        if (name.isNotBlank()) put("name", name)
        put("target", "production")
    }.toString()

    private suspend fun post(token: String, url: String, payload: String): String =
        withContext(Dispatchers.IO) {
            val req = request(token, url).post(payload.toRequestBody(media)).build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw Exception(mapError(resp.code))
                GitHubText.sanitize(body, token)
            }
        }

    suspend fun writeGated(
        gate: PermissionGate, token: String, teamId: String,
        action: String, projectId: String, deploymentId: String, name: String
    ): Result<String> {
        require(deploymentId.isNotBlank()) { "deployment_id Vercel wajib." }
        val detail = when (action) {
            "redeploy" -> "Redeploy Vercel SATU kali\nProject: ${name.ifBlank { projectId }}\nDeployment: $deploymentId\nTarget: production\n⚠️ Memakai kuota deploy Hobby. Tidak ada retry otomatis."
            "promote" -> "Promote deployment Vercel ke production\nProject: $projectId\nDeployment: $deploymentId\n⚠️ Production akan berubah."
            "rollback" -> "Rollback production Vercel\nProject: $projectId\nKe deployment: $deploymentId\n⚠️ Production akan berubah."
            else -> return Result.failure(Exception("Aksi Vercel tidak diizinkan: $action"))
        }
        if (action != "redeploy") require(projectId.isNotBlank()) { "project_id Vercel wajib." }
        val ok = gate.request("Vercel", detail, DangerLevel.HIGH)
        if (!ok) return Result.failure(Exception("Ditolak user — dicatat di Riwayat Izin."))
        return runCatching {
            val body = when (action) {
                "redeploy" -> post(token, "https://api.vercel.com/v13/deployments" + teamQ(teamId),
                    redeployPayload(deploymentId, name))
                "promote" -> post(token, "https://api.vercel.com/v10/projects/${enc(projectId)}/promote/${enc(deploymentId)}" + teamQ(teamId), "{}")
                else -> post(token, "https://api.vercel.com/v9/projects/${enc(projectId)}/rollback/${enc(deploymentId)}" + teamQ(teamId), "{}")
            }
            val o = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            "Aksi Vercel $action diterima. id=${(o?.str("id") ?: "").ifBlank { o?.str("uid") ?: "" }} " +
                "state=${(o?.str("readyState") ?: "").ifBlank { o?.str("state") ?: "" }} url=${o?.str("url")}".trim()
        }
    }

    private fun mapError(code: Int): String = when (code) {
        401 -> "Token Vercel salah/kedaluwarsa. Perbarui di Pengaturan → Konektor."
        403 -> "Vercel menolak (403): scope/team token tidak cukup."
        404 -> "Project/deployment Vercel tidak ditemukan (404)."
        429 -> "Rate limit/kuota Vercel tercapai (429). Jangan retry coba-coba."
        else -> "Vercel menolak (HTTP $code)."
    }
}
