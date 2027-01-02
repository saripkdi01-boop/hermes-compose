package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.domain.Prefs

/**
 * Sub-layar "Model & API" — menampung semua grup teknis yang dulu ada di
 * SettingsScreen lama: Model AI, Parameter Generasi, Persona, Koneksi,
 * Backup & Restore, API Key, Jiwa Hermes, Izin & Riwayat.
 * Tampilan (tema) pindah ke AppearanceScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelApiScreen(
    onBack: () -> Unit,
    onOpenKeySetup: () -> Unit,
    onOpenSoul: () -> Unit,
    onOpenAudit: () -> Unit,
    vm: SettingsViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }

    var showModelPicker by remember { mutableStateOf(false) }
    var baseUrlEdit by remember { mutableStateOf(state.baseUrl) }
    var presetName by remember { mutableStateOf("") }
    var presetText by remember { mutableStateOf("") }
    var showPresetDialog by remember { mutableStateOf(false) }
    var showBackups by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf(emptyList<java.io.File>()) }
    var confirmClearKey by remember { mutableStateOf(false) }
    var restartNeeded by remember { mutableStateOf(false) }

    LaunchedEffect(state.snack) {
        state.snack?.let {
            snack.showSnackbar(it)
            vm.consumeSnack()
        }
    }

    SettingsScaffold(
        title = Lang.tr("Model & API"),
        onBack = onBack,
        snackbarHostState = snack
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                if (state.keyBroken) {
                    Card {
                        Text(
                            text = "Peringatan: Android Keystore bermasalah di HP ini. " +
                                "API key disimpan biasa (tetap privat di aplikasi).",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                // ---- Model AI ----
                SectionLabel("Model Online (jerouter)")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showModelPicker = true }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Model aktif",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    state.model.ifBlank { "Belum dipilih" },
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            Icon(
                                Icons.Filled.ArrowDropDown,
                                contentDescription = Lang.tr("Pilih model")
                            )
                        }
                        if (showModelPicker) {
                            ModelPickerDialog(
                                models = state.models,
                                current = state.model,
                                onPick = { m ->
                                    showModelPicker = false
                                    vm.selectModel(m)
                                },
                                onDismiss = { showModelPicker = false }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { vm.refreshModels() },
                            enabled = !state.modelsLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (state.modelsLoading) "Memuat…"
                                else "Muat ulang daftar model"
                            )
                        }
                        if (state.modelsRefreshedAt.isNotBlank()) {
                            Text(
                                "Diperbarui: ${state.modelsRefreshedAt}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                // ---- Otak offline: bergandengan jerouter (utama) ----
                SectionLabel("Otak Offline (di HP)")
                id.sukiapps.hermes.ui.code88.OfflineCatalog()
                Spacer(Modifier.height(10.dp))
                id.sukiapps.hermes.ui.code88.SearxCard()
                Spacer(Modifier.height(10.dp))
                id.sukiapps.hermes.ui.code88.TorTerminalCard()

                // ---- Parameter Generasi: 4 tingkat + reasoning effort
                // (code89 item 33+34; slider hanya mode lanjut Developer)
                SectionLabel(Lang.tr("Parameter Generasi"))
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        val genCtx = androidx.compose.ui.platform
                            .LocalContext.current
                        var effort by remember {
                            mutableStateOf(genCtx.getSharedPreferences(
                                "hermes_gen", android.content.Context
                                    .MODE_PRIVATE)
                                .getString("reasoning_effort", "ultra")
                                ?: "ultra") }
                        var level by remember {
                            mutableStateOf(genCtx.getSharedPreferences(
                                "hermes_gen", android.content.Context
                                    .MODE_PRIVATE)
                                .getString("gen_level", "ultra") ?: "ultra") }
                        fun saveGen() {
                            genCtx.getSharedPreferences("hermes_gen",
                                android.content.Context.MODE_PRIVATE).edit()
                                .putString("reasoning_effort", effort)
                                .putString("gen_level", level).apply()
                        }
                        Text(Lang.tr("Tingkat generasi"),
                            style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement =
                            Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "minim" to "Minim", "sedang" to "Sedang",
                                "max" to "Max", "ultra" to "Ultra Max"
                            ).forEach { (id, label) ->
                                FilterChip(
                                    selected = level == id,
                                    onClick = {
                                        level = id
                                        when (id) {
                                            "minim" -> { vm.setTemperature(0.3f)
                                                vm.setTopP(0.85f)
                                                vm.setMaxTokens(1024)
                                                effort = "minimal" }
                                            "sedang" -> { vm.setTemperature(0.7f)
                                                vm.setTopP(0.95f)
                                                vm.setMaxTokens(4096)
                                                effort = "medium" }
                                            "max" -> { vm.setTemperature(0.9f)
                                                vm.setTopP(0.97f)
                                                vm.setMaxTokens(8192)
                                                effort = "high" }
                                            else -> { vm.setTemperature(1.0f)
                                                vm.setTopP(1.0f)
                                                vm.setMaxTokens(0)
                                                effort = "ultra" }
                                        }
                                        saveGen()
                                    },
                                    label = { Text(Lang.tr(label)) })
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(Lang.tr("Reasoning effort"),
                            style = MaterialTheme.typography.titleSmall)
                        @OptIn(androidx.compose.foundation.layout
                            .ExperimentalLayoutApi::class)
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(6.dp)) {
                            listOf("disable", "minimal", "low", "medium",
                                "high", "xhigh", "max", "ultra")
                                .forEach { e ->
                                    FilterChip(
                                        selected = effort == e,
                                        onClick = { effort = e; saveGen() },
                                        label = { Text(
                                            if (e == "ultra" &&
                                                effort == "ultra")
                                                "ultra · sedang dipakai"
                                            else e) })
                                }
                        }
                        if (id.sukiapps.hermes.domain.Edition.isDeveloper) {
                            var advanced by remember {
                                mutableStateOf(false) }
                            Row(verticalAlignment =
                                Alignment.CenterVertically) {
                                Text(Lang.tr("Mode lanjut (slider)"),
                                    Modifier.weight(1f))
                                Switch(advanced, { advanced = it })
                            }
                            if (advanced) {
                        SliderRow(
                            label = Lang.tr("Temperature"),
                            valueText = String.format("%.2f", state.temperature),
                            value = state.temperature,
                            range = 0f..2f,
                            onChange = vm::setTemperature
                        )
                        SliderRow(
                            label = Lang.tr("Top-P"),
                            valueText = String.format("%.2f", state.topP),
                            value = state.topP,
                            range = 0f..1f,
                            onChange = vm::setTopP
                        )
                        SliderRow(
                            label = Lang.tr("Max Tokens (0 = otomatis)"),
                            valueText = state.maxTokens.toString(),
                            value = state.maxTokens.toFloat(),
                            range = 0f..8192f,
                            onChange = { vm.setMaxTokens(it.toInt()) }
                        )
                            }
                        }
                    }
                }

                // ---- Persona ----
                SectionLabel("Persona")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = state.persona,
                            onValueChange = vm::setPersona,
                            label = { Text(Lang.tr("System prompt aktif")) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 6
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Preset tersimpan:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        state.presets.forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { vm.applyPreset(p) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        p.n,
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 1
                                    )
                                }
                                IconButton(onClick = { vm.deletePreset(p) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = Lang.tr("Hapus preset")
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { showPresetDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(Lang.tr("Simpan persona saat ini sebagai preset"))
                        }
                    }
                }

                // ---- Koneksi ----
                SectionLabel("Koneksi")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = baseUrlEdit,
                            onValueChange = { baseUrlEdit = it },
                            label = { Text(Lang.tr("Base URL")) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.setBaseUrl(baseUrlEdit) },
                                modifier = Modifier.weight(1f)
                            ) { Text(Lang.tr("Simpan")) }
                            OutlinedButton(onClick = {
                                vm.resetBaseUrl()
                                baseUrlEdit = Prefs.DEFAULT_BASE
                            }) { Text(Lang.tr("Reset")) }
                        }
                    }
                }

                // ---- Backup & Restore ----
                SectionLabel("Backup & Restore")
                SettingsCard {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { vm.doBackup() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Buat backup sekarang")) }
                        OutlinedButton(
                            onClick = {
                                backups = vm.listBackups()
                                showBackups = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Restore dari backup…")) }
                        if (state.busyMessage != null) {
                            Text(
                                state.busyMessage!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // ---- API Key ----
                SectionLabel("API Key")
                SettingsCard {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenKeySetup,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Ganti API key…")) }
                        OutlinedButton(
                            onClick = { confirmClearKey = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Hapus API key",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // ---- Jiwa Hermes ----
                SectionLabel("Jiwa Hermes")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Persona tetap, ingatan jangka panjang, dan todo — " +
                                "disusun otomatis menjadi system prompt.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenSoul,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Buka Jiwa Hermes…")) }
                    }
                }

                // ---- Izin & Riwayat ----
                SectionLabel("Izin & Riwayat")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Semua aksi sensitif (Termux, Telegram, GitHub, tulis " +
                                "ingatan) tercatat — termasuk yang kamu tolak.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenAudit,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Buka Riwayat Izin…")) }
                    }
                }
            }
        }
    }

    // Dialog tambah preset.
    if (showPresetDialog) {
        AlertDialog(
            onDismissRequest = { showPresetDialog = false },
            title = { Text(Lang.tr("Preset baru")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text(Lang.tr("Nama preset")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = presetText,
                        onValueChange = { presetText = it },
                        label = { Text(Lang.tr("Isi system prompt")) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 8
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.addPreset(presetName, presetText)
                    presetName = ""
                    presetText = ""
                    showPresetDialog = false
                }) { Text(Lang.tr("Simpan")) }
            },
            dismissButton = {
                TextButton(onClick = { showPresetDialog = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // Dialog daftar backup.
    if (showBackups) {
        AlertDialog(
            onDismissRequest = { showBackups = false },
            title = { Text(Lang.tr("Pilih backup")) },
            text = {
                Column {
                    if (backups.isEmpty()) {
                        Text(Lang.tr("Belum ada file backup."))
                    } else {
                        backups.forEach { f ->
                            TextButton(
                                onClick = {
                                    showBackups = false
                                    vm.doRestore(f) { needsRestart ->
                                        if (needsRestart) restartNeeded = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "${f.name} (${f.length() / 1024} KB)",
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBackups = false }) { Text(Lang.tr("Tutup")) }
            }
        )
    }

    // Konfirmasi hapus key.
    if (confirmClearKey) {
        AlertDialog(
            onDismissRequest = { confirmClearKey = false },
            title = { Text(Lang.tr("Hapus API key?")) },
            text = {
                Text(Lang.tr("Kamu harus memasukkan API key baru untuk memakai aplikasi."))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearKey = false
                    vm.clearKey(onOpenKeySetup)
                }) { Text(Lang.tr("Hapus")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearKey = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // Restore berhasil → wajib restart agar Room membuka DB baru.
    if (restartNeeded) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(Lang.tr("Restore berhasil")) },
            text = {
                Text(
                    "Tutup dan buka ulang aplikasi agar data yang di-restore " +
                        "dimuat dengan benar."
                )
            },
            confirmButton = {
                TextButton(onClick = { restartNeeded = false }) { Text(Lang.tr("Mengerti")) }
            }
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Text(
                valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range
        )
    }
}
