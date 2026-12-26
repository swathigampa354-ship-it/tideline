package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SwipeUiState(
    val title: String = "",
    val categoryKey: String = CategoryCatalog.ALL_PHOTOS,
    val scopeKey: String = "",
    val total: Int = 0,
    val reviewed: Int = 0,
    val queue: List<MediaItem> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val limitReached: Boolean = false,
    val undoAvailable: Boolean = false,
    val favorites: Set<Long> = emptySet(),
    val message: String? = null,
    val error: String? = null,
    val pendingDeletions: Int = 0,
) {
    val current: MediaItem? get() = queue.firstOrNull()
    val upcoming: MediaItem? get() = queue.getOrNull(1)
    val remaining: Int get() = (total - reviewed).coerceAtLeast(0)
    val fraction: Float
        get() = when {
            total <= 0 -> 0f
            else -> (reviewed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Owns the swipe deck for one reviewable scope (a month, a category, a duplicate
 * group…). Decisions are persisted immediately so a process death loses nothing,
 * and the queue is paged so a 40 000 item library never lands in memory.
 */
class SwipeViewModel(
    private val graph: AppGraph,
    private val mediaIdOverride: List<Long>? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SwipeUiState())
    val state: StateFlow<SwipeUiState> = _state.asStateFlow()

    private val loadMutex = Mutex()
    private var offset = 0
    private var exhausted = false
    private var loadJob: Job? = null
    private var filter: MediaFilter = MediaFilter()
    private var monthKey: String? = null
    private var monthYear: Int = 0
    private var monthMonth: Int = 0

    fun start(categoryKey: String, title: String, extra: String?, month: String?) {
        if (_state.value.scopeKey.isNotEmpty()) return // already initialised (rotation / back)
        val scopeKey = if (month != null) {
            monthYear = month.substringBefore('-').toIntOrNull() ?: 0
            monthMonth = month.substringAfter('-').toIntOrNull() ?: 1
            monthKey = month
            graph.sessions.monthScopeKey(monthYear, monthMonth)
        } else {
            graph.sessions.scopeKeyFor(categoryKey, extra)
        }
        filter = when {
            month != null -> MediaFilter()
            else -> CategoryCatalog.of(categoryKey)?.filter ?: MediaFilter()
        }
        _state.value = _state.value.copy(
            title = title,
            categoryKey = categoryKey,
            scopeKey = scopeKey,
        )
        viewModelScope.launch {
            val reviewed = withContext(Dispatchers.IO) { graph.sessions.reviewedCount(scopeKey) }
            val total = withContext(Dispatchers.IO) {
                when {
                    month != null -> graph.media.monthItemCount(monthYear, monthMonth)
                    mediaIdOverride != null -> mediaIdOverride.size
                    else -> graph.media.count(filter)
                }
            }
            val deletions = withContext(Dispatchers.IO) { graph.sessions.deletionItems(scopeKey).size }
            _state.value = _state.value.copy(
                reviewed = reviewed,
                total = maxOf(total, reviewed),
                pendingDeletions = deletions,
                undoAvailable = reviewed > 0,
            )
            graph.sessions.setSessionTotal(scopeKey, categoryKey, title, maxOf(total, reviewed))
            loadMore(force = true)
        }
    }

    fun loadMore(force: Boolean = false) {
        if (loadJob?.isActive == true && !force) return
        if (exhausted && !force) return
        loadJob = viewModelScope.launch {
            loadMutex.withLock {
                if (_state.value.loadingMore) return@withLock
                _state.value = _state.value.copy(loadingMore = true)
                val scope = _state.value.scopeKey
                val decided = withContext(Dispatchers.IO) { graph.sessions.decidedIds(scope) }
                val page: List<MediaItem> = withContext(Dispatchers.IO) {
                    if (mediaIdOverride != null) {
                        mediaIdOverride.chunked(PAGE).getOrNull(offset / PAGE)
                            ?.let { ids -> graph.media.findByIds(ids, filter) }
                            ?.filter { it.id !in decided }
                            .orEmpty()
                    } else if (monthKey != null) {
                        graph.media.monthItems(monthYear, monthMonth, PAGE, offset)
                            .filter { it.id !in decided }
                    } else {
                        graph.media.page(filter, PAGE, offset).filter { it.id !in decided }
                    }
                }
                offset += PAGE
                exhausted = page.size < PAGE ||
                    (mediaIdOverride != null && offset >= mediaIdOverride.size)
                val favs = page.filter { it.isFavorite }.map { it.id }.toSet()
                _state.value = _state.value.copy(
                    queue = (_state.value.queue + page).distinctBy { it.id },
                    loading = false,
                    loadingMore = false,
                    favorites = _state.value.favorites + favs,
                    undoAvailable = _state.value.reviewed > 0,
                )
                evaluateEmpty()
            }
        }
    }

    fun decide(keep: Boolean) {
        val item = _state.value.current ?: return
        if (_state.value.paused || _state.value.limitReached) return
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                graph.sessions.record(
                    item = item,
                    keep = keep,
                    scopeKey = _state.value.scopeKey,
                    categoryKey = _state.value.categoryKey,
                    title = _state.value.title,
                    total = _state.value.total,
                )
            }
            if (!outcome.accepted) {
                _state.value = _state.value.copy(limitReached = outcome.limitReached)
                return@launch
            }
            val queue = _state.value.queue.drop(1)
            _state.value = _state.value.copy(
                queue = queue,
                reviewed = _state.value.reviewed + 1,
                undoAvailable = true,
                pendingDeletions = _state.value.pendingDeletions + if (keep) 0 else 1,
            )
            if (queue.size <= PREFETCH && !exhausted) loadMore(force = true)
            evaluateEmpty()
        }
    }

    fun undo() {
        viewModelScope.launch {
            val scope = _state.value.scopeKey
            val undone = withContext(Dispatchers.IO) { graph.sessions.undoLast(scope) } ?: return@launch
            val item = withContext(Dispatchers.IO) { graph.media.find(undone.mediaId) }
            if (item != null) {
                _state.value = _state.value.copy(
                    queue = listOf(item) + _state.value.queue.filter { it.id != item.id },
                    reviewed = (_state.value.reviewed - 1).coerceAtLeast(0),
                    finished = false,
                    undoAvailable = _state.value.reviewed - 1 > 0,
                    message = "Undid ${if (undone.keep) "keep" else "delete"}",
                    pendingDeletions = (_state.value.pendingDeletions - if (undone.keep) 0 else 1).coerceAtLeast(0),
                )
            } else {
                _state.value = _state.value.copy(message = "That item is no longer available")
            }
        }
    }

    fun toggleFavorite() {
        val item = _state.value.current ?: return
        viewModelScope.launch {
            val isFav = item.id in _state.value.favorites
            val ok = withContext(Dispatchers.IO) { graph.media.setFavorite(item, !isFav) }
            _state.value = _state.value.copy(
                favorites = if (isFav) _state.value.favorites - item.id else _state.value.favorites + item.id,
                message = when {
                    !ok -> "Couldn't update favourite"
                    isFav -> "Removed from favourites"
                    else -> "Added to favourites"
                },
            )
        }
    }

    fun setPaused(paused: Boolean) {
        _state.value = _state.value.copy(paused = paused)
    }

    fun dismissLimit() {
        _state.value = _state.value.copy(limitReached = false, paused = true)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun refreshCounters() {
        viewModelScope.launch {
            val scope = _state.value.scopeKey
            val reviewed = withContext(Dispatchers.IO) { graph.sessions.reviewedCount(scope) }
            _state.value = _state.value.copy(reviewed = reviewed)
        }
    }

    /** Called when the user leaves; keeps the session resumable. */
    fun persistProgress() {
        viewModelScope.launch {
            if (_state.value.scopeKey.isNotEmpty()) {
                graph.sessions.setSessionTotal(
                    _state.value.scopeKey,
                    _state.value.categoryKey,
                    _state.value.title,
                    _state.value.total,
                )
            }
        }
    }

    private fun evaluateEmpty() {
        val s = _state.value
        if (s.queue.isEmpty() && exhausted && !s.loadingMore) {
            if (s.reviewed > 0) {
                _state.value = s.copy(finished = true)
                viewModelScope.launch(Dispatchers.IO) { graph.sessions.complete(s.scopeKey) }
            } else {
                _state.value = s.copy(finished = false, loading = false)
            }
        }
    }

    fun retry() {
        exhausted = false
        offset = 0
        _state.value = _state.value.copy(loading = true, error = null)
        loadMore(force = true)
    }

    companion object {
        const val PAGE = 40
        const val PREFETCH = 6
    }
}
