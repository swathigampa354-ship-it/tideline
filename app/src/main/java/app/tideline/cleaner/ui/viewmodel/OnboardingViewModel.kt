package app.tideline.cleaner.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.scan.ScanScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class OnboardingViewModel(
    private val graph: AppGraph,
    val permissions: PermissionViewModel,
) : ViewModel() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _step = MutableStateFlow(0)
    val step: StateFlow<Int> = _step.asStateFlow()

    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished.asStateFlow()

    val totalSteps = 5 // welcome, gestures, privacy, permission, plan

    fun next() {
        if (_step.value < totalSteps - 1) _step.value = _step.value + 1
    }

    fun back() {
        if (_step.value > 0) _step.value = _step.value - 1
    }

    fun goTo(step: Int) {
        _step.value = step.coerceIn(0, totalSteps - 1)
    }

    fun complete(context: Context, scheduleReminders: Boolean) {
        scope.launch {
            graph.preferences.setOnboardingComplete(true)
            if (scheduleReminders) {
                graph.preferences.setReminders(true)
                val prefs = graph.preferences.current()
                graph.scheduler.scheduleReminders(true, prefs.reminderHour, prefs.reminderMinute)
            }
            if (permissions.state.value.mediaAccess != MediaAccess.DENIED) {
                graph.scheduler.startScan(force = false)
            }
            _finished.value = true
        }
    }

    fun isOnboarded(): Boolean = runCatching {
        kotlinx.coroutines.runBlocking { graph.preferences.current().onboardingComplete }
    }.getOrDefault(false)

    override fun onCleared() {
        super.onCleared()
    }

    companion object {
        fun scanUniqueName() = ScanScheduler.UNIQUE_SCAN
    }
}
