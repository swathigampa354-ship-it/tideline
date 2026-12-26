package app.tideline.cleaner.data.deletion

import app.tideline.cleaner.data.local.db.HistoryDao
import app.tideline.cleaner.data.local.db.HistoryEntity
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.session.SessionRepository
import app.tideline.cleaner.data.stats.StatsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Result of a finished deletion run, handed to the result screen. */
data class DeletionSummary(
    val requested: Int = 0,
    val deletedCount: Int = 0,
    val failedCount: Int = 0,
    val verifiedBytes: Long = 0,
    val usedTrash: Boolean = true,
    val failedNames: List<String> = emptyList(),
    val title: String = "",
    val scopeKey: String = "",
)

/** Process-scoped hand-off so the result screen survives navigation. */
class DeletionResultBus {
    private val _last = MutableStateFlow<DeletionSummary?>(null)
    val last: StateFlow<DeletionSummary?> = _last.asStateFlow()
    fun publish(summary: DeletionSummary) {
        _last.value = summary
    }
    fun clear() {
        _last.value = null
    }
}

/**
 * Post-deletion bookkeeping: history, statistics, session clean-up and a library
 * refresh. Kept away from the UI so it can be tested directly.
 */
class DeletionCoordinator(
    private val history: HistoryDao,
    private val sessions: SessionRepository,
    private val stats: StatsRepository,
    private val media: MediaRepository,
) {
    suspend fun finalize(
        items: List<MediaItem>,
        report: DeletionService.DeletionReport,
        title: String,
        scopeKey: String,
    ): DeletionSummary = withContext(Dispatchers.IO) {
        val failedNames = items.filter { it.id in report.failedIds }.map { it.name }.take(20)
        if (report.deletedCount > 0) {
            history.insert(
                HistoryEntity(
                    scopeKey = scopeKey,
                    title = title,
                    deletedCount = report.deletedCount,
                    failedCount = report.failedCount,
                    bytesRecovered = report.verifiedBytes,
                    finishedAt = System.currentTimeMillis(),
                    usedTrash = report.usedTrash,
                ),
            )
            stats.recordDeletion(report.verifiedBytes, report.deletedCount)
            sessions.clearForMedia(report.deletedIds)
            media.notifyLibraryChanged()
        }
        DeletionSummary(
            requested = report.requested,
            deletedCount = report.deletedCount,
            failedCount = report.failedCount,
            verifiedBytes = report.verifiedBytes,
            usedTrash = report.usedTrash,
            failedNames = failedNames,
            title = title,
            scopeKey = scopeKey,
        )
    }
}
