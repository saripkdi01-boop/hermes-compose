package id.sukiapps.hermes.ui.settings

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.MainActivity
import id.sukiapps.hermes.domain.support.SupportCore
import id.sukiapps.hermes.navigation.Nav
import id.sukiapps.hermes.ui.support.SupportCard
import id.sukiapps.hermes.ui.theme.AppDanger

/**
 * Menu Pengaturan utama — gaya grouped-card (lihat screenshot referensi).
 * Grup teknis lama (model, konektor, backup, dst.) pindah ke sub-layar
 * masing-masing; layar ini hanya menu navigasi.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenKeySetup: () -> Unit,
    onOpenSoul: () -> Unit,
    onOpenAudit: () -> Unit,
    onNavigate: (String) -> Unit = {},
    onLogout: () -> Unit = {},
    vm: SettingsViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }

    val openVoiceSettings = {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Toast.makeText(
                ctx,
                "Tidak bisa membuka pengaturan asisten di HP ini.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val pinHomeShortcut = {
        try {
            val sm = ctx.getSystemService(ShortcutManager::class.java)
            if (sm != null && sm.isRequestPinShortcutSupported) {
                val intent = Intent(ctx, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val info = ShortcutInfo.Builder(ctx, "hermes_chat")
                    .setShortLabel("Hermes")
                    .setLongLabel("Buka Hermes")
                    .setIntent(intent)
                    .build()
                sm.requestPinShortcut(info, null)
            } else {
                Toast.makeText(
                    ctx,
                    "Launcher HP ini tidak mendukung pin shortcut.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(
                ctx,
                "Gagal: ${(e.message ?: "unknown").take(120)}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    SettingsScaffold(title = "Pengaturan", onBack = onBack, showTitle = false) { pad ->
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                id.sukiapps.hermes.ui.theme.HermesStoryReveal(0) {
                    id.sukiapps.hermes.ui.theme.HermesEditorialHero(
                        eyebrow = "Hermes Agent by SukiApps",
                        title = "Pengaturan",
                        subtitle = "Kendali penuh di tangan Kapten."
                    )
                }
                // ---- Model & API ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.Tune,
                        title = "Model & API",
                        subtitle = state.model.ifBlank { "Belum dipilih" },
                        dividerTop = false,
                        onClick = { onNavigate(Nav.MODEL_API) }
                    )
                }

                // ---- Konektor / dompet / perangkat ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.GridView,
                        title = "Konektor",
                        dividerTop = false,
                        onClick = { onNavigate(Nav.CONNECTORS) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Hub,
                        title = "Multiagent & Jaringan Hermes",
                        subtitle = "Kontak agen, grup, kuota, notebook, broadcast",
                        onClick = { onNavigate(Nav.MULTIAGENT) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.SmartToy,
                        title = "Agent Hub",
                        subtitle = "Konteks, memori, skill, pencarian lokal",
                        onClick = { onNavigate(Nav.AGENT_HUB) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Hub,
                        title = "Ruang Mesin & Impor Muse",
                        subtitle = "Enam sektor Rust, impor aditif, SearXNG, launcher",
                        onClick = { onNavigate(Nav.ENGINE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Wallet,
                        title = "Dompet",
                        onClick = { onNavigate(Nav.WALLET) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Key,
                        title = "Penyimpanan kredensial aman",
                        onClick = onOpenKeySetup
                    )
                    SettingRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "Izin",
                        onClick = onOpenAudit
                    )
                    SettingRow(
                        icon = Icons.Rounded.Send,
                        title = "Saluran pengiriman pesan",
                        onClick = { onNavigate(Nav.CONNECTORS) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = "Perangkat",
                        onClick = { onNavigate(Nav.DEVICE) }
                    )
                }

                // ---- Notifikasi / tampilan / kunci ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.Notifications,
                        title = "Notifikasi",
                        dividerTop = false,
                        onClick = { onNavigate(Nav.NOTIFICATIONS) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Palette,
                        title = "Tampilan",
                        onClick = { onNavigate(Nav.APPEARANCE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Lock,
                        title = "Kunci aplikasi",
                        onClick = { onNavigate(Nav.APP_LOCK) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Mic,
                        title = "Atur sebagai asisten default",
                        onClick = { openVoiceSettings() }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Home,
                        title = "Tambahkan ke layar beranda",
                        onClick = { pinHomeShortcut() }
                    )
                }

                // ---- Data / bantuan / legal ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = "Kontrol data",
                        dividerTop = false,
                        onClick = { onNavigate(Nav.DATA_CONTROL) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Report,
                        title = "Laporkan masalah",
                        onClick = { onNavigate(Nav.REPORT) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Help,
                        title = "Bantuan & dukungan",
                        onClick = { onNavigate(Nav.HELP) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = "Pembaruan aplikasi",
                        onClick = { onNavigate(Nav.UPDATE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Gavel,
                        title = "Info hukum",
                        onClick = { onNavigate(Nav.LEGAL) }
                    )
                }

                // ---- Akun ----
                SectionLabel("Akun Anda")
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.AccountCircle,
                        title = "Akun",
                        subtitle = "Kata sandi, keamanan, detail pribadi",
                        dividerTop = false,
                        onClick = { onNavigate(Nav.ACCOUNT) }
                    )
                }

                // ---- Dukung Hermes — Traktir Kopi (v7.5) ----
                SupportCard(
                    savedUrl = state.supportUrl,
                    telegramCommunityUrl = state.telegramCommunityUrl,
                    telegramDeveloperUrl = state.telegramDeveloperUrl,
                    websiteUrl = state.websiteUrl,
                    discordUrl = state.discordUrl,
                    onOpenSettings = { onNavigate(Nav.SUPPORT) }
                )


                // ---- Logout ----
                SettingsCard {
                    SettingRow(
                        title = "Logout",
                        titleColor = AppDanger,
                        dividerTop = false,
                        dividerStart = 16.dp,
                        trailing = null,
                        onClick = { confirmLogout = true }
                    )
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Keluar dari Hermes?") },
            text = {
                Text(
                    "API key di perangkat ini akan dihapus. " +
                        "Kamu bisa masuk lagi nanti dengan key yang sama."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    vm.clearKey { onLogout() }
                }) { Text("Keluar", color = AppDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Batal") }
            }
        )
    }
}
