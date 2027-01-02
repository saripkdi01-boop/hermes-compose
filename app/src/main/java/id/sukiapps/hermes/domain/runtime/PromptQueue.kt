package id.sukiapps.hermes.domain.runtime

import id.sukiapps.hermes.domain.core.HermesCoreNative
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Code86: antrean prompt durable multi-job.
 *
 * Kotlin memiliki file, lifecycle Android, PermissionGate, dan eksekusi.
 * Rust hanya memvalidasi klasifikasi/transisi/ordering (tanpa secret);
 * bila .so lama/tidak tersedia, fallback Kotlin memberi hasil sama.
 * Koreksi STEERING diterapkan di checkpoint aman: setelah stream/tool-loop
 * aktif selesai, sebelum prompt berikutnya. Provider tool-loop saat ini
 * tidak menyediakan hook injeksi di tengah tool, jadi tidak diklaim bisa
 * mengubah tool yang sedang berjalan.
 */
enum class PromptJobKind { NORMAL, CONTEXT, CORRECTION, PRIORITY, STOP }
enum class PromptJobStatus {
    QUEUED, RUNNING, STEERING, WAITING_APPROVAL, PAUSED,
    CANCELLED, FAILED, COMPLETED
}

data class PromptJob(
    val id: String,
    val convId: Long,
    val text: String,
    val kind: PromptJobKind = PromptJobKind.NORMAL,
    val priority: Int = 0,
    val seq: Long = 0L,
    val status: PromptJobStatus = PromptJobStatus.QUEUED,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val checkpoint: String = "",
    val idempotencyKey: String = PromptQueueCore.idempotencyKey(convId, text, seq)
) {
    val terminal: Boolean get() = status in setOf(
        PromptJobStatus.CANCELLED, PromptJobStatus.FAILED,
        PromptJobStatus.COMPLETED
    )
}

enum class Workload { LIGHT, HEAVY }

object PromptQueueCore {
    const val MAX_JOBS = 50

    /**
     * Code87: composer selektif. Ringan dijawab cepat langsung; berat
     * (kode/build/riset/file/tool) progres dijelaskan live di chat.
     */
    fun workload(text: String): Workload {
        val t = text.lowercase()
        val heavyWords = listOf(
            "build", "implementasi", "implementasikan", "kode", "coding",
            "riset", "audit", "analisis mendalam", "refactor", "deploy",
            "database", "migrasi", "apk", "gradle", "python", "script",
            "buatkan aplikasi", "bangun", "perbaiki bug", "debug", "tes ",
            "test", "file", "repo", "github", "semua", "lengkap", "detail"
        )
        return if (text.length > 280 || heavyWords.any { it in t }) {
            Workload.HEAVY
        } else Workload.LIGHT
    }

    /** Ack instan prompt susulan: diterima, klasifikasi, checkpoint. */
    fun steerAck(kind: PromptJobKind, queueSize: Int): String {
        val label = when (kind) {
            PromptJobKind.CORRECTION -> "koreksi arah"
            PromptJobKind.CONTEXT -> "tambahan konteks"
            PromptJobKind.PRIORITY -> "prioritas"
            PromptJobKind.STOP -> "berhenti"
            PromptJobKind.NORMAL -> "job antrean"
        }
        val kapan = when (kind) {
            PromptJobKind.CORRECTION, PromptJobKind.PRIORITY ->
                "diterapkan di checkpoint aman berikutnya tanpa membunuh proses yang jalan"
            PromptJobKind.STOP -> "proses dihentikan eksplisit"
            else -> "jalan setelah job aktif selesai (FIFO/prioritas)"
        }
        return "⚡ Sela diterima: $label. Status antrean: $queueSize job. " +
            "Koreksi $kapan. Proses berat tetap jalan; kamu bisa menyela lagi."
    }

    fun heavyStartAck(text: String): String =
        "⚡ Pekerjaan berat terdeteksi, mulai dikerjakan. Progres akan " +
            "dijelaskan langsung di chat ini (tool, checkpoint, hasil), " +
            "bukan diam. Kamu bisa menyela kapan pun; sela langsung " +
            "dijawab tanpa menghentikan proses."

    const val MAX_TEXT = 20_000

