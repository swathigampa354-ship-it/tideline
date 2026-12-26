package app.tideline.cleaner.data.smart

import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.data.local.db.FingerprintDao
import app.tideline.cleaner.data.local.db.IgnoreDao
import app.tideline.cleaner.data.local.db.IgnoredSuggestionEntity
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.media.MediaRepository
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

enum class SuggestionReason(val key: String, val premium: Boolean = false) {
    BLURRY("blurry"),
    VERY_DARK("dark"),
    SCREENSHOT("screenshot"),
    REPEATED_SCREENSHOT("repeated_screenshot"),
    OLD_LARGE_VIDEO("old_large_video", premium = true),
    VERY_LARGE_FILE("very_large_file", premium = true),
    UNUSED_DOWNLOAD("unused_download"),
    MESSAGING("messaging"),
    LOW_QUALITY("low_quality"),
    LONG_SCREEN_RECORDING("long_screen_recording", premium = true),
}

/**
 * Rule-based, fully local suggestions. Every rule produces a human readable
 * reason that the UI shows next to the item; nothing is ever auto-selected for
 * deletion.
 */
class SmartSuggestionEngine(
    private val media: MediaRepository,
    private val fingerprints: FingerprintDao,
    private val ignores: IgnoreDao,
) {

    data class Suggestion(
        val item: MediaItem,
        val reason: SuggestionReason,
        val detail: String,
    )

    suspend fun suggestions(limit: Int = 300, nowMs: Long = System.currentTimeMillis()): List<Suggestion> =
        withContext(Dispatchers.IO) {
            val allIgnored = HashMap<String, Set<Long>>()
            for (reason in SuggestionReason.entries) {
                allIgnored[reason.key] = ignores.ignoredIds(reason.key).toSet()
            }
            val out = LinkedHashMap<Long, Suggestion>()

            fun add(item: MediaItem, reason: SuggestionReason, detail: String) {
                if (out.containsKey(item.id)) return
                val ignored = allIgnored[reason.key].orEmpty()
                if (item.id in ignored) return
                out[item.id] = Suggestion(item, reason, detail)
            }

            // ---- Analysis-driven rules (need the fingerprint cache) ----
            val prints = fingerprints.all()
            if (prints.isNotEmpty()) {
                val byId = HashMap<Long, MediaItem>()
                for (chunk in prints.map { it.mediaId }.chunked(400)) {
                    media.findByIds(chunk).forEach { byId[it.id] = it }
                }
                for (print in prints) {
                    val item = byId[print.mediaId] ?: continue
                    if (item.isVideo) continue
                    val sharp = print.sharpness
                    if (sharp != null && sharp < BLUR_THRESHOLD) {
                        add(item, SuggestionReason.BLURRY, "Sharpness ${"%.1f".format(sharp)} — below the ${BLUR_THRESHOLD.toInt()} clarity bar")
                    }
                    val luma = print.luminance
                    if (luma != null && luma < DARK_THRESHOLD) {
                        add(item, SuggestionReason.VERY_DARK, "Average brightness ${luma.toInt()}/255 — hard to see",
                        )
                    }
                    if (item.width in 1..LOW_QUALITY_MAX_WIDTH && item.sizeBytes < LOW_QUALITY_MAX_BYTES * 4) {
                        add(
                            item, SuggestionReason.LOW_QUALITY,
                            "${item.width}×${item.height} · only ${Formatters.bytes(item.sizeBytes)}",
                        )
                    }
                }
            }

            // ---- Metadata driven rules ----
            val monthMs = TimeUnit.DAYS.toMillis(30)
            for (item in pageOf(MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    pathLikeAny = listOf("%/Screenshots/%", "%/Screenshot/%")), 400)) {
                add(item, SuggestionReason.SCREENSHOT, "Screenshot from ${Formatters.relativeDays(item.dateTakenMs, nowMs)}")
            }

            for (item in pageOf(MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    pathLikeAny = listOf("%/Screen recordings/%", "%/Screenrecord/%")), 200)) {
                if (item.durationMs > TimeUnit.MINUTES.toMillis(3)) {
                    add(
                        item, SuggestionReason.LONG_SCREEN_RECORDING,
                        "${Formatters.duration(item.durationMs)} screen recording · ${Formatters.bytes(item.sizeBytes)}",
                    )
                }
            }

            for (item in pageOf(MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    minSizeBytes = OLD_VIDEO_MIN_BYTES,
                    maxDateTakenMs = nowMs - TimeUnit.DAYS.toMillis(365 * 2),
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST), 150)) {
                add(
                    item, SuggestionReason.OLD_LARGE_VIDEO,
                    "${Formatters.bytes(item.sizeBytes)} video from ${Formatters.relativeDays(item.dateTakenMs, nowMs)}",
                )
            }

            for (item in pageOf(MediaFilter(
                    minSizeBytes = VERY_LARGE_BYTES,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST), 100)) {
                add(item, SuggestionReason.VERY_LARGE_FILE, "Unusually large file · ${Formatters.bytes(item.sizeBytes)}")
            }

            for (item in pageOf(MediaFilter(
                    pathLikeAny = listOf("%Download%", "%download%"),
                    maxDateTakenMs = nowMs - monthMs,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST), 150)) {
                add(
                    item, SuggestionReason.UNUSED_DOWNLOAD,
                    "Downloaded ${Formatters.relativeDays(item.dateTakenMs, nowMs)} and untouched since",
                )
            }

            for (item in pageOf(MediaFilter(
                    pathLikeAny = listOf(
                        "%com.whatsapp%", "%Telegram%", "%com.facebook.orca%", "%Signal%",
                        "%com.discord%", "%Snapchat%",
                    ),
                    maxDateTakenMs = nowMs - monthMs,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST), 200)) {
                add(
                    item, SuggestionReason.MESSAGING,
                    "Received in a chat app · ${Formatters.relativeDays(item.dateTakenMs, nowMs)}",
                )
            }

            out.values.take(limit)
        }

    suspend fun ignore(mediaId: Long, reason: SuggestionReason) {
        ignores.ignore(IgnoredSuggestionEntity(mediaId, reason.key, System.currentTimeMillis()))
    }

    suspend fun unignore(mediaId: Long, reason: String) = ignores.unignore(mediaId, reason)

    private suspend fun pageOf(filter: MediaFilter, limit: Int): List<MediaItem> =
        media.page(filter, limit, 0)

    companion object {
        const val BLUR_THRESHOLD = 42.0
        const val DARK_THRESHOLD = 24.0
        const val LOW_QUALITY_MAX_WIDTH = 720
        const val LOW_QUALITY_MAX_BYTES = 60_000L
        val OLD_VIDEO_MIN_BYTES = 80L * 1024 * 1024
        val VERY_LARGE_BYTES = 200L * 1024 * 1024

        /** Category keys whose results are suggestions the user can ignore. */
        val ignorableReasons = listOf(
            CategoryCatalog.BLURRY, CategoryCatalog.DARK, CategoryCatalog.SCREENSHOTS,
        )
    }
}
