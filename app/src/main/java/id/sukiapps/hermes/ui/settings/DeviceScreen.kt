package id.sukiapps.hermes.ui.settings

import android.os.Build
import android.os.StatFs
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.sukiapps.hermes.data.local.HermesDatabase

/**
 * Perangkat — info read-only yang nyata dari device & aplikasi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current

    val appVersion = remember {
        @Suppress("DEPRECATION")
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        "${pi.versionName} (${pi.longVersionCode})"
    }
    val dbSize = remember {
        val f = ctx.getDatabasePath(HermesDatabase.DB_NAME)
        if (f.exists()) formatBytes(f.length()) else "0 B"
    }
    val freeStorage = remember {
        runCatching {
            val sf = StatFs(ctx.filesDir.path)
            formatBytes(sf.availableBytes)
        }.getOrDefault("-")
    }

    SettingsScaffold(title = "Perangkat", onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SettingsCard {
                    InfoRow(
                        title = "Model perangkat",
                        value = Build.MODEL ?: "-",
                        first = true
                    )
                    InfoRow(
                        title = "Android",
                        value = "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
                    )
                    InfoRow(title = "Aplikasi", value = appVersion)
                    InfoRow(title = "Ukuran database", value = dbSize)
                    InfoRow(
                        title = "Penyimpanan internal tersisa",
                        value = freeStorage
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String, first: Boolean = false) {
    SettingRow(
        title = title,
        dividerTop = !first,
        dividerStart = 16.dp,
        trailing = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        onClick = null
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}
