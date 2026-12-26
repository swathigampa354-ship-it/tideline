package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.MediaThumb
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.OnThisDayViewModel

@Composable
fun OnThisDayScreen(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: OnThisDayViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val scopeKey = vm.scopeKey()

    LaunchedEffect(Unit) { vm.load() }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = context.getString(R.string.otd_title),
            subtitle = context.getString(R.string.otd_sub),
            onBack = onBack,
        )
        when {
            state.premiumRequired -> EmptyState(
                title = "On This Day is a Premium feature",
                body = context.getString(R.string.premium_required_body, "On This Day"),
                icon = Icons.Filled.AutoAwesome,
                actionLabel = context.getString(R.string.action_upgrade),
                onAction = { onNavigate(Routes.PAYWALL) },
            )
            state.loading -> LoadingState("Finding today's memories…")
            state.empty -> EmptyState(
                title = context.getString(R.string.otd_empty_title),
                body = context.getString(R.string.otd_empty_body),
                icon = Icons.Filled.AutoAwesome,
            )
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                onNavigate(
                                    Routes.swipe(
                                        category = "onThisDay",
                                        title = "On This Day",
                                        extra = scopeKey,
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(context.getString(R.string.otd_review, state.totalItems))
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { vm.load() }) { Text("Refresh") }
                    }
                }
                items(state.groups, key = { it.year }) { group ->
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(
                            context.getString(R.string.otd_year_header, group.year, group.yearsAgo),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(group.items, key = { it.id }) { item ->
                                MediaThumb(
                                    item = item,
                                    modifier = Modifier
                                        .width(112.dp)
                                        .height(112.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
