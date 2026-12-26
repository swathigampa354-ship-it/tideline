package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

data class MemoryGroup(val year: Int, val yearsAgo: Int, val items: List<MediaItem>)

data class OnThisDayUiState(
    val loading: Boolean = true,
    val groups: List<MemoryGroup> = emptyList(),
    val premiumRequired: Boolean = false,
    val error: String? = null,
) {
    val totalItems: Int get() = groups.sumOf { it.items.size }
    val allIds: List<Long> get() = groups.flatMap { g -> g.items.map { it.id } }
    val empty: Boolean get() = !loading && groups.isEmpty()
}

class OnThisDayViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(OnThisDayUiState())
    val state: StateFlow<OnThisDayUiState> = _state.asStateFlow()

    fun load(nowMs: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val premium = withContext(Dispatchers.IO) { graph.entitlements.isPremium() }
            if (!premium) {
                _state.value = _state.value.copy(loading = false, premiumRequired = true)
                return@launch
            }
            runCatching { withContext(Dispatchers.IO) { graph.media.onThisDay(nowMs) } }
                .onSuccess { byYear ->
                    val currentYear = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR)
                    val groups = byYear.entries
                        .filter { it.value.isNotEmpty() }
                        .map { (year, items) ->
                            MemoryGroup(year = year, yearsAgo = (currentYear - year).coerceAtLeast(1), items = items)
                        }
                        .sortedByDescending { it.year }
                    _state.value = _state.value.copy(loading = false, groups = groups, premiumRequired = false)
                }
                .onFailure { t ->
                    _state.value = _state.value.copy(loading = false, error = t.message ?: "Could not load memories")
                }
        }
    }

    fun scopeKey(nowMs: Long = System.currentTimeMillis()): String =
        "otd:${Calendar.getInstance().apply { timeInMillis = nowMs }.let { "${it.get(Calendar.YEAR)}-${it.get(Calendar.DAY_OF_YEAR)}" }}"
}
