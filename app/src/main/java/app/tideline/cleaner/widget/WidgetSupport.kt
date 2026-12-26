package app.tideline.cleaner.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.tideline.cleaner.MainActivity
import app.tideline.cleaner.R
import app.tideline.cleaner.TidelineApp
import app.tideline.cleaner.core.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Shared plumbing so each widget only describes its own content. */
abstract class BaseTidelineWidget : AppWidgetProvider() {

    protected abstract fun layoutId(): Int
    protected abstract fun render(
        context: Context,
        views: RemoteViews,
        data: WidgetData,
    )

    final override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        val app = context.applicationContext as? TidelineApp
        if (app == null) {
            pending.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val data = runCatching { WidgetData.load(app) }.getOrNull()
            if (data != null) {
                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, layoutId())
                    render(context, views, data)
                    views.setOnClickPendingIntent(R.id.widget_root_fallback, openApp(context))
                    runCatching { appWidgetManager.updateAppWidget(id, views) }
                }
            }
            pending.finish()
        }
    }

    protected fun openApp(context: Context, destination: String = "home"): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            listOf(
                StreakWidgetProvider::class.java,
                StorageWidgetProvider::class.java,
                ContinueWidgetProvider::class.java,
            ).forEach { provider ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, provider).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }
        }
    }
}

data class WidgetData(
    val streakDays: Int,
    val freeBytes: Long,
    val recoveredBytes: Long,
    val reviewedToday: Int,
    val pendingItems: Int,
    val pendingTitle: String,
) {
    companion object {
        suspend fun load(app: TidelineApp): WidgetData {
            val graph = app.graph
            val storage = runCatching { graph.media.storageUsage() }.getOrNull()
            val progress = runCatching { graph.stats.observeStats().first() }.getOrNull()
            val unfinished = runCatching { graph.sessions.unfinishedSession() }.getOrNull()
            val pending = unfinished?.let { (it.total - it.reviewed).coerceAtLeast(0) } ?: 0
            return WidgetData(
                streakDays = progress?.streakDays ?: 0,
                freeBytes = storage?.freeBytes ?: 0L,
                recoveredBytes = progress?.bytesRecovered ?: 0L,
                reviewedToday = progress?.reviewedThisWeek ?: 0,
                pendingItems = pending,
                pendingTitle = unfinished?.title ?: "",
            )
        }
    }
}
