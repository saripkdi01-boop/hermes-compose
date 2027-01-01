package id.sukiapps.hermes.domain.relay

import id.sukiapps.hermes.domain.core.HermesCoreNative
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * code73 — Relay bus lokal durable Hermes: broadcast + A2A +
 * multi-account Muse AI (profil sah milik sendiri) + tim agent.
 *
 * Konsep grup/broadcast/relay terinspirasi
 * ldjx7/multi-agent-account-manager (Apache-2.0); kode ditulis ulang
 * native Kotlin. Bukan login otomatis Muse, bukan cookie-import,
 * bukan rotasi proxy, bukan pengakalan kuota/limit.
 *
 * Satu file JSON filesDir/hermes-runtime/relay.json (ikut backup
 * non-secret code69; tidak pernah berisi kredensial — secret per
 * akun hanya di KeyVault). Tulis atomik tmp+rename.
 */
data class RelayAccount(
    val id: String,
    val label: String,
    val email: String = "",
    val role: String = "pemilik",
    val enabled: Boolean = true,
    val quotaText: String = "",
    val quotaReset: String = "",
    val quotaSource: String = "manual"
)

data class RelayTeam(
    val id: String,
    val name: String,
    val accountId: String,
    val memberIds: List<String>
)

data class RelayAgent(
    val id: String,
    val name: String,
    val role: String,
    val capabilities: String,
    val status: String = "ready",
    val accountId: String = DEFAULT_ACCOUNT
)

enum class RelayStatus { QUEUED, SENT, ACKED, FAILED }

data class RelayMessage(
    val id: String,
    val idempotencyKey: String,
    val groupId: String,
    val from: String,
    val to: String,
    val topic: String,
    val body: String,
    val createdAt: Long,
    val status: RelayStatus = RelayStatus.QUEUED,
    val attempts: Int = 0,
    val replyTo: String = "",
    val result: String = "",
    val accountId: String = DEFAULT_ACCOUNT,
    val teamId: String = DEFAULT_TEAM
)

const val DEFAULT_ACCOUNT = "utama"
const val DEFAULT_TEAM = "tim-utama"

class RelayBus(private val dir: File) {
    private val file = File(dir, "relay.json")
    private val accounts = LinkedHashMap<String, RelayAccount>()
    private val teams = LinkedHashMap<String, RelayTeam>()
    private val agents = LinkedHashMap<String, RelayAgent>()
    private val messages = ArrayList<RelayMessage>()
    private var activeAccountId = DEFAULT_ACCOUNT
    private var activeTeamId = DEFAULT_TEAM

    init {
        seedAccount(DEFAULT_ACCOUNT, "Akun Utama", mainId = MAIN, teamId = DEFAULT_TEAM)
        load()
        if (activeAccountId !in accounts) activeAccountId = accounts.keys.first()
        if (teams[activeTeamId]?.accountId != activeAccountId) {
            activeTeamId = teams.values.first { it.accountId == activeAccountId }.id
        }
    }

    private fun seedAccount(
        accountId: String, label: String, email: String = "",
        mainId: String = "$accountId-main", teamId: String = "$accountId-tim"
    ) {
        accounts[accountId] = RelayAccount(accountId, label, email)
        val members = listOf(
            RelayAgent(mainId, "Hermes Utama", "commander",
                "koordinasi, broadcast, keputusan akhir", accountId = accountId),
            RelayAgent("$accountId-riset".removePrefix("utama-"), "Agen Riset", "riset",
                "riset web, ringkasan sumber, perbandingan", accountId = accountId),
            RelayAgent("$accountId-coding".removePrefix("utama-"), "Agen Coding", "coding",
                "kode, review, rencana perbaikan", accountId = accountId),
            RelayAgent("$accountId-browser".removePrefix("utama-"), "Agen Browser", "browser",
                "cek halaman web, bukti URL, ekstrak isi", accountId = accountId)
        )
        // Akun default memakai id pendek riset/coding/browser.
        val fixed = if (accountId == DEFAULT_ACCOUNT) listOf(
            members[0],
            members[1].copy(id = "riset"),
            members[2].copy(id = "coding"),
            members[3].copy(id = "browser")
        ) else members
        fixed.forEach { agents[it.id] = it }
        teams[teamId] = RelayTeam(
            teamId, if (accountId == DEFAULT_ACCOUNT) "Tim Utama" else "Tim $label",
            accountId, fixed.drop(1).map { it.id }
        )
    }

