package app.tideline.cleaner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tideline.cleaner.core.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class SessionRepositoryTest {

    private lateinit var graph: AppGraph
    private lateinit var source: FakeMediaSource

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = FakeMediaSource((1L..20L).map { FakeMediaSource.item(it) })
        graph = AppGraph(context, source, testDatabase(context), testPrefs(context))
    }

    @After
    fun tearDown() {
        graph.database.close()
    }

    @Test
    fun `recording a keep stores the decision and updates the session`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        val outcome = graph.sessions.record(
            item = source.library.first(),
            keep = true,
            scopeKey = scope,
            categoryKey = "all_photos",
            title = "All photos",
            total = 20,
        )
        assertTrue(outcome.accepted)
        assertEquals(1, graph.sessions.reviewedCount(scope))
        val session = graph.sessions.session(scope)
        assertEquals(1, session?.reviewed)
        assertEquals(20, session?.total)
    }

    @Test
    fun `delete decisions are listed for review with their sizes`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 20)
        graph.sessions.record(source.library[1], false, scope, "all_photos", "All photos", 20)
        graph.sessions.record(source.library[2], true, scope, "all_photos", "All photos", 20)

        val deletions = graph.sessions.deletionItems(scope)
        assertEquals(2, deletions.size)
        assertEquals(2_000_000, graph.sessions.pendingBytes(scope))
        assertEquals(3, graph.sessions.reviewedCount(scope))
    }

    @Test
    fun `undo removes the newest decision`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 20)
        graph.sessions.record(source.library[1], true, scope, "all_photos", "All photos", 20)

        val undone = graph.sessions.undoLast(scope)
        assertEquals(source.library[1].id, undone?.mediaId)
        assertTrue(undone!!.keep)
        assertEquals(1, graph.sessions.reviewedCount(scope))
        assertEquals(1, graph.sessions.deletionItems(scope).size)
    }

    @Test
    fun `undo on an empty scope returns null`() = runTest {
        assertNull(graph.sessions.undoLast(graph.sessions.scopeKeyFor("all_videos")))
    }

    @Test
    fun `undo of a delete removes it from the review list`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[3], false, scope, "all_photos", "All photos", 20)
        graph.sessions.undoLast(scope)
        assertTrue(graph.sessions.deletionItems(scope).isEmpty())
        assertEquals(0, graph.sessions.pendingBytes(scope))
    }

    @Test
    fun `decisions survive a new repository instance (process death)`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 20)

        // Simulate a cold start against the same database file.
        val secondGraph = AppGraph(ApplicationProvider.getApplicationContext(), source, graph.database, graph.preferences)
        val decisions = secondGraph.database.decisions().all(scope)
        assertEquals(1, decisions.size)
        assertFalse(decisions.first().keep)
        secondGraph.database.close()
    }

    @Test
    fun `unfinished session is offered for resume`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 20)
        val unfinished = graph.sessions.unfinishedSession()
        assertEquals(scope, unfinished?.scopeKey)
        assertEquals("All photos", unfinished?.title)
    }

    @Test
    fun `completing a session hides it from resume but keeps progress`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 1)
        graph.sessions.complete(scope)
        assertNull(graph.sessions.unfinishedSession())
        assertEquals(1, graph.sessions.reviewedCount(scope))
    }

    @Test
    fun `marking an item as keep removes it from pending deletions`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        graph.sessions.record(source.library[0], false, scope, "all_photos", "All photos", 20)
        graph.sessions.markKeep(scope, source.library[0].id)
        assertTrue(graph.sessions.deletionItems(scope).isEmpty())
    }

    @Test
    fun `free plan limit blocks swipes after the daily allowance`() = runTest {
        val scope = graph.sessions.scopeKeyFor("all_photos")
        var blockedAt = -1
        for (i in 0 until 60) {
            val outcome = graph.sessions.record(
                item = FakeMediaSource.item(1000L + i),
                keep = false,
                scopeKey = scope,
                categoryKey = "all_photos",
                title = "All photos",
                total = 100,
            )
            if (!outcome.accepted) {
                blockedAt = i
                assertTrue(outcome.limitReached)
                break
            }
        }
        assertEquals(50, blockedAt)
        assertEquals(50, graph.sessions.reviewedCount(scope))
    }

    @Test
    fun `scopes are independent of one another`() = runTest {
        val photos = graph.sessions.scopeKeyFor("all_photos")
        val videos = graph.sessions.scopeKeyFor("all_videos")
        graph.sessions.record(source.library[0], false, photos, "all_photos", "All photos", 10)
        graph.sessions.record(source.library[0], true, videos, "all_videos", "All videos", 10)
        assertEquals(1, graph.sessions.deletionItems(photos).size)
        assertTrue(graph.sessions.deletionItems(videos).isEmpty())
    }

    @Test
    fun `month scope keys are stable`() {
        assertEquals("month:2024-05", graph.sessions.monthScopeKey(2024, 5))
    }
}
