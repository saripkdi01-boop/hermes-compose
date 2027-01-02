package id.sukiapps.hermes.ui.network
import id.sukiapps.hermes.domain.Language as Lang

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import id.sukiapps.hermes.domain.network.AgentNetworkStore
import id.sukiapps.hermes.domain.network.GoBridge
import java.io.File

/**
 * Code87: Jaringan Agent — satu fitur konkret multi-account/multi-agent/
 * multi-cron. WebView membuka muse.ai agar Surya login sendiri;
 * tanpa JavaScript bridge, cookie tidak diekstrak/diimpor, secret tidak
 * keluar WebView. Catatan jujur: WebView Android berbagi cookie store
 * aplikasi; isolasi profil per akun belum terbukti (tahap berikutnya).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AgentNetworkScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val netFile = remember {
        File(ctx.filesDir, "hermes-runtime/agent-network.json")
    }
    val store = remember { AgentNetworkStore(netFile) }
    var refresh by remember { mutableStateOf(0) }
    // Go jalur utama; fallback Kotlin mirror file durable yang sama.
    val goVersion = remember { GoBridge.version() }
    val state = remember(refresh) {
        GoBridge.snapshot(netFile) ?: AgentNetworkStore(netFile).state
    }
    var showWeb by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var accLabel by remember { mutableStateOf("") }
    var agentName by remember { mutableStateOf("") }
    var schedTitle by remember { mutableStateOf("") }
    var schedCron by remember { mutableStateOf("30 7 * * *") }
    var schedApproval by remember { mutableStateOf(false) }

    fun act(result: String?) {
        error = result ?: ""
        refresh++
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(Lang.tr("← Kembali")) }
            Spacer(Modifier.weight(1f))
            Text(Lang.tr("Jaringan Agent"), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        Text(
            "Multi-account, multi-agent, dan multi-cron dalam satu tempat. " +
                "Akun sah sendiri, login resmi, tanpa impor cookie/proxy rotasi. " +
                (goVersion?.let { "Mesin Go aktif: $it." }
                    ?: "Go tidak tersedia, fallback Kotlin aktif."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("Muse Network (muse.ai)") {
            Text(
                "Login sendiri di dalam Hermes. Sesi tinggal di WebView; " +
                    "Hermes tidak membaca cookie atau kata sandi.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { showWeb = !showWeb }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showWeb) "Tutup muse.ai" else "Buka muse.ai — login sendiri")
            }
            if (showWeb) {
                Spacer(Modifier.height(8.dp))
                MuseWebView()
            }
        }

        if (state.accounts.isEmpty() && state.agents.isEmpty() &&
            state.jobs.isEmpty() && state.schedules.isEmpty()) {
            SectionCard("Mulai di sini") {
                Text(Lang.tr("Belum ada akun, agent, jadwal, atau job. ") +
                    "Langkah: 1) buka muse.ai dan login sendiri, " +
                    "2) tambah label akun di bawah, 3) tambah agent, " +
                    "4) buat jadwal cron. Semua tersimpan persisten " +
                    "di HP (mesin Go), tahan force-stop/reboot.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        SectionCard("Akun (${state.accounts.size})") {
            if (state.accounts.isEmpty()) EmptyText(Lang.tr("Belum ada akun terdaftar."))
            state.accounts.forEach {
                Text("• ${it.label} — ${it.provider} (${it.status})",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(accLabel, { accLabel = it }, label = { Text(Lang.tr("Label akun Muse")) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = {
                act(GoBridge.addAccount(netFile, "muse", accLabel).let { if (it == "__GO_GAGAL__") store.addAccount("muse", accLabel) else it }); if (error.isBlank()) accLabel = ""
            }, modifier = Modifier.fillMaxWidth()) { Text(Lang.tr("Tambah akun")) }
        }

        SectionCard("Agent (${state.agents.size})") {
            if (state.agents.isEmpty()) EmptyText(Lang.tr("Belum ada agent. Tambah commander/worker/reviewer."))
            state.agents.forEach {
                Text("• ${it.name} — ${it.role} (${it.status})",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(agentName, { agentName = it }, label = { Text(Lang.tr("Nama agent")) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("commander", "worker", "reviewer").forEach { role ->
                    OutlinedButton(onClick = {
                        act(GoBridge.addAgent(netFile, agentName, role,
                            state.accounts.firstOrNull()?.id ?: "").let {
                            if (it == "__GO_GAGAL__") store.addAgent(agentName, role,
                                state.accounts.firstOrNull()?.id ?: "") else it
                        })
                        if (error.isBlank()) agentName = ""
                    }, modifier = Modifier.weight(1f)) { Text(role) }
                }
            }
        }

        SectionCard("Jadwal cron (${state.schedules.size})") {
            if (state.schedules.isEmpty()) EmptyText(Lang.tr("Belum ada jadwal. Contoh: brief pagi 07:30."))
            state.schedules.forEach {
                Text("• ${it.title} — [${it.cron}]" +
                    if (it.needsApproval) " · perlu approval" else "",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(schedTitle, { schedTitle = it }, label = { Text(Lang.tr("Judul jadwal")) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(schedCron, { schedCron = it },
                label = { Text(Lang.tr("Cron 5-field (menit jam tgl bulan hari)")) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(schedApproval, { schedApproval = it })
                Text(Lang.tr("Perlu approval sebelum jalan"), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = {
                act(GoBridge.addSchedule(netFile, schedTitle, id.sukiapps.hermes.domain.NousPatterns.naturalCron(schedCron) ?: schedCron,
                    schedApproval, state.agents.firstOrNull()?.id ?: "").let {
                    if (it == "__GO_GAGAL__") store.addSchedule(schedTitle,
                        id.sukiapps.hermes.domain.NousPatterns.naturalCron(schedCron) ?: schedCron, schedApproval,
                        state.agents.firstOrNull()?.id ?: "") else it
                })
                if (error.isBlank()) schedTitle = ""
            }, modifier = Modifier.fillMaxWidth()) { Text(Lang.tr("Tambah jadwal")) }
            Spacer(Modifier.height(6.dp))
            Button(onClick = {
                val goCreated = GoBridge.claimDue(netFile)
                val createdCount = if (goCreated >= 0) goCreated
                    else store.claimDue().size
                error = if (createdCount == 0) "Tidak ada slot cron jatuh tempo sekarang."
                    else "$createdCount job dibuat dari jadwal."
                refresh++
            }, modifier = Modifier.fillMaxWidth()) { Text(Lang.tr("Cek jadwal jatuh tempo")) }
        }

        SectionCard("Job & progres (${state.jobs.size})") {
            if (state.jobs.isEmpty()) EmptyText(Lang.tr("Belum ada job dari jaringan agent."))
            state.jobs.takeLast(10).reversed().forEach {
                Text("• ${it.title} — ${it.status} ${it.progress}%",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionCard("Approval (${state.approvals.count { it.status == "pending" }} menunggu)") {
            val pending = state.approvals.filter { it.status == "pending" }
            if (pending.isEmpty()) EmptyText(Lang.tr("Tidak ada approval menunggu."))
            pending.forEach { apr ->
                Text("• ${apr.summary}", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { if (!GoBridge.decideApproval(netFile, apr.id, true)) store.decideApproval(apr.id, true); refresh++ },
                        modifier = Modifier.weight(1f)) { Text(Lang.tr("Setujui")) }
                    OutlinedButton(onClick = { if (!GoBridge.decideApproval(netFile, apr.id, false)) store.decideApproval(apr.id, false); refresh++ },
                        modifier = Modifier.weight(1f)) { Text(Lang.tr("Tolak")) }
                }
            }
        }

        if (id.sukiapps.hermes.domain.Edition.isDeveloper) SectionCard("Panel Lab — React/TypeScript") {
            Text(
                "Bundle React nyata dari assets, data snapshot jaringan " +
                    "agent disuntikkan lokal (tanpa secret).",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(420.dp),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = false
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(
                                view: WebView?, url: String?
                            ) {
                                val snap = org.json.JSONObject()
                                    .put("goVersion", goVersion ?: "")
                                    .put("accounts", org.json.JSONArray(
                                        state.accounts.map { it.label }))
                                    .put("agents", org.json.JSONArray(
                                        state.agents.map {
                                            org.json.JSONObject()
                                                .put("name", it.name)
                                                .put("role", it.role)
                                        }))
                                    .put("jobs", org.json.JSONArray(
                                        state.jobs.map {
                                            org.json.JSONObject()
                                                .put("title", it.title)
                                                .put("status", it.status)
                                                .put("progress", it.progress)
                                        }))
                                    .put("schedules", org.json.JSONArray(
                                        state.schedules.map {
                                            org.json.JSONObject()
                                                .put("title", it.title)
                                                .put("cron", it.cron)
                                        }))
                                    .put("approvals", org.json.JSONArray(
                                        state.approvals.map {
                                            org.json.JSONObject()
                                                .put("summary", it.summary)
                                                .put("status", it.status)
                                        }))
                                    .put("audit", org.json.JSONArray(
                                        state.audit.map {
                                            org.json.JSONObject()
                                                .put("seq", it.seq)
                                                .put("kind", it.kind)
                                                .put("detail", it.detail)
                                        }))
                                view?.evaluateJavascript(
                                    "window.setLabData && window.setLabData($snap)",
                                    null
                                )
                            }
                        }
                        loadUrl("file:///android_asset/lab/index.html")
                    }
                }
            )
        }

        SectionCard("Audit (${state.audit.size} event)") {
            Text(
                if ((GoBridge.verifyAudit(netFile) ?: store.verifyAudit())) "Rantai hash audit utuh ✓"
                else "Rantai hash audit RUSAK — periksa!",
                style = MaterialTheme.typography.bodyMedium,
                color = if ((GoBridge.verifyAudit(netFile) ?: store.verifyAudit())) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
            )
            state.audit.takeLast(8).reversed().forEach {
                Text("#${it.seq} ${it.kind} — ${it.detail}",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Code89 perbaikan WebView blank hitam: JS+DOM storage+database,
 * cookie pihak ketiga (login muse.ai), viewport lebar, background
 * terang sebelum halaman termuat, progress terlihat, error fallback
 * + muat ulang + buka browser, sesi cookie di-flush (persistence),
 * renderer crash ditangani, tanpa JS bridge (secret tidak keluar).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MuseWebView() {
    val ctx = LocalContext.current
    var progress by remember { mutableStateOf(0) }
    var loadError by remember { mutableStateOf("") }
    var reloadTick by remember { mutableStateOf(0) }
    val webView = remember {
        WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode =
                    android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                userAgentString = userAgentString + " Hermes/21.15"
            }
            val selfView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(selfView, true)
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(v: WebView?, p: Int) {
                    progress = p
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(
                    v: WebView?, url: String?, fav: Bitmap?) {
                    loadError = ""
                }
                override fun onPageFinished(v: WebView?, url: String?) {
                    progress = 100
                    CookieManager.getInstance().flush()
                }
                override fun onReceivedError(
                    v: WebView?, req: WebResourceRequest?,
                    err: WebResourceError?) {
                    if (req?.isForMainFrame == true) {
                        loadError = "Gagal memuat muse.ai: " +
                            (err?.description?.toString() ?: "jaringan")
                        progress = 100
                    }
                }
                override fun onReceivedHttpError(
                    v: WebView?, req: WebResourceRequest?,
                    resp: android.webkit.WebResourceResponse?) {
                    if (req?.isForMainFrame == true &&
                        (resp?.statusCode ?: 0) >= 400) {
                        loadError = "muse.ai menjawab HTTP " +
                            resp?.statusCode + ". Coba muat ulang " +
                            "atau buka di browser."
                    }
                }
                override fun onRenderProcessGone(
                    v: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?
                ): Boolean {
                    loadError = "Mesin WebView berhenti. " +
                        "Ketuk Muat ulang."
                    progress = 100
                    return true
                }
            }
            loadUrl("https://muse.ai")
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webView.stopLoading()
        }
    }
    Column {
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth())
            Text("Memuat muse.ai… $progress%",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
        }
        if (loadError.isNotBlank()) {
            Text(loadError, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    loadError = ""; progress = 0; reloadTick++
                    webView.loadUrl("https://muse.ai")
                }, modifier = Modifier.weight(1f)) {
                    Text(Lang.tr("Muat ulang")) }
                OutlinedButton(onClick = {
                    runCatching { ctx.startActivity(Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://muse.ai"))) }
                }, modifier = Modifier.weight(1f)) {
                    Text(Lang.tr("Buka di browser")) }
            }
            Spacer(Modifier.height(6.dp))
        }
        AndroidView(factory = { webView },
            modifier = Modifier.fillMaxWidth().height(520.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
