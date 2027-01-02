package id.sukiapps.hermes.data.runtime

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.domain.runtime.ArchiveUrl
import id.sukiapps.hermes.domain.runtime.BrowserExtractParser
import id.sukiapps.hermes.domain.runtime.RepoDetect
import id.sukiapps.hermes.domain.runtime.SandboxGuard
import id.sukiapps.hermes.domain.runtime.SecretRedact
import id.sukiapps.hermes.domain.runtime.ToolManifest
import id.sukiapps.hermes.domain.runtime.ZipSafeExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v7.4 — runtime nyata Hermes: CPython 3.12 tertanam (Chaquopy),
 * installer repo/tool ZIP ke sandbox filesDir, tool dinamis Python,
 * ekstrak browser, dan klien Playwright MCP backend (bukan tertanam).
 */
@Singleton
class HermesRuntime @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val rootDir: File get() = File(context.filesDir, "hermes-runtime")
    val sandboxDir: File get() = File(rootDir, "sandbox")
    val toolsDir: File get() = File(rootDir, "tools")

    private fun prefs() =
        context.getSharedPreferences("hermes_runtime", Context.MODE_PRIVATE)

    /** Kill switch: matikan semua eksekusi Python/install dinamis. */
    var killSwitch: Boolean
        get() = prefs().getBoolean("kill_switch", false)
        set(v) { prefs().edit().putBoolean("kill_switch", v).apply() }

    fun audit(action: String, detail: String) {
        runCatching {
            rootDir.mkdirs()
            val line = JSONObject()
                .put("at", System.currentTimeMillis())
                .put("action", action)
                .put("detail", SecretRedact.redact(detail).take(500))
                .toString() + "\n"
            File(rootDir, "audit.jsonl").appendText(line)
        }
    }

    private fun python(): Python {
        if (!Python.isStarted()) Python.start(AndroidPlatform(context))
        return Python.getInstance()
    }

    private fun callPy(fn: String, vararg args: Any): JSONObject {
        val module = python().getModule("hermes_runtime")
        val raw = module.callAttr(fn, *args).toString()
        return JSONObject(raw)
    }

    suspend fun pythonVersion(): String = withContext(Dispatchers.IO) {
        runCatching {
            val o = callPy("version_info")
            "CPython ${o.optString("python")} tertanam (Chaquopy, arm64/x86_64)"
        }.getOrElse { "Python tertanam gagal dimulai: ${it.message}" }
    }

    private fun formatRun(o: JSONObject): Pair<String, Boolean> {
        val ok = o.optBoolean("ok")
        val text = buildString {
            val out = o.optString("stdout")
            val err = o.optString("stderr")
            val error = o.optString("error")
            if (out.isNotBlank()) appendLine("stdout:\n${out.trimEnd()}")
            if (err.isNotBlank()) appendLine("stderr:\n${err.trimEnd()}")
            if (error.isNotBlank()) appendLine("error: $error")
            if (o.optBoolean("truncated")) {
                appendLine("[output dipotong pada batas aman]")
            }
            appendLine(
                "[Python ${o.optString("python")} · " +
                    "${o.optLong("duration_ms")} ms · sandbox Hermes]"
            )
        }.trim()
        return SecretRedact.redact(text) to ok
    }

    suspend fun pythonCompile(code: String): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val o = callPy("compile_code", code)
                if (o.optBoolean("ok")) {
                    "Python compile OK (syntax valid)." to true
                } else {
                    "Python compile gagal: ${o.optString("error")}" to false
                }
            }.getOrElse { "Python tertanam gagal: ${it.message}" to false }
        }

    suspend fun pythonAnalyze(code: String): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val o = callPy("analyze_code", code)
                if (!o.optBoolean("ok")) {
                    "Analisa Python gagal: ${o.optString("error")}" to false
                } else {
                    fun arr(k: String): String {
                        val a = o.optJSONArray(k) ?: JSONArray()
                        return (0 until a.length())
                            .joinToString(", ") { a.optString(it) }
                            .ifBlank { "-" }
                    }
                    ("Analisa Python: ${o.optInt("lines")} baris\n" +
                        "Import: ${arr("imports")}\n" +
                        "Fungsi: ${arr("functions")}\n" +
                        "Kelas: ${arr("classes")}\n" +
                        "Panggilan berisiko: ${arr("risky_calls")}\n" +
                        "Import terblokir: ${arr("blocked_imports")}") to true
                }
            }.getOrElse { "Python tertanam gagal: ${it.message}" to false }
        }

    suspend fun pythonRun(
        code: String, maxSeconds: Int = 15, session: Boolean = true, stdinText: String = "",
        onChunk: ((String) -> Unit)? = null
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (killSwitch) {
            return@withContext "Kill switch runtime aktif — Python dimatikan " +
                "di Agent Hub → Python." to false
        }
        sandboxDir.mkdirs()
        audit("python_run", "code ${code.length} char, batas ${maxSeconds}s")
        runCatching {
            val t0 = System.currentTimeMillis()
            val raw = formatRun(callPy(
                "run_code", code, sandboxDir.absolutePath,
                maxSeconds.coerceIn(1, 600), 2_000_000, if (session) 1 else 0, stdinText
            ))
            // Code87: output besar tidak dipotong buktinya; penuh
            // disimpan artefak file, UI/model menerima ringkasan +
            // halaman awal/akhir + path artefak.
            val r = if (raw.first.length > 200_000) {
                val dir = File(rootDir, "artifacts").apply { mkdirs() }
                val f = File(dir, "python-output-${System.currentTimeMillis()}.txt")
                f.writeText(raw.first)
                ("Output penuh ${raw.first.length} karakter disimpan artefak: " +
                    "${f.absolutePath}\n--- awal ---\n" +
                    raw.first.take(100_000) +
                    "\n--- akhir ---\n" + raw.first.takeLast(50_000)) to raw.second
            } else raw
            onChunk?.invoke(r.first)
            recordTool("python_run", r.second, System.currentTimeMillis() - t0, code)
            r
        }.getOrElse { "Python tertanam gagal: ${it.message}" to false }
    }

    // ---------- Installer repo/tool ----------

    private fun registryFile() = File(rootDir, "installed.json")

    fun installed(): List<JSONObject> {
        val f = registryFile()
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun saveInstalled(list: List<JSONObject>) {
        rootDir.mkdirs()
        registryFile().writeText(JSONArray(list).toString())
    }

    fun installedSummary(): String {
        val list = installed()
        if (list.isEmpty()) {
            return "Belum ada repo/tool terpasang. Pasang dari chat: " +
                "repo_install dengan URL repo/ZIP publik."
        }
        return list.joinToString("\n") {
            "- ${it.optString("name")} (${it.optString("kind")}) " +
                "dari ${it.optString("source")} · " +
                "${it.optInt("files")} file · sha256 " +
                it.optString("sha256").take(12) + "…"
        }
    }

    /**
     * Download arsip ZIP streaming (batas 100 MB), checksum SHA-256,
     * ekstrak aman, inventaris + analisa Python. Install script asing
     * TIDAK dijalankan. Token privat hanya GitHub (KeyVault existing).
     */
    suspend fun install(
        url: String, ref: String, kind: String, githubPat: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (killSwitch) {
            return@withContext "Kill switch runtime aktif — installer " +
                "dimatikan di Agent Hub → Python." to false
        }
        val (archiveUrl, repoName) = ArchiveUrl.forRepoUrl(url, ref)
            ?: if (ArchiveUrl.isZipUrl(url)) {
                url to url.substringAfterLast('/').removeSuffix(".zip")
            } else {
                return@withContext "URL tidak didukung. Pakai URL repo " +
                    "GitHub/GitLab/Bitbucket/Codeberg atau ZIP publik." to false
            }
        if (!WebFetchConnector.isPublicHttpUrl(archiveUrl)) {
            return@withContext "URL arsip bukan publik/aman, ditolak." to false
        }
        val slug = SandboxGuard.safeSlug(repoName)
        val dest = SandboxGuard.resolve(toolsDir, slug)
            ?: return@withContext "Nama tujuan tidak aman." to false
        audit("install_start", "$kind $url -> $slug")
        runCatching {
            toolsDir.mkdirs()
            val tmpZip = File(rootDir, "download-$slug.zip")
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            val reqBuilder = Request.Builder().url(archiveUrl)
                .header("Accept", "application/zip")
            if (githubPat.isNotBlank() &&
                archiveUrl.contains("api.github.com")
            ) {
                reqBuilder.header("Authorization", "Bearer $githubPat")
            }
            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Download gagal HTTP ${resp.code} dari $archiveUrl")
                }
                val body = resp.body ?: error("Respons download kosong.")
                body.byteStream().use { input ->
                    tmpZip.outputStream().buffered().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            total += read
                            if (total > MAX_DOWNLOAD_BYTES) {
                                error("Arsip melebihi batas 100 MB, dibatalkan.")
                            }
                            digest.update(buf, 0, read)
                            out.write(buf, 0, read)
                        }
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (dest.exists()) dest.deleteRecursively()
            dest.mkdirs()
            val extracted = tmpZip.inputStream().use {
                ZipSafeExtractor.extract(it, dest)
            }
            tmpZip.delete()
            if (extracted.files == 0) {
                dest.deleteRecursively()
                error("Arsip tidak berisi file yang bisa diekstrak aman.")
            }
            val workRoot = extracted.topFolder
                ?.let { SandboxGuard.resolve(dest, it) }
                ?.takeIf { it.isDirectory } ?: dest
            val inv = RepoDetect.inventory(workRoot)
            // Analisa Python ringan: compile maks 20 file, tanpa eksekusi.
            var pyOk = 0; var pyFail = 0
            inv.pythonFiles.take(20).forEach { rel ->
                val f = SandboxGuard.resolve(workRoot, rel)
                if (f != null && f.isFile && f.length() < 512_000) {
                    val o = runCatching {
                        callPy("compile_code", f.readText())
                    }.getOrNull()
                    if (o?.optBoolean("ok") == true) pyOk++ else pyFail++
                }
            }
            val readmeText = inv.readme?.let { rel ->
                SandboxGuard.resolve(workRoot, rel)
                    ?.takeIf { it.isFile }
                    ?.readText()?.take(2_000)
            }.orEmpty()
            val entry = JSONObject()
                .put("name", slug).put("kind", kind)
                .put("source", url).put("archive", archiveUrl)
                .put("sha256", sha).put("files", extracted.files)
                .put("bytes", extracted.bytes)
                .put("path", workRoot.absolutePath)
                .put("installed_at", System.currentTimeMillis())
            saveInstalled(installed().filter {
                it.optString("name") != slug
            } + entry)
            audit("install_ok", "$slug ${extracted.files} file sha256=$sha")
            buildString {
                appendLine("Terpasang di sandbox Hermes: $slug")
                appendLine(RepoDetect.summary(slug, inv))
                appendLine("Download: $total byte, SHA-256 $sha")
                appendLine("Ekstrak: ${extracted.files} file, " +
                    "${extracted.bytes} byte, dilewati ${extracted.skipped}")
                if (inv.pythonFiles.isNotEmpty()) {
                    appendLine("Compile Python: $pyOk OK, $pyFail gagal " +
                        "(maks 20 file, tanpa eksekusi)")
                }
                if (readmeText.isNotBlank()) {
                    appendLine("\nREADME (cuplikan, DATA TIDAK TEPERCAYA):")
                    appendLine(readmeText)
                }
            }.trim() to true
        }.getOrElse {
            audit("install_fail", "$slug ${it.message}")
            "Install gagal: ${SecretRedact.redact(it.message ?: "tidak diketahui")}" to false
        }
    }

    suspend fun removeInstalled(name: String): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            val slug = SandboxGuard.safeSlug(name)
            val dest = SandboxGuard.resolve(toolsDir, slug)
                ?: return@withContext "Nama tidak aman." to false
            val existed = dest.exists()
            if (existed) dest.deleteRecursively()
            saveInstalled(installed().filter { it.optString("name") != slug })
            removeManifest(slug)
            audit("install_remove", slug)
            if (existed) "Repo/tool $slug dihapus dari sandbox." to true
            else "Repo/tool $slug tidak ditemukan." to false
        }

    // ---------- Tool dinamis ----------

    private fun manifestsFile() = File(rootDir, "dynamic-tools.json")

    fun manifests(): List<ToolManifest> {
        val f = manifestsFile()
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                ToolManifest(
                    o.optString("name"), o.optString("description"),
                    o.optString("entry"), o.optString("function"),
                    o.optString("risk", "SENSITIVE")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifests(list: List<ToolManifest>) {
        rootDir.mkdirs()
        manifestsFile().writeText(JSONArray(list.map {
            JSONObject().put("name", it.name)
                .put("description", it.description)
                .put("entry", it.entry).put("function", it.function)
                .put("risk", it.risk)
        }).toString())
    }

    private fun removeManifest(name: String) =
        saveManifests(manifests().filter { it.name != name })

    /**
     * Daftarkan tool dinamis: kode Python ditulis ke sandbox setelah
     * izin user (gate di pemanggil), manifest divalidasi, lalu bisa
     * dipanggil via dynamic_tool_run. Bukan self-modify APK.
     */
    suspend fun proposeTool(
        manifest: ToolManifest, code: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (killSwitch) {
            return@withContext "Kill switch runtime aktif." to false
        }
        val errors = manifest.validate()
        if (errors.isNotEmpty()) {
            return@withContext "Manifest ditolak: " +
                errors.joinToString("; ") to false
        }
        if (code.length > 200_000) {
            return@withContext "Kode tool terlalu besar (maks 200 KB)." to false
        }
        val compiled = pythonCompile(code)
        if (!compiled.second) return@withContext compiled
        val dir = SandboxGuard.resolve(toolsDir, manifest.name)
            ?: return@withContext "Nama tool tidak aman." to false
        dir.mkdirs()
        val entryFile = SandboxGuard.resolve(dir, manifest.entry)
            ?: return@withContext "Entry tool di luar sandbox." to false
        entryFile.parentFile?.mkdirs()
        entryFile.writeText(code)
        File(dir, "hermes-tool.json").writeText(
            JSONObject().put("name", manifest.name)
                .put("description", manifest.description)
                .put("entry", manifest.entry)
                .put("function", manifest.function)
                .put("risk", manifest.risk).toString()
        )
        saveManifests(manifests().filter { it.name != manifest.name } + manifest)
        audit("tool_propose", manifest.name)
        ("Tool dinamis '${manifest.name}' terdaftar (risiko ${manifest.risk}). " +
            "Panggil berikutnya dengan dynamic_tool_run " +
            "name=${manifest.name} args_json={...}.") to true
    }

    suspend fun runDynamicTool(
        name: String, argsJson: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (killSwitch) {
            return@withContext "Kill switch runtime aktif." to false
        }
        val manifest = manifests().firstOrNull { it.name == name }
            ?: return@withContext "Tool dinamis '$name' belum terdaftar. " +
                "Daftar: " + manifests().joinToString(", ") { it.name }
                .ifBlank { "(kosong)" } to false
        val dir = SandboxGuard.resolve(toolsDir, manifest.name)
            ?: return@withContext "Sandbox tool tidak aman." to false
        val entry = SandboxGuard.resolve(dir, manifest.entry)
            ?: return@withContext "Entry tool di luar sandbox." to false
        if (!entry.isFile) {
            return@withContext "File entry tool hilang: ${manifest.entry}" to false
        }
        audit("tool_run", name)
        runCatching {
            formatRun(callPy(
                "call_tool", entry.absolutePath, manifest.function,
                argsJson.ifBlank { "{}" }, toolsDir.absolutePath, 20, 16_000
            ))
        }.getOrElse { "Tool dinamis gagal: ${it.message}" to false }
    }

    // ---------- Browser ----------

    /** Ekstrak halaman publik (judul/teks/tautan/tabel), anti-SSRF. */
    suspend fun browserExtract(url: String, offset: Int = 0): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            if (!WebFetchConnector.isPublicHttpUrl(url)) {
                return@withContext "URL browser otomatis harus publik " +
                    "http/https; alamat privat/localhost ditolak." to false
            }
            runCatching {
                val req = Request.Builder().url(url)
                    .header("Accept", "text/html,*/*").build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext "Browser gagal HTTP ${resp.code}." to false
                    }
                    val html = resp.body?.byteStream()?.use { input ->
                        val buf = ByteArray(512 * 1024)
                        var off = 0
                        while (off < buf.size) {
                            val r = input.read(buf, off, buf.size - off)
                            if (r < 0) break
                            off += r
                        }
                        String(buf, 0, off, Charsets.UTF_8)
                    }.orEmpty()
                    val full = BrowserExtractParser.format(
                        url, BrowserExtractParser.parse(html, url))
                    val page = full.drop(offset.coerceAtLeast(0)).take(4500)
                    val next = offset + page.length
                    (page + if (next < full.length)
                        "\n…[halaman ${offset}-${next} dari ${full.length} " +
                        "karakter; lanjut browser_extract offset=$next]"
                        else "\n[selesai: ${full.length} karakter]") to true
                }
            }.getOrElse { "Browser gagal: ${it.message}" to false }
        }

    /**
     * Playwright TIDAK tertanam Android. Kontrak backend bridge:
     * POST {backend}/browser/run (Playwright Chromium backend, terverifikasi live) {url,timeout_s,actions} + Bearer upin_secret.
     * Backend mati = gagal manusiawi, bukan klaim jalan.
     */
    suspend fun browserBackend(
        action: String, url: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val backend = prefs().getString("browser_backend_url", "")
            ?.trim().orEmpty()
            .ifBlank { "http://127.0.0.1:8766" }
        val payload = JSONObject().put("url", url).put("timeout_s", 60)
            .toString()
        runCatching {
            val token = id.sukiapps.hermes.KeyVault.getSecret(context, "upin_secret").orEmpty().trim()
            val req = Request.Builder().url("$backend/browser/run").apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
                .post(payload.toRequestBody(
                    "application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    "Playwright MCP backend ($action $url): " +
                        SecretRedact.redact(text.take(4_000)) to true
                } else {
                    "Playwright MCP backend menolak HTTP ${resp.code}: " +
                        text.take(300) to false
                }
            }
        }.getOrElse {
            ("Playwright belum jalan: backend browser di $backend tidak " +
                "terjangkau (${it.message}). Playwright tidak tertanam di " +
                "Android; nyalakan bridge backend/SSH forward lalu coba lagi. " +
                "Browser visual + browser_extract tetap bisa dipakai.") to false
        }
    }

    // ---------- code72 durable runtime ----------
    // ---------- code84 shell/python/js/sql advanced ----------
    data class ShellJob(val id: Int, val label: String, @Volatile var status: String,
                        @Volatile var output: String = "", @Volatile var proc: Process? = null)
    val shellJobs = java.util.concurrent.ConcurrentHashMap<Int, ShellJob>()
    private val jobSeq = java.util.concurrent.atomic.AtomicInteger(0)
    private val bgPool = java.util.concurrent.Executors.newCachedThreadPool()

    fun recordTool(tool: String, ok: Boolean, ms: Long, detail: String) {
        audit("tool_obs", "$tool ok=$ok ms=$ms")
        runCatching {
            rootDir.mkdirs()
            val f = File(rootDir, "tool-history.jsonl")
            f.appendText(JSONObject().put("at", System.currentTimeMillis()).put("tool", tool)
                .put("ok", ok).put("ms", ms).put("detail", SecretRedact.redact(detail.take(300))).toString() + "\n")
            val lines = f.readLines(); if (lines.size > 500) f.writeText(lines.takeLast(500).joinToString("\n") + "\n")
        }
    }
    fun toolHistory(tool: String = ""): String {
        val f = File(rootDir, "tool-history.jsonl"); if (!f.isFile) return "Belum ada riwayat tool."
        val rows = f.readLines().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
            .filter { tool.isBlank() || it.optString("tool") == tool }.takeLast(30)
        if (rows.isEmpty()) return "Belum ada riwayat $tool."
        return rows.joinToString("\n") { "${java.text.SimpleDateFormat("HH:mm").format(java.util.Date(it.optLong("at")))} ${it.optString("tool")} ${if (it.optBoolean("ok")) "OK" else "GAGAL"} ${it.optLong("ms")}ms ${it.optString("detail")}" }
    }
    fun shellPreview(command: String): String {
        val plan = id.sukiapps.hermes.domain.runtime.ShellEngine.parse(command)
        if (!plan.ok) return plan.error ?: "Tidak valid."
        val cwd = shellCwd()
        id.sukiapps.hermes.domain.runtime.ShellEngine.pathsInsideSandbox(plan, sandboxDir, cwd)?.let { return it }
        val rust = plan.stages.joinToString(",") { id.sukiapps.hermes.domain.core.HermesCoreNative.shellStageRisk(it.cmd).toString() }
        return id.sukiapps.hermes.domain.runtime.ShellEngine.preview(plan, cwd) + "\nRisiko per tahap (Rust): $rust"
    }
    private fun shellSessionFile() = File(rootDir, "shell-session.json")
    private fun shellCwd(): File {
        sandboxDir.mkdirs()
        val rel = runCatching { JSONObject(shellSessionFile().readText()).optString("cwd") }.getOrDefault("")
        val f = if (rel.isBlank()) sandboxDir else File(sandboxDir, rel)
        return if (f.isDirectory && f.canonicalPath.startsWith(sandboxDir.canonicalPath)) f else sandboxDir
    }
    private fun shellEnv(): MutableMap<String, String> {
        val m = mutableMapOf("PATH" to "/system/bin", "HOME" to sandboxDir.absolutePath, "TERM" to "dumb")
        runCatching { val o = JSONObject(shellSessionFile().readText()).optJSONObject("env")
            o?.keys()?.forEach { k -> if (!k.contains("KEY") && !k.contains("TOKEN") && !k.contains("SECRET")) m[k] = o.optString(k) } }
        return m
    }
    private fun saveShellSession(cwd: File, env: Map<String, String>) {
        rootDir.mkdirs()
        val rel = cwd.canonicalPath.removePrefix(sandboxDir.canonicalPath).trim('/')
        val eo = JSONObject(); env.filterKeys { it !in setOf("PATH","HOME","TERM") }.forEach { (k, v) -> eo.put(k, v) }
        shellSessionFile().writeText(JSONObject().put("cwd", rel).put("env", eo).toString())
    }
    fun shellReset(): Pair<String, Boolean> { shellSessionFile().delete(); return "Sesi shell direset: cwd kembali sandbox, env bersih." to true }
    fun pythonReset(): Pair<String, Boolean> = runCatching { callPy("reset_session"); "Sesi Python direset: semua variabel dibuang." to true }
        .getOrElse { "Reset Python gagal: ${it.message}" to false }
    fun pythonPreview(code: String): String = runCatching {
        val o = callPy("preview_code", code); if (!o.optBoolean("ok")) return@runCatching "Pratinjau gagal: ${o.optString("error")}"
        val imp = o.optJSONObject("impact")
        "Pratinjau Python: ${o.optInt("lines")} baris, import ${o.optJSONArray("imports")}, " +
        "dampak file=${imp?.optBoolean("file")} jaringan=${imp?.optBoolean("network")} exec=${imp?.optBoolean("exec")} " +
        "terblokir=${o.optJSONArray("blocked_imports")}. Paket: hanya yang tertanam Chaquopy + sandbox, tanpa pip bebas. " +
        "Akses Hermes hanya lewat tool resmi/PermissionGate."
    }.getOrElse { "Pratinjau Python gagal: ${it.message}" }
    fun sqlPreview(sql: String): String {
        val q = sql.trim().lowercase()
        val kind = when { q.startsWith("select") || q.startsWith("pragma") -> "BACA risiko 0"
            q.startsWith("drop") || q.startsWith("delete") || q.startsWith("truncate") -> "HAPUS risiko 2"
            else -> "TULIS risiko 1" }
        return "Pratinjau SQL [$kind] di sandbox hermes-sandbox.db: ${sql.take(300)}"
    }
    fun shellJobsText(): String = if (shellJobs.isEmpty()) "Tidak ada proses latar shell."
        else shellJobs.values.sortedBy { it.id }.joinToString("\n") { "#${it.id} ${it.status} ${it.label}" }
    /** Code85 lapis 6: kill switch semua proses + checkpoint/rollback sandbox. */
    fun killAllProcesses(): Pair<String, Boolean> {
        var n = 0; shellJobs.values.forEach { if (it.status == "jalan") { it.proc?.destroyForcibly(); it.status = "dihentikan"; n++ } }
        killSwitch = true; audit("kill_all", "$n proses")
        return "Kill switch aktif, $n proses latar dihentikan. Matikan kill switch di Agent Hub untuk jalan lagi." to true
    }
    fun sandboxCheckpoint(): Pair<String, Boolean> {
        val n = id.sukiapps.hermes.domain.runtime.SandboxEngine.checkpoint(sandboxDir, File(rootDir, "sandbox-checkpoint"))
        return "Checkpoint sandbox: $n file tersnapshot, rollback satu ketuk tersedia." to true
    }
    fun sandboxRollback(): Pair<String, Boolean> {
        val ok = id.sukiapps.hermes.domain.runtime.SandboxEngine.rollback(sandboxDir, File(rootDir, "sandbox-checkpoint"))
        return if (ok) "Rollback sandbox selesai ke checkpoint terakhir." to true else "Belum ada checkpoint sandbox." to false
    }
    fun shellStop(id: Int): Pair<String, Boolean> {
        val j = shellJobs[id] ?: return "Job #$id tidak ditemukan." to false
        j.proc?.destroyForcibly(); j.status = "dihentikan"; return "Job #$id dihentikan." to true
    }

    suspend fun shellRun(command: String, background: Boolean = false,
                         onChunk: ((String) -> Unit)? = null): Pair<String, Boolean> {
        if (background) {
            val jobId = jobSeq.incrementAndGet()
            val job = ShellJob(jobId, command.take(80), "jalan"); shellJobs[jobId] = job
            bgPool.execute {
                val r = kotlinx.coroutines.runBlocking { shellRunInternal(command, job, onChunk) }
                job.output = r.first; job.status = if (r.second) "selesai" else "gagal"
                runCatching { id.sukiapps.hermes.data.notif.MultiAgentNotifier.notify(context,
                    id.sukiapps.hermes.data.notif.NotifCategory.ACTIVITY, 9000 + jobId,
                    "Shell latar #${jobId} ${job.status}", command.take(120)) }
            }
            return "Proses latar shell #$jobId dimulai. Lihat: jobs / panel Ruang Mesin. Hentikan: shell_stop $jobId." to true
        }
        return shellRunInternal(command, null, onChunk)
    }

    private suspend fun shellRunInternal(command: String, job: ShellJob?,
        onChunk: ((String) -> Unit)?): Pair<String, Boolean> = withContext(Dispatchers.IO) {
      if (killSwitch) return@withContext "Kill switch aktif." to false
      val plan = id.sukiapps.hermes.domain.runtime.ShellEngine.parse(command)
      if (!plan.ok) return@withContext (plan.error ?: "Shell ditolak.") to false
      sandboxDir.mkdirs(); var cwd = shellCwd(); val env = shellEnv()
      id.sukiapps.hermes.domain.runtime.ShellEngine.pathsInsideSandbox(plan, sandboxDir, cwd)
        ?.let { return@withContext it to false }
      audit("shell_run", command.take(300)); val t0 = System.currentTimeMillis()
      var input = ""; var okAll = true; val transcript = StringBuilder()
      for (stage in plan.stages) {
        val risk = id.sukiapps.hermes.domain.core.HermesCoreNative.shellStageRisk(stage.cmd)
        if (risk >= 2) return@withContext "Shell ditolak Rust: tahap '${stage.cmd}' risiko tinggi." to false
        when (stage.cmd) {
          "cd" -> { val dest = stage.argv.getOrNull(1)?.let { File(cwd, it) } ?: sandboxDir
            if (!dest.isDirectory || !dest.canonicalPath.startsWith(sandboxDir.canonicalPath))
                return@withContext "cd ditolak: di luar sandbox / bukan folder." to false
            cwd = dest; saveShellSession(cwd, env); input = cwd.path + "\n" }
          "export" -> { stage.argv.drop(1).forEach { kv -> val i = kv.indexOf('=')
              if (i > 0) { val k = kv.substring(0, i)
                if (k.contains("KEY") || k.contains("TOKEN") || k.contains("SECRET"))
                    return@withContext "export ditolak: secret tidak masuk shell." to false
                env[k] = kv.substring(i + 1) } }
            saveShellSession(cwd, env); input = "" }
          "unset" -> { stage.argv.drop(1).forEach { env.remove(it) }; saveShellSession(cwd, env); input = "" }
          "env" -> input = env.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n"
          "history" -> input = toolHistory("shell_run") + "\n"
          "jobs" -> input = shellJobsText() + "\n"
          "reset" -> { shellReset(); cwd = sandboxDir; input = "sesi direset\n" }
          "pwd" -> input = cwd.path + "\n"
          else -> {
            val r = runCatching {
              val pb = ProcessBuilder(stage.argv).directory(cwd).redirectErrorStream(true)
              pb.environment().clear(); pb.environment().putAll(env)
              val proc = pb.start(); job?.proc = proc
              if (input.isNotEmpty()) proc.outputStream.use { it.write(input.toByteArray()) }
              else proc.outputStream.close()
              val sb = StringBuilder(); val buf = ByteArray(8192)
              val reader = Thread { runCatching { while (true) { val n = proc.inputStream.read(buf)
                  if (n < 0) break; synchronized(sb) { if (sb.length < 200_000) sb.append(String(buf, 0, n)) }
                  onChunk?.invoke(String(buf, 0, n)) } } }
              reader.start()
              val done = proc.waitFor(60, TimeUnit.SECONDS)
              if (!done) { proc.destroyForcibly(); reader.join(1000); "Shell timeout 60 detik." to false }
              else { reader.join(2000); synchronized(sb) { sb.toString() } to (proc.exitValue() == 0) }
            }.getOrElse { "Shell gagal: ${it.message}" to false }
            input = r.first; if (!r.second) { okAll = false; transcript.append(input); break }
          }
        }
        transcript.append(input)
      }
      val out = SecretRedact.redact(transcript.toString().take(200_000)).ifBlank { "(tanpa output)" }
      recordTool("shell_run", okAll, System.currentTimeMillis() - t0, command)
      // Hasil besar: ringkasan + file.
      if (out.length > 20_000) {
        val f = File(sandboxDir, "shell-hasil-${System.currentTimeMillis()}.txt"); f.writeText(out)
        return@withContext (out.take(4_000) + "\n…[ringkasan; hasil penuh ${out.length} char di sandbox/${f.name}]") to okAll
      }
      out to okAll
    }
    private var jsScope: org.mozilla.javascript.Scriptable? = null
    fun jsReset(): Pair<String, Boolean> { jsScope = null; return "Sesi JavaScript direset." to true }
    suspend fun jsRun(code: String, session: Boolean = true,
                      onChunk: ((String) -> Unit)? = null): Pair<String, Boolean> = withContext(Dispatchers.IO) {
      if (killSwitch) return@withContext "Kill switch aktif." to false
      audit("js_run", "code ${code.length} char"); val t0 = System.currentTimeMillis()
      val r = runCatching {
        val cx = org.mozilla.javascript.Context.enter()
        try { cx.optimizationLevel = -1; cx.languageVersion = org.mozilla.javascript.Context.VERSION_ES6
          cx.instructionObserverThreshold = 200_000
          val scope = if (session && jsScope != null) jsScope!! else cx.initStandardObjects().also {
            listOf("Java","Packages","java","javax","org","com","edu","net").forEach { k ->
              org.mozilla.javascript.ScriptableObject.deleteProperty(it, k) }
            if (session) jsScope = it }
          val v = cx.evaluateString(scope, code.take(60_000), "hermes-js", 1, null)
          SecretRedact.redact(org.mozilla.javascript.Context.toString(v).take(200_000)) to true
        } finally { org.mozilla.javascript.Context.exit() }
      }.getOrElse { "JavaScript gagal: ${it.message}" to false }
      onChunk?.invoke(r.first); recordTool("js_run", r.second, System.currentTimeMillis() - t0, code); r
    }
    suspend fun sqlRun(sql: String): Pair<String, Boolean> = withContext(Dispatchers.IO) {
      if (killSwitch) return@withContext "Kill switch aktif." to false
      sandboxDir.mkdirs(); audit("sql_run", sql.take(300)); val t0 = System.currentTimeMillis()
      val r = runCatching {
        val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(File(sandboxDir, "hermes-sandbox.db"), null)
        try {
          val q = sql.trim()
          if (q.contains(";") && q.trimEnd(';').contains(";")) "SQL ditolak: satu query per run." to false
          else if (q.startsWith("select", true) || q.startsWith("pragma", true)) {
            db.rawQuery(q, null).use { c ->
              val rows = mutableListOf(c.columnNames.joinToString(" | "))
              while (c.moveToNext() && rows.size < 1000) rows += (0 until c.columnCount).joinToString(" | ") { c.getString(it) ?: "NULL" }
              SecretRedact.redact(rows.joinToString("\n").take(200_000)) to true }
          } else { db.execSQL(q); "SQL OK (${sqlPreview(sql)})." to true }
        } finally { db.close() }
      }.getOrElse { "SQL gagal: ${it.message}" to false }
      recordTool("sql_run", r.second, System.currentTimeMillis() - t0, sql); r
    }
    /** Code84: injeksi impor Muse ke konteks/pencarian + migrasi store ke engine Rust. */
    fun importedClaudeContext(query: String = ""): String {
        val f = File(context.filesDir, "imported-claude.json"); if (!f.isFile) return ""
        return runCatching {
            val arr = JSONArray(f.readText()); val hits = mutableListOf<String>()
            for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue
                val text = o.optString("text").ifBlank { o.optString("content") }.ifBlank { o.toString() }
                if (query.isBlank() || text.contains(query, true)) hits += text.take(600)
                if (hits.size >= 8) break }
            if (hits.isEmpty()) "" else "Memori impor Muse AI Kapten (aditif):\n" + hits.joinToString("\n---\n")
        }.getOrDefault("")
    }
    fun migrateStoreToRustEngine(): Pair<String, Boolean> {
        // Bertahap: salin store JSON ke format engine Rust (checksum) dengan snapshot, asli utuh.
        val names = listOf("imported-claude.json")
        var done = 0
        for (n in names) { val f = File(context.filesDir, n); if (!f.isFile) continue
            val raw = f.readText()
            val migrated = id.sukiapps.hermes.domain.core.HermesCoreNative.dbMigrate(raw) ?: continue
            File(context.filesDir, "$n.snapshot-code84").writeText(raw)
            File(context.filesDir, "$n.rustdb").writeText(migrated); done++ }
        return if (done > 0) "Migrasi bertahap: $done store tersalin ke format engine Rust (.rustdb, checksum), asli + snapshot utuh." to true
               else "Belum ada store untuk dimigrasi; engine Rust siap, JSON lama tetap sumber kebenaran." to true
    }
    suspend fun parallelPython(tasks:String,label:String):Pair<String,Boolean> = withContext(Dispatchers.IO){
      val blocks=tasks.split(Regex("(?m)^---$")).map{it.trim()}.filter{it.isNotBlank()}.take(8)
      if(blocks.isEmpty()) return@withContext "Tidak ada subtugas." to false
      audit(label,"${blocks.size} subtugas paralel")
      val results=java.util.concurrent.Executors.newFixedThreadPool(blocks.size).let{ pool->
        try{ blocks.mapIndexed{i,code-> pool.submit<Pair<String,Boolean>>{ kotlinx.coroutines.runBlocking{ pythonRun(code,600) } } }
          .mapIndexed{i,f-> val r=f.get(1800,TimeUnit.SECONDS); "[$label ${i+1}/${blocks.size} ${if(r.second)"OK" else "GAGAL"}]\n${r.first}" } }
        finally{ pool.shutdownNow() } }
      results.joinToString("\n\n").take(200_000) to true
    }
    fun checkpointSave(state:String):Pair<String,Boolean>{
      rootDir.mkdirs(); val f=File(rootDir,"checkpoint.json")
      val tmp=File(rootDir,"checkpoint.json.tmp")
      tmp.writeText(JSONObject().put("at",System.currentTimeMillis()).put("version","20.9-code73").put("state",state).toString())
      if(!tmp.renameTo(f)){ f.writeText(tmp.readText()); tmp.delete() }
      audit("checkpoint_save","${state.length} char"); return "Checkpoint durable tersimpan di filesDir/hermes-runtime/checkpoint.json (survive reboot/update, ikut backup)." to true
    }
    fun checkpointResume():Pair<String,Boolean>{
      val f=File(rootDir,"checkpoint.json")
      return if(f.isFile) SecretRedact.redact(f.readText().take(200_000)) to true else "Belum ada checkpoint." to false
    }
    fun observability():Pair<String,Boolean>{
      val auditFile=File(rootDir,"audit.jsonl")
      val lines=if(auditFile.isFile) auditFile.readLines().size else 0
      return ("Observability code73\nAudit events: $lines\nCheckpoint: ${File(rootDir,"checkpoint.json").exists()}\nSandbox: ${sandboxDir.absolutePath}\nBatas: "+id.sukiapps.hermes.domain.SandboxLimits.TEXT+"\nKill switch: $killSwitch") to true
    }
    suspend fun browserVerify(url:String):Pair<String,Boolean>{
      val extract=browserExtract(url); val backend=browserBackend("extract",url)
      return ("Browser verify\nEkstrak publik: ${if(extract.second)"OK" else "GAGAL"}\n${extract.first.take(3000)}\n\nPlaywright backend: ${if(backend.second)"OK" else "BELUM HIDUP"}\n${backend.first.take(1000)}") to extract.second
    }

    companion object {
        const val MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024
    }
}
