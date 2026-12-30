package id.sukiapps.hermes.data.local

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Repository Sasaran. Setiap mutasi (tambah/ubah/hapus/toggle)
 * langsung disinkronkan ke todo.md (dua arah; baca: TodoSync).
 * goals ↔ memory: memory.md tetap ditulis MemoryWriter seperti sekarang.
 */
@Singleton
class GoalRepository @Inject constructor(
    private val dao: AppDao,
    private val todoSync: TodoSync,
    private val activity: id.sukiapps.hermes.data.agent.ActivityLogger
) {
    fun goals(): Flow<List<GoalEntity>> = dao.goals()

    suspend fun addGoal(title: String, note: String, group: String): Long {
        val t = title.trim()
        if (t.isEmpty()) return -1L
        val id = dao.insertGoal(
            GoalEntity(
                title = t,
                note = note.trim(),
                group = group.trim().ifBlank { "Lainnya" }
            )
        )
        syncTodo()
        try {
            activity.log(
                title = "Sasaran dibuat",
                snippet = t.take(80),
                icon = "goal"
            )
        } catch (e: Exception) {
            // Best-effort.
        }
        return id
    }

    suspend fun toggleDone(id: Long, done: Boolean) {
        dao.setGoalDone(id, done)
        syncTodo()
    }

    suspend fun updateGoal(id: Long, title: String, note: String, group: String) {
        val g = dao.goalById(id) ?: return
        dao.updateGoal(
            g.copy(
                title = title.trim().ifBlank { g.title },
                note = note.trim(),
                group = group.trim().ifBlank { g.group }
            )
        )
        syncTodo()
    }

    suspend fun moveGoal(id: Long, group: String) {
        dao.moveGoal(id, group.trim().ifBlank { "Lainnya" })
        syncTodo()
    }

    /** "Tunda" = pindah ke grup "Ditunda". */
    suspend fun snoozeGoal(id: Long) = moveGoal(id, "Ditunda")

    suspend fun deleteGoal(id: Long) {
        val g = dao.goalById(id)
        dao.deleteGoal(id)
        syncTodo()
        try {
            activity.log(
                title = "Sasaran dihapus",
                snippet = g?.title?.take(80).orEmpty(),
                icon = "goal"
            )
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /** todo.md → DB (idempotent: cocokkan by judul+grup; hanya tambah yang baru). */
    suspend fun refreshFromTodo() {
        val lines = todoSync.todoToGoals()
        if (lines.isEmpty()) return
        val existing = dao.goalsOnce().map { it.title to it.group }.toSet()
        var changed = false
        for (l in lines) {
            if ((l.title to l.group) !in existing) {
                dao.insertGoal(
                    GoalEntity(
                        title = l.title,
                        note = l.note,
                        group = l.group,
                        done = l.done
                    )
                )
                changed = true
            }
        }
        if (changed) syncTodo()
    }

    private suspend fun syncTodo() {
        try {
            todoSync.goalsToTodo(dao.goalsOnce())
        } catch (e: Exception) {
            // Sync best-effort — DB tetap sumber utama.
        }
    }
}