    // Kode stabil untuk paritas Rust/JNI.
    fun kindCode(kind: PromptJobKind): Int = kind.ordinal
    fun statusCode(status: PromptJobStatus): Int = status.ordinal

    fun classify(text: String): PromptJobKind {
        HermesCoreNative.promptQueueClassify(text)?.let { code ->
            PromptJobKind.entries.getOrNull(code)?.let { return it }
        }
        return classifyFallback(text)
    }

    fun classifyFallback(text: String): PromptJobKind {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return PromptJobKind.NORMAL
        val stop = listOf(
            "berhenti", "stop", "batalkan tugas", "cancel task",
            "hentikan", "udah stop", "stop dulu"
        )
        if (stop.any { t == it || t.startsWith("$it ") || t.startsWith("$it,") }) {
            return PromptJobKind.STOP
        }
        val priority = listOf(
            "prioritas", "urgent", "mendesak", "dahulukan", "kerjakan dulu",
            "segera", "penting banget"
        )
        if (priority.any { t.contains(it) }) return PromptJobKind.PRIORITY
        val correction = listOf(
            "koreksi", "sela", "ralat", "bukan begitu", "bukan itu",
            "ubah arah", "ganti jadi", "jangan ", "seharusnya", "maksudku",
            "maksud saya", "tunggu dulu", "sebentar, "
        )
        if (correction.any { t.startsWith(it) || t.contains(" $it") }) {
            return PromptJobKind.CORRECTION
        }
        val context = listOf(
            "tambahan konteks", "konteks tambahan", "catatan:", "info tambahan",
            "sebagai konteks", "fyi"
        )
        if (context.any { t.startsWith(it) || t.contains(it) }) {
            return PromptJobKind.CONTEXT
        }
        return PromptJobKind.NORMAL
    }

    fun priorityFor(kind: PromptJobKind): Int = when (kind) {
        PromptJobKind.STOP -> 100
        PromptJobKind.CORRECTION -> 80
        PromptJobKind.PRIORITY -> 60
        PromptJobKind.CONTEXT -> 20
        PromptJobKind.NORMAL -> 0
    }

    fun statusFor(kind: PromptJobKind): PromptJobStatus =
        if (kind == PromptJobKind.CORRECTION) PromptJobStatus.STEERING
        else PromptJobStatus.QUEUED

    fun canTransition(from: PromptJobStatus, to: PromptJobStatus): Boolean {
        HermesCoreNative.promptQueueCanTransition(statusCode(from), statusCode(to))
            ?.let { return it }
        return canTransitionFallback(from, to)
    }

    fun canTransitionFallback(from: PromptJobStatus, to: PromptJobStatus): Boolean {
        if (from == to) return true
        return when (from) {
            PromptJobStatus.QUEUED -> to in setOf(
                PromptJobStatus.RUNNING, PromptJobStatus.STEERING,
                PromptJobStatus.PAUSED, PromptJobStatus.CANCELLED,
                PromptJobStatus.FAILED
            )
            PromptJobStatus.STEERING -> to in setOf(
                PromptJobStatus.RUNNING, PromptJobStatus.QUEUED,
                PromptJobStatus.PAUSED, PromptJobStatus.CANCELLED,
                PromptJobStatus.FAILED
            )
            PromptJobStatus.RUNNING -> to in setOf(
                PromptJobStatus.WAITING_APPROVAL, PromptJobStatus.PAUSED,
                PromptJobStatus.CANCELLED, PromptJobStatus.FAILED,
                PromptJobStatus.COMPLETED, PromptJobStatus.QUEUED
            )
            PromptJobStatus.WAITING_APPROVAL -> to in setOf(
                PromptJobStatus.RUNNING, PromptJobStatus.PAUSED,
                PromptJobStatus.CANCELLED, PromptJobStatus.FAILED
            )
            PromptJobStatus.PAUSED -> to in setOf(
                PromptJobStatus.QUEUED, PromptJobStatus.STEERING,
                PromptJobStatus.RUNNING, PromptJobStatus.CANCELLED,
                PromptJobStatus.FAILED
            )
            PromptJobStatus.CANCELLED, PromptJobStatus.FAILED,
            PromptJobStatus.COMPLETED -> false
        }
    }

