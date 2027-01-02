package id.sukiapps.hermes.ui.settings
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.AppPrefs
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    val prefs: AppPrefs
) : ViewModel() {

    var themeMode by mutableStateOf(prefs.themeMode)
        private set

    fun setMode(mode: String) {
        prefs.themeMode = mode
        themeMode = mode
    }
}

/**
 * Tampilan — pilih mode tema. MainActivity me-resolve themeMode;
 * layar ini hanya menyimpan pilihan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    vm: AppearanceViewModel = hiltViewModel()
) {
    val options = listOf(
        "dark" to "Gelap",
        "light" to "Terang",
        "system" to "Ikuti sistem"
    )
    SettingsScaffold(title = Lang.tr("Tampilan"), onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsColumn {
                SettingsCard {
                    options.forEachIndexed { i, (value, label) ->
                        val selected = vm.themeMode == value
                        SettingRow(
                            title = label,
                            dividerTop = i > 0,
                            dividerStart = 16.dp,
                            trailing = {
                                RadioButton(
                                    selected = selected,
                                    onClick = { vm.setMode(value) }
                                )
                            },
                            onClick = { vm.setMode(value) }
                        )
                    }
                }
            }
        }
    }
}
