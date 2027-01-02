package id.sukiapps.hermes.ui.multiagent
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.notif.MultiAgentNotifier
import id.sukiapps.hermes.data.notif.NotifGrouping
import id.sukiapps.hermes.domain.multiagent.*
import id.sukiapps.hermes.ui.agenthub.AgentHubViewModel
import id.sukiapps.hermes.ui.theme.HermesEmptyState
import id.sukiapps.hermes.ui.theme.HermesIcons
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * code78 — Multiagent + Jaringan Hermes (pola Diehao/Jaringan Muse,
 * identitas emas-obsidian Hermes, tanpa iklan, tanpa aset resmi pihak
 * lain). Kontak / Pesan / Jaringan / Profil, semua tombol nyata,
 * state berbagi dengan tool chat lewat database yang sama.
 * Batas: tanpa proxy pools, tanpa cookie-import, tanpa rotasi IP.
 * Jaringan ini jaringan Hermes sendiri, bukan Muse Network resmi.
 */
@Composable
fun MultiAgentScreen(
    onBack: () -> Unit,
    initialTab: String = "kontak",
    onOpenSettings: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    vm: AgentHubViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = vm.remote.multi
    var refresh by remember { mutableIntStateOf(0) }
    fun bump() { store.reload(); refresh++ }
    var tab by remember { mutableStateOf(initialTab) }
    var status by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<String?>(null) }
    var openGroup by remember { mutableStateOf<GroupChat?>(null) }
    var openSite by remember { mutableStateOf<IsolatedSite?>(null) }
    var editNote by remember { mutableStateOf<NotebookNote?>(null) }
    var quotaAccount by remember { mutableStateOf<PlatformAccount?>(null) }
    var busy by remember { mutableStateOf(false) }

    val accounts = remember(refresh) { store.accounts() }
    val groups = remember(refresh) { store.groups() }
    val agents = remember(refresh) { vm.remote.relayAgents() }
    val activities = remember(refresh) { store.activities() }
    val unread = remember(refresh) { store.unreadActivity() }

    fun toast(msg: String) {
        status = msg
        Toast.makeText(ctx, msg.take(160), Toast.LENGTH_SHORT).show()
    }

    Column(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali",
                    Modifier.size(HermesIcons.glyph))
            }
            Column(Modifier.weight(1f)) {
                Text(Lang.tr("Multiagent"), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text(
                    if (unread > 0) "$unread aktivitas belum dibaca"
                    else "Satu komando, semua agen beres",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { dialog = "tambah" }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Add, "Tambah", Modifier.size(HermesIcons.glyph),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (status.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            ) {
                Text(status, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp))
            }
        }
        // Tab kapsul ikon+label utuh (standar code77).
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.74f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    RoundedCornerShape(999.dp))
                .padding(5.dp)
        ) {
            listOf(
                Triple("kontak", Icons.Rounded.Contacts, "Kontak"),
                Triple("pesan", Icons.Rounded.ChatBubble, "Pesan"),
                Triple("jaringan", Icons.Rounded.Hub, "Jaringan"),
                Triple("profil", Icons.Rounded.Person, "Profil")
            ).forEach { (id, icon, label) ->
                val selected = tab == id
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                            else Color.Transparent
                        )
                        .clickable { tab = id }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(icon, label, Modifier.size(21.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Text(label, fontSize = 11.sp, letterSpacing = 0.4.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Box(Modifier.weight(1f)) {
            when (tab) {
                "kontak" -> KontakTab(
                    accounts = accounts, groups = groups, agents = agents,
                    onQuota = { quotaAccount = it },
                    onDeleteAccount = { store.deleteAccount(it.id); bump(); toast("Akun dihapus.") },
                    onOpenGroup = { openGroup = it; store.markGroupRead(it.id); bump() },
                    onBroadcast = { dialog = "broadcast" },
                    onAdd = { dialog = "tambah" }
                )
                "pesan" -> PesanTab(
                    groups = groups, accounts = accounts,
                    inbox = remember(refresh) { vm.remote.relayInbox() },
                    outbox = remember(refresh) { vm.remote.relayOutbox() },
                    onOpenGroup = { openGroup = it; store.markGroupRead(it.id); bump() },
                    onPin = { store.setGroupPinned(it.id, !it.pinned); bump() },
                    onBroadcast = { dialog = "broadcast" }
                )
                "jaringan" -> JaringanTab(
                    activities = activities, accounts = accounts, agents = agents,
                    groups = groups, unread = unread,
                    onConnect = { dialog = "undang" },
                    onOpenGroup = { openGroup = it; store.markGroupRead(it.id); bump() },
                    onMarkRead = { store.markActivityRead(); bump() },
                    onOpenShare = { share ->
                        val path = share.pathOrUrl
                        when {
                            path.startsWith("http") -> runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(path)))
                            }.onFailure { toast("Tidak bisa membuka tautan.") }
                            path.isNotBlank() && File(path).isFile -> toast(
                                "File ada di HP: ${File(path).name} (${File(path).length()} byte)"
                            )
                            else -> toast("Share tercatat: ${share.title}")
                        }
                    }
                )
                else -> ProfilTab(
                    store = store, accounts = accounts, busy = busy,
                    onEditNote = { editNote = it },
                    onAddNote = { dialog = "note" },
                    onAddShortcut = { dialog = "shortcut" },
                    onAddSite = { dialog = "site" },
                    onOpenSite = { openSite = it },
                    onAddApi = { dialog = "api" },
                    onSyncConfig = { dialog = "sync" },
                    onSyncNow = {
                        busy = true
                        scope.launch {
                            val r = vm.remote.multiSyncPush()
                            busy = false; bump(); toast(r.first)
                        }
                    },
                    onBroadcast = { dialog = "broadcast" },
                    onGroupChat = { dialog = "group" },
                    onSettings = onOpenSettings,
                    onAppearance = onOpenAppearance,
                    onChanged = { bump() },
                    toast = ::toast
                )
            }
        }
    }

    // ---------- Dialog ----------
    when (dialog) {
        "tambah" -> SimpleDialog("Tambah", onDismiss = { dialog = null }) {
            listOf(
                Triple(Icons.Rounded.Groups, "Grup chat baru", "group"),
                Triple(Icons.Rounded.PersonAdd, "Tambah akun Muse", "account"),
                Triple(Icons.Rounded.AutoAwesome, "Tambah akun Gemini/ChatGPT/dll", "account"),
                Triple(Icons.Rounded.Language, "Situs AI terisolasi", "site"),
                Triple(Icons.Rounded.Api, "Agen API/CLI", "api")
            ).forEach { (icon, label, target) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable { dialog = target }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, null, Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Text(
                "Login resmi oleh Kapten per akun. Tanpa cookie-import, " +
                    "tanpa proxy, tanpa rotasi IP.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        "account" -> AccountDialog(onDismiss = { dialog = null }) { label, platform, email ->
            runCatching {
                val a = store.addAccount(PlatformAccount("", label, platform, email))
                store.logActivity("Kapten", "menambah akun", "akun", a.label, a.platform)
                dialog = null; bump(); toast("Akun ${a.label} tersimpan.")
            }.onFailure { toast(it.message ?: "Gagal tambah akun.") }
        }
        "group" -> GroupDialog(agents.map { it.id }, onDismiss = { dialog = null }) { name, members, mode ->
            runCatching {
                val g = store.addGroup(name, members, mode)
                dialog = null; bump(); toast("Grup ${g.name} dibuat.")
            }.onFailure { toast(it.message ?: "Gagal buat grup.") }
        }
        "broadcast" -> BroadcastDialog(groups, agents.size, onDismiss = { dialog = null }) { body, groupId ->
            dialog = null; busy = true
            scope.launch {
                val r = vm.remote.multiBroadcast(body, groupId)
                busy = false; bump(); toast(r.first.take(300))
            }
        }
        "note" -> NoteDialog(editNote, onDismiss = { dialog = null; editNote = null }) { title, body, tags ->
            runCatching {
                store.saveNote(editNote?.id.orEmpty(), title, body, tags)
                dialog = null; editNote = null; bump(); toast("Catatan tersimpan.")
            }.onFailure { toast(it.message ?: "Gagal simpan catatan.") }
        }
        "shortcut" -> ShortcutDialog(onDismiss = { dialog = null }) { trigger, title, body ->
            runCatching {
                val s = store.saveShortcut(trigger, title, body)
                dialog = null; bump(); toast("Shortcut /${s.trigger} tersimpan.")
            }.onFailure { toast(it.message ?: "Gagal simpan shortcut.") }
        }
        "site" -> SiteDialog(onDismiss = { dialog = null }) { label, url, account ->
            runCatching {
                store.addSite(label, url, account)
                dialog = null; bump(); toast("Situs terisolasi tersimpan.")
            }.onFailure { toast(it.message ?: "Gagal tambah situs.") }
        }
        "api" -> ApiDialog(onDismiss = { dialog = null }) { name, base, model, key ->
            runCatching {
                val a = store.addApiAgent(name, base, model)
                if (key.isNotBlank()) {
                    KeyVault.putSecret(ctx, "api_agent_" + a.id + "_key", key.trim())
                }
                dialog = null; bump(); toast("Agen API ${a.name} tersimpan, key di KeyVault.")
            }.onFailure { toast(it.message ?: "Gagal tambah agen API.") }
        }
        "sync" -> SyncDialog(store.syncState().endpoint, onDismiss = { dialog = null }) { endpoint, token, secret ->
            store.setSyncEndpoint(endpoint)
            if (token.isNotBlank()) KeyVault.putSecret(ctx, "multiagent_sync_token", token.trim())
            if (secret.isNotBlank()) KeyVault.putSecret(ctx, "multiagent_sync_secret", secret.trim())
            dialog = null; bump(); toast("Konfigurasi sync tersimpan, secret di KeyVault.")
        }
        "undang" -> InviteDialog(store.inviteCode(),
            onRotate = { store.rotateInvite(); bump() },
            onDismiss = { dialog = null })
    }
    if (editNote != null && dialog == null) dialog = "note"
    quotaAccount?.let { account ->
        QuotaDialog(account, onDismiss = { quotaAccount = null }) { used, extra, reset, video, plan ->
            val updated = store.updateQuota(account.id, used, extra, reset, video, plan)
            if (NotifGrouping.shouldNotifyQuota(account.quotaUsedPct, updated.quotaUsedPct)) {
                MultiAgentNotifier.quota(ctx, updated.label, updated.quotaUsedPct ?: 0)
            }
            quotaAccount = null; bump(); toast("Kuota ${updated.label} diperbarui.")
        }
    }
    openGroup?.let { group ->
        GroupChatDialog(
            group = group,
            messages = remember(refresh) {
                (vm.remote.relayInbox(50) + vm.remote.relayOutbox(50))
                    .filter { it.topic.contains(group.name) || it.to in group.memberIds }
                    .sortedBy { it.createdAt }
            },
            onDismiss = { openGroup = null },
            onSend = { body ->
                busy = true
                scope.launch {
                    val r = vm.remote.multiBroadcast(body, group.id)
                    busy = false; bump(); toast(r.first.take(300))
                }
            }
        )
    }
    openSite?.let { site ->
        SiteWebDialog(site, onDismiss = { openSite = null })
    }
    if (busy) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    }
}

