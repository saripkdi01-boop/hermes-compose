package id.sukiapps.hermes.ui.agent
import id.sukiapps.hermes.domain.Language as Lang

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.content.IntentFilter
import android.os.StatFs
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.agent.ActivityLogger
import id.sukiapps.hermes.data.agent.AgentFiles
import id.sukiapps.hermes.data.local.AgentActivityEntity
import id.sukiapps.hermes.data.local.ApprovalEntity
import id.sukiapps.hermes.data.local.ReminderEntity
import id.sukiapps.hermes.navigation.Nav
import id.sukiapps.hermes.util.Markdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val ID_LOCALE = Locale("id", "ID")

// ------------------------------------------------------------------
// Helper waktu relatif (Bahasa Indonesia)
// ------------------------------------------------------------------

private fun dayKey(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

/** "x mnt lalu" — dipakai tab Aktivitas. */
private fun relativeShort(ms: Long, now: Long = System.currentTimeMillis()): String {
    val d = now - ms
    if (d < 60_000) return "baru saja"
    val m = d / 60_000
    if (m < 60) return "$m mnt lalu"
    val h = m / 60
    if (h < 24) return "$h jam yang lalu"
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    cal.add(Calendar.DAY_OF_YEAR, -1)
    if (dayKey(ms) == dayKey(cal.timeInMillis)) return "Kemarin"
    return SimpleDateFormat("d MMM yyyy", ID_LOCALE).format(Date(ms))
}

/** "x menit/jam yang lalu", "Kemarin", else "d MMM yyyy" — tab Persetujuan. */
private fun relativeLong(ms: Long, now: Long = System.currentTimeMillis()): String {
    val d = now - ms
    if (d < 60_000) return "baru saja"
    val m = d / 60_000
    if (m < 60) return "$m menit yang lalu"
    val h = m / 60
    if (dayKey(ms) == dayKey(now)) return "$h jam yang lalu"
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    cal.add(Calendar.DAY_OF_YEAR, -1)
    if (dayKey(ms) == dayKey(cal.timeInMillis)) return "Kemarin"
    return SimpleDateFormat("d MMM yyyy", ID_LOCALE).format(Date(ms))
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        fontSize = 15.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

// ------------------------------------------------------------------
// ① TAB AKTIVITAS
// ------------------------------------------------------------------

@Composable
fun ActivityTab(
    vm: AgentScreenViewModel,
    onOpenConversation: (Long) -> Unit
) {
    val items by vm.logger.recent(50)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        SectionTitle("Hari ini")
        if (items.isEmpty()) {
            EmptyHint("Belum ada aktivitas tercatat.")
        }
        items.forEach { a ->
            ActivityRow(
                a = a,
                onTap = { a.refId?.let(onOpenConversation) }
            )
        }
    }
}

@Composable
private fun ActivityRow(a: AgentActivityEntity, onTap: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = a.refId != null, onClick = onTap)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActivityIcon(icon = a.icon, status = a.status)
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = a.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (a.snippet.isNotBlank()) {
                Text(
                    text = a.snippet,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = relativeShort(a.createdAt),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (a.refId != null) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = Lang.tr("Buka"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Mapping ikon aktivitas. Konektor (github/termux/telegram/upin) =
 * rounded-square bg surfaceVariant + ikon Code/Terminal/Send/Chat
 * (deviasi: spec minta bg #4A4A6A — tidak ada tokennya).
 */
@Composable
private fun ActivityIcon(icon: String, status: String) {
    val key = icon.lowercase()
    val rounded = key in setOf("github", "termux", "telegram", "upin")
    val shape = if (rounded) RoundedCornerShape(12.dp) else CircleShape
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when {
            status == ActivityLogger.STATUS_RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurface
            )

            key == "chat" -> ActIcon(Icons.Filled.Chat)
            key == "memory" -> ActIcon(Icons.Filled.Psychology)
            key == "goal" -> ActIcon(Icons.Filled.Flag)
            key == "model" -> ActIcon(Icons.Filled.Tune)
            key == "github" -> ActIcon(Icons.Filled.Code)
            key == "termux" -> ActIcon(Icons.Filled.Terminal)
            key == "telegram" -> ActIcon(Icons.Filled.Send)
            key == "upin" -> ActIcon(Icons.Filled.Chat)
            else -> ActIcon(Icons.Filled.Info)
        }
    }
}

@Composable
private fun ActIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(22.dp)
    )
}

// ------------------------------------------------------------------
// ② TAB PERSETUJUAN
// ------------------------------------------------------------------

@Composable
fun ApprovalsTab(vm: AgentScreenViewModel) {
    val all by vm.approvals.approvals()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("Semua", "Termux", "GitHub", "Telegram")
    val items = remember(all, filter) {
        when (filter) {
            1 -> all.filter { it.connector.equals("Termux", ignoreCase = true) }
            2 -> all.filter { it.connector.equals("GitHub", ignoreCase = true) }
            3 -> all.filter { it.connector.equals("Telegram", ignoreCase = true) }
            else -> all
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        SectionTitle("Riwayat persetujuan")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            labels.forEachIndexed { i, label ->
                FilterChipText(
                    label = label,
                    selected = filter == i,
                    onClick = { filter = i }
                )
            }
        }
        if (items.isEmpty()) {
            EmptyHint("Belum ada riwayat persetujuan.")
        }
        items.forEach { ApprovalRow(it) }
    }
}

@Composable
private fun FilterChipText(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ApprovalRow(a: ApprovalEntity) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (a.connector.equals("GitHub", ignoreCase = true)) {
            // Deviasi: "GH" teks (bukan logo GitHub), bg putih/teks hitam
            // hardcoded sesuai spec visual.
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "GH",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = a.connector.take(1).uppercase(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = a.action,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (a.detail.isNotBlank()) {
                Text(
                    text = a.detail,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val (statusText, statusColor) = when (a.status.lowercase()) {
                "denied" -> "Ditolak" to MaterialTheme.colorScheme.error
                // Deviasi: spec minta kuning #FF9F0A untuk "Menunggu" —
                // tidak ada tokennya; pakai aksen biru.
                "pending" -> "Menunggu" to id.sukiapps.hermes.ui.theme.AppAccent
                else -> "Diizinkan" to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = "$statusText · ${relativeLong(a.createdAt)}",
                fontSize = 14.sp,
                color = statusColor
            )
        }
    }
}

// ------------------------------------------------------------------
// ③ TAB SISTEM
// ------------------------------------------------------------------

@Composable
fun SystemTab(vm: AgentScreenViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DeviceCard(vm)
        ServerCard(vm)
        QuotaCard(vm)
    }
}

@Composable
private fun SysCard(
    title: String,
    loading: Boolean,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = Lang.tr("Muat ulang"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SysRow(label: String, value: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        value()
    }
}

@Composable
private fun SysText(value: String) {
    Text(
        text = value,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface
    )
}

private data class DeviceInfo(
    val battery: String,
    val network: String,
    val storage: String
)

@Composable
private fun DeviceCard(vm: AgentScreenViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(DeviceInfo("—", "—", "—")) }

    fun load() {
        scope.launch {
            loading = true
            info = withContext(Dispatchers.IO) {
                DeviceInfo(
                    battery = readBattery(ctx)?.let { "$it%" } ?: "—",
                    network = readNetwork(ctx),
                    storage = "Tersisa ${readStorage(ctx)}"
                )
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    SysCard(title = Lang.tr("Perangkat"), loading = loading, onRefresh = ::load) {
        SysRow("Baterai") { SysText(info.battery) }
        SysRow("Jaringan") { SysText(info.network) }
        SysRow("Penyimpanan") { SysText(info.storage) }
    }
}

private fun readBattery(ctx: Context): Int? {
    return try {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) (level * 100 / scale) else null
    } catch (e: Exception) {
        null
    }
}

private fun readNetwork(ctx: Context): String {
    return try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Tidak ada"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Seluler"
            else -> "Terhubung"
        }
    } catch (e: Exception) {
        "Tidak ada"
    }
}

private fun readStorage(ctx: Context): String {
    return try {
        formatBytes(StatFs(ctx.filesDir.path).availableBytes)
    } catch (e: Exception) {
        "—"
    }
}

private fun formatBytes(b: Long): String =
    if (b >= 1_073_741_824L) "%.1f GB".format(ID_LOCALE, b / 1_073_741_824.0)
    else "%.0f MB".format(ID_LOCALE, b / 1_048_576.0)

private data class CheckResult(val ok: Boolean, val ms: Long)

@Composable
private fun ServerCard(vm: AgentScreenViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var jerouter by remember { mutableStateOf<CheckResult?>(null) }
    var museVm by remember { mutableStateOf<CheckResult?>(null) }
    var lastSeen by remember { mutableStateOf(0L) }

    fun load() {
        scope.launch {
            loading = true
            val baseUrl = vm.prefs.baseUrl
            val jr = withContext(Dispatchers.IO) { checkJerouter(baseUrl) }
            val v = withContext(Dispatchers.IO) { checkMuseVm() }
            if (v.ok) {
                vm.agentSys.edit()
                    .putLong("vm_last_seen", System.currentTimeMillis()).apply()
            }
            jerouter = jr
            museVm = v
            lastSeen = vm.agentSys.getLong("vm_last_seen", 0L)
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    SysCard(title = Lang.tr("Server"), loading = loading, onRefresh = ::load) {
        SysRow("Jerouter") { ServerStatus(jerouter) }
        SysRow("muse-vm") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(museVm?.ok)
                Spacer(Modifier.size(8.dp))
                SysText(if (museVm == null) "—" else if (museVm!!.ok) "Hidup" else "Mati")
            }
        }
        SysRow("Terakhir terhubung") {
            SysText(if (lastSeen > 0) relativeLong(lastSeen) else "—")
        }
    }
}

@Composable
private fun ServerStatus(r: CheckResult?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(r?.ok)
        Spacer(Modifier.size(8.dp))
        SysText(
            when {
                r == null -> "—"
                r.ok -> "OK · ${r.ms} ms"
                else -> "Gagal"
            }
        )
    }
}

@Composable
private fun StatusDot(ok: Boolean?) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(
                when (ok) {
                    true -> MaterialTheme.colorScheme.secondary
                    false -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
    )
}

/** HEAD ke baseUrl dengan client lokal baru (tanpa auth), timeout 5 dtk. */
@Suppress("SuspiciousIndentation")
private fun checkJerouter(baseUrl: String): CheckResult {
    val t0 = SystemClock.elapsedRealtime()
    return try {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        client.newCall(Request.Builder().url(baseUrl).head().build())
            .execute().use { CheckResult(true, SystemClock.elapsedRealtime() - t0) }
    } catch (e: Exception) {
        CheckResult(false, SystemClock.elapsedRealtime() - t0)
    }
}

/** Cek TCP 127.0.0.1:8766 — TANPA memanggil endpoint chat. */
private fun checkMuseVm(): CheckResult {
    val t0 = SystemClock.elapsedRealtime()
    return try {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", 8766), 3000)
        }
        CheckResult(true, SystemClock.elapsedRealtime() - t0)
    } catch (e: Exception) {
        CheckResult(false, SystemClock.elapsedRealtime() - t0)
    }
}

