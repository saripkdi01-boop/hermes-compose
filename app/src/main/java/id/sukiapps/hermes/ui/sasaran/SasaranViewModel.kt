package id.sukiapps.hermes.ui.sasaran

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.GoalEntity
import id.sukiapps.hermes.data.local.GoalRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Satu grup sasaran beserta itemnya, sesuai urutan tampil. */
data class GoalGroup(val name: String, val items: List<GoalEntity>)

/** v10 — ViewModel tab Sasaran. */
@HiltViewModel
class SasaranViewModel @Inject constructor(
    private val repo: GoalRepository
) : ViewModel() {

    val groups: StateFlow<List<GoalGroup>> = repo.goals()
        .map { orderGroups(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbar: SharedFlow<String> = _snackbar

    init {
        // Sinkron sekali dari todo.md (idempotent).
        viewModelScope.launch { runCatching { repo.refreshFromTodo() } }
    }

    fun toggle(id: Long, done: Boolean) {
        viewModelScope.launch { repo.toggleDone(id, done) }
    }

    fun add(title: String, note: String, group: String) {
        viewModelScope.launch {
            if (repo.addGoal(title, note, group) < 0) _snackbar.emit("Gagal menambah sasaran")
        }
    }

    fun edit(id: Long, title: String, note: String, group: String) {
        viewModelScope.launch { repo.updateGoal(id, title, note, group) }
    }

    fun move(id: Long, group: String) {
        viewModelScope.launch { repo.moveGoal(id, group) }
    }

    fun snooze(id: Long) {
        viewModelScope.launch {
            repo.snoozeGoal(id)
            _snackbar.emit("Sasaran ditunda")
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteGoal(id) }
    }

    /** Urutan: Pelacakan → Sasaran → alfabetis → Ditunda terakhir. */
    private fun orderGroups(list: List<GoalEntity>): List<GoalGroup> {
        val by = list.groupBy { it.group.ifBlank { "Lainnya" } }
        val out = mutableListOf<GoalGroup>()
        listOf("Pelacakan", "Sasaran").forEach { n ->
            by[n]?.let { out += GoalGroup(n, it) }
        }
        by.keys
            .filter { it != "Pelacakan" && it != "Sasaran" && it != "Ditunda" }
            .sorted()
            .forEach { out += GoalGroup(it, by.getValue(it)) }
        by["Ditunda"]?.let { out += GoalGroup("Ditunda", it) }
        return out
    }
}
