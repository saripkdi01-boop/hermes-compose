package id.sukiapps.hermes.ui.agenthub
import id.sukiapps.hermes.domain.Language as Lang

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.agenthub.AgentHubStore
import id.sukiapps.hermes.data.agenthub.ConfigurableMediaGenerator
import id.sukiapps.hermes.data.agenthub.SearchProvider
import id.sukiapps.hermes.data.agenthub.searchSearxng
import id.sukiapps.hermes.data.agenthub.searchWithFallback
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.data.mcp.McpClient
import id.sukiapps.hermes.data.mcp.McpServerConfig
import id.sukiapps.hermes.data.work.ScheduledPromptWorker
import id.sukiapps.hermes.domain.memory.MemorySection
import id.sukiapps.hermes.domain.memory.MemoryV2
import id.sukiapps.hermes.domain.phase23.*
import id.sukiapps.hermes.domain.planning.*
import id.sukiapps.hermes.domain.skills.SkillCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Agent Hub (putaran 2): wiring UI nyata untuk skills, memory v2,
 * projects, canvas, branching, RAG, MCP, deep research, voice,
 * sandbox, scheduled, provider search/media, konteks, trace,
 * dan mesin planning plan→execute→verify.
 * Hasil tiap fitur bisa dikirim sebagai konteks chat berikutnya.
 */
@Composable
fun AgentHubScreen(
    onBack: () -> Unit,
    onOpenMintaFitur: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    vm: AgentHubViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf("Konektor") }
    var status by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    // Anti-sampah (Suki): hanya fitur end-to-end yang langsung
    // terpakai. Draft/pajangan/BELUM/interface-only dihapus dari
    // permukaan; data & domain code lama tidak dihapus.
    // code69: semua fitur disatukan di Konektor, daftar vertikal ikon.
    val sections = listOf(
        "Konektor", "Relay/A2A", "Design/Coding/Test Lab", "Manus", "Browser", "Jembatan Zoro", "Python", "Tool/Repo", "Riset Web",
        "Memory", "Skill", "Pencarian Lokal", "Konteks", "Upgrade Diri"
    )
    val icons = mapOf(
        "Konektor" to "◆", "Relay/A2A" to "◈", "Design/Coding/Test Lab" to "⬢", "Manus" to "✦", "Browser" to "◎", "Jembatan Zoro" to "⇄",
        "Python" to "⌘", "Tool/Repo" to "⬡", "Riset Web" to "⌕",
        "Memory" to "◉", "Skill" to "✦", "Pencarian Lokal" to "⌂",
        "Konteks" to "☰", "Upgrade Diri" to "↗"
    )
    fun note(s: String) { status = s }
    fun toChat(text: String, label: String) {
        AgentHubStore.setPendingContext(ctx, text)
        AgentHubStore.appendTrace(ctx, TraceEvent(
            System.currentTimeMillis(), "to_chat", label))
        note("$label siap sebagai konteks pesan chat berikutnya. Buka tab Chat lalu kirim pesan.")
    }

    Column(Modifier.fillMaxSize()
        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 12.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Icon(
                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(Lang.tr("Kembali"))
            }
            Spacer(Modifier.weight(1f))
            Text(Lang.tr("Hermes Agent by SukiApps"), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        id.sukiapps.hermes.ui.theme.HermesStoryReveal(0) {
            id.sukiapps.hermes.ui.theme.HermesEditorialHero(
                eyebrow = "Satu Komando, Semua Beres",
                title = Lang.tr("Agent Hub"),
                subtitle = "Hanya fitur yang benar-benar jalan. Aksi sensitif selalu lewat izin Kapten; secret hanya di KeyVault."
            )
        }
        if (section == "Konektor") {
            Text(Lang.tr("Konektor — Satu Komando, Semua Beres"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            sections.drop(1).forEachIndexed { idx, s ->
                id.sukiapps.hermes.ui.theme.HermesStoryReveal(idx + 1) {
                Card(onClick = { section = s }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(icons[s] ?: "•", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(s, Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge)
                        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                }
            }
        } else {
            TextButton(onClick = { section = "Konektor" }) { Text(Lang.tr("Kembali ke Konektor")) }
        }
        if (status.isNotBlank()) {
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(status, Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            key(section, refresh) {
                when (section) {
                    "Relay/A2A" -> RelaySection(vm, ::note)
                    "Design/Coding/Test Lab" -> LabSection(vm, ::note)
                    "Manus" -> Text("Manus — agent task API, bukan provider chat. Isi API key di Pengaturan → Konektor, lalu minta lewat chat: manus_task. Setiap tugas wajib izin kamu karena menghabiskan kredit Manus.")
                    "Jembatan Zoro" -> BridgeSection(vm, ::note)
                    "Python" -> PythonSection(vm, ::note)
                    "Tool/Repo" -> ToolsSection(vm, ::note)
                    "Browser" -> BrowserSection(vm, ::note)
                    "Upgrade Diri" -> UpgradeSection(vm, ::note)
                    "Riset Web" -> ResearchSection(vm, ::note)
                    "Skill" -> SkillCatalogSection(::note, ::toChat) { refresh++ }
                    "Memory" -> MemorySection(::note) { refresh++ }
                    "Pencarian Lokal" -> LocalSearchSection(::note, ::toChat)
                    "Konteks" -> ContextSection(vm, ::note)
                    else -> ContextSection(vm, ::note)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun NextSection(vm: AgentHubViewModel, note: (String) -> Unit,
                        toChat: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reminder by remember { mutableStateOf("") }
    var ocrResult by remember { mutableStateOf("") }
    val ocrLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val image = com.google.mlkit.vision.common.InputImage
                    .fromFilePath(ctx, uri)
                com.google.mlkit.vision.text.TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions
                        .DEFAULT_OPTIONS
                ).process(image)
                    .addOnSuccessListener { r ->
                        ocrResult = r.text.ifBlank {
                            "(OCR selesai, tidak ada teks terbaca)"
                        }
                    }
                    .addOnFailureListener { e ->
                        ocrResult = "OCR gagal: ${e.message}"
                    }
            }.onFailure { ocrResult = "OCR gagal: ${it.message}" }
        }
    }
    Text(Lang.tr("Fitur berikutnya"), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)

    Text(Lang.tr("SearXNG satu ketuk (Termux di HP ini)"),
        style = MaterialTheme.typography.titleSmall)
    Text(Lang.tr("Cek sehat nyata ke 127.0.0.1:8888. Nyalakan/matikan mengirim ") +
        "perintah ke Termux bila Termux mengizinkan aplikasi luar " +
        "(allow-external-apps); bila ditolak, perintah disalin untuk " +
        "ditempel — status tidak diklaim berhasil tanpa cek sehat.",
        style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            scope.launch {
                val r = id.sukiapps.hermes.data.agenthub.SearchProvider
                    .searchSearxng("http://127.0.0.1:8888", "hermes")
                note(r.fold(
                    { "SearXNG SEHAT: ${it.size} hasil uji." },
                    { "SearXNG TIDAK sehat: ${it.message}" }))
            }
        }) { Text(Lang.tr("Cek sehat")) }
        OutlinedButton(onClick = {
            note(termuxCommand(ctx,
                id.sukiapps.hermes.domain.next.NextFeatures.SEARXNG_START_CMD))
        }) { Text(Lang.tr("Nyalakan")) }
        OutlinedButton(onClick = {
            note(termuxCommand(ctx,
                id.sukiapps.hermes.domain.next.NextFeatures.SEARXNG_STOP_CMD))
        }) { Text(Lang.tr("Matikan")) }
    }

    Text(Lang.tr("Ekspor relay (satu .txt)"), style = MaterialTheme.typography.titleSmall)
    Button(onClick = {
        scope.launch {
            val soul = id.sukiapps.hermes.data.agent.AgentFiles
                .read(ctx, "soul.md")
            val mem = id.sukiapps.hermes.data.agent.AgentFiles
                .read(ctx, "memory.md")
            val todo = id.sukiapps.hermes.data.agent.AgentFiles
                .read(ctx, "todo.md")
            val text = id.sukiapps.hermes.domain.next.NextFeatures
                .relayText(Lang.tr("soul+memory+todo"), soul, mem, todo, "")
            val f = java.io.File(AgentHubStore.sandboxDir(ctx), "relay-hermes.txt")
            f.writeText(text)
            note("Relay tersimpan: sandbox/${f.name} (${text.length} karakter). " +
                "Satu file teks siap ditempel ke Claude/Gemini.")
        }
    }) { Text(Lang.tr("Buat file relay")) }

    Text(Lang.tr("Pengingat dari chat"), style = MaterialTheme.typography.titleSmall)
    Field(reminder, { reminder = it },
        "Contoh: ingatkan beli semen 30 menit lagi / jam 19:30")
    Button(onClick = {
        val cal = java.util.Calendar.getInstance()
        val now = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 +
            cal.get(java.util.Calendar.MINUTE)
        val parsed = id.sukiapps.hermes.domain.next.NextFeatures
            .parseReminder(reminder, now)
        if (parsed == null) {
            note("Format belum dikenali. Pakai: ingatkan <isi> " +
                "<N> menit lagi, atau ingatkan <isi> jam HH:MM.")
        } else {
            id.sukiapps.hermes.data.work.ScheduledPromptWorker
                .scheduleOnce(ctx, "Pengingat: ${parsed.text}",
                    parsed.delayMinutes)
            note("Pengingat \"${parsed.text}\" dijadwalkan " +
                "${parsed.delayMinutes} menit lagi (WorkManager).")
        }
    }) { Text(Lang.tr("Jadwalkan pengingat")) }

    Text(Lang.tr("OCR foto dokumen (ML Kit on-device)"),
        style = MaterialTheme.typography.titleSmall)
    Button(onClick = { ocrLauncher.launch("image/*") }) {
        Text(Lang.tr("Pilih foto dokumen"))
    }
    if (ocrResult.isNotBlank()) {
        Text(ocrResult, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { toChat(ocrResult, "Hasil OCR") }) {
            Text(Lang.tr("Kirim hasil OCR ke chat"))
        }
    }

    Text(Lang.tr("Ringkasan suara harian"), style = MaterialTheme.typography.titleSmall)
    Button(onClick = {
        scope.launch {
            val todo = id.sukiapps.hermes.data.agent.AgentFiles
                .read(ctx, "todo.md")
            val summary = id.sukiapps.hermes.domain.next.NextFeatures
                .dailySummary(todo, AgentHubStore.readTrace(ctx, 200).size,
                    AgentHubStore.listSkills(ctx).size)
            note(summary)
            val tts = android.speech.tts.TextToSpeech(ctx) { status ->
                if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                    // diisi di bawah lewat instance yang sama
                }
            }
            tts.language = java.util.Locale("id", "ID")
            tts.speak(summary,
                android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "daily")
        }
    }) { Text(Lang.tr("Bacakan ringkasan hari ini")) }

    Text(Lang.tr("Mode offline model lokal"), style = MaterialTheme.typography.titleSmall)
    Text(Lang.tr("Preset endpoint llama.cpp/Termux OpenAI-compatible ") +
        "http://127.0.0.1:8080/v1. Model lokal harus jalan di Termux; " +
        "Hermes tidak mengklaim offline sebelum endpoint itu menjawab. " +
        "Ganti base URL di Pengaturan > Model/API bila memakai preset ini.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = {
        scope.launch {
            val r = id.sukiapps.hermes.data.agenthub.SearchProvider
                .searchSearxng(
                    id.sukiapps.hermes.domain.next.NextFeatures
                        .OFFLINE_BASE.removeSuffix("/v1"), "ping")
            note("Endpoint lokal belum dibuktikan dari tombol ini: " +
                "nyalakan llama.cpp di Termux lalu uji chat. " +
                "Hasil probe mentah: " + r.fold(
                    { "menjawab" }, { it.message ?: "tidak menjawab" }))
        }
    }) { Text(Lang.tr("Cek endpoint lokal")) }
}

private fun termuxCommand(ctx: android.content.Context, cmd: String): String {
    val intent = android.content.Intent().apply {
        setClassName("com.termux", "com.termux.app.RunCommandService")
        action = "com.termux.RUN_COMMAND"
        putExtra("com.termux.RUN_COMMAND_PATH",
            "/data/data/com.termux/files/usr/bin/bash")
        putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
            arrayOf("-lc", cmd))
        putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
    }
    return try {
        ctx.startService(intent)
        "Perintah dikirim ke Termux. Buktikan dengan tombol Cek sehat."
    } catch (e: Exception) {
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(Lang.tr("searxng"), cmd))
        "Termux menolak perintah luar (${e.message}). Perintah sudah " +
            "disalin — tempel di Termux: $cmd"
    }
}

