package id.sukiapps.hermes.ui.agenthub
import id.sukiapps.hermes.domain.Language as Lang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.viewinterop.AndroidView
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.runtime.HermesRuntime
import id.sukiapps.hermes.domain.runtime.PythonRisk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * v7.4 Agent Hub nyata: Python tertanam, Tool/Repo terpasang,
 * Browser visual. Semua aksi sensitif lewat PermissionGate vm.
 */

@Composable
fun PythonSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = remember { HermesRuntime(ctx.applicationContext) }
    var version by remember { mutableStateOf("Memeriksa Python tertanam…") }
    var code by remember {
        mutableStateOf("print('Halo dari Python tertanam Hermes')\nprint(6 * 7)")
    }
    var output by remember { mutableStateOf("") }
    var kill by remember { mutableStateOf(runtime.killSwitch) }
    LaunchedEffect(Unit) { version = runtime.pythonVersion() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Python lewat chat"), style = MaterialTheme.typography.titleMedium)
            Text(version, style = MaterialTheme.typography.bodySmall)
            Text(
                "Cukup minta di chat — Hermes menjalankan Python tertanam " +
                    "di sandbox lewat tool python_run + izin kamu. " +
                    "Editor di sini hanya untuk cek cepat.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(Modifier.fillMaxWidth()) {
                Text(Lang.tr("Kill switch runtime"), Modifier.weight(1f))
                Switch(checked = kill, onCheckedChange = {
                    kill = it; runtime.killSwitch = it
                    note(if (it) "Runtime Python/installer dimatikan." else "Runtime dihidupkan lagi.")
                })
            }
            OutlinedTextField(
                value = code, onValueChange = { code = it },
                label = { Text(Lang.tr("Kode Python")) },
                modifier = Modifier.fillMaxWidth().height(90.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    scope.launch { output = runtime.pythonCompile(code).first }
                }) { Text(Lang.tr("Compile")) }
                OutlinedButton(onClick = {
                    scope.launch { output = runtime.pythonAnalyze(code).first }
                }) { Text(Lang.tr("Analisa")) }
                Button(onClick = {
                    scope.launch {
                        val level = when (PythonRisk.level(code)) {
                            "HIGH" -> DangerLevel.HIGH
                            "MEDIUM" -> DangerLevel.MEDIUM
                            else -> DangerLevel.LOW
                        }
                        val ok = vm.gate.request(
                            "Python tertanam",
                            "Jalankan kode Python di sandbox:\n" + code.take(1200),
                            level
                        )
                        output = if (!ok) "Ditolak: Python tidak dijalankan."
                        else runtime.pythonRun(code).first
                    }
                }) { Text(Lang.tr("Jalankan")) }
            }
            if (output.isNotBlank()) {
                Text(output, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ToolsSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = remember { HermesRuntime(ctx.applicationContext) }
    var url by remember { mutableStateOf("") }
    var output by remember { mutableStateOf(runtime.installedSummary()) }
    var busy by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Tool / Repo Terpasang"), style = MaterialTheme.typography.titleMedium)
            Text(
                "Download+ekstrak repo GitHub/GitLab/Bitbucket/Codeberg " +
                    "atau ZIP publik ke sandbox. Install script asing tidak " +
                    "dijalankan otomatis.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { Text(Lang.tr("URL repo atau ZIP publik")) },
                modifier = Modifier.fillMaxWidth()
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(enabled = !busy && url.isNotBlank(), onClick = {
                scope.launch {
                    val ok = vm.gate.request(
                        "Installer Hermes",
                        "Download+ekstrak ke sandbox:\n$url",
                        DangerLevel.MEDIUM
                    )
                    if (!ok) {
                        output = "Ditolak: install dibatalkan."
                        return@launch
                    }
                    busy = true
                    val pat = withContext(Dispatchers.IO) {
                        KeyVault.getSecret(ctx, "github_pat")
                    }
                    output = runtime.install(url.trim(), "", "repo", pat).first
                    busy = false
                }
            }) { Text(Lang.tr("Pasang ke sandbox")) }
            OutlinedButton(onClick = {
                output = runtime.installedSummary() + "\nTool dinamis: " +
                    runtime.manifests().joinToString(", ") { it.name }
                        .ifBlank { "(belum ada)" }
            }) { Text(Lang.tr("Muat ulang daftar")) }
            Text(output, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun BrowserSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = remember { HermesRuntime(ctx.applicationContext) }
    var url by remember { mutableStateOf("https://example.com") }
    var status by remember { mutableStateOf("Browser visual Hermes siap.") }
    var loading by remember { mutableStateOf(false) }
    var allowForm by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun injectFormGuard(view: WebView?) {
        val js = if (allowForm) {
            "document.querySelectorAll('form').forEach(f=>f.onsubmit=null);"
        } else {
            "document.querySelectorAll('form').forEach(f=>f.onsubmit=" +
                "e=>{e.preventDefault();alert('Form diblokir Hermes: " +
                "nyalakan izin form dulu.');});"
        }
        view?.evaluateJavascript(js, null)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Browser — Playwright MCP"), style = MaterialTheme.typography.titleMedium)
            Text(
                "Automation resmi Playwright MCP lewat backend bridge; " +
                    "browser visual ini untuk lihat halaman. Form tetap izin kamu.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { Text(Lang.tr("URL")) }, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    val target = if (url.startsWith("http")) url else "https://$url"
                    webView?.loadUrl(target)
                }) { Text(Lang.tr("Buka")) }
                OutlinedButton(onClick = { webView?.goBack() }) { Text("←") }
                OutlinedButton(onClick = { webView?.goForward() }) { Text("→") }
                OutlinedButton(onClick = { webView?.reload() }) { Text("↻") }
            }
            Row(Modifier.fillMaxWidth()) {
                Text(Lang.tr("Izinkan isi/kirim form"), Modifier.weight(1f))
                Switch(checked = allowForm, onCheckedChange = {
                    allowForm = it
                    if (it) {
                        scope.launch {
                            val ok = vm.gate.request(
                                "Browser Hermes",
                                "Izinkan isi/kirim form di browser visual?",
                                DangerLevel.MEDIUM
                            )
                            allowForm = ok
                            injectFormGuard(webView)
                            note(if (ok) "Form browser diizinkan." else "Form tetap diblokir.")
                        }
                    } else injectFormGuard(webView)
                })
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(
                                view: WebView?, u: String?, favicon: Bitmap?
                            ) { loading = true; status = "Memuat $u" }
                            override fun onPageFinished(view: WebView?, u: String?) {
                                loading = false
                                status = "Selesai: ${view?.title ?: ""} · $u"
                                url = u ?: url
                                injectFormGuard(view)
                            }
                            override fun onReceivedError(
                                view: WebView?,
                                request: android.webkit.WebResourceRequest?,
                                error: android.webkit.WebResourceError?
                            ) {
                                loading = false
                                status = "Browser error: ${error?.description}"
                            }
                        }
                        webView = this
                        loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(420.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        status = runtime.browserExtract(url).first.take(3_000)
                    }
                }) { Text(Lang.tr("Ekstrak teks/tabel")) }
                OutlinedButton(onClick = {
                    val view = webView
                    if (view == null || view.width == 0) {
                        status = "Screenshot belum bisa: browser belum termuat."
                    } else {
                        scope.launch(Dispatchers.IO) {
                            val bmp = Bitmap.createBitmap(
                                view.width, view.height, Bitmap.Config.ARGB_8888
                            )
                            withContext(Dispatchers.Main) {
                                view.draw(Canvas(bmp))
                            }
                            val dir = File(ctx.filesDir, "hermes-runtime/screenshots")
                            dir.mkdirs()
                            val file = File(dir, "browser-${System.currentTimeMillis()}.png")
                            file.outputStream().use {
                                bmp.compress(Bitmap.CompressFormat.PNG, 90, it)
                            }
                            status = "Screenshot tersimpan: ${file.name} (${file.length()} byte)"
                        }
                    }
                }) { Text(Lang.tr("Screenshot")) }
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun UpgradeSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = remember { HermesRuntime(ctx.applicationContext) }
    val upgrade = remember {
        id.sukiapps.hermes.data.runtime.SelfUpgrade(ctx.applicationContext, runtime)
    }
    var title by remember { mutableStateOf("Tool Python baru") }
    var kind by remember { mutableStateOf("LOCAL_TOOL") }
    var code by remember {
        mutableStateOf("def run(args):\n    return 'Halo dari tool upgrade Hermes'")
    }
    var status by remember { mutableStateOf(upgrade.statusSummary()) }
    var busy by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Upgrade Diri"), style = MaterialTheme.typography.titleMedium)
            Text(
                "Rencana → izin → snapshot → eksekusi sandbox → tes → " +
                    "paket build → verifikasi → siap pasang. Tanpa silent " +
                    "self-modify/install. Upgrade native tanpa backend/CI " +
                    "berstatus siap dikirim build.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(title, { title = it }, label = { Text(Lang.tr("Judul upgrade")) },
                modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("LOCAL_TOOL", "CONFIG", "NATIVE_APK").forEach { k ->
                    androidx.compose.material3.FilterChip(
                        selected = kind == k, onClick = { kind = k },
                        label = { Text(k) }
                    )
                }
            }
            OutlinedTextField(code, { code = it }, label = { Text(Lang.tr("Patch/kode Python")) },
                modifier = Modifier.fillMaxWidth().height(130.dp))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        val plan = id.sukiapps.hermes.domain.runtime.UpgradePlan(
                            title = title, kind = kind,
                            files = listOf("tool.py"),
                            risks = listOf("Kode Python sandbox, izin user"),
                            tests = listOf("compile", "analisa"),
                            patchCode = code
                        )
                        val ok = vm.gate.request(
                            "Upgrade Diri Hermes",
                            plan.summary() + "\nEksekusi sekarang?",
                            DangerLevel.HIGH
                        )
                        if (!ok) {
                            status = "Ditolak: upgrade tidak dieksekusi."
                            return@launch
                        }
                        busy = true
                        status = upgrade.execute(plan).first
                        busy = false
                    }
                }) { Text(Lang.tr("Eksekusi upgrade")) }
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch {
                        val ok = vm.gate.request(
                            "Upgrade Diri Hermes",
                            "Pulihkan dari snapshot sebelum upgrade?",
                            DangerLevel.HIGH
                        )
                        status = if (!ok) "Rollback dibatalkan."
                        else upgrade.rollback().first
                    }
                }) { Text(Lang.tr("Pulihkan")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { status = upgrade.statusSummary() }) {
                    Text(Lang.tr("Status"))
                }
                OutlinedButton(onClick = {
                    val intent = upgrade.installIntent()
                    if (intent == null) {
                        status = "Belum ada APK hasil build terverifikasi untuk dipasang."
                    } else {
                        ctx.startActivity(intent)
                        note("Installer Android dibuka; keputusan pasang di tangan Kapten.")
                    }
                }) { Text(Lang.tr("Pasang APK hasil")) }
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ResearchSection(vm: AgentHubViewModel, note: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = remember { HermesRuntime(ctx.applicationContext) }
    val store = remember {
        id.sukiapps.hermes.data.runtime.ResearchStore(ctx.applicationContext, runtime)
    }
    var project by remember { mutableStateOf("Perumahan subsidi Kendari") }
    var urls by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    val rows = remember(project, refresh) { store.load(project) }
    val shown = id.sukiapps.hermes.domain.runtime.ResearchCore.filter(rows, query)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Lang.tr("Riset Web"), style = MaterialTheme.typography.titleMedium)
            Text(
                "Sumber → ekstrak kolom → tabel periksa → ekspor CSV/Markdown. " +
                    "Setiap baris wajib sumber; belum terverifikasi ditandai, " +
                    "tidak mengarang data.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(project, { project = it; refresh++ },
                label = { Text(Lang.tr("Proyek riset")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(urls, { urls = it },
                label = { Text(Lang.tr("Daftar URL (satu per baris, maks 10)")) },
                modifier = Modifier.fillMaxWidth().height(110.dp))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(enabled = !busy && urls.isNotBlank(), onClick = {
                    scope.launch {
                        busy = true
                        status = store.collect(project, urls).first
                        busy = false; refresh++
                    }
                }) { Text(Lang.tr("Ambil & ekstrak")) }
                OutlinedButton(onClick = {
                    status = store.export(project, "csv").first
                }) { Text(Lang.tr("Ekspor CSV")) }
                OutlinedButton(onClick = {
                    status = store.export(project, "markdown").first
                }) { Text(Lang.tr("Markdown")) }
            }
            OutlinedTextField(query, { query = it },
                label = { Text(Lang.tr("Filter/search tabel")) },
                modifier = Modifier.fillMaxWidth())
            if (shown.isEmpty()) {
                Text(Lang.tr("Belum ada baris riset untuk proyek ini."),
                    style = MaterialTheme.typography.bodySmall)
            } else {
                // Tabel mobile geser horizontal.
                Column(
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        id.sukiapps.hermes.domain.runtime.ResearchCore.columns
                            .joinToString(" | "),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                    shown.forEach { r ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                listOf(
                                    r.name, r.developer, r.location, r.price,
                                    r.units, r.source, r.status
                                ).joinToString(" | ") { it.ifBlank { "-" } },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            OutlinedButton(onClick = {
                                val next = if (r.status == "TERVERIFIKASI") {
                                    "BELUM_TERVERIFIKASI"
                                } else "TERVERIFIKASI"
                                store.setStatus(project, r.source, next)
                                refresh++
                            }) {
                                Text(if (r.status == "TERVERIFIKASI") {
                                    "Batalkan verifikasi"
                                } else "Verifikasi")
                            }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    busy = true
                                    status = store.recheck(project, r.source).first
                                    busy = false
                                }
                            }) { Text(Lang.tr("Cek perubahan")) }
                        }
                    }
                }
            }
            if (status.isNotBlank()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
