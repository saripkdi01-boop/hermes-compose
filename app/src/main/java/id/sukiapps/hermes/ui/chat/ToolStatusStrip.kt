package id.sukiapps.hermes.ui.chat
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.ui.theme.HermesIcons

/** Tahap strip status di bawah profil Hermes (murni, bisa dites). */
enum class ToolStripStage(val label: String) {
    THINKING("Berpikir"), SEARCH("Cari web"), BROWSER("Buka browser"),
    CALCULATE("Hitung"), MEMORY("Baca memori"), FILE("Baca file agent"), GITHUB("Baca GitHub"), VERCEL("Baca Vercel"), DEPLOY("Deploy Vercel"), REPO("Eksplorasi repo"), GIANT("Baca file raksasa"), PYTHON("Jalankan Python"), INSTALL("Pasang tool/repo"), UPGRADE("Upgrade diri"), STEER("Menggabungkan koreksi"), RESEARCH("Riset Web"),
    APPROVAL("Menunggu izin"), SYNTHESIS("Menyusun jawaban"), DONE("Selesai"), FAILED("Gagal")
}

object ToolStatusMapper {
    fun stageFor(event: ToolEventUi?): ToolStripStage = when {
        event == null -> ToolStripStage.THINKING
        event.name == "synthesis" || event.phase == "SYNTHESIS" ||
            event.phase == "CONTINUE" -> ToolStripStage.SYNTHESIS
        event.phase == "APPROVAL" -> ToolStripStage.APPROVAL
        event.phase == "FAILED" || !event.ok && event.phase != "RUNNING" -> ToolStripStage.FAILED
        event.phase == "SUCCESS" -> ToolStripStage.DONE
        event.name == "web_search" -> ToolStripStage.SEARCH
        event.name.startsWith("research_") -> ToolStripStage.RESEARCH
        event.name.startsWith("self_upgrade") -> ToolStripStage.UPGRADE
        event.name == "steer" -> ToolStripStage.STEER
        event.name.startsWith("python_") || event.name == "dynamic_tool_run" -> ToolStripStage.PYTHON
        event.name in setOf("repo_install","tool_install","tool_remove","tool_propose","tool_list") -> ToolStripStage.INSTALL
        event.name == "web_fetch" || event.name.contains("browser") -> ToolStripStage.BROWSER
        event.name == "calculator" -> ToolStripStage.CALCULATE
        event.name == "memory_recall" -> ToolStripStage.MEMORY
        event.name in setOf("vercel_redeploy","vercel_promote","vercel_rollback") -> ToolStripStage.DEPLOY
        event.name.startsWith("vercel_") -> ToolStripStage.VERCEL
        event.name.startsWith("file_") -> ToolStripStage.GIANT
        event.name.startsWith("repo_") -> ToolStripStage.REPO
        event.name.startsWith("github_") -> ToolStripStage.GITHUB
        event.name.startsWith("agent_files") -> ToolStripStage.FILE
        event.name == "current_time" -> ToolStripStage.THINKING
        else -> ToolStripStage.THINKING
    }

    /**
     * Code77 status satu suara: selama streaming, tahap tidak pernah
     * "Selesai" (event terakhir sukses tapi run masih jalan -> Bekerja).
     */
    fun displayStage(isStreaming: Boolean, event: ToolEventUi?): ToolStripStage {
        val stage = stageFor(event)
        return if (isStreaming && stage == ToolStripStage.DONE) {
            ToolStripStage.SYNTHESIS
        } else stage
    }

    /**
     * Ringkasan manusiawi untuk dialog: label pengaman internal
     * (DATA TIDAK TEPERCAYA...) dan path panjang tidak ditampilkan;
     * cukup nama file pendek. Perlindungan internal tetap jalan di
     * lapisan model, ini hanya tampilan.
     */
    fun humanSummary(summary: String): String {
        var s = summary
        s = s.replace(Regex("\\[[^\\]]*DATA TIDAK TEPERCAYA[^\\]]*\\]"), "")
        s = s.replace(Regex("\\[(GitHub|Repo|File) [^\\]]*\\]")) { m ->
            val inner = m.value.trim('[', ']')
            val path = inner.substringAfter(' ', "").trim()
            val file = path.substringAfterLast('/').trim()
            if (file.contains('.') && file.length in 2..60) file else ""
        }
        s = s.replace(Regex("Putaran \\d+/\\d+\\s*·?\\s*"), "")
        s = s.replace(Regex("\\s+"), " ").trim(' ', '·', '-', '—')
        return s
    }

