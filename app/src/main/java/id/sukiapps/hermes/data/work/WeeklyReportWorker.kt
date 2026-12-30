package id.sukiapps.hermes.data.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ChatRepository
import id.sukiapps.hermes.util.ReflectionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v11 F5 — Laporan mingguan: tiap Minggu 20:00 waktu lokal.
 *
 * Membaca insights.md 7 hari terakhir → rangkum via
 * ReflectionHelper.generateWeeklyReport (template deterministik, maks
 * 300 kata, arsip rotasi 8) → kirim sebagai Notification + tulis ke
 * percakapan terakhir sebagai pesan asisten ber-prefix "[LAPORAN
 * MINGGUAN] " (konsisten dengan prefix brief pagi).
 *
 * Offline-first: 100% lokal, tanpa LLM, tanpa jaringan.
 */
class WeeklyReportWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                applicationContext, WeeklyReportEntryPoint::class.java
            )
            if (!ep.prefs().notifMaster) return@withContext Result.success()

            val report = ReflectionHelper.generateWeeklyReport(applicationContext)

            BriefNotifier.show(
                applicationContext,
                "📊 Laporan Mingguan",
                report
            )

            runCatching {
                val convs = ep.chatRepository().allConversationsOnce()
                val last = convs.firstOrNull()
                if (last != null) {
                    ep.chatRepository().addMessage(
                        last.id, "assistant", "$WEEKLY_PREFIX$report"
                    )
                    ep.chatRepository().touch(last.id)
                }
            }

            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        /** Prefix penanda pesan laporan — konsisten dengan BRIEF_PREFIX. */
        const val WEEKLY_PREFIX = "[LAPORAN MINGGUAN] "
    }
}

/** EntryPoint untuk WeeklyReportWorker (tanpa HiltWorker). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WeeklyReportEntryPoint {
    fun chatRepository(): ChatRepository
    fun prefs(): AppPrefs
}
