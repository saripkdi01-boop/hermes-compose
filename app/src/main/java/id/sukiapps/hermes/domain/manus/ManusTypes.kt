package id.sukiapps.hermes.domain.manus

/**
 * Tipe domain agen (Manus) — dipulihkan 30 Des 2026.
 *
 * Tree lokal kehilangan paket ini sementara UI chat
 * (ManusInChat/ManusChatSummary/ChatCards) masih mereferensikannya,
 * sehingga aplikasi tidak bisa di-compile. File ini hanya memuat
 * TIPE DATA yang benar-benar dipakai UI tersebut, dengan hitungan
 * jujur (langkah persiapan tidak dihitung sebagai hasil).
 * Mesin eksekusi agen TIDAK dibuat ulang di sini — tidak ada klaim
 * agen berjalan; produsen AgentTask tetap tanggung jawab lapisan
 * agen yang terpisah.
 */

enum class StepStatus { PENDING, RUNNING, DONE, FAILED, BLOCKED, SKIPPED }

enum class TaskStatus {
    IDLE, PLANNING, RUNNING, WAITING_PERMISSION, PAUSED, VERIFYING,
    COMPLETED, PARTIAL, FAILED, CANCELLED, STOPPED;

    val isActive: Boolean
        get() = this in setOf(PLANNING, RUNNING, WAITING_PERMISSION, PAUSED, VERIFYING)
}

/** Referensi satu pemanggilan tool pada sebuah langkah. */
data class ToolCallRef(
    val name: String,
    val argsSummary: String = ""
) {
    fun summary(): String =
        if (argsSummary.isBlank()) name else "$name($argsSummary)"
}

data class AgentStep(
    val id: String = "",
    val title: String,
    val status: StepStatus = StepStatus.PENDING,
    val output: String? = null,
    /** Langkah persiapan (snapshot/riset) — bukan hasil. */
    val isPreparation: Boolean = false,
    val tool: ToolCallRef? = null,
    val startedAt: Long = 0L
)

/** Permintaan izin satu langkah sensitif (kartu persetujuan di chat). */
data class PermissionRequest(
    val tool: ToolCallRef,
    val risk: String,
    val reason: String,
    val targets: List<String> = emptyList(),
    val rollback: String? = null
)

data class AgentTask(
    val id: String = "",
    val goal: String,
    val status: TaskStatus = TaskStatus.IDLE,
    val steps: List<AgentStep> = emptyList(),
    val planLabel: String = "",
    val isFallbackPlan: Boolean = false,
    val stopReason: String? = null,
    val partialReason: String? = null,
    val missingItems: List<String> = emptyList(),
    val verificationEvidence: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Token terpakai menurut provider; null = tidak dilaporkan. */
    val usageTokens: Int? = null
) {
    val preparationCount: Int get() = steps.count { it.isPreparation }
    val resultStepCount: Int get() = steps.count { !it.isPreparation }
    val resultDoneCount: Int
        get() = steps.count { !it.isPreparation && it.status == StepStatus.DONE }
    val isFinished: Boolean get() = !status.isActive && status != TaskStatus.IDLE
    val progress: Float
        get() = if (resultStepCount == 0) 0f
        else resultDoneCount.toFloat() / resultStepCount.toFloat()

    /** Baris usage jujur: asli bila ada, null bila provider diam. */
    fun usageLine(): String? =
        usageTokens?.let { "Usage: $it token (dilaporkan provider)" }
}