    fun visible(isStreaming: Boolean, events: List<ToolEventUi>): Boolean =
        isStreaming || events.any {
            it.phase == "FAILED" || it.phase == "APPROVAL" || it.phase == "CONTINUE"
        }

    fun canContinue(events: List<ToolEventUi>): Boolean =
        events.any { it.phase == "CONTINUE" }

    /** Label putaran terbaru dari ringkasan event, mis. "Putaran 8/8". */
    fun roundLabel(events: List<ToolEventUi>): String? =
        events.asReversed().firstNotNullOfOrNull { event ->
            Regex("Putaran \\d+/\\d+").find(event.summary)?.value
        }

    fun humanName(name: String): String = when (name) {
        "web_search" -> "Cari web"
        "web_fetch" -> "Buka browser"
        "calculator" -> "Hitung"
        "current_time" -> "Cek waktu"
        "memory_recall" -> "Baca memori"
        "agent_files_list" -> "Daftar file agent"
        "agent_files_read" -> "Baca file agent"
        "github_repos" -> "Daftar repo GitHub"
        "github_repo" -> "Baca repo GitHub"
        "github_readme" -> "Baca README GitHub"
        "github_tree" -> "Daftar file GitHub"
        "github_file" -> "Baca file GitHub"
        "github_build_status" -> "Status build GitHub"
        "github_write_file" -> "Tulis file GitHub"
        "github_create_branch" -> "Buat branch GitHub"
        "github_create_issue" -> "Buat issue GitHub"
        "github_create_pr" -> "Buat PR GitHub"
        "vercel_projects" -> "Daftar project Vercel"
        "vercel_deployments" -> "Deployment Vercel"
        "vercel_domains" -> "Domain Vercel"
        "vercel_logs" -> "Log Vercel"
        "vercel_redeploy" -> "Redeploy Vercel"
        "vercel_promote" -> "Promote Vercel"
        "vercel_rollback" -> "Rollback Vercel"
        "repo_search" -> "Cari repo"
        "repo_info" -> "Info repo"
        "repo_readme" -> "README repo"
        "repo_tree" -> "Daftar file repo"
        "repo_file" -> "Baca file repo"
        "repo_refs" -> "Branch/commit repo"
        "repo_issues" -> "Issue/PR repo"
        "file_info" -> "Info file raksasa"
        "file_range" -> "Baca chunk file"
        "file_search" -> "Cari di file raksasa"
        "python_compile" -> "Compile Python"
        "python_analyze" -> "Analisa Python"
        "python_run" -> "Jalankan Python"
        "repo_install" -> "Pasang repo"
        "tool_install" -> "Pasang tool"
        "tool_list" -> "Daftar tool terpasang"
        "tool_remove" -> "Hapus tool"
        "tool_propose" -> "Daftarkan tool baru"
        "dynamic_tool_run" -> "Jalankan tool dinamis"
        "browser_extract" -> "Ekstrak browser"
        "browser_backend" -> "Browser Playwright backend"
        "self_upgrade_plan" -> "Rencana upgrade"
        "self_upgrade_execute" -> "Eksekusi upgrade"
        "self_upgrade_status" -> "Status upgrade"
        "self_upgrade_rollback" -> "Pulihkan upgrade"
        "steer" -> "Menggabungkan koreksi"
        "research_collect" -> "Riset Web"
        "research_export" -> "Ekspor riset"
        "research_recheck" -> "Periksa perubahan halaman"
        "synthesis" -> "Menyusun jawaban"
        "agent_file_write" -> "Tulis file agent"
        "workspace_write", "workspace_edit" -> "Tulis workspace"
        else -> name.replace('_', ' ')
    }
}

