package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.connectors.TermuxConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Code87: Konektor ala Muse — kartu per layanan, status sederhana
 * Terhubung/Belum terhubung, tombol Hubungkan/Kelola/Tes/Putus.
 * Detail teknis token/path hanya di dalam Kelola lanjutan.
 * Token tetap Keystore (KeyVault), aksi tulis selalu izin popup.
 * Semua kartu fungsi nyata: GitHub/Telegram/Vercel/Manus via token,
 * Gmail via IMAP app-password, Playwright via backend bridge
 * (status jujur bila mati), Termux via Termux:API.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var openCard by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf("") }

    var ghPatEdit by remember(state.githubPat) { mutableStateOf(state.githubPat) }
    var tgTokenEdit by remember(state.tgBotToken) { mutableStateOf(state.tgBotToken) }
    var tgChatEdit by remember(state.tgChatId) { mutableStateOf(state.tgChatId) }
    var vercelTokenEdit by remember(state.vercelToken) { mutableStateOf(state.vercelToken) }
    var vercelTeamEdit by remember(state.vercelTeamId) { mutableStateOf(state.vercelTeamId) }
    var manusEdit by remember(state.manusApiKey) { mutableStateOf(state.manusApiKey) }
    var gmailUser by remember {
        mutableStateOf(KeyVault.getSecret(ctx, "gmail_user") ?: "")
    }
    var gmailPass by remember {
        mutableStateOf(KeyVault.getSecret(ctx, "gmail_app_password") ?: "")
    }
    var tmuxPath by remember { mutableStateOf("/data/data/com.termux/files/usr/bin/bash") }
    var tmuxArgs by remember { mutableStateOf("-lc \"echo halo dari Hermes\"") }
    var tmuxWorkdir by remember { mutableStateOf("/data/data/com.termux/files/home") }
    var tmuxBg by remember { mutableStateOf(false) }
    var tmuxInstalled by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(state.snack) {
        state.snack?.let { snack.showSnackbar(it); vm.consumeSnack() }
    }
    LaunchedEffect(statusMsg) {
        if (statusMsg.isNotBlank()) snack.showSnackbar(statusMsg)
    }

    fun saveAll() = vm.saveConnectorTokens(
        ghPatEdit, tgTokenEdit, tgChatEdit, vercelTokenEdit, vercelTeamEdit, manusEdit
    )

    SettingsScaffold(
        title = Lang.tr("Konektor"), onBack = onBack, showTitle = false,
        snackbarHostState = snack
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                // Code89 item 21: header center rapat pola Kabar/Ide.
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(id.sukiapps.hermes.domain.Language.t("Konektor","Connectors","कनेक्टर"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(Lang.tr("Hubungkan layananmu. Token terenkripsi di ") +
                        "Keystore, aksi tulis selalu izin popup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }

                ConnectorCard(
                    icon = Icons.Rounded.Code, name = "GitHub",
                    desc = "Repo, issue, pull request dari chat",
                    connected = state.githubPat.isNotBlank(),
                    open = openCard == "github",
                    onToggle = { openCard = if (openCard == "github") null else "github" },
                    onTest = { vm.testGitHub() },
                    onDisconnect = { ghPatEdit = ""; saveAll() }
                ) {
                    SecretField(ghPatEdit, { ghPatEdit = it },
                        "GitHub PAT (scope repo + workflow)")
                    SaveButton { saveAll() }
                }

                ConnectorCard(
                    icon = Icons.Rounded.Send, name = "Telegram",
                    desc = "Kirim pesan lewat bot Telegram-mu",
                    connected = state.tgBotToken.isNotBlank(),
                    open = openCard == "telegram",
                    onToggle = { openCard = if (openCard == "telegram") null else "telegram" },
                    onTest = { vm.testTelegram() },
                    onDisconnect = { tgTokenEdit = ""; tgChatEdit = ""; saveAll() }
                ) {
                    SecretField(tgTokenEdit, { tgTokenEdit = it }, "Token bot Telegram")
                    PlainField(tgChatEdit, { tgChatEdit = it }, "Chat ID Telegram")
                    SaveButton { saveAll() }
                }

                ConnectorCard(
                    icon = Icons.Rounded.Email, name = "Gmail",
                    desc = "Baca email via IMAP (app password Google)",
                    connected = gmailUser.isNotBlank() && gmailPass.isNotBlank(),
                    open = openCard == "gmail",
                    onToggle = { openCard = if (openCard == "gmail") null else "gmail" },
                    onTest = {
                        scope.launch {
                            statusMsg = "Menguji Gmail…"
                            statusMsg = testGmailImap(gmailUser, gmailPass)
                        }
                    },
                    onDisconnect = {
                        gmailUser = ""; gmailPass = ""
                        KeyVault.putSecret(ctx, "gmail_user", "")
                        KeyVault.putSecret(ctx, "gmail_app_password", "")
                        statusMsg = "Gmail diputus."
                    }
                ) {
                    PlainField(gmailUser, { gmailUser = it }, "Alamat Gmail")
                    SecretField(gmailPass, { gmailPass = it },
                        "App password Google (bukan kata sandi utama)")
                    SaveButton {
                        KeyVault.putSecret(ctx, "gmail_user", gmailUser.trim())
                        KeyVault.putSecret(ctx, "gmail_app_password", gmailPass.trim())
                        statusMsg = "Gmail tersimpan di Keystore."
                    }
                }

                ConnectorCard(
                    icon = Icons.Rounded.RocketLaunch, name = "Vercel",
                    desc = "Deployment dan proyek web",
                    connected = state.vercelToken.isNotBlank(),
                    open = openCard == "vercel",
                    onToggle = { openCard = if (openCard == "vercel") null else "vercel" },
                    onTest = { vm.testVercel() },
                    onDisconnect = { vercelTokenEdit = ""; vercelTeamEdit = ""; saveAll() }
                ) {
                    SecretField(vercelTokenEdit, { vercelTokenEdit = it }, "Token Vercel")
                    PlainField(vercelTeamEdit, { vercelTeamEdit = it },
                        "Team ID Vercel (opsional)")
                    SaveButton { saveAll() }
                }

                ConnectorCard(
                    icon = Icons.Rounded.Psychology, name = "Manus",
                    desc = "Agent task Manus (makan kredit)",
                    connected = state.manusApiKey.isNotBlank(),
                    open = openCard == "manus",
                    onToggle = { openCard = if (openCard == "manus") null else "manus" },
                    onTest = {
                        statusMsg = if (state.manusApiKey.isBlank())
                            "Manus belum terhubung: isi API key di Kelola."
                        else "API key Manus tersimpan. Tes nyata terjadi saat " +
                            "tugas Manus dijalankan dari chat (makan kredit)."
                    },
                    onDisconnect = { manusEdit = ""; saveAll() }
                ) {
                    SecretField(manusEdit, { manusEdit = it }, "API key Manus")
                    SaveButton { saveAll() }
                }

                if (id.sukiapps.hermes.domain.Edition.isDeveloper) ConnectorCard(
                    icon = Icons.Rounded.Web, name = "Playwright",
                    desc = "Browser otomatis via backend bridge",
                    connected = false,
                    statusOverride = "Backend eksternal — tes untuk cek hidup/mati",
                    open = openCard == "playwright",
                    onToggle = {
                        openCard = if (openCard == "playwright") null else "playwright"
                    },
                    onTest = {
                        scope.launch {
                            statusMsg = "Menguji backend Playwright…"
                            statusMsg = testPlaywrightBackend(ctx)
                        }
                    },
                    onDisconnect = null
                ) {
                    Text(
                        "Playwright tidak tertanam di Android. Ia jalan di " +
                            "backend bridge (default http://127.0.0.1:8766). " +
                            "Bila mati, status jujur mati — browser native " +
                            "Hermes (web_fetch/search/extract) tetap jalan " +
                            "tanpa Termux hidup terus.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (id.sukiapps.hermes.domain.Edition.isDeveloper) ConnectorCard(
                    icon = Icons.Rounded.Terminal, name = "Termux",
                    desc = "Perintah lokal di HP lewat Termux:API",
                    connected = tmuxInstalled == true,
                    statusOverride = when (tmuxInstalled) {
                        true -> "Terhubung — Termux:API terdeteksi"
                        false -> "Belum terhubung — Termux:API tidak terinstal"
                        null -> "Belum dicek — ketuk Tes"
                    },
                    open = openCard == "termux",
                    onToggle = { openCard = if (openCard == "termux") null else "termux" },
                    onTest = { tmuxInstalled = TermuxConnector.isApiInstalled(ctx) },
                    onDisconnect = null
                ) {
                    PlainField(tmuxPath, { tmuxPath = it }, "Path perintah")
                    PlainField(tmuxArgs, { tmuxArgs = it }, "Argumen (pisah spasi)")
                    PlainField(tmuxWorkdir, { tmuxWorkdir = it }, "Workdir")
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(checked = tmuxBg, onCheckedChange = { tmuxBg = it })
                        Spacer(Modifier.width(8.dp))
                        Text(Lang.tr("Jalan di background"))
                    }
                    Button(
                        onClick = {
                            val args = tmuxArgs.split(Regex("\\s+"))
                                .filter { it.isNotEmpty() }
                            vm.runTermux(tmuxPath.trim(), args, tmuxWorkdir.trim(), tmuxBg)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(Lang.tr("Jalankan di Termux…")) }
                    Text(
                        "Setiap eksekusi selalu minta izin popup (tidak bisa " +
                            "diingat) & tercatat di Riwayat Izin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectorCard(
    icon: ImageVector,
    name: String,
    desc: String,
    connected: Boolean,
    statusOverride: String? = null,
    open: Boolean,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onDisconnect: (() -> Unit)?,
    manageContent: @Composable () -> Unit
) {
    // Code89 item 21: kartu premium compact, ikon tile, status pill.
    SettingsCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.14f),
                    modifier = Modifier.width(40.dp).height(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = name,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(21.dp).height(21.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text(desc, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                    color = if (connected)
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        if (connected) "● Terhubung" else "○ Belum",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (connected)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            if (statusOverride != null) {
                Spacer(Modifier.height(6.dp))
                Text(statusOverride,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onToggle, modifier = Modifier.weight(1f).height(38.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)) {
                    Text(when {
                        open -> "Tutup"
                        connected -> "Kelola"
                        else -> "Hubungkan"
                    })
                }
                OutlinedButton(onClick = onTest, modifier = Modifier.weight(1f).height(38.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)) {
                    Text(Lang.tr("Tes"))
                }
                if (connected && onDisconnect != null) {
                    TextButton(onClick = onDisconnect) {
                        Text(Lang.tr("Putus"),
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (open) {
                Spacer(Modifier.height(12.dp))
                manageContent()
            }
        }
    }
}

@Composable
private fun SecretField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SaveButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(Lang.tr("Simpan"))
    }
}

/** Tes Gmail nyata: login IMAP SSL imap.gmail.com:993, lalu logout. */
private suspend fun testGmailImap(user: String, pass: String): String =
    withContext(Dispatchers.IO) {
        if (user.isBlank() || pass.isBlank()) {
            return@withContext "Gmail belum terhubung: isi alamat + app password di Kelola."
        }
        runCatching {
            val socket = javax.net.ssl.SSLSocketFactory.getDefault()
                .createSocket() as javax.net.ssl.SSLSocket
            socket.soTimeout = 15_000
            socket.connect(java.net.InetSocketAddress("imap.gmail.com", 993), 10_000)
            socket.use { s ->
                val reader = s.getInputStream().bufferedReader()
                val writer = s.getOutputStream().bufferedWriter()
                reader.readLine() // greeting
                val safeUser = user.replace("\"", "")
                val safePass = pass.replace("\"", "").replace(" ", "")
                writer.write("a1 LOGIN \"$safeUser\" \"$safePass\"\r\n")
                writer.flush()
                var line = reader.readLine().orEmpty()
                while (line.startsWith("*")) line = reader.readLine().orEmpty()
                writer.write("a2 LOGOUT\r\n"); writer.flush()
                if (line.contains(" OK")) "Gmail terhubung ✓ (IMAP login berhasil)"
                else "Gmail ditolak server: ${line.take(120)}. " +
                    "Pastikan app password Google, bukan kata sandi utama."
            }
        }.getOrElse { "Gmail gagal: ${it.message?.take(120)}" }
    }

/** Tes Playwright nyata: GET backend bridge, jujur bila mati. */
private suspend fun testPlaywrightBackend(
    ctx: android.content.Context
): String = withContext(Dispatchers.IO) {
    val backend = ctx.getSharedPreferences("hermes_runtime", android.content.Context.MODE_PRIVATE)
        .getString("browser_backend_url", "")?.trim().orEmpty()
        .ifBlank { "http://127.0.0.1:8766" }
    runCatching {
        val conn = java.net.URL(backend).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 3_000
        conn.readTimeout = 3_000
        val code = conn.responseCode
        conn.disconnect()
        "Backend Playwright hidup di $backend (HTTP $code) ✓"
    }.getOrElse {
        "Backend Playwright mati/tidak terjangkau di $backend. " +
            "Browser native Hermes tetap bisa dipakai."
    }
}
