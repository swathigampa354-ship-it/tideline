package app.tideline.cleaner

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithContentDescription
import app.tideline.cleaner.data.model.MediaItem
import app.tideline.cleaner.ui.components.EmptyState
import app.tideline.cleaner.ui.components.SelectableMediaTile
import app.tideline.cleaner.ui.theme.TidelineTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith

/** Compose component checks on a device or emulator. */
@RunWith(AndroidJUnit4::class)
class ComponentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun item(id: Long, video: Boolean = false) = MediaItem(
        id = id,
        uri = android.net.Uri.parse("content://media/external/images/media/$id"),
        name = "item_$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 1_500_000,
        dateTakenMs = System.currentTimeMillis(),
        dateAddedMs = System.currentTimeMillis(),
        width = 4000,
        height = 3000,
        bucketId = "camera",
        bucketName = "Camera",
        relativePath = "DCIM/Camera/",
        durationMs = if (video) 12_000 else 0,
        isVideo = video,
        isFavorite = false,
    )

    @Test
    fun `empty state shows its title and call to action`() {
        var clicked = false
        composeRule.setContent {
            TidelineTheme(dynamicColor = false) {
                EmptyState(
                    title = "Nothing here",
                    body = "There is no media in this set yet.",
                    actionLabel = "Scan",
                    onAction = { clicked = true },
                )
            }
        }
        composeRule.onNodeWithText("Nothing here").assertIsDisplayed()
        composeRule.onNodeWithText("Scan").performClick()
        composeRule.waitForIdle()
        assertTrue(clicked)
    }

    @Test
    fun `selectable tile exposes accessibility state and toggles`() {
        var toggled = false
        composeRule.setContent {
            TidelineTheme(dynamicColor = false) {
                SelectableMediaTile(
                    item = item(7),
                    selected = false,
                    onToggle = { toggled = true },
                )
            }
        }
        composeRule.onNodeWithContentDescription("item_7.jpg, not selected, 1.4 MB").performClick()
        composeRule.waitForIdle()
        assertTrue(toggled)
    }

    @Test
    fun `selected tile exposes its selected state`() {
        composeRule.setContent {
            TidelineTheme(dynamicColor = false) {
                SelectableMediaTile(item = item(8), selected = true, onToggle = {})
            }
        }
        composeRule.onNodeWithContentDescription("item_8.jpg, selected, 1.4 MB").assertIsDisplayed()
    }

    @Test
    fun `dark theme renders without crashing`() {
        composeRule.setContent {
            TidelineTheme(themeMode = app.tideline.cleaner.ui.theme.ThemeMode.DARK, dynamicColor = false) {
                EmptyState(title = "Dark mode", body = "Renders in dark")
            }
        }
        composeRule.onNodeWithText("Dark mode").assertIsDisplayed()
    }
}
