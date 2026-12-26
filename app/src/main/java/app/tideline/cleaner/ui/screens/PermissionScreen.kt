package app.tideline.cleaner.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.PrimaryButton
import app.tideline.cleaner.ui.viewmodel.MediaAccess
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel

@Composable
fun rememberPermissionViewModel(): PermissionViewModel {
    val graph = LocalAppGraph.current
    return viewModel(factory = TidelineViewModelFactory(graph))
}

fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

@Composable
fun PermissionScreen(
    onGranted: () -> Unit,
    permissions: PermissionViewModel = rememberPermissionViewModel(),
) {
    val context = LocalContext.current
    val state by permissions.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        permissions.refresh(context)
    }

    if (state.mediaAccess != MediaAccess.DENIED) {
        onGranted()
    }

    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.PhotoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            context.getString(R.string.perm_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            context.getString(R.string.perm_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton(
            label = context.getString(R.string.perm_allow),
            onClick = { launcher.launch(permissions.mediaPermissions()) },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { openAppSettings(context) }) {
            Text(context.getString(R.string.perm_open_settings))
        }
        if (state.firstRequestDone) {
            Text(
                context.getString(R.string.perm_denied_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Full-screen "settings required" state for a permanent denial. */
@Composable
fun PermissionHelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val permissions = rememberPermissionViewModel()
    val state by permissions.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions.refresh(context) }

    PermissionScaffold(title = context.getString(R.string.perm_denied_title), onBack = onBack) {
        Text(
            context.getString(R.string.perm_why_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Status: " + when (state.mediaAccess) {
                MediaAccess.FULL -> "granted"
                MediaAccess.PARTIAL -> "limited — only selected items"
                MediaAccess.DENIED -> "not granted"
            },
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            label = context.getString(R.string.perm_allow),
            onClick = { launcher.launch(permissions.mediaPermissions()) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { openAppSettings(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(context.getString(R.string.perm_open_settings))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Steps: open Settings → Apps → Tideline → Permissions → Photos and videos → “Allow all”. " +
                "Tideline never uploads your media; read access is used only to display and analyse files on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun PermissionScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

private fun unusedManifestReference() = Manifest.permission.READ_MEDIA_IMAGES
