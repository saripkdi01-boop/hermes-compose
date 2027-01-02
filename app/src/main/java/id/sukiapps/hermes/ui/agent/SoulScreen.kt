package id.sukiapps.hermes.ui.agent
import id.sukiapps.hermes.domain.Language as Lang

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.ApkShareProvider
import id.sukiapps.hermes.data.agent.AgentFiles
import kotlinx.coroutines.launch

/**
 * Editor "Jiwa Hermes": tiap file (soul/memory/todo/agents) berupa kartu
 * dengan judul + area edit + tombol Simpan sendiri. Di bawahnya ada
 * export/import ZIP seluruh folder agent/.
 *
 * v10: [fileName] opsional — bila diisi (mis. "memory.md"), layar menjadi
 * editor SATU file itu saja (dipakai kartu Identitas di Layar Agen).
 * Default null = mode lama (4 kartu), agar call-site lama tidak berubah.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoulScreen(
    onBack: () -> Unit,
    fileName: String? = null,
    vm: AgentViewModel = hiltViewModel()
) {
    if (fileName != null && fileName in AgentFiles.ALL) {
        SingleFileEditor(fileName = fileName, onBack = onBack, vm = vm)
        return
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    // rev naik tiap reload (mis. setelah import) → editor ikut segar.
    var texts by remember(state.rev) { mutableStateOf(state.files) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { vm.importZip(it) }
    }

    LaunchedEffect(state.snack) {
        state.snack?.let {
            snack.showSnackbar(it)
            vm.consumeSnack()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Text(Lang.tr("Jiwa Hermes")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = Lang.tr("Kembali"))
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Persona tetap, ingatan jangka panjang, todo, dan aturan operasi. " +
                    "Disusun otomatis menjadi system prompt setiap chat dimulai.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Semua layer file agent, komponen FileCard sama (grid tombol modern).
            AgentFiles.ALL.forEach { name ->
                FileCard(
                    fileName = name,
                    title = Lang.tr(agentFileTitle(name)),
                    value = texts[name] ?: "",
                    onChange = { texts = texts + (name to it) },
                    onSave = { vm.saveOne(name, texts[name] ?: "") }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val file = vm.exportZip()
                            if (file != null) {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(
                                        Intent.EXTRA_STREAM,
                                        ApkShareProvider.zipUriFor(file)
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                val chooser =
                                    Intent.createChooser(intent, "Bagikan jiwa Hermes")
                                if (ctx !is Activity) {
                                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                ctx.startActivity(chooser)
                            } else {
                                vm.note("Export gagal.")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(Lang.tr("Export ZIP")) }
                OutlinedButton(
                    onClick = { importLauncher.launch("application/zip") },
                    modifier = Modifier.weight(1f)
                ) { Text(Lang.tr("Import ZIP")) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

fun agentFileTitle(name: String): String = when (name) {
    AgentFiles.SOUL -> "SOUL.md — siapa Hermes"
    AgentFiles.MEMORY -> "MEMORY.md — ingatan tentangmu"
    AgentFiles.TODO -> "TODO.md — tugas aktif"
    AgentFiles.AGENTS -> "AGENTS.md — aturan operasi"
    AgentFiles.IDENTITY -> "IDENTITY.md — identitas Hermes"
    AgentFiles.FEATURES -> "FEATURES.md — manual fitur"
    AgentFiles.INSIGHTS -> "INSIGHTS.md — refleksi & ide (otomatis)"
    AgentFiles.WEEKLY -> "WEEKLY.md — laporan mingguan (otomatis)"
    AgentFiles.OPERATING_SYSTEM -> "OPERATING-SYSTEM.md — sistem operasi agen"
    AgentFiles.POLICY -> "POLICY.md — kebijakan"
    AgentFiles.CODE -> "CODE.md — aturan kode"
    AgentFiles.SKILL -> "SKILL.md — skill agen"
    else -> name
}

/** Editor satu file jiwa (mode fileName): dipakai kartu Identitas Layar Agen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleFileEditor(
    fileName: String,
    onBack: () -> Unit,
    vm: AgentViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val current = state.files[fileName] ?: ""
    val title = agentFileTitle(fileName)
    var text by remember(state.rev, fileName) { mutableStateOf(current) }

    LaunchedEffect(state.snack) {
        state.snack?.let {
            snack.showSnackbar(it)
            vm.consumeSnack()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = Lang.tr("Kembali"))
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FileCard(
                fileName = fileName,
                title = title,
                value = text,
                onChange = { text = it },
                onSave = { vm.saveOne(fileName, text) }
            )
        }
    }
}

/** Satu kartu file: view terlipat, edit aman, simpan/unduh/bagikan/hapus. */
@Composable
private fun FileCard(
    fileName: String,
    title: String,
    value: String,
    onChange: (String) -> Unit,
    onSave: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember(fileName) { mutableStateOf(false) }
    var editing by remember(fileName) { mutableStateOf(false) }
    var confirmDelete by remember(fileName) { mutableStateOf(false) }
    var note by remember(fileName) { mutableStateOf("") }
    val size = remember(fileName, value) { AgentFiles.fileSize(ctx, fileName) }
    val tooLarge = size > AgentFiles.MAX_EDIT_BYTES
    // View terlipat: jangan render teks raksasa sekaligus (anti force close).
    val preview = if (expanded) value.take(200_000)
        else value.take(1_200)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(
                "$fileName · ${size / 1024} KB" +
                    if (tooLarge) " · file besar: edit dinonaktifkan, " +
                        "gunakan Unduh/Bagikan agar tidak force close"
                    else "",
                style = MaterialTheme.typography.bodySmall
            )
            if (editing && !tooLarge) {
                OutlinedTextField(
                    value = value, onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    minLines = 6, maxLines = 18
                )
            } else {
                Text(preview.ifBlank { "(kosong)" },
                    style = MaterialTheme.typography.bodySmall)
                if (value.length > 1_200) {
                    OutlinedButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Lipat" else "Lihat lebih banyak")
                    }
                }
            }
            if (note.isNotBlank()) Text(note,
                style = MaterialTheme.typography.bodySmall)
            // Aksi grid 2 kolom: tidak wrap vertikal, label satu baris.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!tooLarge) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = !editing }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
                            Icon(if (editing) Icons.Filled.Visibility else Icons.Filled.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(if (editing) "Lihat" else "Edit", maxLines = 1, softWrap = false)
                        }
                        Button(onClick = { onSave(); note = "Tersimpan (backup otomatis)." }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
                            Icon(Icons.Filled.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(Lang.tr("Simpan"), maxLines = 1, softWrap = false)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            val text = AgentFiles.readChunk(ctx, fileName)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, fileName); putExtra(Intent.EXTRA_TEXT, text)
                            }
                            ctx.startActivity(Intent.createChooser(intent, "Bagikan $fileName"))
                        }
                    }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(Lang.tr("Bagikan"), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            runCatching {
                                val src = java.io.File(AgentFiles.dir(ctx), fileName)
                                val destDir = java.io.File(ctx.getExternalFilesDir(null), "unduhan").apply { mkdirs() }
                                src.copyTo(java.io.File(destDir, fileName), overwrite = true)
                                note = "Terunduh ke ${destDir.absolutePath}/$fileName"
                            }.onFailure { note = "Unduh gagal: ${it.message}" }
                        }
                    }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(Lang.tr("Unduh"), maxLines = 1, softWrap = false)
                    }
                }
            }
            if (!confirmDelete) {
                TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(Lang.tr("Hapus"), maxLines = 1, softWrap = false)
                }
            } else {
                Text("Hapus $fileName? Backup rollback dibuat dulu.",
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), onClick = {
                        scope.launch {
                            val backup = AgentFiles.deleteWithBackup(ctx, fileName)
                            onChange("")
                            confirmDelete = false
                            note = if (backup != null)
                                "Terhapus. Backup rollback: $backup"
                            else "Hapus gagal / file tidak ada."
                        }
                    }) { Text(Lang.tr("Ya, hapus")) }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = { confirmDelete = false }) {
                        Text(Lang.tr("Batal"))
                    }
                }
            }
        }
    }
}
