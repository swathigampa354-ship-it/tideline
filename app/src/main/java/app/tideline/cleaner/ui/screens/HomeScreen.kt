package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.ui.CategoryGlyph
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.PremiumBadge
import app.tideline.cleaner.ui.components.SectionHeader
import app.tideline.cleaner.ui.components.StatTile
import app.tideline.cleaner.ui.components.StorageBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.presentationFor
import app.tideline.cleaner.ui.viewmodel.HomeViewModel
import app.tideline.cleaner.ui.viewmodel.MediaAccess
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel

@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    permissions: PermissionViewModel,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val permissionState by permissions.state.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        permissions.refresh(context)
    }
    LaunchedEffect(permissionState.mediaAccess) {
        if (permissionState.mediaAccess != MediaAccess.DENIED) vm.refresh()
    }

    if (permissionState.mediaAccess == MediaAccess.DENIED) {
        PermissionScreen(onGranted = { vm.refresh() }, permissions = permissions)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        context.getString(R.string.home_greeting),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        if (state.stats.streakDays > 0) {
                            context.getString(R.string.home_streak, state.stats.streakDays)
                        } else {
                            context.getString(R.string.home_streak_none)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.stats.streakDays > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Whatshot,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${state.stats.streakDays}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                IconButton(onClick = { onNavigate(Routes.SETTINGS) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            context.getString(R.string.home_storage_used),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            state.storage?.let {
                                "${Formatters.bytes(it.usedBytes)} / ${Formatters.bytes(it.totalBytes)}"
                            } ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    StorageBar(
                        usedFraction = state.storage?.let { Formatters.percent(it.usedBytes, it.totalBytes) } ?: 0f,
                        reclaimableFraction = state.storage?.let {
                            Formatters.percent(it.estimatedReclaimableBytes, it.totalBytes)
                        } ?: 0f,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile(
                            label = context.getString(R.string.home_storage_free),
                            value = state.storage?.let { Formatters.bytes(it.freeBytes) } ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                        StatTile(
                            label = context.getString(R.string.home_recoverable),
                            value = state.storage?.let { Formatters.bytes(it.estimatedReclaimableBytes) } ?: "—",
                            modifier = Modifier.weight(1f),
                            accent = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile(
                            label = context.getString(R.string.home_photos),
                            value = (state.storage?.photoCount ?: 0).toString(),
                            modifier = Modifier.weight(1f),
                        )
                        StatTile(
                            label = context.getString(R.string.home_videos),
                            value = (state.storage?.videoCount ?: 0).toString(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        context.getString(R.string.home_last_cleanup).let {
                            String.format(it, state.stats.lastCleanupAt.let { ts ->
                                if (ts > 0) Formatters.relativeDays(ts) else "—"
                            })
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            val unfinished = state.unfinished
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable {
                        if (unfinished != null) {
                            onNavigate(Routes.swipe(unfinished.categoryKey, unfinished.title))
                        } else {
                            onNavigate(Routes.MONTHS)
                        }
                    },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (unfinished != null) context.getString(R.string.home_continue)
                            else context.getString(R.string.home_start),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (unfinished != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            context.getString(
                                R.string.home_continue_sub,
                                (unfinished.total - unfinished.reviewed).coerceAtLeast(0),
                                unfinished.title,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = {
                                if (unfinished.total <= 0) 0f
                                else (unfinished.reviewed.toFloat() / unfinished.total).coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Swipe month by month to tidy your camera roll",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable { onNavigate(Routes.ON_THIS_DAY) },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            context.getString(R.string.home_playlist),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            if (state.memoriesCount > 0) {
                                "${state.memoriesCount} memories from this date"
                            } else {
                                "No memories from today yet"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    PremiumBadge()
                }
            }
        }

        item { SectionHeader(title = context.getString(R.string.home_quick)) }
        item {
            QuickGrid(
                tiles = listOf(
                    QuickTile(CategoryCatalog.SCREENSHOTS, state.screenshotsCount.takeIf { it > 0 }?.toString()),
                    QuickTile(CategoryCatalog.ALL_VIDEOS, null),
                    QuickTile(CategoryCatalog.LARGE_VIDEOS, state.largeVideosCount.takeIf { it > 0 }?.toString()),
                    QuickTile(CategoryCatalog.BLURRY, null),
                ),
                onOpen = { key -> onNavigate(Routes.swipe(key, keyTitle(key, context.getString(R.string.cat_photos)))) },
            )
        }

        item { SectionHeader(title = context.getString(R.string.home_tools)) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolRow(
                    icon = Icons.Filled.PhotoLibrary,
                    title = context.getString(R.string.dupes_title),
                    subtitle = context.getString(R.string.dupes_sub),
                    premium = true,
                ) { onNavigate(Routes.duplicates("exact")) }
                ToolRow(
                    icon = Icons.Filled.AutoAwesome,
                    title = context.getString(R.string.similar_title),
                    subtitle = context.getString(R.string.similar_sub),
                    premium = true,
                ) { onNavigate(Routes.duplicates("similar")) }
                ToolRow(
                    icon = Icons.Filled.Storage,
                    title = context.getString(R.string.storage_title),
                    subtitle = "What's using your space",
                ) { onNavigate(Routes.STORAGE) }
                ToolRow(
                    icon = Icons.Filled.Lock,
                    title = context.getString(R.string.secret_title),
                    subtitle = context.getString(R.string.secret_sub),
                    premium = true,
                ) { onNavigate(Routes.SECRET_GALLERY) }
                ToolRow(
                    icon = Icons.Filled.History,
                    title = context.getString(R.string.history_title),
                    subtitle = "Every cleanup you've finished",
                ) { onNavigate(Routes.HISTORY) }
            }
        }

        if (state.history.isNotEmpty()) {
            item {
                SectionHeader(
                    title = context.getString(R.string.home_history),
                    action = context.getString(R.string.home_see_all),
                    onAction = { onNavigate(Routes.HISTORY) },
                )
            }
            items(state.history) { entry ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            context.getString(
                                R.string.history_entry,
                                entry.deletedCount,
                                Formatters.bytes(entry.bytesRecovered),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        Formatters.relativeDays(entry.finishedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.entitlement?.isPremium != true) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clickable { onNavigate(Routes.PAYWALL) },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                context.getString(R.string.home_premium),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                context.getString(R.string.home_premium_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }
    }
}

private data class QuickTile(val categoryKey: String, val count: String?)

private fun keyTitle(key: String, fallback: String): String = when (key) {
    CategoryCatalog.SCREENSHOTS -> "Screenshots"
    CategoryCatalog.ALL_VIDEOS -> "Videos"
    CategoryCatalog.LARGE_VIDEOS -> "Large videos"
    CategoryCatalog.BLURRY -> "Blurry photos"
    else -> fallback
}

@Composable
private fun QuickGrid(tiles: List<QuickTile>, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.forEach { tile ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { onOpen(tile.categoryKey) }
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        presentationFor(tile.categoryKey).icon,
                        contentDescription = presentationFor(tile.categoryKey).let { null },
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    keyTitle(tile.categoryKey, ""),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tile.count != null) {
                    Text(
                        tile.count,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    premium: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (premium) PremiumBadge()
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
