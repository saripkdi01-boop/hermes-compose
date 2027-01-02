package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.local.HermesDatabase
import id.sukiapps.hermes.data.agent.AgentFiles
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.domain.Prefs
import id.sukiapps.hermes.navigation.Nav
import id.sukiapps.hermes.ui.theme.AppAccent
import id.sukiapps.hermes.ui.theme.AppDanger
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@HiltViewModel
class DataControlViewModel @Inject constructor(
    @ApplicationContext private val appCtx: Context,
    val prefs: AppPrefs
) : ViewModel() {

    var improveModel by mutableStateOf(prefs.improveModel)
        private set

    @JvmName("setImproveModelValue")
    fun setImproveModel(v: Boolean) {
        prefs.improveModel = v
        improveModel = v
    }

    /**
     * Ekspor data agen sebagai JSON: preferensi aplikasi + daftar file agen
     * (nama & ukuran saja — bukan isi penuh riwayat obrolan).
     */
    fun exportJson(): String {
        val root = JSONObject()
        root.put("app", "Hermes")
        root.put("exportedAt", java.time.Instant.now().toString())
        root.put("prefs", JSONObject(prefs.exportForBackup()))
        val files = JSONArray()
        AgentFiles.dir(appCtx).listFiles()?.forEach { f ->
            files.put(JSONObject().put("name", f.name).put("size", f.length()))
        }
        root.put("agentFiles", files)
        return root.toString(2)
    }
}

