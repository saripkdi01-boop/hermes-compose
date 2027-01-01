package id.sukiapps.hermes.domain.multiagent

import id.sukiapps.hermes.domain.core.HermesCoreNative
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * code78 — Database lokal durable multiagent Hermes (full-stack).
 *
 * Satu file JSON atomik filesDir/hermes-runtime/multiagent.json, ikut
 * backup non-secret (seluruh filesDir). Secret TIDAK pernah di sini:
 * API key/token hanya di KeyVault. Relay/A2A/akun/tim tetap di
 * RelayBus (relay.json code73) — store ini melengkapinya dengan akun
 * platform, grup, kuota manual, notebook, shortcut, situs terisolasi,
 * agen API/CLI, share, aktivitas jaringan, undangan, dan status sync.
 *
 * Batas keras (disepakati Kapten): tanpa proxy pools, tanpa
 * cookie-import/session scraping, tanpa rotasi IP. Login resmi oleh
 * Kapten per akun. Kuota platform manual/jujur — tidak dikarang.
 */

data class PlatformAccount(
    val id: String, val label: String, val platform: String,
    val email: String = "", val plan: String = "Paket gratis",
    val quotaUsedPct: Int? = null, val extraLeft: Int? = null,
    val resetDate: String = "", val videoQuota: String = "",
    val enabled: Boolean = true, val createdAt: Long = System.currentTimeMillis()
)

data class GroupChat(
    val id: String, val name: String, val memberIds: List<String>,
    val mode: String = "paralel", val pinned: Boolean = false,
    val unread: Int = 0, val lastAt: Long = System.currentTimeMillis(),
    val lastPreview: String = ""
)

data class NotebookNote(
    val id: String, val title: String, val body: String,
    val tags: String = "", val updatedAt: Long = System.currentTimeMillis()
)

data class PromptShortcut(
    val id: String, val trigger: String, val title: String, val body: String
)

data class IsolatedSite(
    val id: String, val label: String, val url: String,
    val accountLabel: String = ""
)

data class ApiAgent(
    val id: String, val name: String, val baseUrl: String,
    val model: String, val enabled: Boolean = true
)

data class ShareItem(
    val id: String, val fromName: String, val toName: String,
    val kind: String, val title: String, val pathOrUrl: String,
    val createdAt: Long = System.currentTimeMillis(), val read: Boolean = false
)

data class ActivityItem(
    val id: String, val actor: String, val verb: String, val kind: String,
    val title: String, val detail: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val read: Boolean = false, val shareId: String = ""
)

data class SyncState(
    val endpoint: String = "", val lastSyncAt: Long = 0L,
    val lastStatus: String = "Belum tersambung"
)

object QuotaCalc {
    // code79: hitung kuota lewat Rust core, fallback Kotlin sama.
    /** Persen terpakai 0..100, null bila tidak diketahui (jujur). */
    fun usedPct(used: Long?, total: Long?): Int? =
        HermesCoreNative.quotaUsedPct(used, total)
    fun remainingPct(usedPct: Int?): Int? =
        HermesCoreNative.quotaRemainingPct(usedPct)
    fun nearLimit(usedPct: Int?): Boolean =
        HermesCoreNative.quotaNearLimit(usedPct)
    fun label(a: PlatformAccount): String = when {
        a.quotaUsedPct == null -> "Kuota belum diisi (manual)"
        nearLimit(a.quotaUsedPct) -> "Kuota ${a.quotaUsedPct}% terpakai — mendekati habis"
        else -> "Kuota ${a.quotaUsedPct}% terpakai"
    }
}

/** Enkripsi payload sync AES-GCM; kunci turunan dari secret KeyVault.
 * code79: Rust core lebih dulu, fallback JCA Kotlin format sama. */
object SyncCrypto {
    fun encrypt(plain: String, secret: String): String {
        require(secret.isNotBlank()) { "Secret sync kosong." }
        HermesCoreNative.syncEncrypt(plain, secret)?.let { return it }
        val key = SecretKeySpec(
            MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()), "AES"
        )
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return java.util.Base64.getEncoder().encodeToString(iv) +
            "." + java.util.Base64.getEncoder().encodeToString(ct)
    }

    fun decrypt(payload: String, secret: String): String {
        HermesCoreNative.syncDecrypt(payload, secret)?.let { return it }
        val parts = payload.split(".", limit = 2)
        require(parts.size == 2) { "Payload sync tidak valid." }
        val key = SecretKeySpec(
            MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()), "AES"
        )
        val iv = java.util.Base64.getDecoder().decode(parts[0])
        val ct = java.util.Base64.getDecoder().decode(parts[1])
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }
}

