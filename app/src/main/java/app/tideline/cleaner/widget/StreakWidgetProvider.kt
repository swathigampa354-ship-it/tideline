package app.tideline.cleaner.widget

import android.content.Context
import android.widget.RemoteViews
import app.tideline.cleaner.R

class StreakWidgetProvider : BaseTidelineWidget() {
    override fun layoutId(): Int = R.layout.widget_streak

    override fun render(context: Context, views: RemoteViews, data: WidgetData) {
        views.setTextViewText(R.id.widget_streak_value, data.streakDays.toString())
        views.setTextViewText(
            R.id.widget_streak_sub,
            if (data.streakDays > 0) "Keep it going" else context.getString(R.string.widget_start),
        )
        views.setOnClickPendingIntent(R.id.widget_root_fallback, openApp(context, "home"))
    }
}
