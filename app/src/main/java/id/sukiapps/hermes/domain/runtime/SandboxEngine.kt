package id.sukiapps.hermes.domain.runtime

import java.io.File
import java.security.MessageDigest

/**
 * Code85 arsitektur sandbox 7 lapis:
 * 1 gerbang kebijakan rencana terstruktur, 2 ruang kerja per tugas,
 * 3 runtime per bahasa berbatas, 4 jaringan default mati per tujuan,
 * 5 artefak ringkasan+file+hash, 6 observability/checkpoint/rollback/
 * kill switch, 7 jembatan backend job (kontrak, backend jujur belum hidup).
 */
object SandboxEngine {
    data class Policy(val tool: String, val risk: Int, val network: Boolean,
                      val writes: Boolean, val needsCheckpoint: Boolean)
    fun policy(tool: String, detail: String): Policy {
        val d = detail.lowercase()
        val network = listOf("http", "urlopen", "socket", "curl", "wget", "requests").any { d.contains(it) }
        val writes = listOf("open(", "write", "mkdir", "touch", "cp ", "mv ", "insert", "update", "delete", "drop").any { d.contains(it) }
        val risk = when {
            d.contains("drop") || d.contains("delete") || d.contains("rm ") -> 2
            writes || network -> 1
            else -> 0
        }
        return Policy(tool, risk, network, writes, risk >= 1)
    }
    /** Lapis 4: jaringan hanya tujuan yang diizinkan eksplisit per tugas. */
    fun networkAllowed(url: String, allowedHosts: Set<String>): Boolean {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
        return host in allowedHosts
    }
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    /** Lapis 5: artefak hasil = ringkasan + file + hash. */
    fun artifactSummary(name: String, content: String): String =
        "Artefak $name: ${content.length} char, sha256 ${sha256(content.toByteArray()).take(16)}…\n" +
            content.take(2000) + if (content.length > 2000) "\n…[penuh di file artefak]" else ""
    /** Lapis 2: ruang kerja per tugas di dalam sandbox. */
    fun taskDir(sandbox: File, taskId: String): File {
        val safe = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifBlank { "tugas" }
        return File(sandbox, "tasks/$safe").apply { mkdirs() }
    }
    /** Lapis 6: checkpoint snapshot folder, rollback satu ketuk. */
    fun checkpoint(dir: File, snap: File): Int {
        snap.deleteRecursively(); snap.mkdirs(); var n = 0
        dir.walkTopDown().filter { it.isFile }.forEach { f ->
            val out = File(snap, f.relativeTo(dir).path); out.parentFile?.mkdirs()
            f.copyTo(out, overwrite = true); n++ }
        return n
    }
    fun rollback(dir: File, snap: File): Boolean {
        if (!snap.isDirectory) return false
        dir.deleteRecursively(); dir.mkdirs()
        snap.walkTopDown().filter { it.isFile }.forEach { f ->
            val out = File(dir, f.relativeTo(snap).path); out.parentFile?.mkdirs()
            f.copyTo(out, overwrite = true) }
        return true
    }
    /** Lapis 7: kontrak job backend; backend belum hidup = antre jujur. */
    fun backendJobJson(kind: String, payload: String): String =
        """{"v":1,"kind":"$kind","payload_sha256":"${sha256(payload.toByteArray())}","status":"QUEUED_BACKEND_BELUM_HIDUP"}"""
}