@Composable
private fun AgentFilesSection(note: (String) -> Unit, bump: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<String?>(null) }
    var content by remember { mutableStateOf("") }
    Text(Lang.tr("Folder workflow/agent files (profil Hermes)"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(Lang.tr("Satu sumber kebenaran: file ini dibaca chat/tools berikutnya; ") +
        "hasil chat (memory write-back, todo, skill terpasang) kembali " +
        "ke file ini. features.md read-only.")
    id.sukiapps.hermes.data.agent.AgentFiles.listAll(ctx)
        .forEach { (name, exists) ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(10.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (exists) "Status: ADA" else "Status: BELUM ADA",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = {
                        open = name
                        scope.launch {
                            content = id.sukiapps.hermes.data.agent
                                .AgentFiles.read(ctx, name)
                        }
                    }) { Text(if (exists) "Buka" else "Buat") }
                }
            }
        }
    // Skill terinstall juga file .md (agenthub/skills/).
    val skillFiles = AgentHubStore.listSkills(ctx)
    Text("SKILL.md terinstall (${skillFiles.size}): " +
        (skillFiles.joinToString { "skills/${it.meta.name}.md" }
            .ifBlank { "(belum ada — lihat Katalog Skill)" }),
        style = MaterialTheme.typography.bodySmall)
    open?.let { name ->
        Text("Isi $name", style = MaterialTheme.typography.titleSmall)
        Field(content, { content = it }, name, false, 10)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = name != "features.md",
                onClick = {
                    scope.launch {
                        id.sukiapps.hermes.data.agent.AgentFiles
                            .write(ctx, name, content)
                        note("$name tersimpan — berlaku di chat/tools berikutnya.")
                        bump()
                    }
                }
            ) { Text(Lang.tr("Simpan")) }
            OutlinedButton(onClick = { open = null }) { Text(Lang.tr("Tutup")) }
        }
        if (name == "features.md") Text(
            "features.md read-only (manual fitur aplikasi).",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun UpgradeSection(onOpen: () -> Unit) {
    Text(Lang.tr("Upgrade diri otomatis (Minta Fitur)"), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(Lang.tr("Status tahap: 1 tulis permintaan → 2 AI buat draf patch → ") +
        "3 kamu review → 4 push lewat PermissionGate → 5 GitHub Actions " +
        "auto-build. Belum push = belum ada perubahan; cocok perubahan kecil.")
    Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Text(Lang.tr("Buka Minta Fitur"))
    }
}

@Composable
private fun SkillCatalogSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit, bump: () -> Unit
) {
    val ctx = LocalContext.current
    val installedDocs = AgentHubStore.listSkills(ctx)
    val installed = installedDocs.map { it.meta.name }.toSet()
    Text(Lang.tr("Skill yang bisa langsung dipasang & dimuat ke chat"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    installedDocs.forEach { doc ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(doc.meta.name + " — TERPASANG",
                    style = MaterialTheme.typography.labelLarge)
                Text(doc.meta.description, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val loaded = SkillCatalog.loadApproved(doc, true)
                        if (loaded != null) toChat(loaded, "Skill ${doc.meta.name}")
                    }) { Text(Lang.tr("Setujui & muat ke chat")) }
                    OutlinedButton(onClick = {
                        AgentHubStore.deleteSkill(ctx, doc.meta.name)
                        note("Skill ${doc.meta.name} dihapus."); bump()
                    }) { Text(Lang.tr("Hapus")) }
                }
            }
        }
    }
    val catalog = listOf(
        "ringkas-chat" to "Meringkas percakapan jadi poin keputusan.",
        "riset-bersitasi" to "Riset web bersitasi via SearXNG lokal.",
        "review-kode" to "Review kode: bug, keamanan, penyederhanaan.",
        "tulis-pesan-wa" to "Draf pesan WhatsApp sopan dan singkat.",
        "cek-harga-properti" to "Bandingkan harga properti dari data user."
    ).filter { it.first !in installed }
    catalog.forEach { (name, desc) ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.labelLarge)
                Text(desc, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    val md = "---\nname: $name\ndescription: $desc\n---\n" +
                        "Ikuti skill $name: $desc"
                    val saved = AgentHubStore.saveSkill(ctx, md)
                    note(if (saved != null) "Skill $name terpasang."
                        else "Gagal memasang $name.")
                    if (saved != null) bump()
                }) { Text(Lang.tr("Pasang skill")) }
            }
        }
    }
}

@Composable
private fun LocalSearchSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val cfg = remember { AgentHubStore.providerConfig(ctx) }
    var searxUrl by remember {
        mutableStateOf(cfg.optString("searxng_url").takeIf { it.isNotBlank() }
            ?: "http://127.0.0.1:8888")
    }
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun runSearch() {
        if (busy) return
        busy = true
        scope.launch {
            SearchProvider.searchSearxng(searxUrl.trim(), query.ifBlank { "Hermes" }).fold(
                onSuccess = {
                    failed = false
                    result = SearchProvider.cited(it).ifBlank { "Tidak ada hasil." }
                    note("Pencarian lokal sehat: ${it.size} sumber.")
                },
                onFailure = {
                    failed = true
                    result = "Pencarian lokal belum hidup di HP ini. " +
                        "Nyalakan SearXNG di Termux, lalu coba lagi."
                    note("Pencarian lokal belum hidup.")
                }
            )
            busy = false
        }
    }
    Text(Lang.tr("Pencarian lokal di HP ini"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(Lang.tr("Chat hanya memakai pencarian lokal ini. Bila mati, Hermes ") +
        "bilang jujur dan tidak pindah diam-diam ke layanan lain.",
        style = MaterialTheme.typography.bodySmall)
    Field(searxUrl, { searxUrl = it }, "Alamat pencarian lokal")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val c = JSONObject(cfg.toString()).apply { put("searxng_url", searxUrl.trim()) }
            AgentHubStore.saveProviderConfig(ctx, c)
            note("Alamat pencarian tersimpan.")
        }) { Text(Lang.tr("Simpan")) }
        OutlinedButton(onClick = {
            clipboard.setText(androidx.compose.ui.text.AnnotatedString(
                id.sukiapps.hermes.domain.next.NextFeatures.SEARXNG_START_CMD))
            note("Perintah menyalakan pencarian disalin. Tempel di Termux.")
        }) { Text(Lang.tr("Salin perintah nyalakan")) }
    }
    Field(query, { query = it }, "Uji pencarian")
    Button(enabled = !busy, onClick = { runSearch() }) {
        Text(if (busy) "Mencari…" else "Cek & cari")
    }
    if (result.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(result, Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (failed) {
                Button(enabled = !busy, onClick = { runSearch() }) { Text(Lang.tr("Coba lagi")) }
                OutlinedButton(onClick = {
                    note(termuxCommand(ctx,
                        id.sukiapps.hermes.domain.next.NextFeatures.SEARXNG_START_CMD))
                }) { Text(Lang.tr("Nyalakan di Termux")) }
            }
            OutlinedButton(
                enabled = !failed,
                onClick = { toChat(result, "Hasil pencarian lokal") }
            ) { Text(Lang.tr("Kirim ke chat")) }
        }
    }
}

/**
 * code73 — Relay/A2A: broadcast ke agent lokal terdaftar
 * (riset/coding/browser), inbox/outbox durable yang sama dengan
 * tool relay_broadcast/a2a_send/a2a_inbox di chat.
 */
