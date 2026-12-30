package id.sukiapps.hermes.data.bridge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.MainActivity
import id.sukiapps.hermes.domain.bridge.Bridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service ringan: langganan SSE jembatan saat aplikasi
 * di latar, balasan Zoro dinotifikasi seketika. Satu koneksi HTTP
 * lokal, tanpa polling. WorkManager 15 menit hanya cadangan.
 */
class BridgeRealtimeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        startForegroundWithNotification()
        if (job?.isActive != true) {
            job = scope.launch {
                val prefs = getSharedPreferences("bridge", MODE_PRIVATE)
                val port = prefs.getInt("port", Bridge.DEFAULT_PORT)
                val token = runCatching {
                    KeyVault.getSecret(this@BridgeRealtimeService, Bridge.TOKEN_SECRET)
                }.getOrNull().orEmpty()
                BridgeClient.events(port, token, prefs.getLong("last_event_at", 0),
                    onState = { },
                    onMessage = { msg ->
                        prefs.edit().putLong("last_event_at",
                            maxOf(prefs.getLong("last_event_at", 0), msg.at)).apply()
                        BridgeNotifier.notifyIfNew(this@BridgeRealtimeService, msg)
                    })
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(
            BridgeNotifier.CHANNEL, "Jembatan Zoro",
            NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, BridgeRealtimeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val notif = NotificationCompat.Builder(this, BridgeNotifier.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Jembatan Zoro: auto-respon aktif")
            .setContentText("Balasan Zoro masuk seketika (real-time).")
            .setContentIntent(open)
            .addAction(0, "Matikan", stop)
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(8766, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(8766, notif)
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        const val ACTION_STOP = "id.sukiapps.hermes.BRIDGE_STOP"
        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx,
            Intent(ctx, BridgeRealtimeService::class.java))
        fun stop(ctx: Context) = ctx.stopService(
            Intent(ctx, BridgeRealtimeService::class.java))
    }
}
