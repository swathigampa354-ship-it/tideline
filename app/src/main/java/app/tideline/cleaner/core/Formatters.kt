package app.tideline.cleaner.core

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Formatters {

    fun bytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0 || value >= 100) {
            String.format(Locale.getDefault(), "%.0f %s", value, units[unit])
        } else {
            String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
        }
    }

    fun duration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(ms)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
        }
    }

    fun date(ms: Long): String {
        if (ms <= 0) return "—"
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    }

    fun dateTime(ms: Long): String {
        if (ms <= 0) return "—"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
    }

    fun relativeDays(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0) return "—"
        val days = TimeUnit.MILLISECONDS.toDays((now - ms).coerceAtLeast(0))
        return when {
            days <= 0 -> "today"
            days == 1L -> "yesterday"
            days < 30 -> "$days days ago"
            days < 365 -> "${days / 30} months ago"
            else -> "${days / 365} years ago"
        }
    }

    fun resolution(width: Int, height: Int): String =
        if (width <= 0 || height <= 0) "—" else "$width × $height"

    fun percent(part: Long, total: Long): Float =
        if (total <= 0) 0f else (part.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    fun epochDay(ms: Long = System.currentTimeMillis()): Long =
        TimeUnit.MILLISECONDS.toDays(ms - java.util.TimeZone.getDefault().getOffset(ms))
}
