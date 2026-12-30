package id.sukiapps.hermes.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import id.sukiapps.hermes.ui.theme.AppDanger
import kotlinx.coroutines.delay

/**
 * Gerbang PIN saat aplikasi dibuka (bila kunci aplikasi aktif).
 * Verifikasi otomatis begitu 4+ digit dimasukkan.
 */
@Composable
fun LockScreen(
    onUnlock: () -> Unit,
    vm: AppLockViewModel = hiltViewModel()
) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    LaunchedEffect(pin) {
        if (pin.length >= 4) {
            delay(250)
            if (vm.verify(pin)) {
                onUnlock()
            } else {
                wrong = true
                delay(700)
                pin = ""
                wrong = false
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(24.dp))
            Text(
                "Masukkan PIN",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (wrong) "PIN salah, coba lagi." else "Buka kunci Hermes",
                color = if (wrong) AppDanger
                else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(32.dp))
            PinPad(
                pin = pin,
                onDigit = { if (pin.length < 6) pin += it },
                onDelete = { pin = pin.dropLast(1) }
            )
        }
    }
}
