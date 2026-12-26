package app.tideline.cleaner.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.smart.SuggestionReason
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.Pill
import app.tideline.cleaner.ui.components.SelectableMediaTile
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.GallerySource
import app.tideline.cleaner.ui.viewmodel.GalleryViewModel

/**
 * One reusable browser used by categories, albums, collections, favourites,
 * archive, search results and smart suggestions.
 */
@Composable
fun GalleryScreen(
    sourceKey: String,
    value: String,
    title: String,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: GalleryViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()

    val source: GallerySource = remember(sourceKey, value) {
        when (sourceKey) {
            "category" -> GallerySource.Category(value)
            "album" -> GallerySource.Album(value)
            "collection" -> GallerySource.Collection(value.toLongOrNull() ?: 0L)
            "favorites" -> GallerySource.Favorites
            "archive" -> GallerySource.Archived
            "search" -> GallerySource.Search(value)
            "ids" -> GallerySource.Ids(value.split(",").mapNotNull { it.toLongOrNull() })
            "analysis" -> GallerySource.Analysis(
                SuggestionReason.entries.firstOrNull { it.key == value } ?: SuggestionReason.BLURRY,
            )
            else -> GallerySource.Category(value)
        }
    }

    LaunchedEffect(source, title) { vm.start(source, title) }

    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.items.size - 8
        }
    }
    LaunchedEffect(nearEnd) { if (nearEnd) vm.loadMore() }

    BackHandler {
        if (state.selectionMode) vm.clearSelection() else onBack()
    }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = title,
            subtitle = "${state.items.size}${if (state.totalCount > state.items.size) " of ${state.totalCount}" else ""} items · ${Formatters.bytes(state.totalBytes)}",
            onBack = {
                if (state.selectionMode) vm.clearSelection() else onBack()
            },
            actions = {
                if (state.selectionMode) {
                    IconButton(onClick = { vm.clearSelection() }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                    }
                }
            },
        )

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill(
                text = "Newest",
                selected = state.sort == MediaFilter.SortOrder.DATE_NEWEST,
                onClick = { vm.setSort(MediaFilter.SortOrder.DATE_NEWEST) },
            )
            Pill(
                text = "Largest",
                selected = state.sort == MediaFilter.SortOrder.SIZE_LARGEST,
                onClick = { vm.setSort(MediaFilter.SortOrder.SIZE_LARGEST) },
            )
            Pill(
                text = "Oldest",
                selected = state.sort == MediaFilter.SortOrder.DATE_OLDEST,
                onClick = { vm.setSort(MediaFilter.SortOrder.DATE_OLDEST) },
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.selectAll() }) { Text("Select all") }
        }

        Box(Modifier.weight(1f)) {
            when {
                state.loading -> LoadingState()
                state.items.isEmpty() -> EmptyState(
                    title = "Nothing here",
                    body = when (source) {
                        GallerySource.Favorites -> "Tap the heart on any photo to keep it here."
                        GallerySource.Archived -> "Long-press items to save them for later."
                        is GallerySource.Search -> "No results for that search."
                        is GallerySource.Analysis -> "Nothing flagged right now — your library looks tidy."
                        else -> "There is no media in this set yet."
                    },
                    icon = Icons.Filled.PhotoLibrary,
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    state = gridState,
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (state.suggestions.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "Tap to select. Each item shows why Tideline flagged it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                    items(state.items, key = { it.id }) { item ->
                        Column {
                            SelectableMediaTile(
                                item = item,
                                selected = item.id in state.selection,
                                onToggle = { vm.toggleSelection(item.id) },
                                badge = Formatters.bytes(item.sizeBytes),
                            )
                            val reason = state.suggestions[item.id]
                            if (reason != null) {
                                Text(
                                    reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    modifier = Modifier.padding(top = 2.dp, start = 2.dp),
                                )
                            }
                        }
                    }
                    if (state.loadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                Text("Loading more…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        if (state.selectionMode) {
            Surface(tonalElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        context.getString(R.string.items_selected, state.selection.size),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    val scope = graph.sessions.scopeKeyFor("selection")
                    Button(onClick = {
                        vm.markSelectedForDeletion(scope, "selection")
                        onNavigate(Routes.review(scope, "Selected items"))
                    }) {
                        Text(context.getString(R.string.swipe_delete))
                    }
                }
            }
        }
    }
}
