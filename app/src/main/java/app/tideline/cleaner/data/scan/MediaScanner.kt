package app.tideline.cleaner.data.scan

import android.content.ContentResolver
import app.tideline.cleaner.core.BitmapSampler
import app.tideline.cleaner.core.Hashing
import app.tideline.cleaner.data.local.db.FingerprintDao
import app.tideline.cleaner.data.local.db.FingerprintEntity
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Fills the fingerprint cache that powers duplicate, similar, blurry and dark
 * detection. Works page-by-page, is cancellable at any point and resumes from the
 * cache on the next run.
 */
class MediaScanner(
    private val resolver: ContentResolver,
    private val media: MediaRepository,
    private val fingerprints: FingerprintDao,
) {

    data class ScanOutcome(
        val processed: Int,
        val total: Int,
        val skipped: Int,
        val errors: Int,
        val cancelled: Boolean,
    )

    suspend fun scan(
        force: Boolean = false,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> },
    ): ScanOutcome = withContext(Dispatchers.IO) {
        val total = media.libraryCount()
        var processed = 0
        var skipped = 0
        var errors = 0
        var cancelled = false

        val filter = MediaFilter(sortOrder = MediaFilter.SortOrder.DATE_OLDEST)
        try {
            media.pageSequence(filter, PAGE_SIZE).collect { page ->
                coroutineContext.ensureActive()
                val existing = fingerprints.forIds(page.map { it.id }).associateBy { it.mediaId }
                val pending = mutableListOf<FingerprintEntity>()
                for (item in page) {
                    coroutineContext.ensureActive()
                    val cached = existing[item.id]
                    if (!force && cached != null && cached.sizeBytes == item.sizeBytes) {
                        skipped++
                        processed++
                        onProgress(processed, total)
                        continue
                    }
                    val entity = runCatching { fingerprint(item) }.getOrNull()
                    if (entity == null) {
                        errors++
                    } else {
                        pending += entity
                    }
                    processed++
                    if (processed % 8 == 0 || processed == total) onProgress(processed, total)
                }
                if (pending.isNotEmpty()) {
                    fingerprints.upsertAll(pending)
                    kotlinx.coroutines.yield()
                }
                onProgress(processed, total)
            }
        } catch (ce: CancellationException) {
            cancelled = true
            throw ce
        } catch (t: Throwable) {
            errors++
        }
        ScanOutcome(processed = processed, total = total, skipped = skipped, errors = errors, cancelled = cancelled)
    }

    private suspend fun fingerprint(item: MediaItem): FingerprintEntity? {
        if (item.isVideo) {
            val full = if (item.sizeBytes <= MAX_FULL_HASH_VIDEO) {
                Hashing.fullHash { resolver.openInputStream(item.uri) }
            } else {
                Hashing.quickHash({ resolver.openInputStream(item.uri) }, item.sizeBytes)
            }
            return FingerprintEntity(
                mediaId = item.id,
                sizeBytes = item.sizeBytes,
                dateModifiedMs = item.dateAddedMs,
                fullHash = full,
                perceptualHash = 0L,
                width = item.width,
                height = item.height,
                sharpness = null,
                luminance = null,
                scannedAt = System.currentTimeMillis(),
            )
        }

        val gray = BitmapSampler.sampleGray(resolver, item.uri)
        val perceptual = if (gray != null) Hashing.dHash(gray) else 0L
        val sharpness = runCatching { BitmapSampler.sharpnessScore(resolver, item.uri) }.getOrNull()
        val luminance = runCatching { BitmapSampler.averageLuminance(resolver, item.uri) }.getOrNull()
        val full = if (item.sizeBytes <= MAX_FULL_HASH_IMAGE) {
            Hashing.fullHash { resolver.openInputStream(item.uri) }
        } else {
            Hashing.quickHash({ resolver.openInputStream(item.uri) }, item.sizeBytes)
        }
        return FingerprintEntity(
            mediaId = item.id,
            sizeBytes = item.sizeBytes,
            dateModifiedMs = item.dateAddedMs,
            fullHash = full,
            perceptualHash = perceptual,
            width = item.width,
            height = item.height,
            sharpness = sharpness,
            luminance = luminance,
            scannedAt = System.currentTimeMillis(),
        )
    }

    companion object {
        const val JOB_KEY = "media_fingerprint_scan"
        private const val PAGE_SIZE = 120
        private const val MAX_FULL_HASH_IMAGE = 80L * 1024 * 1024
        private const val MAX_FULL_HASH_VIDEO = 40L * 1024 * 1024
    }
}