    // ---------- Akun ----------
    @Synchronized fun accounts(): List<RelayAccount> = accounts.values.toList()
    @Synchronized fun activeAccount(): RelayAccount = accounts.getValue(activeAccountId)
    @Synchronized fun activeAccountId(): String = activeAccountId

    @Synchronized
    fun addAccount(label: String, email: String = "", quotaText: String = "",
                   quotaReset: String = ""): RelayAccount {
        require(label.isNotBlank()) { "Label akun kosong." }
        val base = label.lowercase().replace(Regex("[^a-z0-9]+"), "-")
            .trim('-').take(24).ifBlank { "akun" }
        var id = base
        var n = 2
        while (id in accounts) id = "$base-${n++}"
        seedAccount(id, label.trim(), email.trim())
        accounts[id] = accounts.getValue(id).copy(
            quotaText = quotaText.trim(), quotaReset = quotaReset.trim()
        )
        save()
        return accounts.getValue(id)
    }

    @Synchronized
    fun updateAccount(id: String, label: String, email: String,
                      quotaText: String, quotaReset: String,
                      enabled: Boolean = true): RelayAccount {
        val old = accounts[id] ?: throw IllegalArgumentException("Akun tidak ada: $id")
        val updated = old.copy(
            label = label.ifBlank { old.label }, email = email.trim(),
            quotaText = quotaText.trim(), quotaReset = quotaReset.trim(),
            enabled = enabled, quotaSource = "manual"
        )
        accounts[id] = updated
        save()
        return updated
    }

    @Synchronized
    fun deleteAccount(id: String): Boolean {
        require(id != activeAccountId) { "Akun aktif tidak bisa dihapus; pindah dulu." }
        require(accounts.size > 1) { "Akun terakhir tidak bisa dihapus." }
        if (accounts.remove(id) == null) return false
        agents.values.removeAll { it.accountId == id }
        teams.values.removeAll { it.accountId == id }
        messages.removeAll { it.accountId == id }
        save()
        return true
    }

    @Synchronized
    fun switchAccount(id: String): RelayAccount {
        val account = accounts[id]
            ?: throw IllegalArgumentException("Akun tidak terdaftar: $id")
        require(account.enabled) { "Akun nonaktif: ${account.label}" }
        activeAccountId = id
        activeTeamId = teams.values.first { it.accountId == id }.id
        save()
        return account
    }

    // ---------- Tim ----------
    @Synchronized fun teams(): List<RelayTeam> =
        teams.values.filter { it.accountId == activeAccountId }
    @Synchronized fun activeTeam(): RelayTeam = teams.getValue(activeTeamId)
    @Synchronized fun activeTeamId(): String = activeTeamId

    @Synchronized
    fun addTeam(name: String, memberIds: List<String>): RelayTeam {
        require(name.isNotBlank()) { "Nama tim kosong." }
        val valid = memberIds.filter { agents[it]?.accountId == activeAccountId }
        require(valid.isNotEmpty()) { "Tim butuh minimal satu anggota akun aktif." }
        val id = "tim-" + UUID.randomUUID().toString().take(8)
        val team = RelayTeam(id, name.trim(), activeAccountId, valid.distinct())
        teams[id] = team
        save()
        return team
    }

