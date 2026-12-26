package app.tideline.cleaner.data.model

import android.net.Uri

/** A single photo or video as reported by MediaStore. Never holds pixel data. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val dateAddedMs: Long,
    val width: Int,
    val height: Int,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val durationMs: Long,
    val isVideo: Boolean,
    val isFavorite: Boolean,
    val isPending: Boolean = false,
) {
    val megapixels: Double get() = (width.toLong() * height.toLong()) / 1_000_000.0
    val aspectRatio: Float
        get() = if (height <= 0) 1f else width.toFloat() / height.toFloat()
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase()

    /** Coil can decode this directly. */
    val previewUri: Uri get() = uri
}

/** MediaStore "files" table media_type values. */
object MediaType {
    const val IMAGE = 1
    const val VIDEO = 3
}

/** A folder (MediaStore bucket) with aggregate counts. */
data class AlbumBucket(
    val bucketId: String,
    val name: String,
    val itemCount: Int,
    val coverUri: Uri?,
    val totalBytes: Long,
)

/** A calendar month that contains media. */
data class MonthGroup(
    val year: Int,
    val month: Int,
    val itemCount: Int,
    val totalBytes: Long,
) {
    val key: String get() = "%04d-%02d".format(year, month)
    val label: String get() = monthLabel(year, month)
}

fun monthKeyOf(epochMillis: Long): String {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = if (epochMillis <= 0) 0 else epochMillis }
    return "%04d-%02d".format(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1)
}

fun monthLabel(year: Int, month: Int): String {
    val cal = java.util.Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1)
    }
    val fmt = java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.getDefault())
    return fmt.format(cal.time)
}

data class StorageUsage(
    val totalBytes: Long,
    val freeBytes: Long,
    val photoBytes: Long,
    val videoBytes: Long,
    val photoCount: Int,
    val videoCount: Int,
    val estimatedReclaimableBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val mediaBytes: Long get() = photoBytes + videoBytes
}
