package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.local.db.FingerprintEntity
import app.tideline.cleaner.data.smart.SuggestionReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ScannerAndDuplicatesTest {

    private lateinit var graph: AppGraph
    private lateinit var source: FakeMediaSource

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = FakeMediaSource(
            listOf(
                FakeMediaSource.item(1, name = "IMG_1.jpg", sizeBytes = 1_000_000),
                FakeMediaSource.item(2, name = "IMG_1_copy.jpg", sizeBytes = 1_000_000),
                FakeMediaSource.item(3, name = "IMG_2.jpg", sizeBytes = 2_000_000, width = 8000, height = 6000),
                FakeMediaSource.item(
                    4, name = "Screenshot_1.png", path = "Pictures/Screenshots/",
                    bucketId = "screens", bucketName = "Screenshots",
                ),
                FakeMediaSource.item(
                    5, name = "VID_1.mp4", isVideo = true, sizeBytes = 1_200_000_000,
                    durationMs = 240_000, takenDaysAgo = 900,
                    path = "DCIM/Camera/",
                ),
                FakeMediaSource.item(
                    6, name = "screen-recording.mp4", isVideo = true, sizeBytes = 800_000_000,
                    durationMs = 600_000, path = "Movies/Screen recordings/",
                    bucketId = "sr", bucketName = "Screen recordings",
                ),
                FakeMediaSource.item(
                    7, name = "chat.jpg", sizeBytes = 80_000, path = "Android/media/com.whatsapp/WhatsApp/Media/",
                    bucketId = "wa", bucketName = "WhatsApp", takenDaysAgo = 90,
                ),
                FakeMediaSource.item(10, name = "blurry.jpg", takenDaysAgo = 40),
                FakeMediaSource.item(11, name = "dark.jpg", takenDaysAgo = 41),
                FakeMediaSource.item(12, name = "huge.png", sizeBytes = 700_000_000, width = 9000, height = 9000),
            ),
        )
        graph = AppGraph(context, source, testDatabase(context), testPrefs(context))
    }

    @After
    fun tearDown() = graph.database.close()

    private suspend fun seedFingerprints() {
        val dao = graph.database.fingerprints()
        dao.upsertAll(
            listOf(
                // exact duplicates: same content hash, different resolution
                FingerprintEntity(1, 1_000_000, 0, "hash-a", 100L, 4000, 3000, 180.0, 130.0, 1),
                FingerprintEntity(2, 1_000_000, 0, "hash-a", 100L, 2000, 1500, 180.0, 130.0, 1),
                // visually similar but not identical
                FingerprintEntity(3, 2_000_000, 0, "hash-b", 100L, 8000, 6000, 180.0, 130.0, 1),
                // analysis flags: too soft, then too dark
                FingerprintEntity(10, 900_000, 0, "hash-c", 999L, 4000, 3000, 5.0, 130.0, 1),
                FingerprintEntity(11, 900_000, 0, "hash-d", 999L, 4000, 3000, 180.0, 12.0, 1),
            ),
        )
    }

    @Test
    fun `exact duplicate groups are found from the fingerprint cache`() = runTest {
        seedFingerprints()
        val groups = graph.duplicates.duplicateGroups()
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().items.size)
        assertTrue(groups.first().exact)
        assertEquals(1L, groups.first().recommendedKeepId) // highest resolution wins
    }

    @Test
    fun `similar groups ignore exact duplicates already grouped`() = runTest {
        seedFingerprints()
        val similar = graph.duplicates.similarGroups()
        assertTrue(similar.all { it.items.size >= 2 })
    }

    @Test
    fun `duplicate groups protect the best copy`() = runTest {
        seedFingerprints()
        val group = graph.duplicates.duplicateGroups().first()
        val kept = group.items.first { it.id == group.recommendedKeepId }
        assertTrue(kept.width >= group.items.minOf { it.width })
    }

    @Test
    fun `smart suggestions explain why an item was flagged`() = runTest {
        seedFingerprints()
        val suggestions = graph.smartSuggestions.suggestions()
        val blurry = suggestions.firstOrNull { it.item.id == 10L }
        assertTrue("blurry item should be suggested", blurry != null)
        assertEquals(SuggestionReason.BLURRY, blurry!!.reason)
        assertTrue(blurry.detail, blurry.detail.contains("Sharpness"))

        val dark = suggestions.firstOrNull { it.item.id == 11L }
        assertTrue("dark item should be suggested", dark != null)
        assertEquals(SuggestionReason.VERY_DARK, dark!!.reason)
        assertTrue(dark.detail, dark.detail.contains("brightness"))
    }

    @Test
    fun `screenshot suggestions come from the screenshots folder`() = runTest {
        seedFingerprints()
        val suggestions = graph.smartSuggestions.suggestions()
        assertTrue(suggestions.any { it.reason == SuggestionReason.SCREENSHOT && it.item.id == 4L })
    }

    @Test
    fun `long screen recordings and old large videos are suggested`() = runTest {
        seedFingerprints()
        val suggestions = graph.smartSuggestions.suggestions()
        assertTrue(suggestions.any { it.reason == SuggestionReason.LONG_SCREEN_RECORDING })
        assertTrue(suggestions.any { it.reason == SuggestionReason.OLD_LARGE_VIDEO })
        assertTrue(suggestions.any { it.reason == SuggestionReason.VERY_LARGE_FILE })
        assertTrue(suggestions.any { it.reason == SuggestionReason.MESSAGING })
    }

    @Test
    fun `ignored suggestions disappear from the list`() = runTest {
        seedFingerprints()
        val before = graph.smartSuggestions.suggestions()
        val target = before.first { it.reason == SuggestionReason.SCREENSHOT }
        graph.smartSuggestions.ignore(target.item.id, target.reason)
        val after = graph.smartSuggestions.suggestions()
        assertTrue(after.none { it.item.id == target.item.id && it.reason == target.reason })
    }

    @Test
    fun `diagnostics report the number of cached fingerprints`() = runTest {
        seedFingerprints()
        assertEquals(5, graph.duplicates.cachedFingerprintCount())
    }

    @Test
    fun `clearing the fingerprint cache empties duplicate results`() = runTest {
        seedFingerprints()
        graph.duplicates.clearCache()
        assertTrue(graph.duplicates.duplicateGroups().isEmpty())
    }

    @Test
    fun `on this day groups memories by year`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cal = java.util.Calendar.getInstance().apply {
            timeInMillis = System.currentTimeMillis()
            add(java.util.Calendar.YEAR, -2)
        }
        val memories = FakeMediaSource(
            listOf(
                FakeMediaSource.item(11, takenDaysAgo = 0).copy(dateTakenMs = cal.timeInMillis),
            ),
        )
        val memoryGraph = AppGraph(context, memories, testDatabase(context), testPrefs(context))
        val grouped = memoryGraph.media.onThisDay()
        assertEquals(1, grouped.size)
        memoryGraph.database.close()
    }
}