    /** STEERING dulu, lalu prioritas tinggi, lalu FIFO (seq kecil). */
    fun ordered(jobs: List<PromptJob>): List<PromptJob> = jobs
        .filter { !it.terminal }
        .sortedWith(
            compareByDescending<PromptJob> {
                if (it.status == PromptJobStatus.STEERING) 1 else 0
            }.thenByDescending { it.priority }
                .thenBy { it.seq }
                .thenBy { it.createdAt }
        )

    fun nextRunnable(jobs: List<PromptJob>, convId: Long): PromptJob? =
        ordered(jobs).firstOrNull {
            it.convId == convId && it.status in setOf(
                PromptJobStatus.QUEUED, PromptJobStatus.STEERING
            )
        }

    fun idempotencyKey(convId: Long, text: String, seq: Long): String {
        val raw = "$convId\n$seq\n${text.trim()}"
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
    }

    fun validate(text: String): String? = when {
        text.isBlank() -> "Prompt kosong."
        text.length > MAX_TEXT -> "Prompt antrean maks $MAX_TEXT karakter."
        else -> null
    }
}

/** Store JSON atomik: tulis temp + rename, pulih setelah proses mati. */
class PromptQueueStore(private val file: File) {
    @Synchronized
    fun load(): List<PromptJob> {
        if (!file.isFile) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        var parsed = runCatching { decode(raw) }.getOrDefault(emptyList())
        if (parsed.isEmpty() && raw.isNotBlank()) {
            // File utama korup (proses dibunuh di tengah tulis):
            // pulih dari backup terakhir, jangan hilang diam-diam.
            val bak = File(file.parentFile, file.name + ".bak")
            if (bak.isFile) parsed = runCatching {
                decode(bak.readText()) }.getOrDefault(emptyList())
        }
        // Proses lama mati saat RUNNING/WAITING_APPROVAL: jangan klaim jalan,
        // jangan jalankan ulang diam-diam. PAUSED terlihat dan bisa dilanjut.
        return parsed.map {
            if (it.status == PromptJobStatus.RUNNING ||
                it.status == PromptJobStatus.WAITING_APPROVAL
            ) it.copy(
                status = PromptJobStatus.PAUSED,
                checkpoint = it.checkpoint.ifBlank {
                    "Pulih setelah proses berhenti; lanjut manual untuk menghindari dobel."
                }
            ) else it
        }.filter { !it.terminal }
    }

    @Synchronized
    fun save(jobs: List<PromptJob>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        java.io.FileOutputStream(tmp).use { out ->
            out.write(encode(jobs.filter { !it.terminal }
                .takeLast(PromptQueueCore.MAX_JOBS))
                .toByteArray(Charsets.UTF_8))
            out.flush(); out.fd.sync()
        }
        if (file.isFile) runCatching {
            file.copyTo(File(file.parentFile, file.name + ".bak"),
                overwrite = true) }
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun encode(jobs: List<PromptJob>): String {
        val arr = JSONArray()
        jobs.forEach { j ->
            arr.put(JSONObject().apply {
                put("id", j.id); put("convId", j.convId); put("text", j.text)
                put("kind", j.kind.name); put("priority", j.priority)
                put("seq", j.seq); put("status", j.status.name)
                put("createdAt", j.createdAt); put("attempts", j.attempts)
                put("checkpoint", j.checkpoint)
                put("idempotencyKey", j.idempotencyKey)
            })
        }
        return JSONObject().put("version", 1).put("jobs", arr).toString()
    }

    fun decode(raw: String): List<PromptJob> {
        val arr = JSONObject(raw).optJSONArray("jobs") ?: JSONArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val text = o.optString("text")
                if (text.isBlank()) continue
                add(
                    PromptJob(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        convId = o.optLong("convId", -1L),
                        text = text,
                        kind = runCatching {
                            PromptJobKind.valueOf(o.optString("kind"))
                        }.getOrDefault(PromptJobKind.NORMAL),
                        priority = o.optInt("priority", 0),
                        seq = o.optLong("seq", i.toLong()),
                        status = runCatching {
                            PromptJobStatus.valueOf(o.optString("status"))
                        }.getOrDefault(PromptJobStatus.QUEUED),
                        createdAt = o.optLong("createdAt", 0L),
                        attempts = o.optInt("attempts", 0),
                        checkpoint = o.optString("checkpoint"),
                        idempotencyKey = o.optString("idempotencyKey")
                    )
                )
            }
        }
    }
}
