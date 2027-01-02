package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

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
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Groups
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
import androidx.compose.material3.MaterialTheme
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

    SettingsScaffold(title = Lang.tr("Pengaturan"), onBack = onBack, showTitle = false) { pad ->
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                // Code87: judul ringkas tanpa eyebrow, konten naik,
                // spacing rapat (Dompet tetap tampil).
                androidx.compose.foundation.layout.Column {
                    Text(
                        id.sukiapps.hermes.domain.Language.t("Pengaturan","Settings","सेटिंग्स"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        id.sukiapps.hermes.domain.VersionRegistry
                            .read(androidx.compose.ui.platform.LocalContext.current).display,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Kendali penuh di tangan Kapten.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // ---- Model & API ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.Tune,
                        title = Lang.tr("Model & API"),
                        subtitle = state.model.ifBlank { "Belum dipilih" },
                        dividerTop = false,
                        onClick = { onNavigate(Nav.MODEL_API) }
                    )
                }

                // ---- Konektor / dompet / perangkat ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.GridView,
                        title = Lang.tr("Konektor"),
                        dividerTop = false,
                        onClick = { onNavigate(Nav.CONNECTORS) }
                    )
                    if (id.sukiapps.hermes.domain.Edition.isDeveloper) SettingRow(
                        icon = Icons.Rounded.Groups,
                        title = Lang.tr("Multiagent & Jaringan Hermes"),
                        subtitle = Lang.tr("Kontak agen, grup, kuota, notebook, broadcast"),
                        onClick = { onNavigate(Nav.MULTIAGENT) }
                    )
                    if (id.sukiapps.hermes.domain.Edition.isDeveloper) SettingRow(
                        icon = Icons.Rounded.AccountTree,
                        title = Lang.tr("Jaringan Agent"),
                        subtitle = Lang.tr("Akun, agent, jadwal cron, approval, audit"),
                        onClick = { onNavigate(Nav.JARINGAN) }
                    )
                    if (id.sukiapps.hermes.domain.Edition.isDeveloper) SettingRow(
                        icon = Icons.Rounded.Psychology,
                        title = Lang.tr("Hermes Mesh + Local Brain"),
                        subtitle = Lang.tr("Otak lokal, MCP/A2A, voice, sinkron CRDT, eval"),
                        onClick = { onNavigate(Nav.CODE88) }
                    )
                    if (id.sukiapps.hermes.domain.Edition.isDeveloper) SettingRow(
                        icon = Icons.Rounded.SmartToy,
                        title = Lang.tr("Agent Hub"),
                        subtitle = Lang.tr("Konteks, memori, skill, pencarian lokal"),
                        onClick = { onNavigate(Nav.AGENT_HUB) }
                    )
                    if (id.sukiapps.hermes.domain.Edition.isDeveloper) SettingRow(
                        icon = Icons.Rounded.Memory,
                        title = Lang.tr("Ruang Mesin & Impor Muse"),
                        subtitle = Lang.tr("Enam sektor Rust, impor aditif, SearXNG, launcher"),
                        onClick = { onNavigate(Nav.ENGINE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Wallet,
                        title = Lang.tr("Dompet"),
                        onClick = { onNavigate(Nav.WALLET) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Key,
                        title = Lang.tr("Penyimpanan kredensial aman"),
                        onClick = onOpenKeySetup
                    )
                    SettingRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = Lang.tr("Izin"),
                        onClick = onOpenAudit
                    )
                    SettingRow(
                        icon = Icons.Rounded.Send,
                        title = Lang.tr("Saluran pengiriman pesan"),
                        onClick = { onNavigate(Nav.CONNECTORS) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = Lang.tr("Perangkat"),
                        onClick = { onNavigate(Nav.DEVICE) }
                    )
                }

                // ---- Notifikasi / tampilan / kunci ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.Notifications,
                        title = Lang.tr("Notifikasi"),
                        dividerTop = false,
                        onClick = { onNavigate(Nav.NOTIFICATIONS) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Palette,
                        title = id.sukiapps.hermes.domain.Language.t("Bahasa / Language","Language / Bahasa"),
                        subtitle = id.sukiapps.hermes.domain.Language.NAMES[id.sukiapps.hermes.domain.Language.code] + " — ketuk ganti (8 bahasa)",
                        onClick = {
                            val ctx2 = ctx
                            id.sukiapps.hermes.domain.Language.set(ctx2,
                                id.sukiapps.hermes.domain.Language.next())
                        }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Palette,
                        title = id.sukiapps.hermes.domain.Language.t("Tampilan","Appearance"),
                        onClick = { onNavigate(Nav.APPEARANCE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Lock,
                        title = Lang.tr("Kunci aplikasi"),
                        onClick = { onNavigate(Nav.APP_LOCK) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Mic,
                        title = Lang.tr("Atur sebagai asisten default"),
                        onClick = { openVoiceSettings() }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Home,
                        title = Lang.tr("Tambahkan ke layar beranda"),
                        onClick = { pinHomeShortcut() }
                    )
                }

                // ---- Data / bantuan / legal ----
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = Lang.tr("Kontrol data"),
                        dividerTop = false,
                        onClick = { onNavigate(Nav.DATA_CONTROL) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Report,
                        title = Lang.tr("Laporkan masalah"),
                        onClick = { onNavigate(Nav.REPORT) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Help,
                        title = Lang.tr("Bantuan & dukungan"),
                        onClick = { onNavigate(Nav.HELP) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = Lang.tr("Pembaruan aplikasi"),
                        onClick = { onNavigate(Nav.UPDATE) }
                    )
                    SettingRow(
                        icon = Icons.Rounded.Gavel,
                        title = Lang.tr("Info hukum"),
                        onClick = { onNavigate(Nav.LEGAL) }
                    )
                }

                // ---- Akun ----
                SectionLabel("Akun Anda")
                SettingsCard {
                    SettingRow(
                        icon = Icons.Rounded.AccountCircle,
                        title = Lang.tr("Akun"),
                        subtitle = Lang.tr("Kata sandi, keamanan, detail pribadi"),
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
                        title = Lang.tr("Logout"),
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
            title = { Text(Lang.tr("Keluar dari Hermes?")) },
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
                }) { Text(Lang.tr("Keluar"), color = AppDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}
