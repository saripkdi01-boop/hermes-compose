package id.sukiapps.hermes.util

import android.Manifest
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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v11 TIER 1 — F2 Approval Queue.
 * NotificationChannel "Persetujuan" (POST_NOTIFICATIONS, HIGH).
 * Dipakai ApprovalGate saat P meminta izin menjalankan aksi — bekerja
 * bahkan saat aplikasi di background (berbeda dengan PermissionGate
 * dialog yang butuh foreground).
 *
 * Tap notifikasi → buka MainActivity dengan action OPEN_APPROVALS;
 * layar Persetujuan menampilkan antrean pending_actions.
 */
@Singleton
class ApprovalNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context
) {
    companion object {
        const val CHANNEL_ID = "persetujuan"
        const val CHANNEL_NAME = "Persetujuan"
        const val ACTION_OPEN_APPROVALS = "id.sukiapps.hermes.OPEN_APPROVALS"
        const val EXTRA_PENDING_ID = "pending_action_id"
    }

    private fun manager(): NotificationManager =
        ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager().getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager().createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "P meminta izin sebelum menjalankan aksi (Termux, Telegram, GitHub, tool)"
                }
            )
        }
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Tampilkan notifikasi persetujuan. id notifikasi = id pending_actions
     * (unik per permintaan) sehingga banyak antrean tidak saling menimpa.
     */
    fun notifyPending(pendingId: Long, category: String, title: String, detail: String) {
        if (!canPost()) return
        ensureChannel()
        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = ACTION_OPEN_APPROVALS
            putExtra(EXTRA_PENDING_ID, pendingId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            pendingId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val label = when (category) {
            "termux" -> "Termux"
            "telegram" -> "Telegram"
            "github" -> "GitHub"
            "file_jiwa" -> "File jiwa"
            else -> "Tool"
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("P minta izin ($label): $title")
            .setContentText(detail.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail.take(500)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager().notify(pendingId.toInt(), n)
    }

    /** Hapus notifikasi setelah user memutuskan di layar Persetujuan. */
    fun cancel(pendingId: Long) {
        runCatching { manager().cancel(pendingId.toInt()) }
    }
}
