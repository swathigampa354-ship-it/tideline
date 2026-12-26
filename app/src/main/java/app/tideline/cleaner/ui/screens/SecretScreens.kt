package app.tideline.cleaner.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.secret.BiometricVault
import app.tideline.cleaner.data.secret.UnlockedSecretItem
import app.tideline.cleaner.data.secret.VaultState
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.viewmodel.SecretViewModel
import coil.compose.AsyncImage

/** Blocks screenshots/recents thumbnails while a sensitive screen is visible. */
@Composable
fun SecureScreen(enabled: Boolean = true) {
    val context = LocalContext.current
    val activity = context as? Activity
    DisposableEffect(enabled) {
        val window = activity?.window
        if (enabled) {
            window?.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
fun SecretEntryScreen(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val vm: SecretViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.checkPremium() }
    LaunchedEffect(state.vault) {
        when (state.vault) {
            VaultState.NotConfigured -> onNavigate(Routes.SECRET_SETUP)
            VaultState.Locked -> onNavigate(Routes.SECRET_UNLOCK)
            is VaultState.Unlocked -> onNavigate(Routes.SECRET_GALLERY)
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        if (state.premiumRequired) {
            EmptyState(
                title = "Secret Space is a Premium feature",
                body = graph.let { "Keep selected photos private in an encrypted vault on this device." },
                icon = Icons.Filled.Lock,
                actionLabel = "See Premium",
                onAction = { onNavigate(Routes.PAYWALL) },
            )
        } else {
            LoadingState("Preparing Secret Space…")
        }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
fun SecretSetupScreen(onDone: () -> Unit, onBack: () -> Unit) {
    SecureScreen()
    val graph = LocalAppGraph.current
    val vm: SecretViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var passcode by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var acknowledged by remember { mutableStateOf(false) }

    LaunchedEffect(state.vault) {
        if (state.vault is VaultState.Unlocked) onDone()
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Spacer(Modifier.height(32.dp))
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Create your Secret Space", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Files you move here are encrypted with your passcode. They are hidden from the normal " +
                "library view only after you confirm Android's delete dialog.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = passcode,
            onValueChange = { passcode = it },
            label = { Text("Passcode (6+ characters)") },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = "Toggle passcode visibility",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = { Text("Confirm passcode") },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "There is no passcode reset. If you forget it, files in Secret Space cannot be " +
                    "opened again — not even by us. Tideline never uploads them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Checkbox(
                checked = acknowledged,
                onCheckedChange = { acknowledged = it },
            )
            Text("I understand there is no recovery", style = MaterialTheme.typography.bodySmall)
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { vm.setup(passcode, confirm) },
            enabled = acknowledged && passcode.length >= 6 && passcode == confirm,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Create Secret Space") }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

@Composable
fun SecretUnlockScreen(onUnlocked: () -> Unit, onBack: () -> Unit) {
    SecureScreen()
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: SecretViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var passcode by remember { mutableStateOf("") }
    val activity = context as? FragmentActivity

    LaunchedEffect(state.vault) {
        if (state.vault is VaultState.Unlocked) onUnlocked()
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Unlock Secret Space", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Enter your passcode to continue.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = passcode,
            onValueChange = { passcode = it },
            label = { Text("Passcode") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        state.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.unlock(passcode) },
            enabled = passcode.isNotEmpty() && !state.loading,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Unlock") }

        if (activity != null) {
            val biometrics = remember { BiometricVault(activity) }
            if (biometrics.canUseBiometrics() && graph.database.let { true }) {
                TextButton(onClick = {
                    val sealed = graph.secretSpace.biometricSealed()
                    if (sealed == null) {
                        // First biometric use: bind the current session key.
                        graph.secretSpace.exportRawKeyForBiometrics()?.let { raw ->
                            val cipher = biometrics.prepareEncryptCipher()
                            biometrics.showPrompt(
                                cipher = cipher,
                                title = "Enable biometric unlock",
                                subtitle = "Confirm to store a protected key copy",
                                onSuccess = { authorized ->
                                    val sealedKey = biometrics.sealWithCipher(authorized, raw)
                                    graph.secretSpace.storeBiometricSealed(sealedKey.encode())
                                },
                                onError = { },
                            )
                        }
                    } else {
                        val decoded = BiometricVault.SealedKey.decode(sealed)
                        if (decoded != null) {
                            val cipher = biometrics.prepareDecryptCipher(decoded)
                            biometrics.showPrompt(
                                cipher = cipher,
                                title = "Unlock Secret Space",
                                subtitle = "Use your fingerprint or face",
                                onSuccess = { authorized ->
                                    val raw = biometrics.unsealWithCipher(authorized, decoded)
                                    vm.unlockWithBiometricKey(raw)
                                },
                                onError = { },
                            )
                        }
                    }
                }) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Use biometrics")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Forgotten passcodes can't be reset. If you lose it, the encrypted files stay locked " +
                "unless you still have them elsewhere.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
fun SecretGalleryScreen(
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    SecureScreen()
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: SecretViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<UnlockedSecretItem?>(null) }
    var confirmDeleteVault by remember { mutableStateOf(false) }

    LaunchedEffect(state.vault) {
        if (state.vault is VaultState.Locked) onNavigate(Routes.SECRET_UNLOCK)
        if (state.vault == VaultState.NotConfigured) onNavigate(Routes.SECRET_SETUP)
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20),
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.importUris(uris) { sender, _ -> }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(
            title = "Secret Space",
            subtitle = "${state.items.size} encrypted items",
            onBack = {
                vm.lock()
                onBack()
            },
            actions = {
                TextButton(onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                }) { Text("Add") }
            },
        )

        if (state.loading) {
            LoadingState("Encrypting…")
        }
        if (state.items.isEmpty()) {
            EmptyState(
                title = "Secret Space is empty",
                body = "Tap Add to choose photos or videos from your library. They are encrypted " +
                    "on this device and removed from the normal gallery after you confirm.",
                icon = Icons.Filled.LockOpen,
                actionLabel = "Add items",
                onAction = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    val thumb = state.thumbnails[item.id]
                    Box(
                        Modifier
                            .height(120.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { selected = item },
                    ) {
                        if (thumb != null) {
                            AsyncImage(
                                model = thumb,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.Center),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Surface(tonalElevation = 3.dp) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Locked automatically after ${'$'}{1} minute of inactivity",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { confirmDeleteVault = true }) { Text("Remove vault") }
            }
        }
    }

    if (selected != null) {
        val item = selected!!
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.displayName) },
            text = {
                Column {
                    Text("${Formatters.bytes(item.sizeBytes)} · ${Formatters.date(item.addedAt)}")
                    Spacer(Modifier.height(8.dp))
                    Text("Encrypted with AES-256-GCM using your passcode.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        vm.exportCopy(item)
                        selected = null
                    }) { Text("Export copy") }
                    TextButton(onClick = {
                        vm.restoreToLibrary(item)
                        selected = null
                    }) { Text("Restore") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.deleteItem(item)
                    selected = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
        )
    }

    if (confirmDeleteVault) {
        AlertDialog(
            onDismissRequest = { confirmDeleteVault = false },
            title = { Text("Remove Secret Space?") },
            text = { Text("Every encrypted file in the vault is deleted permanently. Your other photos are untouched.") },
            confirmButton = {
                Button(onClick = {
                    confirmDeleteVault = false
                    vm.destroyVault()
                }) { Text("Delete vault") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteVault = false }) { Text("Cancel") } },
        )
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            kotlinx.coroutines.delay(1500)
            vm.consumeMessage()
        }
    }
}
