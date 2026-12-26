package app.tideline.cleaner.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.BuildConfig
import app.tideline.cleaner.R
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.Pill
import app.tideline.cleaner.ui.components.TidelineTopBar
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.theme.ThemeMode
import app.tideline.cleaner.ui.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmVault by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = context.getString(R.string.settings_title), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item { GroupLabel("Appearance") }
            item {
                SettingsRow(
                    title = context.getString(R.string.settings_appearance),
                    subtitle = when (state.prefs.themeMode) {
                        ThemeMode.SYSTEM -> "Following system"
                        ThemeMode.LIGHT -> "Light"
                        ThemeMode.DARK -> "Dark"
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            Pill(
                                text = when (mode) {
                                    ThemeMode.SYSTEM -> "Auto"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                },
                                selected = state.prefs.themeMode == mode,
                                onClick = { vm.setTheme(mode) },
                            )
                        }
                    }
                }
            }
            item {
                ToggleRow(
                    title = context.getString(R.string.settings_dynamic),
                    subtitle = "Use your wallpaper colours on Android 12+",
                    checked = state.prefs.dynamicColor,
                    onCheckedChange = { vm.setDynamicColor(it) },
                )
            }
            item {
                ToggleRow(
                    title = context.getString(R.string.settings_haptics),
                    subtitle = "Vibrate on swipe decisions",
                    checked = state.prefs.hapticsEnabled,
                    onCheckedChange = { vm.setHaptics(it) },
                )
            }

            item { GroupLabel("Cleanup") }
            item {
                ToggleRow(
                    title = context.getString(R.string.settings_reminders),
                    subtitle = context.getString(R.string.settings_reminders_sub),
                    checked = state.prefs.remindersEnabled,
                    onCheckedChange = { vm.setReminders(it) },
                )
            }
            item {
                SettingsRow(
                    title = context.getString(R.string.settings_reminder_time),
                    subtitle = "%02d:%02d".format(state.prefs.reminderHour, state.prefs.reminderMinute),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(9, 13, 19, 21).forEach { hour ->
                            Pill(
                                text = "%02d:00".format(hour),
                                selected = state.prefs.reminderHour == hour,
                                onClick = { vm.setReminderTime(hour, 0) },
                            )
                        }
                    }
                }
            }
            item {
                SettingsRow(
                    title = context.getString(R.string.settings_storage_access),
                    subtitle = when {
                        state.entitlement?.offlineGraceActive == true -> "Offline grace period active"
                        else -> context.getString(R.string.settings_storage_access_ok)
                    },
                ) {
                    NavRow(title = "Manage") { onNavigate(Routes.PERMISSION_HELP) }
                }
            }

            item { GroupLabel("Premium") }
            item {
                SettingsRow(
                    title = if (state.entitlement?.isPremium == true) {
                        context.getString(R.string.paywall_premium_active)
                    } else {
                        context.getString(R.string.paywall_free_plan)
                    },
                    subtitle = when {
                        state.entitlement?.isPremium == true -> "Source: ${state.entitlement?.source}"
                        else -> "${state.entitlement?.freeSwipesRemainingToday} of " +
                            "${state.entitlement?.dailyFreeSwipes} swipes left today"
                    },
                ) {
                    NavRow(title = "Manage") { onNavigate(Routes.PAYWALL) }
                }
            }
            if (BuildConfig.ALLOW_DEBUG_ENTITLEMENT_TOGGLE) {
                item {
                    ToggleRow(
                        title = context.getString(R.string.settings_debug_entitlement),
                        subtitle = context.getString(R.string.settings_debug_entitlement_sub),
                        checked = state.prefs.debugUnlocked,
                        onCheckedChange = { vm.setDebugPremium(it) },
                    )
                }
            }

            item { GroupLabel("Privacy & data") }
            item { PrivacyToggle(state.prefs.analyticsConsent, vm) }
            item {
                SettingsRow(
                    title = context.getString(R.string.settings_delete_data),
                    subtitle = context.getString(R.string.settings_delete_data_body),
                ) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                }
            }
            item {
                SettingsRow(
                    title = "Secret Space",
                    subtitle = if (state.prefs.secretPasscodeEnabled) "Configured on this device" else "Not set up",
                ) {
                    TextButton(onClick = { confirmVault = true }) { Text("Remove") }
                }
            }

            item { GroupLabel("About") }
            item { NavRowBlock(context.getString(R.string.settings_privacy)) { onNavigate(Routes.PRIVACY) } }
            item { NavRowBlock(context.getString(R.string.settings_terms)) { onNavigate(Routes.TERMS) } }
            item { NavRowBlock(context.getString(R.string.settings_help)) { onNavigate(Routes.HELP) } }
            item { NavRowBlock(context.getString(R.string.settings_support)) { onNavigate(Routes.SUPPORT) } }
            item {
                SettingsRow(
                    title = context.getString(R.string.settings_version, vm.versionName()),
                    subtitle = "No account, no cloud, no media upload",
                ) {}
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(context.getString(R.string.settings_delete_data)) },
            text = { Text(context.getString(R.string.settings_delete_data_body)) },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    vm.deleteMyData { }
                    onNavigate(Routes.ONBOARDING)
                }) { Text("Delete my data") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    if (confirmVault) {
        AlertDialog(
            onDismissRequest = { confirmVault = false },
            title = { Text("Remove Secret Space?") },
            text = { Text("All encrypted files in the vault are deleted. This cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    confirmVault = false
                    vm.deleteSecretSpace()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmVault = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PrivacyToggle(consent: Boolean, vm: SettingsViewModel) {
    ToggleRow(
        title = "Anonymous usage statistics",
        subtitle = "Off by default. Tideline never sends media, file names or thumbnails anywhere.",
        checked = consent,
        onCheckedChange = { vm.setAnalyticsConsent(it) },
    )
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            trailing()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun NavRowBlock(title: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            androidx.compose.material3.Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun NavRow(title: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(title) }
}

@Composable
fun SupportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val email = context.getString(R.string.support_email)
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = context.getString(R.string.support_title), onBack = onBack)
        Column(Modifier.padding(20.dp)) {
            Text(context.getString(R.string.support_body), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(email, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                runCatching {
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = android.net.Uri.parse("mailto:$email")
                        putExtra(Intent.EXTRA_SUBJECT, "Tideline support")
                    }
                    context.startActivity(intent)
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Email support") }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("email", email))
                copied = true
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (copied) "Copied" else context.getString(R.string.support_copy))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Please don't send photos from your library. Screenshots of error messages are enough and safer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