/**
 * Kontrol data — meniru screenshot referensi: banner privasi, toggle
 * "bantu sempurnakan model", arsip/impor/unduh, dan atur ulang (merah).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataControlScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    vm: DataControlViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.readText()
            }.getOrNull()
            if (text.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        ctx, "File kosong atau tidak bisa dibaca.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            AgentFiles.appendMemory(ctx, "\n\n## Impor memori\n\n$text\n")
            withContext(Dispatchers.Main) {
                Toast.makeText(ctx, "Memori diimpor.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val shareExport = {
        scope.launch(Dispatchers.IO) {
            val json = runCatching { vm.exportJson() }.getOrNull()
            withContext(Dispatchers.Main) {
                if (json == null) {
                    Toast.makeText(
                        ctx, "Gagal menyiapkan data.", Toast.LENGTH_SHORT
                    ).show()
                    return@withContext
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, json)
                }
                ctx.startActivity(
                    Intent.createChooser(send, "Bagikan data agen")
                )
            }
        }
    }

    val doReset = {
        scope.launch(Dispatchers.IO) {
            runCatching {
                ctx.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                    .edit().clear().apply()
                ctx.deleteDatabase(HermesDatabase.DB_NAME)
                AgentFiles.dir(ctx).deleteRecursively()
                KeyVault.clearKey(ctx)
                KeyVault.invalidateCache()
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(ctx, "Data Hermes dihapus.", Toast.LENGTH_SHORT).show()
                (ctx as? Activity)?.finishAffinity()
                Process.killProcess(Process.myPid())
            }
        }
    }

    SettingsScaffold(title = Lang.tr("Kontrol data"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                // ---- Banner privasi ----
                SettingsCard {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text(
                                "Privasi Anda penting bagi kami",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            val annotated = buildAnnotatedString {
                                append(
                                    "Pelajari tentang langkah-langkah yang kami ambil " +
                                        "untuk menjaga informasi Anda tetap privat dan aman. "
                                )
                                pushStringAnnotation("legal", Nav.LEGAL)
                                withStyle(
                                    SpanStyle(
                                        color = AppAccent,
                                        fontWeight = FontWeight.Medium
                                    )
                                ) { append("Pelajari selengkapnya") }
                                pop()
                            }
                            ClickableText(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                onClick = { offset ->
                                    annotated.getStringAnnotations(
                                        "legal", offset, offset
                                    ).firstOrNull()?.let {
                                        onNavigate(Nav.LEGAL)
                                    }
                                }
                            )
                        }
                    }
                }

                // ---- Toggle bantu sempurnakan model ----
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsCard {
                        SettingSwitchRow(
                            title = Lang.tr("Bantu sempurnakan model AI kami"),
                            checked = vm.improveModel,
                            onCheckedChange = vm::setImproveModel,
                            dividerTop = false
                        )
                    }
                    Text(
                        "Izinkan kami menggunakan interaksi Anda dengan Hermes " +
                            "untuk mengembangkan dan menyempurnakan AI di SUKI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // ---- Arsip / impor / unduh ----
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsCard {
                        SettingRow(
                            title = Lang.tr("Obrolan yang diarsipkan"),
                            dividerTop = false,
                            dividerStart = 16.dp,
                            onClick = { onNavigate(Nav.ARCHIVED) }
                        )
                        SettingRow(
                            title = Lang.tr("Impor memori ke Hermes"),
                            dividerTop = true,
                            dividerStart = 16.dp,
                            onClick = { pickFile.launch("*/*") }
                        )
                        SettingRow(
                            title = Lang.tr("Unduh data agen Anda"),
                            dividerTop = true,
                            dividerStart = 16.dp,
                            trailing = {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = Lang.tr("Unduh"),
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = { shareExport() }
                        )
                    }
                    Text(
                        "Unduhan berisi preferensi aplikasi dan daftar file agen " +
                            "(bukan isi penuh riwayat obrolan). Untuk backup lengkap " +
                            "gunakan Backup ZIP di Model & API.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // ---- Atur ulang ----
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsCard {
                        SettingRow(
                            title = Lang.tr("Atur ulang Hermes"),
                            titleColor = AppDanger,
                            dividerTop = false,
                            dividerStart = 16.dp,
                            trailing = null,
                            onClick = { confirmReset = true }
                        )
                    }
                    Text(
                        "Menghapus data Hermes Anda secara permanen, termasuk " +
                            "riwayat obrolan, file, dan tugas aktif.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    Migration89Card()

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(Lang.tr("Atur ulang Hermes?")) },
            text = {
                Text(
                    "Semua data akan dihapus permanen dari perangkat ini: " +
                        "riwayat obrolan, file agen, preferensi, dan API key. " +
                        "Tindakan ini tidak bisa dibatalkan."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    doReset()
                }) { Text(Lang.tr("Hapus semua"), color = AppDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}


@Composable
private fun Migration89Card() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val msg = runCatching {
                val (bytes, count) = id.sukiapps.hermes.domain
                    .Migration89.exportEncrypted(ctx.filesDir, pass)
                ctx.contentResolver.openOutputStream(uri)?.use {
                    it.write(bytes) }
                "Ekspor migrasi selesai: $count file terenkripsi. " +
                    "Impor file ini di Hermes 89 dengan passphrase sama."
            }.getOrElse { "Ekspor gagal: ${it.message}" }
            withContext(Dispatchers.Main) { status = msg }
        }
    }
    val openDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val msg = runCatching {
                val bytes = ctx.contentResolver.openInputStream(uri)
                    ?.readBytes() ?: error("File tidak terbaca")
                val (count, rb) = id.sukiapps.hermes.domain
                    .Migration89.importEncrypted(ctx.filesDir, bytes, pass)
                "Impor selesai: $count file. Snapshot rollback: " +
                    rb.name + ". Restart aplikasi agar semua termuat."
            }.getOrElse {
                "Impor gagal (passphrase/file?): ${it.message}" }
            withContext(Dispatchers.Main) { status = msg }
        }
    }
    SettingsCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Migrasi data (tes88 → code89)"),
                fontWeight = FontWeight.SemiBold)
            Text(Lang.tr("Ekspor terenkripsi jiwa, memori, antrean, dan ") +
                "jaringan agent (tanpa API key/secret). Impor membuat " +
                "snapshot rollback otomatis; data lama tidak dihapus.",
                style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.OutlinedTextField(
                value = pass, onValueChange = { pass = it },
                label = { Text(Lang.tr("Passphrase migrasi (min. 8)")) },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input
                    .PasswordVisualTransformation(),
                modifier = Modifier)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    createDoc.launch("hermes-migrasi-89.hermes89")
                }) { Text(Lang.tr("Ekspor terenkripsi")) }
                TextButton(onClick = {
                    openDoc.launch(arrayOf("*/*"))
                }) { Text(Lang.tr("Impor migrasi")) }
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        val msg = runCatching {
                            val n = id.sukiapps.hermes.domain
                                .Migration89.restoreRollback(ctx.filesDir)
                            "Rollback selesai: $n file dipulihkan."
                        }.getOrElse { "Rollback: ${it.message}" }
                        withContext(Dispatchers.Main) { status = msg }
                    }
                }) { Text(Lang.tr("Rollback")) }
            }
            if (status.isNotBlank()) Text(status,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
