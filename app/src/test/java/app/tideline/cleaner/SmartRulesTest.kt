package app.tideline.cleaner

import app.tideline.cleaner.core.Formatters
import app.tideline.cleaner.core.Hashing
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.data.model.monthKeyOf
import app.tideline.cleaner.data.smart.SmartSuggestionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmartRulesTest {

    @Test
    fun `formatBytes is human readable`() {
        assertEquals("0 B", Formatters.bytes(0))
        assertEquals("512 B", Formatters.bytes(512))
        assertEquals("1.0 KB", Formatters.bytes(1024))
        assertEquals("1.5 MB", Formatters.bytes(1024L * 1024 + 512L * 1024))
        assertEquals("2.0 GB", Formatters.bytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun `duration formatting handles hours`() {
        assertEquals("0:00", Formatters.duration(0))
        assertEquals("0:05", Formatters.duration(5_000))
        assertEquals("1:01", Formatters.duration(61_000))
        assertEquals("1:01:01", Formatters.duration(3_661_000))
    }

    @Test
    fun `resolution and percent guards zero`() {
        assertEquals("—", Formatters.resolution(0, 0))
        assertEquals("1920 × 1080", Formatters.resolution(1920, 1080))
        assertEquals(0f, Formatters.percent(5, 0))
        assertEquals(0.5f, Formatters.percent(5, 10))
    }

    @Test
    fun `dHash is stable for identical samples`() {
        val sample = IntArray(72) { it % 255 }
        assertEquals(Hashing.dHash(sample), Hashing.dHash(sample))
    }

    @Test
    fun `dHash differs for inverted gradients`() {
        val rising = IntArray(72) { i -> (i % 9) * 28 }
        val falling = IntArray(72) { i -> 255 - (i % 9) * 28 }
        assertTrue(Hashing.hammingDistance(Hashing.dHash(rising), Hashing.dHash(falling)) > 8)
    }

    @Test
    fun `hamming distance of identical hashes is zero`() {
        assertEquals(0, Hashing.hammingDistance(12345L, 12345L))
    }

    @Test
    fun `blur and dark thresholds separate clean signals`() {
        assertTrue(SmartSuggestionEngine.BLUR_THRESHOLD > 0)
        assertTrue(SmartSuggestionEngine.DARK_THRESHOLD < 64)
    }

    @Test
    fun `month key is stable and sortable`() {
        val cal = Calendar.getInstance().apply {
            clear()
            set(2024, Calendar.MARCH, 15, 12, 0, 0)
        }
        assertEquals("2024-03", monthKeyOf(cal.timeInMillis))
    }

    @Test
    fun `media item exposes extension and aspect ratio`() {
        val item = MediaItem(
            id = 1,
            uri = android.net.Uri.EMPTY,
            name = "IMG_0001.JPG",
            mimeType = "image/jpeg",
            sizeBytes = 100,
            dateTakenMs = 0,
            dateAddedMs = 0,
            width = 4000,
            height = 2000,
            bucketId = "1",
            bucketName = "Camera",
            relativePath = "DCIM/Camera/",
            durationMs = 0,
            isVideo = false,
            isFavorite = false,
        )
        assertEquals("jpg", item.extension)
        assertEquals(2f, item.aspectRatio, 0.001f)
        assertFalse(item.isVideo)
    }
}
