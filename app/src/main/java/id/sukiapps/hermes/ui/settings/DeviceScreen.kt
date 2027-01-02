package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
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
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.HermesDatabase

/**
 * Code87: Perangkat detail nyata + panel kesiapan VM penuh (AVF/pKVM).
 * Semua nilai dibaca dari Android saat layar dibuka, bukan placeholder.
 * VM: deteksi fitur virtualization_framework, izin
 * MANAGE_VIRTUAL_MACHINE, alokasi RAM/vCPU aman, alasan bila tidak
 * mendukung, fallback isolasi proses Hermes saat ini.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { AppPrefs(ctx) }

    val appVersion = remember {
        @Suppress("DEPRECATION")
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        "${pi.versionName} (${pi.longVersionCode})"
    }
    val dbSize = remember {
        val f = ctx.getDatabasePath(HermesDatabase.DB_NAME)
        if (f.exists()) formatBytes(f.length()) else "0 B"
    }
    val mem = remember {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }
    val battery = remember {
        val intent = ctx.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        when {
            pct < 0 -> "-"
            charging -> "$pct% (mengisi)"
            else -> "$pct%"
        }
    }
    val network = remember {
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "Tidak ada jaringan aktif"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data seluler"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Jaringan lain"
            } + if (caps?.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET
                ) == true
            ) " · internet" else ""
        }.getOrDefault("-")
    }
    val storage = remember {
        runCatching {
            val sf = StatFs(ctx.filesDir.path)
            formatBytes(sf.availableBytes) + " bebas dari " +
                formatBytes(sf.totalBytes)
        }.getOrDefault("-")
    }
    // Kesiapan VM penuh (Android Virtualization Framework / pKVM).
    val vmFeature = remember {
        ctx.packageManager.hasSystemFeature(
            "android.software.virtualization_framework"
        )
    }
    // Dibaca nyata saat runtime (mis. Vivo Y27s Android 15/API35),
    // tidak hardcode versi bawaan spesifikasi awal.
    val vmManager = remember {
        runCatching {
            val cls = Class.forName(
                "android.system.virtualmachine.VirtualMachineManager"
            )
            val svc = ctx.getSystemService(cls)
            if (svc != null) "VirtualMachineManager tersedia"
            else "VirtualMachineManager tidak ada (AVF tidak aktif)"
        }.getOrElse { "VirtualMachineManager tidak ada di Android ini" }
    }
    val vmPermission = remember {
        ctx.checkSelfPermission("android.permission.MANAGE_VIRTUAL_MACHINE") ==
            PackageManager.PERMISSION_GRANTED
    }
    val cores = remember { Runtime.getRuntime().availableProcessors() }
    val safeVmRam = remember {
        // Aman: maks 25% RAM tersedia, dibulatkan ke 256 MB, min 0.
        val quarter = mem.availMem / 4
        val rounded = quarter / (256L * 1024 * 1024) * (256L * 1024 * 1024)
        if (rounded < 512L * 1024 * 1024) "Belum aman (<512 MB bebas untuk VM)"
        else formatBytes(rounded)
    }
    val safeVmCpu = remember {
        if (cores >= 4) "${cores / 2} vCPU (dari $cores core)"
        else "Belum aman (core hanya $cores)"
    }
    val vmVerdict = when {
        Build.VERSION.SDK_INT < 34 ->
            "Tidak mendukung: AVF publik butuh Android 14+ (API 34), " +
                "perangkat ini API ${Build.VERSION.SDK_INT}."
        !vmFeature ->
            "VM penuh tidak tersedia: fitur virtualization_framework " +
                "false di perangkat ini. APEX com.android.virt bisa saja " +
                "ada, tetapi tanpa fitur/service/KVM/izin AVF ia tidak " +
                "aktif dan tidak bisa dipakai aplikasi."
        !vmPermission ->
            "Perangkat mendukung AVF, tetapi izin " +
                "MANAGE_VIRTUAL_MACHINE belum diberikan ke Hermes " +
                "(izin khusus, biasanya hanya aplikasi sistem/terpercaya)."
        else -> "Siap: AVF tersedia dan izin VM diberikan."
    }

    SettingsScaffold(title = Lang.tr("Perangkat"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SettingsCard {
                    InfoRow("Model perangkat",
                        "${Build.MANUFACTURER} ${Build.MODEL}", first = true)
                    InfoRow("Android",
                        "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    InfoRow("CPU", "$cores core · ${Build.SUPPORTED_ABIS.joinToString()}")
                    InfoRow("Build", Build.DISPLAY ?: "-")
                    InfoRow("Kernel", System.getProperty("os.version") ?: "-")
                    InfoRow("SoC / hardware",
                        "${Build.HARDWARE} · ${Build.BOARD} · ${Build.DEVICE}")
                    InfoRow("RAM total", formatBytes(mem.totalMem))
                    InfoRow("RAM tersedia", formatBytes(mem.availMem))
                    InfoRow("RAM terpakai",
                        formatBytes(mem.totalMem - mem.availMem) +
                            if (mem.lowMemory) " · MEMORI RENDAH" else "")
                    InfoRow("Baterai", battery)
                    InfoRow("Jaringan", network)
                    InfoRow("Penyimpanan internal", storage)
                    InfoRow("Aplikasi Hermes", appVersion)
                    InfoRow("Ukuran database", dbSize)
                }
                SettingsCard {
                    InfoRow("Provider AI",
                        prefs.baseUrl.ifBlank { "Belum diatur" }, first = true)
                    InfoRow("Model", prefs.model.ifBlank { "Belum dipilih" })
                    InfoRow("Kuota AI",
                        "Lihat panel kuota di Layar Agen (probe provider nyata)")
                }
                SettingsCard {
                    InfoRow("VM penuh (AVF/pKVM)",
                        if (vmFeature) "Fitur tersedia" else "Fitur tidak ada",
                        first = true)
                    InfoRow("VirtualMachineManager", vmManager)
                    InfoRow("Izin MANAGE_VIRTUAL_MACHINE",
                        if (vmPermission) "Diberikan" else "Belum diberikan")
                    InfoRow("RAM aman untuk VM", safeVmRam)
                    InfoRow("vCPU aman untuk VM", safeVmCpu)
                    InfoRow("Jenis VM", "Protected VM (pKVM) bila AVF ada; " +
                        "non-protected hanya untuk pengembangan")
                }
                Text(
                    vmVerdict + "\n\nFallback isolasi saat ini: proses " +
                        "sandbox Hermes (shell allowlist, Python/JS/SQL " +
                        "berbatas PermissionGate+audit, workspace per job, " +
                        "jaringan default mati, seccomp Android aktif) + " +
                        "proot/proot-distro Ubuntu opsional di Termux (bukan VM " +
                        "penuh, tanpa /dev/kvm, namespace unshare tidak " +
                        "tersedia di perangkat ini). Persiapan VM penuh: " +
                        "perangkat AVF + izin khusus + image guest " +
                        "terverifikasi + alokasi RAM/vCPU di atas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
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
