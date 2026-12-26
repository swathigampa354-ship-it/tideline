package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.data.local.db.SessionEntity
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MonthGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MonthRow(
    val group: MonthGroup,
    val reviewed: Int,
    val total: Int,
    val pendingDeletions: Int,
) {
    val fraction: Float get() = if (total <= 0) 0f else (reviewed.toFloat() / total).coerceIn(0f, 1f)
    val complete: Boolean get() = total > 0 && reviewed >= total
}

data class MonthsUiState(
    val loading: Boolean = true,
    val months: List<MonthRow> = emptyList(),
    val error: String? = null,
)

class MonthsViewModel(
    private val media: MediaRepository,
    private val sessions: app.tideline.cleaner.data.session.SessionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(MonthsUiState())
    val state: StateFlow<MonthsUiState> = _state.asStateFlow()

    private var sessionCache: List<SessionEntity> = emptyList()

    init {
        viewModelScope.launch {
            sessions.observeSessions().collect { list ->
                sessionCache = list
                if (!_state.value.loading) rebuild(_state.value.months.map { it.group })
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { withContext(Dispatchers.IO) { media.months() } }
                .onSuccess { groups ->
                    rebuild(groups)
                    _state.value = _state.value.copy(loading = false)
                }
                .onFailure { t ->
                    _state.value = _state.value.copy(loading = false, error = t.message ?: "Could not read months")
                }
        }
    }

    private fun rebuild(groups: List<MonthGroup>) {
        val byScope = sessionCache.associateBy { it.scopeKey }
        val rows = groups.map { group ->
            val scope = sessions.monthScopeKey(group.year, group.month)
            val session = byScope[scope]
            MonthRow(
                group = group,
                reviewed = session?.reviewed ?: 0,
                total = group.itemCount,
                pendingDeletions = 0,
            )
        }
        _state.value = _state.value.copy(months = rows)
    }
}
