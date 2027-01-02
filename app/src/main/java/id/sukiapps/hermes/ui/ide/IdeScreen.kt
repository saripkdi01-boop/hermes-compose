package id.sukiapps.hermes.ui.ide
import id.sukiapps.hermes.domain.Language as Lang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.local.IdeaEntity
import id.sukiapps.hermes.ui.theme.AppDanger
import kotlin.math.abs

private val EMOJIS = listOf("💡", "🚀", "🎯", "⚙️", "🌱", "📚", "💰", "🎨")

/** Emoji deterministik dari id ide. */
private fun emojiFor(id: Long): String = EMOJIS[(abs(id) % EMOJIS.size).toInt()]

/**
 * v10 — Tab Ide: daftar ide, tambah manual, generate dari obrolan (AI),
 * detail dengan aksi kirim ke chat.
 */
@Composable
fun IdeScreen(
    onSendToChat: (text: String, send: Boolean) -> Unit,
    vm: IdeViewModel = hiltViewModel()
) {
    val ideas by vm.ideas.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAdd by remember { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { snackbar.showSnackbar(it) }
    }

    val selected = ideas.find { it.id == selectedId }
    BackHandler(enabled = selectedId != null) { selectedId = null }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
        if (selected != null) {
            IdeaDetail(
                idea = selected,
                modifier = Modifier.padding(pad),
                onSendToChat = onSendToChat,
                onDelete = {
                    vm.delete(selected.id)
                    selectedId = null
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                // Code89 item 20: header center sticky pola Kabar.
                Box(modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = id.sukiapps.hermes.domain.Language.t("Ide","Ideas","विचार"),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Text(
                            text = if (ideas.isEmpty())
                                "Tulis \"ide: …\" di chat, ide masuk sini"
                            else "${ideas.size} ide tersimpan · sinkron chat",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    IconButton(
                        onClick = { showAdd = true },
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = Lang.tr("Tambah ide"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = { vm.generate() },
                    enabled = !generating,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    if (generating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(Lang.tr("Membuat ide…"))
                    } else {
                        Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(Lang.tr("Buat dari obrolan"), fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (ideas.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        id.sukiapps.hermes.ui.theme.HermesEmptyState(
                            title = Lang.tr("Belum ada ide"),
                            message = Lang.tr("Tangkap ide pertama Kapten, atau minta Hermes menggali dari obrolan."),
                            actionLabel = Lang.tr("Buat ide"),
                            onAction = { showAdd = true },
                            icon = androidx.compose.material.icons.Icons.Rounded.Lightbulb
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(ideas, key = { it.id }) { idea ->
                            IdeaRow(
                                idea = idea,
                                onClick = { selectedId = idea.id }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddIdeaDialog(
            onDismiss = { showAdd = false },
            onSave = { title, body ->
                vm.add(title, body)
                showAdd = false
            }
        )
    }
}

@Composable
private fun IdeaRow(idea: IdeaEntity, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = emojiFor(idea.id), fontSize = 28.sp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = idea.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (idea.body.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = idea.body,
                    fontSize = 15.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant
        )
    }
}

@Composable
private fun IdeaDetail(
    idea: IdeaEntity,
    modifier: Modifier = Modifier,
    onSendToChat: (text: String, send: Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var confirmDelete by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = emojiFor(idea.id), fontSize = 32.sp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = idea.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = cs.onBackground
                )
                Text(
                    text = if (idea.source == "ai") "Dari obrolan AI" else "Dibuat manual",
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant
                )
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = Lang.tr("Hapus ide"),
                    tint = AppDanger
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = idea.body.ifBlank { "Tidak ada isi." },
            fontSize = 16.sp,
            color = cs.onSurface
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { onSendToChat("Jalankan ide ini:\n\n${idea.body}", true) },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(Lang.tr("Jalankan sekarang"))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onSendToChat(idea.body, false) },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(Lang.tr("Kirim ke chat"))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(Lang.tr("Hapus ide?")) },
            text = { Text("Ide \"${idea.title}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(Lang.tr("Hapus"), color = AppDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}

@Composable
private fun AddIdeaDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Ide baru"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(Lang.tr("Judul")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(Lang.tr("Isi")) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, body) },
                enabled = title.isNotBlank()
            ) { Text(Lang.tr("Simpan")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Batal")) }
        }
    )
}
