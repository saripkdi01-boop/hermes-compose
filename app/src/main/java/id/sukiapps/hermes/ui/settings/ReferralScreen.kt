package id.sukiapps.hermes.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.AppPrefs
import javax.inject.Inject

@HiltViewModel
class ReferralViewModel @Inject constructor(
    val prefs: AppPrefs
) : ViewModel()

/**
 * Kode referral: tampilkan/bagikan kode sendiri, tukarkan kode orang lain.
 * Penukaran bonus penuh butuh server SUKI — kode yang dimasukkan hanya
 * tersimpan lokal (dinyatakan jujur di caption).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferralScreen(
    onBack: () -> Unit,
    vm: ReferralViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val code = remember { vm.prefs.referralCode }
    var input by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    var redeemed by remember { mutableStateOf(vm.prefs.redeemedCode) }

    val copyCode = {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Kode referral Hermes", code))
        Toast.makeText(ctx, "Kode disalin.", Toast.LENGTH_SHORT).show()
    }
    val shareCode = {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Pakai kode referral Hermes saya: $code"
            )
        }
        ctx.startActivity(Intent.createChooser(send, "Bagikan kode referral"))
    }

    SettingsScaffold(title = "Kode referal", onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                // ---- Kode sendiri ----
                SectionLabel("Kode referral Anda")
                SettingsCard {
                    Column(
                        Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 28.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = copyCode) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Salin")
                            }
                            Button(onClick = shareCode) {
                                Icon(Icons.Filled.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Bagikan")
                            }
                        }
                    }
                }

                // ---- Tukarkan kode ----
                SectionLabel("Tukarkan kode")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        if (redeemed.isNotBlank()) {
                            Text(
                                "Kode ditukarkan: $redeemed",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = input,
                            onValueChange = {
                                input = it
                                inputError = null
                            },
                            label = { Text("Kode referral teman") },
                            isError = inputError != null,
                            supportingText = inputError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val c = input.trim().uppercase()
                                if (c.isEmpty()) {
                                    inputError = "Kode tidak boleh kosong."
                                } else {
                                    vm.prefs.redeemedCode = c
                                    redeemed = c
                                    input = ""
                                    Toast.makeText(
                                        ctx,
                                        "Kode tersimpan. Bonus referral aktif " +
                                            "setelah verifikasi server SUKI.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Tukarkan") }
                    }
                }
                Text(
                    "Penukaran bonus penuh membutuhkan server SUKI. " +
                        "Kode yang kamu masukkan tersimpan di perangkat ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
