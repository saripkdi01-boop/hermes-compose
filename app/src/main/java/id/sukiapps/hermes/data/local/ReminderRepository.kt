package id.sukiapps.hermes.data.local

import id.sukiapps.hermes.data.work.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Repository Pengingat (tab ④ di Layar Agen).
 * Setiap tambah/hapus menjadwalkan ulang notifikasi via ReminderScheduler
 * (WorkManager). Sinkron dari todo.md idempotent via (title, date, time).
 */
@Singleton
class ReminderRepository @Inject constructor(
    private val dao: AppDao,
    private val todoSync: TodoSync,
    private val scheduler: ReminderScheduler
) {
    fun reminders(): Flow<List<ReminderEntity>> = dao.reminders()

    suspend fun add(
        title: String,
        kind: String,
        date: String,
        time: String,
        source: String = "manual"
    ): Long {
        val t = title.trim()
        if (t.isEmpty() || date.isBlank()) return -1L
        val id = try {
            dao.insertReminder(
                ReminderEntity(
                    title = t,
                    kind = if (kind == "harian") "harian" else "sekali",
                    date = date,
                    time = time.ifBlank { "09:00" },
                    source = source
                )
            )
        } catch (e: Exception) {
            return -1L
        }
        scheduler.scheduleAll()
        return id
    }

    suspend fun update(r: ReminderEntity) {
        try {
            dao.updateReminder(r)
        } catch (e: Exception) {
            return
        }
        scheduler.scheduleAll()
    }

    suspend fun delete(id: Long) {
        try {
            dao.deleteReminder(id)
        } catch (e: Exception) {
            return
        }
        scheduler.scheduleAll()
    }

    suspend fun setDone(id: Long, done: Boolean) {
        try {
            val all = dao.pendingReminders()
            val r = all.firstOrNull { it.id == id } ?: return
            dao.updateReminder(r.copy(done = if (done) 1 else 0))
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /**
     * todo.md → reminders (idempotent). Baris bertanggal "@yyyy-MM-dd HH:mm"
     * yang belum ada (by title+date+time) di-insert dengan source="todo".
     */
    suspend fun syncFromTodo() {
        try {
            for (d in todoSync.datedLines()) {
                if (dao.reminderExists(d.title, d.date, d.time) == 0) {
                    dao.insertReminder(
                        ReminderEntity(
                            title = d.title,
                            kind = "sekali",
                            date = d.date,
                            time = d.time,
                            source = "todo"
                        )
                    )
                }
            }
            scheduler.scheduleAll()
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /** Dipakai Worker + saat app dibuka: kembalikan yang jatuh tempo. */
    suspend fun dueNow(nowMs: Long): List<ReminderEntity> {
        return try {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date(nowMs))
            val hm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(java.util.Date(nowMs))
            dao.pendingReminders().filter { r ->
                !r.date.isBlank() && (r.date < today || (r.date == today && r.time <= hm))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
