package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.BuildConfig
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.billing.Entitlement
import app.tideline.cleaner.data.local.prefs.AppPreferences
import app.tideline.cleaner.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val prefs: AppPreferences = AppPreferences(),
    val entitlement: Entitlement? = null,
    val clearing: Boolean = false,
    val cleared: Boolean = false,
)

class SettingsViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { graph.preferences.flow.collect { _state.value = _state.value.copy(prefs = it) } }
        viewModelScope.launch { graph.entitlements.entitlement.collect { _state.value = _state.value.copy(entitlement = it) } }
    }

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { graph.preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { graph.preferences.setDynamicColor(enabled) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { graph.preferences.setHaptics(enabled) }

    fun setReminders(enabled: Boolean) = viewModelScope.launch {
        graph.preferences.setReminders(enabled)
        val prefs = graph.preferences.current()
        graph.scheduler.scheduleReminders(enabled, prefs.reminderHour, prefs.reminderMinute)
    }

    fun setReminderTime(hour: Int, minute: Int) = viewModelScope.launch {
        graph.preferences.setReminderTime(hour, minute)
        val prefs = graph.preferences.current()
        if (prefs.remindersEnabled) graph.scheduler.scheduleReminders(true, hour, minute)
    }

    fun setAnalyticsConsent(enabled: Boolean) =
        viewModelScope.launch { graph.preferences.setAnalyticsConsent(enabled) }

    fun setDebugPremium(enabled: Boolean) =
        viewModelScope.launch { graph.entitlements.setDebugPremium(enabled) }

    /** "Delete my data": wipes app state, not the user's media. */
    fun deleteMyData(onDone: () -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(clearing = true)
            withContext(Dispatchers.IO) {
                graph.database.runInTransaction { }
                graph.database.purge().purgeEverything(
                    graph.database.decisions(),
                    graph.database.sessions(),
                    graph.database.history(),
                    graph.database.fingerprints(),
                    graph.database.ignores(),
                    graph.database.archive(),
                    graph.database.favorites(),
                    graph.database.collections(),
                    graph.database.scanJobs(),
                    graph.database.stats(),
                )
                graph.secretSpace.destroyVault()
                graph.preferences.clearAll()
            }
            _state.value = _state.value.copy(clearing = false, cleared = true)
            onDone()
        }
    }

    fun deleteSecretSpace() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { graph.secretSpace.destroyVault() }
            graph.preferences.setSecretPasscodeEnabled(false)
        }
    }

    fun versionName(): String = BuildConfig.VERSION_NAME
}