@Composable
private fun RelaySection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var topic by remember { mutableStateOf("umum") }
    var body by remember { mutableStateOf("") }
    var snapshot by remember { mutableStateOf(vm.remote.relaySnapshot()) }
    var accounts by remember { mutableStateOf(vm.remote.relayAccounts()) }
    var activeId by remember { mutableStateOf(vm.remote.relayActiveAccountId()) }
    var newLabel by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var newQuota by remember { mutableStateOf("") }
    var accountKey by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    fun refresh() {
        snapshot = vm.remote.relaySnapshot()
        accounts = vm.remote.relayAccounts()
        activeId = vm.remote.relayActiveAccountId()
    }
    Text(Lang.tr("Relay/A2A + Multi-Account + Tim Agent"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(
        "Akun Muse AI sah milikmu terisolasi per akun: agent, tim, " +
            "inbox/outbox, dan kuota manual dipisah. Broadcast/tugas " +
            "tim diproses model paralel (rem 1200 token/agent), " +
            "balasan masuk inbox. Relay antar-perangkat belum live; " +
            "tanpa API key pesan tetap QUEUED jujur.",
        style = MaterialTheme.typography.bodySmall
    )
    Text(Lang.tr("Akun Muse AI"), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
    accounts.forEach { a ->
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                (if (a.id == activeId) "● " else "○ ") + a.label +
                    if (a.email.isNotBlank()) " · " + a.email else "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            if (a.id != activeId) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val ok = vm.gate.request(
                            "Multi-account Hermes",
                            "Pindah akun aktif ke '${a.label}'?",
                            DangerLevel.HIGH
                        )
                        if (ok) note(vm.remote.relaySwitchAccount(a.id))
                        refresh()
                    }
                }) { Text(Lang.tr("Pakai")) }
                OutlinedButton(onClick = {
                    scope.launch {
                        val ok = vm.gate.request(
                            "Multi-account Hermes",
                            "Hapus akun '${a.label}' beserta agent/tim/" +
                                "pesan/key-nya? Akun aktif dan data HP " +
                                "lain tidak tersentuh.",
                            DangerLevel.HIGH
                        )
                        if (ok) note(vm.remote.relayDeleteAccount(a.id))
                        refresh()
                    }
                }) { Text(Lang.tr("Hapus")) }
            } else {
                Text(Lang.tr("aktif"), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Field(newLabel, { newLabel = it }, "Label akun baru (mis. Akun Kerja)")
    Field(newEmail, { newEmail = it }, "Email/username tampilan (opsional)")
    Field(newQuota, { newQuota = it }, "Kuota manual (opsional, mis. 80% tersisa)")
    Button(
        enabled = newLabel.isNotBlank(),
        onClick = {
            note(vm.remote.relayAddAccount(
                newLabel.trim(), newEmail.trim(), newQuota.trim()))
            newLabel = ""; newEmail = ""; newQuota = ""
            refresh()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Tambah akun + tim/agent sendiri")) }
    OutlinedTextField(
        value = accountKey, onValueChange = { accountKey = it },
        label = { Text(Lang.tr("API key akun aktif (tersimpan terenkripsi, tidak ditampilkan)")) },
        visualTransformation =
            androidx.compose.ui.text.input.PasswordVisualTransformation(),
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    OutlinedButton(
        enabled = accountKey.isNotBlank(),
        onClick = {
            note(vm.remote.relaySaveAccountKey(accountKey))
            accountKey = ""
            refresh()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Simpan key akun aktif ke KeyVault")) }
    Text(Lang.tr("Broadcast & tugas tim"), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
    Field(topic, { topic = it }, "Topic broadcast")
    Field(body, { body = it }, "Isi broadcast / tugas tim",
        singleLine = false, minLines = 3)
    Button(
        enabled = !running && body.isNotBlank(),
        onClick = {
            scope.launch {
                val ok = vm.gate.request(
                    "Relay/A2A Hermes",
                    "Broadcast ke tim akun aktif dan proses via model?\n\n" +
                        body.take(1200),
                    DangerLevel.HIGH
                )
                if (!ok) { note("Ditolak; broadcast tidak dikirim."); return@launch }
                running = true
                note("Broadcast jalan… agent memproses paralel.")
                val r = vm.remote.relayBroadcastUi(body.trim(), topic.trim())
                running = false
                refresh()
                note(r.first)
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(if (running) "Memproses…" else "Broadcast ke semua agent tim") }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("commander", "paralel", "review", "relay").forEach { mode ->
            OutlinedButton(
                enabled = !running && body.isNotBlank(),
                onClick = {
                    scope.launch {
                        val ok = vm.gate.request(
                            "Tim Agent Hermes",
                            "Jalankan tugas tim mode $mode?\n\n" +
                                body.take(1200),
                            DangerLevel.HIGH
                        )
                        if (!ok) {
                            note("Ditolak; tugas tim tidak dijalankan.")
                            return@launch
                        }
                        running = true
                        note("Tugas tim mode $mode jalan…")
                        val r = vm.remote.relayTeamTask(mode, body.trim())
                        running = false
                        refresh()
                        note(r.first)
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text(mode) }
        }
    }
    OutlinedButton(onClick = {
        refresh()
        note("Akun/tim/inbox/outbox dimuat ulang.")
    }, modifier = Modifier.fillMaxWidth()) { Text(Lang.tr("Muat ulang status")) }
    Card(Modifier.fillMaxWidth()) {
        Text(snapshot, Modifier.padding(10.dp),
            style = MaterialTheme.typography.bodySmall)
    }
}


/**
 * code74 — Design/Coding/Test Lab: panel fungsional terhubung state
 * yang sama dengan tool chat design_brief/design_analyze/
 * penpot_task/code_task/ui_test/model_status/project_status.
 */
@Composable
private fun LabSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("Design") }
    var snapshot by remember { mutableStateOf(vm.remote.labSnapshot()) }
    var instruction by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var projectName by remember { mutableStateOf("") }
    var projectRepo by remember { mutableStateOf("") }
    var backendLabel by remember { mutableStateOf("Backend Bengkel") }
    var backendUrl by remember { mutableStateOf("") }
    var backendToken by remember { mutableStateOf("") }
    var routerRole by remember { mutableStateOf("designer") }
    var routerModel by remember { mutableStateOf("qwen3.5:4b") }
    fun refresh() { snapshot = vm.remote.labSnapshot() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            running = true
            note("Menganalisis screenshot…")
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use {
                        it.readBytes()
                    }
                }.getOrNull()
            }
            val r = vm.remote.labDesignAnalyze(
                uri.lastPathSegment ?: "screenshot", bytes, instruction)
            running = false
            refresh()
            note(r.first)
        }
    }

    Text(Lang.tr("Design / Coding / Test Lab"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(
        "Hermes komandan, backend bengkel. Brief & analisis jalan " +
            "lokal sekarang; Penpot/OpenCode/Playwright adalah job " +
            "backend — antre durable jujur bila backend offline, " +
            "hasil balik ke inbox relay + artifact project.",
        style = MaterialTheme.typography.bodySmall
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Design", "Coding", "Test").forEach { t ->
            if (t == tab) {
                Button(onClick = { tab = t }, modifier = Modifier.weight(1f)) {
                    Text(t + " Lab")
                }
            } else {
                OutlinedButton(onClick = { tab = t },
                    modifier = Modifier.weight(1f)) { Text(t + " Lab") }
            }
        }
    }
    Field(instruction, { instruction = it },
        when (tab) {
            "Design" -> "Instruksi brief / tugas Penpot / catatan screenshot"
            "Coding" -> "Tugas kode kecil: satu komponen/file per tugas"
            else -> "URL / tugas tes UI desktop+mobile+aksesibilitas"
        }, singleLine = false, minLines = 3)

    if (tab == "Design") {
        Button(
            enabled = !running && instruction.isNotBlank(),
            onClick = {
                scope.launch {
                    running = true
                    note("Membuat brief/PRD…")
                    val r = vm.remote.labDesignBrief(instruction.trim())
                    running = false; refresh(); note(r.first)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(Lang.tr("Buat brief / PRD (artifact project)")) }
        OutlinedButton(
            enabled = !running,
            onClick = { picker.launch("image/*") },
            modifier = Modifier.fillMaxWidth()
        ) { Text(Lang.tr("Pilih screenshot → analisis UI")) }
    }
    Button(
        enabled = !running && instruction.isNotBlank(),
        onClick = {
            scope.launch {
                val type = when (tab) {
                    "Design" -> "penpot"; "Coding" -> "code"; else -> "test"
                }
                val ok = vm.gate.request(
                    "Lab Hermes code74",
                    "Buat job $type dan kirim ke backend bengkel bila " +
                        "online (antre durable bila offline)?\n\n" +
                        instruction.take(1200),
                    DangerLevel.HIGH
                )
                if (!ok) { note("Ditolak; job tidak dibuat."); return@launch }
                running = true
                note("Job $type dibuat…")
                val r = vm.remote.labEnqueueJob(type, instruction.trim())
                running = false; refresh(); note(r.first)
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(when (tab) {
            "Design" -> "Kirim tugas Penpot ke backend"
            "Coding" -> "Kirim tugas OpenCode ke backend"
            else -> "Kirim tes Playwright ke backend"
        })
    }
    OutlinedButton(
        enabled = !running && instruction.isNotBlank(),
        onClick = {
            scope.launch {
                val ok = vm.gate.request(
                    "Tim Agent Lab",
                    "Jalankan alur tim brief→desain→kode→review→tes " +
                        "(mode relay, rem 1200 token/agent)?\n\n" +
                        instruction.take(1200),
                    DangerLevel.HIGH
                )
                if (!ok) { note("Ditolak; alur tim tidak jalan."); return@launch }
                running = true
                note("Alur tim Lab jalan…")
                val r = vm.remote.relayTeamTask("relay",
                    "Alur Lab brief→desain→kode→review→tes untuk: " +
                        instruction.trim())
                running = false; refresh(); note(r.first)
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Alur tim: brief → desain → kode → review → tes")) }

    Text(Lang.tr("Project workspace"), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
    Field(projectName, { projectName = it }, "Nama project baru")
    Field(projectRepo, { projectRepo = it }, "Repo URL (opsional)")
    OutlinedButton(
        enabled = projectName.isNotBlank(),
        onClick = {
            note(vm.remote.labAddProject(
                projectName.trim(), "", projectRepo.trim()))
            projectName = ""; projectRepo = ""; refresh()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Tambah project (terisolasi per akun)")) }

    Text(Lang.tr("Backend bengkel"), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
    Field(backendLabel, { backendLabel = it }, "Label backend")
    Field(backendUrl, { backendUrl = it },
        "Base URL backend (mis. http://100.x.x.x:8766)")
    OutlinedTextField(
        value = backendToken, onValueChange = { backendToken = it },
        label = { Text(Lang.tr("Token backend (KeyVault, tidak ditampilkan)")) },
        visualTransformation =
            androidx.compose.ui.text.input.PasswordVisualTransformation(),
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    OutlinedButton(
        onClick = {
            note(vm.remote.labSaveBackend(
                backendLabel.trim(), backendUrl.trim(), backendToken))
            backendToken = ""; refresh()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Simpan backend + token ke KeyVault")) }
    Button(
        enabled = !running,
        onClick = {
            scope.launch {
                running = true
                note("Cek kesehatan backend + sinkron job antre…")
                val r = vm.remote.labHealthAndSync()
                running = false; refresh(); note(r.first)
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Cek Kesehatan + Sinkron Job")) }

    Text(Lang.tr("Model router per peran"), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = {
                val roles = listOf("ux-researcher", "designer", "coder",
                    "reviewer", "tester", "autocomplete", "embedding")
                routerRole = roles[(roles.indexOf(routerRole) + 1) % roles.size]
            },
            modifier = Modifier.weight(1f)
        ) { Text("Peran: $routerRole") }
    }
    Field(routerModel, { routerModel = it },
        "Model untuk $routerRole (mis. qwen3.5:4b)")
    OutlinedButton(
        enabled = routerModel.isNotBlank(),
        onClick = {
            note(vm.remote.labSetRouter(routerRole, routerModel.trim()))
            refresh()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(Lang.tr("Simpan model router")) }

    OutlinedButton(onClick = {
        refresh(); note("Status Lab dimuat ulang.")
    }, modifier = Modifier.fillMaxWidth()) { Text(Lang.tr("Muat ulang status Lab")) }
    Card(Modifier.fillMaxWidth()) {
        Text(snapshot, Modifier.padding(10.dp),
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String,
    singleLine: Boolean = true, minLines: Int = 1
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = singleLine,
        minLines = minLines
    )
}

@Composable
private fun PlanningSection(
    vm: AgentHubViewModel, note: (String) -> Unit,
    toChat: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var goal by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<AgentPlan?>(null) }
    var running by remember { mutableStateOf(false) }
    Text(Lang.tr("Mesin planning: rencana terlihat dulu, read-only jalan ") +
        "otomatis, tulis wajib izin, hasil diverifikasi.")
    Field(goal, { goal = it }, "Tujuan (boleh berisi URL / kata riset / tulis)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            plan = PlanBuilder.fromGoal(goal)
            note(plan!!.validate() ?: "Rencana dibuat. Periksa lalu jalankan.")
        }) { Text(Lang.tr("Buat rencana")) }
        Button(enabled = plan != null && !running, onClick = {
            val p = plan ?: return@Button
            running = true
            scope.launch {
                val done = PlanningEngine.run(p, StepExecutor { step ->
                    when {
                        step.action.startsWith("web_fetch:") -> {
                            val url = step.action.removePrefix("web_fetch:")
                            WebFetchConnector().fetch(url).getOrElse {
                                "ERROR: ${it.message?.take(160)}"
                            }.let { "[Sumber: $url]\n" + it.take(3000) }
                        }
                        step.action.startsWith("search:") -> {
                            val q = step.action.removePrefix("search:")
                            val cfg = AgentHubStore.providerConfig(ctx)
                            val ep = cfg.optString("search_endpoint")
                            val key = withContext(Dispatchers.IO) {
                                KeyVault.getSecret(ctx, SearchProvider.KEY_SECRET)
                            }
                            (if (ep.isBlank()) SearchProvider.searchSearxng(
                                cfg.optString("searxng_url")
                                    .takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8888", q)
                            else SearchProvider.search(
                                SearchProvider.Config(ep), key, q)).fold(
                                onSuccess = { SearchProvider.cited(it)
                                    .ifBlank { "Tidak ada hasil search." } },
                                onFailure = { "Search belum tersedia: ${it.message}" }
                            )
                        }
                        step.action.startsWith("write:") ->
                            "Aksi tulis disiapkan untuk chat (belum dieksekusi di sini): " +
                                step.action.removePrefix("write:").take(300)
                        step.action.startsWith("verify:") ->
                            "Verifikasi: hasil langkah sebelumnya diperiksa engine."
                        else -> "Ringkasan dibuat dari hasil langkah sebelumnya " +
                            "(kirim ke chat untuk diringkas model)."
                    }
                }) { step ->
                    vm.gate.request(
                        "Planning", step.title + "\n" + step.action,
                        DangerLevel.MEDIUM
                    )
                }
                plan = done
                running = false
                AgentHubStore.appendTrace(ctx, TraceEvent(
                    System.currentTimeMillis(), "planning",
                    done.goal.take(120), 0,
                    done.steps.none { it.status == StepStatus.FAILED }))
                note("Rencana selesai dijalankan. Lihat status tiap langkah.")
            }
        }) { Text(if (running) "Menjalankan…" else "Jalankan rencana") }
    }
    plan?.let { p ->
        Card(Modifier.fillMaxWidth()) {
            Text(p.render(), Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = {
            toChat("[Hasil planning]\n" + p.render(), "Hasil planning")
        }) { Text(Lang.tr("Kirim hasil ke chat")) }
    }
}

@Composable
private fun SkillsSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit,
    bump: () -> Unit
) {
    val ctx = LocalContext.current
    val skills = remember { AgentHubStore.listSkills(ctx) }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    Text(Lang.tr("Skills on-demand: katalog hemat token; isi hanya dimuat ") +
        "setelah kamu menyetujui per skill.")
    if (skills.isEmpty()) Text(Lang.tr("Belum ada skill. Tambah di bawah."))
    skills.forEach { doc ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("${doc.meta.name} — ${doc.meta.description}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val loaded = SkillCatalog.loadApproved(doc, true)
                        if (loaded != null) toChat(loaded, "Skill ${doc.meta.name}")
                    }) { Text(Lang.tr("Setujui & muat ke chat")) }
                    OutlinedButton(onClick = {
                        AgentHubStore.deleteSkill(ctx, doc.meta.name)
                        note("Skill ${doc.meta.name} dihapus."); bump()
                    }) { Text(Lang.tr("Hapus")) }
                }
            }
        }
    }
    Field(name, { name = it }, "Nama skill (huruf kecil, mis. riset-pasar)")
    Field(desc, { desc = it }, "Deskripsi singkat")
    Field(body, { body = it }, "Isi skill (instruksi)", false, 4)
    Button(onClick = {
        val md = "---\nname: ${name.trim()}\ndescription: ${desc.trim()}\n---\n$body"
        val saved = AgentHubStore.saveSkill(ctx, md)
        note(if (saved != null) "Skill ${saved.meta.name} tersimpan."
            else "Gagal: nama harus [a-z][a-z0-9_-] dan isi tidak kosong.")
        if (saved != null) bump()
    }) { Text(Lang.tr("Simpan skill")) }
}

@Composable
private fun MemorySection(note: (String) -> Unit, bump: () -> Unit) {
    val ctx = LocalContext.current
    var doc by remember { mutableStateOf(AgentHubStore.readMemory(ctx)) }
    var newEntry by remember { mutableStateOf("") }
    var section by remember { mutableStateOf(MemorySection.MEMORY) }
    Text(Lang.tr("Memory v2: MEMORY (fakta) terpisah dari USER (preferensi). ") +
        "Snapshot saat ini ${MemoryV2.snapshot(doc).length} karakter.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MemorySection.values().forEach { s ->
            FilterChip(selected = section == s, onClick = { section = s },
                label = { Text(s.name) })
        }
    }
    doc.entries(section).forEachIndexed { idx, entry ->
        var edit by remember(entry) { mutableStateOf(entry) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Field(edit, { edit = it }, "Entri ${idx + 1}", false, 2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        doc = MemoryV2.edit(doc, section, idx, edit)
                        AgentHubStore.writeMemory(ctx, doc)
                        note("Entri diperbarui.")
                    }) { Text(Lang.tr("Simpan edit")) }
                    OutlinedButton(onClick = {
                        doc = MemoryV2.delete(doc, section, idx)
                        AgentHubStore.writeMemory(ctx, doc)
                        note("Entri dihapus."); bump()
                    }) { Text(Lang.tr("Hapus")) }
                }
            }
        }
    }
    Field(newEntry, { newEntry = it }, "Entri baru (${section.name})")
    Button(onClick = {
        doc = MemoryV2.add(doc, section, newEntry)
        AgentHubStore.writeMemory(ctx, doc)
        newEntry = ""; note("Entri ditambah."); bump()
    }) { Text(Lang.tr("Tambah entri")) }
}

@Composable
private fun ProjectsSection(note: (String) -> Unit, bump: () -> Unit) {
    val ctx = LocalContext.current
    var projects by remember { mutableStateOf(AgentHubStore.listProjects(ctx)) }
    var active by remember { mutableStateOf(AgentHubStore.activeProjectId(ctx)) }
    var name by remember { mutableStateOf("") }
    var instr by remember { mutableStateOf("") }
    Text(Lang.tr("Proyek aktif instruksinya disuntik ke system prompt chat."))
    projects.forEach { p ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("${p.name}${if (p.id == active) " (AKTIF)" else ""}")
                Text(p.instructions, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        active = p.id; AgentHubStore.setActiveProject(ctx, p.id)
                        note("Proyek ${p.name} aktif untuk chat.")
                    }) { Text(Lang.tr("Aktifkan")) }
                    OutlinedButton(onClick = {
                        projects = projects.filter { it.id != p.id }
                        AgentHubStore.saveProjects(ctx, projects)
                        if (active == p.id) {
                            active = ""; AgentHubStore.setActiveProject(ctx, "")
                        }
                        note("Proyek dihapus."); bump()
                    }) { Text(Lang.tr("Hapus")) }
                }
            }
        }
    }
    Field(name, { name = it }, "Nama proyek")
    Field(instr, { instr = it }, "Instruksi proyek", false, 3)
    Button(onClick = {
        if (name.isBlank()) { note("Nama proyek kosong."); return@Button }
        val p = ProjectWorkspace(
            id = "p" + System.currentTimeMillis(), name = name.trim(),
            instructions = instr.trim())
        projects = projects + p
        AgentHubStore.saveProjects(ctx, projects)
        name = ""; instr = ""; note("Proyek tersimpan."); bump()
    }) { Text(Lang.tr("Simpan proyek")) }
}

@Composable
private fun CanvasSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit, bump: () -> Unit
) {
    val ctx = LocalContext.current
    var docs by remember { mutableStateOf(AgentHubStore.listCanvas(ctx)) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    Text(Lang.tr("Canvas/artifacts berversi: tiap edit jadi versi baru, bisa revert."))
    docs.forEach { d ->
        var edit by remember(d.id, d.versions.size) { mutableStateOf(d.current) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("${d.title} · ${d.versions.size} versi")
                Field(edit, { edit = it }, "Isi canvas", false, 4)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        docs = docs.map { if (it.id == d.id) it.edit(edit) else it }
                        AgentHubStore.saveCanvas(ctx, docs)
                        note("Versi baru tersimpan."); bump()
                    }) { Text(Lang.tr("Simpan versi")) }
                    OutlinedButton(enabled = d.versions.size > 1, onClick = {
                        docs = docs.map {
                            if (it.id == d.id) it.revert(d.versions.size - 2) else it
                        }
                        AgentHubStore.saveCanvas(ctx, docs)
                        note("Revert ke versi sebelumnya."); bump()
                    }) { Text(Lang.tr("Revert")) }
                    OutlinedButton(onClick = {
                        toChat("[Canvas: ${d.title}]\n${d.current}", "Canvas")
                    }) { Text(Lang.tr("Ke chat")) }
                }
            }
        }
    }
    Field(title, { title = it }, "Judul canvas baru")
    Field(content, { content = it }, "Isi awal", false, 3)
    Button(onClick = {
        if (title.isBlank()) { note("Judul kosong."); return@Button }
        docs = docs + ArtifactDoc(
            "c" + System.currentTimeMillis(), title.trim(), "dokumen",
            listOf(content))
        AgentHubStore.saveCanvas(ctx, docs)
        title = ""; content = ""; note("Canvas dibuat."); bump()
    }) { Text(Lang.tr("Buat canvas")) }
}

@Composable
private fun BranchSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val convs by vm.repo.conversations().collectAsStateWithLifecycle(emptyList())
    var forkAt by remember { mutableStateOf("") }
    Text(Lang.tr("Branching: fork percakapan jadi percakapan baru berisi salinan ") +
        "pesan sampai titik fork. Jalur asli tidak berubah, tanpa migrasi DB.")
    Field(forkAt, { forkAt = it.filter { c -> c.isDigit() } },
        "Fork setelah pesan ke-N (kosong = semua pesan)")
    convs.take(20).forEach { conv ->
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("#${conv.id} ${conv.title}", Modifier.weight(1f))
                Button(onClick = {
                    scope.launch {
                        val msgs = vm.repo.messagesByConvOnce(conv.id)
                        val n = forkAt.toIntOrNull()?.coerceIn(1, msgs.size)
                            ?: msgs.size
                        val newId = vm.repo.newConversation(
                            conv.title + " (cabang)", conv.persona)
                        msgs.take(n).forEach { m ->
                            vm.repo.addMessage(newId, m.role, m.content)
                        }
                        note("Cabang dibuat: percakapan #$newId dengan $n pesan.")
                    }
                }) { Text(Lang.tr("Fork")) }
            }
        }
    }
}

@Composable
private fun RagSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit, bump: () -> Unit
) {
    val ctx = LocalContext.current
    var chunks by remember { mutableStateOf(AgentHubStore.listRagChunks(ctx)) }
    var source by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Text(Lang.tr("RAG lokal hybrid (TF-IDF + cosine bila embedding ada): ") +
        "${chunks.size} chunk terindeks di perangkat.")
    Field(source, { source = it }, "Nama sumber dokumen")
    Field(text, { text = it }, "Isi dokumen", false, 4)
    Button(onClick = {
        if (source.isBlank() || text.isBlank()) {
            note("Sumber/isi kosong."); return@Button
        }
        chunks = chunks + RagHybrid.chunk(source.trim(), text)
        AgentHubStore.saveRagChunks(ctx, chunks)
        text = ""; note("Dokumen terindeks."); bump()
    }) { Text(Lang.tr("Indeks dokumen")) }
    OutlinedButton(onClick = {
        scope.launch {
            val cfg = AgentHubStore.providerConfig(ctx)
            val ep = cfg.optString("embedding_endpoint").ifBlank {
                id.sukiapps.hermes.data.agenthub.ProviderPresets.VOYAGE_EMBED }
            val model = cfg.optString("embedding_model").ifBlank {
                id.sukiapps.hermes.data.agenthub.ProviderPresets.VOYAGE_MODEL }
            val key = withContext(Dispatchers.IO) {
                KeyVault.getSecret(ctx,
                    id.sukiapps.hermes.data.agenthub.ProviderPresets.KEY_EMBED)
            }
            if (chunks.isEmpty()) { note("Belum ada chunk."); return@launch }
            id.sukiapps.hermes.data.agenthub.EmbeddingProvider
                .embed(ep, key, model, chunks.map { it.text.take(2_000) })
                .fold(
                    onSuccess = { embs ->
                        chunks = id.sukiapps.hermes.data.agenthub
                            .attachEmbeddings(chunks, embs)
                        AgentHubStore.saveRagChunks(ctx, chunks)
                        note("Embedding terpasang ke ${embs.size} chunk " +
                            "untuk ranking. TF-IDF tetap default offline.")
                    },
                    onFailure = { note("Embedding gagal: ${it.message} " +
                        "TF-IDF lokal tetap jalan.") }
                )
        }
    }) { Text(Lang.tr("Pasang embedding BYOK (Voyage/Cloudflare)")) }
    Field(query, { query = it }, "Pertanyaan ke dokumen")
    Button(onClick = {
        scope.launch {
            val qEmb = if (chunks.any { it.embedding != null }) {
                val cfg = AgentHubStore.providerConfig(ctx)
                val ep = cfg.optString("embedding_endpoint").ifBlank {
                    id.sukiapps.hermes.data.agenthub.ProviderPresets.VOYAGE_EMBED }
                val key = withContext(Dispatchers.IO) {
                    KeyVault.getSecret(ctx,
                        id.sukiapps.hermes.data.agenthub.ProviderPresets.KEY_EMBED)
                }
                id.sukiapps.hermes.data.agenthub.EmbeddingProvider.embed(
                    ep, key,
                    cfg.optString("embedding_model").ifBlank {
                        id.sukiapps.hermes.data.agenthub.ProviderPresets.VOYAGE_MODEL },
                    listOf(query)).getOrNull()?.firstOrNull()
            } else null
            val hits = RagHybrid.search(chunks, query, qEmb, topK = 5)
        result = if (hits.isEmpty()) "Tidak ada chunk relevan."
            else RagHybrid.citedContext(hits)
        note("Pencarian RAG selesai: ${hits.size} hasil bersitasi" +
            if (qEmb != null) " (hybrid embedding)." else " (TF-IDF).")
        }
    }) { Text(Lang.tr("Tanya dokumen")) }
    if (result.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(result, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = {
            toChat("[Konteks RAG bersitasi]\n$result\n\nPertanyaan: $query", "RAG")
        }) { Text(Lang.tr("Kirim ke chat")) }
    }
}

@Composable
private fun McpSection(
    vm: AgentHubViewModel, note: (String) -> Unit,
    toChat: (String, String) -> Unit, bump: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf(AgentHubStore.listMcp(ctx)) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var toolsText by remember { mutableStateOf("") }
    var mcpTools by remember {
        mutableStateOf<List<Pair<AgentHubStore.McpEntry,
            id.sukiapps.hermes.data.mcp.McpToolInfo>>>(emptyList()) }
    var selectedTool by remember { mutableStateOf(-1) }
    var argValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var callResult by remember { mutableStateOf("") }
    Text(Lang.tr("MCP client Streamable HTTP. Hanya server di allowlist kamu; ") +
        "tool read-only bisa dipanggil, write wajib izin.")
    servers.forEach { s ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("${s.name}\n${s.url}",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            val client = McpClient()
                            val tok = withContext(Dispatchers.IO) {
                                KeyVault.getSecret(ctx, "mcp_token_${s.name}")
                            }
                            val cfg = McpServerConfig(s.name, s.url, tok)
                            val err = client.validateServer(
                                cfg, servers.map { it.url }.toSet())
                            if (err != null) { note(err); return@launch }
                            val init = client.initialize(cfg)
                            val tools = client.listTools(cfg)
                            tools.getOrNull()?.let { list ->
                                mcpTools = list.map { s to it }
                                selectedTool = -1; argValues = emptyMap()
                            }
                            toolsText = buildString {
                                append("Initialize: ${init.getOrElse { it.message }}\n")
                                tools.fold(
                                    onSuccess = { list ->
                                        list.forEach { t ->
                                            append("- ${t.name} (${t.risk}): " +
                                                "${t.description.take(100)}\n")
                                        }
                                        if (list.isEmpty()) append("(tidak ada tool)")
                                    },
                                    onFailure = { append("tools/list gagal: ${it.message}") }
                                )
                            }
                            note("MCP ${s.name} diperiksa.")
                        }
                    }) { Text(Lang.tr("Cek & daftar tool")) }
                    OutlinedButton(onClick = {
                        servers = servers.filter { it != s }
                        AgentHubStore.saveMcp(ctx, servers)
                        note("Server dihapus dari allowlist."); bump()
                    }) { Text(Lang.tr("Hapus")) }
                }
            }
        }
    }
    if (toolsText.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(toolsText, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { toChat("[MCP tools]\n$toolsText", "MCP") }) {
            Text(Lang.tr("Kirim daftar tool ke chat"))
        }
    }
    if (mcpTools.isNotEmpty()) {
        Text(Lang.tr("Panggil tool (form dari inputSchema server):"),
            style = MaterialTheme.typography.titleSmall)
        mcpTools.forEachIndexed { idx, (srv, tool) ->
            FilterChip(selected = selectedTool == idx,
                onClick = { selectedTool = idx; argValues = emptyMap() },
                label = { Text("${tool.name} (${tool.risk})") })
        }
        val sel = mcpTools.getOrNull(selectedTool)
        if (sel != null) {
            val (srv, tool) = sel
            Text("${srv.name} → ${tool.name}: ${tool.description.take(160)}",
                style = MaterialTheme.typography.bodySmall)
            if (tool.fields.isEmpty()) Text(Lang.tr("(tanpa argumen)"),
                style = MaterialTheme.typography.bodySmall)
            tool.fields.forEach { f ->
                Field(argValues[f.name].orEmpty(),
                    { argValues = argValues + (f.name to it) },
                    "${f.name} (${f.type}${if (f.required) ", wajib" else ""})" +
                        if (f.description.isNotBlank()) " — ${f.description}" else "")
            }
            Button(onClick = {
                scope.launch {
                    val (args, err) = McpClient.buildArguments(tool.fields, argValues)
                    if (err != null || args == null) { note(err ?: "Argumen invalid."); return@launch }
                    var approved = tool.risk ==
                        id.sukiapps.hermes.domain.tools.ToolRisk.READ_ONLY
                    if (!approved) {
                        approved = vm.gate.request("MCP",
                            "Panggil tool MCP tulis '${tool.name}' di ${srv.name} " +
                                "dengan argumen: ${args.toString().take(300)}",
                            DangerLevel.HIGH)
                        if (!approved) { note("Ditolak user; tool tidak dipanggil."); return@launch }
                    }
                    val client = McpClient()
                    val tok = withContext(Dispatchers.IO) {
                        KeyVault.getSecret(ctx, "mcp_token_${srv.name}") }
                    val cfg = McpServerConfig(srv.name, srv.url, tok)
                    val verr = client.validateServer(cfg, servers.map { it.url }.toSet())
                    if (verr != null) { note(verr); return@launch }
                    client.callTool(cfg, tool, args, gateApproved = approved).fold(
                        onSuccess = { callResult = it; note("Tool ${tool.name} selesai.") },
                        onFailure = { callResult = it.message.orEmpty(); note("Tool gagal.") })
                }
            }) { Text(if (tool.risk == id.sukiapps.hermes.domain.tools.ToolRisk.READ_ONLY)
                "Panggil tool" else "Panggil tool (izin dulu)") }
        }
        if (callResult.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Text(callResult, Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { toChat("[Hasil MCP]\n$callResult", "MCP") }) {
                Text(Lang.tr("Kirim hasil ke chat")) }
        }
    }
    Text(Lang.tr("Preset MCP (anonim/keyless rate-limited; GitHub pakai PAT kamu):"))
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        id.sukiapps.hermes.data.agenthub.ProviderPresets.MCP_PRESETS
            .forEach { (n, u) ->
                OutlinedButton(onClick = {
                    if (servers.none { it.url == u }) {
                        servers = servers + AgentHubStore.McpEntry(n, u)
                        AgentHubStore.saveMcp(ctx, servers)
                        note("Preset $n masuk allowlist."); bump()
                    } else note("Preset $n sudah ada.")
                }) { Text(n) }
            }
    }
    Field(name, { name = it }, "Nama server MCP")
    Field(url, { url = it }, "URL MCP (https publik)")
    Field(token, { token = it }, "Bearer token (opsional, ke KeyVault)")
    Button(onClick = {
        if (name.isBlank() || url.isBlank()) {
            note("Nama/URL kosong."); return@Button
        }
        servers = servers + AgentHubStore.McpEntry(name.trim(), url.trim())
        AgentHubStore.saveMcp(ctx, servers)
        if (token.isNotBlank()) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    KeyVault.putSecret(ctx, "mcp_token_${name.trim()}", token.trim())
                }
            }
        }
        name = ""; url = ""; token = ""
        note("Server masuk allowlist."); bump()
    }) { Text(Lang.tr("Tambah ke allowlist")) }
}

