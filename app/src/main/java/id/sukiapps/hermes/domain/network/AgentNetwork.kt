package id.sukiapps.hermes.domain.network

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import java.util.UUID

/**
 * Code87 fondasi jaringan agent (tahap terbukti, bukan lompatan penuh).
 *
 * Entitas Account/Agent/Job/Schedule/Approval/AuditEvent, scheduler cron
 * durable dengan klaim slot idempoten, audit hash-chain. Skema sama dengan
 * Go service layer (go/hermes-service, schema 1) agar jembatan Kotlin-Go
 * berikutnya memakai kontrak yang sama. Secret tidak pernah masuk sini:
 * akun hanya menyimpan secretRef (referensi Keystore).
 * Batas keras: akun sah sendiri, tanpa cookie import/proxy rotasi/
 * account stacking.
 */
data class NetAccount(
    val id: String, val provider: String, val label: String,
    val secretRef: String = "", val status: String = "unknown",
    val createdAt: Long = System.currentTimeMillis()
)
data class NetAgent(
    val id: String, val accountId: String, val name: String,
    val role: String = "worker", val status: String = "idle",
    val createdAt: Long = System.currentTimeMillis()
)
data class NetJob(
    val id: String, val agentId: String, val title: String,
    val status: String = "queued", val progress: Int = 0,
    val idempotencyKey: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
data class NetSchedule(
    val id: String, val agentId: String, val title: String,
    val cron: String, val prompt: String = "", val enabled: Boolean = true,
    val misfire: String = "skip", val needsApproval: Boolean = false,
    val lastSlot: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
data class NetApproval(
    val id: String, val jobId: String, val summary: String,
    val status: String = "pending",
    val createdAt: Long = System.currentTimeMillis(), val decidedAt: Long = 0L
)
data class NetAudit(
    val seq: Long, val at: Long, val kind: String, val detail: String,
    val prevHash: String, val hash: String
)
data class NetState(
    val accounts: List<NetAccount> = emptyList(),
    val agents: List<NetAgent> = emptyList(),
    val jobs: List<NetJob> = emptyList(),
    val schedules: List<NetSchedule> = emptyList(),
    val approvals: List<NetApproval> = emptyList(),
    val audit: List<NetAudit> = emptyList(),
    val claims: List<String> = emptyList()
)

object AgentNetworkCore {
    const val SCHEMA = 1
    private val forbidden = listOf("cookie", "proxy", "stacking", "session_import", "token_import")
    private val secretHints = listOf("password", "token=", "api_key", "apikey", "secret=", "bearer ", "cookie=")

    fun validateAccount(provider: String, label: String, secretRef: String = ""): String? {
        if (provider.isBlank() || label.isBlank()) return "Provider dan label wajib diisi."
        val joined = "$provider $label $secretRef".lowercase()
        forbidden.firstOrNull { joined.contains(it) }?.let {
            return "Dilarang: $it. Akun sah sendiri, login resmi saja."
        }
        return null
    }

    fun redact(s: String): String {
        val low = s.lowercase()
        if (secretHints.any { low.contains(it) }) return "[diredaksi: mengandung pola secret]"
        return s.take(300)
    }

    fun hash(prev: String, seq: Long, kind: String, detail: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$prev|$seq|$kind|$detail".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    // Cron 5-field: bintang, bintang/n, angka, daftar koma, rentang a-b.
    fun parseCron(expr: String): List<Set<Int>>? {
        val parts = expr.trim().split(Regex("\\s+"))
        if (parts.size != 5) return null
        val ranges = listOf(0..59, 0..23, 1..31, 1..12, 0..6)
        val out = mutableListOf<Set<Int>>()
        for ((i, part) in parts.withIndex()) {
            val set = mutableSetOf<Int>()
            for (item in part.split(",")) {
                var base = item
                var step = 1
                if ("/" in item) {
                    base = item.substringBefore("/")
                    step = item.substringAfter("/").toIntOrNull()?.takeIf { it > 0 } ?: return null
                }
                var lo = ranges[i].first
                var hi = ranges[i].last
                if (base != "*") {
                    if ("-" in base) {
                        lo = base.substringBefore("-").toIntOrNull() ?: return null
                        hi = base.substringAfter("-").toIntOrNull() ?: return null
                    } else {
                        val v = base.toIntOrNull() ?: return null
                        lo = v; hi = v
                    }
                }
                if (lo < ranges[i].first || hi > ranges[i].last || lo > hi) return null
                var v = lo
                while (v <= hi) { set.add(v); v += step }
            }
            out.add(set)
        }
        return out
    }

    fun slotKey(cron: String, cal: Calendar): String? {
        val fields = parseCron(cron) ?: return null
        val vals = listOf(
            cal.get(Calendar.MINUTE), cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_WEEK) - 1
        )
        if (vals.indices.any { vals[it] !in fields[it] }) return null
        return "%04d-%02d-%02dT%02d:%02d".format(
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE)
        )
    }
}

/** Store durable JSON atomik; recovery job aktif -> paused (anti dobel). */
class AgentNetworkStore(private val file: File) {
    @Volatile var state: NetState = load()
        private set

    @Synchronized
    private fun load(): NetState {
        if (!file.exists()) return NetState()
        return runCatching {
            val root = JSONObject(file.readText())
            require(root.optInt("schema", 1) == AgentNetworkCore.SCHEMA)
            fun arr(name: String) = root.optJSONArray(name) ?: JSONArray()
            fun objs(name: String) = (0 until arr(name).length()).map { arr(name).getJSONObject(it) }
            NetState(
                accounts = objs("accounts").map {
                    NetAccount(it.getString("id"), it.getString("provider"), it.getString("label"),
                        it.optString("secretRef"), it.optString("status", "unknown"), it.optLong("createdAt"))
                },
                agents = objs("agents").map {
                    NetAgent(it.getString("id"), it.optString("accountId"), it.getString("name"),
                        it.optString("role", "worker"), it.optString("status", "idle"), it.optLong("createdAt"))
                },
                jobs = objs("jobs").map {
                    val status = it.optString("status", "queued")
                    NetJob(it.getString("id"), it.optString("agentId"), it.getString("title"),
                        if (status == "running" || status == "waiting_approval") "paused" else status,
                        it.optInt("progress"), it.optString("idempotencyKey"),
                        it.optLong("createdAt"), it.optLong("updatedAt"))
                },
                schedules = objs("schedules").map {
                    NetSchedule(it.getString("id"), it.optString("agentId"), it.getString("title"),
                        it.getString("cron"), it.optString("prompt"), it.optBoolean("enabled", true),
                        it.optString("misfire", "skip"), it.optBoolean("needsApproval"),
                        it.optString("lastSlot"), it.optLong("createdAt"))
                },
                approvals = objs("approvals").map {
                    NetApproval(it.getString("id"), it.getString("jobId"), it.getString("summary"),
                        it.optString("status", "pending"), it.optLong("createdAt"), it.optLong("decidedAt"))
                },
                audit = objs("audit").map {
                    NetAudit(it.getLong("seq"), it.getLong("at"), it.getString("kind"),
                        it.getString("detail"), it.optString("prevHash"), it.getString("hash"))
                },
                claims = (0 until arr("claims").length()).map { arr("claims").getString(it) }
            )
        }.getOrElse { NetState() }
    }

    @Synchronized
    private fun persist(next: NetState) {
        state = next
        val root = JSONObject().put("schema", AgentNetworkCore.SCHEMA)
        fun putArr(name: String, items: List<JSONObject>) =
            root.put(name, JSONArray().apply { items.forEach { put(it) } })
        putArr("accounts", next.accounts.map {
            JSONObject().put("id", it.id).put("provider", it.provider).put("label", it.label)
                .put("secretRef", it.secretRef).put("status", it.status).put("createdAt", it.createdAt)
        })
        putArr("agents", next.agents.map {
            JSONObject().put("id", it.id).put("accountId", it.accountId).put("name", it.name)
                .put("role", it.role).put("status", it.status).put("createdAt", it.createdAt)
        })
        putArr("jobs", next.jobs.map {
            JSONObject().put("id", it.id).put("agentId", it.agentId).put("title", it.title)
                .put("status", it.status).put("progress", it.progress)
                .put("idempotencyKey", it.idempotencyKey)
                .put("createdAt", it.createdAt).put("updatedAt", it.updatedAt)
        })
        putArr("schedules", next.schedules.map {
            JSONObject().put("id", it.id).put("agentId", it.agentId).put("title", it.title)
                .put("cron", it.cron).put("prompt", it.prompt).put("enabled", it.enabled)
                .put("misfire", it.misfire).put("needsApproval", it.needsApproval)
                .put("lastSlot", it.lastSlot).put("createdAt", it.createdAt)
        })
        putArr("approvals", next.approvals.map {
            JSONObject().put("id", it.id).put("jobId", it.jobId).put("summary", it.summary)
                .put("status", it.status).put("createdAt", it.createdAt).put("decidedAt", it.decidedAt)
        })
        putArr("audit", next.audit.map {
            JSONObject().put("seq", it.seq).put("at", it.at).put("kind", it.kind)
                .put("detail", it.detail).put("prevHash", it.prevHash).put("hash", it.hash)
        })
        root.put("claims", JSONArray(next.claims))
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) { file.writeText(root.toString()); tmp.delete() }
    }

    private fun audited(next: NetState, kind: String, detail: String): NetState {
        val prev = next.audit.lastOrNull()?.hash ?: ""
        val seq = (next.audit.size + 1).toLong()
        val clean = AgentNetworkCore.redact(detail)
        val ev = NetAudit(seq, System.currentTimeMillis(), kind, clean, prev,
            AgentNetworkCore.hash(prev, seq, kind, clean))
        return next.copy(audit = next.audit + ev)
    }

    @Synchronized
    fun addAccount(provider: String, label: String): String? {
        AgentNetworkCore.validateAccount(provider, label)?.let { return it }
        val acc = NetAccount("acc-" + UUID.randomUUID(), provider.trim(), label.trim())
        persist(audited(state.copy(accounts = state.accounts + acc), "account.add", "$provider/$label"))
        return null
    }

    @Synchronized
    fun addAgent(name: String, role: String, accountId: String = ""): String? {
        if (name.isBlank()) return "Nama agent wajib diisi."
        val agent = NetAgent("agt-" + UUID.randomUUID(), accountId, name.trim(),
            role.ifBlank { "worker" })
        persist(audited(state.copy(agents = state.agents + agent), "agent.add", "$name ($role)"))
        return null
    }

    @Synchronized
    fun addSchedule(title: String, cron: String, needsApproval: Boolean, agentId: String = ""): String? {
        if (title.isBlank()) return "Judul jadwal wajib diisi."
        if (AgentNetworkCore.parseCron(cron) == null) {
            return "Cron tidak valid. Contoh: 30 7 * * * (tiap hari 07:30)."
        }
        val sc = NetSchedule("sch-" + UUID.randomUUID(), agentId, title.trim(), cron.trim(),
            needsApproval = needsApproval)
        persist(audited(state.copy(schedules = state.schedules + sc),
            "schedule.add", "$title [$cron]"))
        return null
    }

    /** Klaim slot jatuh tempo; slot sama tidak pernah dobel, juga setelah reopen. */
    @Synchronized
    fun claimDue(cal: Calendar = Calendar.getInstance()): List<NetJob> {
        var next = state
        val created = mutableListOf<NetJob>()
        for (sc in state.schedules) {
            if (!sc.enabled) continue
            val slot = AgentNetworkCore.slotKey(sc.cron, cal) ?: continue
            if (slot == sc.lastSlot) continue
            val claim = "${sc.id}@$slot"
            next = next.copy(schedules = next.schedules.map {
                if (it.id == sc.id) it.copy(lastSlot = slot) else it
            })
            if (claim in next.claims) continue
            val job = NetJob(
                "job-" + UUID.randomUUID(), sc.agentId, sc.title,
                status = if (sc.needsApproval) "waiting_approval" else "queued",
                idempotencyKey = claim
            )
            next = next.copy(
                claims = next.claims + claim,
                jobs = next.jobs + job,
                approvals = if (sc.needsApproval) next.approvals + NetApproval(
                    "apr-" + UUID.randomUUID(), job.id, "Jadwal: ${sc.title}"
                ) else next.approvals
            )
            next = audited(next, "schedule.claim", "${sc.title} slot $slot")
            created.add(job)
        }
        if (next != state) persist(next)
        return created
    }

    @Synchronized
    fun decideApproval(id: String, approved: Boolean) {
        val target = state.approvals.firstOrNull { it.id == id && it.status == "pending" } ?: return
        var next = state.copy(
            approvals = state.approvals.map {
                if (it.id == id) it.copy(
                    status = if (approved) "approved" else "rejected",
                    decidedAt = System.currentTimeMillis()
                ) else it
            },
            jobs = state.jobs.map {
                if (it.id == target.jobId) it.copy(
                    status = if (approved) "queued" else "cancelled",
                    updatedAt = System.currentTimeMillis()
                ) else it
            }
        )
        next = audited(next, "approval.decide", "$id ${if (approved) "approved" else "rejected"}")
        persist(next)
    }

    fun verifyAudit(): Boolean {
        var prev = ""
        for (ev in state.audit) {
            if (ev.prevHash != prev) return false
            if (AgentNetworkCore.hash(prev, ev.seq, ev.kind, ev.detail) != ev.hash) return false
            prev = ev.hash
        }
        return true
    }
}
