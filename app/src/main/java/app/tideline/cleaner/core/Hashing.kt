package app.tideline.cleaner.core

import java.io.InputStream
import java.security.MessageDigest

/**
 * Content fingerprinting that never needs the whole file in memory.
 *  - [fullHash]   : SHA-256 over a stream (exact duplicate proof).
 *  - [quickHash]  : SHA-256 over the first + last 64 KiB (cheap pre-check).
 *  - [perceptual] : 64-bit dHash from a 9x8 grayscale sample (near duplicates).
 */
object Hashing {

    private const val CHUNK = 8 * 1024

    fun fullHash(open: () -> InputStream?): String? = digest(open) { it }

    fun quickHash(open: () -> InputStream?, sizeBytes: Long): String? {
        val stream = open() ?: return null
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(CHUNK)
            var read = 0L
            while (read < 64 * 1024) {
                val n = stream.read(buffer)
                if (n <= 0) break
                md.update(buffer, 0, n)
                read += n
            }
            if (sizeBytes > 128 * 1024) {
                stream.skip(sizeBytes - 64 * 1024 - read)
                var tail = 0L
                while (tail < 64 * 1024) {
                    val n = stream.read(buffer)
                    if (n <= 0) break
                    md.update(buffer, 0, n)
                    tail += n
                }
            }
            md.digest().toHex()
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { stream.close() }
        }
    }

    private fun digest(open: () -> InputStream?, transform: (InputStream) -> InputStream): String? {
        val stream = open() ?: return null
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(CHUNK)
            while (true) {
                val n = stream.read(buffer)
                if (n <= 0) break
                md.update(buffer, 0, n)
            }
            md.digest().toHex()
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { stream.close() }
        }
    }

    /**
     * Difference hash. [pixels] must be a 9x8 grayscale sample in row-major order
     * (width 9, height 8), produced by [app.tideline.cleaner.core.BitmapSampler].
     */
    fun dHash(pixels: IntArray, width: Int = 9, height: Int = 8): Long {
        var hash = 0L
        var bit = 0
        for (y in 0 until height) {
            for (x in 0 until width - 1) {
                val left = pixels[y * width + x]
                val right = pixels[y * width + x + 1]
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) sb.append("%02x".format(b))
        return sb.toString()
    }
}

/** Threshold below which two perceptual hashes are considered the same scene. */
const val SIMILAR_HAMMING_THRESHOLD = 8

fun isSimilar(a: Long, b: Long, threshold: Int = SIMILAR_HAMMING_THRESHOLD): Boolean =
    Hashing.hammingDistance(a, b) <= threshold
