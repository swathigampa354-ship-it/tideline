package app.tideline.cleaner.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlin.math.max

/**
 * Downscales media with `inSampleSize` so we never decode a full 50MP image into
 * memory just to look at it.
 */
object BitmapSampler {

    private const val TARGET = 64
    private const val MAX_DECODE_PX = 3_000_000

    fun loadSampled(resolver: ContentResolver, uri: Uri, target: Int = TARGET): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (w > target * 2 && h > target * 2 && w * h > MAX_DECODE_PX) {
                sample *= 2
                w /= 2
                h /= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sample)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    /** 9x8 grayscale sample used by the perceptual hash. */
    fun sampleGray(resolver: ContentResolver, uri: Uri): IntArray? {
        val bitmap = loadSampled(resolver, uri, 32) ?: return null
        return try {
            val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
            val pixels = IntArray(9 * 8)
            scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
            IntArray(pixels.size) { i ->
                val p = pixels[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                // Integer luma approximation (ITU-R BT.601)
                (r * 299 + g * 587 + b * 114) / 1000
            }
        } catch (t: Throwable) {
            null
        } finally {
            if (bitmap !== null && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * Variance of the Laplacian over a 256px sample: a low value means few sharp
     * edges, which is a solid heuristic for "blurry".
     */
    fun sharpnessScore(resolver: ContentResolver, uri: Uri): Double? {
        val bitmap = loadSampled(resolver, uri, 256) ?: return null
        return try {
            val scaled = if (bitmap.width > 256 || bitmap.height > 256) {
                val ratio = 256f / max(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    max(16, (bitmap.width * ratio).toInt()),
                    max(16, (bitmap.height * ratio).toInt()),
                    true,
                )
            } else {
                bitmap
            }
            val w = scaled.width
            val h = scaled.height
            if (w < 3 || h < 3) return null
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val gray = IntArray(pixels.size) { i ->
                val p = pixels[i]
                ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }
            var sum = 0.0
            var sumSq = 0.0
            var count = 0
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    val laplacian = (
                        -4 * gray[i] +
                            gray[i - 1] + gray[i + 1] + gray[i - w] + gray[i + w]
                        ).toDouble()
                    sum += laplacian
                    sumSq += laplacian * laplacian
                    count++
                }
            }
            if (count == 0) return null
            val mean = sum / count
            (sumSq / count) - mean * mean
        } catch (t: Throwable) {
            null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** Average luminance 0..255, used for the "very dark photo" suggestion. */
    fun averageLuminance(resolver: ContentResolver, uri: Uri): Double? {
        val bitmap = loadSampled(resolver, uri, 64) ?: return null
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            var total = 0L
            for (p in pixels) {
                total += ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }
            total.toDouble() / pixels.size
        } catch (t: Throwable) {
            null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }
}
