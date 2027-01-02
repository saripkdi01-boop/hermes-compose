package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.domain.Prefs
import id.sukiapps.hermes.ui.theme.AppDanger
import javax.inject.Inject
import kotlinx.coroutines.delay

@HiltViewModel
class AppLockViewModel @Inject constructor(
    @ApplicationContext private val appCtx: Context,
    val prefs: AppPrefs
) : ViewModel() {

    var hasPin by mutableStateOf(prefs.hasAppLockPin())
        private set
    var lockEnabled by mutableStateOf(prefs.appLockEnabled)
        private set

    fun refresh() {
        hasPin = prefs.hasAppLockPin()
        lockEnabled = prefs.appLockEnabled
    }

    fun savePin(pin: String) {
        prefs.setAppLockPin(pin)
        refresh()
    }

    fun verify(pin: String): Boolean = prefs.verifyAppLockPin(pin)

    @JvmName("setLockEnabledValue")
    fun setLockEnabled(v: Boolean) {
        prefs.appLockEnabled = v
        lockEnabled = v
    }

    /** Hapus PIN: buang hash-nya lalu matikan kunci. */
    fun deletePin() {
        appCtx.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
            .edit().remove(Prefs.KEY_APP_LOCK_PIN).apply()
        prefs.appLockEnabled = false
        refresh()
    }
}

/**
 * PIN pad angka custom (dot 4–6 digit, grid 1–9 + 0 + hapus).
 * Dipakai AppLockScreen dan LockScreen (satu package, internal).
 */
@Composable
internal fun PinPad(
    pin: String,
    maxLength: Int = 6,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(maxLength) { i ->
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            if (i < pin.length) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                )
            }
        }
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { c -> PinKey(c.toString()) { onDigit(c) } }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.size(72.dp))
            PinKey("0") { onDigit('0') }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Backspace,
                    contentDescription = Lang.tr("Hapus"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PinKey(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 26.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Kunci aplikasi: buat PIN (2x, 4–6 digit), aktif/nonaktif, ubah, hapus.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockScreen(
    onBack: () -> Unit,
    vm: AppLockViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    // mode: create1 | create2 | manage | verifyOld
    var mode by remember(vm.hasPin) {
        mutableStateOf(if (vm.hasPin) "manage" else "create1")
    }
    var verifyPurpose by remember { mutableStateOf<String?>(null) } // change | delete
    var newPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun resetEntry() {
        pin = ""
        error = null
    }

    // Verifikasi otomatis PIN lama saat panjangnya >= 4 digit.
    LaunchedEffect(pin, mode) {
        if (mode == "verifyOld" && pin.length >= 4) {
            delay(250)
            if (vm.verify(pin)) {
                resetEntry()
                when (verifyPurpose) {
                    "change" -> mode = "create1"
                    "delete" -> {
                        vm.deletePin()
                        Toast.makeText(ctx, "PIN dihapus.", Toast.LENGTH_SHORT)
                            .show()
                        mode = "create1"
                    }
                }
                verifyPurpose = null
            } else {
                error = "PIN salah, coba lagi."
                delay(700)
                resetEntry()
            }
        }
    }

    SettingsScaffold(title = Lang.tr("Kunci aplikasi"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (mode) {
                "create1" -> {
                    PinFlow(
                        title = Lang.tr("Buat PIN (4–6 digit)"),
                        pin = pin,
                        error = error,
                        onDigit = {
                            if (pin.length < 6) {
                                pin += it
                                error = null
                            }
                        },
                        onDelete = { pin = pin.dropLast(1) },
                        actionLabel = Lang.tr("Lanjut"),
                        actionEnabled = pin.length >= 4,
                        onAction = {
                            newPin = pin
                            resetEntry()
                            mode = "create2"
                        }
                    )
                }
                "create2" -> {
                    PinFlow(
                        title = Lang.tr("Konfirmasi PIN"),
                        pin = pin,
                        error = error,
                        onDigit = {
                            if (pin.length < 6) {
                                pin += it
                                error = null
                            }
                        },
                        onDelete = { pin = pin.dropLast(1) },
                        actionLabel = Lang.tr("Simpan PIN"),
                        actionEnabled = pin.length >= 4,
                        onAction = {
                            if (pin == newPin) {
                                vm.savePin(pin)
                                newPin = ""
                                resetEntry()
                                Toast.makeText(
                                    ctx, "PIN dibuat.", Toast.LENGTH_SHORT
                                ).show()
                                mode = "manage"
                            } else {
                                error = "PIN tidak sama, coba lagi."
                                pin = ""
                            }
                        }
                    )
                }
                "verifyOld" -> {
                    PinFlow(
                        title = Lang.tr("Masukkan PIN lama"),
                        pin = pin,
                        error = error,
                        onDigit = { if (pin.length < 6) pin += it },
                        onDelete = { pin = pin.dropLast(1) },
                        actionLabel = null,
                        actionEnabled = false,
                        onAction = {}
                    )
                }
                else -> {
                    // manage
                    Spacer(Modifier.height(8.dp))
                    SettingsCard {
                        SettingSwitchRow(
                            title = Lang.tr("Kunci aplikasi"),
                            subtitle = if (vm.lockEnabled)
                                "Hermes meminta PIN setiap dibuka"
                            else "Aktifkan untuk meminta PIN",
                            checked = vm.lockEnabled,
                            onCheckedChange = vm::setLockEnabled,
                            dividerTop = false
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            verifyPurpose = "change"
                            resetEntry()
                            mode = "verifyOld"
                        }
                    ) { Text(Lang.tr("Ubah PIN")) }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = {
                        verifyPurpose = "delete"
                        resetEntry()
                        mode = "verifyOld"
                    }) { Text(Lang.tr("Hapus PIN"), color = AppDanger) }
                }
            }
        }
    }
}

@Composable
private fun PinFlow(
    title: String,
    pin: String,
    error: String?,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    actionLabel: String?,
    actionEnabled: Boolean,
    onAction: () -> Unit
) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Text(
        text = error ?: "PIN tersimpan lokal sebagai hash — tidak bisa dipulihkan bila lupa.",
        color = if (error != null) AppDanger
        else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium
    )
    Spacer(Modifier.height(32.dp))
    PinPad(pin = pin, onDigit = onDigit, onDelete = onDelete)
    if (actionLabel != null) {
        Spacer(Modifier.height(32.dp))
        Button(onClick = onAction, enabled = actionEnabled) {
            Text(actionLabel)
        }
    }
}
