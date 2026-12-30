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
import id.sukiapps.hermes.data.local.ChatRepository
import id.sukiapps.hermes.data.local.ReminderEntity
import id.sukiapps.hermes.data.local.ReminderRepository
import id.sukiapps.hermes.data.local.TodoSync
import id.sukiapps.hermes.util.ReflectionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v11 F4 — Morning Brief: ringkasan proaktif 1x sehari (07:00 waktu lokal).
 *
 * Isi: pengingat jatuh tempo hari ini + tugas todo belum selesai +
 * 1 ide dari insights.md (F5). Dirakit sebagai markdown maks 400 kata,
 * dikirim sebagai Notification DAN ditulis ke percakapan terakhir sebagai
 * pesan asisten ber-prefix "[BRIEF PAGI] " (bukan pesan user — tidak
 * dihitung sebagai pesan user, bisa di-reply-quote seperti pesan biasa).
 *
 * Offline-first: semua sumber data lokal (Room + filesDir). Server/kabar
 * yang mati → bagian itu dilewati dengan catatan, brief tetap keluar.
 * Gagal total → Result.failure (WorkManager retry sesuai backoff).
 */
class MorningBriefWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                applicationContext, MorningBriefEntryPoint::class.java
            )
            val prefs = ep.prefs()
            if (!prefs.notifMaster || !prefs.briefPagi) return@withContext Result.success()

            // 1. Pengingat jatuh tempo (hari ini & yang terlewat belum done).
            val due: List<ReminderEntity> = runCatching {
                ep.reminderRepository().dueNow(System.currentTimeMillis())
            }.getOrDefault(emptyList())

            // 2. Todo belum selesai (dari todo.md via TodoSync).
            val todos: List<TodoSync.TodoLine> = runCatching {
                ep.todoSync().todoToGoals().filter { !it.done }
            }.getOrDefault(emptyList())

            // 3. Satu ide dari insights (F5); tidak ada → lewati dengan catatan.
            val idea: String? = runCatching {
                ReflectionHelper.getRecentInsights(applicationContext, 7).firstOrNull()
            }.getOrNull()

            val brief = buildBrief(due, todos, idea)

            // Notifikasi (hormati izin POST_NOTIFICATIONS di Android 13+).
            BriefNotifier.show(applicationContext, "🌅 Brief Pagi", brief)

            // Tulis ke percakapan terakhir sebagai pesan asisten.
            runCatching { insertToLastChat(ep.chatRepository(), brief) }

            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    /**
     * Rakit markdown brief, maks 400 kata. Bagian yang datanya kosong
     * dilewati — kecuali semuanya kosong (tetap kirim sapaan singkat).
     */
    private fun buildBrief(
        due: List<ReminderEntity>,
        todos: List<TodoSync.TodoLine>,
        idea: String?
    ): String {
        val sb = StringBuilder()
        sb.appendLine("🌅 Selamat pagi!")
        sb.appendLine()
        if (due.isNotEmpty()) {
            sb.appendLine("📌 Pengingat hari ini (${due.size}):")
            due.take(5).forEach { r ->
                val when_ = listOf(r.date, r.time).filter { it.isNotBlank() }
                    .joinToString(" ")
                sb.appendLine("- ${r.title}${if (when_.isNotBlank()) " · $when_" else ""}")
            }
            if (due.size > 5) sb.appendLine("- …dan ${due.size - 5} lainnya")
            sb.appendLine()
        }
        val open = todos.take(5)
        if (open.isNotEmpty()) {
            sb.appendLine("✅ Tugas terbuka (${todos.size}):")
            open.forEach { t -> sb.appendLine("- ${t.title}") }
            if (todos.size > 5) sb.appendLine("- …dan ${todos.size - 5} lainnya")
            sb.appendLine()
        }
        if (idea != null) {
            sb.appendLine("💡 Ide hari ini:")
            sb.appendLine("> $idea")
            sb.appendLine()
        } else {
            sb.appendLine("_Belum ada ide tercatat minggu ini — ngobrol saja, Hermes mencatat otomatis._")
            sb.appendLine()
        }
        if (due.isEmpty() && todos.isEmpty() && idea == null) {
            sb.appendLine("Hari ini kosong — waktu yang bagus untuk mulai satu hal kecil. 🚀")
        }
        // Cap 400 kata.
        return sb.toString().split(Regex("\\s+")).take(400).joinToString(" ")
    }

    /** Tulis brief ke percakapan terakhir (skip bila belum ada percakapan). */
    private suspend fun insertToLastChat(repo: ChatRepository, brief: String) {
        val convs = repo.allConversationsOnce()
        val last = convs.firstOrNull() ?: return
        repo.addMessage(last.id, "assistant", "$BRIEF_PREFIX$brief")
        repo.touch(last.id)
    }

    companion object {
        /** Prefix penanda pesan brief — filter minimal tanpa kolom DB baru. */
        const val BRIEF_PREFIX = "[BRIEF PAGI] "
    }
}

/** EntryPoint untuk MorningBriefWorker (tanpa HiltWorker). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MorningBriefEntryPoint {
    fun reminderRepository(): ReminderRepository
    fun todoSync(): TodoSync
    fun chatRepository(): ChatRepository
    fun prefs(): AppPrefs
}

/**
 * Notifikasi brief/weekly — dipakai MorningBriefWorker & WeeklyReportWorker.
 * Hormati: prefs.notifMaster, izin POST_NOTIFICATIONS (API 33+).
 */
object BriefNotifier {
    private const val CHANNEL_ID = "brief_hermes"
    private const val CHANNEL_NAME = "Brief Hermes"

    fun show(ctx: Context, title: String, body: String) {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    ctx, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) return
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body.take(200))
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .build()
            nm.notify(("hermes_brief_${title}").hashCode(), notif)
        } catch (e: Exception) {
            // Best-effort.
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
