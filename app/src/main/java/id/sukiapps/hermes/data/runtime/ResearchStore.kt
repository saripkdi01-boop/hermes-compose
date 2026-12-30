package id.sukiapps.hermes.data.runtime

import android.content.Context
import id.sukiapps.hermes.domain.runtime.ArtifactHash
import id.sukiapps.hermes.domain.runtime.ResearchCore
import id.sukiapps.hermes.domain.runtime.ResearchRow
import id.sukiapps.hermes.domain.runtime.SandboxGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * v7.4 koleksi sumber per proyek riset: URL, kutipan, catatan,
 * tabel hasil, snapshot teks+hash — persisten lokal filesDir.
 */
class ResearchStore(context: Context, private val runtime: HermesRuntime) {
    private val dir: File get() = File(runtime.rootDir, "research")

    private fun projectFile(project: String): File {
        dir.mkdirs()
        return File(dir, SandboxGuard.safeSlug(project) + ".json")
    }

    fun load(project: String): List<ResearchRow> {
        val f = projectFile(project)
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("rows") ?: JSONArray()
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                ResearchRow(
                    name = o.optString("name"),
                    developer = o.optString("developer"),
                    location = o.optString("location"),
                    price = o.optString("price"),
                    units = o.optString("units"),
                    source = o.optString("source"),
                    checkedAt = o.optLong("checked_at"),
                    status = o.optString("status", "BELUM_TERVERIFIKASI"),
                    note = o.optString("note")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(project: String, rows: List<ResearchRow>) {
        val arr = JSONArray(ResearchCore.dedupe(rows).map { r ->
            JSONObject().put("name", r.name).put("developer", r.developer)
                .put("location", r.location).put("price", r.price)
                .put("units", r.units).put("source", r.source)
                .put("checked_at", r.checkedAt).put("status", r.status)
                .put("note", r.note)
        })
        projectFile(project).writeText(
            JSONObject().put("project", project).put("rows", arr).toString()
        )
    }

    fun setStatus(project: String, source: String, status: String) {
        save(project, load(project).map {
            if (it.source == source) it.copy(status = status) else it
        })
    }

    /**
     * Ambil banyak URL satu per satu (batas 10, kegagalan per URL
     * terisolasi), ekstrak baris terstruktur, simpan ke proyek.
     */
    suspend fun collect(
        project: String, urlsText: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val urls = ResearchCore.parseUrls(urlsText)
        if (urls.isEmpty()) {
            return@withContext "Tidak ada URL valid. Tempel daftar URL " +
                "http/https, satu per baris." to false
        }
        val rows = ArrayList<ResearchRow>()
        val failures = ArrayList<String>()
        for (url in urls) {
            val result = runtime.browserExtract(url)
            if (!result.second) {
                failures += "$url — ${result.first.take(160)}"
                continue
            }
            val title = result.first.lineSequence()
                .firstOrNull { it.startsWith("Judul:") }
                ?.removePrefix("Judul:")?.trim().orEmpty()
            rows += ResearchCore.extractHousing(title, result.first, url)
            saveSnapshot(project, url, result.first)
        }
        val merged = ResearchCore.dedupe(load(project) + rows)
        save(project, merged)
        runtime.audit("research_collect", "$project ${rows.size}/${urls.size}")
        buildString {
            appendLine("Riset '$project': ${rows.size} sumber berhasil, " +
                "${failures.size} gagal dari ${urls.size} URL.")
            if (failures.isNotEmpty()) {
                appendLine("Gagal per URL:")
                failures.forEach { appendLine("- $it") }
            }
            appendLine("Semua baris BELUM_TERVERIFIKASI sampai diperiksa manual.")
            appendLine()
            append(ResearchCore.toMarkdown(merged))
        } to rows.isNotEmpty()
    }

    private fun snapshotFile(project: String, url: String): File {
        val snapDir = File(dir, "snapshots").apply { mkdirs() }
        val key = ArtifactHash.sha256(url.toByteArray()).take(16)
        return File(snapDir, SandboxGuard.safeSlug(project) + "-$key.json")
    }

    fun saveSnapshot(project: String, url: String, text: String) {
        snapshotFile(project, url).writeText(
            JSONObject().put("url", url)
                .put("at", System.currentTimeMillis())
                .put("sha256", ArtifactHash.sha256(text.toByteArray()))
                .put("text", text.take(100_000)).toString()
        )
    }

    /** Periksa ulang URL, bandingkan snapshot, sorot perubahan. */
    suspend fun recheck(
        project: String, url: String
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val file = snapshotFile(project, url)
        val old = if (file.isFile) {
            runCatching { JSONObject(file.readText()) }.getOrNull()
        } else null
        val result = runtime.browserExtract(url)
        if (!result.second) return@withContext result
        val newHash = ArtifactHash.sha256(result.first.toByteArray())
        if (old == null) {
            saveSnapshot(project, url, result.first)
            return@withContext "Snapshot pertama disimpan untuk $url " +
                "(sha256 ${newHash.take(12)}…). Periksa ulang nanti untuk diff." to true
        }
        if (old.optString("sha256") == newHash) {
            return@withContext "Tidak ada perubahan halaman sejak snapshot " +
                "terakhir: $url" to true
        }
        val diff = ResearchCore.diffSnapshot(
            old.optString("text"), result.first
        )
        saveSnapshot(project, url, result.first)
        buildString {
            appendLine("Halaman berubah: $url")
            appendLine("Baris baru/berubah (harga/stok di atas):")
            if (diff.isEmpty()) appendLine("- (perubahan format saja)")
            diff.forEach { appendLine("- $it") }
        } to true
    }

    fun export(project: String, format: String): Pair<String, Boolean> {
        val rows = load(project)
        if (rows.isEmpty()) return "Proyek '$project' belum punya baris riset." to false
        val isCsv = format.lowercase() == "csv"
        val content = if (isCsv) ResearchCore.toCsv(rows)
        else ResearchCore.toMarkdown(rows)
        dir.mkdirs()
        val file = File(
            dir, SandboxGuard.safeSlug(project) + if (isCsv) ".csv" else ".md"
        )
        file.writeText(content)
        return "Ekspor ${format.uppercase()} tersimpan: ${file.name} " +
            "(${file.length()} byte, ${rows.size} baris)\n\n$content" to true
    }
}
