package app.tideline.cleaner.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.SafeAsyncImage
import app.tideline.cleaner.ui.components.VideoPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Full-screen photo/video viewer with pinch + double-tap zoom. */
@Composable
fun PreviewScreen(mediaId: Long, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    var item by remember { mutableStateOf<MediaItem?>(null) }
    var loading by remember { mutableStateOf(true) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(mediaId) {
        item = withContext(Dispatchers.IO) { graph.media.find(mediaId) }
        loading = false
    }
    BackHandler { onBack() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (loading) {
            LoadingState("Loading…")
        } else {
            val current = item
            if (current == null) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("This item is no longer available", color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "It may have been deleted or moved outside Tideline.",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } else if (current.isVideo) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    VideoPreview(current, Modifier.fillMaxSize(), autoPlay = true)
                }
            } else {
                SafeAsyncImage(
                    uri = current.uri,
                    contentDescription = current.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = pan.x
                            translationY = pan.y
                        }
                        .transformable(
                            state = rememberTransformableState { zoom, panChange, _ ->
                                scale = (scale * zoom).coerceIn(1f, 6f)
                                pan = if (scale > 1f) pan + panChange else Offset.Zero
                            },
                        ),
                )
            }

            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.4f)).fillMaxSize(0.001f),
                ) {}
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
                }
            }

            val info = item
            if (info != null) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            info.name,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                        Text(
                            buildString {
                                append(Formatters.dateTime(info.dateTakenMs))
                                append(" · ")
                                append(Formatters.bytes(info.sizeBytes))
                                if (info.width > 0) {
                                    append(" · ")
                                    append(Formatters.resolution(info.width, info.height))
                                }
                            },
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Double-tap or pinch to zoom",
                        color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}
