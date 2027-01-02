package id.sukiapps.hermes.ui.sasaran
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.local.GoalEntity
import id.sukiapps.hermes.ui.theme.AppAccent
import id.sukiapps.hermes.ui.theme.AppDanger
import id.sukiapps.hermes.ui.theme.AppGreen
import kotlinx.coroutines.delay

private const val PAGE_SIZE = 4

private val CATEGORIES: List<Pair<String, ImageVector>> = listOf(
    "Kesehatan" to Icons.Filled.Favorite,
    "Hubungan" to Icons.Filled.People,
    "Keuangan" to Icons.Filled.AttachMoney,
    "Karier" to Icons.Filled.Work,
    "Minat" to Icons.Filled.Palette,
    "Produktivitas" to Icons.Filled.Laptop,
    "Hal lain" to Icons.Filled.DonutLarge
)

/** Warna dot & nama grup: Pelacakan=hijau, Sasaran=aksen, Ditunda=sekunder. */
@Composable
private fun groupColor(name: String): Color = when (name) {
    "Pelacakan" -> AppGreen
    "Ditunda" -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> AppAccent // "Sasaran" & grup lain
}

/**
 * v10 — Tab Sasaran: daftar target per grup dengan checkbox, menu aksi
 * (edit/pindah/tunda/hapus), dan kartu "Buat sasaran" berkategori.
 */
@Composable
fun SasaranScreen(vm: SasaranViewModel = hiltViewModel()) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var addTo by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<GoalEntity?>(null) }
    var moving by remember { mutableStateOf<GoalEntity?>(null) }
    var deleting by remember { mutableStateOf<GoalEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
        LazyColumn(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize(),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Text(
                    text = "Sasaran",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
            groups.forEach { group ->
                if (group.items.isNotEmpty()) {
                    item(key = "header-${group.name}") {
                        GroupHeader(
                            name = group.name,
                            onAdd = { addTo = group.name }
                        )
                    }
                    item(key = "list-${group.name}") {
                        GroupItems(
                            group = group,
                            onToggle = vm::toggle,
                            onEdit = { editing = it },
                            onMove = { moving = it },
                            onSnooze = { vm.snooze(it.id) },
                            onDelete = { deleting = it }
                        )
                    }
                    item(key = "gap-${group.name}") {
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
            item(key = "buat-sasaran") {
                CreateGoalCard(onPick = { addTo = it })
            }
        }
    }

    addTo?.let { group ->
        GoalFormDialog(
            title = Lang.tr("Sasaran baru"),
            initialTitle = "",
            initialNote = "",
            initialGroup = group,
            onDismiss = { addTo = null },
            onSave = { t, n, g ->
                vm.add(t, n, g)
                addTo = null
            }
        )
    }
    editing?.let { goal ->
        GoalFormDialog(
            title = Lang.tr("Ubah sasaran"),
            initialTitle = goal.title,
            initialNote = goal.note,
            initialGroup = goal.group,
            onDismiss = { editing = null },
            onSave = { t, n, g ->
                vm.edit(goal.id, t, n, g)
                editing = null
            }
        )
    }
    moving?.let { goal ->
        MoveGroupDialog(
            initial = goal.group,
            onDismiss = { moving = null },
            onSave = { g ->
                vm.move(goal.id, g)
                moving = null
            }
        )
    }
    deleting?.let { goal ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(Lang.tr("Hapus sasaran?")) },
            text = { Text("Sasaran \"${goal.title}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(goal.id)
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
private fun GroupHeader(name: String, onAdd: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(groupColor(name))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = groupColor(name),
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onAdd) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "Tambah ke $name",
                tint = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupItems(
    group: GoalGroup,
    onToggle: (Long, Boolean) -> Unit,
    onEdit: (GoalEntity) -> Unit,
    onMove: (GoalEntity) -> Unit,
    onSnooze: (GoalEntity) -> Unit,
    onDelete: (GoalEntity) -> Unit
) {
    var expanded by remember(group.name) { mutableStateOf(false) }
    val visible = if (expanded) group.items else group.items.take(PAGE_SIZE)
    Column {
        visible.forEach { goal ->
            GoalRow(
                goal = goal,
                onToggle = { onToggle(goal.id, !goal.done) },
                onEdit = { onEdit(goal) },
                onMove = { onMove(goal) },
                onSnooze = { onSnooze(goal) },
                onDelete = { onDelete(goal) }
            )
        }
        if (group.items.size > PAGE_SIZE) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.padding(start = 40.dp)
            ) {
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (expanded) "Tampilkan lebih sedikit" else "Tampilkan selengkapnya",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GoalRow(
    goal: GoalEntity,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onSnooze: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    // Judul dicoret 200ms setelah dicentang.
    var struck by remember(goal.id, goal.done) { mutableStateOf(goal.done) }
    LaunchedEffect(goal.done) {
        if (goal.done) {
            delay(200)
            struck = true
        } else {
            struck = false
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GoalCheck(checked = goal.done, onToggle = onToggle)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = goal.title,
                fontSize = 16.sp,
                color = if (struck) cs.onSurfaceVariant else cs.onBackground,
                textDecoration = if (struck) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (goal.note.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = goal.note,
                    fontSize = 15.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = Lang.tr("Aksi"),
                    tint = cs.onSurfaceVariant
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(Lang.tr("Ubah")) },
                    onClick = { menuOpen = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Pindah grup")) },
                    onClick = { menuOpen = false; onMove() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Tunda")) },
                    onClick = { menuOpen = false; onSnooze() }
                )
                DropdownMenuItem(
                    text = { Text(Lang.tr("Hapus"), color = AppDanger) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}

/** Checkbox kotak membulat 28dp: border sekunder / terisi hijau + centang. */
@Composable
private fun GoalCheck(checked: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) AppGreen else Color.Transparent)
            .border(
                2.dp,
                if (checked) AppGreen else cs.onSurfaceVariant,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = cs.onPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CreateGoalCard(onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = "Buat sasaran",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            CATEGORIES.forEach { (name, icon) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = name,
                        fontSize = 16.sp,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onPick(name) }) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "Buat sasaran $name",
                            tint = cs.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun GoalFormDialog(
    title: String,
    initialTitle: String,
    initialNote: String,
    initialGroup: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var t by remember { mutableStateOf(initialTitle) }
    var n by remember { mutableStateOf(initialNote) }
    var g by remember { mutableStateOf(initialGroup) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = t,
                    onValueChange = { t = it },
                    label = { Text(Lang.tr("Judul")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = n,
                    onValueChange = { n = it },
                    label = { Text(Lang.tr("Catatan")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = g,
                    onValueChange = { g = it },
                    label = { Text(Lang.tr("Grup")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(t, n, g) },
                enabled = t.isNotBlank()
            ) { Text(Lang.tr("Simpan")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Batal")) }
        }
    )
}

@Composable
private fun MoveGroupDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var g by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Pindah grup"), fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = g,
                onValueChange = { g = it },
                label = { Text(Lang.tr("Nama grup")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(g) },
                enabled = g.isNotBlank()
            ) { Text(Lang.tr("Pindahkan")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Batal")) }
        }
    )
}
