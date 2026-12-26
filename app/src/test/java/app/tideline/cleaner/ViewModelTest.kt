package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.media.CategoryCatalog
import app.tideline.cleaner.data.media.MediaFilter
import app.tideline.cleaner.ui.viewmodel.GallerySource
import app.tideline.cleaner.ui.viewmodel.GalleryViewModel
import app.tideline.cleaner.ui.viewmodel.HomeViewModel
import app.tideline.cleaner.ui.viewmodel.ReviewViewModel
import app.tideline.cleaner.ui.viewmodel.SwipeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
        graph = AppGraph(context, source, testDatabase(context))
    }

    @After
    fun tearDown() {
        graph.database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `swipe view model loads a deck and records a keep`() = runTest {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        advanceUntilIdle()

        assertTrue(vm.state.value.queue.isNotEmpty())
        assertTrue(vm.state.value.total >= vm.state.value.reviewed)
        val first = vm.state.value.current!!
        vm.decide(keep = true)
        advanceUntilIdle()

        assertEquals(1, vm.state.value.reviewed)
        assertEquals(first.id, graph.sessions.decisionIds(vm.state.value.scopeKey).first())
        assertTrue(vm.state.value.queue.none { it.id == first.id })
    }

    @Test
    fun `undo restores the previous card to the front of the deck`() = runTest {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        advanceUntilIdle()
        val first = vm.state.value.current!!
        vm.decide(keep = false)
        advanceUntilIdle()
        vm.undo()
        advanceUntilIdle()

        assertEquals(first.id, vm.state.value.current?.id)
        assertEquals(0, vm.state.value.reviewed)
        assertTrue(graph.sessions.deletionItems(vm.state.value.scopeKey).isEmpty())
    }

    @Test
    fun `deck paging keeps the queue short and loads more on demand`() = runTest {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.ALL_PHOTOS, "All photos", null, null)
        advanceUntilIdle()
        assertTrue(vm.state.value.queue.size <= 80)
        repeat(30) {
            vm.decide(keep = true)
            advanceUntilIdle()
        }
        assertTrue(vm.state.value.queue.isNotEmpty())
        assertEquals(30, vm.state.value.reviewed)
    }

    @Test
    fun `swipe through everything reaches the finished state`() = runTest {
        graph.preferences.setDebugUnlocked(true)
        val vm = SwipeViewModel(graph)
        vm.start(CategoryCatalog.SCREENSHOTS, "Screenshots", null, null)
        advanceUntilIdle()
        var guard = 0
        while (vm.state.value.current != null && guard++ < 20) {
            vm.decide(keep = true)
            advanceUntilIdle()
        }
        assertTrue(vm.state.value.finished)
        assertEquals(1, vm.state.value.reviewed)
    }

    @Test
    fun `review view model lists pending deletions and can keep them`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        source.library.take(3).forEach {
            graph.sessions.record(it, false, scope, "all_photos", "All photos", 120)
        }
        val vm = ReviewViewModel(graph)
        vm.load(scope, "All photos")
        advanceUntilIdle()

        assertEquals(3, vm.state.value.items.size)
        assertTrue(vm.state.value.allSelected)
        vm.toggleExcluded(vm.state.value.items.first().id)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.selectedCount)

        vm.keepInstead(vm.state.value.items.first().id)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.items.size)
        assertEquals(2, graph.sessions.deletionItems(scope).size)
    }

    @Test
    fun `review sorting orders by size descending`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        source.library.take(4).forEach {
            graph.sessions.record(it, false, scope, "all_photos", "All photos", 120)
        }
        val vm = ReviewViewModel(graph)
        vm.load(scope, "All photos")
        advanceUntilIdle()
        vm.setSort(app.tideline.cleaner.ui.viewmodel.ReviewSort.SIZE)
        advanceUntilIdle()
        val sizes = vm.state.value.items.map { it.sizeBytes }
        assertEquals(sizes.sortedDescending(), sizes)
    }

    @Test
    fun `gallery view model pages through favourites and clears selection`() = runTest {
        source.library[0] = source.library[0].copy(isFavorite = true)
        source.library[1] = source.library[1].copy(isFavorite = true)
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Favorites, "Favourites")
        advanceUntilIdle()

        assertEquals(2, vm.state.value.items.size)
        vm.toggleSelection(vm.state.value.items.first().id)
        advanceUntilIdle()
        assertTrue(vm.state.value.selectionMode)
        vm.clearSelection()
        assertNull(vm.state.value.selection.firstOrNull())
    }

    @Test
    fun `gallery search matches file names`() = runTest {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Search("Screenshot"), "Search")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.items.size)
        assertTrue(vm.state.value.items.first().name.contains("Screenshot"))
    }

    @Test
    fun `home view model reports storage and counts`() = runTest {
        val vm = HomeViewModel(graph)
        vm.refresh()
        advanceUntilIdle()
        val state = vm.state.value
        assertNotNull(state.storage)
        assertTrue(state.storage!!.photoCount > 0)
        assertTrue(state.storage!!.videoCount > 0)
        assertTrue(state.screenshotsCount >= 1)
        assertTrue(state.largeVideosCount >= 1)
    }

    @Test
    fun `home view model surfaces an unfinished session`() = runTest {
        graph.preferences.setDebugUnlocked(true)
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library.first(), true, scope, "all_photos", "All photos", 120)
        val vm = HomeViewModel(graph)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(scope, vm.state.value.unfinished?.scopeKey)
    }

    @Test
    fun `gallery handles an empty library without crashing`() = runTest {
        val emptySource = FakeMediaSource(emptyList())
        val emptyGraph = AppGraph(ApplicationProvider.getApplicationContext(), emptySource, testDatabase(ApplicationProvider.getApplicationContext()))
        val vm = GalleryViewModel(emptyGraph)
        vm.start(GallerySource.Category(CategoryCatalog.SCREENSHOTS), "Screenshots")
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(vm.state.value.endReached)
        emptyGraph.database.close()
    }

    @Test
    fun `gallery surfaces a source failure as an error state`() = runTest {
        source.failNextQuery = true
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.SCREENSHOTS), "Screenshots")
        advanceUntilIdle()
        assertNotNull(vm.state.value.error)
    }

    @Test
    fun `category paging never loads the same item twice`() = runTest {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.ALL_PHOTOS), "All photos")
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        val ids = vm.state.value.items.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test
    fun `sort changes reload the first page`() = runTest {
        val vm = GalleryViewModel(graph)
        vm.start(GallerySource.Category(CategoryCatalog.LARGE_FILES), "Large files")
        advanceUntilIdle()
        vm.setSort(MediaFilter.SortOrder.SIZE_LARGEST)
        advanceUntilIdle()
        val sizes = vm.state.value.items.map { it.sizeBytes }
        assertEquals(sizes.sortedDescending(), sizes)
    }
}
