package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.duplicates.ResolvedGroup
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.scan.ScanStatusBus
import app.tideline.cleaner.data.scan.ScanUiStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DuplicatesUiState(
    val exact: Boolean = true,
    val loading: Boolean = true,
    val groups: List<ResolvedGroup> = emptyList(),
    val scan: ScanUiStatus = ScanUiStatus(),
    val selected: Map<String, Set<Long>> = emptyMap(),
    val expandedGroup: String? = null,
    val premiumRequired: Boolean = false,
    val message: String? = null,
) {
    val selectedCount: Int get() = selected.values.sumOf { it.size }
    val selectedBytes: Long
        get() = groups.sumOf { group ->
            group.items.filter { it.id in (selected[group.id] ?: emptySet()) }.sumOf { it.sizeBytes }
        }
    val hasSelection: Boolean get() = selectedCount > 0
}

class DuplicatesViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(DuplicatesUiState())
    val state: StateFlow<DuplicatesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            ScanStatusBus.status.collect { status ->
                _state.value = _state.value.copy(scan = status)
                if (status.finished) load()
            }
        }
    }

    fun start(exact: Boolean) {
        _state.value = _state.value.copy(exact = exact)
        viewModelScope.launch {
            val premium = withContext(Dispatchers.IO) { graph.entitlements.isPremium() }
            if (!premium) {
                _state.value = _state.value.copy(premiumRequired = true, loading = false)
                return@launch
            }
            load()
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            val groups = withContext(Dispatchers.IO) {
                if (_state.value.exact) graph.duplicates.duplicateGroups() else graph.duplicates.similarGroups()
            }
            _state.value = _state.value.copy(
                loading = false,
                groups = groups,
                selected = _state.value.selected.filterKeys { key -> groups.any { it.id == key } },
                premiumRequired = false,
            )
        }
    }

    fun startScan(force: Boolean = false) {
        graph.scheduler.startScan(force)
    }

    fun cancelScan() {
        graph.scheduler.cancelScan()
    }

    fun expand(groupId: String?) {
        _state.value = _state.value.copy(expandedGroup = groupId)
    }

    fun toggle(group: ResolvedGroup, mediaId: Long) {
        val current = _state.value.selected[group.id] ?: emptySet()
        val next = if (mediaId in current) current - mediaId else current + mediaId
        _state.value = _state.value.copy(
            selected = _state.value.selected + (group.id to next),
        )
    }

    /** Selects every copy except the recommended one, per group. */
    fun selectAllExtras(group: ResolvedGroup) {
        val extras = group.items.filter { it.id != group.recommendedKeepId }.map { it.id }.toSet()
        _state.value = _state.value.copy(selected = _state.value.selected + (group.id to extras))
    }

    fun selectAllVisible() {
        val map = mutableMapOf<String, Set<Long>>()
        _state.value.groups.forEach { group ->
            map[group.id] = group.items.filter { it.id != group.recommendedKeepId }.map { it.id }.toSet()
        }
        _state.value = _state.value.copy(selected = map)
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selected = emptyMap())
    }

    /** Persists the selection as delete decisions so the review screen can show it. */
    fun commitSelection(categoryKey: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val scope = graph.sessions.scopeKeyFor(categoryKey)
                val keepIds = _state.value.groups
                    .filter { _state.value.selected[it.id]?.isNotEmpty() == true }
                    .map { it.recommendedKeepId }
                keepIds.forEach { graph.sessions.markKeep(scope, it) }
                _state.value.selected.values.flatten().forEach { graph.sessions.markDelete(scope, it) }
                graph.sessions.setSessionTotal(
                    scope,
                    categoryKey,
                    if (_state.value.exact) "Duplicate photos" else "Similar photos",
                    _state.value.selectedCount,
                )
            }
            _state.value = _state.value.copy(message = "Moved ${_state.value.selectedCount} copies to review")
        }
    }

    fun scopeKey(): String =
        graph.sessions.scopeKeyFor(if (_state.value.exact) CategoryCatalog.DUPLICATES else CategoryCatalog.SIMILAR)

    fun dismissPremium() {
        _state.value = _state.value.copy(premiumRequired = false)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
