package id.sukiapps.hermes.ui.support
import id.sukiapps.hermes.domain.Language as Lang

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.domain.support.SupportCore

/**
 * v7.6 — Kartu "Dukung Hermes ☕" compact + motion ringan.
 *
 * Tautan permanen Sukidev aktif bawaan; override lokal Suki menang
 * bila diatur. Kartu kecil, tetap mencolok di atas, tidak mengganggu
 * fitur utama. Motion: shimmer gradasi pelan + denyut hati halus,
 * dimatikan saat reduced motion sistem. Tanpa paywall/pop-up.
 */
@Composable
fun SupportCard(
    savedUrl: String,
    telegramCommunityUrl: String = "",
    telegramDeveloperUrl: String = "",
    websiteUrl: String = "",
    discordUrl: String = "",
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    onOpenSettings: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val state = SupportCore.stateOf(savedUrl) as SupportCore.State.Configured
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val reducedMotion = remember {
        try {
            Settings.Global.getFloat(
                ctx.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            ) == 0f
        } catch (e: Exception) { false }
    }
    val transition = rememberInfiniteTransition(label = Lang.tr("support"))
    val shimmerRaw by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(4200, easing = LinearEasing), RepeatMode.Restart
        ), label = Lang.tr("shimmer")
    )
    val pulseRaw by transition.animateFloat(
        initialValue = 1f, targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing), RepeatMode.Reverse
        ), label = Lang.tr("heart")
    )
    val shimmer = if (reducedMotion) 0.5f else shimmerRaw
    val pulse = if (reducedMotion) 1f else pulseRaw
    val grad = Brush.linearGradient(
        colors = listOf(
            scheme.primaryContainer,
            scheme.secondaryContainer,
            scheme.primaryContainer
        ),
        start = Offset(shimmer * 600f - 300f, 0f),
        end = Offset(shimmer * 600f + 300f, 220f)
    )

    // v8 pembaruan: satu baris pendek — ikon, judul+subteks, tombol ringkas,
    // salin/bagikan ikon kecil. Tidak lagi kartu besar bertumpuk.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(grad)
            .border(1.dp, scheme.outline.copy(alpha = 0.3f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(CircleShape)
                .background(scheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Coffee, contentDescription = null,
                tint = scheme.onPrimary, modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    SupportCore.TITLE,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Filled.Favorite, contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp).scale(pulse)
                )
            }
            Text(
                SupportCore.COMPACT_SUBTEXT,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onPrimaryContainer.copy(alpha = 0.75f),
                maxLines = 2, overflow = TextOverflow.Visible
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = { openSupportUrl(ctx, state.url) },
            modifier = Modifier.weight(1f).height(38.dp),
            shape = RoundedCornerShape(999.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 12.dp, vertical = 0.dp
            )
        ) {
            Text(SupportCore.BUTTON, maxLines = 1)
        }
        IconButton(
            onClick = { copySupportUrl(ctx, state.url) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = SupportCore.COPY_BUTTON,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(
            onClick = { shareSupport(ctx, state.url) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                Icons.Filled.Share,
                contentDescription = SupportCore.SHARE_BUTTON,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        MiniLink(
            icon = Icons.Filled.Send,
            label = SupportCore.COMMUNITY_BUTTON,
            modifier = Modifier.weight(1f)
        ) {
            val url = SupportCore.telegramUrlOrNull(telegramCommunityUrl)
            if (url == null) {
                Toast.makeText(
                    ctx, SupportCore.TELEGRAM_NOT_CONFIGURED,
                    Toast.LENGTH_SHORT
                ).show()
                onOpenSettings?.invoke()
            } else openSupportUrl(ctx, url)
        }
        MiniLink(
            icon = Icons.Filled.Send,
            label = SupportCore.DEVELOPER_BUTTON,
            modifier = Modifier.weight(1f)
        ) {
            val url = SupportCore.telegramUrlOrNull(telegramDeveloperUrl)
            if (url == null) {
                Toast.makeText(
                    ctx, SupportCore.TELEGRAM_NOT_CONFIGURED,
                    Toast.LENGTH_SHORT
                ).show()
                onOpenSettings?.invoke()
            } else openSupportUrl(ctx, url)
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        MiniLink(
            icon = Icons.Filled.Language,
            label = SupportCore.WEBSITE_BUTTON,
            modifier = Modifier.weight(1f)
        ) {
            openSupportUrl(ctx, SupportCore.effectiveWebsiteUrl(websiteUrl))
        }
        MiniLink(
            icon = Icons.Filled.Forum,
            label = SupportCore.DISCORD_BUTTON,
            modifier = Modifier.weight(1f)
        ) {
            val url = SupportCore.discordUrlOrNull(discordUrl)
            if (url == null) {
                Toast.makeText(
                    ctx, SupportCore.DISCORD_NOT_CONFIGURED,
                    Toast.LENGTH_SHORT
                ).show()
                onOpenSettings?.invoke()
            } else openSupportUrl(ctx, url)
        }
    }
    }
}

/** Tombol mini ikon + teks kecil di bawah Saweria. */
@Composable
private fun MiniLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(scheme.surface.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .height(34.dp).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon, contentDescription = label,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onPrimaryContainer,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openSupportUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(
            ctx, "Tidak bisa membuka tautan dukungan di HP ini.",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun copySupportUrl(ctx: Context, url: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE)
        as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(Lang.tr("Tautan Dukung Hermes"), url))
    Toast.makeText(ctx, "Tautan dukungan disalin.", Toast.LENGTH_SHORT).show()
}

private fun shareSupport(ctx: Context, url: String) {
    try {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, SupportCore.shareText(url))
        }
        ctx.startActivity(
            Intent.createChooser(send, SupportCore.TITLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(
            ctx, "Tidak bisa membagikan tautan dukungan.",
            Toast.LENGTH_LONG
        ).show()
    }
}
