package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.billing.Entitlement
import app.tideline.cleaner.data.local.db.SessionEntity
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.model.StorageUsage
import app.tideline.cleaner.data.stats.CleanupHistoryEntry
import app.tideline.cleaner.data.stats.ProgressStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val loading: Boolean = true,
    val storage: StorageUsage? = null,
    val stats: ProgressStats = ProgressStats(),
    val unfinished: SessionEntity? = null,
    val history: List<CleanupHistoryEntry> = emptyList(),
    val memoriesCount: Int = 0,
    val screenshotsCount: Int = 0,
    val largeVideosCount: Int = 0,
    val duplicatesCount: Int = 0,
    val entitlement: Entitlement? = null,
    val error: String? = null,
)

class HomeViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            graph.stats.observeStats().collect { stats ->
                _state.value = _state.value.copy(stats = stats)
            }
        }
        viewModelScope.launch {
            graph.stats.observeHistory(5).collect { history ->
                _state.value = _state.value.copy(history = history)
            }
        }
        viewModelScope.launch {
            graph.sessions.observeUnfinished().collect { session ->
                _state.value = _state.value.copy(unfinished = session)
            }
        }
        viewModelScope.launch {
            graph.entitlements.entitlement.collect { entitlement ->
                _state.value = _state.value.copy(entitlement = entitlement)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    val storage = graph.media.storageUsage()
                    val memories = graph.media.onThisDay().values.sumOf { it.size }
                    val screenshots = graph.media.count(
                        MediaFilter(
                            mediaTypes = setOf(1),
                            pathLikeAny = listOf("%/Screenshots/%", "%/Screenshot/%"),
                        ),
                    )
                    val largeVideos = graph.media.count(
                        MediaFilter(mediaTypes = setOf(3), minSizeBytes = 100L * 1024 * 1024),
                    )
                    val dupes = graph.duplicates.cachedFingerprintCount()
                    listOf(storage, memories, screenshots, largeVideos, dupes)
                }
            }.onSuccess { values ->
                _state.value = _state.value.copy(
                    loading = false,
                    storage = values[0] as StorageUsage,
                    memoriesCount = values[1] as Int,
                    screenshotsCount = values[2] as Int,
                    largeVideosCount = values[3] as Int,
                    duplicatesCount = values[4] as Int,
                )
            }.onFailure { t ->
                _state.value = _state.value.copy(loading = false, error = t.message ?: "Could not read your library")
            }
        }
    }

    fun markSessionReviewed(scopeKey: String) {
        viewModelScope.launch { graph.sessions.complete(scopeKey) }
    }
}
