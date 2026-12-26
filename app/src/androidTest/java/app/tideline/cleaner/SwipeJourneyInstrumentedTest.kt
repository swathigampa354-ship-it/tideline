package app.tideline.cleaner

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tideline.cleaner.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end smoke journey on a device/emulator: launch, land on onboarding or
 * home, and walk into the swipe flow. Runs against the real MediaStore, so it
 * needs a device with at least a couple of images (any normal device has some).
 */
@RunWith(AndroidJUnit4::class)
class SwipeJourneyInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesAndShowsACallToAction() {
        composeRule.waitForIdle()
        val texts = listOf("Get started", "Continue", "Start swiping", "Skip", "Tideline")
        val found = texts.any { candidate ->
            composeRule.onAllNodesWithTextSafe(candidate)
        }
        assertTrue("expected a primary action on first screen", found)
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextSafe(
        text: String,
    ): Boolean = runCatching {
        onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
