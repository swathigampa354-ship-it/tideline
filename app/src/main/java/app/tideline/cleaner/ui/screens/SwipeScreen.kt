package app.tideline.cleaner.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.MediaMetaChips
import app.tideline.cleaner.ui.components.SafeAsyncImage
import app.tideline.cleaner.ui.components.VideoPreview
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.SwipeViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun SwipeScreen(
    category: String,
    month: String?,
    extra: String?,
    title: String,
    onNavigate: (String) -> Unit,
    onExit: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: SwipeViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val offsetX = remember { Animatable(0f) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showMoreDialog by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(category, month, title) {
        vm.start(category, title, extra, month)
    }
    BackHandler {
        vm.persistProgress()
        showExitDialog = true
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            kotlinx.coroutines.delay(1400)
            vm.clearMessage()
        }
    }

    fun fling(keep: Boolean) {
        if (state.current == null || state.paused) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            offsetX.animateTo(
                if (keep) 1200f else -1200f,
                tween(180),
            )
            vm.decide(keep)
            offsetX.snapTo(0f)
            zoomed = false
            scale = 1f
            pan = Offset.Zero
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                vm.persistProgress()
                showExitDialog = true
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Leave cleanup")
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    context.getString(R.string.swipe_remaining, state.remaining, state.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.setPaused(!state.paused) }) {
                Icon(
                    if (state.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (state.paused) "Resume" else "Pause",
                )
            }
        }

        LinearProgressIndicator(
            progress = { state.fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp),
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            when {
                state.loading -> LoadingState("Loading your library…")
                state.finished -> FinishedState(
                    reviewed = state.reviewed,
                    title = state.title,
                    pendingDeletions = state.pendingDeletions,
                    onReview = {
                        onNavigate(Routes.review(state.scopeKey, state.title))
                    },
                    onDone = {
                        vm.persistProgress()
                        onExit()
                    },
                )
                state.current == null -> EmptyState(
                    title = context.getString(R.string.swipe_empty_title),
                    body = context.getString(R.string.swipe_empty_body),
                    actionLabel = "Back",
                    onAction = onExit,
                )
                else -> {
                    val current = state.current!!
                    val next = state.upcoming
                    if (next != null) {
                        SwipeCardContent(
                            item = next,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 0.94f
                                    scaleY = 0.94f
                                    translationY = 24f
                                    alpha = 0.7f
                                },
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = offsetX.value
                                rotationZ = offsetX.value / 60f
                            },
                    ) {
                        SwipeCardContent(
                            item = current,
                            modifier = Modifier.fillMaxSize(),
                            zoomed = zoomed,
                            scale = scale,
                            pan = pan,
                        )
                        // Interaction surface
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = offsetX.value
                                    rotationZ = offsetX.value / 60f
                                }
                                .transformable(
                                    state = rememberTransformableState { zoomChange, panChange, _ ->
                                        scale = (scale * zoomChange).coerceIn(1f, 5f)
                                        pan = if (scale > 1f) pan + panChange else Offset.Zero
                                        zoomed = scale > 1.01f
                                    },
                                )
                                .pointerInputDrag(
                                    onDrag = { delta ->
                                        scope.launch { offsetX.snapTo(offsetX.value + delta) }
                                    },
                                    onDragEnd = {
                                        val threshold = 260f
                                        when {
                                            offsetX.value > threshold -> fling(true)
                                            offsetX.value < -threshold -> fling(false)
                                            else -> scope.launch {
                                                offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                                            }
                                        }
                                    },
                                    onTap = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        vm.undo()
                                    },
                                    onDoubleTap = {
                                        if (zoomed) {
                                            scale = 1f
                                            pan = Offset.Zero
                                            zoomed = false
                                        } else {
                                            scale = 2.5f
                                            zoomed = true
                                        }
                                    },
                                ),
                        )
                        // Keep / delete affordances while dragging
                        if (abs(offsetX.value) > 40f) {
                            val keep = offsetX.value > 0
                            Surface(
                                modifier = Modifier
                                    .align(if (keep) Alignment.TopStart else Alignment.TopEnd)
                                    .padding(24.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = if (keep) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        if (keep) Icons.Filled.Check else Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = Color.White,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (keep) context.getString(R.string.swipe_keep)
                                        else context.getString(R.string.swipe_delete),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        if (state.paused) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Button(onClick = { vm.setPaused(false) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(context.getString(R.string.swipe_resume))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.current != null && !state.finished) {
            val item = state.current!!
            Column(Modifier.padding(horizontal = 16.dp)) {
                MediaMetaRow(item)
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionCircle(
                        icon = Icons.Filled.Undo,
                        label = context.getString(R.string.swipe_undo),
                        enabled = state.undoAvailable,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.undo()
                        },
                    )
                    ActionCircle(
                        icon = Icons.Filled.Delete,
                        label = context.getString(R.string.swipe_delete),
                        container = MaterialTheme.colorScheme.errorContainer,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        big = true,
                        onClick = { fling(false) },
                    )
                    ActionCircle(
                        icon = Icons.Filled.Check,
                        label = context.getString(R.string.swipe_keep),
                        container = MaterialTheme.colorScheme.primaryContainer,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        big = true,
                        onClick = { fling(true) },
                    )
                    ActionCircle(
                        icon = if (item.id in state.favorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        label = context.getString(R.string.swipe_favorite),
                        onClick = { vm.toggleFavorite() },
                    )
                    ActionCircle(
                        icon = Icons.Filled.MoreVert,
                        label = context.getString(R.string.swipe_more),
                        onClick = { showMoreDialog = true },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    context.getString(R.string.swipe_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.pendingDeletions > 0) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onNavigate(Routes.review(state.scopeKey, state.title)) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text(context.getString(R.string.swipe_review_now, state.pendingDeletions))
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(context.getString(R.string.swipe_exit_title)) },
            text = { Text(context.getString(R.string.swipe_exit_body)) },
            confirmButton = {
                Button(onClick = {
                    showExitDialog = false
                    vm.persistProgress()
                    onExit()
                }) { Text(context.getString(R.string.swipe_exit_leave)) }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(context.getString(R.string.swipe_exit_stay))
                }
            },
        )
    }

    if (state.limitReached) {
        AlertDialog(
            onDismissRequest = { vm.dismissLimit() },
            title = { Text(context.getString(R.string.swipe_daily_limit)) },
            text = {
                Text(
                    context.getString(
                        R.string.swipe_daily_limit_body,
                        app.tideline.cleaner.data.billing.EntitlementRepository.DAILY_FREE_SWIPES,
                    ),
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.dismissLimit()
                    onNavigate(Routes.PAYWALL)
                }) { Text(context.getString(R.string.action_upgrade)) }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissLimit() }) { Text(context.getString(R.string.action_not_now)) }
            },
        )
    }

    if (showMoreDialog) {
        val item = state.current
        AlertDialog(
            onDismissRequest = { showMoreDialog = false },
            title = { Text(item?.name ?: "") },
            text = {
                Column {
                    DetailLine("Type", item?.mimeType ?: "—")
                    DetailLine("Folder", item?.bucketName?.ifBlank { "—" } ?: "—")
                    DetailLine("Added", item?.let { app.tideline.cleaner.core.Formatters.dateTime(it.dateAddedMs) } ?: "—")
                    DetailLine("Path", item?.relativePath?.ifBlank { "—" } ?: "—")
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        showMoreDialog = false
                        item?.let { onNavigate(Routes.preview(it.id)) }
                    }) { Text("Open") }
                    TextButton(onClick = {
                        showMoreDialog = false
                        item?.let { shareMedia(context, it) }
                    }) { Text("Share") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showMoreDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun MediaMetaRow(item: MediaItem) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(
                    buildString {
                        append(app.tideline.cleaner.core.Formatters.date(item.dateTakenMs))
                        append(" · ")
                        append(app.tideline.cleaner.core.Formatters.bytes(item.sizeBytes))
                        if (item.width > 0) {
                            append(" · ")
                            append(app.tideline.cleaner.core.Formatters.resolution(item.width, item.height))
                        }
                        if (item.bucketName.isNotBlank()) {
                            append(" · ")
                            append(item.bucketName)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SwipeCardContent(
    item: MediaItem,
    modifier: Modifier = Modifier,
    zoomed: Boolean = false,
    scale: Float = 1f,
    pan: Offset = Offset.Zero,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        if (item.isVideo) {
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                VideoPreview(item, Modifier.fillMaxSize(), autoPlay = false)
            }
        } else {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                SafeAsyncImage(
                    uri = item.uri,
                    contentDescription = "Photo from ${item.bucketName}",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = if (zoomed) scale else 1f
                            scaleY = if (zoomed) scale else 1f
                            translationX = if (zoomed) pan.x else 0f
                            translationY = if (zoomed) pan.y else 0f
                        },
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

@Composable
private fun ActionCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    big: Boolean = false,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(if (big) 62.dp else 48.dp)
                .clip(CircleShape)
                .background(if (enabled) container else container.copy(alpha = 0.4f)),
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (enabled) tint else tint.copy(alpha = 0.4f),
                modifier = Modifier.size(if (big) 26.dp else 20.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FinishedState(
    reviewed: Int,
    title: String,
    pendingDeletions: Int,
    onReview: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            androidx.compose.ui.platform.LocalContext.current.getString(R.string.swipe_finished_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            androidx.compose.ui.platform.LocalContext.current.getString(R.string.swipe_finished_body, reviewed, title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (pendingDeletions > 0) {
            Button(onClick = onReview, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(androidx.compose.ui.platform.LocalContext.current.getString(R.string.swipe_review_now, pendingDeletions))
            }
            Spacer(Modifier.height(8.dp))
        }
        TextButton(onClick = onDone) {
            Text(androidx.compose.ui.platform.LocalContext.current.getString(R.string.action_done))
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(70.dp),
        )
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
}

private fun shareMedia(context: android.content.Context, item: MediaItem) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { if (item.isVideo) "video/*" else "image/*" }
            putExtra(android.content.Intent.EXTRA_STREAM, item.uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, "Share"))
    }
}

/** Drag + tap gestures kept in one modifier so taps don't fight the drag. */
private fun Modifier.pointerInputDrag(
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
): Modifier = this
    .then(
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = { onDragEnd() },
                onDragCancel = { onDragEnd() },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount)
                },
            )
        },
    )
    .then(
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { onTap() },
                onDoubleTap = { onDoubleTap() },
            )
        },
    )
