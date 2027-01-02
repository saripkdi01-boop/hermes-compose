package id.sukiapps.hermes.ui.apps
import id.sukiapps.hermes.domain.Language as Lang

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.local.ArtifactEntity
import id.sukiapps.hermes.ui.theme.AppDanger
import id.sukiapps.hermes.util.FileUtil

/** Ikon file 40dp berdasarkan ekstensi. */
private fun iconFor(name: String): ImageVector {
    val e = name.substringAfterLast('.', "").lowercase()
    return when {
        e in listOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> Icons.Rounded.Image
        e in listOf("mp4", "mkv", "webm", "3gp", "mov") -> Icons.Rounded.Movie
        e in listOf("mp3", "wav", "ogg", "m4a", "flac", "aac") -> Icons.Rounded.Audiotrack
        else -> Icons.Rounded.Description
    }
}

private fun extLabel(a: ArtifactEntity): String {
    val e = a.name.substringAfterLast('.', "")
    return (if (e == a.name || e.isBlank()) {
        if (a.type == "media") "Media" else "Artefak"
    } else e).uppercase()
}

/**
 * v10 — Tab Apps: daftar Artefak & Media dengan segmented pill,
 * tambah file (+), dan menu Buka/Bagikan/Unduh/Hapus per file.
 */
@Composable
fun AppsScreen(vm: AppsViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf("artefak") }
    val items by vm.itemsFor(tab).collectAsStateWithLifecycle(initialValue = emptyList())
    val snackbar = remember { SnackbarHostState() }
    var deleting by remember { mutableStateOf<ArtifactEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { snackbar.showSnackbar(it) }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) vm.addFile(uri)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            // Segmented pill + tombol tambah.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(6.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        SegmentButton(
                            label = Lang.tr("Artefak"),
                            active = tab == "artefak",
                            onClick = { tab = "artefak" },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentButton(
                            label = Lang.tr("Media"),
                            active = tab == "media",
                            onClick = { tab = "media" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { picker.launch("*/*") },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = Lang.tr("Tambah file"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    id.sukiapps.hermes.ui.theme.HermesEmptyState(
                        title = Lang.tr("Belum ada file"),
                        message = Lang.tr("Artefak dan media hasil kerja Hermes akan berkumpul di sini."),
                        actionLabel = Lang.tr("Tambah file"),
                        onAction = { picker.launch("*/*") },
                        icon = Icons.Rounded.FolderOpen
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.id }) { a ->
                        ArtifactRow(
                            artifact = a,
                            onOpen = { vm.open(a) },
                            onShare = { vm.share(a) },
                            onDownload = { vm.download(a) },
                            onDelete = { deleting = a }
                        )
                    }
                }
            }
        }
    }

    deleting?.let { a ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(Lang.tr("Hapus file?")) },
            text = { Text("File \"${a.name}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(a.id)
                    deleting = null
                }) { Text(Lang.tr("Hapus"), color = AppDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}

@Composable
private fun SegmentButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(28.dp))
            .background(if (active) cs.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) cs.onSurface else cs.onSurfaceVariant
        )
    }
}

@Composable
private fun ArtifactRow(
    artifact: ArtifactEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            iconFor(artifact.name),
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artifact.name,
                fontSize = 16.sp,
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${extLabel(artifact)} · ${FileUtil.formatSize(artifact.size)}",
                fontSize = 13.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = Lang.tr("Aksi"),
                    tint = cs.onSurfaceVariant
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(Lang.tr("Buka")) },
                    onClick = { menuOpen = false; onOpen() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Bagikan")) },
                    onClick = { menuOpen = false; onShare() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Unduh")) },
                    onClick = { menuOpen = false; onDownload() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Hapus"), color = AppDanger) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}
