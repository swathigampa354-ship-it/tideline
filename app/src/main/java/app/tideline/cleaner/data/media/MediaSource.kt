package app.tideline.cleaner.data.media

import app.tideline.cleaner.data.model.AlbumBucket
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.MonthGroup
import kotlinx.coroutines.flow.Flow

/**
 * The slice of MediaStore behaviour the app depends on. Keeping it behind an
 * interface lets tests run the whole data + ViewModel stack against a fake
 * library without touching the real device.
 */
interface MediaSource {
    suspend fun queryPage(filter: MediaFilter, limit: Int, offset: Int): List<MediaItem>
    suspend fun count(filter: MediaFilter): Int
    suspend fun totalBytes(filter: MediaFilter): Long
    suspend fun findById(id: Long): MediaItem?
    suspend fun findByIds(ids: Collection<Long>, filter: MediaFilter = MediaFilter()): List<MediaItem>
    suspend fun albums(): List<AlbumBucket>
    suspend fun months(): List<MonthGroup>
    suspend fun monthBounds(year: Int, month: Int): Pair<Long, Long>
    suspend fun onThisDay(nowMs: Long = System.currentTimeMillis()): List<MediaItem>
    fun observeChanges(): Flow<Unit>
    suspend fun setFavorite(item: MediaItem, favorite: Boolean): Boolean
}
