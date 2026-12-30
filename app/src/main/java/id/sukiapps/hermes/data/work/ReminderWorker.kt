package id.sukiapps.hermes.data.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ReminderEntity
import id.sukiapps.hermes.data.local.ReminderRepository

/**
 * v10 — Worker pengecekan pengingat (jalan tiap 15 menit via WorkManager).
 *
 * TANPA Hilt (@HiltWorker butuh hilt-work yang tidak dipakai) — dependensi
 * diambil lewat [ReminderWorkerEntryPoint]. Notifikasi didelegasikan ke
 * [ReminderNotifier] agar dipakai bersama oleh scheduler manual.
 */
class ReminderWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        return try {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                applicationContext, ReminderWorkerEntryPoint::class.java
            )
            if (!ep.prefs().notifMaster) return Result.success()
            val due = ep.reminderRepository().dueNow(System.currentTimeMillis())
            due.forEach { ReminderNotifier.showReminder(applicationContext, it) }
            Result.success()
        } catch (e: Exception) {
            Result.failure()
        }
    }
}

/** EntryPoint untuk ReminderWorker (tanpa HiltWorker). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderWorkerEntryPoint {
    fun reminderRepository(): ReminderRepository
    fun prefs(): AppPrefs
}

/**
 * Penampil notifikasi pengingat — dipakai Worker DAN ReminderScheduler.
 *
 * Pengaman ganda:
 * 1. Hormati prefs.notifMaster (false → tidak tampil).
 * 2. Deduplikasi: satu reminder dinotifikasi ulang maksimal tiap 12 jam
 *    (pengingat "harian"/yang belum ditandai selesai tidak spam tiap
 *    15 menit). Status done TIDAK diubah di sini — itu hak user.
 * 3. Android 13+: hanya tampil bila izin POST_NOTIFICATIONS diberikan.
 */
object ReminderNotifier {

    private const val CHANNEL_ID = "pengingat"
    private const val CHANNEL_NAME = "Pengingat"
    private const val DEDUP_MS = 12L * 60 * 60 * 1000
    private const val SYS_PREFS = "agent_sys"

    fun showReminder(ctx: Context, r: ReminderEntity) {
        try {
            val prefs = entryPrefs(ctx)
            if (!prefs.notifMaster) return

            val lastKey = "rem_last_${r.id}"
            val last = ctx.getSharedPreferences(SYS_PREFS, Context.MODE_PRIVATE)
                .getLong(lastKey, 0L)
            if (System.currentTimeMillis() - last < DEDUP_MS) return

            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    ctx, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            ensureChannel(ctx)
            val nm =
                ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(r.title)
                .setContentText("Pengingat · ${r.time.ifBlank { "--:--" }}")
                .setAutoCancel(true)
                .build()
            nm.notify(("hermes_rem_${r.id}").hashCode(), notif)

            ctx.getSharedPreferences(SYS_PREFS, Context.MODE_PRIVATE)
                .edit().putLong(lastKey, System.currentTimeMillis()).apply()
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    private fun entryPrefs(ctx: Context): AppPrefs {
        return try {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                ctx.applicationContext, ReminderWorkerEntryPoint::class.java
            )
            ep.prefs()
        } catch (e: Exception) {
            // Fallback non-Hilt (mis. konteks test): baca langsung.
            AppPrefs(ctx.applicationContext)
        }
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }
}
