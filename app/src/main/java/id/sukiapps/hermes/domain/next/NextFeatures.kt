package id.sukiapps.hermes.domain.next

/** Fitur draft berikutnya (30 Des 2026): logika murni teruji. */
object NextFeatures {
    data class Reminder(val text: String, val delayMinutes: Long)

    /** "ingatkan beli semen 30 menit lagi" / "ingatkan rapat jam 19:30" */
    fun parseReminder(input: String, nowMinutesOfDay: Int): Reminder? {
        val t = input.trim()
        if (!t.lowercase().startsWith("ingatkan")) return null
        val body = t.removePrefix("ingatkan").removePrefix("Ingatkan").trim()
        Regex("""(\d+)\s*menit lagi""").find(body)?.let { m ->
            val text = body.removeRange(m.range).trim().trim(',', ' ')
            return Reminder(text.ifBlank { "Pengingat" },
                m.groupValues[1].toLong().coerceIn(1, 10080))
        }
        Regex("""jam\s*(\d{1,2})[:.](\d{2})""").find(body)?.let { m ->
            val target = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
            var delay = target - nowMinutesOfDay
            if (delay <= 0) delay += 24 * 60
            val text = body.removeRange(m.range).trim().trim(',', ' ')
            return Reminder(text.ifBlank { "Pengingat" }, delay.toLong())
        }
        return null
    }

    /** File relay satu .txt siap tempel ke Claude/Gemini. */
    fun relayText(title: String, soul: String, memory: String,
                  todo: String, lastChat: String): String = buildString {
        appendLine("# RELAY HERMES — $title")
        appendLine("Satu file teks. Tempel utuh ke model tujuan.")
        appendLine("\n## soul.md\n").appendLine(soul.take(4000))
        appendLine("\n## memory.md\n").appendLine(memory.take(4000))
        appendLine("\n## todo.md\n").appendLine(todo.take(2000))
        appendLine("\n## Percakapan terakhir\n").appendLine(lastChat.take(8000))
    }

    fun dailySummary(todo: String, traceCount: Int, skillCount: Int): String {
        val active = todo.lineSequence()
            .filter { it.trimStart().startsWith("- [ ]") }
            .map { it.trim().removePrefix("- [ ]").trim() }.take(5).toList()
        return buildString {
            append("Ringkasan harian Hermes. ")
            append(if (active.isEmpty()) "Tidak ada tugas aktif di todo. "
                else "Tugas aktif: ${active.joinToString("; ")}. ")
            append("Aktivitas tercatat $traceCount, skill terinstall $skillCount.")
        }
    }

    const val SEARXNG_START_CMD =
        "cd ~/searxng && . venv/bin/activate && python searx/webapp.py"
    const val SEARXNG_STOP_CMD = "pkill -f searx/webapp.py"
    const val OFFLINE_BASE = "http://127.0.0.1:8080/v1"
}