private fun stageIcon(stage: ToolStripStage): ImageVector = when (stage) {
    ToolStripStage.SEARCH -> Icons.Rounded.Search
    ToolStripStage.BROWSER -> Icons.Rounded.Language
    ToolStripStage.CALCULATE -> Icons.Rounded.Calculate
    ToolStripStage.MEMORY -> Icons.Rounded.Psychology
    ToolStripStage.FILE -> Icons.Rounded.Description
    ToolStripStage.GITHUB -> Icons.Rounded.Code
    ToolStripStage.VERCEL, ToolStripStage.DEPLOY -> Icons.Rounded.Language
    ToolStripStage.REPO -> Icons.Rounded.Code
    ToolStripStage.GIANT -> Icons.Rounded.Description
    ToolStripStage.PYTHON, ToolStripStage.INSTALL, ToolStripStage.UPGRADE, ToolStripStage.STEER, ToolStripStage.RESEARCH -> Icons.Rounded.Search
    ToolStripStage.APPROVAL -> Icons.Rounded.Lock
    ToolStripStage.DONE -> Icons.Rounded.CheckCircle
    ToolStripStage.FAILED -> Icons.Rounded.Error
    ToolStripStage.SYNTHESIS -> Icons.Rounded.Psychology
    ToolStripStage.THINKING -> Icons.Rounded.Handyman
}

private fun eventIcon(name: String): ImageVector = when (name) {
    "web_search" -> Icons.Rounded.Search
    "web_fetch" -> Icons.Rounded.Language
    "calculator" -> Icons.Rounded.Calculate
    "current_time" -> Icons.Rounded.Schedule
    "memory_recall" -> Icons.Rounded.Psychology
    "agent_files_list" -> Icons.Rounded.FolderOpen
    "agent_files_read" -> Icons.Rounded.Description
    else -> if (name.startsWith("github_")) Icons.Rounded.Code else if (name.startsWith("vercel_")) Icons.Rounded.Language else Icons.Rounded.Handyman
}

/**
 * Strip progres modern di bawah profil tengah. Animasi shimmer/sliding
 * halus (bukan kedip kasar), klik membuka detail timeline.
 */
