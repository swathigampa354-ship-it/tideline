package app.tideline.cleaner.widget

import android.content.Context
import android.widget.RemoteViews
import app.tideline.cleaner.R
import app.tideline.cleaner.core.Formatters

class StorageWidgetProvider : BaseTidelineWidget() {
    override fun layoutId(): Int = R.layout.widget_storage

    override fun render(context: Context, views: RemoteViews, data: WidgetData) {
        views.setTextViewText(R.id.widget_storage_free, Formatters.bytes(data.freeBytes))
        views.setTextViewText(
            R.id.widget_storage_recovered,
            "Recovered ${Formatters.bytes(data.recoveredBytes)}",
        )
        views.setOnClickPendingIntent(R.id.widget_root_fallback, openApp(context, "storage"))
    }
}
