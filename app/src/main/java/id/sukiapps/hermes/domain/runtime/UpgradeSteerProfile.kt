package id.sukiapps.hermes.domain.runtime

import java.security.MessageDigest

/** v7.4 tambahan: upgrade diri, steering chat, profil. Murni, dites JVM. */

enum class UpgradeStage(val label: String) {
    PLAN("Rencana upgrade"), APPROVAL("Menunggu izin"),
    EXECUTE("Eksekusi upgrade"), TEST("Tes upgrade"),
    BUILD("Build upgrade"), VERIFY("Verifikasi upgrade"),
    READY("Siap pasang"), READY_TO_SEND("Siap dikirim build"),
    FAILED("Upgrade gagal"), ROLLED_BACK("Dipulihkan")
}

object UpgradeStateMachine {
    private val allowed = mapOf(
        UpgradeStage.PLAN to setOf(UpgradeStage.APPROVAL, UpgradeStage.FAILED),
        UpgradeStage.APPROVAL to setOf(UpgradeStage.EXECUTE, UpgradeStage.FAILED),
        UpgradeStage.EXECUTE to setOf(UpgradeStage.TEST, UpgradeStage.FAILED),
        UpgradeStage.TEST to setOf(
            UpgradeStage.BUILD, UpgradeStage.READY, UpgradeStage.FAILED
        ),
        UpgradeStage.BUILD to setOf(
            UpgradeStage.VERIFY, UpgradeStage.READY_TO_SEND, UpgradeStage.FAILED
        ),
        UpgradeStage.VERIFY to setOf(UpgradeStage.READY, UpgradeStage.FAILED),
        UpgradeStage.READY to setOf(UpgradeStage.ROLLED_BACK),
        UpgradeStage.READY_TO_SEND to setOf(
            UpgradeStage.BUILD, UpgradeStage.ROLLED_BACK
        ),
        UpgradeStage.FAILED to setOf(UpgradeStage.ROLLED_BACK, UpgradeStage.PLAN),
        UpgradeStage.ROLLED_BACK to setOf(UpgradeStage.PLAN)
    )

    fun canTransition(from: UpgradeStage, to: UpgradeStage): Boolean =
        to in (allowed[from] ?: emptySet())
}

data class UpgradePlan(
    val title: String,
    val kind: String, // LOCAL_TOOL | CONFIG | NATIVE_APK
    val files: List<String>,
    val risks: List<String>,
    val tests: List<String>,
    val patchCode: String = ""
) {
    fun validate(): List<String> {
        val errors = ArrayList<String>()
        if (title.isBlank() || title.length > 200) {
            errors += "Judul upgrade wajib, maks 200 karakter."
        }
        if (kind !in setOf("LOCAL_TOOL", "CONFIG", "NATIVE_APK")) {
            errors += "Jenis upgrade tidak dikenal."
        }
        if (files.any { it.contains("..") || it.startsWith("/") }) {
            errors += "Path file patch harus relatif aman."
        }
        if (patchCode.length > 200_000) errors += "Patch terlalu besar."
        return errors
    }

    fun summary(): String = buildString {
        appendLine("Rencana upgrade: $title ($kind)")
        appendLine("File/tool: " + files.joinToString(", ").ifBlank { "-" })
        appendLine("Risiko: " + risks.joinToString("; ").ifBlank { "-" })
        appendLine("Tes: " + tests.joinToString("; ").ifBlank { "-" })
        appendLine("Snapshot dibuat sebelum eksekusi; rollback tersedia. " +
            "Tidak ada silent self-modify/install.")
    }.trim()
}

object ArtifactHash {
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun matches(bytes: ByteArray, expected: String): Boolean =
        expected.isNotBlank() &&
            sha256(bytes).equals(expected.trim().lowercase(), ignoreCase = true)
}

enum class SteerMode { INTERRUPT, QUEUE, CANCEL_TASK }

/** Token generasi: hasil lama yang terlambat ditolak. */
class GenerationToken {
    @Volatile private var current = 0L
    fun next(): Long = synchronized(this) { ++current }
    fun current(): Long = current
    fun isCurrent(token: Long): Boolean = token == current
    fun invalidate(): Long = next()
}

object SteeringCore {
    /**
     * Gabungkan koreksi sela ke tugas yang sama: konteks + bukti tool
     * sukses dipertahankan, koreksi terbaru menang.
     */
    fun mergePrompt(
        original: String, correction: String,
        evidence: List<Pair<String, Boolean>>
    ): String = buildString {
        appendLine("[SELA/KOREKSI USER — tugas yang sama, konteks berkesinambungan]")
        appendLine("Tugas awal: $original")
        appendLine("Koreksi terbaru (MENANG atas instruksi lama yang bertentangan): $correction")
        val ok = evidence.filter { it.second }
        if (ok.isNotEmpty()) {
            appendLine("Hasil tool yang SUDAH selesai — pertahankan, jangan ulangi:")
            ok.forEach { appendLine("- ${it.first}") }
        }
        appendLine("Lanjutkan dari sini dan sintesis final wajib menjawab koreksi terbaru.")
    }.trim()
}

object ProfileCore {
    const val DEFAULT_NAME = "Hermes"
    const val MAX_NAME = 32

    fun validateName(name: String): List<String> {
        val n = name.trim()
        return when {
            n.isEmpty() -> listOf("Nama tidak boleh kosong.")
            n.length > MAX_NAME -> listOf("Nama maks $MAX_NAME karakter.")
            n.any { it.isISOControl() } -> listOf("Nama mengandung karakter terlarang.")
            else -> emptyList()
        }
    }

    fun normalized(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").ifBlank { DEFAULT_NAME }

    /** Mapper avatar: path kosong/rusak -> bawaan. */
    fun avatarState(path: String, fileExists: Boolean, fileBytes: Long): String =
        if (path.isNotBlank() && fileExists && fileBytes > 0) "CUSTOM" else "DEFAULT"

    // v8 pembaruan: sheet profil compact — foto terlihat, pensil membuka edit.
    const val SHEET_AVATAR_DP = 84
    const val EDIT_BADGE_DP = 28
    val EDIT_ACTIONS = listOf(
        "Ubah avatar", "Edit nama", "Reset profil", "Layar Agen"
    )
    fun toggleEdit(open: Boolean): Boolean = !open
}

object StripSize {
    /** Lebar strip dinamis mengikuti label, dibatasi proporsional. */
    fun widthDp(label: String, roundLabel: String?, screenWidthDp: Int): Int {
        val text = label.length + (roundLabel?.length ?: 0)
        val wanted = 118 + text * 6
        val cap = minOf(300, (screenWidthDp * 0.78f).toInt())
        return wanted.coerceIn(150, maxOf(150, cap))
    }

    const val HEIGHT_DP = 36
}
