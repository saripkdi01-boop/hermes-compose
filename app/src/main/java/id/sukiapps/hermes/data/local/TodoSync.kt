package id.sukiapps.hermes.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.agent.AgentFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Sinkronisasi dua arah goals ↔ todo.md, plus ekstraksi pengingat
 * dari baris todo yang bertanggal.
 *
 * todo.md adalah source of truth berbasis file (filesDir/agent/todo.md,
 * dikelola AgentFiles). Format:
 *   ## Nama Grup
 *   - [ ] Judul tugas
 *   - [x] Tugas selesai
 *   - [ ] Judul @2026-10-18 09:00   ← baris bertanggal → pengingat
 *
 * goals ↔ memory: memory.md tetap ditulis MemoryWriter seperti sekarang
 * (tidak diubah di sini).
 */
@Singleton
class TodoSync @Inject constructor(
    @ApplicationContext private val ctx: Context
) {
    private val datePat = Regex("@(\\d{4}-\\d{2}-\\d{2})(?:\\s+(\\d{1,2}:\\d{2}))?")

    /** Tulis seluruh goals DB → todo.md (dikelompokkan per group). */
    suspend fun goalsToTodo(goals: List<GoalEntity>) = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        sb.appendLine("# Todo Hermes")
        sb.appendLine()
        val byGroup = goals.groupBy { it.group.ifBlank { "Lainnya" } }
        for ((group, items) in byGroup) {
            sb.appendLine("## $group")
            for (g in items) {
                val box = if (g.done) "x" else " "
                val note = if (g.note.isNotBlank()) " — ${g.note}" else ""
                sb.appendLine("- [$box] ${g.title}$note")
            }
            sb.appendLine()
        }
        AgentFiles.write(ctx, AgentFiles.TODO, sb.toString().trimEnd() + "\n")
    }

    /** Baca todo.md → daftar (title, note, group, done). */
    suspend fun todoToGoals(): List<TodoLine> = withContext(Dispatchers.IO) {
        val out = mutableListOf<TodoLine>()
        var group = "Lainnya"
        val text = AgentFiles.read(ctx, AgentFiles.TODO)
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("## ") -> {
                    group = line.removePrefix("## ").trim().ifBlank { "Lainnya" }
                }
                line.startsWith("- [ ] ") || line.startsWith("- [x] ") -> {
                    val done = line.startsWith("- [x] ")
                    var rest = line.removePrefix("- [ ] ").removePrefix("- [x] ")
                    // Buang penanda tanggal untuk judul goal.
                    rest = datePat.replace(rest, "").trim()
                    val parts = rest.split(" — ", limit = 2)
                    out.add(
                        TodoLine(
                            title = parts[0].trim(),
                            note = parts.getOrNull(1)?.trim().orEmpty(),
                            group = group,
                            done = done
                        )
                    )
                }
            }
        }
        out.filter { it.title.isNotBlank() }
    }

    /** Ekstrak baris bertanggal → (title, date yyyy-MM-dd, time HH:mm). */
    suspend fun datedLines(): List<DatedLine> = withContext(Dispatchers.IO) {
        val out = mutableListOf<DatedLine>()
        val text = AgentFiles.read(ctx, AgentFiles.TODO)
        for (raw in text.lines()) {
            val line = raw.trim()
            if (!line.startsWith("- [ ] ") && !line.startsWith("- [x] ")) continue
            val m = datePat.find(line) ?: continue
            val title = datePat.replace(
                line.removePrefix("- [ ] ").removePrefix("- [x] "), ""
            ).trim()
            if (title.isBlank()) continue
            val time = m.groupValues[2].ifBlank { "09:00" }
            out.add(DatedLine(title, m.groupValues[1], time))
        }
        out
    }

    /** Path file todo.md (untuk referensi eksternal). */
    fun todoFile(): File = File(AgentFiles.dir(ctx), AgentFiles.TODO)

    data class TodoLine(
        val title: String,
        val note: String,
        val group: String,
        val done: Boolean
    )

    data class DatedLine(
        val title: String,
        val date: String,
        val time: String
    )
}
