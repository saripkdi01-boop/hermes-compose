package id.sukiapps.hermes.data.audit

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.agent.ActivityLogger
import id.sukiapps.hermes.data.local.ApprovalRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

enum class DangerLevel { LOW, MEDIUM, HIGH }

/** Satu permintaan izin yang menunggu keputusan user di dialog. */
data class GateRequest(
    val id: Long,
    val type: String,   // "Termux" | "Telegram" | "GitHub"
    val detail: String,  // perintah/aksi mentah yang akan dijalankan
    val level: DangerLevel,
    val rememberAllowed: Boolean, // true hanya untuk LOW/MEDIUM
    val result: CompletableDeferred<GateOutcome>,
    val requestedAt: Long = System.currentTimeMillis()
)

data class GateOutcome(val granted: Boolean, val remember: Boolean)

/**
 * Chokepoint TUNGGAL semua aksi sensitif. Anti-bypass: fungsi send mentah di
 * konektor bersifat private; satu-satunya jalan publik adalah wrapper *Gated
 * yang memanggil request() ini.
 *
 * Jembatan UI: dialog dirender SEKALI di MainActivity (PermissionGateDialog)
 * yang meng-collect [pending]. Tanpa runBlocking — aman lifecycle karena
 * StateFlow + CompletableDeferred; request diserialkan via Mutex agar tidak
 * ada dialog yang tertimpa/hilang.
 */
@Singleton
class PermissionGate @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val audit: AuditLog,
    // v10: riwayat persetujuan + aktivitas (tab ② & ① Layar Agen).
    // Inject langsung — API publik request() TIDAK berubah (non-breaking).
    private val approvals: ApprovalRepository,
    private val activity: ActivityLogger,
    private val approvalNotifier: id.sukiapps.hermes.util.ApprovalNotifier
) {
    companion object {
        /** Code87: default 15 menit (dulu 2 menit, terlalu pendek),
         * dapat diatur 5/15/30/60 menit di Pengaturan > Notifikasi.
         * Kedaluwarsa = ditolak tercatat audit + notifikasi, pekerjaan
         * tidak dibunuh diam-diam. */
        const val DEFAULT_TIMEOUT_MINUTES = 15
        val TIMEOUT_OPTIONS = listOf(5, 15, 30, 60)
        fun timeoutMinutes(ctx: Context): Int =
            ctx.getSharedPreferences("permission_gate", Context.MODE_PRIVATE)
                .getInt("approval_timeout_minutes", DEFAULT_TIMEOUT_MINUTES)
                .takeIf { it in TIMEOUT_OPTIONS } ?: DEFAULT_TIMEOUT_MINUTES
        fun setTimeoutMinutes(ctx: Context, minutes: Int) {
            if (minutes in TIMEOUT_OPTIONS) {
                ctx.getSharedPreferences("permission_gate", Context.MODE_PRIVATE)
                    .edit().putInt("approval_timeout_minutes", minutes).apply()
            }
        }
    }
    private val mutex = Mutex()
    // Code80: "Izinkan untuk sesi ini" — kelas aksi baca yang sama
    // tidak dispam lagi selama proses hidup; HIGH tidak pernah masuk.
    private val sessionApproved = mutableSetOf<String>()
    private val _pending = MutableStateFlow<GateRequest?>(null)
    val pending: StateFlow<GateRequest?> = _pending.asStateFlow()

    private fun prefs() =
        ctx.getSharedPreferences("permission_gate", Context.MODE_PRIVATE)

    private fun rememberKey(type: String) =
        "remember_" + type.lowercase().replace(Regex("[^a-z0-9]"), "_")

    /**
     * Minta izin. HIGH selalu popup tanpa opsi ingat. LOW/MEDIUM yang pernah
     * dicentang "ingat" lolos otomatis (dicatat via="remembered").
     * @return true bila diizinkan.
     */
    suspend fun request(type: String, detail: String, level: DangerLevel): Boolean {
        var via = "popup"
        val granted = mutex.withLock {
            if (level != DangerLevel.HIGH &&
                (type in sessionApproved ||
                    prefs().getBoolean(rememberKey(type), false))
            ) {
                audit.log(type, detail, granted = true, via = "session")
                via = "session"
                return@withLock true
            }
            val req = GateRequest(
                id = System.nanoTime(),
                type = type,
                detail = detail,
                level = level,
                rememberAllowed = level != DangerLevel.HIGH,
                result = CompletableDeferred()
            )
            _pending.value = req
            // Code80: notifikasi izin nyata (sebelumnya tidak ada jalur
            // yang memanggilnya untuk tool chat).
            runCatching {
                approvalNotifier.notifyPending(
                    req.id, type.lowercase(), type,
                    detail.lineSequence().firstOrNull().orEmpty()
                )
            }
            val timeoutMs = timeoutMinutes(ctx) * 60_000L
            // Pengingat 2 menit sebelum kedaluwarsa.
            val reminder = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.Dispatchers.Default
            ).launch {
                kotlinx.coroutines.delay((timeoutMs - 120_000L).coerceAtLeast(1_000L))
                if (!req.result.isCompleted) {
                    runCatching {
                        approvalNotifier.notifyPending(
                            req.id, type.lowercase(),
                            "$type — izin hampir kedaluwarsa",
                            "Ketuk untuk memutuskan. Tanpa keputusan, aksi ditolak " +
                                "dan tercatat, pekerjaan lain tetap jalan."
                        )
                    }
                }
            }
            val outcome = try {
                withTimeoutOrNull(timeoutMs) { req.result.await() }
                    ?: GateOutcome(granted = false, remember = false).also {
                        via = "timeout"
                        runCatching {
                            approvalNotifier.notifyPending(
                                req.id, type.lowercase(),
                                "$type — izin kedaluwarsa",
                                "Aksi ditolak karena belum diputuskan. " +
                                    "Minta lagi dari chat bila masih perlu."
                            )
                        }
                    }
            } finally {
                reminder.cancel()
                _pending.compareAndSet(req, null)
                runCatching { approvalNotifier.cancel(req.id) }
            }
            if (outcome.granted && outcome.remember && req.rememberAllowed) {
                sessionApproved += type
            }
            audit.log(type, detail, granted = outcome.granted, via = via)
            outcome.granted
        }
        // v10: catat ke riwayat persetujuan + aktivitas (best-effort,
        // di luar mutex agar tidak menahan request berikutnya).
        try {
            approvals.record(
                connector = type,
                action = detail.lineSequence().firstOrNull().orEmpty().take(80),
                detail = detail,
                status = if (granted) "allowed" else "denied"
            )
            if (granted) {
                activity.log(
                    title = "$type: ${detail.lineSequence().firstOrNull().orEmpty().take(60)}",
                    snippet = "Diizinkan via $via",
                    icon = type.lowercase()
                )
            }
        } catch (e: Exception) {
            // Jangan gagalkan alur izin.
        }
        return granted
    }

    /** Dipanggil dialog saat user menekan Izinkan / Tolak / menutup dialog. */
    fun resolve(req: GateRequest, granted: Boolean, remember: Boolean) {
        req.result.complete(GateOutcome(granted, remember))
    }
}