@Composable
private fun ResearchSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    var report by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    Text(Lang.tr("Deep research: rencana multi-query, sumber bersitasi. ") +
        "Butuh provider search terkonfigurasi; tanpa sumber tidak mengarang.")
    Field(question, { question = it }, "Pertanyaan riset", false, 2)
    Button(enabled = !running, onClick = {
        val plan = DeepResearchPlan.fromQuestion(question)
        plan.validate()?.let { note(it); return@Button }
        running = true
        scope.launch {
            val cfg = AgentHubStore.providerConfig(ctx)
            val ep = cfg.optString("search_endpoint")
            val key = withContext(Dispatchers.IO) {
                KeyVault.getSecret(ctx, SearchProvider.KEY_SECRET)
            }
            val sources = ArrayList<ResearchSource>()
            var lastError = ""
            for (q in plan.queries) {
                if (ep.isBlank()) SearchProvider.searchSearxng(
                                cfg.optString("searxng_url")
                                    .takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8888", q)
                            else SearchProvider.search(
                                SearchProvider.Config(ep), key, q).fold(
                    onSuccess = { sources += it },
                    onFailure = { lastError = it.message.orEmpty() }
                )
                if (sources.size >= plan.maxSources) break
            }
            val uniq = sources.distinctBy { it.url }.take(plan.maxSources)
            report = ResearchReport.build(
                plan.question,
                if (uniq.isEmpty())
                    "Search tidak menghasilkan sumber. $lastError"
                else "Sumber terkumpul di bawah; kirim ke chat agar model " +
                    "menyusun temuan hanya dari sumber ini.",
                uniq
            ) + if (uniq.isNotEmpty())
                "\n\n## Cuplikan\n" + SearchProvider.cited(uniq) else ""
            running = false
            note("Riset selesai: ${uniq.size} sumber unik.")
        }
    }) { Text(if (running) "Meriset…" else "Mulai riset") }
    if (report.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(report, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { toChat(report, "Laporan riset") }) {
            Text(Lang.tr("Kirim laporan ke chat"))
        }
    }
}

