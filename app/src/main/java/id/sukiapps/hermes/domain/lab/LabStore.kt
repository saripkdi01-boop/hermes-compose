package id.sukiapps.hermes.domain.lab

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * code74 — Design/Coding/Test Lab.
 * Project workspace + job queue durable satu file
 * filesDir/hermes-runtime/lab.json (ikut backup non-secret code69;
 * token backend hanya di KeyVault, tidak pernah di file ini).
 * Isolasi per accountId mengikuti multi-account code73.
 */
enum class LabJobStatus { QUEUED, RUNNING, DONE, FAILED }

data class LabProject(
    val id: String, val accountId: String, val name: String,
    val brief: String = "", val repoUrl: String = "",
    val penpotFileId: String = "", val status: String = "aktif",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class LabJob(
    val id: String, val projectId: String, val accountId: String,
    val teamId: String, val role: String, val type: String,
    val payload: String, val status: LabJobStatus = LabJobStatus.QUEUED,
    val attempts: Int = 0, val idempotencyKey: String,
    val result: String = "", val error: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class LabArtifact(
    val id: String, val projectId: String, val accountId: String,
    val jobId: String = "", val kind: String, val title: String,
    val body: String, val sha256: String, val size: Int,
    val createdAt: Long = System.currentTimeMillis()
)

data class LabBackend(
    val accountId: String, val label: String = "Backend Bengkel",
    val baseUrl: String = "", val online: Boolean? = null,
    val lastSeenAt: Long = 0L, val lastError: String = "",
    val modelsText: String = ""
)

object LabRouter {
    val ROLES = listOf(
        "ux-researcher", "designer", "coder", "reviewer",
        "tester", "autocomplete", "embedding"
    )
    val DEFAULTS = linkedMapOf(
        "ux-researcher" to "qwen3.5:4b",
        "designer" to "qwen3.5:4b",
        "coder" to "qwen2.5-coder:7b",
        "reviewer" to "qwen3.5:4b",
        "tester" to "qwen3.5:4b",
        "autocomplete" to "qwen2.5-coder:1.5b",
        "embedding" to "bge-m3"
    )
    fun roleForJob(type: String): String = when (type) {
        "penpot", "design" -> "designer"
        "code" -> "coder"
        "test" -> "tester"
        "embed" -> "embedding"
        "image" -> "designer"
        else -> "designer"
    }
}

class LabStore(private val dir: File) {
    private val file = File(dir, "lab.json")
    private val projects = LinkedHashMap<String, LabProject>()
    private val jobs = ArrayList<LabJob>()
    private val artifacts = ArrayList<LabArtifact>()
    private val backends = LinkedHashMap<String, LabBackend>()
    private val routers = LinkedHashMap<String, LinkedHashMap<String, String>>()
    private val activeProject = LinkedHashMap<String, String>()

    init { load() }

    // ---------- Project ----------
    @Synchronized
    fun ensureDefaultProject(accountId: String): LabProject {
        projects.values.firstOrNull { it.accountId == accountId }?.let {
            if (activeProject[accountId] == null) {
                activeProject[accountId] = it.id; save()
            }
            return project(accountId) ?: it
        }
        val p = LabProject(
            id = "project-" + UUID.randomUUID().toString().take(8),
            accountId = accountId, name = "Project Utama",
            brief = "Workspace Design/Coding/Test Lab Hermes."
        )
        projects[p.id] = p
        activeProject[accountId] = p.id
        save()
        return p
    }

    @Synchronized
    fun projects(accountId: String): List<LabProject> {
        ensureDefaultProject(accountId)
        return projects.values.filter { it.accountId == accountId }
            .sortedByDescending { it.updatedAt }
    }

    @Synchronized
    fun project(accountId: String, id: String? = null): LabProject? {
        val wanted = id ?: activeProject[accountId]
        return projects.values.firstOrNull {
            it.accountId == accountId && (wanted == null || it.id == wanted)
        } ?: projects.values.firstOrNull { it.accountId == accountId }
    }

    @Synchronized
    fun addProject(accountId: String, name: String, brief: String = "",
                   repoUrl: String = ""): LabProject {
        require(name.isNotBlank()) { "Nama project kosong." }
        val p = LabProject(
            id = "project-" + UUID.randomUUID().toString().take(8),
            accountId = accountId, name = name.trim().take(120),
            brief = brief.take(20_000), repoUrl = repoUrl.trim().take(500)
        )
        projects[p.id] = p
        activeProject[accountId] = p.id
        save()
        return p
    }

    @Synchronized
    fun updateProject(accountId: String, id: String, name: String,
                      brief: String, repoUrl: String,
                      penpotFileId: String = ""): LabProject {
        val old = projects[id]?.takeIf { it.accountId == accountId }
            ?: throw IllegalArgumentException("Project tidak ada di akun aktif: $id")
        val p = old.copy(
            name = name.ifBlank { old.name }.trim().take(120),
            brief = brief.take(20_000), repoUrl = repoUrl.trim().take(500),
            penpotFileId = penpotFileId.ifBlank { old.penpotFileId }.take(200),
            updatedAt = System.currentTimeMillis()
        )
        projects[id] = p
        activeProject[accountId] = id
        save()
        return p
    }

    @Synchronized
    fun selectProject(accountId: String, id: String): LabProject {
        val p = projects[id]?.takeIf { it.accountId == accountId }
            ?: throw IllegalArgumentException("Project milik akun lain / tidak ada: $id")
        activeProject[accountId] = id
        save()
        return p
    }

    // ---------- Backend ----------
    @Synchronized
    fun backend(accountId: String): LabBackend =
        backends[accountId] ?: LabBackend(accountId).also {
            backends[accountId] = it; save()
        }

    @Synchronized
    fun saveBackend(accountId: String, label: String, baseUrl: String): LabBackend {
        val url = baseUrl.trim().trimEnd('/')
        require(url.isEmpty() || url.startsWith("http://") ||
            url.startsWith("https://")) { "Base URL backend harus http(s)://…" }
        val b = backend(accountId).copy(
            label = label.ifBlank { "Backend Bengkel" }.trim().take(80),
            baseUrl = url.take(500)
        )
        backends[accountId] = b
        save()
        return b
    }

    @Synchronized
    fun markBackend(accountId: String, online: Boolean, error: String = "",
                    modelsText: String = ""): LabBackend {
        val b = backend(accountId).copy(
            online = online,
            lastSeenAt = if (online) System.currentTimeMillis()
                else backend(accountId).lastSeenAt,
            lastError = error.take(500),
            modelsText = modelsText.ifBlank { backend(accountId).modelsText }
                .take(2000)
        )
        backends[accountId] = b
        save()
        return b
    }

    // ---------- Model router ----------
    @Synchronized
    fun router(accountId: String): Map<String, String> {
        val r = routers.getOrPut(accountId) {
            LinkedHashMap(LabRouter.DEFAULTS)
        }
        LabRouter.DEFAULTS.forEach { (k, v) -> if (k !in r) r[k] = v }
        return LinkedHashMap(r)
    }

    @Synchronized
    fun setRouterModel(accountId: String, role: String, model: String): Map<String, String> {
        require(role in LabRouter.ROLES) { "Peran router tidak dikenal: $role" }
        require(model.isNotBlank()) { "Nama model kosong." }
        router(accountId)
        routers.getValue(accountId)[role] = model.trim().take(120)
        save()
        return router(accountId)
    }

    // ---------- Job queue ----------
    @Synchronized
    fun enqueue(accountId: String, teamId: String, type: String,
                payload: String, projectId: String? = null,
                idempotencyKey: String = UUID.randomUUID().toString()): LabJob {
        jobs.firstOrNull {
            it.accountId == accountId && it.idempotencyKey == idempotencyKey
        }?.let { return it }
        require(payload.isNotBlank()) { "Payload job kosong." }
        val project = projectId?.let { project(accountId, it) }
            ?: ensureDefaultProject(accountId)
        val job = LabJob(
            id = "job-" + UUID.randomUUID().toString().take(12),
            projectId = project.id, accountId = accountId, teamId = teamId,
            role = LabRouter.roleForJob(type), type = type.take(30),
            payload = payload.take(20_000), idempotencyKey = idempotencyKey
        )
        jobs += job
        prune()
        save()
        return job
    }

    @Synchronized
    fun jobs(accountId: String, limit: Int = 30): List<LabJob> =
        jobs.filter { it.accountId == accountId }
            .sortedByDescending { it.createdAt }.take(limit.coerceIn(1, 100))

    @Synchronized
    fun pendingJobs(accountId: String): List<LabJob> =
        jobs.filter {
            it.accountId == accountId && it.status == LabJobStatus.QUEUED
        }.sortedBy { it.createdAt }

    @Synchronized
    fun job(accountId: String, id: String): LabJob? =
        jobs.firstOrNull { it.id == id && it.accountId == accountId }

    private fun updateJob(accountId: String, id: String,
                          f: (LabJob) -> LabJob): LabJob? {
        val i = jobs.indexOfFirst { it.id == id && it.accountId == accountId }
        if (i < 0) return null
        jobs[i] = f(jobs[i]).copy(updatedAt = System.currentTimeMillis())
        save()
        return jobs[i]
    }

    @Synchronized
    fun markRunning(accountId: String, id: String): LabJob? =
        updateJob(accountId, id) {
            it.copy(status = LabJobStatus.RUNNING, attempts = it.attempts + 1)
        }

    @Synchronized
    fun markDone(accountId: String, id: String, result: String): LabJob? =
        updateJob(accountId, id) {
            it.copy(status = LabJobStatus.DONE, result = result.take(20_000),
                error = "")
        }

    /** Gagal: kembali QUEUED untuk retry, FAILED setelah maks percobaan. */
    @Synchronized
    fun markFailed(accountId: String, id: String, error: String): LabJob? =
        updateJob(accountId, id) {
            it.copy(
                status = if (it.attempts >= MAX_ATTEMPTS) LabJobStatus.FAILED
                    else LabJobStatus.QUEUED,
                error = error.take(1000)
            )
        }

    /** Job RUNNING sisa crash/restart dikembalikan ke antrean. */
    @Synchronized
    fun recoverRunning(accountId: String): Int {
        var n = 0
        for (i in jobs.indices) {
            val j = jobs[i]
            if (j.accountId == accountId && j.status == LabJobStatus.RUNNING) {
                jobs[i] = j.copy(
                    status = if (j.attempts >= MAX_ATTEMPTS)
                        LabJobStatus.FAILED else LabJobStatus.QUEUED,
                    updatedAt = System.currentTimeMillis()
                )
                n++
            }
        }
        if (n > 0) save()
        return n
    }

    // ---------- Artifact ----------
    @Synchronized
    fun addArtifact(accountId: String, projectId: String, kind: String,
                    title: String, body: String, jobId: String = ""): LabArtifact {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val a = LabArtifact(
            id = "artifact-" + UUID.randomUUID().toString().take(12),
            projectId = projectId, accountId = accountId, jobId = jobId,
            kind = kind.take(30), title = title.take(200),
            body = body.take(100_000),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) },
            size = bytes.size
        )
        artifacts += a
        while (artifacts.size > MAX_ARTIFACTS) artifacts.removeAt(0)
        save()
        return a
    }

    @Synchronized
    fun artifacts(accountId: String, projectId: String? = null,
                  limit: Int = 30): List<LabArtifact> =
        artifacts.filter {
            it.accountId == accountId &&
                (projectId == null || it.projectId == projectId)
        }.sortedByDescending { it.createdAt }.take(limit.coerceIn(1, 100))

    private fun prune() {
        while (jobs.size > MAX_JOBS) {
            val i = jobs.indexOfFirst {
                it.status == LabJobStatus.DONE || it.status == LabJobStatus.FAILED
            }
            if (i < 0) break
            jobs.removeAt(i)
        }
    }

    private fun load() {
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText())
            root.optJSONObject("active_project")?.let { o ->
                o.keys().forEach { k -> activeProject[k] = o.optString(k) }
            }
            val arrP = root.optJSONArray("projects") ?: JSONArray()
            for (i in 0 until arrP.length()) {
                val o = arrP.getJSONObject(i)
                val p = LabProject(
                    o.optString("id"), o.optString("account_id"),
                    o.optString("name"), o.optString("brief"),
                    o.optString("repo_url"), o.optString("penpot_file_id"),
                    o.optString("status", "aktif"), o.optLong("created_at"),
                    o.optLong("updated_at")
                )
                if (p.id.isNotBlank() && p.accountId.isNotBlank()) projects[p.id] = p
            }
            val arrJ = root.optJSONArray("jobs") ?: JSONArray()
            for (i in 0 until arrJ.length()) {
                val o = arrJ.getJSONObject(i)
                jobs += LabJob(
                    o.optString("id"), o.optString("project_id"),
                    o.optString("account_id"), o.optString("team_id"),
                    o.optString("role"), o.optString("type"),
                    o.optString("payload"),
                    runCatching { LabJobStatus.valueOf(o.optString("status")) }
                        .getOrDefault(LabJobStatus.QUEUED),
                    o.optInt("attempts"), o.optString("idempotency_key"),
                    o.optString("result"), o.optString("error"),
                    o.optLong("created_at"), o.optLong("updated_at")
                )
            }
            val arrA = root.optJSONArray("artifacts") ?: JSONArray()
            for (i in 0 until arrA.length()) {
                val o = arrA.getJSONObject(i)
                artifacts += LabArtifact(
                    o.optString("id"), o.optString("project_id"),
                    o.optString("account_id"), o.optString("job_id"),
                    o.optString("kind"), o.optString("title"),
                    o.optString("body"), o.optString("sha256"),
                    o.optInt("size"), o.optLong("created_at")
                )
            }
            val arrB = root.optJSONArray("backends") ?: JSONArray()
            for (i in 0 until arrB.length()) {
                val o = arrB.getJSONObject(i)
                val b = LabBackend(
                    o.optString("account_id"), o.optString("label"),
                    o.optString("base_url"),
                    if (o.has("online") && !o.isNull("online"))
                        o.optBoolean("online") else null,
                    o.optLong("last_seen_at"), o.optString("last_error"),
                    o.optString("models_text")
                )
                if (b.accountId.isNotBlank()) backends[b.accountId] = b
            }
            root.optJSONObject("routers")?.let { all ->
                all.keys().forEach { account ->
                    val o = all.optJSONObject(account) ?: return@forEach
                    val r = LinkedHashMap(LabRouter.DEFAULTS)
                    o.keys().forEach { role -> r[role] = o.optString(role) }
                    routers[account] = r
                }
            }
        }
    }

    private fun save() {
        dir.mkdirs()
        val root = JSONObject()
            .put("version", "21.0-code74")
            .put("active_project", JSONObject(activeProject as Map<*, *>))
            .put("projects", JSONArray(projects.values.map { p ->
                JSONObject().put("id", p.id).put("account_id", p.accountId)
                    .put("name", p.name).put("brief", p.brief)
                    .put("repo_url", p.repoUrl)
                    .put("penpot_file_id", p.penpotFileId)
                    .put("status", p.status).put("created_at", p.createdAt)
                    .put("updated_at", p.updatedAt)
            }))
            .put("jobs", JSONArray(jobs.map { j ->
                JSONObject().put("id", j.id).put("project_id", j.projectId)
                    .put("account_id", j.accountId).put("team_id", j.teamId)
                    .put("role", j.role).put("type", j.type)
                    .put("payload", j.payload).put("status", j.status.name)
                    .put("attempts", j.attempts)
                    .put("idempotency_key", j.idempotencyKey)
                    .put("result", j.result).put("error", j.error)
                    .put("created_at", j.createdAt).put("updated_at", j.updatedAt)
            }))
            .put("artifacts", JSONArray(artifacts.map { a ->
                JSONObject().put("id", a.id).put("project_id", a.projectId)
                    .put("account_id", a.accountId).put("job_id", a.jobId)
                    .put("kind", a.kind).put("title", a.title)
                    .put("body", a.body).put("sha256", a.sha256)
                    .put("size", a.size).put("created_at", a.createdAt)
            }))
            .put("backends", JSONArray(backends.values.map { b ->
                JSONObject().put("account_id", b.accountId)
                    .put("label", b.label).put("base_url", b.baseUrl)
                    .put("online", b.online ?: JSONObject.NULL)
                    .put("last_seen_at", b.lastSeenAt)
                    .put("last_error", b.lastError)
                    .put("models_text", b.modelsText)
            }))
            .put("routers", JSONObject(routers.mapValues { (_, r) ->
                JSONObject(r as Map<*, *>)
            }))
        val tmp = File(dir, "lab.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        const val MAX_JOBS = 500
        const val MAX_ARTIFACTS = 300
    }
}

