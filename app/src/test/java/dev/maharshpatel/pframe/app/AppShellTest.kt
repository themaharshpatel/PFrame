package dev.maharshpatel.pframe.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.PHONE_LANDSCAPE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The navigation shell: every route shows the screen tagged `screen:<route>` (placeholder or
 * real), Back pops, and Back on the slideshow is ignored. Navigation goes through the
 * [NavHostController], never through on-screen texts, so features can replace placeholders
 * freely (CONTRACT_REQUESTS 2026-12-20 · F07).
 */
@RunWith(RobolectricTestRunner::class)
open class AppShellTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController

    private fun show(start: String) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Real screens start real services; the photo pool schedules work (CONTRACT_REQUESTS F09).
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val container = AppContainer(app)
        compose.setContent {
            nav = rememberNavController()
            PFrameNavHost(nav, start, container)
        }
    }

    private fun assertScreen(route: String) {
        compose.waitForIdle()
        compose.onNodeWithTag(SCREEN_TAG_PREFIX + route).assertExists()
    }

    private fun go(route: String) {
        compose.runOnUiThread { nav.navigate(route) }
        assertScreen(route)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun everyRouteShowsItsScreenAndBackPops() {
        show(Routes.SETUP)
        assertScreen(Routes.SETUP)
        go(Routes.SETTINGS)
        for (route in listOf(
            Routes.albums(PickerMode.Include),
            Routes.albums(PickerMode.Exclude),
            Routes.people(PickerMode.Include),
            Routes.people(PickerMode.Exclude),
            Routes.LOCATION,
            Routes.LOGS,
        )) {
            go(route)
            back()
            assertScreen(Routes.SETTINGS)
        }
        back()
        assertScreen(Routes.SETUP)
    }

    @Test
    fun backOnTheSlideshowIsIgnored() {
        show(Routes.SLIDESHOW)
        assertScreen(Routes.SLIDESHOW)
        back()
        assertScreen(Routes.SLIDESHOW)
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

/** The same shell on a phone held upright (phones and tablets, 2026-12-20). */
@Config(qualifiers = PHONE_QUALIFIERS)
class AppShellPhoneTest : AppShellTest()

/** The same shell on a phone on its side. */
@Config(qualifiers = PHONE_LANDSCAPE_QUALIFIERS)
class AppShellPhoneLandscapeTest : AppShellTest()
