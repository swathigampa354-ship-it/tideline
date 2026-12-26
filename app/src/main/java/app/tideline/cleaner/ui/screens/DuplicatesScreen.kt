package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.duplicates.ResolvedGroup
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.MediaThumb
import app.tideline.cleaner.ui.components.SelectableMediaTile
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.DuplicatesViewModel

@Composable
fun DuplicatesScreen(
    mode: String,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: DuplicatesViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmReview by remember { mutableStateOf(false) }

    LaunchedEffect(mode) { vm.start(exact = mode != "similar") }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = if (state.exact) context.getString(R.string.dupes_title)
            else context.getString(R.string.similar_title),
            subtitle = if (state.exact) context.getString(R.string.dupes_sub)
            else context.getString(R.string.similar_sub),
            onBack = onBack,
            actions = {
                TextButton(onClick = { vm.startScan(force = false) }) { Text("Scan") }
            },
        )

        if (state.scan.running) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        context.getString(R.string.dupes_scanning, state.scan.processed, state.scan.total),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.scan.fraction },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { vm.cancelScan() }) {
                        Text(context.getString(R.string.dupes_cancel))
                    }
                }
            }
        }

        when {
            state.premiumRequired -> EmptyState(
                title = context.getString(R.string.dupes_premium_required),
                body = context.getString(R.string.premium_required_body, "Duplicate scanning"),
                actionLabel = context.getString(R.string.action_upgrade),
                onAction = { onNavigate(Routes.PAYWALL) },
            )
            state.loading -> LoadingState("Comparing your library…")
            state.groups.isEmpty() -> EmptyState(
                title = context.getString(R.string.dupes_empty_title),
                body = context.getString(R.string.dupes_empty_body),
                icon = Icons.Filled.PhotoLibrary,
                actionLabel = context.getString(R.string.dupes_scan),
                onAction = { vm.startScan(force = true) },
            )
            else -> {
                if (state.hasSelection) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${state.selectedCount} copies · ${Formatters.bytes(state.selectedBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { vm.clearSelection() }) { Text("Clear") }
                            Button(onClick = { confirmReview = true }) { Text("Review") }
                        }
                    }
                }
                LazyColumn(contentPadding = PaddingValues(12.dp)) {
                    items(state.groups, key = { it.id }) { group ->
                        DuplicateGroupCard(
                            group = group,
                            selected = state.selected[group.id] ?: emptySet(),
                            onToggle = { vm.toggle(group, it) },
                            onSelectExtras = { vm.selectAllExtras(group) },
                            onOpen = { onNavigate(Routes.preview(group.recommendedKeepId)) },
                        )
                    }
                }
            }
        }
    }

    if (confirmReview) {
        AlertDialog(
            onDismissRequest = { confirmReview = false },
            title = { Text("Review ${state.selectedCount} copies?") },
            text = {
                Text(
                    "The best-quality copy of each group is kept. You'll see everything before " +
                        "Android asks you to confirm the deletion.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmReview = false
                    vm.commitSelection(
                        if (state.exact) app.tideline.cleaner.data.media.CategoryCatalog.DUPLICATES
                        else app.tideline.cleaner.data.media.CategoryCatalog.SIMILAR,
                    )
                    onNavigate(
                        Routes.review(
                            vm.scopeKey(),
                            if (state.exact) "Duplicate photos" else "Similar photos",
                        ),
                    )
                }) { Text("Review") }
            },
            dismissButton = { TextButton(onClick = { confirmReview = false }) { Text("Cancel") } },
        )
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            kotlinx.coroutines.delay(1500)
            vm.clearMessage()
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: ResolvedGroup,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onSelectExtras: () -> Unit,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${group.items.size} copies",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${Formatters.bytes(group.reclaimableBytes)} recoverable",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.items.take(4).forEach { item ->
                    Column(Modifier.weight(1f)) {
                        Box {
                            SelectableMediaTile(
                                item = item,
                                selected = item.id in selected,
                                onToggle = { onToggle(item.id) },
                                enabled = item.id != group.recommendedKeepId,
                            )
                            if (item.id == group.recommendedKeepId) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(4.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                                            RoundedCornerShape(6.dp),
                                        )
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        "KEEP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                        Text(
                            "${Formatters.resolution(item.width, item.height)} · ${Formatters.bytes(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            Formatters.date(item.dateTakenMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable(onClick = onOpen),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Best quality kept by default",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onSelectExtras) { Text("Select extras") }
            }
        }
    }
}
