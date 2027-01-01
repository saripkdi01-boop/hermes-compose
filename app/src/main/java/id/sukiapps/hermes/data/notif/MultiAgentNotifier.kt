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
import id.sukiapps.hermes.MainActivity
import id.sukiapps.hermes.domain.ChatErrors

/**
 * code78 — Notifikasi multiagent/Jaringan Hermes.
 * Channel terpisah per kategori, ketuk membuka layar terkait,
 * broadcast banyak balasan digabung satu ringkasan (anti-spam),
 * on/off per kategori di Pengaturan → Notifikasi.
 */
enum class NotifCategory(val channel: String, val label: String, val prefKey: String) {
    MULTIAGENT("hermes_multiagent", "Multiagent", "notif_multiagent"),
    ACTIVITY("hermes_activity", "Aktivitas jaringan", "notif_activity"),
    QUOTA("hermes_quota", "Kuota", "notif_quota"),
    APPROVAL("hermes_approval", "Izin", "notif_approval")
}

object NotifGrouping {
    /** Satu notifikasi ringkasan untuk banyak balasan broadcast. */
    fun broadcastSummary(count: Int, agents: List<String>): Pair<String, String> {
        val names = agents.distinct()
        return if (count <= 1) {
            "Balasan agen masuk" to "${names.firstOrNull() ?: "Agen"} membalas di inbox Hermes."
        } else {
            "$count balasan agen masuk" to
                "Broadcast dijawab ${names.size} agen: ${names.take(4).joinToString(", ")}" +
                if (names.size > 4) " dan lainnya." else "."
        }
    }
    fun quotaWarning(label: String, usedPct: Int): Pair<String, String> =
        "Kuota mendekati habis" to "$label sudah $usedPct% terpakai. Cek Multiagent → Kontak."
    fun shouldNotifyQuota(previousPct: Int?, newPct: Int?): Boolean =
        // code79: Rust core, fallback Kotlin perilaku sama.
        id.sukiapps.hermes.domain.core.HermesCoreNative
            .quotaShouldNotify(previousPct, newPct)
}

object MultiAgentNotifier {
    const val EXTRA_ROUTE = "hermes_route"
    const val EXTRA_TAB = "hermes_multi_tab"

    fun enabled(ctx: Context, category: NotifCategory): Boolean =
        ctx.getSharedPreferences("hermes_notif", Context.MODE_PRIVATE)
            .getBoolean(category.prefKey, true)

    fun setEnabled(ctx: Context, category: NotifCategory, on: Boolean) {
        ctx.getSharedPreferences("hermes_notif", Context.MODE_PRIVATE)
            .edit().putBoolean(category.prefKey, on).apply()
    }

    fun notify(
        ctx: Context, category: NotifCategory, id: Int,
        title: String, text: String, tab: String = "jaringan",
        badge: Int = 0, high: Boolean = false
    ) {
        try {
            if (!enabled(ctx, category)) return
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(category.channel) == null) {
                val channel = NotificationChannel(
                    category.channel, category.label,
                    if (high) NotificationManager.IMPORTANCE_HIGH
                    else NotificationManager.IMPORTANCE_DEFAULT
                )
                runCatching {
                    val resId = ctx.resources.getIdentifier(
                        "hermes_premium", "raw", ctx.packageName
                    )
                    if (resId != 0) channel.setSound(
                        android.net.Uri.parse(
                            "android.resource://" + ctx.packageName + "/" + resId
                        ),
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(
                                android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION
                            ).build()
                    )
                }
                nm.createNotificationChannel(channel)
            }
            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_ROUTE, "multiagent")
                putExtra(EXTRA_TAB, tab)
            }
            val pending = PendingIntent.getActivity(
                ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(ctx, category.channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title.take(80))
                .setContentText(ChatErrors.sanitize(text).take(140))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(ChatErrors.sanitize(text).take(500))
                )
                .setContentIntent(pending)
                .setNumber(badge.coerceAtLeast(0))
                .setPriority(
                    if (high) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT
                )
                .setAutoCancel(true)
                .build()
            nm.notify(id, notif)
        } catch (e: Exception) {
            // Notifikasi tidak boleh menggagalkan alur utama.
        }
    }

    fun broadcastDone(ctx: Context, count: Int, agents: List<String>, badge: Int) {
        val (title, text) = NotifGrouping.broadcastSummary(count, agents)
        notify(ctx, NotifCategory.MULTIAGENT, 4201, title, text, "pesan", badge)
    }
    fun shareReceived(ctx: Context, from: String, kind: String, title: String, badge: Int) =
        notify(ctx, NotifCategory.ACTIVITY, 4202,
            "$from membagikan $kind", title, "jaringan", badge)
    fun quota(ctx: Context, label: String, usedPct: Int) {
        val (title, text) = NotifGrouping.quotaWarning(label, usedPct)
        notify(ctx, NotifCategory.QUOTA, 4203, title, text, "kontak")
    }
    fun approval(ctx: Context, text: String) =
        notify(ctx, NotifCategory.APPROVAL, 4204,
            "Menunggu izin Kapten", text, "pesan", high = true)
    fun relayFailed(ctx: Context, agent: String, error: String) =
        notify(ctx, NotifCategory.MULTIAGENT, 4205,
            "Relay gagal setelah retry", "$agent: $error", "pesan")
    fun syncResult(ctx: Context, ok: Boolean, message: String) =
        notify(ctx, NotifCategory.ACTIVITY, 4206,
            if (ok) "Sync selesai" else "Sync gagal", message, "profil")
    fun teamDone(ctx: Context, mode: String, badge: Int) =
        notify(ctx, NotifCategory.MULTIAGENT, 4207,
            "Tugas tim selesai", "Mode $mode selesai, hasil di inbox.", "pesan", badge)
}