@Composable
private fun VoiceSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    var transcript by remember { mutableStateOf("") }
    var speakText by remember { mutableStateOf("") }
    val session = remember { VoiceSession() }
    var stateLabel by remember { mutableStateOf(session.state.name) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale("id", "ID")
            }
        }
        engine
    }
    DisposableEffect(Unit) { onDispose { tts?.shutdown() } }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val texts = res.data?.getStringArrayListExtra(
                RecognizerIntent.EXTRA_RESULTS)
            transcript = texts?.firstOrNull().orEmpty()
            session.onFinalTranscript(); stateLabel = session.state.name
            note("Transkrip diterima.")
        } else {
            session.stop(); stateLabel = session.state.name
            note("Pengenalan suara dibatalkan/gagal di perangkat ini.")
        }
    }
    Text(Lang.tr("Suara: STT perangkat + TTS Indonesia + barge-in ") +
        "(berhenti bicara saat kamu menyela). Status: $stateLabel")
    Button(onClick = {
        // Barge-in: bila sedang bicara, sela dulu.
        if (session.onBargeIn()) tts?.stop()
        session.startListening(); stateLabel = session.state.name
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Bicara sekarang…")
        }
        runCatching { launcher.launch(intent) }
            .onFailure { note("STT tidak tersedia di perangkat ini.") }
    }) { Text(Lang.tr("Dengarkan (STT)")) }
    if (transcript.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(transcript, Modifier.padding(10.dp))
        }
        OutlinedButton(onClick = { toChat(transcript, "Transkrip suara") }) {
            Text(Lang.tr("Kirim transkrip ke chat"))
        }
    }
    Field(speakText, { speakText = it }, "Teks untuk dibacakan (TTS)", false, 2)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            session.onReplyReady(); stateLabel = session.state.name
            tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, "hub")
        }) { Text(Lang.tr("Bacakan")) }
        OutlinedButton(onClick = {
            if (session.onBargeIn()) {
                tts?.stop(); stateLabel = session.state.name
                note("Barge-in: TTS dihentikan, kembali mendengar.")
            } else {
                tts?.stop(); session.stop(); stateLabel = session.state.name
            }
        }) { Text(Lang.tr("Sela / berhenti")) }
    }
}

