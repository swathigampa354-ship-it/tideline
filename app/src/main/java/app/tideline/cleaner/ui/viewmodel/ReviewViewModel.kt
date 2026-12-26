package app.tideline.cleaner.ui.viewmodel

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.deletion.DeletionSummary
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReviewSort { SIZE, DATE, TYPE }
enum class ReviewLayout { GRID, LIST }

data class ReviewUiState(
    val loading: Boolean = true,
    val title: String = "",
    val scopeKey: String = "",
    val items: List<MediaItem> = emptyList(),
    val excluded: Set<Long> = emptySet(),
    val sort: ReviewSort = ReviewSort.SIZE,
    val layout: ReviewLayout = ReviewLayout.GRID,
    val working: Boolean = false,
    val error: String? = null,
    val showConfirm: Boolean = false,
) {
    val selected: List<MediaItem> get() = items.filter { it.id !in excluded }
    val selectedCount: Int get() = selected.size
    val totalBytes: Long get() = selected.sumOf { it.sizeBytes }
    val allSelected: Boolean get() = items.isNotEmpty() && excluded.isEmpty()
}

sealed interface DeletionLaunch {
    data class SystemDialog(val sender: IntentSender, val items: List<MediaItem>) : DeletionLaunch
    data class Direct(val summary: DeletionSummary) : DeletionLaunch
    data class LegacyConsent(val sender: IntentSender, val items: List<MediaItem>) : DeletionLaunch
    data object Nothing : DeletionLaunch
    data class Error(val message: String) : DeletionLaunch
}

class ReviewViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    fun load(scopeKey: String, fallbackTitle: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, scopeKey = scopeKey, title = fallbackTitle)
            runCatching {
                withContext(Dispatchers.IO) {
                    val decisions = graph.sessions.deletionItems(scopeKey)
                    val items = graph.media.findByIds(decisions.map { it.mediaId })
                    val session = graph.sessions.session(scopeKey)
                    items to (session?.title ?: fallbackTitle)
                }
            }.onSuccess { (items, title) ->
                _state.value = _state.value.copy(
                    loading = false,
                    items = applySort(items, _state.value.sort),
                    title = title,
                    error = null,
                )
            }.onFailure { t ->
                _state.value = _state.value.copy(loading = false, error = t.message ?: "Could not load items")
            }
        }
    }

    fun setSort(sort: ReviewSort) {
        _state.value = _state.value.copy(sort = sort, items = applySort(_state.value.items, sort))
    }

    fun setLayout(layout: ReviewLayout) {
        _state.value = _state.value.copy(layout = layout)
    }

    fun toggleExcluded(id: Long) {
        val excluded = _state.value.excluded
        _state.value = _state.value.copy(
            excluded = if (id in excluded) excluded - id else excluded + id,
        )
    }

    fun selectAll() {
        _state.value = _state.value.copy(excluded = emptySet())
    }

    fun deselectAll() {
        _state.value = _state.value.copy(excluded = _state.value.items.map { it.id }.toSet())
    }

    /** "Remove from deletion": flips the stored decision to keep. */
    fun keepInstead(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.sessions.markKeep(_state.value.scopeKey, id) }
            val remaining = _state.value.items.filterNot { it.id == id }
            _state.value = _state.value.copy(
                items = remaining,
                excluded = _state.value.excluded - id,
            )
        }
    }

    fun keepAll() {
        viewModelScope.launch {
            val ids = _state.value.items.map { it.id }
            withContext(Dispatchers.IO) {
                ids.forEach { graph.sessions.markKeep(_state.value.scopeKey, it) }
            }
            _state.value = _state.value.copy(items = emptyList(), excluded = emptySet())
        }
    }

    fun showConfirm(show: Boolean) {
        _state.value = _state.value.copy(showConfirm = show)
    }

    /**
     * Builds the Android deletion request for exactly the items still selected.
     * Nothing is deleted until the user confirms the system dialog.
     */
    fun beginDeletion() {
        val items = _state.value.selected
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, error = null)
            val sender = withContext(Dispatchers.IO) { graph.deletion.createSystemDeleteRequest(items) }
            if (sender != null) {
                _state.value = _state.value.copy(working = false)
                launchCallback?.invoke(DeletionLaunch.SystemDialog(sender, items))
                return@launch
            }
            // Legacy OS: try direct deletion, surfacing any consent prompt.
            val legacy = withContext(Dispatchers.IO) { graph.deletion.deleteLegacy(items) }
            when {
                legacy.pendingConsent != null -> {
                    _state.value = _state.value.copy(working = false)
                    launchCallback?.invoke(
                        DeletionLaunch.LegacyConsent(legacy.pendingConsent, legacy.pendingItems),
                    )
                }
                else -> {
                    val report = withContext(Dispatchers.IO) {
                        graph.deletion.verifyDeletion(
                            items.filter { it.id in legacy.deletedIds || it.id in legacy.failedIds },
                            usedTrash = false,
                        )
                    }
                    val summary = withContext(Dispatchers.IO) {
                        graph.deletionCoordinator.finalize(
                            items = items,
                            report = report,
                            title = _state.value.title,
                            scopeKey = _state.value.scopeKey,
                        )
                    }
                    graph.deletionResults.publish(summary)
                    _state.value = _state.value.copy(working = false)
                    launchCallback?.invoke(DeletionLaunch.Direct(summary))
                }
            }
        }
    }

    /** Called after the system dialog returns. */
    fun finishAfterSystemDialog(items: List<MediaItem>, confirmed: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true)
            val report = withContext(Dispatchers.IO) {
                if (confirmed) {
                    graph.deletion.verifyDeletion(items, usedTrash = graph.deletion.supportsTrash)
                } else {
                    app.tideline.cleaner.data.deletion.DeletionService.DeletionReport(
                        requested = items.size,
                        deletedIds = emptyList(),
                        failedIds = items.map { it.id },
                        verifiedBytes = 0L,
                        usedTrash = false,
                    )
                }
            }
            val summary = withContext(Dispatchers.IO) {
                graph.deletionCoordinator.finalize(
                    items = items,
                    report = report,
                    title = _state.value.title,
                    scopeKey = _state.value.scopeKey,
                )
            }
            graph.deletionResults.publish(summary)
            _state.value = _state.value.copy(working = false, items = emptyList(), excluded = emptySet())
            launchCallback?.invoke(DeletionLaunch.Direct(summary))
        }
    }

    var launchCallback: ((DeletionLaunch) -> Unit)? = null

    private fun applySort(items: List<MediaItem>, sort: ReviewSort): List<MediaItem> = when (sort) {
        ReviewSort.SIZE -> items.sortedByDescending { it.sizeBytes }
        ReviewSort.DATE -> items.sortedByDescending { it.dateTakenMs }
        ReviewSort.TYPE -> items.sortedWith(compareBy({ it.isVideo }, { it.name }))
    }

    fun filterOfItems(): MediaFilter = MediaFilter()
}
