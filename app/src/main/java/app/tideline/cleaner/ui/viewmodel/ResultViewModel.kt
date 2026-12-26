package app.tideline.cleaner.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.deletion.DeletionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ResultUiState(
    val requested: Int = 0,
    val deletedCount: Int = 0,
    val failedCount: Int = 0,
    val verifiedBytes: Long = 0,
    val usedTrash: Boolean = true,
    val failedNames: List<String> = emptyList(),
    val retrying: Boolean = false,
)

class ResultViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(ResultUiState())
    val state: StateFlow<ResultUiState> = _state.asStateFlow()

    private var failedIds: List<Long> = emptyList()

    init {
        viewModelScope.launch {
            graph.deletionResults.last.collect { summary ->
                if (summary != null) {
                    _state.value = ResultUiState(
                        requested = summary.requested,
                        deletedCount = summary.deletedCount,
                        failedCount = summary.failedCount,
                        verifiedBytes = summary.verifiedBytes,
                        usedTrash = summary.usedTrash,
                        failedNames = summary.failedNames,
                    )
                }
            }
        }
    }

    fun apply(report: DeletionService.DeletionReport, failedNames: List<String>) {
        _state.value = _state.value.copy(
            requested = report.requested,
            deletedCount = report.deletedCount,
            failedCount = report.failedCount,
            verifiedBytes = report.verifiedBytes,
            usedTrash = report.usedTrash,
            failedNames = failedNames,
        )
        failedIds = report.failedIds
    }

    fun retryFailedStored() = retryFailed(failedIds)

    /** Re-runs verification for the files Android said it kept. */
    fun retryFailed(ids: List<Long>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(retrying = true)
            val items = graph.media.findByIds(ids)
            val report = graph.deletion.verifyDeletion(items, usedTrash = true)
            graph.sessions.clearForMedia(report.deletedIds)
            _state.value = _state.value.copy(
                retrying = false,
                deletedCount = _state.value.deletedCount + report.deletedCount,
                failedCount = report.failedCount,
                verifiedBytes = _state.value.verifiedBytes + report.verifiedBytes,
            )
        }
    }
}
