package id.sukiapps.hermes.ui.audit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate

/** code69 approval ala Muse: kartu layanan, tabel aksi, tombol besar. */
@Composable
fun PermissionGateDialog(gate: PermissionGate) {
    val req by gate.pending.collectAsStateWithLifecycle()
    val current = req ?: return
    var remember by remember(current.id) { mutableStateOf(false) }
    val (riskText, riskColor) = when (current.level) {
        DangerLevel.HIGH -> "Risiko TINGGI — selalu minta izin" to MaterialTheme.colorScheme.error
        DangerLevel.MEDIUM -> "Risiko SEDANG" to MaterialTheme.colorScheme.primary
        DangerLevel.LOW -> "Risiko RENDAH" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val rows = remember(current.id) {
        val known = listOf("Action","Account","Branch","Repository","Repo","File","Content","Aksi","Akun")
        val found = mutableListOf<Pair<String,String>>()
        current.detail.lineSequence().forEach { line ->
            val k = known.firstOrNull { line.startsWith("$it:", true) }
            if (k != null) found += k to line.substringAfter(':').trim()
        }
        if (found.isEmpty()) found += "Action" to current.type
        found
    }
    AlertDialog(
        onDismissRequest = { gate.resolve(current, false, false) },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("◆", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Izinkan ${current.type}?", fontWeight = FontWeight.SemiBold)
                    Text("Hermes Agent by SukiApps",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(riskText, color = riskColor, style = MaterialTheme.typography.labelLarge)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rows.forEach { (k, v) ->
                            Row {
                                Text(k, Modifier.width(96.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(v, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(current.detail, style = MaterialTheme.typography.bodySmall)
                if (current.rememberAllowed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(remember, { remember = it })
                        Text("Selalu izinkan untuk ${current.type} (aman)",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                } else Text("Izin ini tidak bisa diingat — selalu ditanyakan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { gate.resolve(current, false, false) },
                        Modifier.weight(1f).height(48.dp)) { Text("Tolak") }
                    Button(onClick = { gate.resolve(current, true, remember) },
                        Modifier.weight(1f).height(48.dp)) { Text("Izinkan") }
                }
            }
        },
        confirmButton = {}, dismissButton = {}
    )
}
