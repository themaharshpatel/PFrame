package dev.maharshpatel.pframe.weather

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.ui.FRAME_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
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
 * The location picker on a phone held upright (phones and tablets, 2026-12-20): one column
 * with the search field above its results; the frame keeps two panes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocationPhoneTest {

    @get:Rule
    val compose = createComposeRule()

    private val state = LocationUiState(
        query = "Par",
        results = listOf(
            PlaceMatch(2988507, "Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris"),
            PlaceMatch(4717560, "Paris", "Texas", "United States", 33.66094, -95.55551, "America/Chicago"),
        ),
        place = Place("Lisbon", "Lisbon", "Portugal", 38.71667, -9.13333, "Europe/Lisbon"),
    )

    private fun show(): MutableList<String> {
        val calls = mutableListOf<String>()
        compose.setContent {
            PFrameTheme {
                LocationContent(
                    state = state,
                    onQueryChange = {},
                    onResultSelected = { calls += "result:${it.id}" },
                    onToggleCoordinates = { calls += "coordinates" },
                    onLatitudeChange = {},
                    onLongitudeChange = {},
                    onSaveCoordinates = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        return calls
    }

    @Test
    fun searchFieldIsAboveItsResultsInOneColumn() {
        val calls = show()
        val w = compose.onRoot().fetchSemanticsNode().size.width
        compose.onNodeWithTag("weather:column").assertExists()
        val search = compose.onNodeWithTag("weather:search").assertUsable(w).fetchSemanticsNode().boundsInRoot
        val place = compose.onNodeWithTag("weather:place").fetchSemanticsNode().boundsInRoot
        val result = compose.onNodeWithTag("weather:result:2988507").assertUsable(w).fetchSemanticsNode().boundsInRoot
        assertTrue("place card above the search", place.bottom <= search.top)
        assertTrue("search above the results", search.bottom <= result.top)
        compose.onNodeWithTag("weather:result:2988507").performClick()
        compose.onNodeWithText("Enter coordinates").performScrollTo().assertUsable(w).performClick()
        assertEquals(listOf("result:2988507", "coordinates"), calls)
    }

    @Test
    @Config(qualifiers = FRAME_QUALIFIERS)
    fun theFrameKeepsTwoPanes() {
        show()
        compose.onNodeWithTag("weather:column").assertDoesNotExist()
        val search = compose.onNodeWithTag("weather:search").fetchSemanticsNode().boundsInRoot
        val place = compose.onNodeWithTag("weather:place").fetchSemanticsNode().boundsInRoot
        assertTrue("search to the right of the place card", search.left >= place.right)
    }
}
