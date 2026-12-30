package id.sukiapps.hermes.ui.ide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.IdeaEntity
import id.sukiapps.hermes.data.local.IdeaRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** v10 — ViewModel tab Ide. */
@HiltViewModel
class IdeViewModel @Inject constructor(
    private val repo: IdeaRepository
) : ViewModel() {

    val ideas: StateFlow<List<IdeaEntity>> = repo.ideas()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbar: SharedFlow<String> = _snackbar

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    fun add(title: String, body: String) {
        viewModelScope.launch {
            if (repo.addIdea(title, body) < 0) _snackbar.emit("Gagal menambah ide")
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteIdea(id) }
    }

    /** Generate 5 ide dari konteks obrolan terakhir via AI. */
    fun generate() {
        viewModelScope.launch {
            _generating.value = true
            val r = repo.generateFromChat()
            _generating.value = false
            val msg = if (r.isSuccess) {
                "Dibuat ${r.getOrNull()?.size ?: 0} ide dari obrolan"
            } else {
                "Gagal: ${r.exceptionOrNull()?.message ?: "coba lagi"}"
            }
            _snackbar.emit(msg)
        }
    }
}
