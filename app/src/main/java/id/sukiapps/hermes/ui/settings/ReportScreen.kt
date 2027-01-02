package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Laporkan masalah — form sederhana; laporan dikirim lewat aplikasi
 * pilihan user (chooser), bukan ke backend.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf<String?>(null) }
    var descError by remember { mutableStateOf<String?>(null) }

    SettingsScaffold(title = Lang.tr("Laporkan masalah"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SectionLabel("Detail laporan")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                titleError = null
                            },
                            label = { Text(Lang.tr("Judul")) },
                            placeholder = { Text(Lang.tr("Contoh: TTS tidak bersuara")) },
                            isError = titleError != null,
                            supportingText = titleError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = desc,
                            onValueChange = {
                                desc = it
                                descError = null
                            },
                            label = { Text(Lang.tr("Deskripsi")) },
                            placeholder = {
                                Text(Lang.tr("Ceritakan langkah yang memicu masalah…"))
                            },
                            isError = descError != null,
                            supportingText = descError?.let { { Text(it) } },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                val t = title.trim()
                                val d = desc.trim()
                                var ok = true
                                if (t.isEmpty()) {
                                    titleError = "Judul wajib diisi."
                                    ok = false
                                }
                                if (d.isEmpty()) {
                                    descError = "Deskripsi wajib diisi."
                                    ok = false
                                }
                                if (!ok) return@Button
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "Laporan Hermes: $t"
                                    )
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Laporan Hermes\n\nJudul: $t\n\n$d"
                                    )
                                }
                                ctx.startActivity(
                                    Intent.createChooser(send, "Kirim laporan via")
                                )
                                Toast.makeText(
                                    ctx,
                                    "Pilih aplikasi untuk mengirim laporan.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(Lang.tr("Kirim laporan")) }
                    }
                }
                Text(
                    "Laporan dikirim via aplikasi pilihanmu (email/chat).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
