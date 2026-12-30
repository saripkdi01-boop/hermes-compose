package id.sukiapps.hermes.util

import android.content.Context
import id.sukiapps.hermes.data.agent.AgentFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * v11 F5 — Reflection loop: belajar dari percakapan.
 *
 * - insights.md: paragraf pendek bertanggal — pola perilaku user, ide
 *   tertunda, hipotesis bisnis. Ditulis setelah MemoryWriter menyimpan
 *   fakta (hook di MemoryWriter.maybeWriteBack), maks 5 baris per siklus.
 * - weekly.md: rangkuman 7 hari terakhir (template deterministik, maks
 *   300 kata), dibuat tiap Minggu 20:00 oleh WeeklyReportWorker.
 *   Arsip rotasi: filesDir/agent/weekly_archive/weekly-<tgl>.md,
 *   simpan 8 terbaru, sisanya prune.
 *
 * Kedua file tinggal di filesDir/agent/ (terdaftar di AgentFiles agar
 * bisa dibuka di editor yang sama dengan soul.md) — BUKAN tabel Room.
 * Semua fungsi best-effort: gagal diam-diam, jangan ganggu chat.
 */
object ReflectionHelper {

    /** Maks baris insight per satu panggilan append (anti sampah). */
    const val MAX_LINES_PER_CALL = 5

    /** Jumlah arsip laporan mingguan yang dipertahankan. */
    const val MAX_WEEKLY_KEEP = 8

    /** Maks kata laporan mingguan. */
    const val MAX_WEEKLY_WORDS = 300

    private val sectionPat = Regex("^##\\s*(\\d{4}-\\d{2}-\\d{2})\\s*$")

    private fun insightsFile(ctx: Context): File {
        val d = AgentFiles.dir(ctx)
        return File(d, AgentFiles.INSIGHTS)
    }

    private fun weeklyFile(ctx: Context): File {
        val d = AgentFiles.dir(ctx)
        return File(d, AgentFiles.WEEKLY)
    }

    private fun archiveDir(ctx: Context): File =
        File(AgentFiles.dir(ctx), "weekly_archive").apply { mkdirs() }

    /**
     * Tambah insight: tanggal + ≤5 baris bullet. Dipanggil SETELAH
     * MemoryWriter menulis fakta — jangan panggil dari tempat lain agar
     * tidak duplikat.
     */
    suspend fun appendInsight(ctx: Context, text: String) =
        withContext(Dispatchers.IO) {
            try {
                val lines = text.lines()
                    .map { it.trim().removePrefix("-").removePrefix("*").trim() }
                    .filter { it.length >= 4 }
                    .take(MAX_LINES_PER_CALL)
                if (lines.isEmpty()) return@withContext
                AgentFiles.seedIfNeeded(ctx)
                val date = LocalDate.now().toString()
                val block = buildString {
                    appendLine("## $date")
                    lines.forEach { appendLine("- $it") }
                    appendLine()
                }
                insightsFile(ctx).appendText(block)
            } catch (e: Exception) {
                // Best-effort.
            }
        }

    /**
     * Baca insight [days] hari terakhir sebagai daftar baris bullet
     * (tanpa header tanggal), urutan kronologis.
     */
    suspend fun getRecentInsights(ctx: Context, days: Int): List<String> =
        withContext(Dispatchers.IO) {
            try {
                AgentFiles.seedIfNeeded(ctx)
                val f = insightsFile(ctx)
                if (!f.exists()) return@withContext emptyList()
                val cutoff = LocalDate.now().minusDays(days.toLong()).toString()
                val out = mutableListOf<String>()
                var current: String? = null
                for (raw in f.readLines()) {
                    val m = sectionPat.matchEntire(raw.trim())
                    if (m != null) {
                        current = m.groupValues[1]
                        continue
                    }
                    val line = raw.trim()
                    if (line.startsWith("- ") && current != null && current >= cutoff) {
                        out.add(line.removePrefix("- ").trim())
                    }
                }
                out.filter { it.isNotEmpty() }
            } catch (e: Exception) {
                emptyList()
            }
        }

    /**
     * Rangkum 7 hari terakhir → simpan weekly.md + arsip rotasi.
     * Template deterministik (tanpa LLM — offline-safe), maks 300 kata.
     * @return isi laporan (untuk notifikasi & chat).
     */
    suspend fun generateWeeklyReport(ctx: Context): String =
        withContext(Dispatchers.IO) {
            try {
                val insights = getRecentInsights(ctx, 7)
                val today = LocalDate.now().toString()
                val since = LocalDate.now().minusDays(6).toString()
                val report = buildWeekly(today, since, insights)
                    .split(Regex("\\s+"))
                    .take(MAX_WEEKLY_WORDS)
                    .joinToString(" ")
                AgentFiles.seedIfNeeded(ctx)
                weeklyFile(ctx).writeText(report + "\n")
                // Arsip rotasi: simpan 8 terbaru.
                val arch = File(archiveDir(ctx), "weekly-$today.md")
                arch.writeText(report + "\n")
                archiveDir(ctx).listFiles()
                    ?.filter { it.name.startsWith("weekly-") && it.name.endsWith(".md") }
                    ?.sortedBy { it.name }
                    ?.dropLast(MAX_WEEKLY_KEEP)
                    ?.forEach { runCatching { it.delete() } }
                report
            } catch (e: Exception) {
                "Laporan mingguan gagal dibuat."
            }
        }

    /** Template rangkuman: hitung pola dari baris insight minggu ini. */
    private fun buildWeekly(today: String, since: String, insights: List<String>): String {
        val sb = StringBuilder()
        sb.appendLine("📊 Laporan Minggu Ini ($since s/d $today)")
        sb.appendLine()
        if (insights.isEmpty()) {
            sb.appendLine(
                "Belum ada catatan refleksi minggu ini. " +
                    "Ngobrol seperti biasa — Hermes mencatat pola penting otomatis."
            )
            return sb.toString()
        }
        sb.appendLine("${insights.size} catatan refleksi minggu ini.")
        sb.appendLine()
        val pola = insights.filter { it.contains("pola", ignoreCase = true) }.take(3)
        val ide = insights.filter {
            it.contains("ide", ignoreCase = true) ||
                it.contains("rencana", ignoreCase = true)
        }.take(3)
        val cuan = insights.filter {
            it.contains("cuan", ignoreCase = true) ||
                it.contains("bisnis", ignoreCase = true) ||
                it.contains("uang", ignoreCase = true)
        }.take(3)
        if (pola.isNotEmpty()) {
            sb.appendLine("Pola terlihat:")
            pola.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }
        if (ide.isNotEmpty()) {
            sb.appendLine("Ide tertunda:")
            ide.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }
        if (cuan.isNotEmpty()) {
            sb.appendLine("Sinyal cuan:")
            cuan.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }
        val rest = (insights - pola.toSet() - ide.toSet() - cuan.toSet()).take(5)
        if (rest.isNotEmpty()) {
            sb.appendLine("Lainnya:")
            rest.forEach { sb.appendLine("- $it") }
        }
        return sb.toString().trimEnd()
    }
}
