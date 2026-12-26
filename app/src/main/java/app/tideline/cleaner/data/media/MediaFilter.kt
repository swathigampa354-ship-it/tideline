package app.tideline.cleaner.data.media

import app.tideline.cleaner.data.model.MediaType

/**
 * Declarative description of a media query. Everything here can be evaluated by
 * MediaStore in SQL, so we never need to page the whole library into memory.
 */
data class MediaFilter(
    val mediaTypes: Set<Int> = setOf(MediaType.IMAGE, MediaType.VIDEO),
    val mimeEquals: List<String> = emptyList(),
    val mimeLikeAny: List<String> = emptyList(),
    val pathLikeAny: List<String> = emptyList(),
    val nameLikeAny: List<String> = emptyList(),
    val minSizeBytes: Long? = null,
    val maxSizeBytes: Long? = null,
    val minDateTakenMs: Long? = null,
    val maxDateTakenMs: Long? = null,
    val minDurationMs: Long? = null,
    val minAspect: Float? = null,
    val maxAspect: Float? = null,
    val tallerThanWide: Boolean? = null,
    val minWidth: Int? = null,
    val onlyFavorites: Boolean = false,
    val excludeIds: Set<Long> = emptySet(),
    val searchText: String? = null,
    val bucketId: String? = null,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
) {
    enum class SortOrder(val sql: String) {
        DATE_NEWEST("datetaken DESC, date_added DESC, _id DESC"),
        DATE_OLDEST("datetaken ASC, date_added ASC, _id ASC"),
        SIZE_LARGEST("_size DESC, _id DESC"),
        SIZE_SMALLEST("_size ASC, _id ASC"),
        NAME_ASC("_display_name COLLATE NOCASE ASC"),
        RECENTLY_ADDED("date_added DESC, _id DESC"),
    }

    fun buildSelection(nowMs: Long = System.currentTimeMillis()): Pair<String?, Array<String>> {
        val clauses = StringBuilder()
        val args = mutableListOf<String>()
        fun and(clause: String) {
            if (clauses.isNotEmpty()) clauses.append(" AND ")
            clauses.append(clause)
        }

        if (mediaTypes.isNotEmpty()) {
            and("media_type IN (${mediaTypes.joinToString(",") { it.toString() }})")
        }
        and("is_pending = 0")
        if (mimeEquals.isNotEmpty()) {
            and("mime_type IN (${mimeEquals.joinToString(",") { "?" }})")
            mimeEquals.forEach { args += it }
        }
        mimeLikeAny.forEach {
            and("mime_type LIKE ?")
            args += it
        }
        pathLikeAny.forEach {
            and("(relative_path LIKE ? OR _data LIKE ?)")
            args += it
            args += it
        }
        nameLikeAny.forEach {
            and("_display_name LIKE ?")
            args += it
        }
        minSizeBytes?.let { and("_size >= ?"); args += it.toString() }
        maxSizeBytes?.let { and("_size <= ?"); args += it.toString() }
        minDateTakenMs?.let { and("(CASE WHEN datetaken > 0 THEN datetaken ELSE date_added * 1000 END) >= ?"); args += it.toString() }
        maxDateTakenMs?.let { and("(CASE WHEN datetaken > 0 THEN datetaken ELSE date_added * 1000 END) <= ?"); args += it.toString() }
        minDurationMs?.let { and("duration >= ?"); args += it.toString() }
        minAspect?.let { and("(CAST(width AS REAL) / NULLIF(height, 0)) >= ?"); args += it.toString() }
        maxAspect?.let { and("(CAST(width AS REAL) / NULLIF(height, 0)) <= ?"); args += it.toString() }
        tallerThanWide?.let {
            if (it) and("height > width") else and("width >= height")
        }
        minWidth?.let { and("width >= ?"); args += it.toString() }
        if (onlyFavorites) and("is_favorite = 1")
        if (excludeIds.isNotEmpty()) {
            and("_id NOT IN (${excludeIds.joinToString(",") { "?" }})")
            excludeIds.forEach { args += it.toString() }
        }
        bucketId?.let { and("bucket_id = ?"); args += it }
        searchText?.takeIf { it.isNotBlank() }?.let {
            and("_display_name LIKE ?")
            args += "%${it.trim()}%"
        }
        return (clauses.takeIf { it.isNotEmpty() }?.toString()) to args.toTypedArray()
    }
}
