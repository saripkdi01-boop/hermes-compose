package id.sukiapps.hermes.domain.network

import hermesbind.Hermesbind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Code87: Go aktif penuh di APK via gomobile AAR (app/libs/hermes-go.aar,
 * libgojni.so arm64). Jaringan agent/scheduler memakai Go sebagai jalur
 * utama; bila Go gagal load/panic, fallback Kotlin mirror dengan file
 * durable yang sama (schema 1) sehingga antrean tidak hilang.
 * Secret tidak masuk Go.
 */
object GoBridge {
    @Volatile private var available: Boolean? = null

    fun version(): String? = runCatching { Hermesbind.version() }
        .onSuccess { available = true }
        .onFailure { available = false }
        .getOrNull()

    fun isAvailable(): Boolean = available ?: (version() != null)

    private fun parseState(json: String): NetState {
        val root = JSONObject(json)
        fun objs(name: String): List<JSONObject> {
            val arr = root.optJSONArray(name) ?: JSONArray()
            return (0 until arr.length()).map { arr.getJSONObject(it) }
        }
        return NetState(
            accounts = objs("accounts").map {
                NetAccount(it.getString("id"), it.getString("provider"),
                    it.getString("label"), it.optString("secretRef"),
                    it.optString("status", "unknown"), it.optLong("createdAt"))
            },
            agents = objs("agents").map {
                NetAgent(it.getString("id"), it.optString("accountId"),
                    it.getString("name"), it.optString("role", "worker"),
                    it.optString("status", "idle"), it.optLong("createdAt"))
            },
            jobs = objs("jobs").map {
                NetJob(it.getString("id"), it.optString("agentId"),
                    it.getString("title"), it.optString("status", "queued"),
                    it.optInt("progress"), it.optString("idempotencyKey"),
                    it.optLong("createdAt"), it.optLong("updatedAt"))
            },
            schedules = objs("schedules").map {
                NetSchedule(it.getString("id"), it.optString("agentId"),
                    it.getString("title"), it.getString("cron"),
                    it.optString("prompt"), it.optBoolean("enabled", true),
                    it.optString("misfire", "skip"),
                    it.optBoolean("needsApproval"), it.optString("lastSlot"),
                    it.optLong("createdAt"))
            },
            approvals = objs("approvals").map {
                NetApproval(it.getString("id"), it.getString("jobId"),
                    it.getString("summary"), it.optString("status", "pending"),
                    it.optLong("createdAt"), it.optLong("decidedAt"))
            },
            audit = objs("audit").map {
                NetAudit(it.getLong("seq"), it.getLong("at"),
                    it.getString("kind"), it.getString("detail"),
                    it.optString("prevHash"), it.getString("hash"))
            },
            claims = (root.optJSONArray("claims") ?: JSONArray()).let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            }
        )
    }

    /** Snapshot dari Go; null bila Go tidak tersedia (fallback Kotlin). */
    fun snapshot(file: File): NetState? = runCatching {
        file.parentFile?.mkdirs()
        parseState(Hermesbind.snapshotJSON(file.absolutePath))
    }.onFailure { available = false }.getOrNull()

    fun addAccount(file: File, provider: String, label: String): String? =
        runCatching {
            Hermesbind.addAccount(file.absolutePath, provider, label)
                .ifBlank { null }
        }.getOrElse { "__GO_GAGAL__" }

    fun addAgent(file: File, name: String, role: String, accountId: String): String? =
        runCatching {
            Hermesbind.addAgent(file.absolutePath, name, role, accountId)
                .ifBlank { null }
        }.getOrElse { "__GO_GAGAL__" }

    fun addSchedule(
        file: File, title: String, cron: String,
        needsApproval: Boolean, agentId: String
    ): String? = runCatching {
        Hermesbind.addSchedule(file.absolutePath, title, cron, needsApproval, agentId)
            .ifBlank { null }
    }.getOrElse { "__GO_GAGAL__" }

    /** Jumlah job baru dari klaim Go; -1 bila Go gagal (fallback). */
    fun claimDue(file: File): Int = runCatching {
        JSONArray(Hermesbind.claimDueJSON(
            file.absolutePath, System.currentTimeMillis()
        )).length()
    }.getOrElse { -1 }

    fun decideApproval(file: File, id: String, approved: Boolean): Boolean =
        runCatching {
            Hermesbind.decideApproval(file.absolutePath, id, approved).isBlank()
        }.getOrDefault(false)

    fun verifyAudit(file: File): Boolean? = runCatching {
        Hermesbind.verifyAudit(file.absolutePath)
    }.getOrNull()
}