/** Brief/PRD deterministik dari input Kapten (label jujur, bukan AI). */
object LabBrief {
    fun generate(projectName: String, instruction: String): String {
        val title = instruction.lineSequence().firstOrNull()
            ?.trim()?.take(100)?.ifBlank { projectName } ?: projectName
        return """
            |# Brief / PRD — $title
            |Project: $projectName
            |Sumber: kerangka deterministik Hermes dari instruksi Kapten
            |(bukan hasil model AI; lengkapi/validasi sebelum eksekusi).
            |
            |## Instruksi Kapten
            |${instruction.trim()}
            |
            |## Masalah & pengguna
            |- Masalah yang diselesaikan: (turunkan dari instruksi di atas)
            |- Pengguna utama: (tentukan persona + konteks HP kentang)
            |- Bukti kebutuhan: (wawancara/data — jangan mengarang)
            |
            |## Tujuan & kriteria lolos
            |- Hasil utama yang terlihat pengguna dalam 1 layar pertama.
            |- Alur inti selesai tanpa kebingungan; status jujur.
            |- Ringan di Oppo A5s / Vivo Y27s, visual premium anti-generik.
            |
            |## Lingkup MVP (satu komponen/layar per tugas)
            |1. Layar inti + navigasi.
            |2. Komponen utama + state kosong/loading/error.
            |3. Integrasi data/API + PermissionGate aksi sensitif.
            |4. Tes desktop/mobile + aksesibilitas (Test Lab).
            |
            |## Design system
            |- Token: obsidian/chrome/gold Hermes (atau brand project).
            |- Tipografi, spacing, radius konsisten; kontras terbaca.
            |- Komponen reusable; design token dicatat di Penpot.
            |
            |## Di luar lingkup MVP
            |- Fitur yang belum bisa diterapkan langsung.
            |- Integrasi yang belum ada bukti kebutuhan/akses.
            |
            |## Risiko & keputusan Kapten
            |- Harga/publikasi/kredensial tetap keputusan Kapten.
            |- Backend bengkel offline = job antre, bukan klaim selesai.
            |
            |## Langkah berikutnya
            |1. Kapten setujui brief ini.
            |2. Designer: board Penpot bertahap (penpot_task).
            |3. Coder: satu komponen per tugas (code_task).
            |4. Tester: Playwright desktop/mobile/a11y (ui_test).
            |5. Reviewer: vonis sebelum rilis.
        """.trimMargin()
    }
}

