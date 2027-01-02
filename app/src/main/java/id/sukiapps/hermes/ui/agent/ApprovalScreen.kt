package id.sukiapps.hermes.ui.agent
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.PendingActionEntity
import id.sukiapps.hermes.data.local.ToolDao
import id.sukiapps.hermes.data.local.ToolRepository
import id.sukiapps.hermes.domain.ApprovalGate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * ViewModel untuk antrean persetujuan v11.
 */
@HiltViewModel
class ApprovalQueueViewModel @Inject constructor(
    private val toolDao: ToolDao,
    private val approvalGate: ApprovalGate,
    private val toolRepository: ToolRepository
) : ViewModel() {

    val pendingActions = toolDao.pendingActions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun decide(action: PendingActionEntity, allowed: Boolean) {
        viewModelScope.launch {
            // 1. Selesaikan gate (bangunkan coroutine yang menunggu)
            approvalGate.decide(action.id, allowed)

            // 2. Kalau TOOL_CREATE diizinkan → publish ke server
            if (allowed && action.type == "TOOL_CREATE") {
                try {
                    val payload = org.json.JSONObject(action.payloadJson)
                    toolRepository.publishTool(
                        name = payload.getString("name"),
                        desc = payload.optString("description", ""),
                        code = payload.getString("code")
                    )
                } catch (_: Exception) {
                    // Gagal publish — status tetap allowed, user bisa coba lagi manual
                }
            }

            // 3. Kalau TOOL_CREATE ditolak → simpan draft
            if (!allowed && action.type == "TOOL_CREATE") {
                try {
                    val payload = org.json.JSONObject(action.payloadJson)
                    toolDao.insertDraft(
                        id.sukiapps.hermes.data.local.ToolDraftEntity(
                            name = payload.getString("name"),
                            payloadJson = action.payloadJson,
                            status = "denied",
                            createdAt = System.currentTimeMillis()
                        )
                    )
                } catch (_: Exception) { }
            }
        }
    }

    fun trustForOneHour(category: String) {
        viewModelScope.launch { approvalGate.trustForOneHour(category) }
    }

    fun revokeTrust(category: String) {
        viewModelScope.launch { approvalGate.revokeTrustSuspend(category) }
    }
}

/**
 * Section antrean persetujuan — dipasang di atas tab Persetujuan (AgentTabs.kt).
 */
@Composable
fun ApprovalQueueSection(
    vm: ApprovalQueueViewModel = hiltViewModel()
) {
    val pending by vm.pendingActions.collectAsState()
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Menunggu persetujuan (${pending.size})",
            style = MaterialTheme.typography.titleMedium
        )

        if (pending.isEmpty()) {
            Text(
                text = "Tidak ada aksi menunggu. Semua aman.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        pending.forEach { action ->
            PendingActionCard(
                action = action,
                onAllow = { vm.decide(action, true) },
                onDeny = { vm.decide(action, false) }
            )
        }

        // Tombol "Izin 1 jam" per kategori
        Text(
            text = "Izin cepat (1 jam)",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp)
        )
        ApprovalGate.CATEGORIES.forEach { category ->
            TrustRow(
                category = category,
                onTrust = { vm.trustForOneHour(category) },
                onRevoke = { vm.revokeTrust(category) }
            )
        }
    }
}

@Composable
private fun PendingActionCard(
    action: PendingActionEntity,
    onAllow: () -> Unit,
    onDeny: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale("id")) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = action.type,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = dateFmt.format(Date(action.createdAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (expanded) {
                Text(
                    text = action.payloadJson.take(500),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Sembunyikan detail" else "Lihat detail")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(onClick = onAllow, modifier = Modifier.weight(1f)) {
                    Text(Lang.tr("Izin"))
                }
                OutlinedButton(onClick = onDeny, modifier = Modifier.weight(1f)) {
                    Text(Lang.tr("Tolak"))
                }
            }
        }
    }
}

@Composable
private fun TrustRow(
    category: String,
    onTrust: () -> Unit,
    onRevoke: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = category,
            style = MaterialTheme.typography.bodyMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onTrust) { Text(Lang.tr("Izin 1 jam")) }
            TextButton(onClick = onRevoke) { Text(Lang.tr("Cabut")) }
        }
    }
}
