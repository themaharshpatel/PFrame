package dev.maharshpatel.pframe.pickers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F10 sections 1 and 4: rows, All photos rule, memories, match line texts. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1138dp-h711dp-land")
class SourcesPanelTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun allPhotosDisablesSourcesButNotExcludes() {
        val opened = mutableListOf<Pair<PickerKind, PickerMode>>()
        var photos by mutableStateOf(Settings.Photos(excludedAlbumIds = setOf("x")))
        compose.setContent {
            PFrameTheme {
                SourcesPanel(photos, { photos = it }, { k, m -> opened += k to m }, MatchCountState(count = 12345), {})
            }
        }
        compose.onNodeWithText("Albums (0)").assertIsNotEnabled()
        compose.onNodeWithText("Albums (0)").performClick()
        compose.onNodeWithText("Excluded albums (1)").performClick()
        assertEquals(listOf(PickerKind.Albums to PickerMode.Exclude), opened)
        compose.onNodeWithText("About 12\u00A0345 photos match, plus today's memories").assertExists()

        compose.onNodeWithText("All photos").performClick()
        compose.onNodeWithText("Albums (0)").performClick()
        assertEquals(PickerKind.Albums to PickerMode.Include, opened.last())

        compose.onNodeWithText("Memories first").performClick()
        assertEquals(MemoriesMode.First, photos.memories)
        assertEquals(false, photos.useAllPhotos)
    }

    @Test
    fun zeroAndFailedCounts() {
        var state by mutableStateOf(MatchCountState(count = 0))
        var retries = 0
        compose.setContent {
            PFrameTheme { MatchCountLine(state, MemoriesMode.Off, onRetry = { retries++ }) }
        }
        compose.onNodeWithText("No photos match. The frame will show nothing.").assertExists()
        state = MatchCountState(count = 0, failed = true)
        compose.onNodeWithText("Couldn't count photos").assertExists()
        compose.onNodeWithTag(PickerTags.MATCH_RETRY).performClick()
        assertEquals(1, retries)
    }
}
