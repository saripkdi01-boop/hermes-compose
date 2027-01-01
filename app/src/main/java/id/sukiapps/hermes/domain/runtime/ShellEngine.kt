package id.sukiapps.hermes.domain.runtime

import java.io.File

/**
 * Code84 shell_run advanced: pipeline terstruktur, bukan string bebas.
 * Parser memecah perintah jadi tahap-tahap allowlist yang masing-masing
 * diperiksa PermissionGate + klasifikasi risiko Rust. Operator penyembunyi
 * perintah (; & > < ` $() newline) ditolak; hanya pipa | yang sah.
 */
object ShellEngine {
    val READ = setOf("ls","cat","pwd","echo","wc","head","tail","grep","find","sort","uniq","cut","tr","rev","date","stat","du","basename","dirname")
    val WRITE = setOf("mkdir","touch","cp","mv")
    val BUILTIN = setOf("cd","export","unset","env","history","jobs","reset")
    val ALLOW = READ + WRITE + BUILTIN

    data class Stage(val argv: List<String>) {
        val cmd get() = argv.firstOrNull().orEmpty()
        val write get() = cmd in WRITE
    }
    data class Plan(val stages: List<Stage>, val error: String? = null) {
        val ok get() = error == null && stages.isNotEmpty()
        /** 0 rendah, 1 sedang, 2 tinggi — cermin shell_stage_risk Rust. */
        val risk get() = stages.maxOfOrNull { stageRisk(it.cmd) } ?: 0
    }

    fun stageRisk(cmd: String): Int = when {
        cmd in READ || cmd in BUILTIN -> 0
        cmd in WRITE -> 1
        else -> 2
    }

    /** Tokenisasi menghormati kutip tunggal/ganda; $ dan backtick ditolak. */
    fun tokenize(s: String): List<String>? {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var q: Char? = null; var has = false
        for (c in s) {
            when {
                q != null -> if (c == q) q = null else cur.append(c)
                c == '\'' || c == '"' -> { q = c; has = true }
                c == '$' || c == '`' || c == '\\' -> return null
                c.isWhitespace() -> if (has || cur.isNotEmpty()) { out += cur.toString(); cur.clear(); has = false }
                else -> cur.append(c)
            }
        }
        if (q != null) return null
        if (has || cur.isNotEmpty()) out += cur.toString()
        return out
    }

    fun parse(command: String): Plan {
        val raw = command.trim()
        if (raw.isEmpty()) return Plan(emptyList(), "Perintah kosong.")
        if (raw.any { it in ";&><\n\r" } || raw.contains("$(") || raw.contains("||") || raw.contains("&&"))
            return Plan(emptyList(), "Shell ditolak: operator ; & > < && || dan substitusi tidak diizinkan, hanya pipa | antar tahap allowlist.")
        // Pecah pipa di luar kutip.
        val parts = mutableListOf<String>(); val cur = StringBuilder(); var q: Char? = null
        for (c in raw) {
            when {
                q != null -> { cur.append(c); if (c == q) q = null }
                c == '\'' || c == '"' -> { q = c; cur.append(c) }
                c == '|' -> { parts += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
        }
        parts += cur.toString()
        if (parts.size > 6) return Plan(emptyList(), "Shell ditolak: maksimal 6 tahap pipeline.")
        val stages = mutableListOf<Stage>()
        for (p in parts) {
            val argv = tokenize(p.trim()) ?: return Plan(emptyList(), "Shell ditolak: kutip tidak tertutup atau karakter dolar/backtick/backslash terlarang.")
            if (argv.isEmpty()) return Plan(emptyList(), "Shell ditolak: tahap pipeline kosong.")
            if (argv[0] !in ALLOW) return Plan(emptyList(), "Shell ditolak: '${argv[0]}' bukan allowlist (${ALLOW.sorted().joinToString("/")}).")
            if (argv.any { it.startsWith("-") && it.length > 12 }) return Plan(emptyList(), "Shell ditolak: flag mencurigakan.")
            stages += Stage(argv)
        }
        return Plan(stages)
    }

    /** Semua argumen mirip path wajib tetap di dalam sandbox. */
    fun pathsInsideSandbox(plan: Plan, sandbox: File, cwd: File): String? {
        val base = sandbox.canonicalFile
        for (st in plan.stages) for (a in st.argv.drop(1)) {
            if (a.startsWith("-") || a.contains("=") && st.cmd == "export") continue
            if (a.contains("/") || a == ".." || a.startsWith("~")) {
                val f = if (a.startsWith("/")) File(a) else File(cwd, a)
                val canon = runCatching { f.canonicalFile }.getOrNull() ?: return "Path tidak valid: $a"
                if (!canon.path.startsWith(base.path)) return "Shell ditolak: path '$a' keluar sandbox Hermes."
            }
        }
        return null
    }

    /** Pratinjau dampak: file dibaca/ditulis per tahap. */
    fun preview(plan: Plan, cwd: File): String {
        val lines = plan.stages.mapIndexed { i, st ->
            val paths = st.argv.drop(1).filter { !it.startsWith("-") }
            val kind = when { st.write -> "TULIS"; st.cmd in BUILTIN -> "SESI"; else -> "BACA" }
            "Tahap ${i + 1} [$kind risiko ${stageRisk(st.cmd)}] ${st.argv.joinToString(" ")}" +
                if (paths.isEmpty()) "" else " → " + paths.joinToString(", ") { File(cwd, it).path }
        }
        return "Pratinjau shell (${plan.stages.size} tahap, risiko maks ${plan.risk}, cwd ${cwd.path}):\n" + lines.joinToString("\n")
    }
}
