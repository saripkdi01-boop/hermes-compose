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
    // Code86: antrean/sela durable multi-job (status terlihat).
    val promptJobs: List<id.sukiapps.hermes.domain.runtime.PromptJob> = emptyList(),
    // Kompatibilitas tampilan lama: turunan job pertama, bukan sumber data.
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
    private val webFetch: id.sukiapps.hermes.data.connectors.WebFetchConnector,
    private val artifactRepo: id.sukiapps.hermes.data.local.ArtifactRepository,
    private val ideaRepo: id.sukiapps.hermes.data.local.IdeaRepository,
    private val hermesRuntime: id.sukiapps.hermes.data.runtime.HermesRuntime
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
        // Code87: selesai selalu muncul, pengguna bisa di aplikasi lain.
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
        // Code87: gagal/hambatan selalu muncul di notification bar.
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
    // Code86 prompt queue durable.
    private val promptQueueStore by lazy {
        id.sukiapps.hermes.domain.runtime.PromptQueueStore(
            java.io.File(appCtx.filesDir, "hermes-runtime/prompt-queue.json")
        )
    }
    private val promptJobsLock = Any()
    private var promptJobs: List<id.sukiapps.hermes.domain.runtime.PromptJob> = emptyList()
    private var activePromptJobId: String? = null
    private var nextPromptSeq = 1L
    private fun refreshPromptJobsState() {
        val convId = _state.value.convId
        val visible = id.sukiapps.hermes.domain.runtime.PromptQueueCore
            .ordered(promptJobs.filter { it.convId == convId })
        _state.update {
            it.copy(
                promptJobs = visible,
                steerPendingText = visible.firstOrNull { j ->
                    j.status == id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING
                }?.text,
                queuedText = visible.firstOrNull { j ->
                    j.status == id.sukiapps.hermes.domain.runtime.PromptJobStatus.QUEUED
                }?.text
            )
        }
    }
    private fun persistPromptJobs() {
        synchronized(promptJobsLock) {
            promptJobs = promptJobs.filter { !it.terminal }
                .takeLast(id.sukiapps.hermes.domain.runtime.PromptQueueCore.MAX_JOBS)
            runCatching { promptQueueStore.save(promptJobs) }
        }
        refreshPromptJobsState()
    }
    private fun loadPromptJobs() {
        synchronized(promptJobsLock) {
            promptJobs = runCatching { promptQueueStore.load() }.getOrDefault(emptyList())
            nextPromptSeq = (promptJobs.maxOfOrNull { it.seq } ?: 0L) + 1L
        }
        persistPromptJobs()
    }
    private fun updatePromptJob(
        jobId: String,
        transform: (id.sukiapps.hermes.domain.runtime.PromptJob) ->
            id.sukiapps.hermes.domain.runtime.PromptJob
    ) {
        synchronized(promptJobsLock) {
            promptJobs = promptJobs.map { if (it.id == jobId) transform(it) else it }
        }
        persistPromptJobs()
    }
    private fun enqueuePrompt(
        text: String,
        kind: id.sukiapps.hermes.domain.runtime.PromptJobKind =
            id.sukiapps.hermes.domain.runtime.PromptQueueCore.classify(text)
    ): id.sukiapps.hermes.domain.runtime.PromptJob? {
        val error = id.sukiapps.hermes.domain.runtime.PromptQueueCore.validate(text)
        if (error != null) {
            _state.update { it.copy(error = error) }
            return null
        }
        val convId = _state.value.convId
        synchronized(promptJobsLock) {
            val active = promptJobs.count { !it.terminal }
            if (active >= id.sukiapps.hermes.domain.runtime.PromptQueueCore.MAX_JOBS) {
                _state.update { it.copy(error = "Antrean penuh (50 job). Batalkan job lama dulu.") }
                return null
            }
            val seq = nextPromptSeq++
            val job = id.sukiapps.hermes.domain.runtime.PromptJob(
                id = java.util.UUID.randomUUID().toString(),
                convId = convId,
                text = text.trim(),
                kind = kind,
                priority = id.sukiapps.hermes.domain.runtime.PromptQueueCore.priorityFor(kind),
                seq = seq,
                status = id.sukiapps.hermes.domain.runtime.PromptQueueCore.statusFor(kind),
                checkpoint = if (kind ==
                    id.sukiapps.hermes.domain.runtime.PromptJobKind.CORRECTION
                ) "Menunggu checkpoint aman setelah tugas aktif selesai." else ""
            )
            // Anti-dobel tap/retry persis sama dalam antrean aktif.
            promptJobs.firstOrNull {
                !it.terminal && it.convId == convId && it.text == job.text &&
                    it.kind == job.kind
            }?.let { return it }
            promptJobs = promptJobs + job
            persistPromptJobs()
            return job
        }
    }
    fun cancelPromptJob(jobId: String) {
        if (jobId == activePromptJobId) { stopStream(); return }
        updatePromptJob(jobId) {
            it.copy(status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.CANCELLED)
        }
    }
    fun prioritizePromptJob(jobId: String) {
        updatePromptJob(jobId) {
            it.copy(
                kind = id.sukiapps.hermes.domain.runtime.PromptJobKind.PRIORITY,
                priority = 60,
                status = if (it.status ==
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.PAUSED
                ) id.sukiapps.hermes.domain.runtime.PromptJobStatus.QUEUED else it.status
            )
        }
    }
    fun checkpointPromptJob(jobId: String) {
        updatePromptJob(jobId) {
            it.copy(
                kind = id.sukiapps.hermes.domain.runtime.PromptJobKind.CORRECTION,
                priority = 80,
                status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING,
                checkpoint = "Menunggu checkpoint aman setelah tugas aktif selesai."
            )
        }
        dispatchNextPromptJob()
    }
    fun movePromptJob(jobId: String, delta: Int) {
        synchronized(promptJobsLock) {
            val convId = _state.value.convId
            val ordered = id.sukiapps.hermes.domain.runtime.PromptQueueCore
                .ordered(promptJobs.filter {
                    it.convId == convId && it.id != activePromptJobId &&
                        it.status != id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING
                }).toMutableList()
            val idx = ordered.indexOfFirst { it.id == jobId }
            val target = idx + delta
            if (idx < 0 || target !in ordered.indices) return
            val a = ordered[idx]; val b = ordered[target]
            // Tukar seq + samakan prioritas agar urutan pilihan user menang.
            val priority = maxOf(a.priority, b.priority)
            promptJobs = promptJobs.map {
                when (it.id) {
                    a.id -> it.copy(seq = b.seq, priority = priority)
                    b.id -> it.copy(seq = a.seq, priority = priority)
                    else -> it
                }
            }
        }
        persistPromptJobs()
    }
    fun resumePromptJob(jobId: String) {
        updatePromptJob(jobId) {
            if (it.status == id.sukiapps.hermes.domain.runtime.PromptJobStatus.PAUSED) {
                it.copy(status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.QUEUED)
            } else it
        }
        dispatchNextPromptJob()
    }
    fun dispatchNextPromptJob() {
        if (_state.value.isStreaming || streamJob?.isActive == true) return
        val convId = _state.value.convId
        if (convId <= 0) return
        val next = id.sukiapps.hermes.domain.runtime.PromptQueueCore
            .nextRunnable(promptJobs, convId) ?: return
        if (next.status ==
            id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING
        ) {
            val corrections = id.sukiapps.hermes.domain.runtime.PromptQueueCore
                .ordered(promptJobs.filter {
                    it.convId == convId && it.status ==
                        id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING
                })
            val evidence = _state.value.toolEvents
                .filter { it.name != "synthesis" }.map { it.name to it.ok }
            val merged = id.sukiapps.hermes.domain.runtime.SteeringCore.mergePrompt(
                lastPrompt.ifBlank { "Tugas sebelumnya" },
                corrections.joinToString("\n") { it.text },
                evidence
            )
            val running = next.copy(
                status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING,
                attempts = next.attempts + 1,
                checkpoint = "Koreksi diterapkan di checkpoint aman."
            )
            synchronized(promptJobsLock) {
                promptJobs = promptJobs.mapNotNull {
                    when {
                        it.id == next.id -> running
                        corrections.any { c -> c.id == it.id } -> null
                        else -> it
                    }
                }
            }
            activePromptJobId = next.id
            persistPromptJobs()
            viewModelScope.launch {
                corrections.forEach {
                    repo.addMessage(convId, "user", "[Sela] ${it.text}", null)
                }
                streamReply(convId, merged, emptyList())
            }
            return
        }
        val running = next.copy(
            status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING,
            attempts = next.attempts + 1
        )
        synchronized(promptJobsLock) {
            promptJobs = promptJobs.map { if (it.id == next.id) running else it }
        }
        activePromptJobId = next.id
        persistPromptJobs()
        viewModelScope.launch {
            // Job pulih yang sudah pernah jalan: prompt sudah ada di DB,
            // lanjut stream tanpa menambah pesan user dobel.
            if (next.attempts > 0) streamReply(convId, next.text, emptyList())
            else sendInternal(next.text, emptyList())
        }
    }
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
        loadPromptJobs()
        openConversation(prefs.currentConvId)
        refreshPromptJobsState()
        // Izin diputuskan -> status kapsul maju dari "Menunggu izin"
        // ke menjalankan, tidak membeku (bug screenshot 09.02).
        viewModelScope.launch {
            var hadPending = false
            gate.pending.collect { req ->
                if (req != null) {
                    hadPending = true
                    activePromptJobId?.let { jobId ->
                        updatePromptJob(jobId) {
                            it.copy(status = id.sukiapps.hermes.domain.runtime
                                .PromptJobStatus.WAITING_APPROVAL)
                        }
                    }
                    markRunActivity(_state.value.convId)
                } else if (hadPending) {
                    hadPending = false
                    activePromptJobId?.let { jobId ->
                        updatePromptJob(jobId) {
                            if (it.status == id.sukiapps.hermes.domain.runtime
                                    .PromptJobStatus.WAITING_APPROVAL
                            ) it.copy(status = id.sukiapps.hermes.domain.runtime
                                .PromptJobStatus.RUNNING) else it
                        }
                    }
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
            refreshPromptJobsState()
            return
        }
        prefs.currentConvId = convId
        refreshPromptJobsState()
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
            // Code89: lampiran chat langsung terindeks Artefak/Media.
            artifactRepo.indexChatFile(appCtx, uri, info.name, info.mime)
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
        // Code89: ide dari composer sinkron ke daftar Ide (backend sama).
        val ideaText = listOf("ide:", "catat ide:", "simpan ide:",
            "tambah ide:", "catat ide ", "simpan ide ")
            .firstOrNull { prompt.lowercase().startsWith(it) }
            ?.let { prompt.substring(it.length).trim() }
        if (!ideaText.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val title = ideaText.lineSequence().first()
                    .take(120)
                ideaRepo.addIdea(title, ideaText, source = "chat")
            }
        }
        dismissStaleNotice()
        // Code89 item 26: Python inline composer sebagai motor.
        // "/py <kode>" atau "python: <kode>" -> CPython tertanam
        // sesi persisten, gateway berizin (PermissionGate), output
        // nyata ke chat, riwayat tahan restart, output besar jadi
        // artefak+ringkasan (HermesRuntime). Bahasa lain tetap lewat
        // tool gateway yang sama: JS/SQL/Rust antrean/Go layanan.
        val pyCode = when {
            prompt.startsWith("/py ") -> prompt.removePrefix("/py ").trim()
            prompt.lowercase().startsWith("python:") ->
                prompt.substring(7).trim()
            else -> null
        }
        if (!pyCode.isNullOrBlank()) {
            viewModelScope.launch {
                val level = when (id.sukiapps.hermes.domain.runtime
                    .PythonRisk.level(pyCode)) {
                    "HIGH" -> id.sukiapps.hermes.data.audit.DangerLevel.HIGH
                    "MEDIUM" -> id.sukiapps.hermes.data.audit.DangerLevel.MEDIUM
                    else -> id.sukiapps.hermes.data.audit.DangerLevel.LOW
                }
                val ok = gate.request("Python inline composer",
                    "Jalankan Python tertanam (sesi persisten):\n" +
                        pyCode.take(4000), level)
                val convId = _state.value.convId
                val result = if (!ok)
                    "Ditolak: Python inline tidak dijalankan."
                else {
                    val parts = pyCode.split("<<<", limit = 2)
                    val (out, success) = hermesRuntime.pythonRun(
                        parts[0].trim(), maxSeconds = 30, session = true,
                        stdinText = parts.getOrNull(1)?.trim().orEmpty())
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val f = java.io.File(appCtx.filesDir,
                                "hermes-runtime/python-inline-history.jsonl")
                            f.parentFile?.mkdirs()
                            f.appendText(org.json.JSONObject()
                                .put("at", System.currentTimeMillis())
                                .put("code", pyCode.take(4000))
                                .put("ok", success)
                                .put("output", out.take(4000))
                                .toString() + "\n")
                        }
                        artifactRepo.scanUnindexed(appCtx)
                    }
                    "🐍 Python inline ${if (success) "✓" else "✗"}\n$out"
                }
                _state.update { it.copy(messages = it.messages +
                    UiMessage(id = -System.currentTimeMillis(),
                        timestamp = System.currentTimeMillis(),
                        role = "assistant", content = result)) }
                if (convId > 0) repo.addMessage(convId, "assistant", result, null)
            }
            return
        }
        if (_state.value.isStreaming) {
            // Code86: filter otomatis. STOP eksplisit menghentikan tugas;
            // koreksi menunggu checkpoint; sisanya antre multi-job durable.
            val kind = id.sukiapps.hermes.domain.runtime.PromptQueueCore.classify(prompt)
            if (kind == id.sukiapps.hermes.domain.runtime.PromptJobKind.STOP) {
                stopStream()
                _state.update {
                    it.copy(error = "Tugas dihentikan. Antrean tetap tersimpan dan tidak jalan otomatis.")
                }
                return
            }
            enqueuePrompt(prompt, kind)
            // Code87: ack sela instan langsung di chat, proses berat
            // tetap jalan dan bisa disela berulang.
            val ack = id.sukiapps.hermes.domain.runtime.PromptQueueCore
                .steerAck(kind, _state.value.promptJobs.count { !it.terminal })
            _state.update {
                it.copy(messages = it.messages + UiMessage(
                    id = -System.currentTimeMillis(),
                    timestamp = System.currentTimeMillis(),
                    role = "assistant", content = ack
                ))
            }
            val ackConv = _state.value.convId
            if (ackConv > 0) viewModelScope.launch {
                repo.addMessage(ackConv, "assistant", ack, null)
            }
            if (attachments.isNotEmpty()) {
                _state.update {
                    it.copy(error = "Teks masuk antrean; lampiran belum ikut antre dan tetap di composer.")
                }
            }
            return
        }
        // FIFO adil: bila antrean lama menunggu, prompt baru tidak menyalip.
        if (promptJobs.any {
                it.convId == _state.value.convId && it.status in setOf(
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.QUEUED,
                    id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING
                )
            } && attachments.isEmpty()
        ) {
            enqueuePrompt(prompt)
            dispatchNextPromptJob()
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
        // Code87: pekerjaan berat tidak diam; progres live di chat.
        if (id.sukiapps.hermes.domain.runtime.PromptQueueCore
                .workload(prompt) ==
            id.sukiapps.hermes.domain.runtime.Workload.HEAVY
        ) {
            val ack = id.sukiapps.hermes.domain.runtime.PromptQueueCore
                .heavyStartAck(prompt)
            _state.update {
                it.copy(messages = it.messages + UiMessage(
                    id = -System.currentTimeMillis(),
                    timestamp = System.currentTimeMillis(),
                    role = "assistant", content = ack
                ))
            }
        }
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
        activePromptJobId?.let { jobId ->
            updatePromptJob(jobId) {
                if (it.terminal) it else it.copy(
                    status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.CANCELLED,
                    checkpoint = "Dihentikan eksplisit oleh user."
                )
            }
        }
        activePromptJobId = null
        if (_state.value.isStreaming) {
            _state.update { it.copy(isStreaming = false) }
        }
        refreshPromptJobsState()
    }

    /** Kompatibilitas: sela = checkpoint aman, bukan bunuh proses. */
    fun steerInterrupt() {
        _state.value.promptJobs.firstOrNull {
            it.status != id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING
        }?.let { checkpointPromptJob(it.id) }
    }
    fun steerQueue() {
        _state.value.promptJobs.firstOrNull {
            it.status == id.sukiapps.hermes.domain.runtime.PromptJobStatus.STEERING
        }?.let { job ->
            updatePromptJob(job.id) {
                it.copy(
                    kind = id.sukiapps.hermes.domain.runtime.PromptJobKind.NORMAL,
                    priority = 0,
                    status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.QUEUED,
                    checkpoint = ""
                )
            }
        }
    }
    fun steerCancelTask() {
        val convId = _state.value.convId
        synchronized(promptJobsLock) {
            promptJobs = promptJobs.map {
                if (it.convId == convId && !it.terminal) it.copy(
                    status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.CANCELLED
                ) else it
            }
        }
        persistPromptJobs()
        stopStream()
    }
    fun steerDismiss() { /* Antrean durable tidak hilang karena dialog ditutup. */ }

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
            // Code89 item 31: UI hanya chip lampiran; isi file dibaca
            // agen di belakang (promptWithReply ke model), tidak
            // diekstrak jadi teks panjang di chat/tersimpan.
            repo.addMessage(
                convId, "user",
                prompt.ifBlank { "Lampiran" }, attSummary,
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
            activePromptJobId?.let { jobId ->
                updatePromptJob(jobId) {
                    it.copy(status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.PAUSED,
                        checkpoint = "Model belum dipilih.")
                }
            }
            activePromptJobId = null
            return
        }
        if (activePromptJobId == null) {
            val seq = synchronized(promptJobsLock) { nextPromptSeq++ }
            val job = id.sukiapps.hermes.domain.runtime.PromptJob(
                id = java.util.UUID.randomUUID().toString(),
                convId = convId, text = prompt, seq = seq,
                status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING,
                attempts = 1
            )
            synchronized(promptJobsLock) { promptJobs = promptJobs + job }
            activePromptJobId = job.id
            persistPromptJobs()
        } else {
            updatePromptJob(activePromptJobId!!) {
                it.copy(convId = convId,
                    status = id.sukiapps.hermes.domain.runtime.PromptJobStatus.RUNNING)
            }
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
        val capsBlock = id.sukiapps.hermes.domain.AppCapabilities.promptBlock(id.sukiapps.hermes.domain.VersionRegistry.read(appCtx).display)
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
        var completedNormally = false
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
                completedNormally = generation.isCurrent(myGeneration)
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
                        val finishedJobId = activePromptJobId
                        val failed = _state.value.error != null
                        if (finishedJobId != null) {
                            updatePromptJob(finishedJobId) {
                                when {
                                    it.terminal -> it
                                    !completedNormally -> it.copy(
                                        status = id.sukiapps.hermes.domain.runtime
                                            .PromptJobStatus.CANCELLED,
                                        checkpoint = "Dibatalkan sebelum checkpoint selesai."
                                    )
                                    failed -> it.copy(
                                        status = id.sukiapps.hermes.domain.runtime
                                            .PromptJobStatus.FAILED,
                                        checkpoint = _state.value.error.orEmpty()
                                    )
                                    else -> it.copy(
                                        status = id.sukiapps.hermes.domain.runtime
                                            .PromptJobStatus.COMPLETED,
                                        checkpoint = "Selesai di checkpoint aman."
                                    )
                                }
                            }
                        }
                        if (activePromptJobId == finishedJobId) activePromptJobId = null
                        streamJob = null
                        _state.update {
                            it.copy(isStreaming = false, streamingText = "")
                        }
                        refreshPromptJobsState()
                        updateTokenEstimate()
                        // Hanya selesai normal yang memajukan antrean.
                        // Stop/cancel tidak menyalakan job berikutnya diam-diam.
                        if (completedNormally && generation.isCurrent(myGeneration)) {
                            dispatchNextPromptJob()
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
