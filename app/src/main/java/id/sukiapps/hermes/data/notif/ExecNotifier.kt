package id.sukiapps.hermes.data.notif

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.domain.ChatErrors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifikasi eksekusi (dipulihkan 30 Des 2026 — tree lokal kehilangan
 * paket ini sementara ChatViewModel mereferensikannya).
 *
 * Best-effort: tanpa izin POST_NOTIFICATIONS (API 33+) diam saja,
 * tidak pernah menggagalkan alur chat. Isi disensor + dipotong agar
 * prompt/respons penuh tidak bocor ke layar kunci.
 */
@Singleton
class ExecNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context
) {
    fun notifyExec(title: String, text: String) = post(ID_EXEC, title, text)
    fun notifyDone(title: String, text: String) = post(ID_DONE, title, text)
    fun notifyError(title: String, text: String) = post(ID_ERROR, title, text)
    fun notifyApproval(title: String, text: String) = post(ID_APPROVAL, title, text)

    private fun post(id: Int, title: String, text: String) {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL, "Eksekusi Hermes",
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
            val notif = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title.take(80))
                .setContentText(ChatErrors.sanitize(text).take(120))
                .setAutoCancel(true)
                .build()
            nm.notify(id, notif)
        } catch (e: Exception) {
            // Notifikasi tidak boleh menggagalkan chat.
        }
    }

    companion object {
        private const val CHANNEL = "hermes_exec"
        private const val ID_EXEC = 4101
        private const val ID_DONE = 4102
        private const val ID_ERROR = 4103
        private const val ID_APPROVAL = 4104
    }
}
