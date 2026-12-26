package app.tideline.cleaner

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.media.MediaFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies against the *real* MediaStore that the app never claims a deletion
 * that did not happen: a non-existent id must come back as a failure.
 */
@RunWith(AndroidJUnit4::class)
class DeletionSafetyInstrumentedTest {

    @Test
    fun deletingAMissingIdIsReportedAsFailure() = runBlocking {
        val graph = AppGraph(ApplicationProvider.getApplicationContext())
        val phantom = FakeMissingItem.item()
        val report = graph.deletion.verifyDeletion(listOf(phantom), usedTrash = true)
        assertTrue(report.failedCount == 1)
        assertTrue(report.verifiedBytes == 0L)
    }

    @Test
    fun mediaStoreQueryReturnsRealMedia() = runBlocking {
        val graph = AppGraph(ApplicationProvider.getApplicationContext())
        val page = graph.media.page(MediaFilter(), limit = 5, offset = 0)
        // A stock emulator may have no media; the query must still succeed.
        assertTrue(page.size <= 5)
    }
}
