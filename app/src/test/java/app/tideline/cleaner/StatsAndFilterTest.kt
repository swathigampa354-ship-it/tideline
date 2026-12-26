package app.tideline.cleaner

import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.data.model.MediaType
import app.tideline.cleaner.data.stats.StatsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsAndFilterTest {

    @Test
    fun `streak counts consecutive days ending today`() {
        val today = 20_000L
        val days = listOf(today, today - 1, today - 2)
        assertEquals(3, StatsRepository.streakFrom(days, today))
    }

    @Test
    fun `streak survives a day without activity if yesterday was active`() {
        val today = 20_000L
        assertEquals(2, StatsRepository.streakFrom(listOf(today - 1, today - 2), today))
    }

    @Test
    fun `streak resets after a two day gap`() {
        val today = 20_000L
        assertEquals(0, StatsRepository.streakFrom(listOf(today - 2, today - 3), today))
    }

    @Test
    fun `streak of empty history is zero`() {
        assertEquals(0, StatsRepository.streakFrom(emptyList(), 1L))
    }

    @Test
    fun `streak ignores duplicated days`() {
        val today = 100L
        assertEquals(2, StatsRepository.streakFrom(listOf(today, today, today - 1, today - 1), today))
    }

    @Test
    fun `filter for images only contains the media type predicate`() {
        val (selection, args) = MediaFilter(mediaTypes = setOf(MediaType.IMAGE)).buildSelection()
        assertNotNull(selection)
        assertTrue(selection!!.contains("media_type IN (1)"))
        assertTrue(selection.contains("is_pending = 0"))
        assertEquals(0, args.size)
    }

    @Test
    fun `size and date filters become bound arguments`() {
        val (selection, args) = MediaFilter(
            mediaTypes = setOf(MediaType.VIDEO),
            minSizeBytes = 100,
            maxDateTakenMs = 5000,
        ).buildSelection()
        assertTrue(selection!!.contains("_size >= ?"))
        assertTrue(selection.contains("<="))
        assertTrue(args.contains("100"))
        assertTrue(args.contains("5000"))
    }

    @Test
    fun `path filters match both relative path and legacy data column`() {
        val (selection, args) = MediaFilter(
            pathLikeAny = listOf("%/Screenshots/%"),
        ).buildSelection()
        assertTrue(selection!!.contains("relative_path LIKE ?"))
        assertTrue(selection.contains("_data LIKE ?"))
        assertEquals(2, args.size)
    }

    @Test
    fun `excluded ids are inlined as placeholders with matching args`() {
        val (selection, args) = MediaFilter(excludeIds = setOf(11L, 12L)).buildSelection()
        assertTrue(selection!!.contains("_id NOT IN (?,?)"))
        assertEquals(listOf("11", "12").sorted(), args.map { it }.sorted())
    }

    @Test
    fun `panorama filter uses an aspect ratio comparison`() {
        val def = CategoryCatalog.of(CategoryCatalog.PANORAMA)!!
        val (selection, _) = def.filter.buildSelection()
        assertTrue(selection!!.contains("CAST(width AS REAL)"))
    }

    @Test
    fun `every required cleanup category exists`() {
        val required = listOf(
            "all_photos", "all_videos", "screenshots", "screen_recordings", "large_videos",
            "large_files", "duplicates", "similar", "blurry", "old_photos", "recent",
            "favorites", "gifs", "raw", "portrait", "panorama", "burst", "slowmo",
            "timelapse", "messaging", "downloads", "camera", "social", "smart",
        )
        required.forEach { key ->
            assertNotNull("missing category $key", CategoryCatalog.of(key))
        }
    }

    @Test
    fun `category keys are unique`() {
        val keys = CategoryCatalog.all().map { it.key }
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun `premium gating is applied to expensive scanners`() {
        assertTrue(CategoryCatalog.of(CategoryCatalog.DUPLICATES)!!.premium)
        assertTrue(CategoryCatalog.of(CategoryCatalog.SIMILAR)!!.premium)
        assertTrue(CategoryCatalog.of(CategoryCatalog.LARGE_FILES)!!.premium)
        assertTrue(!CategoryCatalog.of(CategoryCatalog.SCREENSHOTS)!!.premium)
    }
}