    @Synchronized
    fun switchTeam(id: String): RelayTeam {
        val team = teams[id] ?: throw IllegalArgumentException("Tim tidak ada: $id")
        require(team.accountId == activeAccountId) {
            "Tim milik akun lain; pindah akun dulu."
        }
        activeTeamId = id
        save()
        return team
    }

    @Synchronized
    fun deleteTeam(id: String): Boolean {
        require(id != activeTeamId) { "Tim aktif tidak bisa dihapus; pindah dulu." }
        val team = teams[id] ?: return false
        require(team.accountId == activeAccountId) { "Tim milik akun lain." }
        teams.remove(id)
        save()
        return true
    }

    @Synchronized
    fun teamMembers(): List<RelayAgent> =
        activeTeam().memberIds.mapNotNull { agents[it] }
            .filter { it.accountId == activeAccountId }

    // ---------- Agent ----------
    @Synchronized
    fun agents(): List<RelayAgent> =
        agents.values.filter { it.accountId == activeAccountId }

    @Synchronized
    fun mainAgentId(): String =
        agents().firstOrNull { it.role == "commander" }?.id ?: MAIN

    @Synchronized
    fun register(agent: RelayAgent): RelayAgent {
        require(ID_RE.matches(agent.id)) { "ID agent tidak valid: ${agent.id}" }
        val scoped = agent.copy(accountId = activeAccountId)
        agents[scoped.id] = scoped
        // Agent terdaftar langsung anggota tim aktif agar broadcast
        // benar-benar sampai ke semua agent terdaftar akun ini.
        val team = activeTeam()
        if (scoped.role != "commander" && scoped.id !in team.memberIds) {
            teams[team.id] = team.copy(memberIds = team.memberIds + scoped.id)
        }
        save()
        return scoped
    }

    // ---------- Pesan ----------
    @Synchronized
    fun send(
        from: String, to: String, topic: String, body: String,
        idempotencyKey: String = UUID.randomUUID().toString(),
        replyTo: String = ""
    ): RelayMessage {
        messages.firstOrNull {
            it.idempotencyKey == idempotencyKey && it.accountId == activeAccountId
        }?.let { return it }
        require(agents[to]?.accountId == activeAccountId) {
            "Agent tujuan tidak terdaftar di akun aktif: $to"
        }
        require(body.isNotBlank()) { "Isi pesan kosong." }
        val msg = RelayMessage(
            id = UUID.randomUUID().toString(),
            idempotencyKey = idempotencyKey, groupId = "",
            from = from, to = to,
            topic = topic.ifBlank { "umum" }.take(120),
            body = body.take(MAX_BODY),
            createdAt = System.currentTimeMillis(),
            replyTo = replyTo,
            accountId = activeAccountId, teamId = activeTeamId
        )
        messages += msg
        prune()
        save()
        return msg
    }

    /** Broadcast ke anggota tim aktif akun aktif, selain pengirim. */
    @Synchronized
    fun broadcast(
        from: String, topic: String, body: String,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): List<RelayMessage> {
        val existing = messages.filter {
            it.accountId == activeAccountId &&
                it.idempotencyKey.startsWith("$idempotencyKey:")
        }
        if (existing.isNotEmpty()) return existing
        require(body.isNotBlank()) { "Isi broadcast kosong." }
        val targets = teamMembers().filter { it.id != from }
        require(targets.isNotEmpty()) { "Tidak ada anggota tim penerima broadcast." }
        val groupId = UUID.randomUUID().toString()
        val out = targets.map { target ->
            RelayMessage(
                id = UUID.randomUUID().toString(),
                idempotencyKey = "$idempotencyKey:${target.id}",
                groupId = groupId, from = from, to = target.id,
                topic = topic.ifBlank { "broadcast" }.take(120),
                body = body.take(MAX_BODY),
                createdAt = System.currentTimeMillis(),
                accountId = activeAccountId, teamId = activeTeamId
            )
        }
        messages += out
        prune()
        save()
        return out
    }

