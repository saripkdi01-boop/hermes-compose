package id.sukiapps.hermes.data.notif

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.MainActivity
import id.sukiapps.hermes.domain.ChatErrors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Code87: notifikasi aktivitas chat composer seperti Muse.
 * Pengguna bisa kerja di aplikasi lain; hambatan/persetujuan/respon/
 * gagal/selesai/progres tetap muncul di notification bar dan ketuk
 * notifikasi kembali ke titik hambatannya (deep link route).
 * Channel terpisah: persetujuan (HIGH), respon/selesai, gagal (HIGH),
 * progres job (LOW, ongoing, diperbarui tanpa spam).
 * Aksi setuju/tolak TIDAK dari notifikasi: ketuk membuka aplikasi dan
 * keputusan tetap lewat PermissionGate + audit.
 * Best-effort: tanpa izin POST_NOTIFICATIONS diam saja.
 */
@Singleton
class ExecNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context
) {
    @Volatile private var lastProgressAt = 0L
    @Volatile private var lastProgressText = ""

    fun notifyExec(title: String, text: String) = notifyProgress(title, text)

    fun notifyDone(title: String, text: String) {
        cancelProgress()
        post(ID_DONE, CH_RESPONSE, title, text)
    }

    fun notifyError(title: String, text: String) {
        cancelProgress()
        post(ID_ERROR, CH_FAILED, title, text, high = true)
    }

    fun notifyApproval(title: String, text: String) =
        post(ID_APPROVAL, CH_APPROVAL, title, text, high = true)

    fun notifyActivity(title: String, text: String) =
        post(ID_ACTIVITY, CH_RESPONSE, title, text)

    /** Progres ongoing; throttle agar tidak spam. */
    fun notifyProgress(title: String, text: String, percent: Int = -1) {
        val now = System.currentTimeMillis()
        if (text == lastProgressText && now - lastProgressAt < 5_000) return
        if (now - lastProgressAt < 1_500 && percent < 0) return
        lastProgressAt = now
        lastProgressText = text
        post(ID_PROGRESS, CH_PROGRESS, title, text, ongoing = true, percent = percent)
    }

    fun cancelProgress() {
        runCatching {
            ctx.getSystemService(NotificationManager::class.java)?.cancel(ID_PROGRESS)
        }
        lastProgressText = ""
    }

    private fun post(
        id: Int, channel: String, title: String, text: String,
        high: Boolean = false, ongoing: Boolean = false, percent: Int = -1
    ) {
        runCatching {
            val dir = java.io.File(ctx.filesDir, "hermes-runtime"); dir.mkdirs()
            java.io.File(dir, "activity.jsonl").appendText(
                org.json.JSONObject().put("at", System.currentTimeMillis())
                    .put("id", id).put("channel", channel)
                    .put("title", title.take(80))
                    .put("text", ChatErrors.sanitize(text).take(300)).toString() + "\n"
            )
        }
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            ensureChannels(nm)
            val intent = Intent(ctx, MainActivity::class.java).apply {
                putExtra("hermes_route", "chat")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title.take(80))
                .setContentText(ChatErrors.sanitize(text).take(120))
                .setStyle(NotificationCompat.BigTextStyle()
                    .bigText(ChatErrors.sanitize(text).take(500)))
                .setContentIntent(pi)
                .setPriority(
                    if (high) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT
                )
                .setAutoCancel(!ongoing)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(ongoing)
            if (percent in 0..100) builder.setProgress(100, percent, false)
            else if (ongoing) builder.setProgress(0, 0, true)
            nm.notify(id, builder.build())
        } catch (e: Exception) {
            // Notifikasi tidak boleh menggagalkan chat.
        }
    }

    private fun ensureChannels(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val defs = listOf(
            Triple(CH_APPROVAL, "Persetujuan Hermes", NotificationManager.IMPORTANCE_HIGH),
            Triple(CH_RESPONSE, "Respon & selesai", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_FAILED, "Gagal / hambatan", NotificationManager.IMPORTANCE_HIGH),
            Triple(CH_PROGRESS, "Progres job", NotificationManager.IMPORTANCE_LOW)
        )
        for ((id, name, importance) in defs) {
            if (nm.getNotificationChannel(id) == null) {
                nm.createNotificationChannel(NotificationChannel(id, name, importance).apply {
                    description = when (id) {
                        CH_APPROVAL -> "Hermes menunggu izinmu sebelum menjalankan aksi"
                        CH_RESPONSE -> "Respons selesai saat kamu di aplikasi lain"
                        CH_FAILED -> "Eksekusi gagal atau terhambat, perlu perhatian"
                        else -> "Progres pekerjaan latar Hermes"
                    }
                })
            }
        }
    }

    companion object {
        const val CH_APPROVAL = "hermes_persetujuan"
        const val CH_RESPONSE = "hermes_respon"
        const val CH_FAILED = "hermes_gagal"
        const val CH_PROGRESS = "hermes_progres"
        private const val ID_PROGRESS = 4101
        private const val ID_DONE = 4102
        private const val ID_ERROR = 4103
        private const val ID_APPROVAL = 4104
        private const val ID_ACTIVITY = 4105
    }
}
