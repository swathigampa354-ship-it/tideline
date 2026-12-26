package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.ui.viewmodel.GallerySource
import app.tideline.cleaner.ui.viewmodel.GalleryViewModel
import app.tideline.cleaner.ui.viewmodel.HomeViewModel
import app.tideline.cleaner.ui.viewmodel.ReviewSort
import app.tideline.cleaner.ui.viewmodel.ReviewViewModel
import app.tideline.cleaner.ui.viewmodel.SwipeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ViewModel behaviour with a fake library. ViewModels hop to Dispatchers.IO, so
 * assertions poll until the state settles instead of assuming the work is done.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var graph: AppGraph
    private lateinit var source: FakeMediaSource

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = FakeMediaSource(
            (1L..120L).map { id ->
                FakeMediaSource.item(
                    id = id,
                    isVideo = id % 10 == 0L,
                    sizeBytes = if (id % 10 == 0L) 200_000_000 else 1_500_000,
                    takenDaysAgo = id.toLong(),
                )
            } + FakeMediaSource.item(
                999,
                name = "Screenshot_1.png",
                path = "Pictures/Screenshots/",
                bucketName = "Screenshots",
                bucketId = "screens",
            ),
        )
        graph = AppGraph(context, source, testDatabase(context), testPrefs(context))
    }

    @After
    fun tearDown() {
        graph.database.close()
        Dispatchers.resetMain()
    }

    /** Polls a condition so real-thread work can finish. */
    private fun waitUntil(message: String, timeoutMs: Long = 10_000, block: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (block()) return
            Thread.sleep(20)
        }
        throw AssertionError("timed out waiting for: $message")
    }

    @Test
    fun `swipe view model loads a deck and records a keep`() = runBlocking {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        waitUntil("deck loaded") { vm.state.value.queue.isNotEmpty() }

        val first = vm.state.value.current!!
        vm.decide(keep = true)
        waitUntil("decision recorded") { vm.state.value.reviewed == 1 }

        assertEquals(first.id, graph.sessions.decisionIds(vm.state.value.scopeKey).first())
        assertTrue(vm.state.value.queue.none { it.id == first.id })
    }

    @Test
    fun `undo restores the previous card to the front of the deck`() = runBlocking {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        waitUntil("deck loaded") { vm.state.value.queue.isNotEmpty() }
        val first = vm.state.value.current!!
        vm.decide(keep = false)
        waitUntil("decision recorded") { vm.state.value.reviewed == 1 }

        vm.undo()
        waitUntil("undo applied") { vm.state.value.reviewed == 0 }
        assertEquals(first.id, vm.state.value.current?.id)
        assertTrue(graph.sessions.deletionItems(vm.state.value.scopeKey).isEmpty())
    }

    @Test
    fun `deck paging keeps the queue short and loads more on demand`() = runBlocking {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        waitUntil("deck loaded") { vm.state.value.queue.isNotEmpty() }
        assertTrue("queue should be paged, was ${vm.state.value.queue.size}", vm.state.value.queue.size <= 80)

        repeat(20) {
            vm.decide(keep = true)
            waitUntil("decision $it") { vm.state.value.reviewed == it + 1 }
        }
        assertTrue(vm.state.value.queue.isNotEmpty())
    }

    @Test
    fun `swipe through everything reaches the finished state`() = runBlocking {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.SCREENSHOTS, "Screenshots", null, null)
        waitUntil("deck loaded") { vm.state.value.queue.isNotEmpty() }
        var guard = 0
        while (vm.state.value.current != null && guard++ < 20) {
            val before = vm.state.value.reviewed
            vm.decide(keep = true)
            waitUntil("decision applied") { vm.state.value.reviewed == before + 1 }
        }
        assertTrue(vm.state.value.finished)
        assertEquals(1, vm.state.value.reviewed)
    }

    @Test
    fun `review view model lists pending deletions and can keep them`() = runBlocking {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        source.library.take(3).forEach {
            graph.sessions.record(it, false, scope, "all_photos", "All photos", 120)
        }
        val vm = ReviewViewModel(graph)
        vm.load(scope, "All photos")
        waitUntil("review loaded") { vm.state.value.items.size == 3 }
        assertTrue(vm.state.value.allSelected)

        vm.toggleExcluded(vm.state.value.items.first().id)
        waitUntil("one deselected") { vm.state.value.selectedCount == 2 }

        vm.keepInstead(vm.state.value.items.first().id)
        waitUntil("kept item removed") { vm.state.value.items.size == 2 }
        assertEquals(2, graph.sessions.deletionItems(scope).size)
    }

    @Test
    fun `review sorting orders by size descending`() = runBlocking {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        source.library.take(4).forEach {
            graph.sessions.record(it, false, scope, "all_photos", "All photos", 120)
        }
        val vm = ReviewViewModel(graph)
        vm.load(scope, "All photos")
        waitUntil("review loaded") { vm.state.value.items.size == 4 }

        vm.setSort(ReviewSort.SIZE)
        waitUntil("sorted by size") {
            val sizes = vm.state.value.items.map { it.sizeBytes }
            sizes == sizes.sortedDescending()
        }
    }

    @Test
    fun `gallery view model pages through favourites and clears selection`() = runBlocking {
        source.library[0] = source.library[0].copy(isFavorite = true)
        source.library[1] = source.library[1].copy(isFavorite = true)
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Favorites, "Favourites")
        waitUntil("favourites loaded") { vm.state.value.items.size == 2 }

        vm.toggleSelection(vm.state.value.items.first().id)
        waitUntil("selection mode on") { vm.state.value.selectionMode }
        vm.clearSelection()
        assertNull(vm.state.value.selection.firstOrNull())
    }

    @Test
    fun `gallery search matches file names`() = runBlocking {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Search("Screenshot"), "Search")
        waitUntil("search results") { vm.state.value.items.isNotEmpty() }
        assertEquals(1, vm.state.value.items.size)
        assertTrue(vm.state.value.items.first().name.contains("Screenshot"))
    }

    @Test
    fun `home view model reports storage and counts`() = runBlocking {
        val vm = HomeViewModel(graph)
        vm.refresh()
        waitUntil("storage loaded") { vm.state.value.storage != null }
        val state = vm.state.value
        assertTrue(state.storage!!.photoCount > 0)
        assertTrue(state.storage!!.videoCount > 0)
        assertTrue(state.screenshotsCount >= 1)
        assertTrue(state.largeVideosCount >= 1)
    }

    @Test
    fun `home view model surfaces an unfinished session`() = runBlocking {
        graph.preferences.setDebugUnlocked(true)
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library.first(), true, scope, "all_photos", "All photos", 120)
        val vm = HomeViewModel(graph)
        vm.refresh()
        waitUntil("resume card") { vm.state.value.unfinished != null }
        assertEquals(scope, vm.state.value.unfinished?.scopeKey)
    }

    @Test
    fun `gallery handles an empty library without crashing`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val emptyGraph = AppGraph(context, FakeMediaSource(emptyList()), testDatabase(context), testPrefs(context))
        val vm = GalleryViewModel(emptyGraph)
        vm.start(GallerySource.Category(CategoryCatalog.SCREENSHOTS), "Screenshots")
        waitUntil("empty state") { vm.state.value.endReached }
        assertTrue(vm.state.value.items.isEmpty())
        emptyGraph.database.close()
    }

    @Test
    fun `gallery surfaces a source failure as an error state`() = runBlocking {
        source.failNextQuery = true
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.SCREENSHOTS), "Screenshots")
        waitUntil("error state") { vm.state.value.error != null }
        assertNotNull(vm.state.value.error)
    }

    @Test
    fun `category paging never loads the same item twice`() = runBlocking {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.ALL_PHOTOS), "All photos")
        waitUntil("first page") { vm.state.value.items.isNotEmpty() }
        val firstPageSize = vm.state.value.items.size
        vm.loadMore()
        waitUntil("second page") { vm.state.value.items.size > firstPageSize }
        val ids = vm.state.value.items.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun `sort changes reload the first page`() = runBlocking {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.LARGE_FILES), "Large files")
        waitUntil("first page") { vm.state.value.items.isNotEmpty() }
        vm.setSort(MediaFilter.SortOrder.SIZE_LARGEST)
        waitUntil("sorted by size") {
            val sizes = vm.state.value.items.map { it.sizeBytes }
            sizes == sizes.sortedDescending()
        }
    }
}
