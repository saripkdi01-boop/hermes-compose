package id.sukiapps.hermes.ui.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.notif.ExecNotifier
import id.sukiapps.hermes.data.store.ExecutionLog
import id.sukiapps.hermes.data.agent.MemoryWriter
import id.sukiapps.hermes.data.agent.SoulPrompt
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.data.connectors.UpinConnector
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ChatRepository
import id.sukiapps.hermes.domain.AIProvider
import id.sukiapps.hermes.domain.AIHttpException
import id.sukiapps.hermes.domain.ChatMessage
import id.sukiapps.hermes.domain.ChatRequest
import id.sukiapps.hermes.util.FileUtil
import id.sukiapps.hermes.util.Markdown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Satu lampiran siap kirim. */
data class AttachmentItem(
    val uri: Uri,
    val name: String,
    val size: Long,
    val mime: String?,
    val kind: Kind,
    val imageBase64: String? = null,
    val textContent: String? = null
) {
    enum class Kind { IMAGE, VIDEO, AUDIO, TEXT, FILE }
}

data class UiMessage(
    val id: Long,
    val timestamp: Long = 0L,
    val role: String, // "user" | "assistant"
    val content: String,
    val attachmentSummary: String? = null,
    // 14.23 — bubble chat: semua opsional, default null supaya pemetaan
    // lama (ChatViewModel baris ~183) tetap kompilasi tanpa perubahan.
    // Produsennya bertahap: kartu persetujuan sudah terhubung penuh di
    // ChatScreen; kutipan, reaksi, opsi, dan metadata berkas dirender
    // bila datanya ada (produsen balasan/reaksi/file-share menyusul).
    val replyToId: Long? = null,
    val replyToSnippet: String? = null,
    val reaction: String? = null,
    val forwardedFrom: String? = null,
    val options: List<String>? = null,
    val selectedOption: Int? = null,
    val fileMeta: FileMeta? = null
) {
    /** Alias timestamp untuk grouping ChatScreen. */
    val createdAt: Long get() = timestamp
}

/** Draf balasan berkutipan (strip di atas InputBar). */
data class ReplyDraft(
    val messageId: Long,
    val senderName: String,
    val excerpt: String
)

data class ToolEventUi(
    val name: String,
    val phase: String,
    val ok: Boolean,
    val durationMs: Long,
    val summary: String,
    val label: String
)

