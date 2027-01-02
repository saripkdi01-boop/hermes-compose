package id.sukiapps.hermes.ui.history
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.local.ConversationEntity
import id.sukiapps.hermes.ui.theme.HermesIcons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Drawer kiri: daftar percakapan (pinned/archived/search).
 * Tekan lama → rename/pin/archive/delete (+konfirmasi hapus).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DrawerContent(
    onSelect: (Long) -> Unit,
    onNewChat: () -> Unit,
    onOpenAktivitas: () -> Unit,
    onOpenMintaFitur: () -> Unit,
    onOpenAudit: () -> Unit,
    // v10: Pengaturan pindah ke drawer (top bar chat mengikuti spek v10).
    onOpenSettings: () -> Unit,
    vm: HistoryViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val conversations by vm.conversations.collectAsState(initial = emptyList())

    var menuFor by remember { mutableStateOf<ConversationEntity?>(null) }
    var renaming by remember { mutableStateOf<ConversationEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    // NOTE: menuFor dipakai di dalam item (di-anchor ke Box item).

    ModalDrawerSheet(
        modifier = Modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(HermesIcons.touchTarget)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(HermesIcons.glyph),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(HermesIcons.iconTextGap))
                Text(
                    text = "Riwayat Chat",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onNewChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Icon(
                    Icons.Filled.AddComment,
                    contentDescription = null,
                    modifier = Modifier.size(HermesIcons.glyph)
                )
                Spacer(Modifier.width(HermesIcons.iconTextGap))
                Text(Lang.tr("Chat baru"))
            }
            Spacer(Modifier.height(8.dp))
            DrawerMenuItem(
                label = Lang.tr("Aktivitas"),
                icon = Icons.Filled.Checklist,
                onClick = onOpenAktivitas
            )
            DrawerMenuItem(
                label = Lang.tr("Minta Fitur"),
                icon = Icons.Filled.Build,
                onClick = onOpenMintaFitur
            )
            DrawerMenuItem(
                label = Lang.tr("Riwayat Izin"),
                icon = Icons.Filled.History,
                onClick = onOpenAudit
            )
            DrawerMenuItem(
                label = Lang.tr("Pengaturan"),
                icon = Icons.Filled.Settings,
                onClick = onOpenSettings
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                placeholder = { Text(Lang.tr("Cari percakapan…")) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(HermesIcons.glyph),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !state.showArchived,
                    onClick = { vm.setShowArchived(false) },
                    label = { Text(Lang.tr("Aktif")) }
                )
                FilterChip(
                    selected = state.showArchived,
                    onClick = { vm.setShowArchived(true) },
                    label = { Text(Lang.tr("Arsip")) }
                )
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp)
        ) {
            items(conversations, key = { it.id }) { c ->
                val active = c.id == state.activeId
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onSelect(c.id) },
                                onLongClick = { menuFor = c }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 10.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (c.pinned) {
                                        Icon(
                                            Icons.Filled.PushPin,
                                            contentDescription = Lang.tr("Disematkan"),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = c.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = SimpleDateFormat(
                                        "d MMM yyyy HH:mm",
                                        Locale("id", "ID")
                                    ).format(Date(c.updatedAt)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    // Menu tekan-lama, di-anchor ke item ini.
                    if (menuFor?.id == c.id) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = { menuFor = null }
                        ) {
                            DropdownMenuItem(
                                text = { Text(Lang.tr("Ganti nama")) },
                                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                onClick = {
                                    renaming = c
                                    renameText = c.title
                                    menuFor = null
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (c.pinned) "Lepas sematan" else "Sematkan") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                                onClick = { vm.togglePin(c); menuFor = null }
                            )
                            DropdownMenuItem(
                                text = { Text(if (c.archived) "Keluarkan dari arsip" else "Arsipkan") },
                                leadingIcon = {
                                    Icon(
                                        if (c.archived) Icons.Filled.Unarchive
                                        else Icons.Filled.Archive,
                                        null
                                    )
                                },
                                onClick = { vm.toggleArchive(c); menuFor = null }
                            )
                            DropdownMenuItem(
                                text = { Text(Lang.tr("Hapus")) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { deleting = c; menuFor = null }
                            )
                        }
                    }
                }
            }
            if (conversations.isEmpty()) {
                item {
                    Text(
                        text = if (state.query.isBlank()) "Belum ada percakapan."
                        else "Tidak ditemukan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    // Dialog ganti nama.
    renaming?.let { c ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(Lang.tr("Ganti nama")) },
            text = {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.rename(c.id, renameText)
                    renaming = null
                }) { Text(Lang.tr("Simpan")) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }

    // Konfirmasi hapus.
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(Lang.tr("Hapus percakapan?")) },
            text = { Text("\"${c.title}\" dan seluruh pesannya akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(c.id)
                    deleting = null
                }) { Text(Lang.tr("Hapus")) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}


/** Item menu drawer seragam: pill sama, tinggi sama, spacing sama. */
@Composable
private fun DrawerMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(HermesIcons.glyph),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(HermesIcons.iconTextGap))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
