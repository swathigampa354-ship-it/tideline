package app.tideline.cleaner

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end smoke journey on a device or emulator: the app launches and shows a
 * primary action, so the navigation graph and the first screen render with real
 * resources and a real MediaStore.
 */
@RunWith(AndroidJUnit4::class)
class SwipeJourneyInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun visible(candidates: List<String>): Boolean =
        candidates.any { text ->
            composeRule.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

    @Test
    fun appLaunchesAndShowsAPrimaryAction() {
        composeRule.waitForIdle()
        val found = visible(
            listOf(
                "Get started", "Start swiping", "Continue", "Skip",
                "Tideline", "Keep", "Delete",
            ),
        )
        assertTrue(
            "expected a primary action on the first screen",
            found,
        )
    }
}
