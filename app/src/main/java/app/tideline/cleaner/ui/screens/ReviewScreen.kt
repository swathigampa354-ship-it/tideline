package app.tideline.cleaner.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.MediaListRow
import app.tideline.cleaner.ui.components.Pill
import app.tideline.cleaner.ui.components.SelectableMediaTile
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.DeletionLaunch
import app.tideline.cleaner.ui.viewmodel.ReviewLayout
import app.tideline.cleaner.ui.viewmodel.ReviewSort
import app.tideline.cleaner.ui.viewmodel.ReviewViewModel
import kotlinx.coroutines.delay

@Composable
fun ReviewScreen(
    scope: String,
    title: String,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: ReviewViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var pendingItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var confirmVisible by remember { mutableStateOf(false) }

    val systemDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vm.finishAfterSystemDialog(
            items = pendingItems,
            confirmed = result.resultCode == android.app.Activity.RESULT_OK,
        )
    }

    LaunchedEffect(scope, title) { vm.load(scope, title) }
    LaunchedEffect(Unit) {
        vm.launchCallback = { launch ->
            when (launch) {
                is DeletionLaunch.SystemDialog -> {
                    pendingItems = launch.items
                    systemDeleteLauncher.launch(
                        IntentSenderRequest.Builder(launch.sender).build(),
                    )
                }
                is DeletionLaunch.LegacyConsent -> {
                    pendingItems = launch.items
                    systemDeleteLauncher.launch(
                        IntentSenderRequest.Builder(launch.sender).build(),
                    )
                }
                is DeletionLaunch.Direct -> onNavigate(Routes.RESULT)
                DeletionLaunch.Nothing -> Unit
                is DeletionLaunch.Error -> Unit
            }
        }
    }
    LaunchedEffect(state.working) { if (state.working) delay(50) }

    BackHandler { onBack() }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = context.getString(R.string.review_title),
            subtitle = context.getString(R.string.review_summary, state.selectedCount, Formatters.bytes(state.totalBytes)),
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    vm.setLayout(if (state.layout == ReviewLayout.GRID) ReviewLayout.LIST else ReviewLayout.GRID)
                }) {
                    Icon(
                        if (state.layout == ReviewLayout.GRID) Icons.Filled.ViewList else Icons.Filled.GridView,
                        contentDescription = "Toggle layout",
                    )
                }
            },
        )

        if (state.loading) {
            LoadingState()
            return@Column
        }
        if (state.items.isEmpty()) {
            EmptyState(
                title = context.getString(R.string.review_empty_title),
                body = context.getString(R.string.review_empty_body),
                icon = Icons.Filled.Delete,
                actionLabel = context.getString(R.string.action_close),
                onAction = onBack,
            )
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReviewSort.values().forEach { sort ->
                Pill(
                    text = when (sort) {
                        ReviewSort.SIZE -> context.getString(R.string.review_sort_size)
                        ReviewSort.DATE -> context.getString(R.string.review_sort_date)
                        ReviewSort.TYPE -> context.getString(R.string.review_sort_type)
                    },
                    selected = state.sort == sort,
                    onClick = { vm.setSort(sort) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { if (state.allSelected) vm.deselectAll() else vm.selectAll() }) {
                Text(
                    if (state.allSelected) context.getString(R.string.review_deselect_all)
                    else context.getString(R.string.review_select_all),
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.keepAll() }) {
                Text(context.getString(R.string.review_keep_all))
            }
        }

        Box(Modifier.weight(1f)) {
            if (state.layout == ReviewLayout.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.items, key = { it.id }) { item ->
                        SelectableMediaTile(
                            item = item,
                            selected = item.id !in state.excluded,
                            onToggle = { vm.toggleExcluded(item.id) },
                            badge = Formatters.bytes(item.sizeBytes),
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.items, key = { it.id }) { item ->
                        MediaListRow(
                            item = item,
                            onClick = { vm.toggleExcluded(item.id) },
                            trailing = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        if (item.id in state.excluded) "Kept" else "Delete",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (item.id in state.excluded) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                    )
                                    TextButton(onClick = { vm.keepInstead(item.id) }) {
                                        Text(context.getString(R.string.action_keep), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        Surface(tonalElevation = 3.dp) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Undo, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        context.getString(
                            R.string.review_summary,
                            state.selectedCount,
                            Formatters.bytes(state.totalBytes),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Files you tap are kept. Android will ask for confirmation before anything is deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { confirmVisible = true },
                    enabled = state.selectedCount > 0 && !state.working,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) {
                    if (state.working) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(context.getString(R.string.review_delete, state.selectedCount))
                    }
                }
            }
        }
    }

    if (confirmVisible) {
        AlertDialog(
            onDismissRequest = { confirmVisible = false },
            title = { Text(context.getString(R.string.review_confirm_title)) },
            text = { Text(context.getString(R.string.review_confirm_body)) },
            confirmButton = {
                Button(onClick = {
                    confirmVisible = false
                    vm.beginDeletion()
                }) { Text(context.getString(R.string.review_confirm_cta)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmVisible = false }) {
                    Text(context.getString(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
fun ResultScreen(onDone: () -> Unit, onRetry: () -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: app.tideline.cleaner.ui.viewmodel.ResultViewModel =
        viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            context.getString(R.string.result_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(20.dp))
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    context.getString(R.string.result_deleted, state.deletedCount),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    context.getString(R.string.result_recovered, Formatters.bytes(state.verifiedBytes)),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    context.getString(R.string.result_unverified),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (state.usedTrash) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        context.getString(R.string.result_trash_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (state.failedCount > 0) {
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        context.getString(R.string.result_failed, state.failedCount),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        context.getString(R.string.result_failed_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    if (state.failedNames.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            state.failedNames.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 4,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(context.getString(R.string.result_done))
        }
    }
}