class MultiAgentStore(private val dir: File) {
    private val file = File(dir, "multiagent.json")
    private val accounts = LinkedHashMap<String, PlatformAccount>()
    private val groups = LinkedHashMap<String, GroupChat>()
    private val notes = LinkedHashMap<String, NotebookNote>()
    private val shortcuts = LinkedHashMap<String, PromptShortcut>()
    private val sites = LinkedHashMap<String, IsolatedSite>()
    private val apiAgents = LinkedHashMap<String, ApiAgent>()
    private val shares = ArrayList<ShareItem>()
    private val activities = ArrayList<ActivityItem>()
    private var inviteCode: String = ""
    private var sync = SyncState()

    init { load(); seedIfEmpty() }

    @Synchronized fun reload() {
        accounts.clear(); groups.clear(); notes.clear(); shortcuts.clear()
        sites.clear(); apiAgents.clear(); shares.clear(); activities.clear()
        load(); seedIfEmpty()
    }

    private fun seedIfEmpty() {
        if (accounts.isEmpty()) {
            accounts["muse-utama"] = PlatformAccount(
                "muse-utama", "Akun Utama", "Muse · Meta"
            )
        }
        if (shortcuts.isEmpty()) {
            shortcuts["audit"] = PromptShortcut(
                "audit", "audit", "Audit mendetail",
                "Audit dan analisa mendetail, beri bukti, akar masalah, dan langkah perbaikan."
            )
            shortcuts["ringkas"] = PromptShortcut(
                "ringkas", "ringkas", "Ringkas",
                "Ringkas jadi poin keputusan, angka, dan satu aksi berikutnya."
            )
        }
    }

    // ---- Akun platform + kuota ----
    @Synchronized fun accounts(): List<PlatformAccount> = accounts.values.toList()
    @Synchronized fun addAccount(a: PlatformAccount): PlatformAccount {
        require(a.label.isNotBlank() && a.platform.isNotBlank()) { "Label/platform kosong." }
        val id = a.id.ifBlank { "akun-" + UUID.randomUUID().toString().take(8) }
        val saved = a.copy(id = id, quotaUsedPct = a.quotaUsedPct?.coerceIn(0, 100))
        accounts[id] = saved; save(); return saved
    }
    @Synchronized fun updateQuota(
        id: String, usedPct: Int?, extraLeft: Int?,
        resetDate: String, videoQuota: String, plan: String
    ): PlatformAccount {
        val old = accounts[id] ?: throw IllegalArgumentException("Akun tidak ada: $id")
        val updated = old.copy(
            quotaUsedPct = usedPct?.coerceIn(0, 100), extraLeft = extraLeft,
            resetDate = resetDate.trim(), videoQuota = videoQuota.trim(),
            plan = plan.ifBlank { old.plan }
        )
        accounts[id] = updated; save(); return updated
    }
    @Synchronized fun deleteAccount(id: String): Boolean {
        val removed = accounts.remove(id) != null
        if (removed) save()
        return removed
    }

    // ---- Grup ----
    @Synchronized fun groups(): List<GroupChat> =
        groups.values.sortedWith(
            compareByDescending<GroupChat> { it.pinned }.thenByDescending { it.lastAt }
        )
    @Synchronized fun addGroup(name: String, memberIds: List<String>, mode: String): GroupChat {
        require(name.isNotBlank()) { "Nama grup kosong." }
        require(memberIds.isNotEmpty()) { "Grup butuh minimal satu anggota." }
        val g = GroupChat(
            "grup-" + UUID.randomUUID().toString().take(8),
            name.trim(), memberIds.distinct(), mode.ifBlank { "paralel" }
        )
        groups[g.id] = g
        logActivityLocked("Kapten", "membuat grup", "grup", g.name,
            "${g.memberIds.size} anggota · mode ${g.mode}")
        save(); return g
    }
    @Synchronized fun touchGroup(id: String, preview: String, unreadDelta: Int = 0) {
        groups[id]?.let {
            groups[id] = it.copy(
                lastAt = System.currentTimeMillis(),
                lastPreview = preview.take(160),
                unread = (it.unread + unreadDelta).coerceAtLeast(0)
            ); save()
        }
    }
    @Synchronized fun setGroupPinned(id: String, pinned: Boolean) {
        groups[id]?.let { groups[id] = it.copy(pinned = pinned); save() }
    }
    @Synchronized fun markGroupRead(id: String) {
        groups[id]?.let { groups[id] = it.copy(unread = 0); save() }
    }
    @Synchronized fun deleteGroup(id: String): Boolean {
        val r = groups.remove(id) != null; if (r) save(); return r
    }

