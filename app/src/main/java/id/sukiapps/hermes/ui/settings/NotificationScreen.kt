package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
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
    SettingsScaffold(title = Lang.tr("Notifikasi"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SettingsCard {
                    SettingSwitchRow(
                        title = Lang.tr("Notifikasi"),
                        checked = vm.master,
                        onCheckedChange = vm::setMaster,
                        dividerTop = false
                    )
                }
                // v11 F4: brief pagi harian 07:00.
                SettingsCard {
                    SettingSwitchRow(
                        title = Lang.tr("Brief pagi"),
                        checked = vm.briefPagi,
                        onCheckedChange = vm::setBriefPagi,
                        dividerTop = false
                    )
                }
                // code78: kategori multiagent/Jaringan + izin Android 13+.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var refresh by remember { mutableStateOf(0) }
                val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { refresh++ }
                val granted = android.os.Build.VERSION.SDK_INT < 33 ||
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        ctx, android.Manifest.permission.POST_NOTIFICATIONS
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                SettingsCard {
                    if (!granted) {
                        SettingRow(
                            title = Lang.tr("Izinkan notifikasi"),
                            subtitle = Lang.tr("Agar balasan agen, share, kuota, dan izin ") +
                                "terlihat tanpa membuka Hermes.",
                            dividerTop = false,
                            onClick = {
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    permLauncher.launch(
                                        android.Manifest.permission.POST_NOTIFICATIONS
                                    )
                                }
                            }
                        )
                    }
                    id.sukiapps.hermes.data.notif.NotifCategory.values()
                        .forEachIndexed { i, cat ->
                            key(cat.name, refresh) {
                                SettingSwitchRow(
                                    title = cat.label,
                                    checked = id.sukiapps.hermes.data.notif
                                        .MultiAgentNotifier.enabled(ctx, cat),
                                    onCheckedChange = { on ->
                                        id.sukiapps.hermes.data.notif
                                            .MultiAgentNotifier.setEnabled(ctx, cat, on)
                                        refresh++
                                    },
                                    dividerTop = i > 0 || !granted
                                )
                            }
                        }
                }
                SettingsCard {
                    val currentTimeout = id.sukiapps.hermes.data.audit
                        .PermissionGate.timeoutMinutes(ctx)
                    SettingRow(
                        title = Lang.tr("Timeout persetujuan"),
                        subtitle = "Saat ini $currentTimeout menit. Ketuk untuk ganti " +
                            "(5/15/30/60). Pengingat muncul 2 menit sebelum kedaluwarsa.",
                        dividerTop = false,
                        onClick = {
                            val opts = id.sukiapps.hermes.data.audit
                                .PermissionGate.TIMEOUT_OPTIONS
                            val next = opts[(opts.indexOf(currentTimeout) + 1) % opts.size]
                            id.sukiapps.hermes.data.audit.PermissionGate
                                .setTimeoutMinutes(ctx, next)
                            refresh++
                        }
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
