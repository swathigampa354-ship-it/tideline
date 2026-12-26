package app.tideline.cleaner.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import app.tideline.cleaner.data.model.AlbumBucket
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.MediaType
import app.tideline.cleaner.data.model.MonthGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Thin, defensive wrapper around MediaStore. All queries are paged so the app
 * never materialises a whole library in memory.
 */
class MediaStoreDataSource(private val resolver: ContentResolver) : MediaSource {

    private val collection: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    fun uriFor(id: Long, isVideo: Boolean): Uri = if (isVideo) {
        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    } else {
        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }

    override suspend fun queryPage(
        filter: MediaFilter,
        limit: Int,
        offset: Int,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val (selection, args) = filter.buildSelection()
        val bundle = Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, filter.sortOrder.sql)
            putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, limit.coerceAtLeast(0))
            putInt(android.content.ContentResolver.QUERY_ARG_OFFSET, offset.coerceAtLeast(0))
            if (selection != null) {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            }
        }
        runCatching {
            resolver.query(collection, MediaColumns.PROJECTION, bundle, null)?.use { cursor ->
                cursor.toItems()
            } ?: emptyList()
        }.recoverCatching { t ->
            Log.w(TAG, "Paged query failed, falling back to legacy path", t)
            val sortWithLimit = "${filter.sortOrder.sql} LIMIT $limit OFFSET ${offset.coerceAtLeast(0)}"
            resolver.query(collection, MediaColumns.PROJECTION, selection, args, sortWithLimit)?.use { cursor ->
                cursor.toItems()
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    override suspend fun count(filter: MediaFilter): Int = withContext(Dispatchers.IO) {
        val (selection, args) = filter.buildSelection()
        runCatching {
            resolver.query(collection, arrayOf(MediaColumns.ID), selection, args, null)?.use { it.count }
                ?: 0
        }.getOrDefault(0)
    }

    override suspend fun totalBytes(filter: MediaFilter): Long = withContext(Dispatchers.IO) {
        val (selection, args) = filter.buildSelection()
        runCatching {
            resolver.query(collection, arrayOf(MediaColumns.SIZE), selection, args, null)?.use { c ->
                val idx = c.getColumnIndexOrThrow(MediaColumns.SIZE)
                var total = 0L
                while (c.moveToNext()) total += c.getLong(idx)
                total
            } ?: 0L
        }.getOrDefault(0L)
    }

    override suspend fun findById(id: Long): MediaItem? = withContext(Dispatchers.IO) {
        val (selection, args) = MediaFilter().buildSelection().let {
            "${MediaColumns.ID} = ?" to arrayOf(id.toString())
        }
        runCatching {
            resolver.query(collection, MediaColumns.PROJECTION, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.toItems().firstOrNull() else null
            }
        }.getOrNull()
    }

    override suspend fun findByIds(ids: Collection<Long>, filter: MediaFilter): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext emptyList()
            val result = ArrayList<MediaItem>(ids.size)
            for (chunk in ids.chunked(SQL_CHUNK)) {
                val placeholders = chunk.joinToString(",") { "?" }
                val (baseSelection, baseArgs) = filter.buildSelection()
                val selection = if (baseSelection.isNullOrBlank()) {
                    "${MediaColumns.ID} IN ($placeholders)"
                } else {
                    "($baseSelection) AND ${MediaColumns.ID} IN ($placeholders)"
                }
                val args = baseArgs + chunk.map { it.toString() }
                runCatching {
                    resolver.query(collection, MediaColumns.PROJECTION, selection, args, filter.sortOrder.sql)
                        ?.use { cursor -> result += cursor.toItems() }
                }
            }
            result
        }

    /** MediaStore buckets (folders) with counts, biggest first. */
    override suspend fun albums(): List<AlbumBucket> = withContext(Dispatchers.IO) {
        val groupBy = Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "COUNT(*) DESC")
        }
        val projection = arrayOf(
            MediaColumns.BUCKET_ID, MediaColumns.BUCKET_NAME, "COUNT(*) AS item_count",
            "SUM(${MediaColumns.SIZE}) AS total_size", "MAX(${MediaColumns.DATE_MODIFIED}) AS newest",
        )
        runCatching {
            resolver.query(collection, projection, groupBy, null)?.use { c ->
                val idIdx = c.getColumnIndex(MediaColumns.BUCKET_ID)
                val nameIdx = c.getColumnIndex(MediaColumns.BUCKET_NAME)
                val countIdx = c.getColumnIndex("item_count")
                val sizeIdx = c.getColumnIndex("total_size")
                val list = mutableListOf<AlbumBucket>()
                while (c.moveToNext()) {
                    val bucketId = if (idIdx >= 0) c.getString(idIdx) ?: "" else ""
                    val name = (if (nameIdx >= 0) c.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() } ?: "(no folder)"
                    val count = if (countIdx >= 0) c.getInt(countIdx) else 0
                    if (count <= 0) continue
                    list += AlbumBucket(
                        bucketId = bucketId,
                        name = name,
                        itemCount = count,
                        coverUri = null,
                        totalBytes = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L,
                    )
                }
                list
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    /** Month buckets across the whole library. */
    override suspend fun months(): List<MonthGroup> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaColumns.DATE_TAKEN, MediaColumns.DATE_ADDED, MediaColumns.SIZE,
        )
        val buckets = HashMap<String, Triple<Int, Long, Long>>() // key -> (count, bytes, yearMonth)
        runCatching {
            resolver.query(collection, projection, null, null, null)?.use { c ->
                val takenIdx = c.getColumnIndex(MediaColumns.DATE_TAKEN)
                val addedIdx = c.getColumnIndex(MediaColumns.DATE_ADDED)
                val sizeIdx = c.getColumnIndex(MediaColumns.SIZE)
                while (c.moveToNext()) {
                    val taken = if (takenIdx >= 0) c.getLong(takenIdx) else 0L
                    val added = if (addedIdx >= 0) c.getLong(addedIdx) * 1000 else 0L
                    val ts = if (taken > 0) taken else added
                    if (ts <= 0) continue
                    val cal = Calendar.getInstance().apply { timeInMillis = ts }
                    val y = cal.get(Calendar.YEAR)
                    val m = cal.get(Calendar.MONTH) + 1
                    val key = "%04d-%02d".format(y, m)
                    val prev = buckets[key]
                    val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                    buckets[key] = if (prev == null) {
                        Triple(1, size, y * 100L + m)
                    } else {
                        Triple(prev.first + 1, prev.second + size, prev.third)
                    }
                }
            }
        }
        buckets.entries
            .sortedByDescending { it.key }
            .map { (key, v) ->
                MonthGroup(
                    year = (v.third / 100).toInt(),
                    month = (v.third % 100).toInt(),
                    itemCount = v.first,
                    totalBytes = v.second,
                )
            }
    }

    override suspend fun monthBounds(year: Int, month: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1, 0, 0, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        return start to (cal.timeInMillis - 1)
    }

    /** Items captured on this month/day in any earlier year. */
    override suspend fun onThisDay(nowMs: Long): List<MediaItem> = withContext(Dispatchers.IO) {
        val today = Calendar.getInstance().apply { timeInMillis = nowMs }
        val day = today.get(Calendar.DAY_OF_MONTH)
        val month = today.get(Calendar.MONTH) + 1
        val currentYear = today.get(Calendar.YEAR)
        val result = mutableListOf<MediaItem>()
        for (year in (currentYear - 1) downTo (currentYear - MAX_MEMORY_YEARS)) {
            val cal = Calendar.getInstance().apply {
                clear()
                set(year, month - 1, day, 0, 0, 0)
            }
            // Skip Feb 29 in non-leap years.
            if (cal.get(Calendar.MONTH) != month - 1) continue
            val start = cal.timeInMillis
            val end = start + 24L * 60 * 60 * 1000 - 1
            val filter = MediaFilter(minDateTakenMs = start, maxDateTakenMs = end)
            val (selection, args) = filter.buildSelection()
            runCatching {
                resolver.query(collection, MediaColumns.PROJECTION, selection, args, MediaFilter.SortOrder.DATE_NEWEST.sql)
                    ?.use { cursor -> result += cursor.toItems() }
            }
        }
        result.sortedByDescending { it.dateTakenMs }
    }

    override fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        runCatching {
            resolver.registerContentObserver(collection, true, observer)
        }
        awaitClose { runCatching { resolver.unregisterContentObserver(observer) } }
    }.flowOn(Dispatchers.Default)

    override suspend fun setFavorite(item: MediaItem, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext false
        runCatching {
            val values = android.content.ContentValues().apply {
                put(MediaColumns.IS_FAVORITE, if (favorite) 1 else 0)
            }
            resolver.update(item.uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    private fun Cursor.toItems(): List<MediaItem> {
        val idIdx = getColumnIndex(MediaColumns.ID)
        val nameIdx = getColumnIndex(MediaColumns.NAME)
        val mimeIdx = getColumnIndex(MediaColumns.MIME)
        val sizeIdx = getColumnIndex(MediaColumns.SIZE)
        val takenIdx = getColumnIndex(MediaColumns.DATE_TAKEN)
        val addedIdx = getColumnIndex(MediaColumns.DATE_ADDED)
        val widthIdx = getColumnIndex(MediaColumns.WIDTH)
        val heightIdx = getColumnIndex(MediaColumns.HEIGHT)
        val durationIdx = getColumnIndex(MediaColumns.DURATION)
        val bucketIdIdx = getColumnIndex(MediaColumns.BUCKET_ID)
        val bucketNameIdx = getColumnIndex(MediaColumns.BUCKET_NAME)
        val pathIdx = getColumnIndex(MediaColumns.RELATIVE_PATH)
        val favIdx = getColumnIndex(MediaColumns.IS_FAVORITE)
        val typeIdx = getColumnIndex(MediaColumns.MEDIA_TYPE)
        val pendingIdx = getColumnIndex(MediaColumns.IS_PENDING)

        val items = ArrayList<MediaItem>(count)
        while (moveToNext()) {
            val id = if (idIdx >= 0) getLong(idIdx) else continue
            val type = if (typeIdx >= 0) getInt(typeIdx) else MediaType.IMAGE
            val isVideo = type == MediaType.VIDEO
            val mime = if (mimeIdx >= 0) getString(mimeIdx) ?: "" else ""
            val taken = if (takenIdx >= 0) getLong(takenIdx) else 0L
            val added = if (addedIdx >= 0) getLong(addedIdx) * 1000 else 0L
            items += MediaItem(
                id = id,
                uri = uriFor(id, isVideo),
                name = if (nameIdx >= 0) getString(nameIdx) ?: "" else "",
                mimeType = mime,
                sizeBytes = if (sizeIdx >= 0) getLong(sizeIdx) else 0L,
                dateTakenMs = if (taken > 0) taken else added,
                dateAddedMs = added,
                width = if (widthIdx >= 0) getInt(widthIdx) else 0,
                height = if (heightIdx >= 0) getInt(heightIdx) else 0,
                bucketId = if (bucketIdIdx >= 0) getString(bucketIdIdx) ?: "" else "",
                bucketName = if (bucketNameIdx >= 0) getString(bucketNameIdx) ?: "" else "",
                relativePath = if (pathIdx >= 0) getString(pathIdx) ?: "" else "",
                durationMs = if (durationIdx >= 0) getLong(durationIdx) else 0L,
                isVideo = isVideo,
                isFavorite = favIdx >= 0 && getInt(favIdx) == 1,
                isPending = pendingIdx >= 0 && getInt(pendingIdx) == 1,
            )
        }
        return items
    }

    companion object {
        private const val TAG = "MediaStoreSource"
        private const val SQL_CHUNK = 500
        private const val MAX_MEMORY_YEARS = 30
    }
}
