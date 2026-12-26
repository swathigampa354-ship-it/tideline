package app.tideline.cleaner.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.tideline.cleaner.ui.viewmodel.OnboardingViewModel
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    onOpenPermissionsHelp: () -> Unit,
) {
    val graph = LocalAppGraph.current
    val factory = TidelineViewModelFactory(graph)
    val vm: OnboardingViewModel = viewModel(factory = factory)
    val permissions: PermissionViewModel = viewModel(factory = factory)
    val step by vm.step.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    val permState by permissions.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { vm.totalSteps })

    LaunchedEffect(step) { pagerState.animateScrollToPage(step) }
    LaunchedEffect(pagerState.currentPage) { vm.goTo(pagerState.currentPage) }
    LaunchedEffect(permState.mediaAccess) {
        if (permState.mediaAccess != MediaAccess.DENIED) permissions.markRequested()
    }
    LaunchedEffect(Unit) { permissions.refresh(context) }
    LaunchedEffect(finished) { if (finished) onFinished() }

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions.refresh(context) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { permissions.refresh(context) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                IconButton(onClick = { vm.back() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.complete(context, scheduleReminders = false) }) {
                Text("Skip")
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
            userScrollEnabled = true,
        ) { page ->
            when (page) {
                0 -> OnboardPage(
                    icon = { Icon(Icons.Filled.SwipeLeft, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
                    title = context.getString(R.string.onboard_welcome_title),
                    body = context.getString(R.string.onboard_welcome_body),
                )
                1 -> OnboardPage(
                    icon = { Icon(Icons.Filled.DeleteOutline, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
                    title = context.getString(R.string.onboard_gesture_title),
                    body = "",
                    content = {
                        GestureRow("Swipe right", context.getString(R.string.onboard_gesture_right))
                        GestureRow("Swipe left", context.getString(R.string.onboard_gesture_left))
                        GestureRow("Tap the card", context.getString(R.string.onboard_gesture_undo))
                    },
                )
                2 -> OnboardPage(
                    icon = { Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
                    title = context.getString(R.string.onboard_privacy_title),
                    body = context.getString(R.string.onboard_privacy_body),
                )
                3 -> OnboardPage(
                    icon = { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
                    title = context.getString(R.string.onboard_permission_title),
                    body = context.getString(R.string.onboard_permission_body),
                    content = {
                        when (permState.mediaAccess) {
                            MediaAccess.FULL -> PermissionStatus(
                                "Photos and videos: allowed",
                                confirmed = true,
                            )
                            MediaAccess.PARTIAL -> PermissionStatus(
                                "Limited access: only the items you picked are visible",
                                confirmed = false,
                            )
                            MediaAccess.DENIED -> PrimaryButton(
                                label = context.getString(R.string.perm_allow),
                                onClick = { mediaLauncher.launch(permissions.mediaPermissions()) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        NotificationPrompt(
                            granted = permState.notificationsGranted,
                            onRequest = {
                                val perms = permissions.notificationPermissions()
                                if (perms.isNotEmpty()) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        )
                        if (permState.firstRequestDone && permState.mediaAccess == MediaAccess.DENIED) {
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = onOpenPermissionsHelp) {
                                Text(context.getString(R.string.perm_open_settings))
                            }
                        }
                    },
                )
                else -> OnboardPage(
                    icon = { Icon(Icons.Filled.Check, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) },
                    title = context.getString(R.string.onboard_plan_title),
                    body = context.getString(R.string.onboard_plan_body),
                    content = {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Free forever", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "50 swipes a day, month-by-month cleanup, screenshots and blurry photo detection.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                )
            }
        }

        Column(Modifier.padding(20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(vm.totalSteps) { index ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (index == step) 22.dp else 8.dp, 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == step) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                    )
                }
            }
            Button(
                onClick = {
                    if (step == vm.totalSteps - 1) vm.complete(context, scheduleReminders = false) else vm.next()
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) {
                Text(if (step == vm.totalSteps - 1) "Start swiping" else "Continue")
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun OnboardPage(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    content: @Composable (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Spacer(Modifier.height(28.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        if (body.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (content != null) {
            Spacer(Modifier.height(28.dp))
            content()
        }
    }
}

@Composable
private fun GestureRow(label: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PermissionStatus(text: String, confirmed: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Check,
            contentDescription = null,
            tint = if (confirmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NotificationPrompt(granted: Boolean, onRequest: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Daily reminders", style = MaterialTheme.typography.titleSmall)
            Text(
                if (granted) "Enabled" else "Optional — you can skip this",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!granted) {
            TextButton(onClick = onRequest) { Text("Allow") }
        }
    }
}
