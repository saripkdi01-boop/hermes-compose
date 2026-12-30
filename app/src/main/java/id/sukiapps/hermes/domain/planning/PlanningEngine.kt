package id.sukiapps.hermes.domain.planning

import id.sukiapps.hermes.domain.tools.ToolRisk

/**
 * Mesin planning plan→execute→verify (putaran 2, 30 Des 2026).
 * Aman terbatas: rencana selalu terlihat user sebelum jalan;
 * langkah READ_ONLY boleh otomatis; WRITE/SENSITIVE wajib izin
 * (PermissionGate di lapisan pemanggil — engine hanya menandai dan
 * menolak menjalankan tanpa persetujuan yang diteruskan pemanggil);
 * tiap langkah diverifikasi; batas langkah & budget keras.
 */
enum class StepStatus { PENDING, RUNNING, DONE, FAILED, SKIPPED, NEEDS_APPROVAL }

data class PlanStep(
    val id: Int,
    val title: String,
    val action: String,          // mis. web_fetch:<url> | search:<q> | note:<teks>
    val risk: ToolRisk = ToolRisk.READ_ONLY,
    val status: StepStatus = StepStatus.PENDING,
    val result: String = "",
    val verified: Boolean = false
)

data class AgentPlan(
    val goal: String,
    val steps: List<PlanStep>,
    val maxSteps: Int = 8,
    val budgetChars: Int = 24_000
) {
    fun validate(): String? = when {
        goal.isBlank() -> "Tujuan kosong."
        steps.isEmpty() -> "Rencana tanpa langkah."
        steps.size > maxSteps -> "Langkah melebihi batas $maxSteps."
        steps.any { it.title.isBlank() || it.action.isBlank() } ->
            "Ada langkah tanpa judul/aksi."
        else -> null
    }

    fun render(): String = buildString {
        append("Tujuan: $goal\n")
        steps.forEach { s ->
            append("${s.id}. [${s.status}] ${s.title} (${s.risk})")
            if (s.result.isNotBlank()) append(" → ${s.result.take(160)}")
            if (s.verified) append(" ✓terverifikasi")
            append("\n")
        }
    }
}

object PlanBuilder {
    private val URL = Regex("""https?://[^\s)]+""")

    /**
     * Bangun rencana deterministik dari tujuan user.
     * URL di tujuan → langkah web_fetch; kata riset/cari → search;
     * selalu ditutup langkah verifikasi + ringkasan.
     */
    fun fromGoal(goal: String): AgentPlan {
        val g = goal.trim()
        val steps = ArrayList<PlanStep>()
        var id = 1
        val urls = URL.findAll(g).map { it.value }.distinct().take(3).toList()
        for (u in urls) {
            steps += PlanStep(id++, "Ambil halaman $u", "web_fetch:$u")
        }
        val lower = g.lowercase()
        if (listOf("riset", "cari", "search", "bandingkan", "terbaru")
                .any { lower.contains(it) } || urls.isEmpty()
        ) {
            steps += PlanStep(id++, "Cari sumber: ${g.take(60)}", "search:$g")
        }
        if (listOf("tulis", "buat file", "simpan", "kirim", "push", "deploy")
                .any { lower.contains(it) }
        ) {
            steps += PlanStep(
                id++, "Aksi tulis (butuh izin): ${g.take(60)}",
                "write:$g", ToolRisk.WRITE
            )
        }
        steps += PlanStep(id++, "Verifikasi hasil terhadap tujuan", "verify:$g")
        steps += PlanStep(id, "Ringkasan akhir bersitasi", "summarize:$g")
        return AgentPlan(g, steps.take(8))
    }
}

/** Eksekutor langkah disediakan lapisan data/UI. */
fun interface StepExecutor {
    suspend fun execute(step: PlanStep): String
}

object PlanningEngine {
    /**
     * Jalankan rencana. [approve] dipanggil untuk langkah non-read-only;
     * bila menolak → langkah SKIPPED, tidak pernah dipaksa.
     * Verifikasi: hasil non-kosong & dalam budget; langkah verify
     * memeriksa ada hasil langkah sebelumnya.
     */
    suspend fun run(
        plan: AgentPlan,
        executor: StepExecutor,
        approve: suspend (PlanStep) -> Boolean
    ): AgentPlan {
        plan.validate()?.let { err ->
            return plan.copy(steps = plan.steps.map { s ->
                s.copy(status = StepStatus.FAILED, result = err)
            })
        }
        var spent = 0
        val out = ArrayList<PlanStep>()
        for (step in plan.steps) {
            if (spent > plan.budgetChars) {
                out += step.copy(status = StepStatus.SKIPPED,
                    result = "Budget terlampaui.")
                continue
            }
            if (step.risk != ToolRisk.READ_ONLY) {
                val ok = runCatching { approve(step) }.getOrDefault(false)
                if (!ok) {
                    out += step.copy(status = StepStatus.SKIPPED,
                        result = "Ditolak user — tidak dijalankan.")
                    continue
                }
            }
            val result = runCatching { executor.execute(step) }
                .getOrElse { e -> "ERROR: ${e.message?.take(200)}" }
            spent += result.length
            val verified = when {
                result.startsWith("ERROR:") -> false
                step.action.startsWith("verify:") ->
                    out.any { it.status == StepStatus.DONE && it.result.isNotBlank() }
                else -> result.isNotBlank()
            }
            out += step.copy(
                status = if (result.startsWith("ERROR:"))
                    StepStatus.FAILED else StepStatus.DONE,
                result = result.take(4_000),
                verified = verified
            )
        }
        return plan.copy(steps = out)
    }
}
