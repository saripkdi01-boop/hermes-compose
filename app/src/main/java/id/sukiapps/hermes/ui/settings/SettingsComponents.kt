package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.sukiapps.hermes.ui.theme.HermesIcons

/**
 * Komponen bersama area Pengaturan — gaya grouped-card (radius 20dp,
 * baris menu ala iOS). Semua warna dari MaterialTheme.colorScheme yang
 * diturunkan dari token Color.kt; tidak ada hardcode warna di sini.
 */

/** Token spacing Pengaturan v7.4 — konsisten semua subhalaman. */
object SettingsSpacing {
    val screenHorizontal = 16.dp
    val screenVertical = 6.dp
    val groupGap = 10.dp
    val rowHorizontal = 16.dp
    val rowVertical = 8.dp
    val rowMinHeight = 64.dp
    val cardRadius = 24.dp
    val sectionLabelBottom = 6.dp
    val dividerInsetWithIcon = 56.dp
    val dividerInsetNoIcon = 16.dp
}

/** Kartu grup liquid glass code76: kaca tembus cahaya di atas backdrop blur. */
@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    id.sukiapps.hermes.ui.theme.HermesGlassSurface(radius = SettingsSpacing.cardRadius) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), content = content)
    }
}

/** Label section: 13sp, warna sekunder, di atas kartu. */
@Composable
fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = SettingsSpacing.sectionLabelBottom)
    )
}

/** Chevron kanan 20dp, alpha 40% — trailing default SettingRow. */
@Composable
fun SettingsChevron() {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        modifier = Modifier
            .size(22.dp)
            .alpha(0.75f),
        tint = MaterialTheme.colorScheme.onSurface
    )
}

/**
 * Satu baris menu: ikon 24dp kiri, teks 16sp, trailing kanan.
 * Divider antar baris digambar di atas baris (start 56dp = sejajar teks).
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    dividerTop: Boolean = true,
    dividerStart: Dp = 68.dp,
    trailing: (@Composable () -> Unit)? = { SettingsChevron() },
    onClick: (() -> Unit)? = null
) {
    if (dividerTop) {
        HorizontalDivider(
            // Code80: inset dua sisi — divider code79 menembus tepi
            // kanan kartu dan panel baris terlihat bergeser.
            modifier = Modifier.padding(start = dividerStart, end = 16.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
        )
    }
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SettingsSpacing.rowMinHeight)
            .then(clickMod)
            .padding(horizontal = SettingsSpacing.rowHorizontal, vertical = SettingsSpacing.rowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(HermesIcons.glyph),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(HermesIcons.iconTextGap))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                letterSpacing = 0.2.sp,
                color = titleColor,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier) { trailing() }
        }
    }
}

/** Scaffold standar sub-layar pengaturan: TopAppBar + tombol back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    showTitle: Boolean = true,
    snackbarHostState: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            // Code87: top bar kompak 48dp, gap di atas ikon kembali
            // hanya inset status bar, tidak dobel.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = Lang.tr("Kembali"),
                        modifier = Modifier.size(HermesIcons.glyph)
                    )
                }
                if (showTitle) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.weight(1f))
                actions()
            }
        },
        snackbarHost = {
            if (snackbarHostState != null) SnackbarHost(snackbarHostState)
        }
    ) { pad -> content(pad) }
}

/** Kolom konten Pengaturan: padding layar + jarak grup konsisten. */
@Composable
fun SettingsColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.padding(horizontal = SettingsSpacing.screenHorizontal, vertical = SettingsSpacing.screenVertical),
        verticalArrangement = Arrangement.spacedBy(SettingsSpacing.groupGap),
        content = content
    )
}

/** Baris toggle generik (label kiri, Switch kanan) untuk dalam kartu. */
@Composable
fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    dividerTop: Boolean = true,
    subtitle: String? = null
) {
    SettingRow(
        title = title,
        subtitle = subtitle,
        dividerTop = dividerTop,
        dividerStart = 16.dp,
        trailing = {
            androidx.compose.material3.Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        },
        onClick = { onCheckedChange(!checked) }
    )
}
