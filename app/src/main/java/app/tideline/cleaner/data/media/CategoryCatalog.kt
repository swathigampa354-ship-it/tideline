package app.tideline.cleaner.data.media

import app.tideline.cleaner.data.model.MediaType
import java.util.concurrent.TimeUnit

/** How a category turns into content the UI can show. */
enum class CategoryKind {
    /** Paged list straight from MediaStore. */
    LIST,
    /** Grouped (duplicates / similar) — handled by the hash scanner. */
    GROUPS,
    /** Time buckets (months / years). */
    TIME_BUCKETS,
    /** Album buckets. */
    BUCKETS,
    /** Local analysis (blur, darkness) — handled by the smart engine. */
    ANALYSIS,
}

data class CategoryDef(
    val key: String,
    val kind: CategoryKind,
    val premium: Boolean = false,
    val filter: MediaFilter = MediaFilter(),
    /** Short line used in home tiles / headers, resolved in the UI layer. */
    val subtitleKey: String? = null,
)

/**
 * Every cleanup entry point in the app. Kept in one place so home, the month
 * selector and the deep links all resolve to exactly the same filters.
 */
object CategoryCatalog {
    const val ALL_PHOTOS = "all_photos"
    const val ALL_VIDEOS = "all_videos"
    const val SCREENSHOTS = "screenshots"
    const val SCREEN_RECORDINGS = "screen_recordings"
    const val LARGE_VIDEOS = "large_videos"
    const val LARGE_FILES = "large_files"
    const val DUPLICATES = "duplicates"
    const val SIMILAR = "similar"
    const val BLURRY = "blurry"
    const val DARK = "dark"
    const val OLD_PHOTOS = "old_photos"
    const val RECENT = "recent"
    const val FAVORITES = "favorites"
    const val GIFS = "gifs"
    const val RAW = "raw"
    const val PORTRAIT = "portrait"
    const val PANORAMA = "panorama"
    const val BURST = "burst"
    const val SLOWMO = "slowmo"
    const val TIMELAPSE = "timelapse"
    const val MESSAGING = "messaging"
    const val DOWNLOADS = "downloads"
    const val CAMERA = "camera"
    const val SOCIAL = "social"
    const val SMART = "smart"
    const val MONTHS = "months"
    const val YEARS = "years"
    const val ALBUMS = "albums"

    private val screenshotPaths = listOf("%/Screenshots/%", "%/Screenshot/%")
    private val screenRecordingPaths = listOf(
        "%/Screen recordings/%", "%/Screen Records/%", "%/ScreenRecorder/%", "%/Screenrecord/%",
    )

    fun of(key: String, nowMs: Long = System.currentTimeMillis()): CategoryDef? = all(nowMs).firstOrNull { it.key == key }

    fun all(nowMs: Long = System.currentTimeMillis()): List<CategoryDef> {
        val day = TimeUnit.DAYS.toMillis(1)
        return listOf(
            CategoryDef(ALL_PHOTOS, CategoryKind.LIST, filter = MediaFilter(mediaTypes = setOf(MediaType.IMAGE))),
            CategoryDef(ALL_VIDEOS, CategoryKind.LIST, filter = MediaFilter(mediaTypes = setOf(MediaType.VIDEO))),
            CategoryDef(
                SCREENSHOTS, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    pathLikeAny = screenshotPaths,
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                SCREEN_RECORDINGS, CategoryKind.LIST,
                premium = true,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    pathLikeAny = screenRecordingPaths,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST,
                ),
            ),
            CategoryDef(
                LARGE_VIDEOS, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    minSizeBytes = 100L * 1024 * 1024,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST,
                ),
            ),
            CategoryDef(
                LARGE_FILES, CategoryKind.LIST,
                premium = true,
                filter = MediaFilter(
                    minSizeBytes = 50L * 1024 * 1024,
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST,
                ),
            ),
            CategoryDef(DUPLICATES, CategoryKind.GROUPS, premium = true),
            CategoryDef(SIMILAR, CategoryKind.GROUPS, premium = true),
            CategoryDef(BLURRY, CategoryKind.ANALYSIS),
            CategoryDef(DARK, CategoryKind.ANALYSIS),
            CategoryDef(
                OLD_PHOTOS, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    maxDateTakenMs = nowMs - 365L * day,
                    sortOrder = MediaFilter.SortOrder.DATE_OLDEST,
                ),
            ),
            CategoryDef(
                RECENT, CategoryKind.LIST,
                filter = MediaFilter(
                    minDateTakenMs = nowMs - 7L * day,
                    sortOrder = MediaFilter.SortOrder.RECENTLY_ADDED,
                ),
            ),
            CategoryDef(
                FAVORITES, CategoryKind.LIST,
                filter = MediaFilter(onlyFavorites = true, sortOrder = MediaFilter.SortOrder.DATE_NEWEST),
            ),
            CategoryDef(
                GIFS, CategoryKind.LIST,
                filter = MediaFilter(mediaTypes = setOf(MediaType.IMAGE), mimeEquals = listOf("image/gif")),
            ),
            CategoryDef(
                RAW, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    mimeLikeAny = listOf("image/x-adobe-dng", "image/x-canon-cr2", "image/x-nikon-nef", "image/arw", "%raw%"),
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST,
                ),
            ),
            CategoryDef(
                PORTRAIT, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    tallerThanWide = true,
                    minAspect = 0.4f,
                    maxAspect = 0.85f,
                ),
            ),
            CategoryDef(
                PANORAMA, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    minAspect = 2.0f,
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                BURST, CategoryKind.LIST,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.IMAGE),
                    nameLikeAny = listOf("%BURST%", "%_BURST%", "%burst%"),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                SLOWMO, CategoryKind.LIST,
                premium = true,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    pathLikeAny = listOf("%Slow%", "%slow%"),
                    sortOrder = MediaFilter.SortOrder.SIZE_LARGEST,
                ),
            ),
            CategoryDef(
                TIMELAPSE, CategoryKind.LIST,
                premium = true,
                filter = MediaFilter(
                    mediaTypes = setOf(MediaType.VIDEO),
                    pathLikeAny = listOf("%Timelapse%", "%Time-lapse%", "%timelapse%"),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                MESSAGING, CategoryKind.LIST,
                filter = MediaFilter(
                    pathLikeAny = listOf(
                        "%com.whatsapp%", "%Telegram%", "%com.facebook.orca%", "%Messenger%",
                        "%Signal%", "%com.discord%", "%Snapchat%", "%WeChat%",
                    ),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                DOWNLOADS, CategoryKind.LIST,
                filter = MediaFilter(
                    pathLikeAny = listOf("%Download%", "%download%"),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                CAMERA, CategoryKind.LIST,
                filter = MediaFilter(
                    pathLikeAny = listOf("%/DCIM/Camera/%", "%/DCIM/Camera%"),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(
                SOCIAL, CategoryKind.LIST,
                premium = true,
                filter = MediaFilter(
                    pathLikeAny = listOf(
                        "%Instagram%", "%Facebook%", "%Twitter%", "%TikTok%", "%Pinterest%",
                        "%Reddit%", "%LinkedIn%", "%Threads%",
                    ),
                    sortOrder = MediaFilter.SortOrder.DATE_NEWEST,
                ),
            ),
            CategoryDef(SMART, CategoryKind.ANALYSIS),
            CategoryDef(MONTHS, CategoryKind.TIME_BUCKETS),
            CategoryDef(YEARS, CategoryKind.TIME_BUCKETS),
            CategoryDef(ALBUMS, CategoryKind.BUCKETS),
        )
    }
}