@Composable
private fun QuotaCard(vm: AgentScreenViewModel) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var msgCount by remember { mutableStateOf(0) }
    var tokens by remember { mutableStateOf(0) }

    fun load() {
        scope.launch {
            loading = true
            val midnight = LocalDate.now()
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli()
            val (c, t) = withContext(Dispatchers.IO) {
                val count = runCatching { vm.dao.messageCountSince(midnight) }
                    .getOrDefault(0)
                val contents = runCatching { vm.dao.messageContentsSince(midnight) }
                    .getOrDefault(emptyList())
                count to contents.sumOf { Markdown.estimateTokens(it) }
            }
            msgCount = c
            tokens = t
            loading = false
        }
    }
    // Cache per buka tab: LaunchedEffect sekali.
    LaunchedEffect(Unit) { load() }

    SysCard(title = Lang.tr("Kuota AI"), loading = loading, onRefresh = ::load) {
        SysRow("Pesan hari ini") { SysText("$msgCount pesan") }
        SysRow("Estimasi token") { SysText("~$tokens") }
    }
}

// ------------------------------------------------------------------
// ④ TAB PENGINGAT
// ------------------------------------------------------------------

@Composable
fun RemindersTab(vm: AgentScreenViewModel) {
    val items by vm.reminders.reminders()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(Unit) {
        if (!vm.todoSynced) {
            vm.todoSynced = true
            withContext(Dispatchers.IO) {
                runCatching { vm.reminders.syncFromTodo() }
            }
        }
    }

    var editing by remember { mutableStateOf<ReminderEntity?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val inEditor = editing != null || creating
    BackHandler(enabled = inEditor) {
        editing = null
        creating = false
    }

    if (inEditor) {
        ReminderEditor(
            vm = vm,
            initial = editing,
            onDone = { editing = null; creating = false }
        )
        return
    }

    val today = dayKey(System.currentTimeMillis())
    val hm = SimpleDateFormat("HH:mm", Locale.US)
        .format(Date(System.currentTimeMillis()))
    fun isOverdue(r: ReminderEntity): Boolean =
        r.done == 0 && r.date.isNotBlank() &&
            (r.date < today || (r.date == today && r.time <= hm))

    val sekali = items.filter { it.kind == "sekali" && !isOverdue(it) }
    val harian = items.filter { it.kind == "harian" }
    val lewat = items.filter { isOverdue(it) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (sekali.isNotEmpty()) {
                SectionTitle("Pengingat")
                sekali.forEach { ReminderRow(r = it, onTap = { editing = it }) }
                Spacer(Modifier.height(12.dp))
            }
            if (harian.isNotEmpty()) {
                SectionTitle("Harian")
                harian.forEach { ReminderRow(r = it, onTap = { editing = it }) }
                Spacer(Modifier.height(12.dp))
            }
            if (lewat.isNotEmpty()) {
                SectionTitle("Terlewat")
                lewat.forEach { ReminderRow(r = it, onTap = { editing = it }) }
            }
            if (items.isEmpty()) {
                EmptyHint("Belum ada pengingat. Ketuk + untuk menambah.")
            }
            Spacer(Modifier.height(88.dp))
        }
        FloatingActionButton(
            onClick = { creating = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            containerColor = id.sukiapps.hermes.ui.theme.AppAccent,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Icon(Icons.Filled.Add, contentDescription = Lang.tr("Tambah pengingat"))
        }
    }
}

@Composable
private fun ReminderRow(r: ReminderEntity, onTap: () -> Unit) {
    val overdue = remember(r) {
        val today = dayKey(System.currentTimeMillis())
        val hm = SimpleDateFormat("HH:mm", Locale.US)
            .format(Date(System.currentTimeMillis()))
        r.done == 0 && r.date.isNotBlank() &&
            (r.date < today || (r.date == today && r.time <= hm))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onTap)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (r.kind == "harian") {
            // Kalender rounded-square + badge (deviasi: badge biru aksen,
            // spec minta kuning — tidak ada tokennya).
            Box(modifier = Modifier.size(44.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.CalendarToday,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(id.sukiapps.hermes.ui.theme.AppAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        } else {
            // Lonceng: lingkaran putih + ikon hitam (hardcode sesuai spec).
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = r.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val dateFmt = remember(r.date) {
                runCatching {
                    val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(r.date)
                    SimpleDateFormat("d MMM yyyy", ID_LOCALE).format(d!!)
                }.getOrDefault(r.date)
            }
            val dateColor = if (overdue) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                text = dateFmt,
                fontSize = 14.sp,
                color = dateColor
            )
            Text(
                text = r.time.ifBlank { "--:--" },
                fontSize = 14.sp,
                color = dateColor
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = Lang.tr("Edit"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderEditor(
    vm: AgentScreenViewModel,
    initial: ReminderEntity?,
    onDone: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = initial == null

    var title by rememberSaveable { mutableStateOf(initial?.title ?: "") }
    var date by rememberSaveable {
        mutableStateOf(initial?.date ?: dayKey(System.currentTimeMillis()))
    }
    var time by rememberSaveable { mutableStateOf(initial?.time ?: "09:00") }
    var kindIdx by rememberSaveable {
        mutableIntStateOf(if (initial?.kind == "harian") 1 else 0)
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* hasil diabaikan; user bisa aktifkan manual */ }

    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            val asked = vm.agentSys.getBoolean("notif_perm_asked", false)
            if (!asked) {
                vm.agentSys.edit().putBoolean("notif_perm_asked", true).apply()
                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun save() {
        if (title.isBlank()) {
            Toast.makeText(ctx, "Judul tidak boleh kosong", Toast.LENGTH_SHORT).show()
            return
        }
        ensureNotifPermission()
        scope.launch {
            val kind = if (kindIdx == 1) "harian" else "sekali"
            withContext(Dispatchers.IO) {
                if (isNew) {
                    vm.reminders.add(title.trim(), kind, date, time)
                } else {
                    vm.reminders.update(
                        initial!!.copy(
                            title = title.trim(), kind = kind,
                            date = date, time = time
                        )
                    )
                }
            }
            onDone()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionTitle(if (isNew) "Pengingat baru" else "Edit pengingat")

        TextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(Lang.tr("Judul")) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showDatePicker = true },
                modifier = Modifier.weight(1f)
            ) { Text(date) }
            OutlinedButton(
                onClick = { showTimePicker = true },
                modifier = Modifier.weight(1f)
            ) { Text(time) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Sekali", "Harian").forEachIndexed { i, label ->
                FilterChipText(
                    label = label,
                    selected = kindIdx == i,
                    onClick = { kindIdx = i }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Button(onClick = ::save, modifier = Modifier.fillMaxWidth()) {
            Text(Lang.tr("Simpan"))
        }
        if (!isNew) {
            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(Lang.tr("Hapus"), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showDatePicker) {
        val initMs = remember(date) {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!!.time
            }.getOrDefault(System.currentTimeMillis())
        }
        val dpState = rememberDatePickerState(initialSelectedDateMillis = initMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { ms ->
                        date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                            .format(Date(ms))
                    }
                    showDatePicker = false
                }) { Text(Lang.tr("OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(Lang.tr("Batal")) }
            }
        ) { DatePicker(state = dpState) }
    }

    if (showTimePicker) {
        val parts = time.split(":")
        val tpState = rememberTimePickerState(
            initialHour = parts.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = parts.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    time = "%02d:%02d".format(tpState.hour, tpState.minute)
                    showTimePicker = false
                }) { Text(Lang.tr("OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(Lang.tr("Batal")) }
            },
            text = { TimePicker(state = tpState) }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(Lang.tr("Hapus pengingat?")) },
            text = { Text("Pengingat \"${initial?.title}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            initial?.let { vm.reminders.delete(it.id) }
                        }
                        onDone()
                    }
                }) { Text(Lang.tr("Hapus"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}

// ------------------------------------------------------------------
// ⑤ TAB IDENTITAS
// ------------------------------------------------------------------

private data class SoulFileCard(
    val file: String,
    val from: Color,
    val to: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

private val SOUL_CARDS = listOf(
    // Deviasi jujur: gradien memakai hex eksplisit dari spec (aturan
    // no-hardcode Color.kt bertabrakan dengan instruksi gradien).
    SoulFileCard(AgentFiles.SOUL, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.Favorite),
    SoulFileCard(AgentFiles.MEMORY, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.ChatBubbleOutline),
    SoulFileCard(AgentFiles.AGENTS, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.Check),
    SoulFileCard(AgentFiles.TODO, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.TaskAlt),
    // v11 F5: kartu refleksi — deep-link ke editor yang sama (soul/{file}).
    SoulFileCard(AgentFiles.INSIGHTS, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.Lightbulb),
    SoulFileCard(AgentFiles.WEEKLY, id.sukiapps.hermes.ui.theme.AppAccent, id.sukiapps.hermes.ui.theme.AppAccent, Icons.Filled.BarChart)
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun IdentityTab(
    vm: AgentScreenViewModel,
    onNavigate: (String) -> Unit
) {
    val prefs = vm.prefs
    var name by remember { mutableStateOf(prefs.identityName.ifBlank { "Hermes" }) }
    var showEditSheet by rememberSaveable { mutableStateOf(false) }
    var sheetFile by remember { mutableStateOf<String?>(null) }
    // Naik tiap restore versi → tanggal kartu ikut segar.
    var cardsRev by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = name,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Tombol pill full-width "Edit" (ikon + teks, bukan emoji).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable { showEditSheet = true },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Edit",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Grid 2 kolom kartu file jiwa.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SoulCard(SOUL_CARDS[0], vm, rev = cardsRev,
                onTap = { onNavigate(Nav.SOUL) },
                onLongPress = { sheetFile = SOUL_CARDS[0].file },
                modifier = Modifier.weight(1f))
            SoulCard(SOUL_CARDS[1], vm, rev = cardsRev,
                onTap = { onNavigate(soulFileRoute(SOUL_CARDS[1].file)) },
                onLongPress = { sheetFile = SOUL_CARDS[1].file },
                modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SoulCard(SOUL_CARDS[2], vm, rev = cardsRev,
                onTap = { onNavigate(soulFileRoute(SOUL_CARDS[2].file)) },
                onLongPress = { sheetFile = SOUL_CARDS[2].file },
                modifier = Modifier.weight(1f))
            SoulCard(SOUL_CARDS[3], vm, rev = cardsRev,
                onTap = { onNavigate(soulFileRoute(SOUL_CARDS[3].file)) },
                onLongPress = { sheetFile = SOUL_CARDS[3].file },
                modifier = Modifier.weight(1f))
        }
        // v11 F5: baris ke-3 — kartu refleksi (insights 💡 & laporan mingguan 📊).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SoulCard(SOUL_CARDS[4], vm, rev = cardsRev,
                onTap = { onNavigate(soulFileRoute(SOUL_CARDS[4].file)) },
                onLongPress = { sheetFile = SOUL_CARDS[4].file },
                modifier = Modifier.weight(1f))
            SoulCard(SOUL_CARDS[5], vm, rev = cardsRev,
                onTap = { onNavigate(soulFileRoute(SOUL_CARDS[5].file)) },
                onLongPress = { sheetFile = SOUL_CARDS[5].file },
                modifier = Modifier.weight(1f))
        }
        Text(Lang.tr("Semua File Agent"), fontSize = 17.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface)
        Text("Satu sumber kebenaran di Profil/Layar Agen; perubahan berlaku chat/tools berikutnya. features.md hanya dibaca.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AgentFiles.listAll(LocalContext.current).forEach { (file, exists) ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onNavigate(soulFileRoute(file)) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(file, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(if (file == AgentFiles.FEATURES) "Hanya dibaca" else if (exists) "Ada · ketuk untuk buka/edit" else "Belum ada · ketuk untuk buat",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showEditSheet) {
        IdentityEditSheet(
            vm = vm,
            onSaved = { n -> name = n },
            onDismiss = { showEditSheet = false }
        )
    }

    sheetFile?.let { file ->
        IdentityFileSheet(
            vm = vm,
            file = file,
            onDismiss = { sheetFile = null },
            onRestored = { cardsRev++ }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SoulCard(
    card: SoulFileCard,
    vm: AgentScreenViewModel,
    rev: Int,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var editedLabel by remember { mutableStateOf("—") }
    LaunchedEffect(card.file, rev) {
        editedLabel = withContext(Dispatchers.IO) {
            val ts = runCatching { vm.versions.editedAt(card.file) }.getOrNull()
                ?: runCatching { File(AgentFiles.dir(ctx), card.file).lastModified() }
                    .getOrDefault(0L)
            if (ts > 0) SimpleDateFormat("d/M/yy", ID_LOCALE).format(Date(ts)) else "—"
        }
    }

    // Gradien radial dengan center yang bergerak SANGAT pelan (60 dtk).
    val inf = rememberInfiniteTransition(label = Lang.tr("soulgrad"))
    val fx by inf.animateFloat(
        initialValue = 0.3f, targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            tween(60000, easing = LinearEasing), RepeatMode.Reverse
        ),
        label = Lang.tr("fx")
    )
    val fy by inf.animateFloat(
        initialValue = 0.65f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            tween(60000, easing = LinearEasing), RepeatMode.Reverse
        ),
        label = Lang.tr("fy")
    )
    val density = LocalDensity.current
    val (cx, cy, radius) = with(density) {
        Triple((200.dp.toPx()) * fx, (200.dp.toPx()) * fy, 260.dp.toPx())
    }

    Box(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(card.from, card.to),
                    center = Offset(cx, cy),
                    radius = radius
                )
            )
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .padding(16.dp)
    ) {
        Column {
            Text(
                text = card.file.removeSuffix(".md").uppercase(),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "AKSES DENGAN\nHATI-HATI",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.8f),
                lineHeight = 18.sp
            )
        }
        Row(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = editedLabel,
                fontSize = 15.sp,
                color = Color.White
            )
            Icon(
                card.icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IdentityEditSheet(
    vm: AgentScreenViewModel,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val prefs = vm.prefs
    var name by rememberSaveable { mutableStateOf(prefs.identityName) }
    var status by rememberSaveable { mutableStateOf(prefs.identityStatus) }
    var bio by rememberSaveable { mutableStateOf(prefs.identityBio) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Edit identitas",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            TextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(Lang.tr("Nama tampilan")) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            TextField(
                value = status,
                onValueChange = { status = it },
                label = { Text(Lang.tr("Status default")) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            TextField(
                value = bio,
                onValueChange = { bio = it },
                label = { Text(Lang.tr("Bio (1 baris)")) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(
                onClick = {
                    prefs.identityName = name.trim().ifBlank { "Hermes" }
                    prefs.identityStatus = status.trim()
                    prefs.identityBio = bio.trim()
                    onSaved(prefs.identityName)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(Lang.tr("Simpan")) }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Long-press sheet kartu file jiwa: Pratinjau / Ekspor .md / Riwayat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IdentityFileSheet(
    vm: AgentScreenViewModel,
    file: String,
    onDismiss: () -> Unit,
    onRestored: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 menu, 1 pratinjau, 2 riwayat
    var preview by remember { mutableStateOf<String?>(null) }
    var versions by remember { mutableStateOf<List<File>>(emptyList()) }
    var rev by remember { mutableIntStateOf(0) }
    var confirmRestore by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(file, mode, rev) {
        if (mode == 1 && preview == null) {
            preview = withContext(Dispatchers.IO) {
                runCatching { AgentFiles.read(ctx, file) }.getOrDefault("")
            }
        }
        if (mode == 2) {
            versions = withContext(Dispatchers.IO) {
                runCatching { vm.versions.versions(file) }.getOrDefault(emptyList())
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (mode == 0) onDismiss() else mode = 0
        },
        sheetState = rememberModalBottomSheetState()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = file,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            when (mode) {
                0 -> {
                    SheetAction("Pratinjau") { mode = 1 }
                    SheetAction("Ekspor .md") {
                        scope.launch {
                            val text = withContext(Dispatchers.IO) {
                                runCatching { AgentFiles.read(ctx, file) }
                                    .getOrDefault("")
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, file)
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            val chooser = Intent.createChooser(intent, "Ekspor $file")
                            if (ctx !is Activity) {
                                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            ctx.startActivity(chooser)
                        }
                    }
                    SheetAction("Riwayat") { mode = 2 }
                }

                1 -> {
                    Text(
                        text = preview ?: "Memuat…",
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }

                2 -> {
                    if (versions.isEmpty()) {
                        EmptyHint("Belum ada versi backup.")
                    }
                    versions.forEach { v ->
                        // Tanpa remember di dalam loop (bahaya urutan hook):
                        // parse tanggal murah, hitung langsung.
                        val label = runCatching {
                            val stamp = v.name.substringAfter("$file.")
                                .removeSuffix(".md")
                            val parsed = SimpleDateFormat(
                                "yyyyMMdd-HHmmss", Locale.US
                            ).parse(stamp)
                            SimpleDateFormat("d MMM yyyy, HH:mm", ID_LOCALE)
                                .format(parsed!!)
                        }.getOrDefault(v.name)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { confirmRestore = v }) {
                                Text(Lang.tr("Kembalikan ke versi ini"))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    confirmRestore?.let { v ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text(Lang.tr("Kembalikan versi?")) },
            text = { Text("Isi $file saat ini akan dibackup dulu sebelum dikembalikan.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { vm.versions.restore(file, v) }
                                .getOrDefault(false)
                        }
                        Toast.makeText(
                            ctx,
                            if (ok) "Dikembalikan." else "Gagal mengembalikan.",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (ok) {
                            rev++
                            mode = 0
                            onRestored()
                        }
                    }
                }) { Text(Lang.tr("Kembalikan")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = null }) { Text(Lang.tr("Batal")) }
            }
        )
    }
}

@Composable
private fun SheetAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Text(
            text = label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
