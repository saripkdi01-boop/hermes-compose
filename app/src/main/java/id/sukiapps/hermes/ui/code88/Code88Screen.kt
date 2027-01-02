package id.sukiapps.hermes.ui.code88
import id.sukiapps.hermes.domain.Language as Lang

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.R
import id.sukiapps.hermes.domain.code88.CrdtEntry
import id.sukiapps.hermes.domain.code88.CrdtSync
import id.sukiapps.hermes.domain.code88.LocalBrain
import id.sukiapps.hermes.domain.code88.MeshProtocol
import id.sukiapps.hermes.domain.code88.PluginEval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun Code88Screen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var mcpUrl by remember { mutableStateOf("") }
    var kill by remember { mutableStateOf(MeshProtocol.killSwitch) }
    var passphrase by remember { mutableStateOf("") }
    var voiceText by remember { mutableStateOf("Voice realtime: ketuk Bicara, sela kapan pun.") }
    val totalRam = remember {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }
    val tts = remember { TextToSpeech(ctx) {} }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        OutlinedButton(onClick = onBack) { Text(Lang.tr("Kembali")) }
        Spacer(Modifier.height(8.dp))
        Image(
            painterResource(R.drawable.hermes_emblem),
            "Logo Hermes Agent by SUKIAPPS",
            Modifier.fillMaxWidth().height(120.dp)
        )
        Text(Lang.tr("Hermes Mesh + Local Brain (code89)"),
            style = MaterialTheme.typography.headlineSmall)
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("Otak LLM lokal"), style = MaterialTheme.typography.titleMedium)
                Text(LocalBrain.modelStatus(
                    File(ctx.filesDir, "hermes-runtime/models").apply { mkdirs() },
                    totalRam
                ), style = MaterialTheme.typography.bodySmall)
                Text("RAM perangkat: ${totalRam / 1_000_000_000} GB (minimum 4 GB). " +
                    "Tugas ringan offline jalan lokal; kerja berat tetap cloud.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    status = "Ringkasan offline: " + LocalBrain.summarizeOffline(
                        "Hermes bekerja di latar belakang. Notifikasi memberi tahu " +
                            "progres pekerjaan. User bisa menyela kapan pun. " +
                            "Antrean durable menjaga job tidak hilang."
                    )
                }) { Text(Lang.tr("Tes ringkasan offline")) }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("Katalog otak offline"),
                    style = MaterialTheme.typography.titleMedium)
                Text("Pindah ke layar utama Pengaturan > Model & API, " +
                    "tepat di bawah model jerouter online — unduh, " +
                    "Aktifkan, dan Tes sekarang di sana.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("MCP + A2A jaringan agent"),
                    style = MaterialTheme.typography.titleMedium)
                Row {
                    Text(Lang.tr("Kill switch"), Modifier.weight(1f))
                    Switch(kill, { kill = it; MeshProtocol.killSwitch = it })
                }
                OutlinedTextField(mcpUrl, { mcpUrl = it },
                    label = { Text(Lang.tr("Endpoint MCP (https://…)")) },
                    modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    scope.launch {
                        status = withContext(Dispatchers.IO) {
                            runCatching { MeshProtocol.callMcp(mcpUrl, "tools/list") }
                                .getOrElse { "MCP gagal: ${it.message}" }
                        }
                    }
                }) { Text(Lang.tr("Tes MCP tools/list")) }
                OutlinedButton(onClick = {
                    status = "Kartu A2A: " + MeshProtocol.a2aAgentCard(
                        "Hermes Agent", "hermes://local"
                    ).toString().take(300)
                }) { Text(Lang.tr("Lihat kartu A2A")) }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("Voice realtime bisa disela"),
                    style = MaterialTheme.typography.titleMedium)
                Text(voiceText, style = MaterialTheme.typography.bodySmall)
                Row {
                    Button(onClick = {
                        // Barge-in: bicara menghentikan TTS yang sedang jalan.
                        tts.stop()
                        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                            voiceText = "Pengenalan suara tidak tersedia di perangkat ini."
                        } else {
                            val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
                            recognizer.setRecognitionListener(object : RecognitionListener {
                                override fun onResults(results: Bundle?) {
                                    val heard = results?.getStringArrayList(
                                        SpeechRecognizer.RESULTS_RECOGNITION
                                    )?.firstOrNull().orEmpty()
                                    voiceText = "Terdengar: $heard"
                                    tts.speak("Diterima: $heard",
                                        TextToSpeech.QUEUE_FLUSH, null, "hermes")
                                    recognizer.destroy()
                                }
                                override fun onError(error: Int) {
                                    voiceText = "Voice error kode $error"
                                    recognizer.destroy()
                                }
                                override fun onReadyForSpeech(p: Bundle?) {
                                    voiceText = "Mendengarkan… bicara sekarang."
                                }
                                override fun onBeginningOfSpeech() { tts.stop() }
                                override fun onRmsChanged(r: Float) {}
                                override fun onBufferReceived(b: ByteArray?) {}
                                override fun onEndOfSpeech() {}
                                override fun onPartialResults(p: Bundle?) {}
                                override fun onEvent(t: Int, p: Bundle?) {}
                            })
                            recognizer.startListening(
                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                            )
                        }
                    }) { Text(Lang.tr("Bicara / sela")) }
                    OutlinedButton(onClick = { tts.stop() }) { Text(Lang.tr("Stop suara")) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("Sinkron terenkripsi CRDT"),
                    style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(passphrase, { passphrase = it },
                    label = { Text(Lang.tr("Passphrase backup")) },
                    modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    if (passphrase.length < 8) {
                        status = "Passphrase minimal 8 karakter."
                    } else {
                        val entries = listOf(
                            CrdtEntry("profil.nama", "Surya",
                                System.currentTimeMillis(), "hermes"),
                            CrdtEntry("api_key", "RAHASIA-TIDAK-IKUT", 1, "hermes")
                        )
                        val payload = CrdtSync.exportEncrypted(entries, passphrase)
                        val back = CrdtSync.importEncrypted(payload, passphrase)
                        status = "Backup terenkripsi ${payload.length} char, " +
                            "pulih ${back.size} entri, API key tidak ikut: " +
                            back.none { it.key.contains("api_key") }
                    }
                }) { Text(Lang.tr("Tes ekspor-impor terenkripsi")) }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(Lang.tr("Plugin bertanda tangan + eval"),
                    style = MaterialTheme.typography.titleMedium)
                Text(Lang.tr("Manifest plugin wajib tanda tangan Ed25519 valid sebelum jalan."),
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    val results = PluginEval.runEval()
                    status = "Eval agen ${PluginEval.evalScore(results)}: " +
                        results.joinToString { "${it.name}=${if (it.passed) "lulus" else "gagal"}" }
                }) { Text(Lang.tr("Jalankan eval harness")) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "UniFFI: JNI Rust terbukti dipertahankan; migrasi UniFFI bertahap " +
                "diuji terpisah agar antrean tidak rusak. Temuan tes fisik " +
                "code87 dicatat di laporan code88.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
