package id.sukiapps.hermes.data.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v11 — Penjadwal kerja latar: Morning Brief (F4) & Laporan Mingguan (F5).
 *
 * - Brief pagi: periodik 24 jam, start berikutnya jam 07:00 waktu lokal
 *   (flex 1 jam — sesuai spec "07.00 waktu lokal, flex 1j"). Bila 07:00
 *   hari ini sudah lewat, mulai besok.
 * - Laporan mingguan: periodik 7 hari, start Minggu berikutnya jam 20:00
 *   (flex 1 jam).
 *
 * Keduanya unique work (UPDATE): penjadwalan ulang tidak menumpuk.
 * Panggil schedule*() saat: app start (HermesApp), toggle brief diaktifkan,
 * dan setelah reboot (WorkManager me-restore unique periodic work otomatis
 * selama tidak di-cancel — tidak perlu BOOT_COMPLETED receiver).
 */
@Singleton
class WorkScheduler @Inject constructor(
    @ApplicationContext private val ctx: Context
) {

    companion object {
        const val MORNING_BRIEF_WORK = "morning_brief_v11"
        const val WEEKLY_REPORT_WORK = "weekly_report_v11"
    }

    /** Jadwalkan brief pagi harian 07:00 (flex 1 jam). */
    fun scheduleMorningBrief() {
        runCatching {
            val delay = delayUntilNext(hour = 7, minute = 0)
            val req = PeriodicWorkRequestBuilder<MorningBriefWorker>(
                24, TimeUnit.HOURS,
                1, TimeUnit.HOURS // flex 1 jam
            ).setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                MORNING_BRIEF_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }

    /** Batalkan brief pagi (saat toggle dimatikan). */
    fun cancelMorningBrief() {
        runCatching {
            WorkManager.getInstance(ctx).cancelUniqueWork(MORNING_BRIEF_WORK)
        }
    }

    /** Jadwalkan laporan mingguan tiap Minggu 20:00 (flex 1 jam). */
    fun scheduleWeeklyReport() {
        runCatching {
            val delay = delayUntilNextWeekly(
                day = DayOfWeek.SUNDAY, hour = 20, minute = 0
            )
            val req = PeriodicWorkRequestBuilder<WeeklyReportWorker>(
                7, TimeUnit.DAYS,
                1, TimeUnit.HOURS // flex 1 jam
            ).setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                WEEKLY_REPORT_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }

    /** Batalkan laporan mingguan. */
    fun cancelWeeklyReport() {
        runCatching {
            WorkManager.getInstance(ctx).cancelUniqueWork(WEEKLY_REPORT_WORK)
        }
    }

    /** Durasi hingga jam HH:MM berikutnya (hari ini atau besok). */
    private fun delayUntilNext(hour: Int, minute: Int): Duration {
        val now = LocalDateTime.now()
        var next = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** Durasi hingga [day] jam HH:MM berikutnya (minggu ini atau depan). */
    private fun delayUntilNextWeekly(day: DayOfWeek, hour: Int, minute: Int): Duration {
        val now = LocalDateTime.now()
        var next = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        var daysAhead = (day.value - now.dayOfWeek.value + 7) % 7
        if (daysAhead == 0 && !next.isAfter(now)) daysAhead = 7
        next = next.plusDays(daysAhead.toLong())
        return Duration.between(now, next)
    }
}
