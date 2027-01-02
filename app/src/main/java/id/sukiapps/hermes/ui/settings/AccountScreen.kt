package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.local.AppPrefs
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    val prefs: AppPrefs
) : ViewModel()

/**
 * Akun — Hermes memakai akun lokal di perangkat (tanpa akun cloud).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onOpenKeySetup: () -> Unit,
    vm: AccountViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    var hasKey by remember { mutableStateOf(KeyVault.hasKey(ctx)) }

    // Refresh status key setiap kali layar dibuka.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        hasKey = KeyVault.hasKey(ctx)
    }

    SettingsScaffold(title = Lang.tr("Akun"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SectionLabel("Akun lokal")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Perangkat ini — tanpa akun cloud",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Semua data milikmu tersimpan di HP ini. " +
                                "Tidak ada pendaftaran, tidak ada login server.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingsCard {
                    SettingRow(
                        title = Lang.tr("API key"),
                        dividerTop = false,
                        dividerStart = 16.dp,
                        trailing = {
                            Text(
                                text = if (hasKey) "Terpasang" else "Belum",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasKey)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = onOpenKeySetup
                    )
                    SettingRow(
                        title = Lang.tr("Model aktif"),
                        dividerStart = 16.dp,
                        trailing = {
                            Text(
                                text = vm.prefs.model.ifBlank { "-" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = null
                    )
                    SettingRow(
                        title = Lang.tr("Nama agen"),
                        dividerStart = 16.dp,
                        trailing = {
                            Text(
                                text = vm.prefs.identityName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = null
                    )
                }
                Button(
                    onClick = onOpenKeySetup,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(Lang.tr("Kelola API key")) }
            }
        }
    }
}
