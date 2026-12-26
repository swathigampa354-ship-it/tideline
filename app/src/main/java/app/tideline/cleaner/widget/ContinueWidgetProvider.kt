package app.tideline.cleaner.widget

import android.content.Context
import android.widget.RemoteViews
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters

class ContinueWidgetProvider : BaseTidelineWidget() {
    override fun layoutId(): Int = R.layout.widget_continue

    override fun render(context: Context, views: RemoteViews, data: WidgetData) {
        if (data.pendingItems > 0) {
            views.setTextViewText(R.id.widget_continue_title, "Continue cleanup")
            views.setTextViewText(
                R.id.widget_continue_sub,
                "${data.pendingItems} left · ${data.pendingTitle}",
            )
            views.setOnClickPendingIntent(R.id.widget_root_fallback, openApp(context, "continue"))
        } else {
            views.setTextViewText(R.id.widget_continue_title, context.getString(R.string.widget_start))
            views.setTextViewText(
                R.id.widget_continue_sub,
                "${Formatters.bytes(data.freeBytes)} free",
            )
            views.setOnClickPendingIntent(R.id.widget_root_fallback, openApp(context, "home"))
        }
    }
}
