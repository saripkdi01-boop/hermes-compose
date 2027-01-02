package id.sukiapps.hermes.ui.agent
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import id.sukiapps.hermes.data.agent.AgentFiles
import id.sukiapps.hermes.navigation.Nav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v10 — Layar Agen: modal full-screen profil agen (gaya kartu identitas).
 *
 * Header: tombol ✕, avatar 132dp (custom via galeri / fallback ikon),
 * nama, status (aktivitas terakhir <5 mnt atau status default), tombol
 * share. Di bawahnya segmented pill 5 tab dengan crossfade 150ms.
 */
@Composable
fun AgentScreen(
    onClose: () -> Unit,
    onOpenConversation: (Long) -> Unit,
    onNavigate: (String) -> Unit,
    vm: AgentScreenViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val prefs = vm.prefs
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }

    BackHandler(onBack = onClose)

    // --- Header state ---
    var avatarRev by remember { mutableIntStateOf(0) }
    val avatarPath = remember(avatarRev) { prefs.avatarPath }
    var avatarBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var identityName by remember { mutableStateOf(prefs.identityName) }
    var statusLine by remember { mutableStateOf("") }

    LaunchedEffect(avatarPath) {
        avatarBitmap = loadAvatarBitmap(avatarPath)
    }
    LaunchedEffect(Unit) {
        identityName = prefs.identityName.ifBlank { "Hermes" }
        statusLine = withContext(Dispatchers.IO) {
            val latest = runCatching { vm.logger.latest() }.getOrNull()
            val recent = latest != null &&
                System.currentTimeMillis() - latest.createdAt < 5 * 60 * 1000
            if (recent) {
                latest!!.snippet.ifBlank { latest.title }
            } else {
                prefs.identityStatus.ifBlank { "Siap membantu" }
            }
        }
    }

    val avatarPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val out = File(ctx.filesDir, "avatar.jpg")
                            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                                out.outputStream().use { o -> ins.copyTo(o) }
                            }
                            prefs.avatarPath = out.absolutePath
                        }
                    }
                    avatarRev++
                }
            }
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // --- Baris atas: ✕ kiri, share kanan ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundButton(icon = Icons.Filled.Close, desc = "Tutup", onClick = onClose)
            RoundButton(
                icon = Icons.Filled.Share,
                desc = "Bagikan identitas",
                onClick = { scope.launch { shareIdentity(ctx, vm) } }
            )
        }

        Spacer(Modifier.height(8.dp))

        // --- Avatar + badge pensil ---
        Box(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bmp = avatarBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = Lang.tr("Avatar agen"),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = Lang.tr("Avatar bawaan"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(72.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { avatarPicker.launch("image/*") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = Lang.tr("Ganti avatar"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = identityName,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = statusLine,
            fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 32.dp),
            maxLines = 2
        )

        Spacer(Modifier.height(16.dp))

        // --- Segmented pill 5 tab ---
        SegmentedTabs(selected = tab, onSelect = { tab = it })

        Spacer(Modifier.height(16.dp))

        // --- Konten tab (crossfade 150ms), scroll mandiri per tab ---
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                },
                label = Lang.tr("agent_tab")
            ) { t ->
                when (t) {
                    0 -> ActivityTab(vm = vm, onOpenConversation = onOpenConversation)
                    1 -> ApprovalsTab(vm = vm)
                    2 -> SystemTab(vm = vm)
                    3 -> RemindersTab(vm = vm)
                    else -> IdentityTab(vm = vm, onNavigate = onNavigate)
                }
            }
        }
    }
}

/** Tombol bulat 56dp bg kartu. */
@Composable
private fun RoundButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }
}

private val TAB_ICONS = listOf(
    Icons.Filled.List,
    Icons.Filled.VerifiedUser,
    Icons.Filled.DesktopWindows,
    Icons.Filled.AccessTime,
    Icons.Filled.Fingerprint
)

/**
 * Segmented pill: container penuh bg kartu, tinggi 56dp, gutter 16dp,
 * padding 6dp. Tab aktif = pill bg onSurface 12% (deviasi dari #3A3A3C —
 * tidak ada tokennya; surfaceVariant (#2C2C2E) sama dengan container
 * sehingga tidak terlihat).
 */
@Composable
private fun SegmentedTabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TAB_ICONS.forEachIndexed { i, icon ->
            val active = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                        else Color.Transparent
                    )
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = "Tab ${i + 1}",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private suspend fun loadAvatarBitmap(path: String): Bitmap? =
    withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }

/** Bagikan kartu identitas sebagai teks: nama, status, 3 baris soul, tgl memory. */
private suspend fun shareIdentity(ctx: android.content.Context, vm: AgentScreenViewModel) {
    val soul = withContext(Dispatchers.IO) {
        runCatching { AgentFiles.read(ctx, AgentFiles.SOUL) }.getOrDefault("")
    }
    val soulLines = soul.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3)
    val memEdited = withContext(Dispatchers.IO) {
        runCatching { vm.versions.editedAt(AgentFiles.MEMORY) }.getOrNull()
    }
    val memDate = if (memEdited != null && memEdited > 0) {
        SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(Date(memEdited))
    } else {
        "—"
    }
    val name = vm.prefs.identityName.ifBlank { "Hermes" }
    val status = vm.prefs.identityStatus.ifBlank { "Siap membantu" }
    val text = buildString {
        appendLine("🤖 $name")
        appendLine(status)
        appendLine()
        soulLines.forEach { appendLine(it) }
        append("Memory diubah: $memDate")
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(intent, "Bagikan identitas")
    if (ctx !is android.app.Activity) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    ctx.startActivity(chooser)
}

/** Route SoulScreen satu file — didaftarkan induk: composable("soul/{file}"). */
fun soulFileRoute(fileName: String): String = "${Nav.SOUL}/$fileName"
