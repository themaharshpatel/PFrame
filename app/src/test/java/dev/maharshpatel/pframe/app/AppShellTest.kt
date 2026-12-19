package dev.maharshpatel.pframe.app

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real app shell on fakes: opens at setup and every route shows its placeholder. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PFrameApp::class)
class AppShellTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensAtSetupAndReachesEveryRoute() {
        compose.onNodeWithTag("placeholder:${Routes.SETUP}").assertExists()
        compose.onNodeWithText("slideshow").performClick()
        compose.onNodeWithTag("placeholder:${Routes.SLIDESHOW}").assertExists()
        compose.onNodeWithText("settings").performClick()
        compose.onNodeWithTag("placeholder:${Routes.SETTINGS}").assertExists()

        compose.onNodeWithText("albums").performClick()
        compose.onNodeWithTag("placeholder:${Routes.albums(PickerMode.Include)}").assertExists()
        compose.onNodeWithText("done").performClick()
        compose.onNodeWithTag("placeholder:${Routes.SETTINGS}").assertExists()

        compose.onNodeWithText("people").performClick()
        compose.onNodeWithTag("placeholder:${Routes.people(PickerMode.Exclude)}").assertExists()
        compose.onNodeWithText("back").performClick()

        compose.onNodeWithText("location").performClick()
        compose.onNodeWithTag("placeholder:${Routes.LOCATION}").assertExists()
        compose.onNodeWithText("back").performClick()

        compose.onNodeWithText("logs").performClick()
        compose.onNodeWithTag("placeholder:${Routes.LOGS}").assertExists()
        compose.onNodeWithText("back").performClick()
        compose.onNodeWithText("back").performClick()
        compose.onNodeWithTag("placeholder:${Routes.SLIDESHOW}").assertExists()

        // Back on the slideshow is ignored (OQ-4) and the last screen is never popped.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("placeholder:${Routes.SLIDESHOW}").assertExists()
    }

    @Test
    fun routesAndDraftsRoundTrip() {
        assertEquals("settings/albums?mode=exclude", Routes.albums(PickerMode.Exclude))
        assertEquals(PickerMode.Exclude, Routes.parseMode("exclude"))
        assertEquals(PickerMode.Include, Routes.parseMode(null))
        assertEquals(Routes.SETUP, Routes.start(false))
        assertEquals(Routes.SLIDESHOW, Routes.start(true))
        val draft = Settings.Photos(useAllPhotos = false, albumIds = setOf("a", "b"))
        assertEquals(draft, NavControllerNavigator.decode(NavControllerNavigator.encode(draft)))
        assertEquals(null, NavControllerNavigator.decode("not json"))
    }
}
