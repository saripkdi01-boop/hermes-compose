package id.sukiapps.hermes.ui.code88
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.data.agenthub.SearchProvider
import id.sukiapps.hermes.data.agenthub.searchNative
import id.sukiapps.hermes.data.agenthub.searchSearxng
import kotlinx.coroutines.launch

/** SearXNG di APK: A instance eksternal/lokal Termux, B subset embedded
 *  (mesin native Hermes, BUKAN SearXNG penuh — label jujur). */
@Composable
fun SearxCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("hermes_search",
        android.content.Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(prefs.getString("mode", "embedded") ?: "embedded") }
    var url by remember { mutableStateOf(prefs.getString("searxng_url",
        "http://127.0.0.1:8888") ?: "http://127.0.0.1:8888") }
    var query by remember { mutableStateOf("Hermes Agent") }
    var status by remember { mutableStateOf("Status: belum dites") }
    var busy by remember { mutableStateOf(false) }
    fun save() = prefs.edit().putString("mode", mode)
        .putString("searxng_url", url.trim()).commit()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pencarian SearXNG", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = mode == "embedded",
                    onClick = { mode = "embedded"; save() },
                    label = { Text("Embedded (subset)") })
                FilterChip(selected = mode == "external",
                    onClick = { mode = "external"; save() },
                    label = { Text("Instance SearXNG") })
            }
            Text(if (mode == "embedded")
                "UJI COBA: server Python embedded 127.0.0.1:8888 API SearXNG JSON, " +
                "agregasi DuckDuckGo+Bing. Subset, bukan SearXNG penuh AGPL."
                else "Instance milikmu (Termux 127.0.0.1:8888 / server): " +
                "GET /search?format=json, format json wajib aktif.",
                style = MaterialTheme.typography.bodySmall)
            if (mode == "external") OutlinedTextField(url, { url = it },
                label = { Text("URL instance SearXNG") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(query, { query = it },
                label = { Text("Query tes") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (mode == "embedded") Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val r = id.sukiapps.hermes.domain.SearxLocal.start(ctx)
                    launch(kotlinx.coroutines.Dispatchers.Main) {
                        status = "Server lokal: $r" } } }) { Text("Start server") }
                OutlinedButton(onClick = { scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val r = id.sukiapps.hermes.domain.SearxLocal.stop(ctx)
                    launch(kotlinx.coroutines.Dispatchers.Main) {
                        status = "Server lokal: $r" } } }) { Text("Stop") }
            }
            Button(enabled = !busy, onClick = {
                save(); busy = true; status = "Menguji…"
                scope.launch {
                    val t0 = System.currentTimeMillis()
                    val r = if (mode == "embedded") {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            id.sukiapps.hermes.domain.SearxLocal.start(ctx) }
                        SearchProvider.searchSearxng(
                            id.sukiapps.hermes.domain.SearxLocal.URL, query) }
                    else SearchProvider.searchSearxng(url.trim(), query)
                    val ms = System.currentTimeMillis() - t0
                    status = r.fold(
                        onSuccess = { "HIDUP ✓ ${it.size} hasil, ${ms} ms\n" +
                            it.take(3).joinToString("\n") { s -> "• ${s.title} — ${s.url}" } },
                        onFailure = { "MATI/gagal (${ms} ms): ${it.message}" })
                    busy = false
                }
            }) { Text(if (busy) "Menguji…" else "Tes query sekarang") }
            Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
