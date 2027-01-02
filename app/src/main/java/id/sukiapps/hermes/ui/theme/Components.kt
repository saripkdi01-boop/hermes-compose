package id.sukiapps.hermes.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Komponen bersama Hermes code76 liquid glass. State: normal/disabled/loading/error. */

@Composable
fun HermesPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .heightIn(min = HermesSpacing.touchTargetMin)
            .shadow(2.dp, RoundedCornerShape(HermesRadius.button), clip = false)
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                    )
                ),
                RoundedCornerShape(HermesRadius.button)
            ),
        shape = RoundedCornerShape(HermesRadius.button),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = Color.Transparent
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = HermesSpacing.xl, vertical = HermesSpacing.md)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp
            )
            Text("  $text", style = MaterialTheme.typography.labelLarge)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun HermesSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = HermesSpacing.touchTargetMin),
        shape = RoundedCornerShape(HermesRadius.button),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = HermesSpacing.xl, vertical = HermesSpacing.md)
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun HermesGhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = HermesSpacing.touchTargetMin)
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun HermesCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    HermesGlassSurface(modifier = modifier) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

enum class HermesStatus { QUEUED, RUNNING, DONE, FAILED, ONLINE, OFFLINE, NEUTRAL }

@Composable
fun HermesStatusBadge(status: HermesStatus, label: String = status.name) {
    val (bg, fg) = when (status) {
        HermesStatus.DONE, HermesStatus.ONLINE ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        HermesStatus.FAILED, HermesStatus.OFFLINE ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        HermesStatus.RUNNING ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg.copy(alpha = 0.94f), border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)), shadowElevation = 2.dp) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1, softWrap = false,
            modifier = Modifier.padding(horizontal = HermesSpacing.md, vertical = HermesSpacing.xs)
        )
    }
}

@Composable
fun HermesEmptyState(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HermesSpacing.sm)
    ) {
        if (icon != null) {
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                shadowElevation = 3.dp,
                modifier = Modifier.size(84.dp)
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(
                        icon, contentDescription = null,
                        modifier = Modifier.size(HermesIcons.emptyGlyph),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            message, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (actionLabel != null && onAction != null) HermesPrimaryButton(actionLabel, onAction)
    }
}

@Composable
fun HermesErrorState(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(HermesSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
        if (onRetry != null) HermesGhostButton("Coba lagi", onRetry)
    }
}

@Composable
fun HermesSectionHeader(title: String, subtitle: String? = null) {
    Column(modifier = Modifier.padding(top = HermesSpacing.lg, bottom = HermesSpacing.sm)) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun hermesStatusFromLabel(label: String): HermesStatus = when (label.uppercase()) {
    "QUEUED" -> HermesStatus.QUEUED
    "RUNNING", "SENT" -> HermesStatus.RUNNING
    "DONE", "ACKED", "SUCCESS" -> HermesStatus.DONE
    "FAILED", "ERROR" -> HermesStatus.FAILED
    "ONLINE" -> HermesStatus.ONLINE
    "OFFLINE" -> HermesStatus.OFFLINE
    else -> HermesStatus.NEUTRAL
}

val HermesTransparent: Color = Color.Transparent
