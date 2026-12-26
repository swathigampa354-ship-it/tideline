package app.tideline.cleaner.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.BurstMode
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import app.tideline.cleaner.R
import app.tideline.cleaner.data.media.CategoryCatalog

data class CategoryPresentation(
    val titleRes: Int,
    val icon: ImageVector,
)

private val map: Map<String, CategoryPresentation> = mapOf(
    CategoryCatalog.ALL_PHOTOS to CategoryPresentation(R.string.cat_photos, Icons.Filled.Image),
    CategoryCatalog.ALL_VIDEOS to CategoryPresentation(R.string.cat_videos, Icons.Filled.Videocam),
    CategoryCatalog.SCREENSHOTS to CategoryPresentation(R.string.cat_screenshots, Icons.Filled.Smartphone),
    CategoryCatalog.SCREEN_RECORDINGS to CategoryPresentation(R.string.cat_screen_recordings, Icons.Filled.VideoFile),
    CategoryCatalog.LARGE_VIDEOS to CategoryPresentation(R.string.cat_large_videos, Icons.Filled.VideoFile),
    CategoryCatalog.LARGE_FILES to CategoryPresentation(R.string.cat_large_files, Icons.Filled.PhotoLibrary),
    CategoryCatalog.DUPLICATES to CategoryPresentation(R.string.cat_duplicates, Icons.Filled.PhotoLibrary),
    CategoryCatalog.SIMILAR to CategoryPresentation(R.string.cat_similar, Icons.Filled.AutoAwesome),
    CategoryCatalog.BLURRY to CategoryPresentation(R.string.cat_blurry, Icons.Filled.BlurOff),
    CategoryCatalog.DARK to CategoryPresentation(R.string.cat_dark, Icons.Filled.DarkMode),
    CategoryCatalog.OLD_PHOTOS to CategoryPresentation(R.string.cat_old, Icons.Filled.History),
    CategoryCatalog.RECENT to CategoryPresentation(R.string.cat_recent, Icons.Filled.Timer),
    CategoryCatalog.FAVORITES to CategoryPresentation(R.string.cat_favorites, Icons.Filled.Favorite),
    CategoryCatalog.GIFS to CategoryPresentation(R.string.cat_gifs, Icons.Filled.Gif),
    CategoryCatalog.RAW to CategoryPresentation(R.string.cat_raw, Icons.Filled.CameraAlt),
    CategoryCatalog.PORTRAIT to CategoryPresentation(R.string.cat_portrait, Icons.Filled.People),
    CategoryCatalog.PANORAMA to CategoryPresentation(R.string.cat_panorama, Icons.Filled.Landscape),
    CategoryCatalog.BURST to CategoryPresentation(R.string.cat_burst, Icons.Filled.BurstMode),
    CategoryCatalog.SLOWMO to CategoryPresentation(R.string.cat_slowmo, Icons.Filled.SlowMotionVideo),
    CategoryCatalog.TIMELAPSE to CategoryPresentation(R.string.cat_timelapse, Icons.Filled.Timer),
    CategoryCatalog.MESSAGING to CategoryPresentation(R.string.cat_messaging, Icons.Filled.Chat),
    CategoryCatalog.DOWNLOADS to CategoryPresentation(R.string.cat_downloads, Icons.Filled.Download),
    CategoryCatalog.CAMERA to CategoryPresentation(R.string.cat_camera, Icons.Filled.CameraAlt),
    CategoryCatalog.SOCIAL to CategoryPresentation(R.string.cat_social, Icons.Filled.People),
    CategoryCatalog.SMART to CategoryPresentation(R.string.cat_smart, Icons.Filled.AutoAwesome),
    CategoryCatalog.MONTHS to CategoryPresentation(R.string.cat_months, Icons.Filled.CalendarMonth),
    CategoryCatalog.YEARS to CategoryPresentation(R.string.cat_years, Icons.Filled.CalendarMonth),
    CategoryCatalog.ALBUMS to CategoryPresentation(R.string.cat_albums, Icons.Filled.Folder),
)

fun presentationFor(categoryKey: String): CategoryPresentation =
    map[categoryKey] ?: CategoryPresentation(R.string.cat_photos, Icons.Filled.Image)

@Composable
fun CategoryGlyph(categoryKey: String, contentDescription: String? = null) {
    Icon(presentationFor(categoryKey).icon, contentDescription = contentDescription)
}
