package id.sukiapps.hermes.ui.kabar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.local.FeedItemEntity
import id.sukiapps.hermes.data.local.FeedRepository
import id.sukiapps.hermes.data.local.KabarSyncState
import id.sukiapps.hermes.domain.kabar.KabarEngine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel tab Kabar v7.3: kategori template Hermes, search lokal,
 * status sinkron sumber publik + cache lokal, refresh saat tab dibuka
 * bila cache basi (>3 jam, diputuskan repository).
 */
@HiltViewModel
class KabarViewModel @Inject constructor(
    private val repo: FeedRepository
) : ViewModel() {

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbar: SharedFlow<String> = _snackbar

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) {
        _query.value = q
    }

    val categories: List<String> = KabarEngine.categories

    private val _category = MutableStateFlow("Semua")
    val category: StateFlow<String> = _category.asStateFlow()
    fun setCategory(c: String) {
        _category.value = c
    }

    val syncState: StateFlow<KabarSyncState> = repo.syncState

    val scores: StateFlow<Map<String, Int>> = repo.topicScores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val ranked: StateFlow<List<FeedItemEntity>> =
        combine(repo.items(), scores) { items, s ->
            items.sortedWith(
                compareByDescending<FeedItemEntity> { (s[it.topic] ?: 0) > 0 }
                    .thenByDescending { it.createdAt }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filtered: StateFlow<List<FeedItemEntity>> =
        combine(ranked, _query, _category) { list, q, cat ->
            val queryText = q.trim()
            list.filter { item ->
                (cat == "Semua" || item.topic == cat) &&
                    (queryText.isEmpty() ||
                        item.title.contains(queryText, ignoreCase = true) ||
                        item.body.contains(queryText, ignoreCase = true) ||
                        item.source.contains(queryText, ignoreCase = true) ||
                        item.topic.contains(queryText, ignoreCase = true))
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        // Habit workflow: tab dibuka → sinkron bila cache basi saja.
        viewModelScope.launch {
            _refreshing.value = true
            runCatching { repo.refresh() }
            _refreshing.value = false
        }
    }

    fun onLike(topic: String) = signal(topic, 1)

    fun onDislike(topic: String) = signal(topic, -1)

    private fun signal(topic: String, delta: Int) {
        viewModelScope.launch { repo.signal(topic, delta) }
    }

    fun refreshNow() {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            val r = repo.refresh(force = true)
            _refreshing.value = false
            val state = repo.syncState.value
            val msg = if (r.isSuccess) {
                val n = r.getOrNull() ?: 0
                if (n > 0) "Kabar tersinkron: $n item" else "Kabar sudah yang terbaru"
            } else {
                state.message
            }
            _snackbar.emit(msg)
        }
    }
}
