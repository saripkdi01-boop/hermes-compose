package id.sukiapps.hermes.domain.code88

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Code88 fondasi nyata Hermes Mesh + Local Brain.
 * Batas jujur dicatat di LAPORAN-CODE88-TAHAP1.md.
 */

// ---------- 2. Otak lokal ----------
object LocalBrain {
    const val MIN_RAM_GB = 4
    fun ramOk(totalRamBytes: Long): Boolean =
        totalRamBytes >= MIN_RAM_GB * 1024L * 1024 * 1024

    /** Validasi header GGUF model terkuantisasi yang diunduh user. */
    fun isGguf(file: File): Boolean = runCatching {
        file.inputStream().use { val b = ByteArray(4); it.read(b); b.contentEquals("GGUF".toByteArray()) }
    }.getOrDefault(false)

    fun modelStatus(dir: File, totalRamBytes: Long): String {
        val model = dir.listFiles()?.firstOrNull { it.name.endsWith(".gguf") }
        return when {
            !ramOk(totalRamBytes) -> "RAM di bawah 4 GB: otak lokal nonaktif, cloud dipakai."
            model == null -> "Belum ada model GGUF. Unduh model kecil 1-3B Q4 dari Pengaturan > Code88; tugas ringan offline memakai mesin lokal bawaan."
            !isGguf(model) -> "File ${model.name} bukan GGUF valid."
            else -> "Model ${model.name} (${model.length() / 1_000_000} MB) siap; inferensi native llama.cpp BELUM DIUJI fisik."
        }
    }

    /** Ringkasan ekstraktif offline nyata (tanpa jaringan/model). */
    fun summarizeOffline(text: String, maxSentences: Int = 3): String {
        val sentences = text.split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim() }.filter { it.length > 20 }
        if (sentences.size <= maxSentences) return text.take(600)
        val freq = mutableMapOf<String, Int>()
        text.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length > 3 }.forEach { freq[it] = (freq[it] ?: 0) + 1 }
        return sentences.mapIndexed { i, s ->
            i to s.lowercase().split(Regex("[^a-z0-9]+"))
                .sumOf { freq[it] ?: 0 }
        }.sortedByDescending { it.second }.take(maxSentences)
            .sortedBy { it.first }.joinToString(" ") { sentences[it.first] }
    }
}

// ---------- 3. MCP + A2A ----------
object MeshProtocol {
    @Volatile var killSwitch: Boolean = false

    fun mcpRequest(method: String, params: JSONObject = JSONObject()): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", System.currentTimeMillis())
            .put("method", method).put("params", params)

    fun parseMcpTools(response: JSONObject): List<String> {
        val tools = response.optJSONObject("result")?.optJSONArray("tools")
            ?: JSONArray()
        return (0 until tools.length()).map {
            tools.getJSONObject(it).optString("name")
        }.filter { it.isNotBlank() }
    }

    fun a2aAgentCard(name: String, url: String): JSONObject = JSONObject()
        .put("name", name).put("url", url).put("version", "1.0")
        .put("capabilities", JSONObject().put("streaming", true))
        .put("skills", JSONArray().put(
            JSONObject().put("id", "chat").put("name", "Chat agent")
        ))

    /** Panggil MCP HTTP JSON-RPC; kill switch memblokir semua. */
    fun callMcp(endpoint: String, method: String): String {
        if (killSwitch) return "Kill switch aktif: jaringan agent dimatikan."
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10_000; conn.readTimeout = 30_000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        conn.outputStream.use {
            it.write(mcpRequest(method).toString().toByteArray())
        }
        val body = (if (conn.responseCode in 200..299) conn.inputStream
            else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        return "MCP $method -> HTTP ${conn.responseCode}: ${body.take(1000)}"
    }
}

// ---------- 5. CRDT sinkron terenkripsi ----------
data class CrdtEntry(val key: String, val value: String, val clock: Long, val node: String)

object CrdtSync {
    /** LWW-CRDT merge: clock lebih besar menang, node jadi tie-break. */
    fun merge(a: List<CrdtEntry>, b: List<CrdtEntry>): List<CrdtEntry> {
        val map = mutableMapOf<String, CrdtEntry>()
        for (e in a + b) {
            val old = map[e.key]
            if (old == null || e.clock > old.clock ||
                (e.clock == old.clock && e.node > old.node)
            ) map[e.key] = e
        }
        return map.values.sortedBy { it.key }
    }

