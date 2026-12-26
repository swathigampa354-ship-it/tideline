package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.smart.SuggestionReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where a gallery screen gets its content from. */
sealed interface GallerySource {
    data class Category(val key: String) : GallerySource
    data class Album(val bucketId: String) : GallerySource
    data class Collection(val id: Long) : GallerySource
    data class Ids(val ids: List<Long>) : GallerySource
    data class Analysis(val reason: SuggestionReason) : GallerySource
    data object Favorites : GallerySource
    data object Archived : GallerySource
    data class Search(val query: String) : GallerySource
}

data class GalleryUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val items: List<MediaItem> = emptyList(),
    val suggestions: Map<Long, String> = emptyMap(),
    val selection: Set<Long> = emptySet(),
    val selectionMode: Boolean = false,
    val sort: MediaFilter.SortOrder = MediaFilter.SortOrder.DATE_NEWEST,
    val title: String = "",
    val error: String? = null,
    val endReached: Boolean = false,
    val totalCount: Int = 0,
    val totalBytes: Long = 0,
)

/**
 * Backs every "browse this set of media" screen: categories, albums, favourites,
 * archive, search results, smart suggestions and collections.
 */
class GalleryViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(GalleryUiState())
    val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var source: GallerySource? = null
    private var offset = 0
    private var endReached = false

    fun start(source: GallerySource, title: String) {
        if (this.source == source && _state.value.items.isNotEmpty()) return
        this.source = source
        offset = 0
        endReached = false
        _state.value = GalleryUiState(loading = true, title = title, sort = _state.value.sort)
        loadPage()
    }

    fun setSort(sort: MediaFilter.SortOrder) {
        if (_state.value.sort == sort) return
        offset = 0
        endReached = false
        _state.value = _state.value.copy(sort = sort, items = emptyList(), loading = true, endReached = false)
        loadPage()
    }

    fun loadMore() {
        if (endReached || _state.value.loadingMore) return
        loadPage()
    }

    private fun loadPage() {
        val src = source ?: return
        viewModelScope.launch {
            mutex.withLock {
                _state.value = _state.value.copy(loadingMore = true, error = null)
                runCatching {
                    withContext(Dispatchers.IO) {
                        val page: List<MediaItem> = when (src) {
                            is GallerySource.Category -> {
                                val def = CategoryCatalog.of(src.key)
                                val filter = (def?.filter ?: MediaFilter()).copy(sortOrder = _state.value.sort)
                                graph.media.page(filter, PAGE, offset)
                            }
                            is GallerySource.Album ->
                                graph.media.page(
                                    MediaFilter(bucketId = src.bucketId, sortOrder = _state.value.sort),
                                    PAGE,
                                    offset,
                                )
                            is GallerySource.Collection -> {
                                val ids = graph.database.collections().itemIds(src.id)
                                if (ids.isEmpty()) emptyList() else
                                    graph.media.findByIds(ids.drop(offset).take(PAGE))
                            }
                            is GallerySource.Ids ->
                                graph.media.findByIds(src.ids.drop(offset).take(PAGE))
                            is GallerySource.Analysis -> {
                                val all = graph.smartSuggestions.suggestions(limit = 500)
                                    .filter { it.reason == src.reason }
                                all.drop(offset).take(PAGE).map { it.item }
                            }
                            GallerySource.Favorites -> {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                    graph.media.page(
                                        MediaFilter(onlyFavorites = true, sortOrder = _state.value.sort),
                                        PAGE,
                                        offset,
                                    )
                                } else {
                                    val ids = graph.media.favoriteIds()
                                    graph.media.findByIds(ids.drop(offset).take(PAGE))
                                }
                            }
                            GallerySource.Archived -> {
                                val ids = graph.media.archivedIdsSnapshot()
                                graph.media.findByIds(ids.drop(offset).take(PAGE))
                            }
                            is GallerySource.Search -> {
                                val filter = MediaFilter(
                                    searchText = src.query,
                                    sortOrder = _state.value.sort,
                                )
                                graph.media.page(filter, PAGE, offset)
                            }
                        }
                        val details = when (src) {
                            is GallerySource.Analysis -> graph.smartSuggestions.suggestions(limit = 500)
                                .filter { it.reason == src.reason }
                                .associate { it.item.id to it.detail }
                            else -> emptyMap()
                        }
                        val total = when (src) {
                            is GallerySource.Category -> CategoryCatalog.of(src.key)?.let {
                                graph.media.count(it.filter)
                            } ?: 0
                            is GallerySource.Ids -> src.ids.size
                            is GallerySource.Analysis -> details.size
                            is GallerySource.Search -> graph.media.count(MediaFilter(searchText = src.query))
                            else -> 0
                        }
                        Triple(page, details, total)
                    }
                }.onSuccess { (page, details, total) ->
                    offset += page.size
                    endReached = page.size < PAGE
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        items = (_state.value.items + page).distinctBy { it.id },
                        suggestions = _state.value.suggestions + details,
                        endReached = endReached,
                        totalCount = if (total > 0) total else _state.value.items.size + page.size,
                        totalBytes = _state.value.totalBytes + page.sumOf { it.sizeBytes },
                    )
                }.onFailure { t ->
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        error = t.message ?: "Could not load media",
                    )
                }
            }
        }
    }

    fun toggleSelection(id: Long) {
        val selection = _state.value.selection
        val next = if (id in selection) selection - id else selection + id
        _state.value = _state.value.copy(selection = next, selectionMode = next.isNotEmpty())
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selection = emptySet(), selectionMode = false)
    }

    fun selectAll() {
        _state.value = _state.value.copy(
            selection = _state.value.items.map { it.id }.toSet(),
            selectionMode = true,
        )
    }

    /** Marks selected items for deletion inside a dedicated scope. */
    fun markSelectedForDeletion(scopeKey: String, categoryKey: String) {
        viewModelScope.launch {
            val ids = _state.value.selection.toList()
            withContext(Dispatchers.IO) {
                ids.forEach { graph.sessions.markDelete(scopeKey, it) }
                graph.sessions.setSessionTotal(
                    scopeKey,
                    categoryKey,
                    _state.value.title,
                    ids.size,
                )
            }
            _state.value = _state.value.copy(selection = emptySet(), selectionMode = false)
        }
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.media.setFavorite(item, !item.isFavorite) }
            _state.value = _state.value.copy(
                items = _state.value.items.map { if (it.id == item.id) it.copy(isFavorite = !item.isFavorite) else it },
            )
        }
    }

    fun archive(item: MediaItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.media.archive(item) }
        }
    }

    fun ignoreSuggestion(reason: SuggestionReason, id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.smartSuggestions.ignore(id, reason) }
            _state.value = _state.value.copy(items = _state.value.items.filterNot { it.id == id })
        }
    }

    fun refresh() {
        offset = 0
        endReached = false
        _state.value = _state.value.copy(items = emptyList(), loading = true, endReached = false)
        loadPage()
    }

    companion object {
        const val PAGE = 60
    }
}
