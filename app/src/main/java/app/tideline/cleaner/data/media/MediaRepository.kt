package app.tideline.cleaner.data.media

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import app.tideline.cleaner.data.local.db.ArchiveDao
import app.tideline.cleaner.data.local.db.ArchivedEntity
import app.tideline.cleaner.data.local.db.FavoriteDao
import app.tideline.cleaner.data.local.db.LocalFavoriteEntity
import app.tideline.cleaner.data.model.AlbumBucket
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.MediaType
import app.tideline.cleaner.data.model.MonthGroup
import app.tideline.cleaner.data.model.StorageUsage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single entry point for everything the UI needs to know about the device's
 * media. Combines MediaStore with the app's own favourites/archive bookkeeping.
 */
class MediaRepository(
    private val context: Context,
    private val source: MediaSource,
    private val favorites: FavoriteDao,
    private val archive: ArchiveDao,
) {
    private val _invalidations = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val invalidations: SharedFlow<Unit> = _invalidations.asSharedFlow()

    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // MediaStore content observer keeps lists fresh when the user edits
        // things outside the app. Debouncing happens at the ViewModel layer.
        observerScope.launch {
            source.observeChanges().collect { _invalidations.tryEmit(Unit) }
        }
    }

    suspend fun page(filter: MediaFilter, limit: Int, offset: Int): List<MediaItem> {
        if (!filter.onlyFavorites) return source.queryPage(filter, limit, offset)
        // Pre-Android 11 has no is_favorite column: resolve locally-stored ids.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return source.queryPage(filter, limit, offset)
        }
        val ids = favorites.ids()
        if (ids.isEmpty()) return emptyList()
        val all = source.findByIds(ids, filter)
        return all.drop(offset).take(limit)
    }

    suspend fun count(filter: MediaFilter): Int = source.count(filter)

    suspend fun totalBytes(filter: MediaFilter): Long = source.totalBytes(filter)

    suspend fun find(id: Long): MediaItem? = source.findById(id)?.withLocalFavorites()

    suspend fun findByIds(ids: Collection<Long>, filter: MediaFilter = MediaFilter()): List<MediaItem> =
        source.findByIds(ids.toList(), filter).map { it.withLocalFavorites() }

    suspend fun albums(): List<AlbumBucket> = source.albums()

    suspend fun months(): List<MonthGroup> = source.months()

    suspend fun monthItems(year: Int, month: Int, limit: Int, offset: Int): List<MediaItem> {
        val (start, end) = source.monthBounds(year, month)
        return source.queryPage(
            MediaFilter(minDateTakenMs = start, maxDateTakenMs = end),
            limit,
            offset,
        )
    }

    suspend fun monthItemCount(year: Int, month: Int): Int {
        val (start, end) = source.monthBounds(year, month)
        return source.count(MediaFilter(minDateTakenMs = start, maxDateTakenMs = end))
    }

    suspend fun onThisDay(nowMs: Long = System.currentTimeMillis()): Map<Int, List<MediaItem>> {
        val items = source.onThisDay(nowMs).map { it.withLocalFavorites() }
        return items.groupBy { item ->
            java.util.Calendar.getInstance().apply { timeInMillis = item.dateTakenMs }
                .get(java.util.Calendar.YEAR)
        }.toSortedMap(compareByDescending { it })
    }

    suspend fun storageUsage(): StorageUsage = withContext(Dispatchers.IO) {
        val stat = runCatching { StatFs(Environment.getDataDirectory().absolutePath) }.getOrNull()
        val total = stat?.let { it.blockCountLong * it.blockSizeLong } ?: 0L
        val free = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L
        val photoBytes = source.totalBytes(MediaFilter(mediaTypes = setOf(MediaType.IMAGE)))
        val videoBytes = source.totalBytes(MediaFilter(mediaTypes = setOf(MediaType.VIDEO)))
        val photoCount = source.count(MediaFilter(mediaTypes = setOf(MediaType.IMAGE)))
        val videoCount = source.count(MediaFilter(mediaTypes = setOf(MediaType.VIDEO)))
        StorageUsage(
            totalBytes = total,
            freeBytes = free,
            photoBytes = photoBytes,
            videoBytes = videoBytes,
            photoCount = photoCount,
            videoCount = videoCount,
            estimatedReclaimableBytes = (photoBytes + videoBytes) / 20, // conservative 5%
        )
    }

    suspend fun setFavorite(item: MediaItem, favorite: Boolean): Boolean {
        val mediaStoreOk = source.setFavorite(item, favorite)
        if (favorite) {
            favorites.add(LocalFavoriteEntity(item.id, System.currentTimeMillis()))
        } else {
            favorites.remove(item.id)
        }
        _invalidations.tryEmit(Unit)
        return mediaStoreOk || Build.VERSION.SDK_INT < Build.VERSION_CODES.R
    }

    suspend fun isFavorite(mediaId: Long): Boolean {
        if (favorites.isFavorite(mediaId)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return source.findById(mediaId)?.isFavorite == true
        }
        return false
    }

    suspend fun archive(item: MediaItem) {
        archive.archive(ArchivedEntity(item.id, System.currentTimeMillis(), item.name))
        _invalidations.tryEmit(Unit)
    }

    suspend fun unarchive(mediaId: Long) {
        archive.remove(mediaId)
        _invalidations.tryEmit(Unit)
    }

    fun observeArchivedIds(): Flow<List<Long>> = archive.observeIds()

    suspend fun archivedItems(): List<MediaItem> {
        val ids = archive.ids()
        return if (ids.isEmpty()) emptyList() else source.findByIds(ids)
    }

    suspend fun favoriteIds(): List<Long> = favorites.ids()

    suspend fun archivedIdsSnapshot(): List<Long> = archive.ids()

    /** Most recently added media, used for the "Recently added" home rail. */
    suspend fun recentlyAdded(limit: Int): List<MediaItem> =
        source.queryPage(MediaFilter(sortOrder = MediaFilter.SortOrder.RECENTLY_ADDED), limit, 0)

    /** Total library size in items, photos + videos. */
    suspend fun libraryCount(): Int =
        source.count(MediaFilter(mediaTypes = setOf(MediaType.IMAGE, MediaType.VIDEO)))

    suspend fun libraryBytes(): Long = source.totalBytes(MediaFilter())

    /** Pages through the whole library lazily — used by scanners, never held whole. */
    fun pageSequence(filter: MediaFilter = MediaFilter(), pageSize: Int = 200): Flow<List<MediaItem>> = flow {
        var offset = 0
        while (true) {
            val page = source.queryPage(filter, pageSize, offset)
            if (page.isEmpty()) break
            emit(page)
            if (page.size < pageSize) break
            offset += pageSize
        }
    }.flowOn(Dispatchers.IO)

    fun observeLibrary(): Flow<List<MediaItem>> = flow {
        emitAll(
            pageSequence(MediaFilter(mediaTypes = setOf(MediaType.IMAGE)))
        )
    }.onStart { emit(emptyList()) }.distinctUntilChanged()

    fun notifyLibraryChanged() {
        _invalidations.tryEmit(Unit)
    }

    val resolver get() = context.contentResolver

    private suspend fun MediaItem.withLocalFavorites(): MediaItem {
        if (isFavorite) return this
        val local = favorites.isFavorite(id)
        return if (local) copy(isFavorite = true) else this
    }
}
