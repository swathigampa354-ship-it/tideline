package app.tideline.cleaner.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.screens.AlbumsScreen
import app.tideline.cleaner.ui.screens.DuplicatesScreen
import app.tideline.cleaner.ui.screens.ErrorScreen
import app.tideline.cleaner.ui.screens.GalleryScreen
import app.tideline.cleaner.ui.screens.HelpScreen
import app.tideline.cleaner.ui.screens.HistoryScreen
import app.tideline.cleaner.ui.screens.HomeScreen
import app.tideline.cleaner.ui.screens.MonthsScreen
import app.tideline.cleaner.ui.screens.OnThisDayScreen
import app.tideline.cleaner.ui.screens.OnboardingScreen
import app.tideline.cleaner.ui.screens.PaywallScreen
import app.tideline.cleaner.ui.screens.PermissionHelpScreen
import app.tideline.cleaner.ui.screens.PreviewScreen
import app.tideline.cleaner.ui.screens.PrivacyScreen
import app.tideline.cleaner.ui.screens.ResultScreen
import app.tideline.cleaner.ui.screens.ReviewScreen
import app.tideline.cleaner.ui.screens.SearchScreen
import app.tideline.cleaner.ui.screens.SecretEntryScreen
import app.tideline.cleaner.ui.screens.SecretGalleryScreen
import app.tideline.cleaner.ui.screens.SecretSetupScreen
import app.tideline.cleaner.ui.screens.SecretUnlockScreen
import app.tideline.cleaner.ui.screens.SettingsScreen
import app.tideline.cleaner.ui.screens.StatsScreen
import app.tideline.cleaner.ui.screens.StorageScreen
import app.tideline.cleaner.ui.screens.SupportScreen
import app.tideline.cleaner.ui.screens.SwipeScreen
import app.tideline.cleaner.ui.screens.TermsScreen
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel

@Composable
fun TidelineNavHost(
    startDestination: String,
    onManagedSubscription: () -> Unit,
) {
    val navController = rememberNavController()
    val graph = LocalAppGraph.current
    val permissions: PermissionViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val navigate: (String) -> Unit = remember(navController) {
        { route -> runCatching { navController.navigate(route) } }
    }
    val back: () -> Unit = { if (!navController.popBackStack()) navController.navigate(Routes.HOME) }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFinished = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
                onOpenPermissionsHelp = { navigate(Routes.PERMISSION_HELP) },
            )
        }
        composable(Routes.PERMISSIONS) {
            PermissionHelpScreen(onBack = back)
        }
        composable(Routes.HOME) {
            HomeScreen(onNavigate = navigate, permissions = permissions)
        }
        composable(Routes.MONTHS) { MonthsScreen(onNavigate = navigate, onBack = back) }
        composable(
            Routes.SWIPE,
            arguments = listOf(
                navArgument("category") { type = NavType.StringType; defaultValue = "all_photos" },
                navArgument("month") { type = NavType.StringType; defaultValue = "" },
                navArgument("extra") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "Cleanup" },
            ),
        ) { entry ->
            SwipeScreen(
                category = entry.arguments?.getString("category") ?: "all_photos",
                month = entry.arguments?.getString("month")?.takeIf { it.isNotBlank() },
                extra = entry.arguments?.getString("extra")?.takeIf { it.isNotBlank() },
                title = entry.arguments?.getString("title") ?: "Cleanup",
                onNavigate = navigate,
                onExit = back,
            )
        }
        composable(
            Routes.REVIEW,
            arguments = listOf(
                navArgument("scope") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "Review" },
            ),
        ) { entry ->
            ReviewScreen(
                scope = entry.arguments?.getString("scope") ?: "",
                title = entry.arguments?.getString("title") ?: "Review",
                onNavigate = navigate,
                onBack = back,
            )
        }
        composable(Routes.RESULT) {
            ResultScreen(onDone = { navController.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } }, onRetry = back)
        }
        composable(
            Routes.GALLERY,
            arguments = listOf(
                navArgument("source") { type = NavType.StringType; defaultValue = "category" },
                navArgument("value") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "Gallery" },
            ),
        ) { entry ->
            GalleryScreen(
                sourceKey = entry.arguments?.getString("source") ?: "category",
                value = entry.arguments?.getString("value") ?: "",
                title = entry.arguments?.getString("title") ?: "Gallery",
                onNavigate = navigate,
                onBack = back,
            )
        }
        composable(Routes.ALBUMS) { AlbumsScreen(onNavigate = navigate, onBack = back) }
        composable(Routes.SEARCH) { SearchScreen(onNavigate = navigate, onBack = back) }
        composable(
            Routes.DUPLICATES,
            arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "exact" }),
        ) { entry ->
            DuplicatesScreen(
                mode = entry.arguments?.getString("mode") ?: "exact",
                onNavigate = navigate,
                onBack = back,
            )
        }
        composable(Routes.ON_THIS_DAY) { OnThisDayScreen(onNavigate = navigate, onBack = back) }
        composable(Routes.HISTORY) { HistoryScreen(onBack = back, onNavigate = navigate) }
        composable(Routes.STATS) { StatsScreen(onBack = back) }
        composable(Routes.STORAGE) { StorageScreen(onBack = back, onNavigate = navigate) }
        composable(Routes.SETTINGS) { SettingsScreen(onNavigate = navigate, onBack = back) }
        composable(Routes.PRIVACY) { PrivacyScreen(onBack = back) }
        composable(Routes.TERMS) { TermsScreen(onBack = back) }
        composable(Routes.HELP) { HelpScreen(onBack = back) }
        composable(Routes.SUPPORT) { SupportScreen(onBack = back) }
        composable(Routes.PERMISSION_HELP) { PermissionHelpScreen(onBack = back) }
        composable(Routes.PAYWALL) {
            PaywallScreen(
                onClose = back,
                onManageSubscription = onManagedSubscription,
            )
        }
        composable(Routes.RESTORE) {
            PaywallScreen(onClose = back, onManageSubscription = onManagedSubscription)
        }
        composable(Routes.SECRET_SETUP) {
            SecretSetupScreen(
                onDone = { navController.navigate(Routes.SECRET_GALLERY) { popUpTo(Routes.SECRET_SETUP) { inclusive = true } } },
                onBack = back,
            )
        }
        composable(Routes.SECRET_UNLOCK) {
            SecretUnlockScreen(
                onUnlocked = { navController.navigate(Routes.SECRET_GALLERY) { popUpTo(Routes.SECRET_UNLOCK) { inclusive = true } } },
                onBack = back,
            )
        }
        composable(Routes.SECRET_GALLERY) { SecretGalleryScreen(onNavigate = navigate, onBack = back) }
        composable(Routes.SECRET_GALLERY + "Entry") { SecretEntryScreen(onNavigate = navigate, onBack = back) }
        composable(
            Routes.PREVIEW,
            arguments = listOf(navArgument("mediaId") { type = NavType.LongType; defaultValue = -1L }),
        ) { entry ->
            PreviewScreen(
                mediaId = entry.arguments?.getLong("mediaId") ?: -1L,
                onBack = back,
            )
        }
        composable(
            Routes.ERROR,
            arguments = listOf(navArgument("message") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            ErrorScreen(
                message = entry.arguments?.getString("message") ?: "",
                onRetry = { navController.popBackStack() },
                onHome = { navController.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
            )
        }
    }
}
