package id.sukiapps.hermes.ui.kabar
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.sukiapps.hermes.data.local.FeedItemEntity
import id.sukiapps.hermes.domain.kabar.KabarEngine
import id.sukiapps.hermes.ui.theme.AppAccent
import id.sukiapps.hermes.ui.theme.AppDanger
import id.sukiapps.hermes.ui.theme.AppGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v10 — Tab Kabar: daftar berita RSS dengan pencarian, re-rank 👍/👎
 * per topik, diskusi ke chat, dan info sumber.
 */
@Composable
fun KabarScreen(
    onDiscuss: (title: String, body: String, url: String) -> Unit,
    vm: KabarViewModel = hiltViewModel()
) {
    val items by vm.filtered.collectAsStateWithLifecycle()
    val scores by vm.scores.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val syncState by vm.syncState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var infoItem by remember { mutableStateOf<FeedItemEntity?>(null) }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            // Code89 item 18/19: header center, sticky di bawah top
            // bar (di luar LazyColumn), rapat ideal.
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = id.sukiapps.hermes.domain.Language.t("Kabar","News","समाचार"),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Text(
                    text = syncState.status + " · sinkron terakhir " +
                        if (syncState.lastSyncAt > 0L) {
                            KabarEngine.relativeTime(syncState.lastSyncAt)
                        } else { "belum pernah" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (syncState.message.isNotBlank()) Text(
                    text = syncState.message,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = vm::setQuery,
                    placeholder = { Text(Lang.tr("Cari kabar…")) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = Lang.tr("Cari"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    textStyle = TextStyle(fontSize = 15.sp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { vm.refreshNow() },
                    enabled = !refreshing,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = Lang.tr("Muat ulang"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vm.categories.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { vm.setCategory(cat) },
                        label = { Text(cat, fontSize = 13.sp) }
                    )
                }
            }
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                        }
                        Text(
                            text = when {
                                refreshing -> "Mengambil kabar terbaru dari sumber publik…"
                                query.isNotBlank() || category != "Semua" ->
                                    "Tidak ada kabar yang cocok. Coba kata atau kategori lain."
                                else -> "Belum ada kabar tersimpan. " +
                                    "Ketuk Muat kabar untuk sinkron dari sumber publik; " +
                                    "setelah itu kabar tetap bisa dibaca offline."
                            },
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { vm.refreshNow() },
                            enabled = !refreshing
                        ) {
                            Text(if (refreshing) "Memuat…" else "Muat kabar")
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.id }) { item ->
                        val score = scores[item.topic] ?: 0
                        FeedCard(
                            item = item,
                            likeActive = score > 0,
                            dislikeActive = score < 0,
                            onLike = { vm.onLike(item.topic) },
                            onDislike = { vm.onDislike(item.topic) },
                            onDiscuss = { onDiscuss(item.title, item.body, item.url) },
                            onInfo = { infoItem = item }
                        )
                    }
                }
            }
        }
    }

    infoItem?.let { item ->
        FeedInfoDialog(item = item, onDismiss = { infoItem = null })
    }
}

@Composable
private fun FeedCard(
    item: FeedItemEntity,
    likeActive: Boolean,
    dislikeActive: Boolean,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onDiscuss: () -> Unit,
    onInfo: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.url.isNotBlank()) {
                uriHandler.openUri(item.url)
            }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Baris sumber.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(cs.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.source.firstOrNull()?.uppercase() ?: "?",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.source,
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = cs.surfaceVariant
                ) {
                    Text(
                        text = item.topic.ifBlank { "Model AI" },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = KabarEngine.relativeTime(item.createdAt) +
                    " · " + formatDate(item.createdAt),
                fontSize = 12.sp,
                color = cs.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )
            Spacer(Modifier.height(4.dp))
            // Body + link biru inline (tappable) — pola stabil tanpa ClickableText.
            val annotated = remember(item) {
                buildAnnotatedString {
                    append(item.body)
                    if (item.url.isNotBlank()) {
                        append("\n")
                        pushStringAnnotation("URL", item.url)
                        withStyle(
                            SpanStyle(
                                color = AppAccent,
                                textDecoration = TextDecoration.Underline
                            )
                        ) { append(item.url) }
                        pop()
                    }
                }
            }
            LinkText(
                annotated = annotated,
                style = TextStyle(fontSize = 15.sp, color = cs.onSurface),
                maxLines = 4,
                onOpenUrl = { uriHandler.openUri(it) }
            )
            // Kartu preview link: domain + judul (tanpa thumbnail).
            if (item.url.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { uriHandler.openUri(item.url) }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = domainOf(item.url),
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            // Baris aksi.
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLike) {
                    Icon(
                        Icons.Rounded.ThumbUp,
                        contentDescription = Lang.tr("Suka topik ini"),
                        tint = if (likeActive) AppGreen else cs.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDislike) {
                    Icon(
                        Icons.Rounded.ThumbDown,
                        contentDescription = Lang.tr("Tidak suka topik ini"),
                        tint = if (dislikeActive) AppDanger else cs.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDiscuss) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Lang.tr("Diskusikan"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${readMinutes(item.body)} mnt",
                    fontSize = 13.sp,
                    color = cs.onSurfaceVariant
                )
                IconButton(onClick = onInfo) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = Lang.tr("Info"),
                        tint = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedInfoDialog(item: FeedItemEntity, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Info kabar"), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Sumber: ${item.source}", fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("Tanggal: ${formatDate(item.createdAt)}", fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("Topik: ${item.topic.ifBlank { "—" }}", fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.url.ifBlank { "—" },
                    fontSize = 14.sp,
                    color = AppAccent,
                    modifier = Modifier.clickable(
                        enabled = item.url.isNotBlank()
                    ) { uriHandler.openUri(item.url) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (item.url.isNotBlank()) uriHandler.openUri(item.url)
                onDismiss()
            }) { Text(Lang.tr("Buka")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Tutup")) }
        }
    )
}

/** Estimasi waktu baca (kata / 200 per menit). */
private fun readMinutes(body: String): Int =
    maxOf(1, body.split(Regex("\\s+")).size / 200)

/**
 * Teks yang hanya bereaksi pada tap di rentang beranotasi "URL"
 * (API stabil — tanpa ClickableText yang deprecated).
 */
@Composable
private fun LinkText(
    annotated: AnnotatedString,
    style: TextStyle,
    maxLines: Int,
    onOpenUrl: (String) -> Unit
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = annotated,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = Modifier.pointerInput(annotated) {
            detectTapGestures { pos ->
                layout?.let { lr ->
                    val offset = lr.getOffsetForPosition(pos)
                    annotated.getStringAnnotations("URL", offset, offset)
                        .firstOrNull()
                        ?.let { onOpenUrl(it.item) }
                }
            }
        }
    )
}

private fun domainOf(url: String): String = try {
    java.net.URI(url).host?.removePrefix("www.") ?: url
} catch (e: Exception) {
    url
}

private fun formatDate(ts: Long): String =
    SimpleDateFormat("d MMM yyyy, HH.mm", Locale("id", "ID")).format(Date(ts))
