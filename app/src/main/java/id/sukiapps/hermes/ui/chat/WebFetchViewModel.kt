package id.sukiapps.hermes.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.audit.AuditLog
import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.data.remote.BrowseRepository
import kotlinx.coroutines.launch
import javax.inject.Inject

/** v11 F3: dua mode "Ambil dari web". */
enum class FetchMode {
    /** Ringkas via muse-vm (/api/browse, Playwright) — default. */
    SERVER,
    /** Ambil langsung dari HP (regex HTML→teks) — fallback & manual. */
    DIRECT
}

/**
 * "Ambil dari web" — aksi MANUAL user (bukan browsing otomatis agen).
 *
 * v11 F3: mode SERVER (default) → POST /api/browse ke muse-vm untuk
 * halaman berat-JS; bila server mati/secret kosong → OTOMATIS fallback
 * ke mode DIRECT (fitur lama, tidak dibuang). Mode DIRECT = perilaku
 * v9.2 persis.
 *
 * PermissionGate: LOW — dicatat di audit diam-diam tanpa popup, karena
 * user yang eksplisit menekan tombolnya.
 */
@HiltViewModel
class WebFetchViewModel @Inject constructor(
    private val web: WebFetchConnector,
    private val browse: BrowseRepository,
    private val audit: AuditLog
) : ViewModel() {
    var urlText by mutableStateOf("")
        private set
    var mode by mutableStateOf(FetchMode.SERVER)
        private set
    var loading by mutableStateOf(false)
        private set
    var result by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Catatan sumber hasil ("server" / "langsung (fallback)") — transparan ke user. */
    var sourceNote by mutableStateOf<String?>(null)
        private set

    fun setUrl(v: String) {
        urlText = v
    }

    @JvmName("setModeValue")
    fun setMode(m: FetchMode) {
        mode = m
    }

    fun reset() {
        urlText = ""
        result = null
        error = null
        sourceNote = null
    }

    fun fetch() {
        val url = urlText.trim()
        if (url.isEmpty()) {
            error = "Isi URL dulu."
            return
        }
        when (mode) {
            FetchMode.SERVER -> fetchViaServer(url)
            FetchMode.DIRECT -> fetchDirect(url)
        }
    }

    /** Mode server; gagal → fallback otomatis ke direct. */
    private fun fetchViaServer(url: String) {
        viewModelScope.launch {
            loading = true
            result = null
            error = null
            sourceNote = null
            val r = browse.browseText(url)
            r.fold(
                onSuccess = { text ->
                    loading = false
                    result = text
                    sourceNote = "via server muse-vm"
                    logFetch(url, "server")
                },
                onFailure = {
                    // Fallback otomatis — jangan buang fitur lama.
                    fetchDirect(url, fallback = true)
                }
            )
        }
    }

    /** Mode langsung dari HP (perilaku v9.2). */
    private fun fetchDirect(url: String, fallback: Boolean = false) {
        viewModelScope.launch {
            loading = true
            result = null
            error = null
            sourceNote = null
            val r = web.fetch(url)
            loading = false
            r.fold(
                onSuccess = { text ->
                    result = text
                    sourceNote = if (fallback) "langsung dari HP (server tidak terjangkau)"
                    else "langsung dari HP"
                    logFetch(url, if (fallback) "direct-fallback" else "direct")
                },
                onFailure = { error = (it.message ?: "Gagal.").take(200) }
            )
        }
    }

    private fun logFetch(url: String, via: String) {
        viewModelScope.launch {
            // Catat diam-diam (LOW): user yang inisiasi, tanpa popup.
            audit.log("Web", "Ambil ($via): $url", granted = true, via = "auto")
        }
    }
}
