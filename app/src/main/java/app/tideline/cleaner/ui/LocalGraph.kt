package app.tideline.cleaner.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.ui.viewmodel.DuplicatesViewModel
import app.tideline.cleaner.ui.viewmodel.GalleryViewModel
import app.tideline.cleaner.ui.viewmodel.HomeViewModel
import app.tideline.cleaner.ui.viewmodel.MonthsViewModel
import app.tideline.cleaner.ui.viewmodel.OnThisDayViewModel
import app.tideline.cleaner.ui.viewmodel.OnboardingViewModel
import app.tideline.cleaner.ui.viewmodel.PaywallViewModel
import app.tideline.cleaner.ui.viewmodel.PermissionViewModel
import app.tideline.cleaner.ui.viewmodel.ResultViewModel
import app.tideline.cleaner.ui.viewmodel.ReviewViewModel
import app.tideline.cleaner.ui.viewmodel.SecretViewModel
import app.tideline.cleaner.ui.viewmodel.SettingsViewModel
import app.tideline.cleaner.ui.viewmodel.StatsViewModel
import app.tideline.cleaner.ui.viewmodel.SwipeViewModel

val LocalAppGraph = staticCompositionLocalOf<AppGraph> {
    error("AppGraph not provided")
}

/**
 * One factory for every ViewModel. Explicit rather than reflection based so the
 * dependency graph stays obvious and testable.
 */
class TidelineViewModelFactory(private val graph: AppGraph) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(graph)
        modelClass.isAssignableFrom(MonthsViewModel::class.java) ->
            MonthsViewModel(graph.media, graph.sessions)
        modelClass.isAssignableFrom(SwipeViewModel::class.java) -> SwipeViewModel(graph)
        modelClass.isAssignableFrom(ReviewViewModel::class.java) -> ReviewViewModel(graph)
        modelClass.isAssignableFrom(ResultViewModel::class.java) -> ResultViewModel(graph)
        modelClass.isAssignableFrom(GalleryViewModel::class.java) -> GalleryViewModel(graph)
        modelClass.isAssignableFrom(DuplicatesViewModel::class.java) -> DuplicatesViewModel(graph)
        modelClass.isAssignableFrom(OnThisDayViewModel::class.java) -> OnThisDayViewModel(graph)
        modelClass.isAssignableFrom(SecretViewModel::class.java) -> SecretViewModel(graph)
        modelClass.isAssignableFrom(PaywallViewModel::class.java) -> PaywallViewModel(graph)
        modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(graph)
        modelClass.isAssignableFrom(StatsViewModel::class.java) -> StatsViewModel(graph)
        modelClass.isAssignableFrom(PermissionViewModel::class.java) -> PermissionViewModel(graph)
        modelClass.isAssignableFrom(OnboardingViewModel::class.java) ->
            OnboardingViewModel(graph, PermissionViewModel(graph))
        else -> error("No ViewModel registered for ${modelClass.name}")
    } as T
}
