package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.model.StorageUsage
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.ProgressRow
import app.tideline.cleaner.ui.components.StatTile
import app.tideline.cleaner.ui.components.StorageBar
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.StatsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StorageScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var pending by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        usage = withContext(Dispatchers.IO) { graph.media.storageUsage() }
        pending = withContext(Dispatchers.IO) { graph.sessions.pendingBytes("") }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = context.getString(R.string.storage_title), onBack = onBack)
        if (loading) {
            LoadingState()
            return@Column
        }
        val u = usage
        if (u == null) {
            EmptyState(title = "Storage unavailable", body = "Tideline couldn't read device storage.")
            return@Column
        }
        Column(Modifier.padding(20.dp)) {
            StorageBar(
                usedFraction = Formatters.percent(u.usedBytes, u.totalBytes),
                reclaimableFraction = Formatters.percent(u.estimatedReclaimableBytes, u.totalBytes),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = context.getString(R.string.storage_free),
                    value = Formatters.bytes(u.freeBytes),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = context.getString(R.string.storage_photos),
                    value = Formatters.bytes(u.photoBytes),
                    caption = "${u.photoCount} items",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = context.getString(R.string.storage_videos),
                    value = Formatters.bytes(u.videoBytes),
                    caption = "${u.videoCount} items",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = context.getString(R.string.storage_reclaimable),
                    value = Formatters.bytes(u.estimatedReclaimableBytes),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(20.dp))
            ProgressRow(
                label = "Media share of used space",
                value = Formatters.bytes(u.mediaBytes),
                fraction = Formatters.percent(u.mediaBytes, u.usedBytes),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                context.getString(R.string.storage_scan_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = { onNavigate(Routes.gallery("category", "large_files", "Large files")) },
                modifier = Modifier.fillMaxWidth()) {
                Text("Find large files")
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { onNavigate(Routes.MONTHS) }, modifier = Modifier.fillMaxWidth()) {
                Text("Clean up by month")
            }
        }
    }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: StatsViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = context.getString(R.string.history_title),
            subtitle = "${state.stats.deletedTotal} items removed all-time",
            onBack = onBack,
        )
        if (state.history.isEmpty()) {
            EmptyState(
                title = "No cleanups yet",
                body = context.getString(R.string.history_empty),
                icon = Icons.Filled.History,
                actionLabel = "Start a cleanup",
                onAction = { onNavigate(Routes.MONTHS) },
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                items(state.history, key = { it.id }) { entry ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(entry.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    Formatters.dateTime(entry.finishedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${entry.deletedCount} deleted · ${Formatters.bytes(entry.bytesRecovered)} freed" +
                                    if (entry.failedCount > 0) " · ${entry.failedCount} kept by Android" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (entry.usedTrash) {
                                Text(
                                    "Moved to Trash / Recently deleted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: StatsViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val maxWeek = (state.week.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = context.getString(R.string.stats_title), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        label = context.getString(R.string.stats_reviewed),
                        value = state.stats.reviewedTotal.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = context.getString(R.string.stats_kept),
                        value = state.stats.keptTotal.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        label = context.getString(R.string.stats_deleted),
                        value = state.stats.deletedTotal.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = context.getString(R.string.stats_recovered),
                        value = Formatters.bytes(state.stats.bytesRecovered),
                        modifier = Modifier.weight(1f),
                        accent = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            item {
                Spacer(Modifier.height(20.dp))
                Text(context.getString(R.string.stats_week), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().height(120.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.week.forEach { (day, count) ->
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text(count.toString(), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(2.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight((count.toFloat() / maxWeek).coerceIn(0.02f, 1f))
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                dayToLabel(day),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(20.dp))
                Text(context.getString(R.string.stats_milestones), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "${state.stats.streakDays} day streak · ${state.stats.combinedDays} active days",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                val all = listOf("reviewed_25", "reviewed_100", "reviewed_500", "reviewed_1000", "reviewed_5000", "cleanup_100")
                all.forEach { key ->
                    val unlocked = key in state.stats.milestones
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .height(8.dp)
                                .width(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (unlocked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            milestoneLabel(key),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (unlocked) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun dayToLabel(epochDay: Long): String {
    val cal = java.util.Calendar.getInstance().apply {
        timeInMillis = java.util.concurrent.TimeUnit.DAYS.toMillis(epochDay)
    }
    return java.text.SimpleDateFormat("E", java.util.Locale.getDefault()).format(cal.time)
}

private fun milestoneLabel(key: String): String = when (key) {
    "reviewed_25" -> "Reviewed 25 items"
    "reviewed_100" -> "Reviewed 100 items"
    "reviewed_500" -> "Reviewed 500 items"
    "reviewed_1000" -> "Reviewed 1,000 items"
    "reviewed_5000" -> "Reviewed 5,000 items"
    "cleanup_100" -> "Deleted 100+ items in one cleanup"
    else -> key
}

@Composable
fun SearchScreen(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = context.getString(R.string.search_title), onBack = onBack)
        Column(Modifier.padding(20.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(context.getString(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onNavigate(Routes.gallery("search", query, "Search: $query")) },
                enabled = query.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Search") }
            Spacer(Modifier.height(20.dp))
            Text(
                "Search matches file names. Date and type filters are available inside the results " +
                    "screen via sorting and the category shortcuts on Home.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ErrorScreen(message: String, onRetry: () -> Unit, onHome: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(16.dp))
        Text("Something went wrong", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            message.ifBlank { "Tideline hit an unexpected problem. Your photos and decisions are safe." },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text("Back to home") }
    }
}