data class LabImageMeta(
    val format: String, val width: Int, val height: Int, val sizeBytes: Int
) {
    val aspect: String get() = when {
        width <= 0 || height <= 0 -> "tidak diketahui"
        height > width -> "portrait"
        width > height -> "landscape"
        else -> "persegi"
    }
}

/** Metadata gambar dibaca dari byte asli (PNG/JPEG/GIF/WebP header). */
object LabImage {
    fun meta(bytes: ByteArray): LabImageMeta {
        fun be32(o: Int) = ((bytes[o].toInt() and 0xFF) shl 24) or
            ((bytes[o + 1].toInt() and 0xFF) shl 16) or
            ((bytes[o + 2].toInt() and 0xFF) shl 8) or
            (bytes[o + 3].toInt() and 0xFF)
        fun be16(o: Int) = ((bytes[o].toInt() and 0xFF) shl 8) or
            (bytes[o + 1].toInt() and 0xFF)
        fun le16(o: Int) = (bytes[o].toInt() and 0xFF) or
            ((bytes[o + 1].toInt() and 0xFF) shl 8)
        return when {
            bytes.size >= 24 &&
                bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() ->
                LabImageMeta("PNG", be32(16), be32(20), bytes.size)
            bytes.size >= 10 &&
                bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() ->
                LabImageMeta("GIF", le16(6), le16(8), bytes.size)
            bytes.size >= 4 &&
                bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> {
                var i = 2
                var w = 0; var h = 0
                while (i + 9 < bytes.size) {
                    if (bytes[i] != 0xFF.toByte()) { i++; continue }
                    val marker = bytes[i + 1].toInt() and 0xFF
                    if (marker in 0xC0..0xCF && marker != 0xC4 &&
                        marker != 0xC8 && marker != 0xCC) {
                        h = be16(i + 5); w = be16(i + 7); break
                    }
                    val len = be16(i + 2)
                    if (len < 2) break
                    i += 2 + len
                }
                LabImageMeta("JPEG", w, h, bytes.size)
            }
            bytes.size >= 30 &&
                String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> {
                // VP8X: lebar/tinggi 24-bit LE di offset 24/27 (+1).
                val w = if (bytes.size >= 30)
                    (bytes[24].toInt() and 0xFF) or
                        ((bytes[25].toInt() and 0xFF) shl 8) or
                        ((bytes[26].toInt() and 0xFF) shl 16) + 1 else 0
                val h = if (bytes.size >= 30)
                    (bytes[27].toInt() and 0xFF) or
                        ((bytes[28].toInt() and 0xFF) shl 8) or
                        ((bytes[29].toInt() and 0xFF) shl 16) + 1 else 0
                LabImageMeta("WebP", w, h, bytes.size)
            }
            else -> LabImageMeta("tidak dikenal", 0, 0, bytes.size)
        }
    }