    fun conflicts(local: List<CrdtEntry>, remote: List<CrdtEntry>): List<String> {
        val remoteMap = remote.associateBy { it.key }
        return local.filter { l ->
            val r = remoteMap[l.key]
            r != null && r.value != l.value
        }.map { "${it.key}: lokal '${it.value.take(40)}' vs jauh '${remoteMap[it.key]!!.value.take(40)}'" }
    }

    private fun key(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    /** Ekspor terenkripsi AES-GCM; API key tidak pernah ikut. */
    fun exportEncrypted(entries: List<CrdtEntry>, passphrase: String): String {
        val safe = entries.filter {
            !it.key.lowercase().contains("api_key") &&
                !it.key.lowercase().contains("token") &&
                !it.key.lowercase().contains("secret")
        }
        val json = JSONArray(safe.map {
            JSONObject().put("key", it.key).put("value", it.value)
                .put("clock", it.clock).put("node", it.node)
        }).toString()
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(json.toByteArray())
        return listOf(salt, iv, ct).joinToString(".") {
            Base64.encodeToString(it, Base64.NO_WRAP)
        }
    }

    fun importEncrypted(payload: String, passphrase: String): List<CrdtEntry> {
        val parts = payload.split(".")
        require(parts.size == 3) { "Format backup tidak valid" }
        val salt = Base64.decode(parts[0], Base64.DEFAULT)
        val iv = Base64.decode(parts[1], Base64.DEFAULT)
        val ct = Base64.decode(parts[2], Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        val arr = JSONArray(String(cipher.doFinal(ct)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            CrdtEntry(o.getString("key"), o.getString("value"),
                o.getLong("clock"), o.getString("node"))
        }
    }
}

// ---------- 6. Plugin bertanda tangan + eval ----------
object PluginEval {
    /** Verifikasi tanda tangan Ed25519 manifest plugin. */
    fun verifySignature(
        manifest: ByteArray, signatureB64: String, publicKeyB64: String
    ): Boolean = runCatching {
        val key = KeyFactory.getInstance("Ed25519").generatePublic(
            X509EncodedKeySpec(Base64.decode(publicKeyB64, Base64.DEFAULT))
        )
        Signature.getInstance("Ed25519").apply {
            initVerify(key); update(manifest)
        }.verify(Base64.decode(signatureB64, Base64.DEFAULT))
    }.getOrDefault(false)

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    data class EvalResult(val name: String, val passed: Boolean, val detail: String)

    /** Eval harness benchmark agen lokal: klasifikasi + ringkasan + antrean. */
    fun runEval(): List<EvalResult> {
        val core = id.sukiapps.hermes.domain.runtime.PromptQueueCore
        val results = mutableListOf<EvalResult>()
        results += EvalResult(
            "klasifikasi ringan",
            core.workload("halo apa kabar") ==
                id.sukiapps.hermes.domain.runtime.Workload.LIGHT, ""
        )
        results += EvalResult(
            "klasifikasi berat",
            core.workload("implementasikan build APK lengkap") ==
                id.sukiapps.hermes.domain.runtime.Workload.HEAVY, ""
        )
        val summary = LocalBrain.summarizeOffline(
            "KPR subsidi membantu developer. Developer membangun rumah subsidi. " +
                "Bank menyalurkan KPR. Cuaca hari ini cerah sekali."
        )
        results += EvalResult("ringkasan offline", summary.isNotBlank(), summary.take(80))
        results += EvalResult(
            "ack sela",
            core.steerAck(
                id.sukiapps.hermes.domain.runtime.PromptJobKind.CORRECTION, 2
            ).contains("checkpoint"), ""
        )
        return results
    }

    fun evalScore(results: List<EvalResult>): String =
        "${results.count { it.passed }}/${results.size} lulus"
}