@Composable
private fun SandboxSection(note: (String) -> Unit, bump: () -> Unit) {
    val ctx = LocalContext.current
    val dir = remember { AgentHubStore.sandboxDir(ctx) }
    var files by remember {
        mutableStateOf<List<String>>(dir.listFiles()?.map { it.name }?.sorted() ?: emptyList())
    }
    var fileName by remember { mutableStateOf("") }
    var fileBody by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    Text("Sandbox workspace terisolasi: ${dir.absolutePath}\n" +
        "Perintah hanya allowlist baca (ls/cat/echo/pwd/grep/head/tail/wc/date), " +
        "dijalankan sebagai simulasi aman di Kotlin, bukan shell.")
    files.forEach { f ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(f, Modifier.weight(1f))
            OutlinedButton(onClick = {
                output = runCatching { File(dir, f).readText().take(200_000) }
                    .getOrDefault("(tidak terbaca)")
            }) { Text(Lang.tr("Baca")) }
            OutlinedButton(onClick = {
                File(dir, f).delete()
                files = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()
                note("File sandbox dihapus.")
            }) { Text(Lang.tr("Hapus")) }
        }
    }
    Field(fileName, { fileName = it }, "Nama file sandbox")
    Field(fileBody, { fileBody = it }, "Isi file", false, 3)
    Button(onClick = {
        val target = File(dir, fileName.trim())
        if (!SandboxGuard.isInsideWorkspace(dir.absolutePath, target.absolutePath)) {
            note("Ditolak: path keluar workspace."); return@Button
        }
        target.writeText(fileBody)
        files = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()
        note("File sandbox tersimpan."); bump()
    }) { Text(Lang.tr("Simpan ke sandbox")) }
    Field(command, { command = it }, "Perintah sandbox (mis. ls, cat nama.txt)")
    Button(onClick = {
        output = if (!SandboxGuard.commandAllowed(command)) {
            "Ditolak allowlist sandbox."
        } else {
            val parts = command.trim().split(Regex("\\s+"))
            when (parts.firstOrNull()) {
                "ls" -> files.joinToString("\n").ifBlank { "(kosong)" }
                "pwd" -> dir.absolutePath
                "date" -> java.util.Date().toString()
                "echo" -> parts.drop(1).joinToString(" ")
                "cat", "head", "tail", "wc", "grep" -> {
                    val targetName = parts.lastOrNull().orEmpty()
                    val target = File(dir, targetName)
                    if (!SandboxGuard.isInsideWorkspace(
                            dir.absolutePath, target.absolutePath) ||
                        !target.exists()
                    ) "File tidak ada di sandbox."
                    else {
                        val text = target.readText()
                        when (parts.first()) {
                            "head" -> text.lines().take(10).joinToString("\n")
                            "tail" -> text.lines().takeLast(10).joinToString("\n")
                            "wc" -> "${text.lines().size} baris, ${text.length} karakter"
                            "grep" -> text.lines()
                                .filter { it.contains(parts.getOrNull(1).orEmpty()) }
                                .joinToString("\n").ifBlank { "(tidak ada cocok)" }
                            else -> text.take(200_000)
                        }
                    }
                }
                else -> "Perintah tidak dikenal."
            }
        }
    }) { Text(Lang.tr("Jalankan (aman)")) }
    if (output.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(output, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ScheduleSection(note: (String) -> Unit) {
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("60") }
    var aiApproved by remember { mutableStateOf(false) }
    Text(Lang.tr("Tugas terjadwal WorkManager (min 15 menit). Saat jatuh tempo: ") +
        "notifikasi + prompt siap di chat. AI di latar hanya bila kamu " +
        "mencentang persetujuan eksplisit untuk jadwal ini.")
    Field(prompt, { prompt = it }, "Prompt terjadwal", false, 2)
    Field(interval, { interval = it.filter { c -> c.isDigit() } },
        "Interval menit")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = aiApproved, onCheckedChange = { aiApproved = it })
        Text(Lang.tr("Saya setuju jadwal INI memanggil AI di latar ") +
            "(biaya provider milik saya)",
            style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val spec = ScheduledTaskSpec(
                prompt.trim(), interval.toLongOrNull() ?: 0,
                aiApproved = aiApproved)
            val err = ScheduledPromptWorker.schedule(ctx, spec)
            note(err ?: "Terjadwal tiap ${spec.intervalMinutes} menit.")
        }) { Text(Lang.tr("Jadwalkan")) }
        OutlinedButton(onClick = {
            ScheduledPromptWorker.cancel(ctx); note("Jadwal dibatalkan.")
        }) { Text(Lang.tr("Batalkan")) }
    }
}

@Composable
private fun ProviderSection(
    note: (String) -> Unit, toChat: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = remember { AgentHubStore.providerConfig(ctx) }
    var searchEp by remember { mutableStateOf(cfg.optString("search_endpoint")) }
    var searchKey by remember { mutableStateOf("") }
    var imageEp by remember { mutableStateOf(cfg.optString("image_endpoint")) }
    var imageKey by remember { mutableStateOf("") }
    var searxUrl by remember { mutableStateOf(cfg.optString("searxng_url").takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8888") }
    var cfAccount by remember { mutableStateOf(cfg.optString("cloudflare_account")) }
    var cfToken by remember { mutableStateOf("") }
    var embEp by remember { mutableStateOf(cfg.optString("embedding_endpoint")) }
    var embKey by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var imgPrompt by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    Text("Provider milikmu sendiri (BYOK, paket \$0 dalam kuota). " +
        "Endpoint disimpan lokal; key terenkripsi di KeyVault, tidak " +
        "pernah ditampilkan lagi. Preset: search Exa (utama, kredit " +
        "gratis bulanan) / Tavily (cadangan); gambar Cloudflare " +
        "Workers AI FLUX.1 schnell atau Pollinations tanpa akun; " +
        "embedding Voyage voyage-4-lite / Cloudflare bge-m3 " +
        "(RAG TF-IDF lokal tetap default offline); voice Android " +
        "STT/TTS gratis, Gemini Live opsional BYOK.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            searchEp = id.sukiapps.hermes.data.agenthub
                .ProviderPresets.EXA_SEARCH
            note("Preset Exa dipilih. Isi key Exa milikmu lalu Simpan.")
        }) { Text(Lang.tr("Preset Exa")) }
        OutlinedButton(onClick = {
            searchEp = id.sukiapps.hermes.data.agenthub
                .ProviderPresets.TAVILY_SEARCH
            note("Preset Tavily dipilih. Isi key Tavily milikmu lalu Simpan.")
        }) { Text(Lang.tr("Preset Tavily")) }
        OutlinedButton(onClick = {
            note("Preset SearXNG: isi base URL instance milikmu di bawah " +
                "(format=json wajib aktif di settings.yml), lalu Simpan. " +
                "Search utama Hermes. Exa/Tavily hanya opsi manual, bukan fallback otomatis.")
        }) { Text(Lang.tr("Preset SearXNG")) }
    }
    Field(searchEp, { searchEp = it }, "Endpoint search API (GET ?q=…)")
    Field(searchKey, { searchKey = it }, "Key search (kosong = tidak diubah)")
    Field(imageEp, { imageEp = it }, "Endpoint gambar (OpenAI-style)")
    Field(imageKey, { imageKey = it }, "Key gambar (kosong = tidak diubah)")
    Field(cfAccount, { cfAccount = it }, "Cloudflare Account ID (FLUX + embedding)")
    Field(cfToken, { cfToken = it }, "Cloudflare API token (kosong = tidak diubah)")
    Field(embEp, { embEp = it }, "Endpoint embedding (kosong = Voyage voyage-4-lite)")
    Field(embKey, { embKey = it }, "Key embedding Voyage (kosong = tidak diubah)")
    Button(onClick = {
        val c = JSONObject().apply {
            put("search_endpoint", searchEp.trim())
            put("image_endpoint", imageEp.trim())
            put("searxng_url", searxUrl.trim())
            put("cloudflare_account", cfAccount.trim())
            put("embedding_endpoint", embEp.trim())
        }
        AgentHubStore.saveProviderConfig(ctx, c)
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (searchKey.isNotBlank()) KeyVault.putSecret(
                    ctx, SearchProvider.KEY_SECRET, searchKey.trim())
                if (imageKey.isNotBlank()) KeyVault.putSecret(
                    ctx, ConfigurableMediaGenerator.KEY_SECRET, imageKey.trim())
                if (cfToken.isNotBlank()) KeyVault.putSecret(ctx,
                    id.sukiapps.hermes.data.agenthub.ProviderPresets.KEY_CLOUDFLARE,
                    cfToken.trim())
                if (embKey.isNotBlank()) KeyVault.putSecret(ctx,
                    id.sukiapps.hermes.data.agenthub.ProviderPresets.KEY_EMBED,
                    embKey.trim())
            }
        }
        searchKey = ""; imageKey = ""; cfToken = ""; embKey = ""
        note("Konfigurasi provider tersimpan.")
    }) { Text(Lang.tr("Simpan provider")) }
    Field(searxUrl, { searxUrl = it },
        "Base URL SearXNG (default lokal Termux http://127.0.0.1:8888)")
    Field(query, { query = it }, "Uji search (SearXNG lokal default)")
    Button(onClick = {
        scope.launch {
            val key = withContext(Dispatchers.IO) {
                KeyVault.getSecret(ctx, SearchProvider.KEY_SECRET)
            }
            if (searchEp.isBlank()) SearchProvider.searchSearxng(searxUrl, query)
            else SearchProvider.search(
                SearchProvider.Config(searchEp.trim()), key, query).fold(
                onSuccess = {
                    result = SearchProvider.cited(it)
                        .ifBlank { "Tidak ada hasil." }
                    note("Search selesai: ${it.size} sumber.")
                },
                onFailure = { result = it.message.orEmpty(); note("Search gagal.") }
            )
        }
    }) { Text(Lang.tr("Cari bersitasi")) }
    Field(imgPrompt, { imgPrompt = it }, "Prompt gambar / isi file")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            scope.launch {
                val key = withContext(Dispatchers.IO) {
                    KeyVault.getSecret(ctx, ConfigurableMediaGenerator.KEY_SECRET)
                }
                val gen = ConfigurableMediaGenerator(
                    imageEp.trim().ifBlank { null }, key,
                    AgentHubStore.sandboxDir(ctx))
                result = when (val r = gen.generateImage(imgPrompt)) {
                    is GenerationResult.Done -> "Gambar: ${r.path}"
                    is GenerationResult.Unsupported -> r.reason
                }
                note("Generate gambar selesai.")
            }
        }) { Text(Lang.tr("Generate gambar")) }
        OutlinedButton(onClick = {
            scope.launch {
                val tok = withContext(Dispatchers.IO) {
                    KeyVault.getSecret(ctx,
                        id.sukiapps.hermes.data.agenthub.ProviderPresets.KEY_CLOUDFLARE)
                }
                result = when (val r = id.sukiapps.hermes.data.agenthub
                    .cloudflareFluxImage(cfAccount, tok, imgPrompt,
                        AgentHubStore.sandboxDir(ctx))) {
                    is GenerationResult.Done -> "Gambar FLUX: ${r.path}"
                    is GenerationResult.Unsupported -> r.reason
                }
                note("FLUX Cloudflare selesai.")
            }
        }) { Text(Lang.tr("FLUX Cloudflare BYOK")) }
        OutlinedButton(onClick = {
            scope.launch {
                result = when (val r = id.sukiapps.hermes.data.agenthub
                    .pollinationsImage(imgPrompt, AgentHubStore.sandboxDir(ctx))) {
                    is GenerationResult.Done -> "Gambar Pollinations: ${r.path}"
                    is GenerationResult.Unsupported -> r.reason
                }
                note("Pollinations selesai.")
            }
        }) { Text(Lang.tr("Pollinations gratis")) }
        OutlinedButton(onClick = {
            scope.launch {
                val gen = ConfigurableMediaGenerator(
                    null, null, AgentHubStore.sandboxDir(ctx))
                result = when (val r = gen.generateFile("md", imgPrompt)) {
                    is GenerationResult.Done -> "File: ${r.path}"
                    is GenerationResult.Unsupported -> r.reason
                }
                note("File lokal dibuat.")
            }
        }) { Text(Lang.tr("Buat file .md")) }
    }
    if (result.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(result, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { toChat(result, "Hasil provider") }) {
            Text(Lang.tr("Kirim ke chat"))
        }
    }
}

