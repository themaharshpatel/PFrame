package dev.maharshpatel.pframe.slideshow

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.overlays.OverlayTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** F05 section 2 and 5: layers, status marks and the pointer handler on the real screen size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1138dp-h711dp-land")
class SlideshowContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneOffset.UTC)
    private val gestures = mutableListOf<GestureAction>()

    private fun photo(id: String, portrait: Boolean): SlidePhoto {
        val bitmap = if (portrait) ImageBitmap(6, 9) else ImageBitmap(9, 6)
        val ref = if (portrait) portrait(id) else landscape(id)
        return SlidePhoto(ref, LoadedPhoto(id, bitmap, ImageBitmap(4, 4), portrait))
    }

    private fun show(state: SlideshowUiState, settings: Settings = Settings()) = compose.setContent {
        SlideshowContent(state, settings, now, weather = null, onGesture = { gestures += it })
    }

    @Test
    fun offlineMarkAndHint() {
        show(SlideshowUiState(current = Frame.Single(photo("a", false), 1), offline = true, showSwipeHint = true))
        compose.onNodeWithTag(SlideshowTags.OFFLINE).assertExists()
        compose.onNodeWithTag(SlideshowTags.HINT).assertExists()
        compose.onNodeWithTag(SlideshowTags.MESSAGE).assertDoesNotExist()
    }

    @Test
    fun splitViewHasTwoInfoBlocks() {
        val details = listOf("a", "b").associateWith { PhotoDetail(it, city = "Porto", country = "Portugal") }
        show(SlideshowUiState(current = Frame.Split(photo("a", true), photo("b", true), 1), details = details))
        compose.onAllNodesWithTag(OverlayTags.INFO_BLOCK).assertCountEquals(2)
    }

    @Test
    fun messageWithoutPhoto() {
        show(SlideshowUiState(message = SlideMessage.NoPhotos))
        compose.onNodeWithTag(SlideshowTags.MESSAGE).assertExists()
        compose.onNodeWithTag(SlideshowTags.OFFLINE).assertDoesNotExist()
    }

    @Test
    fun tapsAndSwipeReachTheRule() {
        show(SlideshowUiState(current = Frame.Single(photo("a", false), 1)))
        val root = compose.onNodeWithTag(SlideshowTags.ROOT)
        root.performTouchInput { click(Offset(width * 0.1f, height * 0.5f)) }
        root.performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        root.performTouchInput { click(Offset(width * 0.9f, height * 0.5f)) }
        root.performTouchInput { swipe(Offset(width * 0.5f, 5f), Offset(width * 0.5f, height * 0.5f)) }
        compose.waitForIdle()
        assertEquals(
            listOf(GestureAction.Previous, GestureAction.TogglePause, GestureAction.Next, GestureAction.OpenSettings),
            gestures,
        )
    }
}
