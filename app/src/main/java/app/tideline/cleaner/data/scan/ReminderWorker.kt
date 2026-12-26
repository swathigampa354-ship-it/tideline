package app.tideline.cleaner.data.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tideline.cleaner.TidelineApp
import app.tideline.cleaner.notifications.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as TidelineApp).graph
        val prefs = graph.preferences.current()
        if (!prefs.remindersEnabled) return Result.success()
        val pending = withContext(Dispatchers.IO) {
            graph.media.count(
                app.tideline.cleaner.data.media.MediaFilter(
                    minDateTakenMs = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000,
                ),
            )
        }
        Notifications.showReminder(applicationContext, pending)
        return Result.success()
    }
}
