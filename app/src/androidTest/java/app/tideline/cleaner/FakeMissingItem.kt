package app.tideline.cleaner

import android.net.Uri
import app.tideline.cleaner.data.model.MediaItem

/** A MediaItem whose MediaStore row cannot exist, used to prove verification. */
object FakeMissingItem {
    fun item(): MediaItem = MediaItem(
        id = -424242L,
        uri = Uri.parse("content://media/external/images/media/-424242"),
        name = "does-not-exist.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 1,
        dateTakenMs = 0,
        dateAddedMs = 0,
        width = 1,
        height = 1,
        bucketId = "x",
        bucketName = "x",
        relativePath = "x/",
        durationMs = 0,
        isVideo = false,
        isFavorite = false,
    )
}
