package app.tideline.cleaner.data.media

/**
 * Column names are declared as literals on purpose: several of them (datetaken,
 * duration, is_favorite) are not exposed on every `MediaStore.Files` subclass we
 * query, but they exist on the underlying table across API 26+.
 */
object MediaColumns {
    const val ID = "_id"
    const val NAME = "_display_name"
    const val MIME = "mime_type"
    const val SIZE = "_size"
    const val DATE_TAKEN = "datetaken"
    const val DATE_ADDED = "date_added"
    const val DATE_MODIFIED = "date_modified"
    const val WIDTH = "width"
    const val HEIGHT = "height"
    const val DURATION = "duration"
    const val BUCKET_ID = "bucket_id"
    const val BUCKET_NAME = "bucket_display_name"
    const val RELATIVE_PATH = "relative_path"
    const val DATA = "_data"
    const val IS_FAVORITE = "is_favorite"
    const val MEDIA_TYPE = "media_type"
    const val IS_PENDING = "is_pending"
    const val IS_TRASHED = "is_trashed"

    val PROJECTION = arrayOf(
        ID, NAME, MIME, SIZE, DATE_TAKEN, DATE_ADDED, DATE_MODIFIED, WIDTH, HEIGHT,
        DURATION, BUCKET_ID, BUCKET_NAME, RELATIVE_PATH, IS_FAVORITE, MEDIA_TYPE, IS_PENDING,
    )
}
