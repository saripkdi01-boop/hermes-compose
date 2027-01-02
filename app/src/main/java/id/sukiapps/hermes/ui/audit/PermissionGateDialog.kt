package id.sukiapps.hermes.ui.audit
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.audit.DangerLevel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.domain.runtime.ApprovalSummarizer

/**
 * Dialog izin code80: satu dialog pada satu waktu, tema emas-krem /
 * obsidian (bukan lavender default M3), label Indonesia, ringkasan
 * manusiawi dulu, detail teknis dilipat dan bisa di-scroll utuh.
 */
@Composable
fun PermissionGateDialog(gate: PermissionGate) {
    val req by gate.pending.collectAsStateWithLifecycle()
    val current = req ?: return
    var sessionAllow by remember(current.id) { mutableStateOf(false) }
    var detailOpen by remember(current.id) { mutableStateOf(false) }
    val summary = remember(current.id) {
        ApprovalSummarizer.summarize(current.type, current.detail)
    }
    val (riskText, riskColor) = when (current.level) {
        DangerLevel.HIGH ->
            "Risiko TINGGI — selalu minta izin" to MaterialTheme.colorScheme.error
        DangerLevel.MEDIUM ->
            "Risiko SEDANG" to MaterialTheme.colorScheme.primary
        DangerLevel.LOW ->
            "Risiko RENDAH — baca saja" to MaterialTheme.colorScheme.primary
    }
    AlertDialog(
        onDismissRequest = { gate.resolve(current, false, false) },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        Icons.Rounded.Lock, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(summary.title, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Hermes Agent by SukiApps · batas keputusan 2 menit",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    riskText, color = riskColor,
                    style = MaterialTheme.typography.labelLarge
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Aksi" to summary.action,
                            "Target" to summary.target,
                            "Jenis" to summary.kind
                        ).forEach { (k, v) ->
                            Row {
                                Text(
                                    k, Modifier.width(64.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(v, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(
                    summary.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { detailOpen = !detailOpen }) {
                    Text(
                        if (detailOpen) "Sembunyikan detail teknis"
                        else "Lihat detail teknis",
                        maxLines = 1, softWrap = false
                    )
                }
                if (detailOpen) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            current.detail,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                if (current.rememberAllowed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(sessionAllow, { sessionAllow = it })
                        Text(
                            "Izinkan untuk sesi ini (aksi baca sekelas " +
                                "tidak ditanya lagi)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    Text(
                        "Izin ini tidak bisa diingat — selalu ditanyakan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { gate.resolve(current, false, false) },
                        Modifier.weight(1f).height(48.dp)
                    ) { Text(Lang.tr("Tolak"), maxLines = 1, softWrap = false) }
                    Button(
                        onClick = { gate.resolve(current, true, sessionAllow) },
                        Modifier.weight(1f).height(48.dp)
                    ) { Text(Lang.tr("Izinkan"), maxLines = 1, softWrap = false) }
                }
            }
        },
        confirmButton = {}, dismissButton = {}
    )
}