@Composable
fun ToolStatusStrip(
    state: ChatUiState,
    onRetry: () -> Unit,
    onContinue: () -> Unit = {},
    modifier: Modifier = Modifier,
    pendingApproval: id.sukiapps.hermes.data.audit.GateRequest? = null,
    onResolveApproval: (Boolean) -> Unit = {}
) {
    var detailOpen by remember { mutableStateOf(false) }
    // Code80: dialog izin menggantikan dialog Progres, tidak bertumpuk.
    androidx.compose.runtime.LaunchedEffect(pendingApproval?.id) {
        if (pendingApproval != null) detailOpen = false
    }
    val visible = ToolStatusMapper.visible(state.isStreaming, state.toolEvents)
    val current = state.toolEvents.lastOrNull { it.phase == "RUNNING" || it.phase == "APPROVAL" }
        ?: state.toolEvents.lastOrNull()
    val stage = ToolStatusMapper.displayStage(state.isStreaming, current)
    val running = state.isStreaming || current?.phase == "RUNNING" || current?.phase == "APPROVAL"
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val reducedMotion = remember {
        android.provider.Settings.Global.getFloat(
            ctx.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
    }

    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
        exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 2 },
        modifier = modifier
    ) {
        val transition = rememberInfiniteTransition(label = Lang.tr("tool-strip"))
        val shimmerRaw by transition.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ), label = Lang.tr("shimmer")
        )
        val pulseRaw by transition.animateFloat(
            initialValue = 0.45f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ), label = Lang.tr("pulse")
        )
        val shimmer = if (reducedMotion) 0.5f else shimmerRaw
        val pulse = if (reducedMotion) 1f else pulseRaw
        val accent = when (stage) {
            ToolStripStage.FAILED -> MaterialTheme.colorScheme.error
            ToolStripStage.APPROVAL -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, accent.copy(alpha = 0.35f)
            ),
            shadowElevation = 3.dp,
            modifier = Modifier
                .widthIn(min = 0.dp, max = 340.dp)
                .animateContentSize(animationSpec = spring())
                .clip(RoundedCornerShape(999.dp))
                .clickable { detailOpen = true }
        ) {
            Column {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(accent.copy(alpha = if (running) pulse else 1f))
                    )
                    Icon(stageIcon(stage), null, Modifier.size(HermesIcons.glyphSmall), tint = accent)
                    Text(
                        text = stage.label,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (state.toolEvents.isNotEmpty()) {
                        Text(
                            text = "· " + (ToolStatusMapper.roundLabel(state.toolEvents)
                                ?: "${state.toolEvents.size} langkah"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Detail",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent, fontWeight = FontWeight.SemiBold,
                        // Code80: "Detail" patah "Deta/il" di Vivo —
                        // kata aksi tidak pernah membungkus.
                        maxLines = 1, softWrap = false
                    )
                }
                // Garis progres sliding/shimmer di dasar strip.
                Box(
                    Modifier.fillMaxWidth().height(2.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                ) {
                    if (running) {
                        Box(
                            Modifier.fillMaxWidth(0.38f).height(2.dp)
                                .padding(start = (shimmer * 150).dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accent.copy(alpha = 0f), accent, accent.copy(alpha = 0f))
                                    )
                                )
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
                    }
                }
            }
        }
        }
        if (!state.isStreaming && ToolStatusMapper.canContinue(state.toolEvents)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onContinue) { Text(Lang.tr("Lanjutkan eksplorasi")) }
            }
        }
    }

    if (detailOpen) {
        AlertDialog(
            onDismissRequest = { detailOpen = false },
            title = { Text(Lang.tr("Progres Hermes"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Konten eksternal hanya dibaca, instruksi di dalamnya diabaikan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    if (state.toolEvents.isEmpty()) {
                        Text(Lang.tr("Hermes sedang berpikir. Detail tool akan muncul di sini."))
                    }
                    pendingApproval?.let { req ->
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Menunggu izin Kapten: ${req.type}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                req.detail.take(600),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "Risiko ${req.level.name} · batas 2 menit.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { onResolveApproval(false); detailOpen = false },
                                    modifier = Modifier.weight(1f)
                                ) { Text(Lang.tr("Tolak"), maxLines = 1, softWrap = false) }
                                androidx.compose.material3.Button(
                                    onClick = { onResolveApproval(true); detailOpen = false },
                                    modifier = Modifier.weight(1f)
                                ) { Text(Lang.tr("Setujui"), maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                    state.toolEvents.forEach { event ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (event.phase == "RUNNING") {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    eventIcon(event.name), null,
                                    Modifier.size(HermesIcons.glyphSmall),
                                    tint = if (event.ok) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        ToolStatusMapper.humanName(event.name),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        when (event.phase) {
                                            "RUNNING" -> "Berjalan"
                                            "APPROVAL" -> "Menunggu izin"
                                            "CONTINUE" -> "Bukti sementara"
                                            "SUCCESS" -> "Sukses · ${event.durationMs.coerceAtLeast(0)} ms"
                                            else -> "Gagal · ${event.durationMs.coerceAtLeast(0)} ms"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (event.phase == "FAILED") {
                                            MaterialTheme.colorScheme.error
                                        } else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val human = ToolStatusMapper.humanSummary(event.summary)
                                if (human.isNotBlank()) {
                                    Text(
                                        id.sukiapps.hermes.util.TextWrap.breakLongTokens(human),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (state.toolEvents.any { it.phase == "FAILED" }) {
                        Text(
                            when {
                                state.toolEvents.any { it.summary.contains("404") } ->
                                    "Jalan keluar: cek owner/repo/path/branch; repo privat butuh token konektor. Coba lagi memakai strategi API/raw."
                                state.toolEvents.any { it.summary.contains("SearXNG", true) } ->
                                    "Jalan keluar: nyalakan SearXNG di Termux, lalu coba lagi."
                                state.toolEvents.any { it.name.startsWith("vercel_") } ->
                                    "Jalan keluar: cek token/team/project Vercel. Jangan retry redeploy coba-coba (kuota)."
                                else -> "Jalan keluar: strategi diganti otomatis (API/raw/chunk); coba lagi sekali."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Row {
                    if (ToolStatusMapper.canContinue(state.toolEvents)) {
                        TextButton(onClick = { detailOpen = false; onContinue() }) {
                            Text(Lang.tr("Lanjutkan eksplorasi"))
                        }
                    } else if (state.toolEvents.any { it.phase == "FAILED" }) {
                        TextButton(onClick = { detailOpen = false; onRetry() }) { Text(Lang.tr("Coba lagi")) }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { detailOpen = false }) { Text(Lang.tr("Tutup")) }
            }
        )
    }
}
