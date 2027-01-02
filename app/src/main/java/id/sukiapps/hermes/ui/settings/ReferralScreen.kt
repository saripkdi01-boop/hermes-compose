package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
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
    var entered by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    LaunchedEffect(copied) {
        if (copied) { kotlinx.coroutines.delay(1600); copied = false }
    }
    val codeScale by animateFloatAsState(
        targetValue = if (copied) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 300f),
        label = Lang.tr("codeScale"))

    val copyCode = {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(Lang.tr("Kode referral Hermes"), code))
        copied = true
        Toast.makeText(ctx, "Kode disalin ✓", Toast.LENGTH_SHORT).show()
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

    SettingsScaffold(title = Lang.tr("Kode referal"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(id.sukiapps.hermes.domain.Language.t("Kode Referral","Referral Code","रेफरल कोड"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center)
                    Text(Lang.tr("Ajak teman pakai Hermes, kode kamu di bawah."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                }
                AnimatedVisibility(visible = entered,
                    enter = fadeIn() + slideInVertically { it / 3 } +
                        scaleIn(initialScale = 0.94f)) {
                SettingsCard {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.linearGradient(listOf(
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = 0.20f),
                                MaterialTheme.colorScheme.surface)))
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(Lang.tr("🎁 KODE KAMU"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.scale(codeScale)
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
                                Text(if (copied) "Tersalin ✓" else "Salin")
                            }
                            Button(onClick = shareCode) {
                                Icon(Icons.Filled.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(Lang.tr("Bagikan"))
                            }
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
                            label = { Text(Lang.tr("Kode referral teman")) },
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
                        ) { Text(Lang.tr("Tukarkan")) }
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
