package id.sukiapps.hermes.ui.chat
import id.sukiapps.hermes.domain.Language as Lang

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import id.sukiapps.hermes.ApkShareProvider
import id.sukiapps.hermes.TtsReader
import id.sukiapps.hermes.ui.theme.HermesIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Maksimal karakter hasil web yang ditampilkan/dimasukkan ke input. */
private const val PREVIEW_CHARS = 4000

/** v10: pesan dianggap segrup bila sender sama & selisih < 60 detik. */
private const val GROUP_WINDOW_MS = 60_000L

/**
 * v10 (revisi "Clone Muse AI") — Layar chat sebagai TAB.
 * Drawer percakapan + top bar universal + bottom nav dimiliki
 * MainActivity. Layar ini hanya: daftar pesan + strip lampiran +
 * InputBar + dialog (edit, web, kandidat waktu).
 *
 * @param chatVm instance activity-scoped (dibagi dengan MainActivity).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chatVm: ChatViewModel = hiltViewModel(LocalContext.current as ComponentActivity),
    webVm: WebFetchViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val state by chatVm.state.collectAsStateWithLifecycle()
    val attachments by chatVm.attachmentsFlow.collectAsStateWithLifecycle()
    val pendingApproval by chatVm.pendingApproval.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    // v10 (revisi): input adalah state lokal tab (retention per tab).
    var input by remember { mutableStateOf("") }
    // code81: draft atomik per percakapan + riwayat undo/redo composer.
    val editHistory = remember {
        id.sukiapps.hermes.domain.chat.ComposerEngine.EditHistory()
    }
    var historyTick by remember { mutableStateOf(0) }
    val draftDir = remember { java.io.File(ctx.filesDir, "hermes-drafts") }
    var draftLoadedFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.convId) {
        if (draftLoadedFor != state.convId) {
            draftLoadedFor = state.convId
            val restored = id.sukiapps.hermes.domain.chat.ComposerEngine
                .loadDraft(draftDir, "conv-" + state.convId)
            if (restored.isNotBlank() && input.isBlank()) input = restored
        }
    }
    LaunchedEffect(input, state.convId) {
        if (draftLoadedFor == state.convId) {
            kotlinx.coroutines.delay(600)
            id.sukiapps.hermes.domain.chat.ComposerEngine
                .saveDraft(draftDir, "conv-" + state.convId, input)
        }
    }
    // code81: saran /shortcut dan @agen dari mesin composer.
    val composerNames = remember {
        runCatching {
            val store = id.sukiapps.hermes.domain.multiagent.MultiAgentStore(
                java.io.File(ctx.filesDir, "hermes-runtime")
            )
            store.shortcuts().map { "/" + it.trigger } to
                id.sukiapps.hermes.domain.relay.RelayBus(
                    java.io.File(ctx.filesDir, "hermes-runtime")
                ).agents().map { it.name }
        }.getOrDefault(emptyList<String>() to emptyList())
    }
    val suggestions = remember(input, composerNames) {
        val last = input.substringAfterLast(' ').substringAfterLast('\n')
        when {
            last.startsWith("/") && last.length >= 1 && !input.contains(' ') ->
                id.sukiapps.hermes.domain.chat.ComposerEngine
                    .searchMentions(last.removePrefix("/"),
                        composerNames.first.map { it.removePrefix("/") })
                    .map { "/" + it }
            last.startsWith("@") ->
                id.sukiapps.hermes.domain.chat.ComposerEngine
                    .searchMentions(last, composerNames.second)
                    .map { "@" + it }
            else -> emptyList()
        }
    }
    var editingMsg by remember { mutableStateOf<UiMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var showWebInput by remember { mutableStateOf(false) }
    var highlightedId by remember { mutableStateOf<Long?>(null) }
    var forwardMsg by remember { mutableStateOf<UiMessage?>(null) }
    val conversations by chatVm.conversationsFlow
        .collectAsStateWithLifecycle()
    // v10: kandidat waktu ambigu dari "Ingatkan saya".
    var remindCandidates by remember { mutableStateOf<ChatViewModel.RemindResult.Candidates?>(null) }
    // v10: animasi masuk hanya sekali per id pesan.
    val animatedIds = remember { mutableSetOf<Long>() }

    // TTS per pesan (TtsReader legacy, lazy init).
    val tts = remember { TtsReader() }
    var speakingId by remember { mutableStateOf<Long?>(null) }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }
    // v9.4: keluar layar chat → batalkan polling Upin.
    DisposableEffect(Unit) {
        onDispose { chatVm.cancelUpin() }
    }
    fun speak(msg: UiMessage) {
        tts.ensure(ctx) { ok ->
            if (ok) {
                speakingId = msg.id
                tts.speak(msg.content)
            } else {
                Toast.makeText(
                    ctx,
                    "Paket suara Indonesia belum tersedia di HP ini.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // Izin notifikasi (API 33+) — diminta sekali saat pengingat pertama
    // dibuat dari chat.
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* hasil diabaikan; pengingat tetap tersimpan */ }
    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        val sp = ctx.getSharedPreferences("agent_prefs", Activity.MODE_PRIVATE)
        if (!granted && !sp.getBoolean("notif_perm_asked", false)) {
            sp.edit().putBoolean("notif_perm_asked", true).apply()
            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // v10 (revisi): "⏰ Ingatkan saya" dari menu bubble mana pun.
    fun handleRemind(m: UiMessage) {
        chatVm.remindFromMessage(m.content) { result ->
            when (result) {
                is ChatViewModel.RemindResult.Created -> {
                    Toast.makeText(
                        ctx,
                        "Pengingat dibuat: ${result.label}",
                        Toast.LENGTH_SHORT
                    ).show()
                    ensureNotifPermission()
                }
                is ChatViewModel.RemindResult.Candidates ->
                    remindCandidates = result
                ChatViewModel.RemindResult.None ->
                    Toast.makeText(
                        ctx,
                        "Tidak ada waktu terdeteksi. Contoh: \"ingatkan besok jam 9\".",
                        Toast.LENGTH_LONG
                    ).show()
            }
        }
    }

    // Launcher lampiran.
    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        uris.forEach { chatVm.addAttachment(it) }
    }
    val pickVideos = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        uris.forEach { chatVm.addAttachment(it) }
    }
    val pickDocs = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        uris.forEach { chatVm.addAttachment(it) }
    }
    var pendingPhotoFile by remember { mutableStateOf<File?>(null) }
    val takePhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val f = pendingPhotoFile
        if (res.resultCode == Activity.RESULT_OK && f != null && f.exists()) {
            chatVm.addAttachment(Uri.fromFile(f))
        }
        pendingPhotoFile = null
    }
    fun launchCamera() {
        try {
            val dir = ApkShareProvider.cameraDir(ctx)
            val name = "cam_" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(Date()) + ".jpg"
            val file = File(dir, name)
            val uri = ApkShareProvider.camUriFor(ctx, file)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val ris = ctx.packageManager.queryIntentActivities(intent, 0)
            for (ri in ris) {
                ctx.grantUriPermission(
                    ri.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            pendingPhotoFile = file
            takePhoto.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Kamera tidak tersedia.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(state.error) {
        state.error?.let { snack.showSnackbar(it) }
    }
    // v10 (revisi): prefill input dari tab lain (Kabar/Ide).
    LaunchedEffect(Unit) {
        chatVm.prefill.collect {
            if (it != null) {
                input = it
                chatVm.consumePrefill()
            }
        }
    }
    // v10: highlight pesan target hilang setelah 2 detik.
    LaunchedEffect(highlightedId) {
        if (highlightedId != null) {
            delay(2000)
            highlightedId = null
        }
    }

    // v10 (revisi): back di tab chat — draf balasan → batal; selebihnya
    // ikut navigasi tab (drawer dimiliki MainActivity).
    BackHandler(enabled = state.replyDraft != null) {
        chatVm.clearReplyDraft()
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
        ) {
            val listState = rememberLazyListState()
            val all = state.messages
            val byId = remember(all) { all.associateBy { it.id } }
            val nearBottom by remember {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                    info.totalItemsCount == 0 || last >= info.totalItemsCount - 2
                }
            }
            var firstScroll by remember { mutableStateOf(true) }
            // Auto-scroll hanya bila user memang di bawah (atau baru buka);
            // membaca chat lama tidak ditarik paksa.
            LaunchedEffect(all.size, state.streamingText.length, state.toolEvents.size) {
                if ((firstScroll || nearBottom) &&
                    (all.isNotEmpty() || state.streamingText.isNotEmpty())) {
                    val target = if (state.streamingText.isNotEmpty()) all.size else all.size - 1
                    if (target >= 0) listState.animateScrollToItem(target)
                    firstScroll = false
                }
            }
            fun jumpToMessage(id: Long) {
                val idx = all.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    highlightedId = id
                    scope.launch { listState.animateScrollToItem(idx) }
                }
            }
            val lastUserId = all.lastOrNull { it.role == "user" }?.id
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val chatViewportHeight = maxHeight
            LazyColumn(
                state = listState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp, top = 8.dp, start = 4.dp, end = 4.dp),
                // Code82: anchor atas; sedikit pesan mulai wajar dari
                // atas, riwayat panjang di-scroll ke bawah oleh
                // auto-scroll. Anchor bawah code80 memindah void ke atas.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 0.dp)
            ) {
                itemsIndexed(all, key = { _, m -> m.id }) { index, m ->
                    // v10: grouping — sender sama & selisih < 60 detik.
                    val prev = all.getOrNull(index - 1)
                    val next = all.getOrNull(index + 1)
                    val topConnected = prev != null && prev.role == m.role &&
                        (m.createdAt - prev.createdAt) < GROUP_WINDOW_MS
                    val bottomConnected = next != null && next.role == m.role &&
                        (next.createdAt - m.createdAt) < GROUP_WINDOW_MS
                    val isLastAssistant = !state.isStreaming &&
                        m.role == "assistant" &&
                        all.lastOrNull { it.role == "assistant" }?.id == m.id
                    // v10: animasi slide-up + fade, sekali per id.
                    val animate = animatedIds.add(m.id)
                    // Code77: pemisah waktu kecil bila jeda > 30 menit,
                    // spacing bubble rapat (sebelumnya ruang tengah mati).
                    if (prev != null && id.sukiapps.hermes.domain.chat.ChatLayoutCore
                            .shouldShowTimeSeparator(prev.role, m.role, prev.createdAt, m.createdAt)
                    ) {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            Surface(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                            ) {
                                Text(
                                    SimpleDateFormat("EEE, d MMM · HH.mm", Locale("id", "ID"))
                                        .format(Date(m.createdAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    EnterAnimation(animate = animate) {
                        MessageBubble(
                            message = m,
                            isLastAssistant = isLastAssistant,
                            isSpeaking = speakingId == m.id && tts.isSpeaking,
                            topConnected = topConnected,
                            bottomConnected = bottomConnected,
                            actionsVisible = id.sukiapps.hermes.domain.chat.ChatLayoutCore.actionsVisible(state.isStreaming, m.role, all.lastOrNull { it.role == "assistant" }?.id == m.id),
                            highlighted = highlightedId == m.id,
                            quoteSenderName = m.replyToId?.let { qid ->
                                byId[qid]?.let {
                                    if (it.role == "user") "Anda" else "Hermes"
                                }
                            },
                            // v10: pesan user terakhir + gagal → tombol retry.
                            showSendError = state.sendFailed && m.id == lastUserId,
                            onSpeak = { speak(m) },
                            onStopSpeak = {
                                tts.stop()
                                speakingId = null
                            },
                            onEdit = {
                                editingMsg = m
                                editText = m.content
                            },
                            onRegenerate = { chatVm.regenerate() },
                            onRetry = { chatVm.retry() },
                            onReply = {
                                chatVm.setReplyDraft(m)
                                highlightedId = m.id
                            },
                            onRemind = { handleRemind(m) },
                            onDelete = { chatVm.deleteMessage(m.id) },
                            onReact = { emoji -> chatVm.react(m, emoji) },
                            onForward = { forwardMsg = m },
                            onRetrySend = { chatVm.retrySend() },
                            onQuoteTap = { qid -> jumpToMessage(qid) },
                            modifier = Modifier.padding(
                                top = if (topConnected) 1.dp else 3.dp,
                                bottom = if (bottomConnected) 1.dp else 3.dp
                            )
                        )
                    }
                }
                // Upgrade 30 Des 2026: transparansi konteks — user tahu
                // bila pesan lama diringkas / pesan dipotong saat kirim.
                state.contextNote?.let { note ->
                    item(key = "context_note") {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
                val staleNotice = state.staleRunNotice
                if (!state.isStreaming && staleNotice != null) {
                    item(key = "stale_run") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                Text(
                                    staleNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                androidx.compose.material3.TextButton(
                                    onClick = { chatVm.retry() }
                                ) { Text(Lang.tr("Ulangi"), maxLines = 1, softWrap = false) }
                                androidx.compose.material3.TextButton(
                                    onClick = { chatVm.dismissStaleNotice() }
                                ) { Text(Lang.tr("Tutup"), maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
                pendingApproval?.let { req ->
                    item(key = "approval_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        ) {
                            Column(Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val approvalSummary = id.sukiapps.hermes.domain.runtime
                                    .ApprovalSummarizer.summarize(req.type, req.detail)
                                Text(
                                    approvalSummary.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    approvalSummary.action + " · " +
                                        approvalSummary.target + " · " +
                                        approvalSummary.kind + ". " +
                                        approvalSummary.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "Risiko ${req.level.name} · batas keputusan 2 menit, " +
                                        "lewat itu otomatis ditolak.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { chatVm.resolveApproval(false) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) { Text(Lang.tr("Tolak"), maxLines = 1, softWrap = false) }
                                    androidx.compose.material3.Button(
                                        onClick = { chatVm.resolveApproval(true) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) { Text(Lang.tr("Setujui"), maxLines = 1, softWrap = false) }
                                }
                            }
                        }
                    }
                }
                if (state.isStreaming) {
                    item(key = "streaming") {
                        if (state.streamingText.isEmpty()) {
                            // v10: typing indicator bubble abu oval "•••".
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                                ),
                                shadowElevation = 3.dp,
                                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp, start = 4.dp, end = 4.dp)
                            ) {
                                BouncingDots(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        } else {
                            MessageBubble(
                                message = UiMessage(
                                    id = -99L,
                                    role = "assistant",
                                    content = state.streamingText
                                ),
                                isLastAssistant = false,
                                isSpeaking = false,
                                streamingCursor = true,
                                onSpeak = {},
                                onStopSpeak = {},
                                modifier = Modifier.padding(vertical = 3.dp)
                            )
                        }
                    }
                }
                // v9.4: indikator sementara saat menunggu jawaban Upin.
                if (state.upinBusy) {
                    item(key = "upin_typing") {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                            ),
                            shadowElevation = 3.dp,
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            BouncingDots(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            if (!nearBottom && all.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 10.dp)
                        .clickable {
                            scope.launch {
                                val target = if (state.streamingText.isNotEmpty())
                                    all.size else all.size - 1
                                if (target >= 0) listState.animateScrollToItem(target)
                            }
                        }
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown,
                            contentDescription = Lang.tr("Lompat ke pesan terbaru"),
                            modifier = Modifier.size(HermesIcons.glyph))
                        Text(Lang.tr("Terbaru"), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            }

            // Strip lampiran terpilih (di atas InputBar).
            if (attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    attachments.forEach { a ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 9.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            ) {
                                Text(
                                    text = (when (a.kind) {
                                        AttachmentItem.Kind.IMAGE -> "🖼 "
                                        AttachmentItem.Kind.VIDEO -> "🎬 "
                                        AttachmentItem.Kind.AUDIO -> "🎵 "
                                        AttachmentItem.Kind.TEXT -> "📄 "
                                        AttachmentItem.Kind.FILE -> "📦 "
                                    }) + a.name.take(24) + " · " +
                                        id.sukiapps.hermes.util.FileUtil
                                            .formatSize(a.size) +
                                        // code81: peringatan ukuran dari mesin composer.
                                        when (id.sukiapps.hermes.domain.chat.ComposerEngine
                                            .attachmentWarning(a.size, a.kind.name)) {
                                            2 -> " · sangat besar " +
                                                (a.size / 1024 / 1024) + " MB"
                                            1 -> " · besar " +
                                                (a.size / 1024 / 1024) + " MB"
                                            else -> ""
                                        },
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = { chatVm.removeAttachment(a.uri) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = Lang.tr("Hapus lampiran"),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            InputBar(
                input = input,
                onInputChange = {
                    input = it
                    editHistory.push(it)
                    historyTick++
                },
                suggestions = suggestions,
                onSuggestion = { s ->
                    input = if (s.startsWith("/")) s + " " else
                        input.dropLastWhile { !it.isWhitespace() } + s + " "
                },
                canUndo = historyTick >= 0 && editHistory.canUndo,
                canRedo = historyTick >= 0 && editHistory.canRedo,
                onUndo = { input = editHistory.undo(); historyTick++ },
                onRedo = { input = editHistory.redo(); historyTick++ },
                onSend = {
                    chatVm.send(input)
                    input = ""
                },
                onStop = { chatVm.stopStream() },
                onPickImage = { pickImages.launch("image/*") },
                onTakePhoto = { launchCamera() },
                onPickDocument = { pickDocs.launch("*/*") },
                onPickVideo = { pickVideos.launch("video/*") },
                onVoiceRecorded = { file ->
                    chatVm.addAttachment(Uri.fromFile(file))
                    Toast.makeText(
                        ctx,
                        "Rekaman terlampir. Ketuk kirim untuk mengirim.",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onWebFetch = { webVm.reset(); showWebInput = true },
                onAskUpin = {
                    val t = input
                    chatVm.askUpin(t) { input = "" }
                },
                isStreaming = state.isStreaming,
                replyDraft = state.replyDraft,
                onCancelReply = { chatVm.clearReplyDraft() },
                modifier = Modifier
                    .imePadding()
                    .padding(horizontal = 8.dp)
                    .padding(top = 2.dp, bottom = 2.dp)
            )
        }
    }

    // v8: dialog teruskan ke percakapan lain.
    forwardMsg?.let { fm ->
        AlertDialog(
            onDismissRequest = { forwardMsg = null },
            title = { Text(Lang.tr("Teruskan ke…")) },
            text = {
                Column(
                    Modifier.heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    TextButton(onClick = {
                        chatVm.forwardMessage(fm, -1L)
                        forwardMsg = null
                        Toast.makeText(
                            ctx, "Diteruskan ke percakapan baru.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }) { Text(Lang.tr("＋ Percakapan baru")) }
                    conversations.forEach { conv ->
                        TextButton(onClick = {
                            chatVm.forwardMessage(fm, conv.id)
                            forwardMsg = null
                            Toast.makeText(
                                ctx,
                                "Diteruskan ke \"${conv.title}\"",
                                Toast.LENGTH_SHORT
                            ).show()
                        }) {
                            Text(
                                conv.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { forwardMsg = null }) {
                    Text(Lang.tr("Batal"))
                }
            }
        )
    }

    // Code86/88: panel antrean kartu opaque terlipat, layout sendiri,
    // tidak overlay/menimpa bubble chat.
    if (state.promptJobs.isNotEmpty()) {
        var queueExpanded by remember { mutableStateOf(false) }
        Card(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 3.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    "⏳ ${state.promptJobs.size} antrean · " +
                        state.promptJobs.first().status.name.lowercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { queueExpanded = !queueExpanded }) {
                    Text(if (queueExpanded) "Lipat" else "Lihat")
                }
            }
            if (queueExpanded) {
            state.promptJobs.take(8).forEach { job ->
                val label = when (job.status) {
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING -> "Berjalan"
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING ->
                        "Koreksi menunggu checkpoint"
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.WAITING_APPROVAL ->
                        "Menunggu izin"
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.PAUSED ->
                        "Jeda / pulih"
                    else -> "Antre"
                }
                Text(
                    "$label • ${job.kind.name} • ${job.text.take(90)}",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2
                )
                if (job.checkpoint.isNotBlank()) {
                    Text(
                        job.checkpoint,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    if (job.status !=
                        id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING &&
                        job.status !=
                        id.sukiapps.hermes.domain.runtime.PromptJobStatus.WAITING_APPROVAL
                    ) {
                        TextButton(onClick = { chatVm.checkpointPromptJob(job.id) }) {
                            Text(Lang.tr("Checkpoint"))
                        }
                        TextButton(onClick = { chatVm.prioritizePromptJob(job.id) }) {
                            Text(Lang.tr("Prioritas"))
                        }
                        TextButton(onClick = { chatVm.movePromptJob(job.id, -1) }) {
                            Text(Lang.tr("Naik"))
                        }
                        TextButton(onClick = { chatVm.movePromptJob(job.id, 1) }) {
                            Text(Lang.tr("Turun"))
                        }
                        if (!state.isStreaming) {
                            TextButton(onClick = { chatVm.resumePromptJob(job.id) }) {
                                Text(Lang.tr("Jalankan"))
                            }
                        }
                    }
                    TextButton(onClick = { chatVm.cancelPromptJob(job.id) }) {
                        Text(Lang.tr("Batal"))
                    }
                }
            }
            if (state.promptJobs.size > 8) {
                Text(
                    "+${state.promptJobs.size - 8} job lain tersimpan di antrean.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            }
        }
        }
    }

    // Dialog edit pesan.
    editingMsg?.let { m ->
        AlertDialog(
            onDismissRequest = { editingMsg = null },
            title = { Text(Lang.tr("Edit pesan")) },
            text = {
                TextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 8
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    chatVm.editAndResend(m.id, editText)
                    editingMsg = null
                }) { Text(Lang.tr("Kirim ulang")) }
            },
            dismissButton = {
                TextButton(onClick = { editingMsg = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // v10 (revisi): dialog kandidat waktu ambigu ("Ingatkan saya").
    remindCandidates?.let { c ->
        AlertDialog(
            onDismissRequest = { remindCandidates = null },
            title = { Text(Lang.tr("Pilih waktu pengingat")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    c.options.forEach { p ->
                        TextButton(
                            onClick = {
                                chatVm.createReminderFromCandidate(
                                    c.title, p
                                ) { ok, label ->
                                    Toast.makeText(
                                        ctx,
                                        if (ok) "Pengingat dibuat: $label"
                                        else "Gagal membuat pengingat.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    if (ok) ensureNotifPermission()
                                }
                                remindCandidates = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                p.label,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { remindCandidates = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // ---- "Ambil dari web" (v9.2; v11 F3: dua mode).
    if (showWebInput) {
        AlertDialog(
            onDismissRequest = { showWebInput = false },
            title = { Text(Lang.tr("Ambil dari web")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = webVm.urlText,
                        onValueChange = webVm::setUrl,
                        label = { Text(Lang.tr("URL (http/https)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // v11 F3: pilih mode — server (default) atau langsung.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = webVm.mode == FetchMode.SERVER,
                            onClick = { webVm.setMode(FetchMode.SERVER) }
                        )
                        Text(
                            "Ringkas via server",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.clickable {
                                webVm.setMode(FetchMode.SERVER)
                            }
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = webVm.mode == FetchMode.DIRECT,
                            onClick = { webVm.setMode(FetchMode.DIRECT) }
                        )
                        Text(
                            "Ambil langsung dari HP",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.clickable {
                                webVm.setMode(FetchMode.DIRECT)
                            }
                        )
                    }
                    Text(
                        if (webVm.mode == FetchMode.SERVER)
                            "Via muse-vm (bagus untuk halaman berat-JS). " +
                                "Otomatis fallback ke mode langsung bila server mati."
                        else
                            "Langsung dari HP — aksi manual, bukan browsing otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWebInput = false
                        webVm.fetch()
                    },
                    enabled = !webVm.loading
                ) { Text(Lang.tr("Ambil")) }
            },
            dismissButton = {
                TextButton(onClick = { showWebInput = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // v11 F3: tawaran browse otomatis — pola "cek halaman <url>" di pesan user.
    val browseOffer = state.browseOfferUrl
    if (browseOffer != null) {
        AlertDialog(
            onDismissRequest = { chatVm.dismissBrowseOffer() },
            title = { Text(Lang.tr("Cek halaman?")) },
            text = {
                Text(
                    "Kamu menulis \"cek halaman\". Ambil ringkasan dari:\n$browseOffer",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { chatVm.confirmBrowseOffer() }) {
                    Text(Lang.tr("Ambil ringkasan"))
                }
            },
            dismissButton = {
                TextButton(onClick = { chatVm.dismissBrowseOffer() }) {
                    Text(Lang.tr("Nanti saja"))
                }
            }
        )
    }

    // Preview hasil / loading / error.
    val webBusy = webVm.loading
    val webText = webVm.result
    val webErr = webVm.error
    if (webBusy || webText != null || webErr != null) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { webVm.reset() },
            title = {
                Column {
                    Text(Lang.tr("Hasil ambil web"))
                    webVm.sourceNote?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                when {
                    webBusy -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(Lang.tr("Mengambil halaman…"))
                        }
                    }
                    webErr != null -> Text(webErr)
                    else -> {
                        val full = webText.orEmpty()
                        val shown = full.take(PREVIEW_CHARS)
                        Column {
                            Text(
                                shown,
                                modifier = Modifier
                                    .heightIn(max = 400.dp)
                                    .verticalScroll(rememberScrollState()),
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (full.length > PREVIEW_CHARS) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "…(dipotong, total ${full.length} karakter)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (webText != null) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(webText))
                        Toast.makeText(ctx, "Disalin.", Toast.LENGTH_SHORT).show()
                    }) { Text(Lang.tr("Salin")) }
                }
            },
            dismissButton = {
                Row {
                    if (webText != null) {
                        TextButton(onClick = {
                            val insert = webText.take(PREVIEW_CHARS)
                            input = if (input.isBlank()) insert
                            else "$input\n\n$insert"
                            webVm.reset()
                            Toast.makeText(
                                ctx,
                                "Dimasukkan ke input — review dulu sebelum kirim.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }) { Text(Lang.tr("Masukkan ke input chat")) }
                    }
                    TextButton(onClick = { webVm.reset() }) { Text(Lang.tr("Tutup")) }
                }
            }
        )
    }
}

/**
 * v10 — Animasi masuk pesan: slide-up 12dp + fade, 180ms.
 * [animate] false = tampil langsung (mis. pesan lama saat scroll).
 */
@Composable
private fun EnterAnimation(
    animate: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!animate) {
        Box(modifier) { content() }
        return
    }
    val alpha = remember { Animatable(0f) }
    val dy = remember { Animatable(28f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(240)) }
        launch { dy.animateTo(0f, androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioLowBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) }
    }
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            translationY = dy.value
        }
    ) {
        content()
    }
}

/* akhir ChatScreen */