    @Synchronized
    fun inbox(agentId: String = mainAgentId(), limit: Int = 20): List<RelayMessage> =
        messages.filter { it.accountId == activeAccountId && it.to == agentId }
            .sortedByDescending { it.createdAt }
            .take(limit.coerceIn(1, 100))

    @Synchronized
    fun outbox(agentId: String = mainAgentId(), limit: Int = 20): List<RelayMessage> =
        messages.filter { it.accountId == activeAccountId && it.from == agentId }
            .sortedByDescending { it.createdAt }
            .take(limit.coerceIn(1, 100))

    @Synchronized
    fun pendingFor(agentId: String): List<RelayMessage> =
        messages.filter {
            it.accountId == activeAccountId && it.to == agentId &&
                it.status == RelayStatus.QUEUED
        }.sortedBy { it.createdAt }

    @Synchronized
    fun message(id: String): RelayMessage? =
        messages.firstOrNull { it.id == id && it.accountId == activeAccountId }

    // code79: transisi status lewat Rust core (fallback Kotlin
    // perilaku sama bila native gagal load).
    private fun nextStatus(current: RelayStatus, event: Int, attempts: Int): RelayStatus =
        RelayStatus.entries[
            HermesCoreNative.relayNextStatus(current.ordinal, event, attempts)
                .coerceIn(0, RelayStatus.entries.lastIndex)
        ]

    @Synchronized
    fun markSent(id: String): RelayMessage? = update(id) {
        it.copy(
            status = nextStatus(it.status, 0, it.attempts + 1),
            attempts = it.attempts + 1
        )
    }

    @Synchronized
    fun ack(id: String): RelayMessage? = update(id) {
        it.copy(status = nextStatus(it.status, 1, it.attempts))
    }

    @Synchronized
    fun markFailed(id: String, error: String): RelayMessage? = update(id) {
        val attempts = it.attempts + 1
        it.copy(
            attempts = attempts,
            status = nextStatus(it.status, 2, attempts),
            result = error.take(500)
        )
    }

    @Synchronized
    fun reply(originalId: String, from: String, body: String): RelayMessage {
        val original = message(originalId)
            ?: throw IllegalArgumentException("Pesan asal tidak ditemukan: $originalId")
        val reply = send(
            from = from, to = original.from,
            topic = "balasan:${original.topic}", body = body,
            idempotencyKey = "reply:$originalId", replyTo = originalId
        )
        update(originalId) { it.copy(status = RelayStatus.ACKED) }
        return reply
    }

    private fun update(id: String, f: (RelayMessage) -> RelayMessage): RelayMessage? {
        val i = messages.indexOfFirst {
            it.id == id && it.accountId == activeAccountId
        }
        if (i < 0) return null
        messages[i] = f(messages[i])
        save()
        return messages[i]
    }

    private fun prune() {
        while (messages.size > MAX_MESSAGES) {
            val i = messages.indexOfFirst {
                it.status == RelayStatus.ACKED || it.status == RelayStatus.FAILED
            }
            if (i < 0) break
            messages.removeAt(i)
        }
    }

