package app.tideline.cleaner

import android.app.Application
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.notifications.Notifications
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache

class TidelineApp : Application(), ImageLoaderFactory {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        Notifications.ensureChannels(this)
    }

    /**
     * Coil loader tuned for thumbnails: bounded memory + disk caches, video frame
     * decoding so video tiles get a poster without ExoPlayer instances.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("media_thumbs"))
                .maxSizeBytes(220L * 1024 * 1024)
                .build()
        }
        .crossfade(120)
        .build()
}
