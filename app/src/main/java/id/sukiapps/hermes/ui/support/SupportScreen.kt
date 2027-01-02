package id.sukiapps.hermes.ui.support
import id.sukiapps.hermes.domain.Language as Lang

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.domain.support.SupportCore
import id.sukiapps.hermes.ui.settings.SettingsCard
import id.sukiapps.hermes.ui.settings.SettingsColumn
import id.sukiapps.hermes.ui.settings.SettingsScaffold
import javax.inject.Inject

@HiltViewModel
class SupportViewModel @Inject constructor(
    val prefs: AppPrefs
) : ViewModel()

/**
 * Pengaturan → Dukung Hermes (v7.5).
 *
 * v7.6: tautan permanen Sukidev aktif bawaan. Suki bisa mengganti
 * override lokal (HTTPS) atau reset kembali ke tautan permanen.
 */
@Composable
fun SupportScreen(
    onBack: () -> Unit,
    vm: SupportViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    var savedUrl by remember { mutableStateOf(vm.prefs.supportUrl) }
    var draft by remember { mutableStateOf(vm.prefs.supportUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    var tgCommunity by remember { mutableStateOf(vm.prefs.telegramCommunityUrl) }
    var tgDeveloper by remember { mutableStateOf(vm.prefs.telegramDeveloperUrl) }
    var website by remember { mutableStateOf(vm.prefs.websiteUrl) }
    var discord by remember { mutableStateOf(vm.prefs.discordUrl) }
    var linkError by remember { mutableStateOf<String?>(null) }
    var linkTick by remember { mutableStateOf(0) }
    val state = SupportCore.stateOf(savedUrl)

    SettingsScaffold(title = Lang.tr("Dukung Hermes"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SupportCard(
                    savedUrl = savedUrl,
                    telegramCommunityUrl = tgCommunity,
                    telegramDeveloperUrl = tgDeveloper,
                    websiteUrl = website,
                    discordUrl = discord
                )

                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Tautan permanen & override",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Bawaan permanen: " + SupportCore.DEFAULT_URL +
                                ". Tempel tautan " +
                                SupportCore.PLATFORM_HINTS.joinToString(", ") +
                                " lain bila ingin mengganti di HP ini; " +
                                "reset mengembalikan tautan permanen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                error = null
                            },
                            label = { Text(Lang.tr("https://…")) },
                            placeholder = {
                                Text(SupportCore.DEFAULT_URL)
                            },
                            singleLine = true,
                            isError = error != null,
                            supportingText = {
                                Text(
                                    error ?: SupportCore.statusLabel(state)
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                when (val check =
                                    SupportCore.validateUrl(draft)) {
                                    is SupportCore.UrlCheck.Valid -> {
                                        vm.prefs.supportUrl = check.url
                                        savedUrl = check.url
                                        draft = check.url
                                        error = null
                                        Toast.makeText(
                                            ctx,
                                            "Tautan dukungan tersimpan.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    is SupportCore.UrlCheck.Invalid ->
                                        error = check.reason
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Simpan tautan")) }

                        if (SupportCore.isOverride(savedUrl)) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    vm.prefs.supportUrl = ""
                                    savedUrl = ""
                                    draft = ""
                                    error = null
                                    Toast.makeText(
                                        ctx,
                                        "Kembali ke tautan permanen Sukidev.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(Lang.tr("Reset ke tautan permanen")) }
                        }
                    }
                }


                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Komunitas & website",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tombol mini di bawah Saweria. Telegram/Discord " +
                                "belum diatur = status jujur, tidak ada " +
                                "tautan karangan. Website bawaan " +
                                SupportCore.DEFAULT_WEBSITE_URL + ".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = tgCommunity,
                            onValueChange = { tgCommunity = it; linkError = null },
                            label = { Text(Lang.tr("Telegram Gabung Komunitas")) },
                            placeholder = { Text(Lang.tr("https://t.me/…")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tgDeveloper,
                            onValueChange = { tgDeveloper = it; linkError = null },
                            label = { Text(Lang.tr("Telegram Chat Developer")) },
                            placeholder = { Text(Lang.tr("https://t.me/…")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = website,
                            onValueChange = { website = it; linkError = null },
                            label = { Text(Lang.tr("Website SukiApps")) },
                            placeholder = {
                                Text(SupportCore.DEFAULT_WEBSITE_URL)
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = discord,
                            onValueChange = { discord = it; linkError = null },
                            label = { Text(Lang.tr("Discord Sunny-go")) },
                            placeholder = { Text(SupportCore.DEFAULT_DISCORD_URL) },
                            singleLine = true,
                            isError = linkError != null,
                            supportingText = {
                                Text(linkError ?: "Kosong = belum diatur")
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                val checks = listOf(
                                    tgCommunity to SupportCore
                                        .validateTelegramUrl(tgCommunity),
                                    tgDeveloper to SupportCore
                                        .validateTelegramUrl(tgDeveloper),
                                    discord to SupportCore
                                        .validateDiscordUrl(discord)
                                )
                                val bad = checks.firstOrNull {
                                    it.first.isNotBlank() &&
                                        it.second is SupportCore.UrlCheck.Invalid
                                }
                                val webBad = website.isNotBlank() &&
                                    SupportCore.validateUrl(website) is
                                        SupportCore.UrlCheck.Invalid
                                when {
                                    bad != null -> linkError =
                                        (bad.second as
                                            SupportCore.UrlCheck.Invalid).reason
                                    webBad -> linkError =
                                        "Website harus tautan https:// valid."
                                    else -> {
                                        vm.prefs.telegramCommunityUrl =
                                            tgCommunity.trim()
                                        vm.prefs.telegramDeveloperUrl =
                                            tgDeveloper.trim()
                                        vm.prefs.websiteUrl = website.trim()
                                        vm.prefs.discordUrl = discord.trim()
                                        linkError = null
                                        linkTick++
                                        Toast.makeText(
                                            ctx,
                                            "Tautan komunitas tersimpan.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Simpan tautan komunitas")) }
                    }
                }

                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Hermes tetap gratis",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Dukungan bersifat sukarela. Tidak ada paywall, " +
                                "tidak ada fitur yang dikunci, dan tidak ada " +
                                "pop-up yang mengganggu berulang.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
