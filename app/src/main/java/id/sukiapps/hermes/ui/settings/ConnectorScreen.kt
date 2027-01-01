package id.sukiapps.hermes.ui.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.connectors.ServerlessConnector
import id.sukiapps.hermes.data.connectors.TermuxConnector
import id.sukiapps.hermes.data.connectors.UpinConnector

/**
 * Sub-layar "Konektor" — token GitHub/Telegram, Termux, Telegram Serverless,
 * dan Konektor Upin. Semua aksi manual (ditekan oleh user), token tersimpan
 * terenkripsi di Keystore.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }

    var ghPatEdit by remember(state.githubPat, state.tgBotToken, state.tgChatId) {
        mutableStateOf(state.githubPat)
    }
    var tgTokenEdit by remember(state.githubPat, state.tgBotToken, state.tgChatId) {
        mutableStateOf(state.tgBotToken)
    }
    var tgChatEdit by remember(state.githubPat, state.tgBotToken, state.tgChatId) {
        mutableStateOf(state.tgChatId)
    }
    var vercelTokenEdit by remember(state.vercelToken, state.vercelTeamId) { mutableStateOf(state.vercelToken) }
    var vercelTeamEdit by remember(state.vercelToken, state.vercelTeamId) { mutableStateOf(state.vercelTeamId) }
    var manusEdit by remember(state.manusApiKey) { mutableStateOf(state.manusApiKey) }
    var tmuxPath by remember { mutableStateOf("/data/data/com.termux/files/usr/bin/bash") }
    var tmuxArgs by remember { mutableStateOf("-lc \"echo halo dari Hermes\"") }
    var tmuxWorkdir by remember { mutableStateOf("/data/data/com.termux/files/home") }
    var tmuxBg by remember { mutableStateOf(false) }
    var tmuxInstalled by remember { mutableStateOf<Boolean?>(null) }
    var upinUrlEdit by remember(state.upinUrl, state.upinSecret) {
        mutableStateOf(state.upinUrl)
    }
    var upinSecretEdit by remember(state.upinUrl, state.upinSecret) {
        mutableStateOf(state.upinSecret)
    }

    LaunchedEffect(state.snack) {
        state.snack?.let {
            snack.showSnackbar(it)
            vm.consumeSnack()
        }
    }

    SettingsScaffold(
        title = "Konektor",
        onBack = onBack,
        showTitle = false,
        snackbarHostState = snack
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                id.sukiapps.hermes.ui.theme.HermesStoryReveal(0) {
                    id.sukiapps.hermes.ui.theme.HermesEditorialHero(
                        eyebrow = "Hermes Agent by SukiApps",
                        title = "Konektor",
                        subtitle = "Satu komando, semua beres. Token terenkripsi di KeyVault, aksi tulis selalu izin Kapten."
                    )
                }
                // ---- Konektor ----
                SectionLabel("Konektor")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Baca GitHub/Vercel bisa dari chat; write selalu dialog izin. " +
                                "tidak pernah berjalan otomatis. Token tersimpan " +
                                "terenkripsi di Keystore.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = ghPatEdit,
                            onValueChange = { ghPatEdit = it },
                            label = { Text("GitHub PAT (scope repo + workflow)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tgTokenEdit,
                            onValueChange = { tgTokenEdit = it },
                            label = { Text("Token bot Telegram") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tgChatEdit,
                            onValueChange = { tgChatEdit = it },
                            label = { Text("Chat ID Telegram") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vercelTokenEdit, onValueChange = { vercelTokenEdit = it },
                            label = { Text("Token Vercel") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vercelTeamEdit, onValueChange = { vercelTeamEdit = it },
                            label = { Text("Team ID Vercel (opsional)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value=manusEdit,onValueChange={manusEdit=it},label={Text("API key Manus (agent task, makan kredit)")},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                vm.saveConnectorTokens(
                                    ghPatEdit, tgTokenEdit, tgChatEdit, vercelTokenEdit, vercelTeamEdit, manusEdit
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Simpan token") }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { vm.testGitHub() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Tes GitHub") }
                            OutlinedButton(
                                onClick = { vm.testTelegram() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Tes Telegram") }
                            OutlinedButton(
                                onClick = { vm.testVercel() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Tes Vercel") }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Termux",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            tmuxInstalled?.let {
                                if (it) "Termux:API terdeteksi ✅"
                                else "Termux:API tidak terinstal."
                            } ?: "Status Termux:API belum dicek.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = {
                                tmuxInstalled = TermuxConnector.isApiInstalled(ctx)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Cek Termux:API") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tmuxPath,
                            onValueChange = { tmuxPath = it },
                            label = { Text("Path perintah") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tmuxArgs,
                            onValueChange = { tmuxArgs = it },
                            label = { Text("Argumen (pisah spasi)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tmuxWorkdir,
                            onValueChange = { tmuxWorkdir = it },
                            label = { Text("Workdir") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Switch(
                                checked = tmuxBg,
                                onCheckedChange = { tmuxBg = it }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Jalan di background")
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val args = tmuxArgs.split(Regex("\\s+"))
                                    .filter { it.isNotEmpty() }
                                vm.runTermux(
                                    tmuxPath.trim(), args, tmuxWorkdir.trim(), tmuxBg
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Jalankan di Termux…") }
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
}