data class ChatUiState(
    val convId: Long = -1L,
    val title: String = "Percakapan baru",
    val model: String = "",
    val persona: String = "",
    val messages: List<UiMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val error: String? = null,
    val tokenEstimate: Int = 0,
    // v9.4: Upin sedang ditanya (polling jawaban)
    val upinBusy: Boolean = false,
    // Daftar event tool giliran terakhir; tetap terlihat setelah
    // jawaban selesai sampai pesan berikutnya, tidak disimpan ke pesan.
    val toolEvents: List<ToolEventUi> = emptyList(),
    val toolSupport: String = "UNKNOWN",
    // Upgrade 30 Des 2026: catatan transparansi konteks (ringkasan/
    // pemotongan) — user tahu persis apa yang dikirim ke provider.
    val contextNote: String? = null,
    val replyDraft: ReplyDraft? = null,
    val sendFailed: Boolean = false,
    val browseOfferUrl: String? = null,
    // v7.4 steering: pesan sela menunggu pilihan + antrean.
    val steerPendingText: String? = null,
    val queuedText: String? = null,
    // Code80: run basi/terhenti ditandai jujur + tombol Ulangi.
    val staleRunNotice: String? = null
    // 14.22: Mode Agen lama (agentMode/agentStatus + runAgentSession)
    // DIHAPUS — satu-satunya Mode Agen kini saklar di ChatScreen yang
    // mengarah ke mesin agen tunggal (ManusViewModel.submitAndRun).
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    @ApplicationContext private val appCtx: Context,
    private val repo: ChatRepository,
    private val prefs: AppPrefs,
    private val ai: AIProvider,
    private val memoryWriter: MemoryWriter,
    private val upin: UpinConnector,
    private val gate: PermissionGate,
    private val execNotifier: ExecNotifier,
    private val reminders: id.sukiapps.hermes.data.local.ReminderRepository,
    private val webFetch: id.sukiapps.hermes.data.connectors.WebFetchConnector
) : ViewModel() {

    // v14.10: throttle notifikasi eksekusi (timestamp terakhir per kategori).
    private var lastPromptNotifAt = 0L
    private var lastDoneNotifAt = 0L
    private var lastToolNotifAt = 0L
    private var lastErrorNotifAt = 0L

    private fun postPromptNotif(summary: String) {
        if (!prefs.notifEnabled || !prefs.notifExec) return
        val now = System.currentTimeMillis()
        if (now - lastPromptNotifAt < 60_000L) return
        lastPromptNotifAt = now
        execNotifier.notifyExec("Prompt terkirim", summary)
    }

    private fun postDoneNotif(text: String) {
        if (!prefs.notifEnabled || !prefs.notifExec) return
        val now = System.currentTimeMillis()
        if (now - lastDoneNotifAt < 60_000L) return
        lastDoneNotifAt = now
        execNotifier.notifyDone("Respons selesai", text)
    }

    private fun postToolNotif(toolName: String) {
        if (!prefs.notifEnabled || !prefs.notifExec) return
        val now = System.currentTimeMillis()
        if (now - lastToolNotifAt < 30_000L) return
        lastToolNotifAt = now
        execNotifier.notifyExec("Tool selesai", toolName)
    }

    private fun postErrorNotif(message: String) {
        if (!prefs.notifEnabled || !prefs.notifExec) return
        val now = System.currentTimeMillis()
        if (now - lastErrorNotifAt < 30_000L) return
        lastErrorNotifAt = now
        execNotifier.notifyError("Gagal eksekusi", message)
    }

    private fun postApprovalNotif(toolName: String) {
        if (!prefs.notifEnabled || !prefs.notifApproval) return
        execNotifier.notifyApproval("Perlu izin", toolName)
    }

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val attachments = mutableListOf<AttachmentItem>()
    private val _attachmentsFlow = MutableStateFlow<List<AttachmentItem>>(emptyList())
    val attachmentsFlow: StateFlow<List<AttachmentItem>> = _attachmentsFlow.asStateFlow()

    private var streamJob: Job? = null
    // Code80 watchdog run: heartbeat token/tool event + persisten.
    private var watchdogJob: Job? = null
    @Volatile private var lastRunActivityAt = 0L
    private var lastHeartbeatWriteAt = 0L
    private var staleNoticeConvId = -1L
    private val runPrefs by lazy {
        appCtx.getSharedPreferences("hermes_run_watchdog", Context.MODE_PRIVATE)
    }
    private fun markRunActivity(convId: Long) {
        val now = System.currentTimeMillis()
        lastRunActivityAt = now
        if (now - lastHeartbeatWriteAt > 10_000L) {
            lastHeartbeatWriteAt = now
            runPrefs.edit().putLong("convId", convId)
                .putLong("lastActivityAt", now).apply()
        }
    }
    private fun clearRunHeartbeat() {
        watchdogJob?.cancel(); watchdogJob = null
        runPrefs.edit().clear().apply()
    }
    /** Code80: kartu izin nyata di chat (aksi/target/Setujui/Tolak). */
    val pendingApproval: StateFlow<id.sukiapps.hermes.data.audit.GateRequest?> =
        gate.pending
    fun resolveApproval(granted: Boolean) {
        gate.pending.value?.let { gate.resolve(it, granted, false) }
    }
    fun dismissStaleNotice() {
        staleNoticeConvId = -1L
        _state.update { it.copy(staleRunNotice = null) }
    }
    private val generation =
        id.sukiapps.hermes.domain.runtime.GenerationToken()
    @Volatile private var activeGeneration = 0L
    private var lastPrompt: String = ""
    private var collectJob: Job? = null
    // v9.4: job polling jawaban Upin (dibatalkan saat kirim lain/keluar layar)
    private var upinJob: Job? = null

    // Jiwa Hermes: cache prompt rakitan per conversation + hitung pesan user
    // untuk pemicu write-back yang murah.
    private var soulCache: Pair<Long, String>? = null
    private var userMsgCount = 0

    init {
        _state.update {
            it.copy(model = prefs.model, persona = prefs.persona, toolSupport = prefs.toolSupport(prefs.model))
        }
        // Code80: heartbeat run dari proses lama = run Terhenti.
        val startedAt = runPrefs.getLong("startedAt", 0L)
        val notice = id.sukiapps.hermes.domain.runtime.RunWatchdog.recoveredNotice(
            startedAt, runPrefs.getLong("lastActivityAt", 0L),
            System.currentTimeMillis()
        )
        if (notice != null) {
            staleNoticeConvId = runPrefs.getLong("convId", prefs.currentConvId)
            _state.update { it.copy(staleRunNotice = notice, sendFailed = true) }
        }
        runPrefs.edit().clear().apply()
        openConversation(prefs.currentConvId)
        // Izin diputuskan -> status kapsul maju dari "Menunggu izin"
        // ke menjalankan, tidak membeku (bug screenshot 09.02).
        viewModelScope.launch {
            var hadPending = false
            gate.pending.collect { req ->
                if (req != null) {
                    hadPending = true
                    markRunActivity(_state.value.convId)
                } else if (hadPending) {
                    hadPending = false
                    markRunActivity(_state.value.convId)
                    if (_state.value.isStreaming) {
                        _state.update { s ->
                            s.copy(toolEvents = s.toolEvents.map { e ->
                                if (e.phase == "APPROVAL") e.copy(
                                    phase = "RUNNING",
                                    summary = "Izin diputuskan, menjalankan aksi…"
                                ) else e
                            })
                        }
                    }
                }
            }
        }
    }

    fun refreshSettings() {
        _state.update { it.copy(model = prefs.model, persona = prefs.persona, toolSupport = prefs.toolSupport(prefs.model)) }
    }

    /** Buka percakapan; -1 = baru (belum disimpan sampai pesan pertama). */
    fun openConversation(convId: Long) {
        if (convId != staleNoticeConvId) dismissStaleNotice()
        stopStream()
        collectJob?.cancel()
        if (convId <= 0) {
            _state.update {
                ChatUiState(model = prefs.model, persona = prefs.persona, toolSupport = prefs.toolSupport(prefs.model))
            }
            prefs.currentConvId = -1L
            return
        }
        prefs.currentConvId = convId
        collectJob = viewModelScope.launch {
            repo.messages(convId).collect { list ->
                val conv = repo.conversation(convId)
                _state.update {
                    it.copy(
                        convId = convId,
                        title = conv?.title ?: "Percakapan",
                        messages = list.map { m ->
                            UiMessage(
                                id = m.id,
                        timestamp = m.createdAt,
                                role = m.role,
                                content = m.content,
                                attachmentSummary = m.attachmentPath,
                                replyToId = m.replyToId,
                                replyToSnippet = m.replyToExcerpt,
                                reaction = m.reaction,
                                forwardedFrom = m.forwardedFrom
                            )
                        },
                        error = null
                    )
                }
                updateTokenEstimate()
            }
        }
    }

    fun newConversation() {
        // Chat lama "ditutup" → coba tulis ingatan dari 10 pesan terakhir.
        cancelUpin()
        val oldId = _state.value.convId
        if (oldId > 0) {
            viewModelScope.launch(Dispatchers.IO) {
                val snapshot = repo.lastMessages(oldId, 10)
                    .map { ChatMessage(it.role, it.content) }
                memoryWriter.maybeWriteBack(snapshot)
            }
        }
        soulCache = null
        clearAttachments()
        openConversation(-1L)
    }

    // ---------- lampiran ----------

    fun addAttachment(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val info = FileUtil.info(appCtx, uri)
            val lower = info.name.lowercase()
            val kind = when (
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .kindOf(info.mime, info.name)
            ) {
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .AttachKind.IMAGE -> AttachmentItem.Kind.IMAGE
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .AttachKind.VIDEO -> AttachmentItem.Kind.VIDEO
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .AttachKind.AUDIO -> AttachmentItem.Kind.AUDIO
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .AttachKind.TEXT -> AttachmentItem.Kind.TEXT
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .AttachKind.FILE -> AttachmentItem.Kind.FILE
            }
            val item = when (kind) {
                AttachmentItem.Kind.IMAGE ->
                    AttachmentItem(uri, info.name, info.size, info.mime, kind,
                        imageBase64 = FileUtil.imageToBase64(appCtx, uri))
                AttachmentItem.Kind.TEXT ->
                    AttachmentItem(uri, info.name, info.size, info.mime, kind,
                        textContent = FileUtil.readText(appCtx, uri))
                AttachmentItem.Kind.VIDEO, AttachmentItem.Kind.AUDIO,
                AttachmentItem.Kind.FILE ->
                    AttachmentItem(uri, info.name, info.size, info.mime, kind)
            }
            withContext(Dispatchers.Main) {
                attachments.add(item)
                _attachmentsFlow.value = attachments.toList()
            }
        }
    }

    fun removeAttachment(uri: Uri) {
        attachments.removeAll { it.uri == uri }
        _attachmentsFlow.value = attachments.toList()
    }

    fun clearAttachments() {
        attachments.clear()
        _attachmentsFlow.value = emptyList()
    }

    // ---------- kirim ----------

    // Upgrade 30 Des 2026: guard anti-duplikat — tap ganda / kirim
    // beruntun tidak boleh membuat dua pesan user + dua stream.
    private val sendInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    fun send(text: String) {
        // code78: prompt shortcut /trigger diekspansi dari database multiagent.
        val prompt = runCatching {
            val store = id.sukiapps.hermes.domain.multiagent.MultiAgentStore(
                java.io.File(appCtx.filesDir, "hermes-runtime")
            )
            id.sukiapps.hermes.domain.chat.ComposerEngine.expandShortcut(
                text.trim(),
                store.shortcuts().map { it.trigger to it.body }
            )
        }.getOrDefault(text.trim())
        if (prompt.isEmpty() && attachments.isEmpty()) return
        dismissStaleNotice()
        if (_state.value.isStreaming) {
            // Steering: jangan tolak diam-diam; tawarkan sela/antre/batal.
            _state.update { it.copy(steerPendingText = prompt) }
            return
        }
        if (!sendInFlight.compareAndSet(false, true)) return
        cancelUpin() // kirim pesan lain → hentikan polling Upin
        // Tawaran browse: pola "cek halaman <url>" (konfirmasi dulu).
        Regex("(?i)cek halaman\\s+(https?://\\S+)").find(prompt)?.let { m ->
            _state.update { it.copy(browseOfferUrl = m.groupValues[1]) }
        }
        val atts = attachments.toList()
        clearAttachments()
        viewModelScope.launch {
            try {
                sendInternal(prompt, atts)
            } finally {
                sendInFlight.set(false)
            }
        }
    }

    /** Kirim ulang: jawaban baru untuk pesan user terakhir (tanpa duplikat). */
    fun regenerate() {
        dismissStaleNotice()
        val s = _state.value
        if (s.isStreaming || s.convId <= 0) return
        val lastUser = s.messages.lastOrNull { it.role == "user" } ?: return
        viewModelScope.launch { streamReply(s.convId, lastUser.content, emptyList()) }
    }

    /** Coba lagi setelah error: sama seperti regenerate. */
    fun retry() = regenerate()

    /**
     * Lanjutkan eksplorasi setelah sintesis bukti sementara.
     * Konteks percakapan + ringkasan tool diteruskan; model dilarang
     * mengulang tool yang sudah berhasil pada giliran sebelumnya.
     */
    fun continueExploration() {
        val s = _state.value
        if (s.isStreaming || s.convId <= 0) return
        val lastUser = s.messages.lastOrNull { it.role == "user" } ?: return
        val evidence = s.toolEvents
            .filter { it.name != "synthesis" }
            .map {
                id.sukiapps.hermes.domain.tools.ToolEvidence(
                    name = it.name,
                    ok = it.ok,
                    summary = it.summary
                )
            }
        val prompt = id.sukiapps.hermes.domain.tools.ToolLoopPolicy
            .continuationPrompt(lastUser.content, evidence)
        viewModelScope.launch { streamReply(s.convId, prompt, emptyList()) }
    }

    /** Edit pesan user lalu kirim ulang (jawaban setelahnya dihapus & dibuat baru). */
    fun editAndResend(msgId: Long, newText: String) {
        val text = newText.trim()
        if (text.isEmpty()) return
        val convId = _state.value.convId
        if (convId <= 0) return
        viewModelScope.launch(Dispatchers.IO) {
            repo.editUserMessage(convId, msgId, text)
            streamReply(convId, text, emptyList())
        }
    }

    fun stopStream() {
        clearRunHeartbeat()
        generation.invalidate()
        streamJob?.cancel()
        streamJob = null
        if (_state.value.isStreaming) {
            _state.update { it.copy(isStreaming = false) }
        }
    }

    /** Sela sekarang: batalkan tahap aman, gabungkan koreksi ke tugas sama. */
    fun steerInterrupt() {
        val correction = _state.value.steerPendingText ?: return
        val convId = _state.value.convId
        val evidence = _state.value.toolEvents
            .filter { it.name != "synthesis" }
            .map { it.name to it.ok }
        generation.invalidate()
        streamJob?.cancel(); streamJob = null
        _state.update {
            it.copy(
                steerPendingText = null, isStreaming = false,
                toolEvents = it.toolEvents + ToolEventUi(
                    name = "steer", phase = "RUNNING", ok = false,
                    durationMs = 0,
                    summary = "Disela — menggabungkan koreksi ke tugas yang sama…",
                    label = "Disela"
                )
            )
        }
        val merged = id.sukiapps.hermes.domain.runtime.SteeringCore
            .mergePrompt(lastPrompt, correction, evidence)
        viewModelScope.launch {
            if (convId > 0) {
                repo.addMessage(convId, "user", "[Sela] $correction", null)
                streamReply(convId, merged, emptyList())
            }
        }
    }

    fun steerQueue() {
        val text = _state.value.steerPendingText ?: return
        _state.update { it.copy(steerPendingText = null, queuedText = text) }
    }

    fun steerCancelTask() {
        _state.update { it.copy(steerPendingText = null, queuedText = null) }
        stopStream()
    }

    fun steerDismiss() {
        _state.update { it.copy(steerPendingText = null) }
    }

    // ---------- v9.4: Tanya Upin ----------

    /** Batalkan polling Upin (dipanggil saat kirim pesan lain / keluar layar). */
    fun cancelUpin() {
        upinJob?.cancel()
        upinJob = null
        if (_state.value.upinBusy) {
            _state.update { it.copy(upinBusy = false) }
        }
    }

    /**
     * Tanya Upin: gate MEDIUM (boleh ingat) → kosongkan input (via
     * [onConsumed]) → indikator "mengetik" → kirim + polling tiap 5 detik
     * (maks 3 menit) → jawaban masuk Room sebagai pesan assistant.
     * Error (401/timeout) tampil sebagai pesan di chat, tanpa crash.
     */
    fun askUpin(question: String, onConsumed: () -> Unit = {}) {
        val q = question.trim()
        if (q.isEmpty() || upinJob != null) return
        upinJob = viewModelScope.launch {
            try {
                postApprovalNotif("Upin")
                val granted = gate.request(
                    "Upin",
                    "Kirim ke Upin:\n${q.take(200)}",
                    DangerLevel.MEDIUM
                )
                if (!granted) {
                    _state.update {
                        it.copy(error = "Ditolak — dicatat di Riwayat Izin.")
                    }
                    return@launch
                }
                onConsumed()
                var convId = _state.value.convId
                if (convId <= 0) {
                    convId = withContext(Dispatchers.IO) {
                        repo.newConversation(
                            repo.makeTitle(q),
                            prefs.persona
                        )
                    }
                    prefs.currentConvId = convId
                    openConversation(convId)
                }
                withContext(Dispatchers.IO) {
                    repo.addMessage(convId, "user", q, null)
                }
                _state.update { it.copy(upinBusy = true, error = null) }
                ExecutionLog.log("tool", "Tanya Upin", q.take(200), "start")
                postToolNotif("Tanya Upin")
                val jobId = withContext(Dispatchers.IO) { upin.sendMessage(q) }
                val answer = pollUpinAnswer(jobId)
                withContext(Dispatchers.IO) {
                    repo.addMessage(convId, "assistant", answer, null)
                    ExecutionLog.log("tool", "Upin menjawab", "${answer.length} karakter", "ok")
                    postToolNotif("Upin menjawab")
                }
            } catch (e: CancellationException) {
                throw e // batal wajar (kirim lain / keluar layar) — tanpa pesan error
            } catch (e: Exception) {
                val msg = "⚠️ Upin: ${(e.message ?: "Gagal.").take(200)}"
                withContext(NonCancellable + Dispatchers.IO) {
                    val cid = _state.value.convId
                    if (cid > 0) repo.addMessage(cid, "assistant", msg, null)
                    else _state.update { it.copy(error = msg, sendFailed = true) }
                }
            } finally {
                withContext(NonCancellable) {
                    _state.update { it.copy(upinBusy = false) }
                }
                upinJob = null
            }
        }
    }

    /** Polling /upin/reply tiap 5 detik sampai "done" atau 3 menit. */
    private suspend fun pollUpinAnswer(jobId: String): String {
        val deadline = System.currentTimeMillis() + 3 * 60 * 1000L
        while (true) {
            val (status, answer) = withContext(Dispatchers.IO) {
                upin.pollReply(jobId)
            }
            if (status == "done") {
                return answer?.trim()?.ifBlank { "(jawaban kosong)" }
                    ?: "(jawaban kosong)"
            }
            if (status == "unknown") {
                throw AIHttpException("Upin: job tidak dikenal server. Coba kirim ulang.")
            }
            if (System.currentTimeMillis() >= deadline) {
                throw AIHttpException("Upin tidak menjawab dalam 3 menit.")
            }
            delay(5000)
        }
    }

    // ---------- internal ----------

    private suspend fun sendInternal(
        prompt: String,
        atts: List<AttachmentItem>
    ) {
        val model = prefs.model.ifBlank {
            _state.update { it.copy(error = "Pilih model dulu di Pengaturan.") }
            return
        }
        var convId = _state.value.convId
        if (convId <= 0) {
            convId = withContext(Dispatchers.IO) {
                repo.newConversation(repo.makeTitle(prompt.ifBlank { "Lampiran" }), prefs.persona)
            }
            prefs.currentConvId = convId
            openConversation(convId)
        }

        // Susun prompt akhir: teks + isi file teks.
        val fullPrompt = buildString {
            append(prompt.ifBlank { "Jelaskan lampiran berikut." })
            for (a in atts.filter { it.kind == AttachmentItem.Kind.TEXT }) {
                append("\n\n[Isi file ${a.name}]:\n")
                append(a.textContent ?: "(gagal membaca file)")
            }
            for (a in atts.filter { it.kind == AttachmentItem.Kind.FILE }) {
                append("\n\n[Lampiran: ${a.name} (${FileUtil.formatSize(a.size)})]")
            }
        }
        val imageB64s = atts
            .filter { it.kind == AttachmentItem.Kind.IMAGE && it.imageBase64 != null }
            .map { it.imageBase64!! }
        val attSummary = if (atts.isEmpty()) null else
            atts.joinToString(", ") { "${it.name} (${FileUtil.formatSize(it.size)})" }

        val reply = _state.value.replyDraft
        if (reply != null) clearReplyDraft()
        val promptWithReply = if (reply == null) fullPrompt else
            id.sukiapps.hermes.domain.chat.MessageActionsCore
                .replyPrompt(reply.senderName, reply.excerpt, fullPrompt)
        withContext(Dispatchers.IO) {
            repo.addMessage(
                convId, "user", promptWithReply, attSummary,
                replyToId = reply?.messageId,
                replyToExcerpt = reply?.excerpt
            )
        }
        // Tiap 10 pesan user → coba tulis ingatan (murah, fire-and-forget).
        userMsgCount++
        if (userMsgCount % 10 == 0) {
            viewModelScope.launch(Dispatchers.IO) {
                val snapshot = repo.lastMessages(convId, 10)
                    .map { ChatMessage(it.role, it.content) }
                memoryWriter.maybeWriteBack(snapshot)
            }
        }
        // 14.22: chat biasa SELALU lewat streamReply. Mode Agen tidak lagi
        // bercabang di sini — kiriman agen ditangani ChatScreen langsung
        // ke ManusViewModel.submitAndRun (mesin agen tunggal).
        streamReply(convId, promptWithReply, imageB64s)
    }

    // ---------- Agen di chat utama (14.22: mesin tunggal) ----------
    //
    // Jalur ini SENGAJA tidak memakai LLM sama sekali: goal diteruskan ke
    // mesin Manus (submitAndRun di ManusViewModel, milik layar), jadi tidak
    // ada gate "Pilih model dulu" di sini — tugas Manus tidak butuh model
    // chat. Yang dilakukan fungsi ini hanya mencatat goal sebagai pesan
    // user di percakapan yang sedang dibuka (atau percakapan baru), supaya
    // kartu timeline dan hasil akhir punya konteks percakapan.
    // Membatalkan/mematikan Mode Manus di tengah tugas TIDAK membatalkan
    // tugas: pelaksana Manus terus berjalan sampai selesai/dibatalkan
    // lewat tombol Batal di kartu; saklar hanya mengatur kiriman BARU.
    fun recordManusGoal(text: String, onRecorded: (Long) -> Unit) {
        val goal = text.trim()
        if (goal.isEmpty()) return
        viewModelScope.launch {
            var convId = _state.value.convId
            if (convId <= 0) {
                convId = withContext(Dispatchers.IO) {
                    repo.newConversation(repo.makeTitle(goal), prefs.persona)
                }
                prefs.currentConvId = convId
                openConversation(convId)
            }
            withContext(Dispatchers.IO) {
                repo.addMessage(convId, "user", goal, null)
            }
            onRecorded(convId)
        }
    }

    /** Tempel hasil akhir tugas Manus sebagai pesan asisten di [convId]. */
    fun recordManusResult(convId: Long, summary: String) {
        if (convId <= 0 || summary.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repo.addMessage(convId, "assistant", summary, null)
        }
    }

    /** Rakit system prompt jiwa SEKALI per conversation (cache per convId). */
    private suspend fun getSoulPrompt(convId: Long, firstPrompt: String): String {
        // Sinkron dua arah: cache hanya sah bila tanda tangan file
        // .md sama; edit profil/memory write-back langsung terasa
        // di pesan chat berikutnya.
        val sig = withContext(Dispatchers.IO) {
            id.sukiapps.hermes.data.agent.AgentFiles.signature(appCtx)
        }
        val key = convId * 1_000_003L + sig.hashCode()
        soulCache?.let { if (it.first == key) return it.second }
        val built = SoulPrompt.build(appCtx, firstPrompt)
        soulCache = key to built
        return built
    }

    /** Streaming jawaban asisten untuk prompt yang SUDAH tersimpan di DB. */
    private suspend fun streamReply(
        convId: Long,
        prompt: String,
        imageB64s: List<String>,
        extraSystem: String = ""
    ) {
        val model = prefs.model.ifBlank {
            _state.update { it.copy(error = "Pilih model dulu di Pengaturan.") }
            return
        }
        // Upgrade 30 Des 2026 — framework konteks panjang:
        // ambil SELURUH riwayat dari DB (asli tidak pernah dihapus),
        // lalu ContextEngine memilih yang dikirim sesuai anggaran
        // token (system+terbaru+relevan; sisanya ringkasan transparan).
        // Menggantikan batas keras lama "20 pesan terakhir".
        val fullHistory = withContext(Dispatchers.IO) {
            val all = repo.messagesByConvOnce(convId)
            val withoutCurrent = if (all.isNotEmpty() && all.last().role == "user" &&
                all.last().content == prompt
            ) {
                all.dropLast(1)
            } else {
                all
            }
            withoutCurrent.map { ChatMessage(it.role, it.content) }
        }
        // Jiwa Hermes: system prompt dirakit SEKALI per conversation dimulai.
        val soulPrompt = getSoulPrompt(convId, prompt)
        val personaText = prefs.persona.ifBlank { "Kamu adalah asisten AI yang membantu." }
        // v9.5: model wajib tahu fitur aplikasi yang menjalankannya.
        val capsBlock = id.sukiapps.hermes.domain.AppCapabilities.promptBlock()
        val basePrompt = if (soulPrompt.isBlank()) personaText
        else "$soulPrompt\n\n$personaText"
        // Putaran 2: proyek aktif + memory v2 + konteks tertunda
        // dari Agent Hub (skill/RAG/riset/planning) masuk system prompt.
        val hubBlock = withContext(Dispatchers.IO) {
            buildString {
                val proj = id.sukiapps.hermes.data.agenthub.AgentHubStore
                    .activeProjectBlock(appCtx)
                if (proj.isNotBlank()) append(proj).append("\n\n")
                val mem = id.sukiapps.hermes.data.agenthub.AgentHubStore
                    .readMemory(appCtx)
                val memText = id.sukiapps.hermes.domain.memory.MemoryV2
                    .snapshot(mem)
                if (mem.memory.isNotEmpty() || mem.user.isNotEmpty()) {
                    append("[Memory v2]\n").append(memText.take(4000))
                        .append("\n\n")
                }
                val pending = id.sukiapps.hermes.data.agenthub.AgentHubStore
                    .takePendingContext(appCtx)
                if (pending.isNotBlank()) {
                    append("[Konteks dari Agent Hub]\n").append(pending)
                }
            }.trim()
        }
        val systemPrompt = "$basePrompt\n\n$capsBlock" +
            if (hubBlock.isBlank()) "" else "\n\n$hubBlock" +
            if (extraSystem.isBlank()) "" else "\n\n$extraSystem"
        val assembled = id.sukiapps.hermes.domain.context.ContextEngine.assemble(
            systemPrompt = systemPrompt,
            selectedContext = null,
            history = fullHistory,
            prompt = prompt,
            budget = id.sukiapps.hermes.domain.context.ContextBudget.forMaxTokens(
                prefs.maxTokens.takeIf { it > 0 },
                window = prefs.contextWindow
            ),
            imageCount = imageB64s.size
        )
        if (assembled.note.isNotBlank()) {
            ExecutionLog.log("context", "Konteks dirakit", assembled.note, "ok")
        }
        val req = ChatRequest(
            model = model,
            systemPrompt = systemPrompt,
            history = assembled.history,
            prompt = assembled.prompt,
            imageBase64s = imageB64s,
            temperature = prefs.temperature,
            topP = prefs.topP,
            maxTokens = prefs.maxTokens.takeIf { it > 0 }
        )

        val runStartedAt = System.currentTimeMillis()
        lastRunActivityAt = runStartedAt
        lastHeartbeatWriteAt = runStartedAt
        runPrefs.edit().putLong("convId", convId)
            .putLong("startedAt", runStartedAt)
            .putLong("lastActivityAt", runStartedAt).apply()
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            while (true) {
                delay(30_000L)
                if (!_state.value.isStreaming) break
                if (id.sukiapps.hermes.domain.runtime.RunWatchdog.isStale(
                        lastRunActivityAt, System.currentTimeMillis()
                    )
                ) {
                    staleNoticeConvId = convId
                    stopStream()
                    _state.update {
                        it.copy(
                            isStreaming = false,
                            staleRunNotice = id.sukiapps.hermes.domain.runtime
                                .RunWatchdog.staleNotice(),
                            sendFailed = true
                        )
                    }
                    break
                }
            }
        }
        _state.update {
            it.copy(
                isStreaming = true, streamingText = "", error = null, toolEvents = emptyList(),
                contextNote = assembled.note.ifBlank { null }, sendFailed = false,
                toolSupport = prefs.toolSupport(model)
            )
        }
        val acc = StringBuilder()
        ExecutionLog.log("prompt", "Prompt → $model", prompt.take(500), "start")
        postPromptNotif(prompt.take(40))
        // Sprint 1 Gate 2: tanpa lampiran gambar -> jalur tool-loop
        // (web_fetch); dengan gambar -> jalur vision lama tanpa tool.
        val flow = if (imageB64s.isEmpty()) {
            ai.chatStreamWithTools(req) { name, phase, ok, ms, summary ->
                markRunActivity(convId)
                if (phase == "APPROVAL") postApprovalNotif(name)
                _state.update { s ->
                    val event = ToolEventUi(
                        name = name,
                        phase = phase,
                        ok = ok,
                        durationMs = ms,
                        summary = summary,
                        label = chatToolEventLabel(name, ok, ms)
                    )
                    val existingRunning = s.toolEvents.indexOfLast {
                        it.name == name && it.phase == "RUNNING"
                    }
                    val duplicateFinished = phase == "FAILED" &&
                        s.toolEvents.any {
                            it.name == name && it.phase == phase && it.summary == summary
                        }
                    val updated = if (duplicateFinished) {
                        s.toolEvents
                    } else if (phase != "RUNNING" && existingRunning >= 0) {
                        s.toolEvents.toMutableList().apply {
                            this[existingRunning] = event
                        }
                    } else {
                        s.toolEvents + event
                    }
                    s.copy(
                        toolEvents = updated.takeLast(12),
                        toolSupport = prefs.toolSupport(model)
                    )
                }
                if (phase != "RUNNING") {
                    ExecutionLog.log(
                        "tool", name, "$ms ms", if (ok) "ok" else "fail"
                    )
                    postToolNotif(name)
                }
            }
        } else {
            ai.chatStream(req)
        }
        lastPrompt = prompt
        val myGeneration = generation.next()
        activeGeneration = myGeneration
        streamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                flow
                    .catch { e ->
                        withContext(Dispatchers.Main) {
                            // Error terklasifikasi + tersensor secret.
                            val msg = id.sukiapps.hermes.domain.ChatErrors
                                .fromThrowable(e).userMessage
                            _state.update { it.copy(error = msg, sendFailed = true) }
                            ExecutionLog.log("error", "LLM gagal", msg, "fail")
                            postErrorNotif(msg)
                        }
                    }
                    // 14.21: stream yang selesai NORMAL tapi tanpa satu token
                    // pun tidak boleh hilang tanpa jejak lagi (gejala Jerouter:
                    // loading lalu hilang, tanpa error). Tampilkan error +
                    // biarkan tombol Coba lagi (regenerate) bekerja. Cause
                    // non-null = dibatalkan user (tombol stop) → jangan
                    // tampilkan error, itu penghentian yang disengaja.
                    .onCompletion { cause ->
                        if (cause == null && acc.isEmpty()) {
                            withContext(Dispatchers.Main) {
                                if (_state.value.error == null) {
                                    val msg = "Server tidak mengirim jawaban. " +
                                        "Coba lagi atau ganti model."
                                    _state.update { it.copy(error = msg, sendFailed = true) }
                                    ExecutionLog.log("error", "LLM gagal", msg, "fail")
                                }
                            }
                        }
                    }
                    .collect { token ->
                        if (!generation.isCurrent(myGeneration)) return@collect
                        markRunActivity(convId)
                        acc.append(token)
                        val cur = acc.toString()
                        withContext(Dispatchers.Main) {
                            _state.update { it.copy(streamingText = cur) }
                        }
                    }
            } finally {
                // Jalan juga saat dibatalkan (tombol stop): simpan teks parsial.
                withContext(NonCancellable) {
                    val finalText = acc.toString()
                    if (finalText.isNotBlank()) {
                        repo.addMessage(convId, "assistant", finalText, null)
                    }
                    ExecutionLog.log("prompt", "Respons selesai", "${finalText.length} karakter", "ok")
                    postDoneNotif("${finalText.length} karakter")
                    clearRunHeartbeat()
                    withContext(Dispatchers.Main) {
                        val queued = _state.value.queuedText
                        _state.update {
                            it.copy(
                                isStreaming = false, streamingText = "",
                                queuedText = null
                            )
                        }
                        updateTokenEstimate()
                        if (!queued.isNullOrBlank() &&
                            generation.isCurrent(myGeneration)
                        ) {
                            send(queued)
                        }
                    }
                }
            }
        }
    }


    // ---------- dipulihkan 30 Des 2026 (dirujuk ChatScreen/MainActivity) ----------

    private val _prefill = MutableStateFlow<String?>(null)
    val prefill: StateFlow<String?> = _prefill.asStateFlow()

    fun prefillInput(text: String) { _prefill.value = text }
    fun consumePrefill() { _prefill.value = null }
    fun sendDirect(text: String) = send(text)

    fun setReplyDraft(m: UiMessage) {
        _state.update {
            it.copy(replyDraft = ReplyDraft(
                messageId = m.id,
                senderName = if (m.role == "user") "Anda" else "Hermes",
                excerpt = m.content.take(200)
            ))
        }
    }

    fun clearReplyDraft() {
        _state.update { it.copy(replyDraft = null) }
    }

    fun deleteMessage(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteMessage(id) }
    }

    /** v8: reaksi emoji persisten; ketuk sama = lepas. */
    fun react(m: UiMessage, emoji: String) {
        val next = id.sukiapps.hermes.domain.chat.MessageActionsCore
            .toggleReaction(m.reaction, emoji)
        viewModelScope.launch(Dispatchers.IO) {
            repo.setReaction(m.id, next)
        }
    }

    private val _conversations =
        MutableStateFlow<List<id.sukiapps.hermes.data.local.ConversationEntity>>(
            emptyList()
        )
    val conversationsFlow: StateFlow<
        List<id.sukiapps.hermes.data.local.ConversationEntity>> =
        _conversations.asStateFlow()

    init {
        viewModelScope.launch {
            repo.conversations().collect { _conversations.value = it }
        }
    }

    /** v8: teruskan ke percakapan lain (target -1 = percakapan baru). */
    fun forwardMessage(m: UiMessage, targetConvId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val target = if (targetConvId > 0) targetConvId else
                repo.newConversation(
                    repo.makeTitle(m.content), prefs.persona
                )
            repo.forwardMessage(
                target, m.content,
                id.sukiapps.hermes.domain.chat.MessageActionsCore
                    .forwardLabel(m.role)
            )
        }
    }

    /** Kirim ulang pesan user terakhir setelah gagal (tanpa duplikat). */
    fun retrySend() {
        _state.update { it.copy(sendFailed = false, error = null) }
        regenerate()
    }

    sealed interface RemindResult {
        data class Created(val label: String) : RemindResult
        data class Candidates(
            val title: String,
            val options: List<id.sukiapps.hermes.util.ParsedTime>
        ) : RemindResult
        data object None : RemindResult
    }

    fun remindFromMessage(content: String, onResult: (RemindResult) -> Unit) {
        val parsed = id.sukiapps.hermes.util.IndonesianTimeParser.parse(content)
        when {
            parsed.isEmpty() -> onResult(RemindResult.None)
            parsed.size > 1 -> onResult(
                RemindResult.Candidates(content.take(80), parsed)
            )
            else -> createReminderFromCandidate(content.take(80), parsed[0]) { ok, label ->
                onResult(if (ok) RemindResult.Created(label) else RemindResult.None)
            }
        }
    }

    fun createReminderFromCandidate(
        title: String,
        parsed: id.sukiapps.hermes.util.ParsedTime,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = reminders.add(
                title = title.ifBlank { "Pengingat" },
                kind = "sekali",
                date = parsed.toDateString(),
                time = parsed.toTimeString(),
                source = "chat"
            )
            withContext(Dispatchers.Main) { onDone(id > 0, parsed.label) }
        }
    }

    fun dismissBrowseOffer() {
        _state.update { it.copy(browseOfferUrl = null) }
    }

    fun confirmBrowseOffer() {
        val url = _state.value.browseOfferUrl ?: return
        dismissBrowseOffer()
        viewModelScope.launch(Dispatchers.IO) {
            val text = webFetch.fetch(url).fold(
                onSuccess = { it.take(4000) },
                onFailure = { "Gagal mengambil halaman: ${it.message}" }
            )
            val cid = _state.value.convId
            if (cid > 0) repo.addMessage(cid, "assistant", "🌐 $url\n\n$text", null)
        }
    }

    private fun updateTokenEstimate() {
        val s = _state.value
        val all = s.messages.joinToString("\n") { it.content } + s.streamingText
        _state.update { it.copy(tokenEstimate = Markdown.estimateTokens(all)) }
    }
}
