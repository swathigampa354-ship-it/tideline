package app.tideline.cleaner.data.duplicates

import app.tideline.cleaner.data.local.db.FingerprintDao
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A duplicate group resolved against live MediaStore metadata. */
data class ResolvedGroup(
    val id: String,
    val exact: Boolean,
    val items: List<MediaItem>,
    val recommendedKeepId: Long,
    val reclaimableBytes: Long,
)

class DuplicateRepository(
    private val fingerprints: FingerprintDao,
    private val media: MediaRepository,
) {
    suspend fun duplicateGroups(limitGroups: Int = 500): List<ResolvedGroup> =
        build(exact = true, limitGroups)

    suspend fun similarGroups(limitGroups: Int = 500): List<ResolvedGroup> =
        build(exact = false, limitGroups)

    private suspend fun build(exact: Boolean, limitGroups: Int): List<ResolvedGroup> = withContext(Dispatchers.IO) {
        val records = fingerprints.all().map {
            HashRecord(
                mediaId = it.mediaId,
                sizeBytes = it.sizeBytes,
                fullHash = it.fullHash,
                perceptualHash = it.perceptualHash,
                width = it.width,
                height = it.height,
            )
        }
        if (records.size < 2) return@withContext emptyList()
        val groups = if (exact) Grouping.groupExact(records) else Grouping.groupSimilar(records)
        if (groups.isEmpty()) return@withContext emptyList()

        val itemsById = media.findByIds(groups.flatMap { g -> g.members.map { it.mediaId } })
            .associateBy { it.id }

        groups.take(limitGroups).mapNotNull { g ->
            val items = g.members.mapNotNull { itemsById[it.mediaId] }
            if (items.size < 2) return@mapNotNull null
            ResolvedGroup(
                id = g.groupId,
                exact = exact,
                items = items,
                recommendedKeepId = if (items.any { it.id == g.recommendedKeepId }) {
                    g.recommendedKeepId
                } else {
                    items.maxByOrNull { it.width.toLong() * it.height }?.id ?: items.first().id
                },
                reclaimableBytes = items.sumOf { it.sizeBytes } -
                    (items.firstOrNull { it.id == g.recommendedKeepId }?.sizeBytes ?: 0L),
            )
        }
    }

    suspend fun cachedFingerprintCount(): Int = fingerprints.count()

    suspend fun clearCache() = withContext(Dispatchers.IO) { fingerprints.clear() }
}

/** Snapshot of one hash-scan run, surfaced to the UI. */
data class ScanProgress(
    val running: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val cancellable: Boolean = true,
    val finished: Boolean = false,
    val error: String? = null,
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (processed.toFloat() / total).coerceIn(0f, 1f)
}
