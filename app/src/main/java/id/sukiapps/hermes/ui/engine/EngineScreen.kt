package id.sukiapps.hermes.ui.engine
import id.sukiapps.hermes.domain.Language as Lang

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.domain.core.HermesCoreNative
import id.sukiapps.hermes.domain.importer.ClaudeImportCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Code83 — Ruang Mesin: impor Muse aditif, SearXNG, launcher, status jujur. */
@Composable
fun EngineScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Belum ada impor. Data lama tidak akan ditimpa.") }
    var preview by remember { mutableStateOf<ClaudeImportCore.Preview?>(null) }
    var searx by remember { mutableStateOf("SearXNG: belum dicek (Termux localhost:8888)") }
    val prefs = remember { ctx.getSharedPreferences("engine", 0) }
    var launcher by remember { mutableStateOf(prefs.getBoolean("launcher_mode", false)) }

    fun storeFile() = File(ctx.filesDir, "imported-claude.json")
    fun readExisting(): List<ClaudeImportCore.Entry> {
        val f = storeFile(); if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { val o = arr.getJSONObject(it)
                ClaudeImportCore.Entry(o.getString("name"), o.getString("text")) }
        }.getOrDefault(emptyList())
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = "Membaca arsip…"
            val entries = withContext(Dispatchers.IO) {
                val out = mutableListOf<ClaudeImportCore.Entry>()
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                            ZipInputStream(bytes.inputStream()).use { zip ->
                                var e = zip.nextEntry
                                while (e != null) {
                                    if (!e.isDirectory && e.size in 1..2_000_000 &&
                                        listOf(".json",".txt",".md").any { e.name.lowercase().endsWith(it) }) {
                                        out += ClaudeImportCore.Entry(e.name, zip.readBytes().decodeToString())
                                    }
                                    e = zip.nextEntry
                                }
                            }
                        } else out += ClaudeImportCore.Entry("ekspor.txt", bytes.decodeToString())
                    }
                }
                out
            }
            preview = ClaudeImportCore.preview(entries)
            status = preview?.let { "Pratinjau: ${it.files} file, ${it.chats} chat, ${it.memories} memori, ${it.notes} catatan, ${it.rejected} ditolak (secret/format). Belum diimpor." }
                ?: "Gagal membaca file."
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text(Lang.tr("← Kembali")) }
        Text(Lang.tr("Ruang Mesin & Impor Muse"), style = MaterialTheme.typography.headlineSmall)
        Text("Mesin: ${HermesCoreNative.version()} • enam sektor Rust aktif di APK ini.")
        Text(Lang.tr("Impor Data Muse AI (menambah, tidak mengganti)"), style = MaterialTheme.typography.titleMedium)
        Text(status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text(Lang.tr("Pilih file ekspor")) }
            Button(enabled = preview != null, onClick = {
                val p = preview ?: return@Button
                scope.launch(Dispatchers.IO) {
                    val f = storeFile()
                    if (f.exists()) f.copyTo(File(ctx.filesDir, "imported-claude.snapshot.json"), overwrite = true)
                    val r = ClaudeImportCore.merge(readExisting(), p.accepted, "Muse", "code83")
                    val arr = JSONArray()
                    r.merged.forEach { arr.put(JSONObject().put("name", it.name).put("text", it.text)) }
                    val tmp = File(ctx.filesDir, "imported-claude.json.tmp")
                    tmp.writeText(arr.toString()); tmp.renameTo(f)
                    withContext(Dispatchers.Main) {
                        status = "Impor selesai: ditambah ${r.added}, duplikat dilewati ${r.duplicates}, ditolak ${r.rejected}. Snapshot sebelum impor tersimpan; data lama utuh."
                        preview = null
                    }
                }
            }) { Text(Lang.tr("Impor gabung")) }
            OutlinedButton(onClick = {
                val snap = File(ctx.filesDir, "imported-claude.snapshot.json")
                status = if (snap.exists()) { snap.copyTo(storeFile(), overwrite = true); "Undo impor: snapshot dipulihkan." }
                    else "Belum ada snapshot impor."
            }) { Text(Lang.tr("Undo impor")) }
        }
        Text(Lang.tr("Shell advanced code84"), style = MaterialTheme.typography.titleMedium)
        Text("Pipeline terstruktur allowlist, sesi cwd/env, proses latar + notifikasi, pratinjau dampak, riwayat. Pakai dari chat: shell_run, contoh cat file | grep kata | wc -l. Latar: background=true. Pratinjau: preview=true.")
        Text("Python/JS sesi persisten + reset, SQL pratinjau tulis, observability per tool aktif.")
        Text(Lang.tr("Sandbox 7 lapis code85"), style = MaterialTheme.typography.titleMedium)
        Text("1 kebijakan rencana+izin+audit, 2 ruang kerja per tugas, 3 runtime berbatas, 4 jaringan default mati, 5 artefak ringkasan+file+hash, 6 checkpoint/rollback/kill switch, 7 jembatan backend antre (backend belum hidup, jujur).")
        Text(Lang.tr("SearXNG lokal"), style = MaterialTheme.typography.titleMedium)
        Text(searx)
        Text("Panduan Termux: pkg install searxng, jalankan di 127.0.0.1:8888, lalu cek di sini. Tidak ada fallback diam-diam ke mesin lain.")
        Button(onClick = { scope.launch {
            searx = "Mengecek…"
            searx = withContext(Dispatchers.IO) { runCatching {
                val c = URL("http://127.0.0.1:8888/healthz").openConnection() as HttpURLConnection
                c.connectTimeout = 2000; c.readTimeout = 2000
                "SearXNG: HTTP ${c.responseCode} (hidup di HP ini)"
            }.getOrElse { "SearXNG: tidak terjangkau — server Termux belum jalan (jujur, bukan error Hermes)." } }
        } }) { Text(Lang.tr("Cek SearXNG")) }
        Text(Lang.tr("Hermes Launcher (opsional)"), style = MaterialTheme.typography.titleMedium)
        Row { Switch(checked = launcher, onCheckedChange = { launcher = it; prefs.edit().putBoolean("launcher_mode", it).apply() })
            Text("  Mode home Hermes di dalam APK — bisa dimatikan, tidak memaksa jadi launcher bawaan HP.") }
        if (launcher) Text(Lang.tr("Home Hermes aktif: Chat • Multiagent • Lab • Pengaturan (dari tab bawah)."))
        Text(Lang.tr("Status jujur"), style = MaterialTheme.typography.titleMedium)
        Text("• Relay server: client siap, server crate siap deploy — server eksternal belum hidup, broadcast antar perangkat belum diklaim.\n" +
            "• Sinkronisasi terenkripsi: siap endpoint pilihan Kapten.\n" +
            "• Backend Lab (Ollama/Penpot/OpenCode): kontrak + antrean job siap, workshop eksternal belum hidup.\n" +
            "• Kuota resmi provider, jaringan Muse resmi, tokenizer persis: tidak bisa dari APK — tidak dipalsukan, ditampilkan apa adanya.")
    }
}
