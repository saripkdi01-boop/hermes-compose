package id.sukiapps.hermes.data.runtime

import android.content.Context
import android.content.Intent
import id.sukiapps.hermes.domain.runtime.ArtifactHash
import id.sukiapps.hermes.domain.runtime.SandboxGuard
import id.sukiapps.hermes.domain.runtime.SecretRedact
import id.sukiapps.hermes.domain.runtime.UpgradePlan
import id.sukiapps.hermes.domain.runtime.UpgradeStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * v7.4 Upgrade Diri nyata sejauh Android mengizinkan:
 * rencana -> izin -> snapshot -> eksekusi lokal sandbox -> tes ->
 * paket patch/build -> backend/CI bila terhubung -> verifikasi
 * hash/versi -> tombol pasang installer Android (izin user).
 * Tanpa backend: status jujur READY_TO_SEND. Tidak ada silent
 * self-modify/install; APK lama tidak dihapus otomatis.
 */
class SelfUpgrade(
    private val context: Context,
    private val runtime: HermesRuntime
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS).build()

    private val upgradeDir: File get() = File(runtime.rootDir, "upgrades")
    private val snapshotDir: File get() = File(upgradeDir, "snapshot")

    private fun prefs() =
        context.getSharedPreferences("hermes_runtime", Context.MODE_PRIVATE)

    var stage: UpgradeStage
        get() = runCatching {
            UpgradeStage.valueOf(
                prefs().getString("upgrade_stage", UpgradeStage.PLAN.name)!!
            )
        }.getOrDefault(UpgradeStage.PLAN)
        set(v) { prefs().edit().putString("upgrade_stage", v.name).apply() }

    fun statusSummary(): String {
        val artifact = prefs().getString("upgrade_artifact", "").orEmpty()
        val detail = prefs().getString("upgrade_detail", "").orEmpty()
        return buildString {
            appendLine("Tahap: ${stage.label}")
            if (detail.isNotBlank()) appendLine(detail)
            if (artifact.isNotBlank()) appendLine("Artifact: $artifact")
            appendLine("Snapshot rollback: " +
                if (snapshotDir.isDirectory) "tersedia" else "belum ada")
        }.trim()
    }

    /** Snapshot konfigurasi/tool/workflow sebelum upgrade. */
    suspend fun snapshot(): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (snapshotDir.exists()) snapshotDir.deleteRecursively()
            snapshotDir.mkdirs()
            listOf("installed.json", "dynamic-tools.json", "audit.jsonl")
                .forEach { name ->
                    val src = File(runtime.rootDir, name)
                    if (src.isFile) src.copyTo(File(snapshotDir, name), overwrite = true)
                }
            val tools = runtime.toolsDir
            if (tools.isDirectory) {
                tools.copyRecursively(File(snapshotDir, "tools"), overwrite = true)
            }
            File(snapshotDir, "snapshot.json").writeText(
                JSONObject().put("at", System.currentTimeMillis()).toString()
            )
            runtime.audit("upgrade_snapshot", snapshotDir.absolutePath)
            "Snapshot konfigurasi/tool/workflow dibuat." to true
        }.getOrElse { "Snapshot gagal: ${it.message}" to false }
    }

    suspend fun rollback(): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (!snapshotDir.isDirectory) {
            return@withContext "Belum ada snapshot untuk dipulihkan." to false
        }
        runCatching {
            listOf("installed.json", "dynamic-tools.json").forEach { name ->
                val src = File(snapshotDir, name)
                val dst = File(runtime.rootDir, name)
                if (src.isFile) src.copyTo(dst, overwrite = true) else dst.delete()
            }
            val snapTools = File(snapshotDir, "tools")
            if (runtime.toolsDir.exists()) runtime.toolsDir.deleteRecursively()
            if (snapTools.isDirectory) {
                snapTools.copyRecursively(runtime.toolsDir, overwrite = true)
            }
            stage = UpgradeStage.ROLLED_BACK
            runtime.audit("upgrade_rollback", "snapshot dipulihkan")
            "Rollback selesai: konfigurasi/tool/workflow dipulihkan dari snapshot. " +
                "APK lama tidak dihapus." to true
        }.getOrElse { "Rollback gagal: ${it.message}" to false }
    }

    /**
     * Eksekusi rencana yang SUDAH disetujui PermissionGate pemanggil.
     * LOCAL_TOOL/CONFIG: patch Python ditulis sandbox + compile/tes.
     * NATIVE_APK: paket patch dibuat, dikirim backend bila terhubung.
     */
    suspend fun execute(plan: UpgradePlan): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            val errors = plan.validate()
            if (errors.isNotEmpty()) {
                stage = UpgradeStage.FAILED
                return@withContext "Rencana ditolak: " +
                    errors.joinToString("; ") to false
            }
            stage = UpgradeStage.EXECUTE
            val snap = snapshot()
            if (!snap.second) {
                stage = UpgradeStage.FAILED
                return@withContext snap
            }
            runCatching {
                upgradeDir.mkdirs()
                val slug = SandboxGuard.safeSlug(plan.title)
                val patchDir = File(upgradeDir, slug).apply { mkdirs() }
                // Patch file sandbox (path relatif aman).
                plan.files.forEach { rel ->
                    val target = SandboxGuard.resolve(patchDir, rel)
                        ?: error("Path patch tidak aman: $rel")
                    target.parentFile?.mkdirs()
                    if (plan.patchCode.isNotBlank() &&
                        (rel.endsWith(".py") || plan.files.size == 1)
                    ) target.writeText(plan.patchCode)
                }
                File(patchDir, "upgrade-plan.json").writeText(
                    JSONObject().put("title", plan.title)
                        .put("kind", plan.kind)
                        .put("files", plan.files.joinToString(","))
                        .put("risks", plan.risks.joinToString(";"))
                        .put("tests", plan.tests.joinToString(";"))
                        .put("at", System.currentTimeMillis()).toString()
                )
                stage = UpgradeStage.TEST
                var testNote = "Tidak ada kode Python untuk dites."
                if (plan.patchCode.isNotBlank()) {
                    val compiled = runtime.pythonCompile(plan.patchCode)
                    if (!compiled.second) {
                        stage = UpgradeStage.FAILED
                        return@withContext "Tes upgrade gagal: ${compiled.first} " +
                            "Snapshot rollback tersedia." to false
                    }
                    val analyzed = runtime.pythonAnalyze(plan.patchCode)
                    testNote = "Compile OK. ${analyzed.first}"
                    if (plan.kind == "LOCAL_TOOL") {
                        val manifest = id.sukiapps.hermes.domain.runtime.ToolManifest(
                            name = slug.replace('-', '_'),
                            description = plan.title.take(300),
                            entry = "tool.py", function = "run",
                            risk = "SENSITIVE"
                        )
                        val proposed = runtime.proposeTool(manifest, plan.patchCode)
                        testNote += "\n${proposed.first}"
                        if (!proposed.second) {
                            stage = UpgradeStage.FAILED
                            return@withContext testNote to false
                        }
                    }
                }
                // Paket build (zip patch + manifest) + hash artifact.
                stage = UpgradeStage.BUILD
                val zipFile = File(upgradeDir, "$slug-patch.zip")
                ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
                    patchDir.walkTopDown().filter { it.isFile }.forEach { f ->
                        zip.putNextEntry(
                            ZipEntry(f.relativeTo(patchDir).path.replace('\\', '/'))
                        )
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                val hash = ArtifactHash.sha256(zipFile.readBytes())
                prefs().edit()
                    .putString("upgrade_artifact", "${zipFile.name} sha256=$hash")
                    .putString("upgrade_detail", plan.summary())
                    .apply()
                runtime.audit("upgrade_execute", "$slug sha256=$hash")
                if (plan.kind != "NATIVE_APK") {
                    stage = UpgradeStage.READY
                    return@withContext buildString {
                        appendLine("Upgrade lokal selesai: ${plan.title}")
                        appendLine(testNote)
                        appendLine("Artifact patch: ${zipFile.name} sha256=$hash")
                        appendLine("Snapshot rollback tersedia di Agent Hub → Upgrade Diri.")
                    } to true
                }
                // Native APK: kirim backend/CI bila dikonfigurasi.
                val backend = prefs().getString("build_backend_url", "")
                    ?.trim().orEmpty()
                if (backend.isBlank()) {
                    stage = UpgradeStage.READY_TO_SEND
                    return@withContext buildString {
                        appendLine("Paket upgrade native siap dikirim build: ${zipFile.name}")
                        appendLine("SHA-256: $hash")
                        appendLine(testNote)
                        appendLine("Backend/CI build belum terhubung, jadi APK " +
                            "belum berubah sendiri. Hubungkan backend build " +
                            "atau kirim paket ini ke Zoro/CI untuk build APK baru.")
                    } to true
                }
                val sent = submitBuild(backend, zipFile, hash)
                if (!sent.second) {
                    stage = UpgradeStage.READY_TO_SEND
                    return@withContext sent.first +
                        "\nPaket tetap siap dikirim build: ${zipFile.name} sha256=$hash" to false
                }
                stage = UpgradeStage.VERIFY
                sent.first to true
            }.getOrElse {
                stage = UpgradeStage.FAILED
                "Upgrade gagal: ${SecretRedact.redact(it.message ?: "?")} " +
                    "Snapshot rollback tersedia." to false
            }
        }

    private fun submitBuild(
        backend: String, zipFile: File, hash: String
    ): Pair<String, Boolean> = runCatching {
        val body = zipFile.readBytes()
            .toRequestBody("application/zip".toMediaType())
        val req = Request.Builder().url("$backend/build")
            .header("X-Hermes-Sha256", hash)
            .post(body).build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                prefs().edit().putString(
                    "upgrade_detail",
                    "Build terkirim: ${text.take(500)}"
                ).apply()
                "Paket terkirim ke backend build. Status: ${text.take(500)}" to true
            } else {
                "Backend build menolak HTTP ${resp.code}: ${text.take(300)}" to false
            }
        }
    }.getOrElse {
        "Backend build tidak terjangkau (${it.message})." to false
    }

    /** Unduh APK hasil build + verifikasi hash & versi paket. */
    suspend fun downloadAndVerifyApk(
        url: String, expectedSha256: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        stage = UpgradeStage.VERIFY
        runCatching {
            val req = Request.Builder().url(url).build()
            val bytes = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download APK HTTP ${resp.code}")
                resp.body?.bytes() ?: error("APK kosong")
            }
            if (bytes.size > 300 * 1024 * 1024) error("APK terlalu besar.")
            val hash = ArtifactHash.sha256(bytes)
            if (expectedSha256.isNotBlank() &&
                !ArtifactHash.matches(bytes, expectedSha256)
            ) {
                stage = UpgradeStage.FAILED
                return@withContext "Verifikasi gagal: SHA-256 APK $hash " +
                    "tidak cocok dengan yang diharapkan." to false
            }
            val sharedDir = File(context.filesDir, "shared_apks").apply { mkdirs() }
            val apk = File(sharedDir, "hermes-upgrade.apk")
            apk.writeBytes(bytes)
            val info = context.packageManager.getPackageArchiveInfo(
                apk.absolutePath, 0
            ) ?: error("File bukan APK valid.")
            prefs().edit()
                .putString("upgrade_apk_path", apk.absolutePath)
                .putString(
                    "upgrade_artifact",
                    "${apk.name} ${info.packageName} v${info.versionName} sha256=$hash"
                ).apply()
            stage = UpgradeStage.READY
            runtime.audit("upgrade_apk_verified", "$hash ${info.versionName}")
            "APK terverifikasi: ${info.packageName} v${info.versionName}, " +
                "${bytes.size} byte, SHA-256 $hash. " +
                "Tekan Pasang di Agent Hub → Upgrade Diri (installer Android, izin user)." to true
        }.getOrElse {
            stage = UpgradeStage.FAILED
            "Verifikasi APK gagal: ${it.message}" to false
        }
    }

    /** Intent installer Android; user yang memutuskan pasang. */
    fun installIntent(): Intent? {
        val path = prefs().getString("upgrade_apk_path", "").orEmpty()
        val apk = File(path)
        if (path.isBlank() || !apk.isFile) return null
        val uri = id.sukiapps.hermes.ApkShareProvider.uriFor(apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
