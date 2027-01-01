package id.sukiapps.hermes.ui.chat

import androidx.compose.ui.draw.shadow

import androidx.compose.animation.animateContentSize

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sukiapps.hermes.ui.theme.AppAccent
import id.sukiapps.hermes.ui.theme.HermesIcons
import java.util.Locale

/**
 * v10 (revisi "Clone Muse AI") — InputBar pill penuh:
 * - bg surfaceVariant (#2C2C2E dark), radius 28dp, stroke tipis 10%.
 * - Tombol + (lampiran) di DALAM pill kiri.
 * - Mic + tombol kirim di DALAM pill kanan; tombol kirim BULAT warna
 *   aksen: ikon ArrowUpward saat ada teks, ikon Stop saat streaming.
 * - Auto-resize 1→6 baris lalu scroll internal (maxLines=6, max 150dp).
 * - Strip reply-quote DI ATAS pill (bagian dari bar ini).
 * - Mic: RecognizerIntent.ACTION_RECOGNIZE_SPEECH via launcher —
 *   TANPA permission baru; hasil teks ditambahkan ke input.
 */
@Composable
fun InputBar(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onPickImage: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onVoiceRecorded: (java.io.File) -> Unit = {},
    onWebFetch: () -> Unit = {},
    onAskUpin: () -> Unit = {},
    isStreaming: Boolean,
    replyDraft: ReplyDraft? = null,
    onCancelReply: () -> Unit = {},
    // code81: mesin composer Rust — saran /shortcut & @mention, undo/redo.
    suggestions: List<String> = emptyList(),
    onSuggestion: (String) -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    // v10 (revisi): menu lampiran di balik tombol +.
    var attachOpen by remember { mutableStateOf(false) }
    // v8 composer premium: rekam suara nyata.
    val ctxRec = androidx.compose.ui.platform.LocalContext.current
    var recordState by remember {
        mutableStateOf(
            id.sukiapps.hermes.domain.chat.ComposerCore.RecordState.IDLE
        )
    }
    var recordSeconds by remember { mutableStateOf(0L) }
    var amplitude by remember { mutableStateOf(0) }
    var recorder by remember {
        mutableStateOf<android.media.MediaRecorder?>(null)
    }
    var recordFile by remember { mutableStateOf<java.io.File?>(null) }
    fun stopRecorder() {
        try { recorder?.stop() } catch (e: Exception) { }
        try { recorder?.release() } catch (e: Exception) { }
        recorder = null
    }
    fun startRecorder() {
        try {
            val dir = java.io.File(ctxRec.cacheDir, "voice").apply {
                mkdirs()
            }
            val file = java.io.File(
                dir, "voice_" + System.currentTimeMillis() + ".m4a"
            )
            val rec = if (android.os.Build.VERSION.SDK_INT >= 31) {
                android.media.MediaRecorder(ctxRec)
            } else {
                @Suppress("DEPRECATION") android.media.MediaRecorder()
            }
            rec.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(
                android.media.MediaRecorder.OutputFormat.MPEG_4
            )
            rec.setAudioEncoder(
                android.media.MediaRecorder.AudioEncoder.AAC
            )
            rec.setOutputFile(file.absolutePath)
            rec.prepare(); rec.start()
            recorder = rec; recordFile = file
            recordSeconds = 0L
            recordState =
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .RecordState.RECORDING
        } catch (e: Exception) {
            recordState =
                id.sukiapps.hermes.domain.chat.ComposerCore
                    .RecordState.IDLE
            android.widget.Toast.makeText(
                ctxRec, "Mikrofon tidak bisa dipakai.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecorder() else {
            android.widget.Toast.makeText(
                ctxRec,
                "Izin mikrofon ditolak. Aktifkan di Pengaturan HP.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
    androidx.compose.runtime.LaunchedEffect(
        recordState ==
            id.sukiapps.hermes.domain.chat.ComposerCore
                .RecordState.RECORDING
    ) {
        if (recordState ==
            id.sukiapps.hermes.domain.chat.ComposerCore
                .RecordState.RECORDING
        ) {
            val start = System.currentTimeMillis()
            while (true) {
                kotlinx.coroutines.delay(200)
                recordSeconds =
                    (System.currentTimeMillis() - start) / 1000
                amplitude = try { recorder?.maxAmplitude ?: 0 }
                    catch (e: Exception) { 0 }
            }
        }
    }

    // v10: dictation via system recognizer (tanpa permission baru).
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val results = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val heard = results?.firstOrNull()?.trim().orEmpty()
        if (heard.isNotEmpty()) {
            val sep = if (input.isBlank()) "" else " "
            onInputChange(input + sep + heard)
        }
    }
    val micIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("id", "ID").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Bicara sekarang…")
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // code81: popup saran shortcut/mention dari mesin composer.
        if (suggestions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    suggestions.take(6).forEach { s ->
                        Text(
                            s,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onSuggestion(s) }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
        // code81: hitung token perkiraan + undo/redo, halus di atas kapsul.
        if (input.isNotBlank()) {
            val st = remember(input) {
                id.sukiapps.hermes.domain.chat.ComposerEngine.stats(input)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "≈" + st.tokens + " token · " + st.words + " kata · " +
                        st.chars + " karakter",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                if (canUndo) {
                    Text(
                        "Urungkan", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onUndo() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (canRedo) {
                    Text(
                        "Ulangi edit", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onRedo() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        // v10: strip reply-quote ala WhatsApp DI ATAS InputBar.
        if (replyDraft != null) {
            ReplyDraftStrip(
                draft = replyDraft,
                onCancel = onCancelReply
            )
        }

        if (recordState !=
            id.sukiapps.hermes.domain.chat.ComposerCore.RecordState.IDLE
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 10.dp, vertical = 6.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(10.dp)
                            .background(
                                MaterialTheme.colorScheme.error,
                                CircleShape
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        id.sukiapps.hermes.domain.chat.ComposerCore
                            .formatTimer(recordSeconds),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(10.dp))
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement =
                            Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(18) { i ->
                            val h = id.sukiapps.hermes.domain.chat
                                .ComposerCore.waveHeight(amplitude, i)
                            Box(
                                Modifier.width(3.dp)
                                    .height((4 + 24 * h).dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            stopRecorder()
                            recordFile?.delete(); recordFile = null
                            recordState = id.sukiapps.hermes.domain.chat
                                .ComposerCore.RecordState.IDLE
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Buang rekaman",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (recordState == id.sukiapps.hermes.domain.chat
                            .ComposerCore.RecordState.RECORDING
                    ) {
                        IconButton(
                            onClick = {
                                stopRecorder()
                                recordState =
                                    id.sukiapps.hermes.domain.chat
                                        .ComposerCore.RecordState.STOPPED
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Stop,
                                contentDescription = "Stop rekam",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                recordFile?.let { onVoiceRecorded(it) }
                                recordFile = null
                                recordState =
                                    id.sukiapps.hermes.domain.chat
                                        .ComposerCore.RecordState.IDLE
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "Kirim rekaman",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(
                1.dp,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.20f),
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                    )
                )
            ),
            modifier = Modifier.fillMaxWidth()
                .animateContentSize(
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioLowBouncy,
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                    )
                )
        ) {
            Row(
                modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                // + lampiran di DALAM pill kiri → menu opsi.
                IconButton(
                    onClick = { attachOpen = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Lampiran & aksi",
                        modifier = Modifier.size(HermesIcons.glyph),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = attachOpen,
                    onDismissRequest = { attachOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Galeri foto") },
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(HermesIcons.glyphSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { attachOpen = false; onPickImage() }
                    )
                    DropdownMenuItem(
                        text = { Text("Video") },
                        leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(HermesIcons.glyphSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { attachOpen = false; onPickVideo() }
                    )
                    DropdownMenuItem(
                        text = { Text("Kamera") },
                        leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(HermesIcons.glyphSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { attachOpen = false; onTakePhoto() }
                    )
                    DropdownMenuItem(
                        text = { Text("File / dokumen") },
                        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(HermesIcons.glyphSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { attachOpen = false; onPickDocument() }
                    )
                    DropdownMenuItem(
                        text = { Text("Ambil dari web") },
                        leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(HermesIcons.glyphSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { attachOpen = false; onWebFetch() }
                    )
                }
                var composerFocused by remember { mutableStateOf(false) }
                TextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp, max = 120.dp)
                        .onFocusChanged { composerFocused = it.isFocused },
                    placeholder = {
                        if (!composerFocused) {
                            Text(
                                "Tulis pesan…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    maxLines = 6,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = AppAccent
                    )
                )
                // Mic sembunyi saat merekam (satu kontrol suara saja).
                if (recordState == id.sukiapps.hermes.domain.chat
                        .ComposerCore.RecordState.IDLE
                ) IconButton(
                    onClick = {
                        if (androidx.core.content.ContextCompat
                                .checkSelfPermission(
                                    ctxRec,
                                    android.Manifest.permission.RECORD_AUDIO
                                ) == android.content.pm.PackageManager
                                .PERMISSION_GRANTED
                        ) startRecorder() else {
                            micPermLauncher.launch(
                                android.Manifest.permission.RECORD_AUDIO
                            )
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Rekam suara",
                        modifier = Modifier.size(HermesIcons.glyph),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // v7.4 tombol kirim/stop modern: lingkaran kompak 44dp,
                // gradasi aksen Hermes, ring progres halus saat bekerja,
                // stop rounded (bukan kotak kaku), morph kirim<->stop.
                // Mengetik saat streaming = tombol sela; kosong = stop.
                val showStop = isStreaming && input.isBlank()
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val reducedMotion = remember {
                    android.provider.Settings.Global.getFloat(
                        ctx.contentResolver,
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                    ) == 0f
                }
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isStreaming && !reducedMotion) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(39.dp),
                            strokeWidth = 2.dp,
                            color = AppAccent.copy(alpha = 0.55f),
                            trackColor = AppAccent.copy(alpha = 0.15f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(4.dp, CircleShape, clip = false)
                            .background(
                                brush = if (isStreaming || input.isNotBlank()) {
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(AppAccent, AppAccent.copy(alpha = 0.72f))
                                    )
                                } else {
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.onSurface
                                                .copy(alpha = 0.12f),
                                            MaterialTheme.colorScheme.onSurface
                                                .copy(alpha = 0.12f)
                                        )
                                    )
                                },
                                shape = CircleShape
                            )
                            .border(
                                if (showStop) 2.dp else 0.dp,
                                if (showStop) MaterialTheme.colorScheme.onSurface
                                else Color.Transparent,
                                CircleShape
                            )
                            .clickable(
                                enabled = isStreaming || input.isNotBlank()
                            ) {
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.LongPress
                                )
                                if (showStop) onStop() else onSend()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = showStop,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    (fadeIn(tween(160)) + scaleIn(tween(160)))
                                        .togetherWith(
                                            fadeOut(tween(120)) + scaleOut(tween(120))
                                        )
                                }
                            },
                            label = "send-stop-morph"
                        ) { stop ->
                            if (stop) {
                                // Stop rounded modern, label aksesibilitas.
                                Box(
                                    Modifier
                                        .size(15.dp)
                                        .background(
                                            Color.White,
                                            RoundedCornerShape(4.5.dp)
                                        )
                                        .semantics {
                                            contentDescription = "Hentikan"
                                        }
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = if (isStreaming) {
                                        "Sela / koreksi"
                                    } else "Kirim",
                                    modifier = Modifier.size(20.dp),
                                    tint = if (isStreaming || input.isNotBlank()) {
                                        Color.White
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * v10 — Strip preview reply DI ATAS InputBar: bg surface, border kiri
 * 3dp aksen, "[↩ Nama] [2 baris excerpt] [✕]".
 */
@Composable
private fun ReplyDraftStrip(
    draft: ReplyDraft,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 5.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Border kiri aksen 3dp.
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .heightIn(min = 40.dp)
                    .padding(start = 8.dp)
                    .background(AppAccent, RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Reply,
                        contentDescription = null,
                        modifier = Modifier.size(HermesIcons.glyphSmall),
                        tint = AppAccent
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                    text = draft.senderName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = draft.excerpt.ifBlank { "(pesan kosong)" },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Batalkan balasan",
                    modifier = Modifier.size(HermesIcons.glyphSmall),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
