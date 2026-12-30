package id.sukiapps.hermes.data.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.bridge.BridgeClient
import id.sukiapps.hermes.domain.bridge.Bridge
import java.util.concurrent.TimeUnit

/** CADANGAN saja: polling 15 menit saat aplikasi mati/real-time putus.
 * Jalur utama = SSE auto-respon (BridgeClient.events + layanan latar). */
class BridgePollWorker(ctx: Context, params: WorkerParameters) :
    CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext
            .getSharedPreferences("bridge", Context.MODE_PRIVATE)
        val port = prefs.getInt("port", Bridge.DEFAULT_PORT)
        val token = runCatching {
            KeyVault.getSecret(applicationContext, Bridge.TOKEN_SECRET)
        }.getOrNull().orEmpty()
        val msgs = BridgeClient.messages(port, token).getOrNull()
            ?: return Result.retry()
        val seen = prefs.getStringSet("seen_reply_ids", emptySet()) ?: emptySet()
        val fresh = Bridge.newReplies(msgs, seen)
        if (fresh.isNotEmpty()) {
            notify(applicationContext, fresh.last().text)
            prefs.edit().putStringSet("seen_reply_ids",
                (seen + fresh.map { it.id }).toList().takeLast(200).toSet()).apply()
        }
        return Result.success()
    }

    private fun notify(ctx: Context, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(
            "jembatan_zoro", "Jembatan Zoro",
            NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(8765, NotificationCompat.Builder(ctx, "jembatan_zoro")
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Balasan dari Zoro")
            .setContentText(text.take(120))
            .setAutoCancel(true).build())
    }

    companion object {
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "bridge_poll", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<BridgePollWorker>(15, TimeUnit.MINUTES)
                    .build())
        }
    }
}