    // ---- Notebook ----
    @Synchronized fun notes(): List<NotebookNote> =
        notes.values.sortedByDescending { it.updatedAt }
    @Synchronized fun saveNote(id: String, title: String, body: String, tags: String): NotebookNote {
        require(title.isNotBlank()) { "Judul catatan kosong." }
        val nid = id.ifBlank { "note-" + UUID.randomUUID().toString().take(8) }
        val n = NotebookNote(nid, title.trim(), body, tags.trim())
        notes[nid] = n; save(); return n
    }
    @Synchronized fun deleteNote(id: String): Boolean {
        val r = notes.remove(id) != null; if (r) save(); return r
    }

    // ---- Shortcut ----
    @Synchronized fun shortcuts(): List<PromptShortcut> = shortcuts.values.toList()
    @Synchronized fun saveShortcut(trigger: String, title: String, body: String): PromptShortcut {
        val clean = trigger.trim().removePrefix("/").lowercase()
            .replace(Regex("[^a-z0-9_-]"), "")
        require(clean.isNotBlank() && body.isNotBlank()) { "Trigger/isi shortcut kosong." }
        val s = PromptShortcut(clean, clean, title.ifBlank { clean }, body)
        shortcuts[clean] = s; save(); return s
    }
    @Synchronized fun deleteShortcut(id: String): Boolean {
        val r = shortcuts.remove(id) != null; if (r) save(); return r
    }
    @Synchronized fun expandShortcut(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("/")) return text
        val parts = trimmed.removePrefix("/").split(Regex("\\s+"), limit = 2)
        val s = shortcuts[parts[0].lowercase()] ?: return text
        val rest = parts.getOrNull(1).orEmpty()
        return if (rest.isBlank()) s.body else s.body + "\n\n" + rest
    }

    // ---- Situs terisolasi ----
    @Synchronized fun sites(): List<IsolatedSite> = sites.values.toList()
    @Synchronized fun addSite(label: String, url: String, accountLabel: String): IsolatedSite {
        require(label.isNotBlank()) { "Label situs kosong." }
        val clean = url.trim()
        require(clean.startsWith("https://")) { "URL situs harus https:// resmi." }
        val s = IsolatedSite(
            "situs-" + UUID.randomUUID().toString().take(8),
            label.trim(), clean, accountLabel.trim()
        )
        sites[s.id] = s; save(); return s
    }
    @Synchronized fun deleteSite(id: String): Boolean {
        val r = sites.remove(id) != null; if (r) save(); return r
    }

    // ---- Agen API/CLI ----
    @Synchronized fun apiAgents(): List<ApiAgent> = apiAgents.values.toList()
    @Synchronized fun addApiAgent(name: String, baseUrl: String, model: String): ApiAgent {
        require(name.isNotBlank() && model.isNotBlank()) { "Nama/model agen kosong." }
        require(baseUrl.trim().startsWith("https://")) { "Base URL harus https://." }
        val a = ApiAgent(
            "api-" + UUID.randomUUID().toString().take(8),
            name.trim(), baseUrl.trim().trimEnd('/'), model.trim()
        )
        apiAgents[a.id] = a; save(); return a
    }
    @Synchronized fun deleteApiAgent(id: String): Boolean {
        val r = apiAgents.remove(id) != null; if (r) save(); return r
    }

    // ---- Share + aktivitas jaringan ----
    @Synchronized fun shares(): List<ShareItem> =
        shares.sortedByDescending { it.createdAt }
    @Synchronized fun activities(limit: Int = 50): List<ActivityItem> =
        activities.sortedByDescending { it.createdAt }.take(limit.coerceIn(1, 200))
    @Synchronized fun unreadActivity(): Int = activities.count { !it.read }
    @Synchronized fun markActivityRead() {
        for (i in activities.indices) activities[i] = activities[i].copy(read = true)
        for (i in shares.indices) shares[i] = shares[i].copy(read = true)
        save()
    }
    @Synchronized fun share(
        fromName: String, toName: String, kind: String,
        title: String, pathOrUrl: String
    ): ShareItem {
        require(title.isNotBlank()) { "Judul share kosong." }
        val s = ShareItem(
            "share-" + UUID.randomUUID().toString().take(8),
            fromName.ifBlank { "Hermes" }, toName.ifBlank { "Kapten" },
            kind.ifBlank { "file" }, title.trim(), pathOrUrl.trim()
        )
        shares += s
        logActivityLocked(
            s.fromName, "membagikan ${s.kind} kepada ${s.toName}",
            s.kind, s.title, s.pathOrUrl, s.id
        )
        save(); return s
    }
    @Synchronized fun logActivity(
        actor: String, verb: String, kind: String, title: String, detail: String = ""
    ) { logActivityLocked(actor, verb, kind, title, detail); save() }

    private fun logActivityLocked(
        actor: String, verb: String, kind: String,
        title: String, detail: String, shareId: String = ""
    ) {
        activities += ActivityItem(
            "act-" + UUID.randomUUID().toString().take(8),
            actor, verb, kind, title, detail, shareId = shareId
        )
        while (activities.size > 500) activities.removeAt(0)
        while (shares.size > 300) shares.removeAt(0)
    }

    // ---- Undangan jaringan Hermes sendiri ----
    @Synchronized fun inviteCode(): String {
        if (inviteCode.isBlank()) {
            inviteCode = "HERMES-" + UUID.randomUUID().toString()
                .replace("-", "").take(10).uppercase()
            save()
        }
        return inviteCode
    }
    @Synchronized fun rotateInvite(): String {
        inviteCode = "HERMES-" + UUID.randomUUID().toString()
            .replace("-", "").take(10).uppercase()
        save(); return inviteCode
    }

    // ---- Sync ----
    @Synchronized fun syncState(): SyncState = sync
    @Synchronized fun setSyncEndpoint(endpoint: String) {
        sync = sync.copy(
            endpoint = endpoint.trim(),
            lastStatus = if (endpoint.isBlank()) "Belum tersambung"
            else "Endpoint tersimpan, belum sync"
        ); save()
    }
    @Synchronized fun setSyncResult(ok: Boolean, message: String) {
        sync = sync.copy(
            lastSyncAt = if (ok) System.currentTimeMillis() else sync.lastSyncAt,
            lastStatus = message.take(200)
        ); save()
    }
    /** Payload non-secret untuk sync terenkripsi. */
    @Synchronized fun syncPayloadJson(): String = JSONObject()
        .put("version", "21.4-code78")
        .put("notes", JSONArray(notes.values.map {
            JSONObject().put("id", it.id).put("title", it.title)
                .put("body", it.body).put("tags", it.tags)
                .put("updated_at", it.updatedAt)
        }))
        .put("shortcuts", JSONArray(shortcuts.values.map {
            JSONObject().put("trigger", it.trigger).put("title", it.title)
                .put("body", it.body)
        }))
        .put("accounts", JSONArray(accounts.values.map {
            JSONObject().put("label", it.label).put("platform", it.platform)
                .put("plan", it.plan)
        }))
        .toString()

    private fun load() {
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText())
            inviteCode = root.optString("invite_code")
            root.optJSONObject("sync")?.let {
                sync = SyncState(
                    it.optString("endpoint"), it.optLong("last_sync_at"),
                    it.optString("last_status", "Belum tersambung")
                )
            }
            fun arr(name: String) = root.optJSONArray(name) ?: JSONArray()
            for (i in 0 until arr("accounts").length()) {
                val o = arr("accounts").getJSONObject(i)
                val a = PlatformAccount(
                    o.optString("id"), o.optString("label"), o.optString("platform"),
                    o.optString("email"), o.optString("plan", "Paket gratis"),
                    if (o.has("quota_used_pct") && !o.isNull("quota_used_pct"))
                        o.optInt("quota_used_pct") else null,
                    if (o.has("extra_left") && !o.isNull("extra_left"))
                        o.optInt("extra_left") else null,
                    o.optString("reset_date"), o.optString("video_quota"),
                    o.optBoolean("enabled", true), o.optLong("created_at")
                )
                if (a.id.isNotBlank()) accounts[a.id] = a
            }
            for (i in 0 until arr("groups").length()) {
                val o = arr("groups").getJSONObject(i)
                val members = o.optJSONArray("members") ?: JSONArray()
                val g = GroupChat(
                    o.optString("id"), o.optString("name"),
                    (0 until members.length()).map { members.optString(it) },
                    o.optString("mode", "paralel"), o.optBoolean("pinned"),
                    o.optInt("unread"), o.optLong("last_at"), o.optString("last_preview")
                )
                if (g.id.isNotBlank()) groups[g.id] = g
            }
            for (i in 0 until arr("notes").length()) {
                val o = arr("notes").getJSONObject(i)
                val n = NotebookNote(
                    o.optString("id"), o.optString("title"), o.optString("body"),
                    o.optString("tags"), o.optLong("updated_at")
                )
                if (n.id.isNotBlank()) notes[n.id] = n
            }
            for (i in 0 until arr("shortcuts").length()) {
                val o = arr("shortcuts").getJSONObject(i)
                val s = PromptShortcut(
                    o.optString("id"), o.optString("trigger"),
                    o.optString("title"), o.optString("body")
                )
                if (s.id.isNotBlank()) shortcuts[s.id] = s
            }
            for (i in 0 until arr("sites").length()) {
                val o = arr("sites").getJSONObject(i)
                val s = IsolatedSite(
                    o.optString("id"), o.optString("label"), o.optString("url"),
                    o.optString("account_label")
                )
                if (s.id.isNotBlank()) sites[s.id] = s
            }
            for (i in 0 until arr("api_agents").length()) {
                val o = arr("api_agents").getJSONObject(i)
                val a = ApiAgent(
                    o.optString("id"), o.optString("name"), o.optString("base_url"),
                    o.optString("model"), o.optBoolean("enabled", true)
                )
                if (a.id.isNotBlank()) apiAgents[a.id] = a
            }
            for (i in 0 until arr("shares").length()) {
                val o = arr("shares").getJSONObject(i)
                shares += ShareItem(
                    o.optString("id"), o.optString("from"), o.optString("to"),
                    o.optString("kind"), o.optString("title"), o.optString("path"),
                    o.optLong("created_at"), o.optBoolean("read")
                )
            }
            for (i in 0 until arr("activities").length()) {
                val o = arr("activities").getJSONObject(i)
                activities += ActivityItem(
                    o.optString("id"), o.optString("actor"), o.optString("verb"),
                    o.optString("kind"), o.optString("title"), o.optString("detail"),
                    o.optLong("created_at"), o.optBoolean("read"), o.optString("share_id")
                )
            }
        }
    }

    private fun save() {
        dir.mkdirs()
        val root = JSONObject()
            .put("version", "21.4-code78")
            .put("invite_code", inviteCode)
            .put("sync", JSONObject().put("endpoint", sync.endpoint)
                .put("last_sync_at", sync.lastSyncAt)
                .put("last_status", sync.lastStatus))
            .put("accounts", JSONArray(accounts.values.map { a ->
                JSONObject().put("id", a.id).put("label", a.label)
                    .put("platform", a.platform).put("email", a.email)
                    .put("plan", a.plan)
                    .put("quota_used_pct", a.quotaUsedPct ?: JSONObject.NULL)
                    .put("extra_left", a.extraLeft ?: JSONObject.NULL)
                    .put("reset_date", a.resetDate).put("video_quota", a.videoQuota)
                    .put("enabled", a.enabled).put("created_at", a.createdAt)
            }))
            .put("groups", JSONArray(groups.values.map { g ->
                JSONObject().put("id", g.id).put("name", g.name)
                    .put("members", JSONArray(g.memberIds)).put("mode", g.mode)
                    .put("pinned", g.pinned).put("unread", g.unread)
                    .put("last_at", g.lastAt).put("last_preview", g.lastPreview)
            }))
            .put("notes", JSONArray(notes.values.map { n ->
                JSONObject().put("id", n.id).put("title", n.title)
                    .put("body", n.body).put("tags", n.tags)
                    .put("updated_at", n.updatedAt)
            }))
            .put("shortcuts", JSONArray(shortcuts.values.map { s ->
                JSONObject().put("id", s.id).put("trigger", s.trigger)
                    .put("title", s.title).put("body", s.body)
            }))
            .put("sites", JSONArray(sites.values.map { s ->
                JSONObject().put("id", s.id).put("label", s.label)
                    .put("url", s.url).put("account_label", s.accountLabel)
            }))
            .put("api_agents", JSONArray(apiAgents.values.map { a ->
                JSONObject().put("id", a.id).put("name", a.name)
                    .put("base_url", a.baseUrl).put("model", a.model)
                    .put("enabled", a.enabled)
            }))
            .put("shares", JSONArray(shares.map { s ->
                JSONObject().put("id", s.id).put("from", s.fromName)
                    .put("to", s.toName).put("kind", s.kind).put("title", s.title)
                    .put("path", s.pathOrUrl).put("created_at", s.createdAt)
                    .put("read", s.read)
            }))
            .put("activities", JSONArray(activities.map { a ->
                JSONObject().put("id", a.id).put("actor", a.actor)
                    .put("verb", a.verb).put("kind", a.kind).put("title", a.title)
                    .put("detail", a.detail).put("created_at", a.createdAt)
                    .put("read", a.read).put("share_id", a.shareId)
            }))
        val tmp = File(dir, "multiagent.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText()); tmp.delete()
        }
    }
}