    private fun load() {
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText())
            activeAccountId = root.optString("active_account", DEFAULT_ACCOUNT)
            activeTeamId = root.optString("active_team", DEFAULT_TEAM)
            val arrAccounts = root.optJSONArray("accounts") ?: JSONArray()
            for (i in 0 until arrAccounts.length()) {
                val o = arrAccounts.getJSONObject(i)
                val a = RelayAccount(
                    o.optString("id"), o.optString("label"),
                    o.optString("email"), o.optString("role", "pemilik"),
                    o.optBoolean("enabled", true), o.optString("quota_text"),
                    o.optString("quota_reset"), o.optString("quota_source", "manual")
                )
                if (ID_RE.matches(a.id)) accounts[a.id] = a
            }
            val arrAgents = root.optJSONArray("agents") ?: JSONArray()
            for (i in 0 until arrAgents.length()) {
                val o = arrAgents.getJSONObject(i)
                val a = RelayAgent(
                    o.optString("id"), o.optString("name"),
                    o.optString("role"), o.optString("capabilities"),
                    o.optString("status", "ready"),
                    o.optString("account_id", DEFAULT_ACCOUNT)
                )
                if (ID_RE.matches(a.id)) agents[a.id] = a
            }
            val arrTeams = root.optJSONArray("teams") ?: JSONArray()
            for (i in 0 until arrTeams.length()) {
                val o = arrTeams.getJSONObject(i)
                val members = o.optJSONArray("members") ?: JSONArray()
                val t = RelayTeam(
                    o.optString("id"), o.optString("name"),
                    o.optString("account_id", DEFAULT_ACCOUNT),
                    (0 until members.length()).map { members.optString(it) }
                )
                if (ID_RE.matches(t.id)) teams[t.id] = t
            }
            val arrMsgs = root.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until arrMsgs.length()) {
                val o = arrMsgs.getJSONObject(i)
                messages += RelayMessage(
                    id = o.optString("id"),
                    idempotencyKey = o.optString("idempotency_key"),
                    groupId = o.optString("group_id"),
                    from = o.optString("from"), to = o.optString("to"),
                    topic = o.optString("topic"), body = o.optString("body"),
                    createdAt = o.optLong("created_at"),
                    status = runCatching {
                        RelayStatus.valueOf(o.optString("status"))
                    }.getOrDefault(RelayStatus.QUEUED),
                    attempts = o.optInt("attempts"),
                    replyTo = o.optString("reply_to"),
                    result = o.optString("result"),
                    accountId = o.optString("account_id", DEFAULT_ACCOUNT),
                    teamId = o.optString("team_id", DEFAULT_TEAM)
                )
            }
        }
    }

    private fun save() {
        dir.mkdirs()
        val root = JSONObject()
            .put("version", "20.9-code73")
            .put("active_account", activeAccountId)
            .put("active_team", activeTeamId)
            .put("accounts", JSONArray(accounts.values.map { a ->
                JSONObject().put("id", a.id).put("label", a.label)
                    .put("email", a.email).put("role", a.role)
                    .put("enabled", a.enabled).put("quota_text", a.quotaText)
                    .put("quota_reset", a.quotaReset)
                    .put("quota_source", a.quotaSource)
            }))
            .put("teams", JSONArray(teams.values.map { t ->
                JSONObject().put("id", t.id).put("name", t.name)
                    .put("account_id", t.accountId)
                    .put("members", JSONArray(t.memberIds))
            }))
            .put("agents", JSONArray(agents.values.map { a ->
                JSONObject().put("id", a.id).put("name", a.name)
                    .put("role", a.role).put("capabilities", a.capabilities)
                    .put("status", a.status).put("account_id", a.accountId)
            }))
            .put("messages", JSONArray(messages.map { m ->
                JSONObject().put("id", m.id)
                    .put("idempotency_key", m.idempotencyKey)
                    .put("group_id", m.groupId)
                    .put("from", m.from).put("to", m.to)
                    .put("topic", m.topic).put("body", m.body)
                    .put("created_at", m.createdAt)
                    .put("status", m.status.name)
                    .put("attempts", m.attempts)
                    .put("reply_to", m.replyTo)
                    .put("result", m.result)
                    .put("account_id", m.accountId)
                    .put("team_id", m.teamId)
            }))
        val tmp = File(dir, "relay.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    companion object {
        const val MAIN = "hermes-main"
        const val MAX_ATTEMPTS = 3
        const val MAX_MESSAGES = 1000
        const val MAX_BODY = 20_000
        private val ID_RE = Regex("^[a-z][a-z0-9_-]{1,63}$")
    }
}
