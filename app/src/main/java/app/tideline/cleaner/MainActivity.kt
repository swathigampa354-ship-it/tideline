package app.tideline.cleaner

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.local.prefs.AppPreferences
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.navigation.Routes
import app.tideline.cleaner.ui.navigation.TidelineNavHost
import app.tideline.cleaner.ui.theme.TidelineTheme
import kotlinx.coroutines.launch

/**
 * Single-activity host. Extends FragmentActivity so BiometricPrompt can attach a
 * Fragment while Compose owns the UI.
 */
class MainActivity : FragmentActivity() {

    private lateinit var graph: AppGraph

    private var startRoute = Routes.HOME
    private var onboardingKnown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        graph = (application as TidelineApp).graph

        var ready = false
        splash.setKeepOnScreenCondition { !ready }

        lifecycleScope.launch {
            val prefs = graph.preferences.current()
            startRoute = when {
                !prefs.onboardingComplete -> Routes.ONBOARDING
                else -> destinationFromIntent(intent) ?: Routes.HOME
            }
            onboardingKnown = true
            ready = true
        }

        setContent {
            val prefsState by graph.preferences.flow.collectAsStateWithLifecycle(
                initialValue = AppPreferences(),
            )
            var decidedStart by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(onboardingKnown) {
                if (decidedStart == null && onboardingKnown) decidedStart = startRoute
            }

            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                val timeout = prefsState.secretLockTimeoutMinutes
                graph.secretSpace.lockIfIdle(if (timeout <= 0) 0 else timeout)
            }

            TidelineTheme(
                themeMode = prefsState.themeMode,
                dynamicColor = prefsState.dynamicColor,
                content = {
                    CompositionLocalProvider(LocalAppGraph provides graph) {
                        val start = decidedStart ?: Routes.HOME
                        TidelineNavHost(
                            startDestination = start,
                            onManagedSubscription = { openPlaySubscriptions() },
                        )
                    }
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun destinationFromIntent(intent: Intent?): String? {
        val destination = intent?.getStringExtra(EXTRA_DESTINATION) ?: return null
        return when (destination) {
            "home" -> Routes.HOME
            "storage" -> Routes.STORAGE
            "continue" -> continueRoute()
            "onthisday" -> Routes.ON_THIS_DAY
            else -> null
        }
    }

    private fun continueRoute(): String {
        val session = kotlinx.coroutines.runBlocking { graph.sessions.unfinishedSession() }
        return if (session != null) {
            Routes.swipe(session.categoryKey, session.title)
        } else {
            Routes.MONTHS
        }
    }

    private fun openPlaySubscriptions() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://play.google.com/store/account/subscriptions?package=${packageName}")
        }
        runCatching { startActivity(intent) }
            .onFailure { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions"))) } }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) graph.billing.shutdown()
    }

    companion object {
        const val EXTRA_DESTINATION = "destination"
    }
}
