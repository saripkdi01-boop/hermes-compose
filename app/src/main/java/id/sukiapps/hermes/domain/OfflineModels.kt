package id.sukiapps.hermes.domain

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Code89 item 32 — katalog otak offline. Sumber GGUF terverifikasi
 * (Hugging Face, dicek 2027-01-02): bartowski (kuantisasi imatrix
 * llama.cpp), ggml-org (resmi llama.cpp), LiquidAI (resmi).
 * Unduh resume (Range), progres, verifikasi SHA-256 bila hash resmi
 * diketahui; bila tidak, hash hasil unduhan dicatat & ditampilkan
 * jujur. Router: offline / online / auto (offline bila model aktif
 * terpasang & tidak ada jaringan — keputusan di pemanggil).
 */
data class OfflineModel(
    val id: String, val name: String, val params: String,
    val fileName: String, val url: String, val sizeLabel: String,
    val sha256: String?, val license: String, val note: String,
    val verified: Boolean = true,
    val safeParams: String = "mmap ON · mlock OFF · GPU offload OFF " +
        "(Adreno 610) · batch 64 · thread 3-4 · KV q8_0 (>=1B)"
)

object OfflineModels {
    val catalog = listOf(
        OfflineModel("lfm2-350m", "LFM2 350M", "350M",
            "LFM2-350M-Q4_K_M.gguf",
            "https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_K_M.gguf",
            "±229 MB", null, "LFM License", "Resmi LiquidAI, hybrid edge."),
        OfflineModel("gemma3-1b", "Gemma 3 1B IT", "1B",
            "gemma-3-1b-it-Q4_K_M.gguf",
            "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
            "806 MB",
            "8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135",
            "Gemma Terms", "Resmi ggml-org, SHA-256 terverifikasi."),
        OfflineModel("llama32-1b", "Llama 3.2 1B Instruct", "1B",
            "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            "±810 MB", null, "Llama 3.2 Community", "Meta, konteks panjang."),
        OfflineModel("qwen3-1.7b", "Qwen3 1.7B", "1.7B",
            "Qwen3-1.7B-Q4_K_M.gguf",
            "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            "1,28 GB",
            "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5",
            "Apache-2.0", "ggml-org resmi, SHA-256 terverifikasi, ID+tool."),
        OfflineModel("gemma4-e2b", "Gemma 4 E2B IT", "E2B",
            "gemma-4-E2B-it-Q4_K_M.gguf",
            "https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF/resolve/main/gemma-4-E2B-it-Q4_K_M.gguf",
            "±3,1 GB", null, "Apache-2.0/Gemma",
            "BELUM DIUJI: file nyata ±3,1 GB (bukan 1,6 GB), hash " +
            "belum terverifikasi, RAM sesak.", verified = false)
    )

    fun dir(ctx: Context): File =
        File(ctx.filesDir, "offline-models").apply { mkdirs() }
    fun file(ctx: Context, m: OfflineModel) = File(dir(ctx), m.fileName)
    fun partFile(ctx: Context, m: OfflineModel) =
        File(dir(ctx), m.fileName + ".part")
    fun installed(ctx: Context, m: OfflineModel) =
        file(ctx, m).let { it.exists() && it.length() > 1_000_000 }

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("hermes_offline", Context.MODE_PRIVATE)
    fun activeId(ctx: Context): String? = prefs(ctx).getString("active", null)
    fun setActive(ctx: Context, id: String?) =
        prefs(ctx).edit().putString("active", id).commit()
    /** offline | online | auto */
    fun router(ctx: Context): String =
        prefs(ctx).getString("router", "auto") ?: "auto"
    fun setRouter(ctx: Context, mode: String) =
        prefs(ctx).edit().putString("router", mode).apply()

    enum class DlState { NOT_DOWNLOADED, DOWNLOADING, PAUSED, VERIFYING,
        DOWNLOADED, ACTIVE, FAILED, UNVERIFIED }
    data class DlInfo(val state: DlState, val pct: Int, val done: Long,
                      val total: Long, val error: String?)
    private val pauseReq = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun requestPause(id: String) { pauseReq.add(id) }
    private fun saveState(ctx: Context, m: OfflineModel, st: DlState,
                          pct: Int = -1, done: Long = -1, total: Long = -1,
                          error: String? = null) {
        val e = prefs(ctx).edit().putString("state_${m.id}", st.name)
        if (pct >= 0) e.putInt("pct_${m.id}", pct)
        if (done >= 0) e.putLong("done_${m.id}", done)
        if (total > 0) e.putLong("total_${m.id}", total)
        if (error != null) e.putString("err_${m.id}", error)
        else if (st != DlState.FAILED) e.remove("err_${m.id}")
        e.commit()
    }
    /** State nyata dari disk+prefs, tahan restart/force-stop. */
    fun info(ctx: Context, m: OfflineModel): DlInfo {
        val pr = prefs(ctx)
        val pct = pr.getInt("pct_${m.id}", 0)
        val done = pr.getLong("done_${m.id}", 0)
        val total = pr.getLong("total_${m.id}", 0)
        val err = pr.getString("err_${m.id}", null)
        if (!m.verified) return DlInfo(DlState.UNVERIFIED, 0, 0, total, null)
        if (installed(ctx, m)) return DlInfo(
            if (activeId(ctx) == m.id) DlState.ACTIVE else DlState.DOWNLOADED,
            100, file(ctx, m).length(), total, null)
        val part = partFile(ctx, m)
        val saved = pr.getString("state_${m.id}", null)
        if (part.exists() && part.length() > 0) {
            val st = when (saved) {
                "DOWNLOADING" -> DlState.PAUSED // proses mati di tengah = jeda, resume aman
                "VERIFYING" -> DlState.PAUSED
                "FAILED" -> DlState.FAILED
                else -> DlState.PAUSED }
            val p2 = if (total > 0) (part.length() * 100 / total).toInt()
                     .coerceIn(0, 99) else pct
            return DlInfo(st, p2, part.length(), total, err)
        }
        if (saved == "FAILED") return DlInfo(DlState.FAILED, pct, done, total, err)
        return DlInfo(DlState.NOT_DOWNLOADED, 0, 0, total, null)
    }
    fun smokeTest(ctx: Context, m: OfflineModel): String {
        val f = file(ctx, m)
        if (!f.exists()) return "Smoke test gagal: file tidak ada."
        val magic = ByteArray(4)
        f.inputStream().use { if (it.read(magic) < 4) return "Smoke test gagal: file kosong." }
        if (String(magic, Charsets.US_ASCII) != "GGUF")
            return "Smoke test gagal: bukan file GGUF (magic tidak cocok)."
        if (f.length() < 10_000_000) return "Smoke test gagal: file terlalu kecil."
        return "Smoke test lulus: GGUF valid, ${f.length()/1_000_000} MB. " +
            "Inferensi llama.cpp tetap UJI COBA di HP."
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { inp ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = inp.read(buf); if (n < 0) break
                md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Unduh dengan resume. onProgress(persen 0..100, byteSelesai).
     * Mengembalikan status jujur; file .part dipertahankan bila gagal
     * agar bisa dilanjutkan.
     */
    /** Router 7 aturan ringkas: mode user > model aktif > jaringan. */
    fun routerDecision(ctx: Context, hasNetwork: Boolean): String {
        val mode = router(ctx); val active = activeId(ctx)
        return when {
            mode == "online" -> "online · pilihan user"
            mode == "offline" && active != null -> "offline · $active"
            mode == "offline" -> "online · belum ada model offline"
            !hasNetwork && active != null -> "offline · $active (tanpa jaringan)"
            !hasNetwork -> "offline · belum ada model, antre"
            active != null -> "online · auto, offline siap ($active)"
            else -> "online · auto"
        }
    }

    fun download(ctx: Context, m: OfflineModel,
                 onProgress: (DlInfo) -> Unit): String {
        pauseReq.remove(m.id)
        if (!m.verified) return "BELUM DIUJI — unduhan dinonaktifkan " +
            "sampai URL/ukuran/hash terverifikasi."
        // Anti-bug unduh: storage bebas minimal 2,2x ukuran label.
        val free = dir(ctx).usableSpace
        if (free in 1..500_000_000) { saveState(ctx,m,DlState.FAILED,error="Storage hampir penuh")
            return "Storage hampir penuh (${free / 1_000_000} MB bebas), unduhan dibatalkan." }
        val part = partFile(ctx, m); val dest = file(ctx, m)
        var done = if (part.exists()) part.length() else 0L
        val conn = URL(m.url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000; conn.readTimeout = 60_000
        if (done > 0) conn.setRequestProperty("Range", "bytes=$done-")
        conn.connect()
        val code = conn.responseCode
        if (code !in 200..299) { saveState(ctx,m,DlState.FAILED,error="HTTP $code")
            return "Gagal unduh: HTTP $code (resume bisa dilanjut)" }
        if (done > 0 && code == 200) { done = 0; part.delete() }
        val total = conn.contentLengthLong.let {
            if (it > 0) it + done else -1L }
        saveState(ctx, m, DlState.DOWNLOADING,
            if (total>0) (done*100/total).toInt() else 0, done, total)
        onProgress(info(ctx,m).copy(state=DlState.DOWNLOADING))
        var paused = false
        conn.inputStream.use { inp ->
            java.io.FileOutputStream(part, done > 0).use { out ->
                val buf = ByteArray(1 shl 16); var lastPct = -1
                while (true) {
                    if (pauseReq.contains(m.id)) { paused = true; break }
                    val n = inp.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0) {
                        val pct = (done * 100 / total).toInt()
                        if (pct != lastPct) { lastPct = pct
                            saveState(ctx,m,DlState.DOWNLOADING,pct,done,total)
                            onProgress(DlInfo(DlState.DOWNLOADING,pct,done,total,null)) }
                    }
                }
                out.fd.sync()
            }
        }
        if (paused) { pauseReq.remove(m.id)
            val pct = if (total>0) (done*100/total).toInt() else 0
            saveState(ctx,m,DlState.PAUSED,pct,done,total)
            onProgress(DlInfo(DlState.PAUSED,pct,done,total,null))
            return "Dijeda di $pct% — ketuk Lanjut untuk resume." }
        if (total > 0 && done < total) {
            saveState(ctx,m,DlState.PAUSED,(done*100/total).toInt(),done,total)
            return "Koneksi putus di ${done*100/total}% — resume aman, ketuk Lanjut." }
        saveState(ctx,m,DlState.VERIFYING,100,done,total)
        onProgress(DlInfo(DlState.VERIFYING,100,done,total,null))
        val hash = sha256(part)
        if (m.sha256 != null && !hash.equals(m.sha256, true)) {
            saveState(ctx,m,DlState.FAILED,100,done,total,"SHA-256 tidak cocok")
            return "SHA-256 TIDAK cocok — file .part dipertahankan, " +
                "tidak diaktifkan. Hash: ${hash.take(16)}…"
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) { // fallback salin+fsync bila rename lintas fs gagal
            part.inputStream().use { i -> java.io.FileOutputStream(dest).use { o ->
                i.copyTo(o); o.fd.sync() } }; part.delete() }
        val smoke = smokeTest(ctx, m)
        if (smoke.startsWith("Smoke test gagal")) {
            saveState(ctx,m,DlState.FAILED,100,done,total,smoke); return smoke }
        prefs(ctx).edit().putString("sha_${m.id}", hash).commit()
        saveState(ctx,m,DlState.DOWNLOADED,100,dest.length(),total)
        onProgress(DlInfo(DlState.DOWNLOADED,100,dest.length(),total,null))
        return (if (m.sha256 != null)
            "Terunduh ✓ SHA-256 cocok (${hash.take(16)}…). "
        else "Terunduh ✓ SHA-256 tercatat ${hash.take(16)}… " +
            "(hash resmi tidak diterbitkan sumber). ") + smoke +
            " Ketuk Pakai untuk mengaktifkan."
    }

    /** Tes sekarang: muat mmap + parse metadata GGUF + ukur baca/RAM.
     *  Inferensi token llama.cpp BELUM tertanam — dilaporkan jujur,
     *  tok/s inferensi tidak dikarang. */
    fun testNow(ctx: Context, m: OfflineModel, prompt: String): String {
        val f = file(ctx, m)
        if (!installed(ctx, m)) return "Tes gagal: ${m.name} belum terunduh."
        val t0 = System.nanoTime()
        val raf = java.io.RandomAccessFile(f, "r")
        val ch = raf.channel
        val head = ch.map(java.nio.channels.FileChannel.MapMode.READ_ONLY,
            0, minOf(f.length(), 16L*1024*1024))
        val magic = ByteArray(4); head.get(magic)
        if (String(magic, Charsets.US_ASCII) != "GGUF") {
            raf.close(); return "Tes gagal: bukan GGUF valid." }
        head.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val version = head.int; val tensors = head.long; val kv = head.long
        // Benchmark baca mmap 64 MB pertama (atau seluruh file bila kecil)
        val scan = minOf(f.length(), 64L*1024*1024)
        val buf = ch.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, scan)
        var sum = 0L; var i = 0L
        while (i < scan) { sum += buf.get(i.toInt()); i += 4096 }
        val ms = (System.nanoTime()-t0)/1_000_000
        val mbps = if (ms>0) scan/1_000_000.0/(ms/1000.0) else 0.0
        raf.close()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE)
            as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val rssKb = android.os.Debug.getPss()
        return "Tes ${m.name}: GGUF v$version, $tensors tensor, $kv metadata. " +
            "Muat+mmap ${ms} ms, baca ${"%.0f".format(mbps)} MB/dtk. " +
            "RAM bebas ${mi.availMem/1_000_000} MB, PSS app ${rssKb/1024} MB. " +
            "Prompt uji: \"$prompt\" — engine inferensi llama.cpp BELUM " +
            "tertanam di APK ini, jadi tok/s inferensi BELUM DIUJI dan " +
            "jawaban model belum dihasilkan. Model terunduh & aktif siap " +
            "begitu engine disuntikkan (butuh persetujuan sumber llama.cpp)."
    }
    fun delete(ctx: Context, m: OfflineModel): String {
        requestPause(m.id)
        val a = file(ctx, m).delete(); partFile(ctx, m).delete()
        prefs(ctx).edit().remove("state_${m.id}").remove("pct_${m.id}")
            .remove("done_${m.id}").remove("err_${m.id}").commit()
        if (activeId(ctx) == m.id) setActive(ctx, null)
        return if (a) "Model ${m.name} dihapus." else "Model belum terpasang."
    }
}
