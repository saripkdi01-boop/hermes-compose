package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Info hukum — kebijakan privasi & ketentuan ringkas, statis.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalScreen(onBack: () -> Unit) {
    SettingsScaffold(title = Lang.tr("Info hukum"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SectionLabel("Kebijakan privasi")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        LegalHeading("Data tersimpan lokal")
                        LegalBody(
                            "Obrolan, file agen (soul, memori, todo), preferensi, " +
                                "dan pengaturan tersimpan di penyimpanan privat " +
                                "perangkatmu. Tidak ada akun cloud SUKI dan tidak " +
                                "ada sinkronisasi otomatis ke server mana pun."
                        )
                        LegalHeading("Kredensial terenkripsi")
                        LegalBody(
                            "API key dan token konektor (GitHub, Telegram, Upin) " +
                                "disimpan terenkripsi memakai Android Keystore. " +
                                "Kunci enkripsi tidak bisa diekstrak dari " +
                                "perangkat. Bila Keystore bermasalah di HP-mu, " +
                                "aplikasi memakai penyimpanan privat biasa dan " +
                                "menampilkan peringatan jujur."
                        )
                        LegalHeading("Komunikasi jaringan")
                        LegalBody(
                            "Aplikasi menghubungi penyedia model AI yang kamu " +
                                "konfigurasi (base URL di Model & API) untuk " +
                                "menjawab obrolan, serta layanan yang kamu " +
                                "aktifkan manual (GitHub, Telegram, Termux). " +
                                "Tidak ada telemetri atau analitik tersembunyi."
                        )
                    }
                }
                SectionLabel("Ketentuan penggunaan")
                SettingsCard {
                    Column(Modifier.padding(16.dp)) {
                        LegalHeading("Penggunaan wajar")
                        LegalBody(
                            "Gunakan Hermes untuk tujuan yang sah. Kamu " +
                                "bertanggung jawab atas isi prompt, file, dan " +
                                "perintah yang kamu jalankan lewat konektor " +
                                "(terutama Termux — perintah shell bisa " +
                                "mengubah atau menghapus data di HP-mu)."
                        )
                        LegalHeading("Tanpa garansi")
                        LegalBody(
                            "Hermes disediakan apa adanya. SUKI tidak " +
                                "bertanggung jawab atas kehilangan data akibat " +
                                "perintah yang kamu jalankan sendiri, restore " +
                                "backup, atau atur ulang perangkat."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun LegalBody(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))
}
