package dev.maharshpatel.pframe.pickers

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertSegmentLabelsFit
import dev.maharshpatel.pframe.pickers.ScreenChecks.assertUsable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pickers and the sources panel on a phone held upright (phones and tablets,
 * 2026-12-20): Back, search and Done fit, album rows fit the width, the people grid has three
 * columns, and the Memories choice is not cut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PickersPhoneTest {

    @get:Rule
    val compose = createComposeRule()

    private val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
        .components { add(Interceptor { chain -> ErrorResult(null, chain.request, IllegalStateException("offline test")) }) }
        .build()

    private fun state(kind: PickerKind): PickerUiState {
        val rows = (1..9).map { i ->
            PickerRow(PickerItem("id-$i", "A rather long name number $i", null, photoCount = 1200 * i, shared = i == 1), selected = i == 2, conflict = PickerConflict.None)
        }
        return PickerUiState(kind, PickerMode.Include, loading = false, rows = rows, chips = listOf(PickerChip("id-2", rows[1].item.name)))
    }

    private fun width() = compose.onRoot().fetchSemanticsNode().size.width

    private fun checkTopBar() {
        val w = width()
        compose.onNodeWithTag(PickerTags.BACK).assertUsable(w)
        compose.onNodeWithTag(PickerTags.DONE).assertUsable(w)
        compose.onNodeWithTag(PickerTags.SEARCH).assertUsable(w)
        compose.onNodeWithTag(PickerTags.chip("id-2")).assertUsable(w)
    }

    @Test
    fun albumPickerFits() {
        compose.setContent {
            PFrameTheme { AlbumPickerContent(state(PickerKind.Albums), imageLoader, {}, {}, {}, {}, {}, {}) }
        }
        checkTopBar()
        compose.onNodeWithTag(PickerTags.row("id-1")).assertUsable(width())
    }

    @Test
    fun peopleGridHasThreeColumns() {
        compose.setContent {
            PFrameTheme { PeoplePickerContent(state(PickerKind.People), imageLoader, {}, {}, {}, {}, {}, {}) }
        }
        checkTopBar()
        val cells = (1..4).map { compose.onNodeWithTag(PickerTags.row("id-$it")).assertUsable(width()).fetchSemanticsNode().boundsInRoot }
        assertEquals("first three on one line", 1, cells.take(3).map { it.top }.distinct().size)
        assertTrue("fourth on the next line", cells[3].top > cells[0].top)
    }

    @Test
    fun sourcesPanelMemoriesChoiceFits() {
        compose.setContent {
            PFrameTheme { SourcesPanel(Settings.Photos(), {}, { _, _ -> }, MatchCountState(count = 12), {}) }
        }
        assertTrue(assertSegmentLabelsFit(compose, "sources panel") >= 1)
    }
}
