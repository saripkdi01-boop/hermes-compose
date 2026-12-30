package id.sukiapps.hermes.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.work.WorkScheduler
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(
    val prefs: AppPrefs,
    private val scheduler: WorkScheduler
) : ViewModel() {

    var master by mutableStateOf(prefs.notifMaster)
        private set

    @JvmName("setMasterValue")
    fun setMaster(v: Boolean) {
        prefs.notifMaster = v
        master = v
    }

    /** v11 F4: toggle brief pagi — jadwalkan/batalkan worker. */
    var briefPagi by mutableStateOf(prefs.briefPagi)
        private set

    @JvmName("setBriefPagiValue")
    fun setBriefPagi(v: Boolean) {
        prefs.briefPagi = v
        briefPagi = v
        if (v) scheduler.scheduleMorningBrief() else scheduler.cancelMorningBrief()
    }
}

/** Notifikasi — switch master + brief pagi + caption jujur soal cakupan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationScreen(
    onBack: () -> Unit,
    vm: NotificationViewModel = hiltViewModel()
) {
    SettingsScaffold(title = "Notifikasi", onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SettingsCard {
                    SettingSwitchRow(
                        title = "Notifikasi",
                        checked = vm.master,
                        onCheckedChange = vm::setMaster,
                        dividerTop = false
                    )
                }
                // v11 F4: brief pagi harian 07:00.
                SettingsCard {
                    SettingSwitchRow(
                        title = "Brief pagi",
                        checked = vm.briefPagi,
                        onCheckedChange = vm::setBriefPagi,
                        dividerTop = false
                    )
                }
                Text(
                    "Pengingat memakai notifikasi ini. " +
                        "Brief pagi: ringkasan pengingat, tugas, dan satu ide " +
                        "setiap jam 07:00 — juga ditulis ke percakapan terakhir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
