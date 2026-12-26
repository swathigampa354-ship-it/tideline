package app.tideline.cleaner

import android.net.Uri
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.media.MediaSource
import app.tideline.cleaner.data.model.AlbumBucket
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.MonthGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.TimeUnit

/**
 * In-memory MediaStore replacement. Supports the subset of filtering the app
 * relies on so repositories and ViewModels can be tested end to end.
 */
class FakeMediaSource(initial: List<MediaItem> = emptyList()) : MediaSource {

    val library = initial.toMutableList()
    var failNextQuery = false
    var queryCount = 0

    fun add(item: MediaItem) {
        library += item
    }

    private fun List<MediaItem>.applyFilter(filter: MediaFilter): List<MediaItem> = this.filter { item ->
        (filter.mediaTypes.isEmpty() || mediaTypeOf(item) in filter.mediaTypes) &&
            (filter.minSizeBytes == null || item.sizeBytes >= filter.minSizeBytes) &&
            (filter.maxSizeBytes == null || item.sizeBytes <= filter.maxSizeBytes) &&
            (filter.minDateTakenMs == null || item.dateTakenMs >= filter.minDateTakenMs) &&
            (filter.maxDateTakenMs == null || item.dateTakenMs <= filter.maxDateTakenMs) &&
            (filter.minDurationMs == null || item.durationMs >= filter.minDurationMs) &&
            (filter.mimeEquals.isEmpty() || item.mimeType in filter.mimeEquals) &&
            (filter.onlyFavorites.not() || item.isFavorite) &&
            (filter.bucketId == null || item.bucketId == filter.bucketId) &&
            (filter.excludeIds.isEmpty() || item.id !in filter.excludeIds) &&
            (filter.searchText.isNullOrBlank() || item.name.contains(filter.searchText, ignoreCase = true)) &&
            filter.pathLikeAny.isEmpty().let { noPaths ->
                noPaths || filter.pathLikeAny.any { pattern ->
                    item.relativePath.contains(pattern.trim('%'), ignoreCase = true)
                }
            } &&
            (filter.minAspect == null || item.aspectRatio >= filter.minAspect) &&
            (filter.maxAspect == null || item.aspectRatio <= filter.maxAspect) &&
            (filter.tallerThanWide == null || (item.height > item.width) == filter.tallerThanWide)
    }.sortedWith(
        when (filter.sortOrder) {
            MediaFilter.SortOrder.DATE_OLDEST -> compareBy { it.dateTakenMs }
            MediaFilter.SortOrder.SIZE_LARGEST -> compareByDescending { it.sizeBytes }
            MediaFilter.SortOrder.SIZE_SMALLEST -> compareBy { it.sizeBytes }
            MediaFilter.SortOrder.NAME_ASC -> compareBy { it.name.lowercase() }
            else -> compareByDescending { it.dateTakenMs }
        },
    )

    private fun mediaTypeOf(item: MediaItem) = if (item.isVideo) 3 else 1

    override suspend fun queryPage(filter: MediaFilter, limit: Int, offset: Int): List<MediaItem> {
        queryCount++
        if (failNextQuery) {
            failNextQuery = false
            error("simulated MediaStore failure")
        }
        return library.applyFilter(filter).drop(offset).take(limit)
    }

    override suspend fun count(filter: MediaFilter): Int = library.applyFilter(filter).size

    override suspend fun totalBytes(filter: MediaFilter): Long =
        library.applyFilter(filter).sumOf { it.sizeBytes }

    override suspend fun findById(id: Long): MediaItem? = library.firstOrNull { it.id == id }

    override suspend fun findByIds(ids: Collection<Long>, filter: MediaFilter): List<MediaItem> =
        library.filter { it.id in ids }

    override suspend fun albums(): List<AlbumBucket> =
        library.groupBy { it.bucketId }.map { (bucketId, items) ->
            AlbumBucket(
                bucketId = bucketId,
                name = items.first().bucketName,
                itemCount = items.size,
                coverUri = items.first().uri,
                totalBytes = items.sumOf { it.sizeBytes },
            )
        }

    override suspend fun months(): List<MonthGroup> =
        library.groupBy {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = it.dateTakenMs }
            cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.MONTH) + 1
        }.map { (key, items) ->
            MonthGroup(
                year = key.first,
                month = key.second,
                itemCount = items.size,
                totalBytes = items.sumOf { it.sizeBytes },
            )
        }.sortedByDescending { it.key }

    override suspend fun monthBounds(year: Int, month: Int): Pair<Long, Long> {
        val cal = java.util.Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1, 0, 0, 0)
        }
        val start = cal.timeInMillis
        cal.add(java.util.Calendar.MONTH, 1)
        return start to (cal.timeInMillis - 1)
    }

    override suspend fun onThisDay(nowMs: Long): List<MediaItem> {
        val now = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
        return library.filter {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = it.dateTakenMs }
            cal.get(java.util.Calendar.DAY_OF_MONTH) == now.get(java.util.Calendar.DAY_OF_MONTH) &&
                cal.get(java.util.Calendar.MONTH) == now.get(java.util.Calendar.MONTH) &&
                cal.get(java.util.Calendar.YEAR) < now.get(java.util.Calendar.YEAR)
        }
    }

    override fun observeChanges(): Flow<Unit> = flowOf(Unit)

    override suspend fun setFavorite(item: MediaItem, favorite: Boolean): Boolean {
        val index = library.indexOfFirst { it.id == item.id }
        if (index >= 0) library[index] = library[index].copy(isFavorite = favorite)
        return index >= 0
    }

    companion object {
        fun item(
            id: Long,
            name: String = "IMG_$id.jpg",
            isVideo: Boolean = false,
            sizeBytes: Long = 1_000_000,
            takenDaysAgo: Long = 30,
            bucketId: String = "camera",
            bucketName: String = "Camera",
            path: String = "DCIM/Camera/",
            width: Int = 4000,
            height: Int = 3000,
            durationMs: Long = 0,
            favorite: Boolean = false,
        ) = MediaItem(
            id = id,
            uri = Uri.parse("content://media/external/images/media/$id"),
            name = name,
            mimeType = if (isVideo) "video/mp4" else "image/jpeg",
            sizeBytes = sizeBytes,
            dateTakenMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(takenDaysAgo),
            dateAddedMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(takenDaysAgo),
            width = width,
            height = height,
            bucketId = bucketId,
            bucketName = bucketName,
            relativePath = path,
            durationMs = durationMs,
            isVideo = isVideo,
            isFavorite = favorite,
        )
    }
}

/** In-memory Room database so every test starts from a clean, isolated store. */
fun testDatabase(context: android.content.Context): app.tideline.cleaner.data.local.db.AppDatabase =
    androidx.room.Room.inMemoryDatabaseBuilder(
        context,
        app.tideline.cleaner.data.local.db.AppDatabase::class.java,
    ).allowMainThreadQueries().build()

/** Preferences with a unique file per test so swipe counters never leak. */
fun testPrefs(context: android.content.Context): app.tideline.cleaner.data.local.prefs.UserPreferences =
    app.tideline.cleaner.data.local.prefs.UserPreferences(
        context,
        "test-" + java.util.UUID.randomUUID() + ".prefs",
    )
