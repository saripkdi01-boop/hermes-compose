package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.data.connectors.GitHubConnector
import id.sukiapps.hermes.data.connectors.ServerlessConnector
import id.sukiapps.hermes.data.connectors.TelegramConnector
import id.sukiapps.hermes.data.connectors.TermuxConnector
import id.sukiapps.hermes.data.agent.ActivityLogger
import id.sukiapps.hermes.data.connectors.UpinConnector
import id.sukiapps.hermes.data.connectors.VercelConnector
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.domain.AIProvider
import id.sukiapps.hermes.domain.ApprovalGate
import id.sukiapps.hermes.domain.PersonaPreset
import id.sukiapps.hermes.util.BackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class SettingsUiState(
    val model: String = "",
    val models: List<String> = emptyList(),
    val modelsLoading: Boolean = false,
    val modelsRefreshedAt: String = "",
    val temperature: Float = 1.0f,
    val topP: Float = 1.0f,
    val maxTokens: Int = 0,
    val persona: String = "",
    val presets: List<PersonaPreset> = emptyList(),
    val darkTheme: Boolean = true,
    val baseUrl: String = "",
    val busyMessage: String? = null,
    val snack: String? = null,
    val keyBroken: Boolean = false,
    // v9.1: token konektor (disimpan terenkripsi via KeyVault, bukan plaintext)
    val githubPat: String = "",
    val vercelToken: String = "",
    val vercelTeamId: String = "",
    val manusApiKey: String = "",
    val tgBotToken: String = "",
    val tgChatId: String = "",
    // v9.2: direktori project Serverless (prefs biasa, bukan secret)
    val serverlessDir: String = "",
    // v9.4: konektor Upin (URL prefs biasa, secret via KeyVault)
    val upinUrl: String = "",
    val upinSecret: String = "",
    val upinStatus: String? = null,
    // v7.5: tautan Dukung Hermes — Traktir Kopi (kosong = belum diatur)
    val supportUrl: String = "",
    val telegramCommunityUrl: String = "",
    val telegramDeveloperUrl: String = "",
    val websiteUrl: String = "",
    val discordUrl: String = ""
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appCtx: Context,
    private val prefs: AppPrefs,
    private val ai: AIProvider,
    private val backup: BackupManager,
    private val github: GitHubConnector,
    private val telegram: TelegramConnector,
    private val serverless: ServerlessConnector,
    private val upin: UpinConnector,
    private val vercel: VercelConnector,
    private val gate: PermissionGate,
    // v11 TIER 1 F2 — gate notifikasi sentral untuk eksekusi Termux.
    private val approvalGate: ApprovalGate,
    // v10: jejak aktivitas (tab ① Layar Agen) untuk ganti model.
    private val activity: ActivityLogger
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        _state.update {
            it.copy(
                model = prefs.model,
                models = prefs.cachedModels() ?: emptyList(),
                temperature = prefs.temperature,
                topP = prefs.topP,
                maxTokens = prefs.maxTokens,
                persona = prefs.persona,
                presets = prefs.personaPresets(),
                darkTheme = prefs.themeDark,
                baseUrl = prefs.baseUrl,
                keyBroken = KeyVault.broken,
                serverlessDir = prefs.serverlessDir,
                upinUrl = prefs.upinUrl,
                supportUrl = prefs.supportUrl,
                telegramCommunityUrl = prefs.telegramCommunityUrl,
                telegramDeveloperUrl = prefs.telegramDeveloperUrl,
                websiteUrl = prefs.websiteUrl,
                discordUrl = prefs.discordUrl
            )
        }
        // Token konektor via Keystore (IPC) — baca di IO.
        viewModelScope.launch(Dispatchers.IO) {
            val pat = KeyVault.getSecret(appCtx, "github_pat")
            val tgToken = KeyVault.getSecret(appCtx, "tg_bot_token")
            val chatId = KeyVault.getSecret(appCtx, "tg_chat_id")
            val upinSecret = KeyVault.getSecret(appCtx, UpinConnector.SECRET_KEY)
            val vercelToken = KeyVault.getSecret(appCtx, "vercel_token")
            val vercelTeamId = KeyVault.getSecret(appCtx, "vercel_team_id")
            val manusApiKey = KeyVault.getSecret(appCtx, "manus_api_key")
            _state.update {
                it.copy(
                    githubPat = pat,
                    tgBotToken = tgToken,
                    tgChatId = chatId,
                    upinSecret = upinSecret,
                    vercelToken = vercelToken,
                    vercelTeamId = vercelTeamId,
                    manusApiKey = manusApiKey
                )
            }
        }
    }

    fun consumeSnack() = _state.update { it.copy(snack = null) }

    fun note(msg: String) {
        _state.update { it.copy(snack = msg) }
    }

    fun refreshModels() {
        viewModelScope.launch {
            _state.update { it.copy(modelsLoading = true, busyMessage = "Mengambil daftar model…") }
            try {
                // v9.3: force=true — lewati cache 24 jam, tombol ini harus live.
                val ids = withContext(Dispatchers.IO) { ai.models(force = true) }
                val now = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                _state.update {
                    it.copy(
                        models = ids,
                        modelsLoading = false,
                        busyMessage = null,
                        modelsRefreshedAt = now,
                        snack = "Ditemukan ${ids.size} model."
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        modelsLoading = false,
                        busyMessage = null,
                        snack = (e.message ?: "Gagal mengambil model.").take(200)
                    )
                }
            }
        }
    }

    fun setModel(m: String) {
        prefs.model = m
        _state.update { it.copy(model = m) }
    }

    /**
     * v9.3: pilih model + validasi LIVE bahwa API key user bisa memakainya
     * (POST /chat/completions minimal). Model tetap tersimpan walau
     * validasi gagal — user diberi pesan error yang jelas, tanpa crash.
     */
    fun selectModel(m: String) {
        prefs.model = m
        _state.update { it.copy(model = m, busyMessage = "Memvalidasi model…") }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ai.validateModel(m) }
                _state.update {
                    it.copy(busyMessage = null, snack = "Model $m aktif ✓")
                }
                // v10: jejak aktivitas (best-effort).
                try {
                    activity.log(
                        title = Lang.tr("Model diganti"),
                        snippet = m,
                        icon = "model"
                    )
                } catch (e: Exception) {
                    // Abaikan.
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        busyMessage = null,
                        snack = (e.message ?: "Model gagal divalidasi.").take(200)
                    )
                }
            }
        }
    }

    fun setTemperature(v: Float) {
        val c = v.coerceIn(0f, 2f)
        prefs.temperature = c
        _state.update { it.copy(temperature = c) }
    }

    fun setTopP(v: Float) {
        val c = v.coerceIn(0f, 1f)
        prefs.topP = c
        _state.update { it.copy(topP = c) }
    }

    fun setMaxTokens(v: Int) {
        val c = v.coerceIn(0, 8192)
        prefs.maxTokens = c
        _state.update { it.copy(maxTokens = c) }
    }

    fun setPersona(text: String) {
        prefs.persona = text
        _state.update { it.copy(persona = text) }
    }

    fun applyPreset(p: PersonaPreset) = setPersona(p.t)

    fun addPreset(name: String, text: String) {
        val n = name.trim()
        val t = text.trim()
        if (n.isEmpty() || t.isEmpty()) {
            _state.update { it.copy(snack = "Nama dan isi preset wajib diisi.") }
            return
        }
        val list = prefs.personaPresets().toMutableList()
        list.removeAll { it.n == n }
        list.add(PersonaPreset(n, t))
        prefs.savePersonaPresets(list)
        _state.update { it.copy(presets = list, snack = "Preset \"$n\" disimpan.") }
    }

    fun deletePreset(p: PersonaPreset) {
        val list = prefs.personaPresets().filter { it.n != p.n }
        prefs.savePersonaPresets(list)
        _state.update { it.copy(presets = list) }
    }

    fun setDarkTheme(dark: Boolean) {
        prefs.themeDark = dark
        _state.update { it.copy(darkTheme = dark) }
    }

    fun setBaseUrl(url: String) {
        val u = url.trim().trimEnd('/')
        prefs.baseUrl = u.ifBlank { id.sukiapps.hermes.domain.Prefs.DEFAULT_BASE }
        _state.update { it.copy(baseUrl = prefs.baseUrl, snack = "Base URL disimpan.") }
    }

    fun resetBaseUrl() = setBaseUrl(id.sukiapps.hermes.domain.Prefs.DEFAULT_BASE)

    fun clearKey(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            KeyVault.clearKey(appCtx)
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun doBackup() {
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Membuat backup…") }
            val r = withContext(Dispatchers.IO) { backup.backup() }
            _state.update {
                it.copy(busyMessage = null, snack = r.message)
            }
        }
    }

    fun listBackups(): List<File> = backup.listBackups()

    /** Restore dari file ZIP; kembalikan true bila aplikasi harus di-restart. */
    fun doRestore(file: File, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Me-restore backup…") }
            val r = withContext(Dispatchers.IO) { backup.restore(file) }
            _state.update { it.copy(busyMessage = null, snack = r.message) }
            onDone(r.ok)
        }
    }

    // ---------- v9.1: Konektor (aksi manual) ----------

    /** Simpan token konektor terenkripsi via KeyVault (jangan plaintext). */
    fun saveConnectorTokens(pat: String, tgToken: String, chatId: String, vercelToken: String = _state.value.vercelToken, vercelTeamId: String = _state.value.vercelTeamId, manusApiKey: String = _state.value.manusApiKey) {
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching {
                KeyVault.putSecret(appCtx, "github_pat", pat.trim())
                KeyVault.putSecret(appCtx, "tg_bot_token", tgToken.trim())
                KeyVault.putSecret(appCtx, "tg_chat_id", chatId.trim())
                KeyVault.putSecret(appCtx, "vercel_token", vercelToken.trim())
                KeyVault.putSecret(appCtx, "vercel_team_id", vercelTeamId.trim())
                KeyVault.putSecret(appCtx, "manus_api_key", manusApiKey.trim())
            }
            _state.update {
                it.copy(
                    githubPat = pat.trim(),
                    tgBotToken = tgToken.trim(),
                    tgChatId = chatId.trim(),
                    vercelToken = vercelToken.trim(),
                    vercelTeamId = vercelTeamId.trim(),
                    manusApiKey = manusApiKey.trim(),
                    snack = if (r.isSuccess) "Token konektor tersimpan terenkripsi."
                    else "Gagal menyimpan: ${r.exceptionOrNull()?.message}".take(200)
                )
            }
        }
    }

    /** Tes GitHub: list repo milik user. */
    fun testGitHub() {
        val pat = _state.value.githubPat
        if (pat.isBlank()) {
            _state.update { it.copy(snack = "Isi & simpan PAT GitHub dulu.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Menghubungi GitHub…") }
            val r = github.listRepos(pat)
            _state.update {
                it.copy(
                    busyMessage = null,
                    snack = r.fold(
                        onSuccess = { repos ->
                            if (repos.isEmpty()) "PAT valid, tapi tidak ada repo."
                            else "Terhubung! ${repos.size} repo. Terbaru: ${repos.first()}."
                        },
                        onFailure = { (it.message ?: "Gagal.").take(200) }
                    )
                )
            }
        }
    }

    fun testVercel() {
        val token = _state.value.vercelToken
        if (token.isBlank()) { _state.update { it.copy(snack = "Isi & simpan token Vercel dulu.") }; return }
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Menghubungi Vercel…") }
            val r = vercel.readProjects(token, _state.value.vercelTeamId, 5)
            _state.update { it.copy(busyMessage = null, snack = r.fold(
                onSuccess = { "Terhubung Vercel. " + it.lineSequence().firstOrNull().orEmpty() },
                onFailure = { e -> (e.message ?: "Gagal.").take(200) })) }
        }
    }

    /** Tes Telegram: kirim pesan tes ke chat ID (lewat gate, MEDIUM). */
    fun testTelegram() {
        val token = _state.value.tgBotToken
        val chatId = _state.value.tgChatId
        if (token.isBlank() || chatId.isBlank()) {
            _state.update { it.copy(snack = "Isi & simpan bot token + chat ID dulu.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Mengirim pesan tes…") }
            val r = telegram.sendGated(gate, token, chatId, "Tes koneksi Hermes ✅ (v9.2)")
            _state.update {
                it.copy(
                    busyMessage = null,
                    snack = r.fold(
                        onSuccess = { "Pesan tes terkirim ke Telegram." },
                        onFailure = { (it.message ?: "Gagal.").take(200) }
                    )
                )
            }
        }
    }

    /**
     * Kirim perintah ke Termux — WAJIB lewat PermissionGate (HIGH: selalu
     * popup, tanpa opsi ingat). Ditolak → snackbar + tercatat di audit.
     */
    fun runTermux(path: String, args: List<String>, workdir: String, background: Boolean) {
        viewModelScope.launch {
            val intent = TermuxConnector.buildIntent(path, args, workdir, background)
            val raw = TermuxConnector.rawCommand(path, args, workdir, background)
            val ok = TermuxConnector.sendGated(appCtx, gate, approvalGate, intent, raw)
            _state.update {
                it.copy(
                    snack = if (ok) "Perintah dikirim ke Termux."
                    else "Aksi ditolak & dicatat di Riwayat Izin."
                )
            }
        }
    }

    // ---------- v9.2: Telegram Serverless (via Termux) ----------

    fun setServerlessDir(v: String) {
        prefs.serverlessDir = v
        _state.update { it.copy(serverlessDir = v) }
    }

    /**
     * Jalankan aksi Serverless — selalu lewat PermissionGate HIGH (popup,
     * tanpa opsi ingat). Token login dipegang Termux, tidak disimpan di app.
     */
    fun runServerless(action: ServerlessConnector.Action) {
        viewModelScope.launch {
            val dir = _state.value.serverlessDir.trim()
            val ok = serverless.runGated(appCtx, gate, dir, action)
            _state.update {
                it.copy(
                    snack = if (ok) "${action.label}: perintah dikirim ke Termux."
                    else "Aksi ditolak & dicatat di Riwayat Izin."
                )
            }
        }
    }

    // ---------- v9.4: Konektor Upin ----------

    /** Simpan URL (prefs biasa) + secret (terenkripsi via KeyVault). */
    fun saveUpinSettings(url: String, secret: String) {
        val u = url.trim().trimEnd('/')
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching {
                prefs.upinUrl = u
                KeyVault.putSecret(appCtx, UpinConnector.SECRET_KEY, secret.trim())
            }
            _state.update {
                it.copy(
                    upinUrl = u,
                    upinSecret = secret.trim(),
                    snack = if (r.isSuccess) "Pengaturan Upin tersimpan."
                    else "Gagal menyimpan: ${r.exceptionOrNull()?.message}".take(200)
                )
            }
        }
    }

    /**
     * Tes koneksi Upin — lewat PermissionGate (MEDIUM, boleh diingat).
     * Hasil ditampilkan di status grup, bukan snackbar.
     */
    fun testUpin() {
        viewModelScope.launch {
            val url = _state.value.upinUrl.ifBlank { UpinConnector.DEFAULT_URL }
            val granted = gate.request(
                "Upin",
                "Tes koneksi ke Upin ($url).",
                DangerLevel.MEDIUM
            )
            if (!granted) {
                _state.update {
                    it.copy(upinStatus = "Ditolak — dicatat di Riwayat Izin.")
                }
                return@launch
            }
            _state.update {
                it.copy(busyMessage = "Menghubungi Upin…", upinStatus = null)
            }
            val r = runCatching {
                withContext(Dispatchers.IO) { upin.testConnection() }
            }
            _state.update {
                it.copy(
                    busyMessage = null,
                    upinStatus = r.fold(
                        onSuccess = { "Terhubung ✓" },
                        onFailure = { (it.message ?: "Gagal.").take(200) }
                    )
                )
            }
        }
    }
}
