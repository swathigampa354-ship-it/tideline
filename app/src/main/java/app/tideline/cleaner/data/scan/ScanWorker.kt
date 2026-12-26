package app.tideline.cleaner.data.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tideline.cleaner.TidelineApp
import app.tideline.cleaner.data.local.db.ScanJobEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** App-wide observable progress for the fingerprint scan. */
object ScanStatusBus {
    private val _status = MutableStateFlow(ScanUiStatus())
    val status: StateFlow<ScanUiStatus> = _status.asStateFlow()

    fun update(transform: (ScanUiStatus) -> ScanUiStatus) {
        _status.value = transform(_status.value)
    }

    fun reset() {
        _status.value = ScanUiStatus()
    }
}

data class ScanUiStatus(
    val running: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val finished: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null,
) {
    val fraction: Float get() = if (total <= 0) 0f else (processed.toFloat() / total).coerceIn(0f, 1f)
}

/**
 * Background hash/analysis scan. Resumable (cached fingerprints are reused),
 * cancellable from the UI, and never runs twice thanks to unique work.
 */
class ScanWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val graph = (applicationContext as TidelineApp).graph
        val dao = graph.database.scanJobs()
        ScanStatusBus.update { it.copy(running = true, finished = false, cancelled = false, error = null) }
        var pendingJob: ScanJobEntity? = null
        return try {
            var lastPersisted = 0
            val outcome = graph.mediaScanner.scan(force = inputData.getBoolean(KEY_FORCE, false)) { processed, total ->
                // Progress callbacks are non-suspending: only publish in-memory state here.
                ScanStatusBus.update { it.copy(running = true, processed = processed, total = total) }
                if (processed - lastPersisted >= 40) {
                    lastPersisted = processed
                    pendingJob = ScanJobEntity(
                        jobKey = MediaScanner.JOB_KEY,
                        status = "running",
                        processed = processed,
                        total = total,
                        updatedAt = System.currentTimeMillis(),
                        lastMediaId = 0,
                    )
                }
            }
            pendingJob?.let { dao.upsert(it) }
            dao.upsert(
                ScanJobEntity(
                    jobKey = MediaScanner.JOB_KEY,
                    status = "finished",
                    processed = outcome.processed,
                    total = outcome.total,
                    updatedAt = System.currentTimeMillis(),
                    lastMediaId = 0,
                ),
            )
            ScanStatusBus.update {
                it.copy(running = false, finished = true, cancelled = outcome.cancelled, processed = outcome.processed)
            }
            Result.success()
        } catch (t: kotlinx.coroutines.CancellationException) {
            pendingJob?.let { dao.upsert(it.copy(status = "cancelled")) }
            dao.upsert(
                ScanJobEntity(
                    jobKey = MediaScanner.JOB_KEY,
                    status = "cancelled",
                    processed = ScanStatusBus.status.value.processed,
                    total = ScanStatusBus.status.value.total,
                    updatedAt = System.currentTimeMillis(),
                    lastMediaId = 0,
                ),
            )
            ScanStatusBus.update { it.copy(running = false, cancelled = true) }
            throw t
        } catch (t: Throwable) {
            ScanStatusBus.update { it.copy(running = false, error = t.message ?: "Scan failed") }
            Result.failure()
        }
    }

    companion object {
        const val KEY_FORCE = "force"
    }
}
