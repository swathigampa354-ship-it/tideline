package app.tideline.cleaner.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.tideline.cleaner.MainActivity
import app.tideline.cleaner.R

object Notifications {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_SCAN = "scan"
    const val ID_REMINDER = 1001
    const val ID_SCAN = 1002

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.notif_channel_reminders),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.settings_reminders_sub) },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SCAN,
                context.getString(R.string.notif_channel_scan),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    fun reminder(context: Context, pendingCount: Int): android.app.Notification {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DESTINATION, "home")
        }
        val pending = PendingIntent.getActivity(
            context,
            ID_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_reminder_title))
            .setContentText(context.getString(R.string.notif_reminder_body, pendingCount))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    fun showReminder(context: Context, pendingCount: Int) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        runCatching {
            NotificationManagerCompat.from(context).notify(ID_REMINDER, reminder(context, pendingCount))
        }
    }
}

/** Fires the daily reminder; WorkManager owns the schedule. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifications.showReminder(context, 12)
    }
}