@Composable
private fun ContextSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    var window by remember { mutableStateOf(vm.prefs.contextWindow.toString()) }
    Text(Lang.tr("Pengaturan konteks: budget token model. Riwayat asli tidak ") +
        "pernah dihapus; yang melebihi budget diringkas transparan " +
        "dan dicatat di chat. Konteks tidak pernah dianggap unlimited.")
    Field(window, { window = it.filter { c -> c.isDigit() } },
        "Context window (token, 4096–1000000)")
    Button(onClick = {
        val v = window.toIntOrNull()
        if (v == null || v !in 4096..1_000_000) {
            note("Nilai di luar batas 4096–1000000.")
        } else {
            vm.prefs.contextWindow = v
            note("Context window disimpan: $v token.")
        }
    }) { Text(Lang.tr("Simpan konteks")) }
    Text(Lang.tr("Provider: ") + vm.prefs.baseUrl + " · Model: " +
        vm.prefs.model + " · tool calling: " +
        vm.prefs.toolSupport(vm.prefs.model))
    Text(Lang.tr("Tools chat aktif (read-only): web_search, web_fetch, ") +
        "calculator, current_time, memory_recall, agent_files_list, " +
        "agent_files_read, github_repos, github_repo, github_readme, " +
        "github_tree, github_file, github_build_status, vercel_projects, " +
        "vercel_deployments, vercel_domains, vercel_logs. Write GitHub/Vercel wajib izin. Status di atas terikat model + base URL ini.",
        style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            vm.prefs.model = id.sukiapps.hermes.domain.Prefs.MODEL_AGENT
            note("Model agent/coding: " + vm.prefs.model)
        }) { Text(Lang.tr("DeepSeek agent")) }
        OutlinedButton(onClick = {
            vm.prefs.model = id.sukiapps.hermes.domain.Prefs.MODEL_FAST
            note("Model cepat: " + vm.prefs.model)
        }) { Text(Lang.tr("SenseNova cepat")) }
    }
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = {
        scope.launch {
            val s = vm.remote.probeToolSupport(vm.prefs.model)
            note("Probe tool calling ${vm.prefs.model}: $s (di-cache).")
        }
    }) { Text(Lang.tr("Probe dukungan tool calling model ini")) }
    Text(
        "Preset hanya default; model lain tetap bisa dipilih dari " +
            "daftar /models di Pengaturan → Model & API. Dukungan tool " +
            "calling dideteksi per model: ditolak provider = degradasi " +
            "chat biasa + catatan terlihat di jawaban.",
        style = MaterialTheme.typography.bodySmall
    )
    Text(
        "Cadangan cepat: 32768 (konservatif), 131072 (model besar), " +
            "262144+ hanya bila provider benar-benar mendukung.",
        style = MaterialTheme.typography.bodySmall
    )
    AgentLoopPanel(vm, note)
}

@Composable
private fun AgentLoopPanel(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var task by remember { mutableStateOf("cek waktu dan hitung 125000*12+75000") }
    var token by remember { mutableStateOf("") }
    var health by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var runId by remember { mutableStateOf("") }
    var approvalId by remember { mutableStateOf("") }
    var approvalPreview by remember { mutableStateOf("") }
    val baseUrl = vm.prefs.upinUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8766" }
    suspend fun savedToken(): String = withContext(Dispatchers.IO) {
        KeyVault.getSecret(ctx, "upin_secret").orEmpty()
    }
    suspend fun record(title: String, snippet: String, status: String) {
        vm.appDao.insertActivity(id.sukiapps.hermes.data.local.AgentActivityEntity(
            title = title, snippet = snippet.take(1000), status = status,
            icon = "agent_loop", refId = null))
    }
    fun start(writePlan: Boolean) {
        if (running) return
        running = true; output = ""; runId = ""; approvalId = ""
        scope.launch {
            val t = token.ifBlank { savedToken() }
            if (t.isBlank()) {
                running = false; note("Isi token backend agent dulu (disimpan di KeyVault).")
                return@launch
            }
            if (token.isNotBlank()) withContext(Dispatchers.IO) {
                KeyVault.putSecret(ctx, "upin_secret", token)
            }
            val sessionId = "agenthub-" + java.util.UUID.randomUUID().toString()
            val plan = if (writePlan) listOf(
                id.sukiapps.hermes.data.remote.AgentRunClient.ToolPlan(
                    "draft_message", JSONObject().put("text", task)),
                id.sukiapps.hermes.data.remote.AgentRunClient.ToolPlan(
                    "todo_add", JSONObject().put("text", task))
            ) else listOf(
                id.sukiapps.hermes.data.remote.AgentRunClient.ToolPlan("current_time"),
                id.sukiapps.hermes.data.remote.AgentRunClient.ToolPlan(
                    "calculator", JSONObject().put("expression", "125000*12+75000"))
            )
            record("Agent loop mulai", "session=$sessionId task=$task", "running")
            val result = id.sukiapps.hermes.data.remote.AgentRunClient.run(
                baseUrl, t, sessionId, task,
                java.util.UUID.randomUUID().toString(), plan
            ) { ev ->
                runId = ev.data.optString("run_id", runId)
                when (ev.type) {
                    "tool_call" -> output += "\n▶ " + ev.data.optString("name")
                    "tool_result" -> {
                        output += "\n" + ev.data.optString("name") + " · " +
                            ev.data.optLong("duration_ms") + " ms\n" +
                            ev.data.optString("result")
                        record("Tool " + ev.data.optString("name"),
                            "run=$runId " + ev.data.optString("result"),
                            if (ev.data.optBoolean("ok")) "done" else "error")
                    }
                    "approval_request" -> {
                        approvalId = ev.data.optString("approval_id")
                        approvalPreview = ev.data.optString("tool") + "\n" +
                            ev.data.optJSONObject("preview")?.toString(2).orEmpty()
                        vm.appDao.insertApproval(
                            id.sukiapps.hermes.data.local.ApprovalEntity(
                                connector = "Agent loop",
                                action = ev.data.optString("tool"),
                                detail = approvalPreview.take(1000), status = "pending"))
                    }
                    "done" -> {
                        output += "\n\nSelesai: " + ev.data.optString("status") +
                            "\nArtifact: " + ev.data.optString("artifact_id")
                        val dir = File(ctx.filesDir, "artifacts").apply { mkdirs() }
                        val f = File(dir, "agent-run-$runId.txt")
                        f.writeText(output)
                        vm.appDao.insertArtifact(
                            id.sukiapps.hermes.data.local.ArtifactEntity(
                                name = f.name, type = "artefak", path = f.absolutePath,
                                size = f.length()))
                        record("Agent loop selesai", "run=$runId artifact=${f.name}", "done")
                    }
                    "error" -> output += "\nGagal: " + ev.data.optString("error")
                }
            }
            result.onFailure {
                output += "\nGagal: ${it.message}"
                record("Agent loop gagal", it.message.orEmpty(), "error")
            }
            running = false; approvalId = ""
        }
    }
    Text(Lang.tr("Agent loop backend (terbatas)"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(Lang.tr("Backend hanya menjalankan rencana tool terstruktur; key model ") +
        "tetap di HP. Tool tulis selalu minta izin. Shell bebas, publish, " +
        "kirim pesan, belanja, dan hapus permanen dilarang.",
        style = MaterialTheme.typography.bodySmall)
    Field(task, { task = it }, "Tugas / draf / todo")
    Field(token, { token = it }, "Token backend agent (kosongkan bila sudah tersimpan)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            scope.launch {
                id.sukiapps.hermes.data.remote.AgentRunClient.health(baseUrl).fold(
                    onSuccess = {
                        val a = it.optJSONObject("agent_loop")
                        health = "Backend hidup · agent loop " +
                            if (a?.optBoolean("enabled") == true) "aktif" else "mati"
                    },
                    onFailure = { health = "Backend belum terhubung: ${it.message}" }
                )
            }
        }) { Text(Lang.tr("Cek backend")) }
        if (running) {
            Button(onClick = {
                scope.launch {
                    val t = token.ifBlank { savedToken() }
                    id.sukiapps.hermes.data.remote.AgentRunClient.cancel(baseUrl, t, runId)
                    note("Stop dikirim ke backend.")
                }
            }) { Text(Lang.tr("Stop")) }
        }
    }
    if (health.isNotBlank()) Text(health, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !running, onClick = { start(false) }) {
            Text(if (running) "Berjalan…" else "Jalankan cek aman")
        }
        OutlinedButton(enabled = !running, onClick = { start(true) }) {
            Text(Lang.tr("Draf + todo (izin)"))
        }
    }
    if (output.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(output.trim(), Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (approvalId.isNotBlank()) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(Lang.tr("Izinkan aksi agent?")) },
            text = { Text(approvalPreview) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        scope.launch {
                            val t = token.ifBlank { savedToken() }
                            id.sukiapps.hermes.data.remote.AgentRunClient.approve(
                                baseUrl, t, runId, approvalId, "deny")
                            approvalId = ""
                        }
                    }) { Text(Lang.tr("Tolak")) }
                    TextButton(onClick = {
                        scope.launch {
                            val t = token.ifBlank { savedToken() }
                            id.sukiapps.hermes.data.remote.AgentRunClient.approve(
                                baseUrl, t, runId, approvalId, "always")
                            approvalId = ""
                        }
                    }) { Text(Lang.tr("Selalu aksi ini")) }
                    Button(onClick = {
                        scope.launch {
                            val t = token.ifBlank { savedToken() }
                            id.sukiapps.hermes.data.remote.AgentRunClient.approve(
                                baseUrl, t, runId, approvalId, "allow")
                            approvalId = ""
                        }
                    }) { Text(Lang.tr("Izinkan")) }
                }
            }
        )
    }
}