// ================= Kontak =================
@Composable
private fun KontakTab(
    accounts: List<PlatformAccount>, groups: List<GroupChat>,
    agents: List<id.sukiapps.hermes.domain.relay.RelayAgent>,
    onQuota: (PlatformAccount) -> Unit,
    onDeleteAccount: (PlatformAccount) -> Unit,
    onOpenGroup: (GroupChat) -> Unit,
    onBroadcast: () -> Unit, onAdd: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(Lang.tr("Grup chat saya"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
        }
        if (groups.isEmpty()) {
            item {
                HermesEmptyState(
                    "Belum ada grup", "Buat grup agen untuk broadcast dan tugas tim.",
                    "Buat grup", onAdd, Icons.Rounded.Groups
                )
            }
        }
        items(groups, key = { it.id }) { g ->
            GlassCard(Modifier.clickable { onOpenGroup(g) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarStack(g.memberIds)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.name, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text("${g.memberIds.size} member · mode ${g.mode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (g.unread > 0) Badge { Text(g.unread.toString()) }
                }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Lang.tr("Akun platform"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onBroadcast) {
                    Icon(Icons.Rounded.Campaign, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp)); Text(Lang.tr("Broadcast"))
                }
            }
        }
        items(accounts, key = { it.id }) { a ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarCircle(a.label, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.label, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(8.dp))
                            Chip(a.platform)
                        }
                        Text(
                            a.plan + (if (a.email.isNotBlank()) " · ${a.email}" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        if (a.quotaUsedPct != null) {
                            LinearProgressIndicator(
                                progress = { a.quotaUsedPct / 100f },
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = if (QuotaCalc.nearLimit(a.quotaUsedPct))
                                    MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                            Text(
                                "${a.quotaUsedPct}% terpakai" +
                                    (a.extraLeft?.let { " · Extra sisa $it" } ?: "") +
                                    (if (a.resetDate.isNotBlank()) " · reset ${a.resetDate}" else "") +
                                    (if (a.videoQuota.isNotBlank()) " · video ${a.videoQuota}" else ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(Lang.tr("Kuota belum diisi (manual, tidak dikarang)"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { onQuota(a) }) {
                        Icon(Icons.Rounded.Tune, "Atur kuota", Modifier.size(21.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { onDeleteAccount(a) }) {
                        Icon(Icons.Rounded.Delete, "Hapus akun", Modifier.size(21.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            Text(Lang.tr("Agen relay"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
        }
        items(agents, key = { it.id }) { agent ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarCircle(agent.name, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(agent.name, fontWeight = FontWeight.SemiBold)
                        Text("${agent.role} · ${agent.capabilities}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.size(9.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                    Spacer(Modifier.width(6.dp))
                    Text(agent.status, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item { Spacer(Modifier.height(90.dp)) }
    }
}

// ================= Pesan =================
@Composable
private fun PesanTab(
    groups: List<GroupChat>, accounts: List<PlatformAccount>,
    inbox: List<id.sukiapps.hermes.domain.relay.RelayMessage>,
    outbox: List<id.sukiapps.hermes.domain.relay.RelayMessage>,
    onOpenGroup: (GroupChat) -> Unit, onPin: (GroupChat) -> Unit,
    onBroadcast: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Semua") }
    val platforms = listOf("Semua", "Grup") + accounts.map { it.platform }.distinct()
    val filtered = groups.filter {
        (filter == "Semua" || filter == "Grup") &&
            (query.isBlank() || it.name.contains(query, true) ||
                it.lastPreview.contains(query, true))
    }
    Column {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text(Lang.tr("Cari percakapan…")) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(21.dp)) },
            singleLine = true, shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            platforms.forEach { p ->
                FilterChip(
                    selected = filter == p, onClick = { filter = p },
                    label = { Text(p) }
                )
            }
            AssistChip(onClick = onBroadcast, label = { Text(Lang.tr("1-Klik Broadcast")) },
                leadingIcon = { Icon(Icons.Rounded.Campaign, null, Modifier.size(18.dp)) })
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    HermesEmptyState(
                        "Belum ada percakapan grup",
                        "Grup dan broadcast agen akan muncul di sini, urut terbaru.",
                        "Broadcast sekarang", onBroadcast, Icons.Rounded.ChatBubble
                    )
                }
            }
            items(filtered, key = { it.id }) { g ->
                GlassCard(Modifier.clickable { onOpenGroup(g) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            AvatarStack(g.memberIds)
                            Box(Modifier.size(10.dp).align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(g.name, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false))
                                if (g.pinned) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Rounded.PushPin, "Disematkan",
                                        Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.weight(1f))
                                Text(relativeTime(g.lastAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                g.lastPreview.ifBlank { "${g.memberIds.size} member · mode ${g.mode}" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            accounts.firstOrNull()?.let { a ->
                                Text(QuotaCalc.label(a),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (g.unread > 0) Badge { Text(g.unread.toString()) }
                        IconButton(onClick = { onPin(g) }) {
                            Icon(Icons.Rounded.PushPin,
                                if (g.pinned) "Lepas sematan" else "Sematkan",
                                Modifier.size(20.dp),
                                tint = if (g.pinned) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Inbox relay (${inbox.size}) · Outbox (${outbox.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
            }
            items(inbox.take(20), key = { "in-" + it.id }) { m ->
                GlassCard {
                    Text("${m.from} → ${m.to} · ${m.status}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text(m.body, style = MaterialTheme.typography.bodySmall,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
}

// ================= Jaringan =================
@Composable
private fun JaringanTab(
    activities: List<ActivityItem>, accounts: List<PlatformAccount>,
    agents: List<id.sukiapps.hermes.domain.relay.RelayAgent>,
    groups: List<GroupChat>, unread: Int,
    onConnect: () -> Unit, onOpenGroup: (GroupChat) -> Unit,
    onMarkRead: () -> Unit, onOpenShare: (ShareItem) -> Unit
) {
    val storeActivities = activities
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarCircle("Hermes", 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Lang.tr("Hermes Utama"), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        Text(
                            activities.firstOrNull()?.let {
                                "${it.actor} ${it.verb}: ${it.title}"
                            } ?: "Siap menerima tugas agen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (unread > 0) Badge { Text(unread.toString()) }
                }
            }
        }
        item {
            Text(Lang.tr("Jaringan Hermes"), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            Text(
                "Jaringan agen dan perangkat Kapten sendiri. Bukan Muse " +
                    "Network resmi Meta — tidak ada API resmi untuk itu dari APK.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onConnect() }) {
                    Box(
                        Modifier.size(58.dp).clip(CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, "Hubungkan", Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(Lang.tr("Hubungkan"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                agents.forEach { agent ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            AvatarCircle(agent.name, 58.dp)
                            Box(Modifier.size(22.dp).align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SmartToy, null, Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(agent.name, fontSize = 11.sp, maxLines = 1)
                    }
                }
                groups.forEach { g ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onOpenGroup(g) }) {
                        AvatarStack(g.memberIds, 58.dp)
                        Spacer(Modifier.height(5.dp))
                        Text(g.name, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Lang.tr("Aktivitas"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (unread > 0) TextButton(onClick = onMarkRead) { Text(Lang.tr("Tandai dibaca")) }
            }
        }
        if (storeActivities.isEmpty()) {
            item {
                HermesEmptyState(
                    "Belum ada aktivitas",
                    "Broadcast, A2A, dan share file/goal/ide akan tercatat di sini.",
                    "Hubungkan agen", onConnect, Icons.Rounded.Hub
                )
            }
        }
        items(storeActivities, key = { it.id }) { act ->
            GlassCard {
                Row(verticalAlignment = Alignment.Top) {
                    AvatarCircle(act.actor, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${act.actor} ${act.verb}",
                            fontWeight = FontWeight.SemiBold)
                        Text(relativeTime(act.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.fillMaxWidth().clickable {
                                onOpenShare(
                                    ShareItem(act.shareId, act.actor, "Kapten",
                                        act.kind, act.title, act.detail, act.createdAt)
                                )
                            }
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(kindIcon(act.kind), null, Modifier.size(24.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(act.title, fontWeight = FontWeight.Medium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (act.detail.isNotBlank()) Text(
                                        act.detail, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.Rounded.MoreVert, "Opsi", Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (!act.read) Box(Modifier.size(9.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        item { Spacer(Modifier.height(90.dp)) }
    }
}

// ================= Profil =================
@Composable
private fun ProfilTab(
    store: MultiAgentStore, accounts: List<PlatformAccount>, busy: Boolean,
    onEditNote: (NotebookNote) -> Unit, onAddNote: () -> Unit,
    onAddShortcut: () -> Unit, onAddSite: () -> Unit,
    onOpenSite: (IsolatedSite) -> Unit, onAddApi: () -> Unit,
    onSyncConfig: () -> Unit, onSyncNow: () -> Unit,
    onBroadcast: () -> Unit, onGroupChat: () -> Unit,
    onSettings: () -> Unit, onAppearance: () -> Unit,
    onChanged: () -> Unit, toast: (String) -> Unit
) {
    val ctx = LocalContext.current
    val sync = store.syncState()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            GlassCard {
                Text(Lang.tr("Dashboard kuota & sign-in"), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                accounts.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarCircle(a.label, 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${a.label} · ${a.platform}", fontWeight = FontWeight.Medium)
                            Text(QuotaCalc.label(a) +
                                (if (a.resetDate.isNotBlank()) " · reset ${a.resetDate}" else ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Chip(a.plan)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onGroupChat, shape = RoundedCornerShape(999.dp)) {
                        Icon(Icons.Rounded.Groups, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(Lang.tr("Grup multi-akun"))
                    }
                    OutlinedButton(onClick = onBroadcast, shape = RoundedCornerShape(999.dp)) {
                        Icon(Icons.Rounded.Campaign, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(Lang.tr("Broadcast"))
                    }
                }
            }
        }
        item { SectionTitle("AI provider plugins", Icons.Rounded.Extension) }
        item {
            GlassCard {
                listOf(
                    "Muse · Meta" to accounts.any { it.platform.contains("Muse", true) },
                    "Gemini · Google" to accounts.any { it.platform.contains("Gemini", true) },
                    "ChatGPT · OpenAI" to accounts.any { it.platform.contains("ChatGPT", true) },
                    "API/CLI OpenAI-compatible" to store.apiAgents().isNotEmpty(),
                    "Local Built-in Brain" to false
                ).forEach { (name, active) ->
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 5.dp)) {
                        Icon(Icons.Rounded.SmartToy, null, Modifier.size(21.dp),
                            tint = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Text(name, Modifier.weight(1f))
                        Chip(if (active) "Aktif" else "Belum terhubung")
                    }
                }
                Text(
                    "Local Built-in Brain: model lokal di HP belum terpasang " +
                        "sebagai provider Hermes; agen memakai key API di KeyVault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item { SectionTitle("Global Notebook", Icons.Rounded.MenuBook, onAddNote) }
        if (store.notes().isEmpty()) {
            item {
                HermesEmptyState("Notebook kosong",
                    "Catatan Markdown dan snippet tersimpan lokal, ikut sync terenkripsi.",
                    "Tulis catatan", onAddNote, Icons.Rounded.MenuBook)
            }
        }
        items(store.notes(), key = { it.id }) { note ->
            GlassCard(Modifier.clickable { onEditNote(note) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(note.title, fontWeight = FontWeight.SemiBold)
                        Text(note.body, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (note.tags.isNotBlank()) Text(note.tags,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = {
                        store.deleteNote(note.id); onChanged(); toast("Catatan dihapus.")
                    }) {
                        Icon(Icons.Rounded.Delete, "Hapus", Modifier.size(20.dp))
                    }
                }
            }
        }
        item { SectionTitle("Prompt shortcuts", Icons.Rounded.Bolt, onAddShortcut) }
        items(store.shortcuts(), key = { it.id }) { s ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Chip("/" + s.trigger)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontWeight = FontWeight.Medium)
                        Text(s.body, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        store.deleteShortcut(s.id); onChanged(); toast("Shortcut dihapus.")
                    }) {
                        Icon(Icons.Rounded.Delete, "Hapus", Modifier.size(20.dp))
                    }
                }
            }
        }
        item { SectionTitle("Situs AI terisolasi", Icons.Rounded.Language, onAddSite) }
        if (store.sites().isEmpty()) {
            item {
                HermesEmptyState("Belum ada situs",
                    "Tambah ChatGPT/Claude/Gemini, login resmi oleh Kapten di WebView.",
                    "Tambah situs", onAddSite, Icons.Rounded.Language)
            }
        }
        items(store.sites(), key = { it.id }) { site ->
            GlassCard(Modifier.clickable { onOpenSite(site) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Language, null, Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(site.label, fontWeight = FontWeight.SemiBold)
                        Text(site.url + (if (site.accountLabel.isNotBlank())
                            " · ${site.accountLabel}" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = {
                        store.deleteSite(site.id); onChanged(); toast("Situs dihapus.")
                    }) {
                        Icon(Icons.Rounded.Delete, "Hapus", Modifier.size(20.dp))
                    }
                }
            }
        }
        item { SectionTitle("Agen API/CLI", Icons.Rounded.Api, onAddApi) }
        items(store.apiAgents(), key = { it.id }) { a ->
            val keySaved = KeyVault.getSecret(ctx, "api_agent_" + a.id + "_key").isNotBlank()
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Api, null, Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontWeight = FontWeight.SemiBold)
                        Text("${a.model} · ${a.baseUrl} · key " +
                            if (keySaved) "tersimpan" else "belum",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        KeyVault.clearSecret(ctx, "api_agent_" + a.id + "_key")
                        store.deleteApiAgent(a.id); onChanged(); toast("Agen API dihapus.")
                    }) {
                        Icon(Icons.Rounded.Delete, "Hapus", Modifier.size(20.dp))
                    }
                }
            }
        }
        item { SectionTitle("Encrypted sync", Icons.Rounded.Lock) }
        item {
            GlassCard {
                Text(sync.lastStatus, fontWeight = FontWeight.Medium)
                Text(
                    if (sync.endpoint.isBlank())
                        "Endpoint belum diisi. Data lokal tetap jalan penuh."
                    else "Endpoint: ${sync.endpoint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (sync.lastSyncAt > 0) Text(
                    "Terakhir: " + SimpleDateFormat("d MMM HH.mm", Locale("id", "ID"))
                        .format(Date(sync.lastSyncAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSyncConfig, shape = RoundedCornerShape(999.dp)) {
                        Text(Lang.tr("Konfigurasi"))
                    }
                    Button(onClick = onSyncNow, enabled = !busy,
                        shape = RoundedCornerShape(999.dp)) {
                        Text(if (busy) "Sync…" else "Sync sekarang")
                    }
                }
            }
        }
        item { SectionTitle("Lainnya", Icons.Rounded.Settings) }
        item {
            GlassCard {
                listOf(
                    Triple(Icons.Rounded.Settings, "Pengaturan", onSettings),
                    Triple(Icons.Rounded.Palette, "Tampilan", onAppearance),
                    Triple(Icons.Rounded.SystemUpdate, "Update & GitHub", onSettings)
                ).forEach { (icon, label, action) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .clickable { action() }.padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, null, Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(label, Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(90.dp)) }
    }
}

// ================= Komponen =================
@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.74f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun AvatarCircle(name: String, size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = (size.value * 0.38f).sp
        )
    }
}

@Composable
private fun AvatarStack(members: List<String>, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(Modifier.width(size + 18.dp).height(size)) {
        members.take(3).forEachIndexed { i, member ->
            Box(Modifier.offset(x = (i * 14).dp)) {
                AvatarCircle(member, size)
            }
        }
        if (members.isEmpty()) AvatarCircle("Grup", size)
    }
}

@Composable
private fun Chip(text: String) {
    Surface(shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1)
    }
}

@Composable
private fun SectionTitle(title: String, icon: ImageVector, onAdd: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (onAdd != null) IconButton(onClick = onAdd) {
            Icon(Icons.Rounded.Add, "Tambah $title", Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun kindIcon(kind: String): ImageVector = when (kind.lowercase()) {
    "space" -> Icons.Rounded.GridView
    "goal", "sasaran" -> Icons.Rounded.Flag
    "ide", "idea" -> Icons.Rounded.Lightbulb
    "grup", "group" -> Icons.Rounded.Groups
    "broadcast" -> Icons.Rounded.Campaign
    "akun" -> Icons.Rounded.Person
    "tim" -> Icons.Rounded.Groups
    else -> Icons.Rounded.Description
}

private fun relativeTime(at: Long): String {
    if (at <= 0) return ""
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 60_000 -> "baru saja"
        diff < 3_600_000 -> "${diff / 60_000} mnt lalu"
        diff < 86_400_000 -> "${diff / 3_600_000} jam lalu"
        diff < 7 * 86_400_000 -> "${diff / 86_400_000} hari lalu"
        else -> SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(Date(at))
    }
}

// ================= Dialog =================
@Composable
private fun SimpleDialog(
    title: String, onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(Lang.tr("Tutup")) } }
    )
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String,
    password: Boolean = false, singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = singleLine, shape = RoundedCornerShape(16.dp),
        visualTransformation = if (password) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun AccountDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("Muse · Meta") }
    var email by remember { mutableStateOf("") }
    SimpleDialog("Tambah akun", onDismiss) {
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Muse · Meta", "Gemini · Google", "ChatGPT · OpenAI",
                "Claude · Anthropic", "Lainnya").forEach { p ->
                FilterChip(selected = platform == p, onClick = { platform = p },
                    label = { Text(p) })
            }
        }
        Field(label, { label = it }, "Nama akun")
        Field(email, { email = it }, "Email (opsional)")
        Button(onClick = { onSave(label, platform, email) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan akun"))
        }
    }
}

@Composable
private fun QuotaDialog(
    account: PlatformAccount, onDismiss: () -> Unit,
    onSave: (Int?, Int?, String, String, String) -> Unit
) {
    var used by remember { mutableStateOf(account.quotaUsedPct?.toString().orEmpty()) }
    var extra by remember { mutableStateOf(account.extraLeft?.toString().orEmpty()) }
    var reset by remember { mutableStateOf(account.resetDate) }
    var video by remember { mutableStateOf(account.videoQuota) }
    var plan by remember { mutableStateOf(account.plan) }
    SimpleDialog("Kuota ${account.label}", onDismiss) {
        Text(Lang.tr("Kuota diisi manual dari yang Kapten lihat di platform. ") +
            "Hermes tidak mengarang angka yang tidak bisa dibaca.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Field(used, { used = it.filter { c -> c.isDigit() } }, "Persen terpakai 0-100")
        Field(extra, { extra = it.filter { c -> c.isDigit() } }, "Extra sisa (opsional)")
        Field(reset, { reset = it }, "Tanggal reset mingguan (mis. Senin 12 Jan)")
        Field(video, { video = it }, "Kuota video (opsional)")
        Field(plan, { plan = it }, "Paket")
        Button(onClick = {
            onSave(used.toIntOrNull(), extra.toIntOrNull(), reset, video, plan)
        }, shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan kuota"))
        }
    }
}

@Composable
private fun GroupDialog(
    agentIds: List<String>, onDismiss: () -> Unit,
    onSave: (String, List<String>, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("paralel") }
    val selected = remember { mutableStateListOf<String>() }
    SimpleDialog("Grup chat baru", onDismiss) {
        Field(name, { name = it }, "Nama grup")
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("paralel", "review", "relay", "commander").forEach { m ->
                FilterChip(selected = mode == m, onClick = { mode = m },
                    label = { Text(m) })
            }
        }
        agentIds.forEach { id ->
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable {
                        if (id in selected) selected.remove(id) else selected.add(id)
                    }.padding(vertical = 6.dp)) {
                Checkbox(checked = id in selected, onCheckedChange = {
                    if (it) selected.add(id) else selected.remove(id)
                })
                Text(id)
            }
        }
        Button(onClick = { onSave(name, selected.toList(), mode) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Buat grup"))
        }
    }
}

@Composable
private fun BroadcastDialog(
    groups: List<GroupChat>, agentCount: Int, onDismiss: () -> Unit,
    onSend: (String, String) -> Unit
) {
    var body by remember { mutableStateOf("") }
    var groupId by remember { mutableStateOf("") }
    SimpleDialog("1-Klik Broadcast", onDismiss) {
        Text("Target: ${if (groupId.isBlank()) "$agentCount agen tim aktif"
        else groups.firstOrNull { it.id == groupId }?.name ?: "grup"}. " +
            "Balasan masuk inbox, jujur QUEUED bila key belum ada.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = groupId.isBlank(), onClick = { groupId = "" },
                label = { Text(Lang.tr("Tim aktif")) })
            groups.forEach { g ->
                FilterChip(selected = groupId == g.id, onClick = { groupId = g.id },
                    label = { Text(g.name) })
            }
        }
        Field(body, { body = it }, "Isi broadcast", singleLine = false)
        Button(onClick = { onSend(body, groupId) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Campaign, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp)); Text(Lang.tr("Kirim broadcast"))
        }
    }
}

@Composable
private fun NoteDialog(
    existing: NotebookNote?, onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var body by remember { mutableStateOf(existing?.body.orEmpty()) }
    var tags by remember { mutableStateOf(existing?.tags.orEmpty()) }
    SimpleDialog(if (existing == null) "Catatan baru" else "Edit catatan", onDismiss) {
        Field(title, { title = it }, "Judul")
        Field(body, { body = it }, "Isi Markdown", singleLine = false)
        Field(tags, { tags = it }, "Tag (opsional)")
        Button(onClick = { onSave(title, body, tags) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan catatan"))
        }
    }
}

@Composable
private fun ShortcutDialog(
    onDismiss: () -> Unit, onSave: (String, String, String) -> Unit
) {
    var trigger by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    SimpleDialog("Prompt shortcut", onDismiss) {
        Field(trigger, { trigger = it }, "Trigger (tanpa /)")
        Field(title, { title = it }, "Judul")
        Field(body, { body = it }, "Isi prompt", singleLine = false)
        Button(onClick = { onSave(trigger, title, body) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan shortcut"))
        }
    }
}

@Composable
private fun SiteDialog(
    onDismiss: () -> Unit, onSave: (String, String, String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var account by remember { mutableStateOf("") }
    SimpleDialog("Situs AI terisolasi", onDismiss) {
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "ChatGPT" to "https://chatgpt.com",
                "Claude" to "https://claude.ai",
                "Gemini" to "https://gemini.google.com"
            ).forEach { (name, u) ->
                FilterChip(selected = url == u,
                    onClick = { label = name; url = u }, label = { Text(name) })
            }
        }
        Field(label, { label = it }, "Nama situs")
        Field(url, { url = it }, "URL https resmi")
        Field(account, { account = it }, "Label akun (opsional)")
        Button(onClick = { onSave(label, url, account) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan situs"))
        }
    }
}

@Composable
private fun ApiDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("https://") }
    var model by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    SimpleDialog("Agen API/CLI", onDismiss) {
        Field(name, { name = it }, "Nama agen")
        Field(base, { base = it }, "Base URL OpenAI-compatible")
        Field(model, { model = it }, "Model")
        Field(key, { key = it }, "API key (KeyVault, opsional)", password = true)
        Button(onClick = { onSave(name, base, model, key) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan agen"))
        }
    }
}

@Composable
private fun SyncDialog(
    currentEndpoint: String, onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var endpoint by remember { mutableStateOf(currentEndpoint) }
    var token by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    SimpleDialog("Encrypted sync", onDismiss) {
        Text(Lang.tr("Payload notebook/shortcut/konfigurasi dienkripsi AES-GCM ") +
            "sebelum dikirim. Token dan secret hanya di KeyVault.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Field(endpoint, { endpoint = it }, "Endpoint https sync")
        Field(token, { token = it }, "Token endpoint (KeyVault)", password = true)
        Field(secret, { secret = it }, "Secret enkripsi (KeyVault)", password = true)
        Button(onClick = { onSave(endpoint, token, secret) },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan konfigurasi"))
        }
    }
}

@Composable
private fun InviteDialog(code: String, onRotate: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    SimpleDialog("Hubungkan ke Jaringan Hermes", onDismiss) {
        Text(
            "Undang agen, akun, atau perangkat Kapten sendiri dengan kode ini. " +
                "Ini jaringan Hermes sendiri, bukan Muse Network resmi Meta.",
            style = MaterialTheme.typography.bodyMedium
        )
        Surface(shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()) {
            Text(code, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                clipboard.setText(AnnotatedString(code))
                Toast.makeText(ctx, "Kode disalin.", Toast.LENGTH_SHORT).show()
            }, shape = RoundedCornerShape(999.dp)) { Text(Lang.tr("Salin kode")) }
            OutlinedButton(onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT,
                        "Hubungkan ke Jaringan Hermes saya dengan kode $code")
                }
                ctx.startActivity(Intent.createChooser(intent, "Bagikan undangan"))
            }, shape = RoundedCornerShape(999.dp)) { Text(Lang.tr("Bagikan")) }
            TextButton(onClick = onRotate) { Text(Lang.tr("Kode baru")) }
        }
    }
}

@Composable
private fun GroupChatDialog(
    group: GroupChat,
    messages: List<id.sukiapps.hermes.domain.relay.RelayMessage>,
    onDismiss: () -> Unit, onSend: (String) -> Unit
) {
    var body by remember { mutableStateOf("") }
    SimpleDialog(group.name, onDismiss) {
        Text("${group.memberIds.size} member · mode ${group.mode} · " +
            group.memberIds.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (messages.isEmpty()) Text(Lang.tr("Belum ada pesan grup. Kirim tugas pertama."),
            style = MaterialTheme.typography.bodyMedium)
        messages.takeLast(20).forEach { m ->
            Surface(shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("${m.from} → ${m.to} · ${m.status}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold)
                    Text(m.body, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Field(body, { body = it }, "Tugas untuk grup", singleLine = false)
        Button(onClick = { if (body.isNotBlank()) { onSend(body); body = "" } },
            shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Send, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp)); Text(Lang.tr("Kirim ke grup"))
        }
    }
}

@Composable
private fun SiteWebDialog(site: IsolatedSite, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(site.label, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "Login resmi oleh Kapten di WebView Hermes. " +
                        "Hermes tidak mengambil cookie atau sesi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(site.url)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(520.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(Lang.tr("Tutup")) } }
    )
}
