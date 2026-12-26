package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.MonthRow
import app.tideline.cleaner.ui.viewmodel.MonthsViewModel

@Composable
fun MonthsScreen(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val vm: MonthsViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.load() }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = "Clean up by month",
            subtitle = "Work backwards through your camera roll",
            onBack = onBack,
        )
        when {
            state.loading -> LoadingState("Reading your months…")
            state.months.isEmpty() -> EmptyState(
                title = "No months yet",
                body = "Photos and videos appear here once your device has some.",
            )
            else -> LazyColumn(contentPadding = PaddingValues(12.dp)) {
                items(state.months, key = { it.group.key }) { row ->
                    MonthCard(row) {
                        onNavigate(
                            Routes.swipe(
                                category = "month",
                                title = row.group.label,
                                month = row.group.key,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCard(row: MonthRow, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(
                    if (row.complete) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (row.complete) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Completed",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        row.group.month.toString(),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(row.group.label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${row.group.itemCount} items · ${Formatters.bytes(row.group.totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.reviewed > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { row.fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    Text(
                        "${row.reviewed} reviewed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (row.reviewed > 0 && !row.complete) {
                CircularProgressIndicator(
                    progress = { row.fraction },
                    modifier = Modifier.size(30.dp),
                    strokeWidth = 3.dp,
                )
            }
        }
    }
}
