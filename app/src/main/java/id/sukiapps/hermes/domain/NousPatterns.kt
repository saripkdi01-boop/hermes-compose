package id.sukiapps.hermes.domain

/**
 * Code89 item 27 — pola arsitektur Nous Research Hermes Agent (MIT),
 * diadopsi sebagai pola, BUKAN salin kode:
 * memori terbatas terkurasi, skill ditulis agen + curator,
 * pencarian sesi (FTS bila tersedia, fallback skor kata),
 * toolset per platform, gateway, cron bahasa alami,
 * delegasi auto-tolak destruktif.
 */
object NousPatterns {
    /** Memori terkurasi terbatas: potong per entri, total dibatasi,
     *  entri terbaru menang, duplikat dibuang. */
    fun curateMemory(
        entries: List<String>, maxEntries: Int = 50,
        maxCharsEach: Int = 500, maxTotal: Int = 12_000
    ): List<String> {
        val seen = HashSet<String>(); val out = ArrayList<String>()
        var total = 0
        for (e in entries.asReversed()) {
            val t = e.trim().take(maxCharsEach)
            if (t.isEmpty() || !seen.add(t.lowercase())) continue
            if (total + t.length > maxTotal) break
            out.add(t); total += t.length
            if (out.size >= maxEntries) break
        }
        return out.asReversed()
    }

    /** Curator skill agen: nama aman, deskripsi wajib, ukuran dibatasi,
     *  pola destruktif ditolak. */
    fun curateSkill(name: String, description: String, body: String): String? {
        if (!Regex("[a-z0-9][a-z0-9-]{2,60}").matches(name)) return "Nama skill tidak aman."
        if (description.trim().length < 10) return "Deskripsi skill terlalu pendek."
        if (body.length > 20_000) return "Isi skill terlalu besar."
        if (isDestructive(body)) return "Skill mengandung pola destruktif, ditolak curator."
        return null
    }

    /** Delegasi auto-tolak destruktif. */
    fun isDestructive(text: String): Boolean {
        val t = text.lowercase()
        return listOf("rm -rf", "format ", "hapus semua", "delete all",
            "drop table", "truncate", "wipe", "factory reset",
            "uninstall", "matikan keamanan", "disable security",
            "bypass izin", "tanpa izin").any { it in t }
    }

    /** Toolset per platform/edisi. */
    fun toolsetFor(platform: String, developer: Boolean): Set<String> {
        val base = setOf("web_search", "web_fetch", "calculator",
            "current_time", "memory_recall", "python_run")
        val dev = setOf("shell_run", "self_upgrade_plan",
            "account_switch", "browser_backend")
        return when (platform.lowercase()) {
            "android" -> if (developer) base + dev else base
            "telegram", "whatsapp" -> base - "python_run"
            else -> base
        }
    }

    /** Cron bahasa alami ID/EN -> cron 5-field, null bila tak dikenali.
     *  Contoh: "setiap hari jam 7:30", "tiap senin jam 8",
     *  "every day at 07:30", "every monday 8:00", "setiap jam". */
    fun naturalCron(text: String): String? {
        val t = text.lowercase().trim()
        if (t in listOf("setiap jam", "every hour", "tiap jam")) return "0 * * * *"
        val time = Regex("(\\d{1,2})[:.](\\d{2})").find(t)
        val hourOnly = Regex("(?:jam|at|pukul)\\s*(\\d{1,2})(?!\\d)").find(t)
        val hour = time?.groupValues?.get(1)?.toIntOrNull()
            ?: hourOnly?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val minute = time?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (hour !in 0..23 || minute !in 0..59) return null
        val days = mapOf("minggu" to 0, "senin" to 1, "selasa" to 2,
            "rabu" to 3, "kamis" to 4, "jumat" to 5, "sabtu" to 6,
            "sunday" to 0, "monday" to 1, "tuesday" to 2,
            "wednesday" to 3, "thursday" to 4, "friday" to 5,
            "saturday" to 6)
        val dow = days.entries.firstOrNull { it.key in t }?.value
        return if (dow != null) "$minute $hour * * $dow"
        else "$minute $hour * * *"
    }

    /** Skor pencarian sesi fallback (FTS5 SQLite dipakai bila tabel
     *  tersedia di lapisan DB; skor ini untuk ranking hasil). */
    fun sessionScore(query: String, text: String): Int {
        val q = query.lowercase().split(Regex("\\s+"))
            .filter { it.length > 2 }
        val body = text.lowercase()
        return q.sumOf { w -> body.split(w).size - 1 }
    }
}
