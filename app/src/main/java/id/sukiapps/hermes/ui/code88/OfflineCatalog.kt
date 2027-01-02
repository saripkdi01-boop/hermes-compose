package id.sukiapps.hermes.ui.code88
import id.sukiapps.hermes.domain.Language as Lang
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Katalog otak offline — layar utama Model & API (bergandengan jerouter). */
@Composable
fun OfflineCatalog() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var testStatus by remember { mutableStateOf("") }
// Code89 item 32: katalog otak offline modern, status nyata.
var dlInfo by remember { mutableStateOf<Map<String, id.sukiapps.hermes.domain.OfflineModels.DlInfo>>(emptyMap()) }
var dlBusy by remember { mutableStateOf<String?>(null) }
var activeModel by remember {
    mutableStateOf(id.sukiapps.hermes.domain.OfflineModels.activeId(ctx)) }
var routerMode by remember {
    mutableStateOf(id.sukiapps.hermes.domain.OfflineModels.router(ctx)) }
var refresh by remember { mutableStateOf(0) }
var expanded by remember { mutableStateOf<String?>(null) }
Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(Lang.tr("Katalog otak offline"),
            style = MaterialTheme.typography.titleMedium)
        Text("Pilih satu otak untuk jalan tanpa internet. " +
            "Unduhan bisa dijeda & dilanjut, terverifikasi SHA-256.",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("auto" to "Otomatis", "offline" to "Offline", "online" to "Online").forEach { (mode, label) ->
                FilterChip(selected = routerMode == mode,
                    onClick = { routerMode = mode
                        id.sukiapps.hermes.domain.OfflineModels.setRouter(ctx, mode) },
                    label = { Text(label) })
            }
        }
        key(refresh) {
        id.sukiapps.hermes.domain.OfflineModels.catalog.forEach { m ->
            val om = id.sukiapps.hermes.domain.OfflineModels
            val info = dlInfo[m.id] ?: om.info(ctx, m)
            val st = info.state
            val statusLabel = when (st) {
                om.DlState.NOT_DOWNLOADED -> "Belum diunduh"
                om.DlState.DOWNLOADING -> "Mengunduh ${info.pct}%"
                om.DlState.PAUSED -> "Dijeda ${info.pct}% · resume aman"
                om.DlState.VERIFYING -> "Memverifikasi SHA-256…"
                om.DlState.DOWNLOADED -> "Terunduh ✓ siap dipakai"
                om.DlState.ACTIVE -> "Aktif ✓ otak offline"
                om.DlState.FAILED -> "Gagal: ${info.error ?: "coba lagi"}"
                om.DlState.UNVERIFIED -> "BELUM DIUJI · unduhan nonaktif"
            }
            Card(Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall)
                        Text("${m.sizeLabel} · ${m.license}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    FilterChip(selected = st == om.DlState.ACTIVE,
                        onClick = {}, label = { Text(statusLabel) })
                }
                if (st == om.DlState.DOWNLOADING || st == om.DlState.PAUSED ||
                    st == om.DlState.VERIFYING) {
                    LinearProgressIndicator(
                        progress = { info.pct / 100f },
                        modifier = Modifier.fillMaxWidth())
                    if (info.total > 0) Text(
                        "${info.done/1_000_000} / ${info.total/1_000_000} MB",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (expanded == m.id) Text(
                    "${m.note}\nParameter aman: ${m.safeParams}",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    when (st) {
                        om.DlState.NOT_DOWNLOADED, om.DlState.FAILED ->
                        Button(enabled = dlBusy == null, onClick = {
                            dlBusy = m.id
                            scope.launch {
                                testStatus = withContext(Dispatchers.IO) {
                                    runCatching { om.download(ctx, m) { inf ->
                                        scope.launch { dlInfo = dlInfo + (m.id to inf) } } }
                                    .getOrElse { "Unduh gagal (resume bisa dilanjut): ${it.message}" } }
                                dlBusy = null; dlInfo = dlInfo - m.id; refresh++ }
                        }) { Text(if (st == om.DlState.FAILED) "Coba lagi" else Lang.tr("Unduh")) }
                        om.DlState.PAUSED ->
                        Button(enabled = dlBusy == null, onClick = {
                            dlBusy = m.id
                            scope.launch {
                                testStatus = withContext(Dispatchers.IO) {
                                    runCatching { om.download(ctx, m) { inf ->
                                        scope.launch { dlInfo = dlInfo + (m.id to inf) } } }
                                    .getOrElse { "Unduh gagal (resume bisa dilanjut): ${it.message}" } }
                                dlBusy = null; dlInfo = dlInfo - m.id; refresh++ }
                        }) { Text("Lanjut ${info.pct}%") }
                        om.DlState.DOWNLOADING ->
                        OutlinedButton(onClick = { om.requestPause(m.id) }) {
                            Text("Jeda") }
                        om.DlState.VERIFYING ->
                        Button(enabled = false, onClick = {}) {
                            Text("Memverifikasi…") }
                        om.DlState.DOWNLOADED ->
                        Button(onClick = {
                            om.setActive(ctx, m.id); activeModel = m.id
                            testStatus = om.smokeTest(ctx, m) +
                                " Otak offline aktif: ${m.name}"; refresh++ }
                        ) { Text("Aktifkan") }
                        om.DlState.ACTIVE ->
                        Button(enabled = false, onClick = {}) { Text("Aktif ✓") }
                        om.DlState.UNVERIFIED ->
                        Button(enabled = false, onClick = {}) { Text("BELUM DIUJI") }
                    }
                    if (st == om.DlState.DOWNLOADED || st == om.DlState.ACTIVE ||
                        st == om.DlState.PAUSED || st == om.DlState.FAILED)
                        OutlinedButton(onClick = {
                            testStatus = om.delete(ctx, m)
                            if (activeModel == m.id) activeModel = null
                            dlInfo = dlInfo - m.id; refresh++ }
                        ) { Text(Lang.tr("Hapus")) }
                    OutlinedButton(onClick = {
                        expanded = if (expanded == m.id) null else m.id }
                    ) { Text(if (expanded == m.id) "Tutup" else "Detail") }
                }
            } }
        }
        }
    }
}
    if (testStatus.isNotBlank()) Text(testStatus,
        style = MaterialTheme.typography.bodySmall)
}