    fun checklist(name: String, meta: LabImageMeta, note: String): String = """
        |Analisis screenshot — $name
        |Metadata nyata: format ${meta.format}, ${meta.width}x${meta.height}px,
        |${meta.aspect}, ${meta.sizeBytes} byte.
        |${if (note.isNotBlank()) "Catatan Kapten: $note\n" else ""}Batas jujur: model vision belum melihat gambar ini, jadi temuan
        |visual spesifik TIDAK dikarang. Checklist yang harus dinilai
        |model vision / mata Kapten:
        |- Hierarki visual: satu fokus utama terlihat <3 detik?
        |- Warna & kontras: teks terbaca, brand konsisten, tidak generik?
        |- Tipografi: skala jelas, tidak terlalu kecil di HP kentang?
        |- Kepadatan: spacing lega, target sentuh >=44dp?
        |- Navigasi: posisi pengguna jelas, jalan keluar terlihat?
        |- State: loading/kosong/error/sukses semuanya ada?
        |- Aksesibilitas: kontras WCAG, label, urutan fokus.
        |- Responsif: tidak overflow di lebar 360dp & desktop.
        |Langkah: isi API key model vision lalu analisis ulang dari
        |Design Lab, atau kirim ke reviewer via team_task mode review.
    """.trimMargin()
}