@Composable
private fun TraceSection(note: (String) -> Unit) {
    val ctx = LocalContext.current
    val events = remember { AgentHubStore.readTrace(ctx) }
    var exported by remember { mutableStateOf("") }
    Text("Observability: ${events.size} trace terakhir (teredaksi ukuran).")
    events.takeLast(30).reversed().forEach { e ->
        Text(
            "${java.util.Date(e.at)} · ${e.kind} · ${e.detail} · " +
                "${e.durationMs}ms · ${if (e.ok) "ok" else "gagal"}",
            style = MaterialTheme.typography.bodySmall
        )
    }
    Button(onClick = {
        val json = TraceExport.toJson(events)
        val f = File(AgentHubStore.sandboxDir(ctx),
            "trace-${System.currentTimeMillis()}.json")
        f.writeText(json)
        exported = f.absolutePath
        note("Trace diekspor ke sandbox.")
    }) { Text(Lang.tr("Ekspor trace JSON")) }
    if (exported.isNotBlank()) Text(exported,
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SubagentSection(
    vm: AgentHubViewModel, note: (String) -> Unit,
    toChat: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var tasksText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    Text(Lang.tr("Subagent executor read-only: maks 3 konkuren, budget token ") +
        "per agen, timeout. Satu tugas per baris (maks 12); tiap tugas " +
        "dijawab model provider kamu tanpa akses tulis.")
    Field(tasksText, { tasksText = it }, "Tugas read-only (satu per baris)", false, 4)
    Button(enabled = !running, onClick = {
        val lines = tasksText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) { note("Tugas kosong."); return@Button }
        running = true
        scope.launch {
            val executor = SubagentExecutor { task ->
                val req = id.sukiapps.hermes.domain.ChatRequest(
                    model = vm.prefs.model,
                    systemPrompt = "Kamu subagent read-only. Jawab ringkas " +
                        "berdasarkan pengetahuanmu; jangan mengarang sumber.",
                    history = emptyList(), prompt = task.prompt)
                val sb = StringBuilder()
                vm.remote.chatStream(req).collect { sb.append(it) }
                sb.toString()
            }
            val results = executor.runAll(lines.mapIndexed { i, line ->
                SubagentTask("sub-${i + 1}", line) })
            result = results.joinToString("\n\n") {
                "[${it.id}] ${if (it.ok) "OK" else "GAGAL"}\n${it.output}" }
            note("Subagent selesai: ${results.count { it.ok }}/${results.size} OK.")
            running = false
        }
    }) { Text(if (running) "Subagent jalan…" else "Jalankan subagent") }
    if (result.isNotBlank()) {
        Card(Modifier.fillMaxWidth()) {
            Text(result, Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { toChat("[Hasil subagent]\n$result", "Subagent") }) {
            Text(Lang.tr("Kirim ke chat")) }
    }
}

@Composable
private fun LaunchingSection(note: (String) -> Unit) {
    Text("Hermes Compose ${LaunchInfo.VERSION_NAME} " +
        "(${LaunchInfo.VERSION_CODE}) — kesiapan launching",
        style = MaterialTheme.typography.titleMedium)
    Text(Lang.tr("Changelog"), style = MaterialTheme.typography.titleSmall)
    LaunchInfo.CHANGELOG.forEach { Text("• $it",
        style = MaterialTheme.typography.bodySmall) }
    Text(Lang.tr("Privasi / Data safety (draf)"), style = MaterialTheme.typography.titleSmall)
    LaunchInfo.PRIVACY_DRAFT.forEach { Text("• $it",
        style = MaterialTheme.typography.bodySmall) }
    Text(Lang.tr("Checklist Play Store"), style = MaterialTheme.typography.titleSmall)
    LaunchInfo.PLAY_CHECKLIST.forEach { Text("• $it",
        style = MaterialTheme.typography.bodySmall) }
    Text(Lang.tr("Signing: keystore resmi tetap di VM maintainer, tidak masuk ") +
        "app/CI. APK debug ini belum siap Play Store sebelum AAB " +
        "release ditandatangani dan checklist di atas tuntas.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun BridgeSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("bridge", android.content.Context.MODE_PRIVATE) }
    var portText by remember { mutableStateOf(prefs.getInt("port",
        id.sukiapps.hermes.domain.bridge.Bridge.DEFAULT_PORT).toString()) }
    var token by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var health by remember { mutableStateOf<id.sukiapps.hermes.domain.bridge.Bridge.Health?>(null) }
    var messages by remember { mutableStateOf<List<id.sukiapps.hermes.domain.bridge.Bridge.Message>>(emptyList()) }
    var realtime by remember { mutableStateOf(false) }
    var serviceOn by remember { mutableStateOf(prefs.getBoolean("realtime_service", false)) }
    fun port() = portText.toIntOrNull()?.takeIf {
        id.sukiapps.hermes.domain.bridge.Bridge.validPort(it) }
    suspend fun savedToken() = withContext(Dispatchers.IO) {
        KeyVault.getSecret(ctx, id.sukiapps.hermes.domain.bridge.Bridge.TOKEN_SECRET).orEmpty() }
    suspend fun refresh() {
        val p = port() ?: run { note("Port tidak valid (1024-65535)."); return }
        val t = savedToken()
        health = id.sukiapps.hermes.data.bridge.BridgeClient.health(p, t)
        id.sukiapps.hermes.data.bridge.BridgeClient.messages(p, t)
            .onSuccess { messages = it }
            .onFailure { note("Daftar pesan gagal: ${it.message}") }
    }
    // Auto-respon: langganan SSE selama layar ini terbuka.
    LaunchedEffect(portText) {
        val p = port() ?: return@LaunchedEffect
        val since = prefs.getLong("last_event_at", 0)
        id.sukiapps.hermes.data.bridge.BridgeClient.events(p, savedToken(), since,
            onState = { realtime = it },
            onMessage = { m ->
                messages = id.sukiapps.hermes.domain.bridge.Bridge.merge(messages, m)
                prefs.edit().putLong("last_event_at",
                    maxOf(prefs.getLong("last_event_at", 0), m.at)).apply()
                id.sukiapps.hermes.data.bridge.BridgeNotifier.notifyIfNew(ctx, m)
            })
    }
    Text(Lang.tr("Jembatan Zoro via Termux"), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
    Text(Lang.tr("Server kecil di Termux HP ini (127.0.0.1) menyimpan antrean pesan. ") +
        "Status jujur: server jalan belum berarti tersambung ke Zoro — " +
        "gateway Tailscale/SSH harus terbukti dulu.",
        style = MaterialTheme.typography.bodySmall)
    Text(id.sukiapps.hermes.domain.bridge.Bridge.SANDBOX_LIMITS_TEXT,
        style = MaterialTheme.typography.bodySmall)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(id.sukiapps.hermes.domain.bridge.Bridge.statusText(health),
                style = MaterialTheme.typography.bodySmall)
            Text(id.sukiapps.hermes.domain.bridge.Bridge.modeText(realtime, serviceOn),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary)
        }
    }
    Field(portText, { portText = it }, "Port server (default 8765)")
    Field(token, { token = it }, "Token lokal (sama dengan BRIDGE_TOKEN di Termux)")
    Button(onClick = {
        val p = port() ?: run { note("Port tidak valid."); return@Button }
        scope.launch {
            prefs.edit().putInt("port", p).apply()
            if (token.isNotBlank()) withContext(Dispatchers.IO) {
                KeyVault.putSecret(ctx,
                    id.sukiapps.hermes.domain.bridge.Bridge.TOKEN_SECRET, token.trim()) }
            id.sukiapps.hermes.data.work.BridgePollWorker.schedule(ctx)
            note("Port & token tersimpan (token di KeyVault). Auto-respon real-time aktif; polling 15 menit hanya cadangan.")
            refresh()
        }
    }) { Text(Lang.tr("Simpan port + token")) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = { scope.launch { refresh() } }) { Text(Lang.tr("Cek sehat")) }
        OutlinedButton(onClick = {
            val p = port() ?: run { note("Port tidak valid."); return@OutlinedButton }
            scope.launch {
                val ok = vm.gate.request("Jembatan Zoro",
                    "Nyalakan server jembatan di Termux (port $p)",
                    DangerLevel.HIGH)
                if (ok) note(termuxCommand(ctx,
                    id.sukiapps.hermes.domain.bridge.Bridge.startCommand(p)))
                else note("Ditolak; server tidak dinyalakan.")
            }
        }) { Text(Lang.tr("Nyalakan")) }
        OutlinedButton(onClick = {
            scope.launch {
                val ok = vm.gate.request("Jembatan Zoro",
                    "Matikan server jembatan di Termux", DangerLevel.HIGH)
                if (ok) note(termuxCommand(ctx,
                    id.sukiapps.hermes.domain.bridge.Bridge.stopCommand()))
                else note("Ditolak; server tidak dimatikan.")
            }
        }) { Text(Lang.tr("Matikan")) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = {
            id.sukiapps.hermes.data.bridge.BridgeRealtimeService.start(ctx)
            serviceOn = true
            prefs.edit().putBoolean("realtime_service", true).apply()
            note("Auto-respon latar aktif: balasan masuk seketika walau aplikasi di latar.")
        }) { Text(Lang.tr("Auto-respon latar: NYALA")) }
        OutlinedButton(onClick = {
            id.sukiapps.hermes.data.bridge.BridgeRealtimeService.stop(ctx)
            serviceOn = false
            prefs.edit().putBoolean("realtime_service", false).apply()
            note("Auto-respon latar mati. Real-time hanya saat layar ini terbuka; cadangan 15 menit tetap jalan.")
        }) { Text(Lang.tr("Matikan")) }
    }
    Field(message, { message = it }, "Pesan/tugas untuk Zoro", false, 3)
    Button(onClick = {
        val p = port() ?: run { note("Port tidak valid."); return@Button }
        id.sukiapps.hermes.domain.bridge.Bridge.validateText(message)
            ?.let { note(it); return@Button }
        scope.launch {
            val ok = vm.gate.request("Jembatan Zoro",
                "Kirim ke Zoro: ${message.take(300)}", DangerLevel.MEDIUM)
            if (!ok) { note("Ditolak; pesan tidak dikirim."); return@launch }
            id.sukiapps.hermes.data.bridge.BridgeClient
                .send(p, savedToken(), message.trim())
                .onSuccess { message = ""; note("Pesan masuk antrean ($it)."); refresh() }
                .onFailure { note("Kirim gagal: ${it.message}") }
        }
    }) { Text(Lang.tr("Kirim ke Zoro")) }
    OutlinedButton(onClick = { scope.launch { refresh() } }) {
        Text(Lang.tr("Muat ulang pesan & balasan")) }
    if (messages.isEmpty()) Text(Lang.tr("Belum ada pesan. Nyalakan server lalu kirim pesan pertama."),
        style = MaterialTheme.typography.bodySmall)
    messages.asReversed().take(50).forEach { m ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (m.direction == "ke_zoro") "→ Ke Zoro (${m.status})"
                    else "← Dari Zoro", style = MaterialTheme.typography.labelLarge)
                Text(m.text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
