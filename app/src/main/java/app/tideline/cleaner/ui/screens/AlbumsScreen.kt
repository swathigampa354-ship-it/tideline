package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.local.db.CollectionEntity
import app.tideline.cleaner.data.model.AlbumBucket
import app.tideline.cleaner.data.model.MonthGroup
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AlbumsScreen(
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    val graph = LocalAppGraph.current
    var loading by remember { mutableStateOf(true) }
    var albums by remember { mutableStateOf<List<AlbumBucket>>(emptyList()) }
    var months by remember { mutableStateOf<List<MonthGroup>>(emptyList()) }
    var collections by remember { mutableStateOf<List<CollectionEntity>>(emptyList()) }
    var showNewCollection by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        albums = withContext(Dispatchers.IO) { graph.media.albums() }
        months = withContext(Dispatchers.IO) { graph.media.months() }
        loading = false
    }
    val collectionFlow = remember { graph.database.collections().observeAll() }
    val observedCollections by collectionFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    collections = observedCollections

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = "Albums & folders",
            subtitle = "${albums.size} folders · ${months.size} months",
            onBack = onBack,
            actions = {
                TextButton(onClick = { showNewCollection = true }) { Text("New list") }
            },
        )
        if (loading) {
            LoadingState()
            return@Column
        }
        if (albums.isEmpty() && months.isEmpty()) {
            EmptyState(
                title = "No albums found",
                body = "Once your device has photos, its folders and months show up here.",
                icon = Icons.Filled.Folder,
            )
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (collections.isNotEmpty()) {
                item { SectionLabel("Your collections") }
                items(collections, key = { it.id }) { collection ->
                    AlbumRow(
                        title = collection.name,
                        subtitle = "Custom collection",
                        onClick = {
                            onNavigate(Routes.gallery("collection", collection.id.toString(), collection.name))
                        },
                    )
                }
            }
            item { SectionLabel("Months") }
            items(months, key = { it.key }) { month ->
                AlbumRow(
                    title = month.label,
                    subtitle = "${month.itemCount} items · ${Formatters.bytes(month.totalBytes)}",
                    onClick = {
                        onNavigate(
                            Routes.swipe(
                                category = "month",
                                title = month.label,
                                month = month.key,
                            ),
                        )
                    },
                )
            }
            item { SectionLabel("Folders") }
            items(albums, key = { it.bucketId + it.name }) { album ->
                AlbumRow(
                    title = album.name,
                    subtitle = "${album.itemCount} items · ${Formatters.bytes(album.totalBytes)}",
                    onClick = {
                        onNavigate(Routes.gallery("album", album.bucketId, album.name))
                    },
                )
            }
        }
    }

    if (showNewCollection) {
        AlertDialog(
            onDismissRequest = { showNewCollection = false },
            title = { Text("New collection") },
            text = {
                Column {
                    Text(
                        "Group media you want to handle together — nothing is deleted by making a list.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        showNewCollection = false
                        newName = ""
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                graph.database.collections().insert(
                                    CollectionEntity(name = name, createdAt = System.currentTimeMillis()),
                                )
                            }
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewCollection = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun AlbumRow(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { }
                    .then(Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun unusedIcon() = Icons.Filled.CreateNewFolder
