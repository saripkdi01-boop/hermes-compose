package id.sukiapps.hermes.data.bridge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import id.sukiapps.hermes.domain.bridge.Bridge

/** Notifikasi balasan Zoro + dedup id, dipakai UI, layanan latar, cadangan. */
object BridgeNotifier {
    const val CHANNEL = "jembatan_zoro"

    /** true bila balasan ini baru (belum pernah dinotifikasi). */
    fun markSeenIfNew(ctx: Context, msg: Bridge.Message): Boolean {
        if (msg.direction != "dari_zoro") return false
        val prefs = ctx.getSharedPreferences("bridge", Context.MODE_PRIVATE)
        val seen = prefs.getStringSet("seen_reply_ids", emptySet()) ?: emptySet()
        if (msg.id in seen) return false
        prefs.edit().putStringSet("seen_reply_ids",
            (seen + msg.id).toList().takeLast(200).toSet()).apply()
        return true
    }

    fun notifyReply(ctx: Context, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(
            CHANNEL, "Jembatan Zoro", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(8765, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Balasan dari Zoro")
            .setContentText(text.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.take(500)))
            .setAutoCancel(true).build())
    }

    /** Notifikasi seketika hanya untuk balasan yang belum pernah dilihat. */
    fun notifyIfNew(ctx: Context, msg: Bridge.Message) {
        if (markSeenIfNew(ctx, msg)) notifyReply(ctx, msg.text)
    }
}
