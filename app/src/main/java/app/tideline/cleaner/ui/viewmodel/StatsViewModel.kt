package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.stats.CleanupHistoryEntry
import app.tideline.cleaner.data.stats.ProgressStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatsUiState(
    val stats: ProgressStats = ProgressStats(),
    val history: List<CleanupHistoryEntry> = emptyList(),
    val week: List<Pair<Long, Int>> = emptyList(),
)

class StatsViewModel(private val graph: AppGraph) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            graph.stats.observeStats().collect { _state.value = _state.value.copy(stats = it) }
        }
        viewModelScope.launch {
            graph.stats.observeAllHistory().collect { _state.value = _state.value.copy(history = it) }
        }
        viewModelScope.launch {
            val week = withContext(Dispatchers.IO) { graph.stats.loadWeekSeries(7) }
            _state.value = _state.value.copy(week = week)
        }
    }
}
