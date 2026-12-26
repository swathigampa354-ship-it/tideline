package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.deletion.DeletionService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deletion safety: storage is only reported as recovered for files that were
 * re-queried and found gone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DeletionSafetyTest {

    private lateinit var graph: AppGraph
    private lateinit var source: FakeMediaSource
    private lateinit var deletion: DeletionService

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = FakeMediaSource((1L..10L).map { FakeMediaSource.item(it, sizeBytes = 2_000_000) })
        graph = AppGraph(context, source, testDatabase(context), testPrefs(context))
        deletion = graph.deletion
    }

    @After
    fun tearDown() = graph.database.close()

    @Test
    fun `items that survived are reported as failures, not recoveries`() = runTest {
        val items = source.library.take(4)
        val report = deletion.verifyDeletion(items, usedTrash = true)
        assertEquals(0, report.deletedCount)
        assertEquals(4, report.failedCount)
        assertEquals(0L, report.verifiedBytes)
        assertFalse(report.allSucceeded)
    }

    @Test
    fun `items that are gone count as verified recovery`() = runTest {
        val items = source.library.take(3)
        source.library.removeAll { it.id in items.map { item -> item.id } }
        val report = deletion.verifyDeletion(items, usedTrash = true)
        assertEquals(3, report.deletedCount)
        assertEquals(6_000_000L, report.verifiedBytes)
        assertTrue(report.allSucceeded)
    }

    @Test
    fun `partial failures are reported individually`() = runTest {
        val items = source.library.take(4)
        source.library.removeIf { it.id == items[0].id || it.id == items[2].id }
        val report = deletion.verifyDeletion(items, usedTrash = true)
        assertEquals(2, report.deletedCount)
        assertEquals(2, report.failedCount)
        assertEquals(setOf(items[1].id, items[3].id), report.failedIds.toSet())
        assertEquals(4_000_000L, report.verifiedBytes)
    }

    @Test
    fun `empty request is a no-op`() = runTest {
        val report = deletion.verifyDeletion(emptyList(), usedTrash = true)
        assertEquals(0, report.requested)
        assertEquals(0L, report.verifiedBytes)
    }

    @Test
    fun `trash support follows the platform version`() {
        // Robolectric runs API 33, where MediaStore supports Trash.
        assertTrue(deletion.supportsTrash)
    }

    @Test
    fun `finalizing a deletion writes history and only clears deleted ids`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        source.library.take(3).forEach {
            graph.sessions.record(it, false, scope, "all_photos", "All photos", 10)
        }
        val items = source.library.take(3)
        source.library.removeIf { it.id == items[0].id }

        val report = deletion.verifyDeletion(items, usedTrash = true)
        val summary = graph.deletionCoordinator.finalize(items, report, "All photos", scope)

        assertEquals(1, summary.deletedCount)
        assertEquals(2, summary.failedCount)
        assertEquals(2_000_000L, summary.verifiedBytes)
        assertEquals(2, graph.sessions.deletionItems(scope).size)
        assertEquals(2, graph.sessions.reviewedCount(scope))

        val history = graph.database.history().lastCleanupAt()
        assertTrue(history != null && history > 0)
    }

    @Test
    fun `statistics only count verified bytes`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        val items = source.library.take(2)
        items.forEach { graph.sessions.record(it, false, scope, "all_photos", "All photos", 10) }
        source.library.removeIf { it.id == items[0].id }

        val report = deletion.verifyDeletion(items, usedTrash = true)
        graph.deletionCoordinator.finalize(items, report, "All photos", scope)

        val stats = graph.database.stats().since(0).firstOrNull { it.bytesRecovered > 0 }
        assertEquals(2_000_000L, stats?.bytesRecovered)
    }

    @Test
    fun `failed deletions never claim recovered space`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        val items = source.library.take(2)
        items.forEach { graph.sessions.record(it, false, scope, "all_photos", "All photos", 10) }

        val report = deletion.verifyDeletion(items, usedTrash = true)
        val summary = graph.deletionCoordinator.finalize(items, report, "All photos", scope)

        assertEquals(0L, summary.verifiedBytes)
        assertEquals(0, summary.deletedCount)
        assertTrue(summary.failedNames.isNotEmpty())
        assertEquals(2, graph.sessions.deletionItems(scope).size)
    }
}
