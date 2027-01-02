package id.sukiapps.hermes.ui.chat
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.border

import androidx.compose.foundation.background

import androidx.compose.ui.draw.shadow

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Forward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import id.sukiapps.hermes.ui.adaptive.Adaptive
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.ui.theme.AssistantBubbleShape
import id.sukiapps.hermes.ui.theme.UserBubbleShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v15 — Bubble ala Muse: pesan assistant FLAT dengan avatar bulat sparkle
 * di atas nama, pesan user dalam bubble hangat rata kanan (maksi 320dp).
 * Tekan lama → menu aksi (salin/edit/regenerate).
 *
 * 14.23 — kepadatan: padding bubble dipadatkan (user 16/10 → 12/8 dp,
 * kolom assistant 6 → 4 dp); area sentuh TIDAK dipadatkan (tombol aksi
 * tetap 32 dp seperti sebelumnya, tombol kirim/FAB 48 dp). Footer waktu
 * per bubble (HH:mm) dari [UiMessage.timestamp]; kutipan balasan,
 * lencana reaksi, kartu opsi, dan kotak metadata berkas dirender bila
 * datanya ada di pesan.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: UiMessage,
    isLastAssistant: Boolean,
    isSpeaking: Boolean,
    onSpeak: () -> Unit,
    onStopSpeak: () -> Unit,
    onCopy: () -> Unit = {},
    onEdit: () -> Unit = {},
    onRegenerate: () -> Unit = {},
    onJumpToReply: (Long) -> Unit = {},
    onOptionSelect: (String) -> Unit = {},
    // Dipulihkan 30 Des 2026: parameter yang dirujuk ChatScreen.
    topConnected: Boolean = false,
    bottomConnected: Boolean = false,
    highlighted: Boolean = false,
    quoteSenderName: String? = null,
    showSendError: Boolean = false,
    streamingCursor: Boolean = false,
    actionsVisible: Boolean = true,
    onRetry: () -> Unit = {},
    onReply: () -> Unit = {},
    onRemind: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRetrySend: () -> Unit = {},
    onQuoteTap: (Long) -> Unit = {},
    onReact: (String) -> Unit = {},
    onForward: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isUser = message.role == "user"
    val widthDp = LocalConfiguration.current.screenWidthDp
    var menuOpen by remember { mutableStateOf(false) }
    var selectOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    val timeLabel = remember(message.timestamp) {
        if (message.timestamp > 0L) {
            SimpleDateFormat("HH:mm", Locale("id", "ID")).format(
                Date(message.timestamp)
            )
        } else {
            null
        }
    }
    if (isUser) {
        // ---- Pesan user: bubble hangat rata kanan ----
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            if (message.replyToSnippet != null) {
                ReplyQuote(
                    snippet = message.replyToSnippet,
                    onJump = { message.replyToId?.let(onJumpToReply) },
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .widthIn(max = Adaptive.userBubbleMaxDp(widthDp).dp)
                )
                Spacer(Modifier.height(4.dp))
            }
            val userHasTable = message.content.lineSequence()
                .any { it.trim().startsWith("|") && it.trim().endsWith("|") }
            Box(
                modifier = Modifier
                    .padding(start = if (userHasTable) 8.dp else 36.dp)
                    .widthIn(
                        max = if (userHasTable) (widthDp - 16).dp
                        else Adaptive.userBubbleMaxDp(widthDp).dp
                    )
            ) {
                Column {
                    if (message.forwardedFrom != null) {
                        Text(
                            message.forwardedFrom,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                Box(
                    modifier = Modifier
                        .shadow(2.dp, UserBubbleShape, clip = false)
                        .clip(UserBubbleShape)
                        // Code77: warna solid — gradasi alpha code76
                        // meninggalkan garis horizontal samar di tengah teks.
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { menuOpen = true }
                        )
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        AttachmentSummary(message)
                        if (userHasTable) {
                            MarkdownText(
                                text = message.content,
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onDarkBubble = false,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(
                                text = id.sukiapps.hermes.util.TextWrap.breakLongTokens(
                                    message.content.replace(
                                        Regex("https?://([^/\\s]{1,60})[^\\s]{40,}"),
                                        "🔗 $1/…")),
                                softWrap = true,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (message.fileMeta != null) {
                            Spacer(Modifier.height(6.dp))
                            FileMetaBox(meta = message.fileMeta)
                        }
                        if (message.options != null) {
                            Spacer(Modifier.height(6.dp))
                            ChatOptionCard(
                                options = message.options,
                                selectedIndex = message.selectedOption,
                                onSelect = { onOptionSelect(message.options[it]) }
                            )
                        }
                    }
                }
                    }
                if (message.reaction != null) {
                    ReactionBadge(
                        reaction = message.reaction,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
            if (timeLabel != null) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp, top = 1.dp)
                )
            }
        }
    } else {
        // ---- Pesan assistant: flat ala Muse, tanpa bubble ----
        Surface(
            shape = AssistantBubbleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 2.dp,
            modifier = modifier
                .fillMaxWidth()
                .padding(end = Adaptive.assistantEndPaddingDp(widthDp).dp)
                .combinedClickable(onClick = {}, onLongClick = { menuOpen = true })
                .clip(AssistantBubbleShape)
        ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (!topConnected) Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Hermes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(2.dp))
            // 14.28 (penanda sumber): setiap balasan asisten berlabel
            // sumber — balasan chat (LLM) vs ringkasan agen (output tool).
            if (message.content.startsWith("🤖 Manus selesai:")) {
                Text(
                    text = assistantSourceLabel(message.content),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (message.content.contains("web_search gagal") ||
                message.content.contains("pengetahuan internal")) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        "Belum terverifikasi — pencarian web gagal",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(4.dp))
            if (message.replyToSnippet != null) {
                ReplyQuote(
                    snippet = message.replyToSnippet,
                    onJump = { message.replyToId?.let(onJumpToReply) }
                )
                Spacer(Modifier.height(4.dp))
            }
            if (message.forwardedFrom != null) {
                Text(
                    message.forwardedFrom,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AttachmentSummary(message)
            MarkdownText(
                text = message.content.removePrefix("[JEROUTER]\n").removePrefix("[JEROUTER]") +
                    if (streamingCursor) " ▍" else "",
                modifier = Modifier.fillMaxWidth()
            )
            if (message.fileMeta != null) {
                Spacer(Modifier.height(6.dp))
                FileMetaBox(meta = message.fileMeta)
            }
            if (message.options != null) {
                Spacer(Modifier.height(6.dp))
                ChatOptionCard(
                    options = message.options,
                    selectedIndex = message.selectedOption,
                    onSelect = { onOptionSelect(message.options[it]) }
                )
            }
            if (!streamingCursor && actionsVisible) {
            Spacer(Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (isSpeaking) onStopSpeak() else onSpeak() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.VolumeOff
                        else Icons.Rounded.VolumeUp,
                        contentDescription = if (isSpeaking) "Hentikan bacaan"
                        else "Bacakan pesan",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(message.content))
                        onCopy()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = Lang.tr("Salin jawaban"),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isLastAssistant) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = Lang.tr("Buat ulang jawaban"),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (message.reaction != null) {
                    Spacer(Modifier.weight(1f))
                    ReactionBadge(reaction = message.reaction)
                }
            }
            }
            if (timeLabel != null && !bottomConnected) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
        }
    }
    DropdownMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            id.sukiapps.hermes.domain.chat.MessageActionsCore
                .REACTIONS.forEach { emoji ->
                    Surface(
                        shape = CircleShape,
                        color = if (message.reaction == emoji)
                            MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(38.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    menuOpen = false; onReact(emoji)
                                },
                                onLongClick = {}
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(emoji)
                        }
                    }
                }
        }
        DropdownMenuItem(
            text = { Text(Lang.tr("Balas")) },
            leadingIcon = { Icon(Icons.Rounded.Reply, contentDescription = null) },
            onClick = { menuOpen = false; onReply() }
        )
        DropdownMenuItem(
            text = { Text(Lang.tr("Salin")) },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
            onClick = {
                menuOpen = false
                clipboard.setText(AnnotatedString(message.content))
                onCopy()
            }
        )
        DropdownMenuItem(
            text = { Text(Lang.tr("Pilih teks")) },
            leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null) },
            onClick = { menuOpen = false; selectOpen = true }
        )
        DropdownMenuItem(
            text = { Text(Lang.tr("Bagikan")) },
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = {
                menuOpen = false
                try {
                    val send = android.content.Intent(
                        android.content.Intent.ACTION_SEND
                    ).apply {
                        type = "text/plain"
                        putExtra(
                            android.content.Intent.EXTRA_TEXT,
                            message.content
                        )
                    }
                    ctx.startActivity(
                        android.content.Intent.createChooser(
                            send, "Bagikan pesan"
                        ).addFlags(
                            android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        )
                    )
                } catch (e: Exception) { }
            }
        )
        DropdownMenuItem(
            text = { Text(Lang.tr("Teruskan")) },
            leadingIcon = { Icon(Icons.Rounded.Forward, contentDescription = null) },
            onClick = { menuOpen = false; onForward() }
        )
        if (isUser) {
            DropdownMenuItem(
                text = { Text(Lang.tr("Edit & kirim ulang")) },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { menuOpen = false; onEdit() }
            )
            DropdownMenuItem(
                text = { Text(Lang.tr("Hapus")) },
                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                onClick = { menuOpen = false; deleteOpen = true }
            )
        }
        if (!isUser && isLastAssistant) {
            DropdownMenuItem(
                text = { Text(Lang.tr("Buat ulang jawaban")) },
                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                onClick = { menuOpen = false; onRegenerate() }
            )
        }
    }
    if (selectOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { selectOpen = false },
            title = { Text(Lang.tr("Pilih teks")) },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(message.content)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { selectOpen = false }
                ) { Text(Lang.tr("Tutup")) }
            }
        )
    }
    if (deleteOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(Lang.tr("Hapus pesan?")) },
            text = { Text(Lang.tr("Pesanmu ini akan dihapus dari percakapan.")) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { deleteOpen = false; onDelete() }
                ) { Text(Lang.tr("Hapus")) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { deleteOpen = false }
                ) { Text(Lang.tr("Batal")) }
            }
        )
    }
}

@Composable
private fun AttachmentSummary(message: UiMessage) {
    if (message.attachmentSummary == null) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = message.attachmentSummary,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
    }
    Spacer(Modifier.height(6.dp))
}
/* akhir MessageBubble */
