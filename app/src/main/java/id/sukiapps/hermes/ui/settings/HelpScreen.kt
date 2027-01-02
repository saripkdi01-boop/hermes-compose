package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val FAQS = listOf(
    "Apa itu Hermes?" to
        "Hermes adalah asisten AI pribadi di HP Android-mu: ngobrol, " +
            "menulis, membantu coding, dan menjalankan aksi manual lewat " +
            "Termux, Telegram, dan GitHub — semua dari satu aplikasi.",
    "Bagaimana cara ganti model AI?" to
        "Buka Pengaturan → Model & API → ketuk \"Model aktif\" untuk " +
            "memilih model. Bila daftar kosong, ketuk \"Muat ulang daftar " +
            "model\" untuk mengambil daftar terbaru dari server.",
    "Apakah data saya privat?" to
        "Ya. Obrolan dan file tersimpan lokal di perangkatmu. API key dan " +
            "token konektor terenkripsi di Android Keystore. Tidak ada akun " +
            "cloud SUKI yang menyimpan datamu.",
    "Bagaimana cara backup data?" to
        "Buka Pengaturan → Model & API → Backup & Restore → \"Buat backup " +
            "sekarang\". File backup ZIP tersimpan di penyimpanan aplikasi " +
            "dan bisa di-restore dari layar yang sama.",
    "TTS tidak bersuara?" to
        "Pastikan volume media HP tidak nol, lalu cek Pengaturan HP → " +
            "Bahasa & masukan → Keluaran teks-ke-ucapan: pilih mesin TTS " +
            "dan unduh data suara Bahasa Indonesia bila tersedia.",
    "Lupa PIN kunci aplikasi?" to
        "PIN hanya tersimpan lokal sebagai hash dan tidak bisa dipulihkan. " +
            "Bila lupa, hapus data aplikasi lewat Pengaturan HP → Aplikasi " +
            "→ Hermes → Penyimpanan → Hapus data (semua data Hermes ikut " +
            "terhapus)."
)

/**
 * Bantuan & dukungan — FAQ expandable + tautan situs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    SettingsScaffold(title = Lang.tr("Bantuan & dukungan"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SectionLabel("Pertanyaan umum")
                SettingsCard {
                    FAQS.forEachIndexed { i, (q, a) ->
                        if (i > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                            )
                        }
                        FaqItem(question = q, answer = a)
                    }
                }
                Button(
                    onClick = {
                        ctx.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://sukiapps.web.id")
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(Lang.tr("Kunjungi sukiapps.web.id"))
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun FaqItem(question: String, answer: String) {
    var open by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = question,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (open) Icons.Filled.ExpandLess
                else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.alpha(0.4f),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = answer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
