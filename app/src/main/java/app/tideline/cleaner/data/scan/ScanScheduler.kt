package app.tideline.cleaner.data.scan

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.Calendar
import java.util.concurrent.TimeUnit

class ScanScheduler(private val context: Context) {

    private val workManager get() = WorkManager.getInstance(context)

    fun startScan(force: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<ScanWorker>()
            .setInputData(workDataOf(ScanWorker.KEY_FORCE to force))
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG_SCAN)
            .build()
        workManager.enqueueUniqueWork(UNIQUE_SCAN, ExistingWorkPolicy.KEEP, request)
        ScanStatusBus.update { it.copy(running = true, error = null, finished = false) }
    }

    fun cancelScan() {
        workManager.cancelUniqueWork(UNIQUE_SCAN)
        ScanStatusBus.update { it.copy(running = false, cancelled = true) }
    }

    fun scheduleReminders(enabled: Boolean, hour: Int, minute: Int) {
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_REMINDER)
            return
        }
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = target.timeInMillis - now.timeInMillis
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
            .addTag(TAG_REMINDER)
            .build()
        workManager.enqueueUniquePeriodicWork(UNIQUE_REMINDER, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    companion object {
        const val UNIQUE_SCAN = "fingerprint_scan"
        const val UNIQUE_REMINDER = "cleanup_reminder"
        const val TAG_SCAN = "scan"
        const val TAG_REMINDER = "reminder"
    }
}
