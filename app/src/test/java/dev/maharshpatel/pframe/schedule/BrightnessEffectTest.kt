package dev.maharshpatel.pframe.schedule

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.maharshpatel.pframe.core.contracts.fakes.FakeRootShell
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [BrightnessEffect] applies the window plan to the activity window and restores it. */
@RunWith(RobolectricTestRunner::class)
class BrightnessEffectTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Device : DeviceScreen {
        override fun isInteractive() = true
        override fun bringAppToFront() = Unit
    }

    private fun brightness() = compose.activity.window.attributes.screenBrightness
    private fun keepOn() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0

    @Test
    fun appliesBrightnessDimAndBlackLayerAndRestoresOnDispose() {
        val repo = FakeSettingsRepository(
            Settings().let {
                it.copy(
                    display = it.display.copy(brightness = Brightness.Manual(0.4f)),
                    schedule = it.schedule.copy(inactiveMode = InactiveMode.Dimmed, dimLevel = 0.1f),
                )
            },
        )
        val controller = RootScreenController(FakeRootShell(RootStatus.Missing), repo.settings, Device(), flagSettleMs = 0)
        var shown by mutableStateOf(true)
        compose.setContent { if (shown) BrightnessEffect(controller, repo) }

        compose.waitForIdle()
        assertEquals(0.4f, brightness())
        assertTrue(keepOn())

        runBlocking { controller.sleep() }
        compose.waitForIdle()
        assertEquals(0.1f, brightness())

        runBlocking {
            repo.update { it.copy(schedule = it.schedule.copy(inactiveMode = InactiveMode.ScreenOff)) }
            controller.sleep()
        }
        compose.waitForIdle()
        assertEquals(0.01f, brightness())
        // No root: the keep-on flag is dropped while inactive, so the device's own timeout
        // applies (phones and tablets, 2026-12-20; it was kept on before).
        assertFalse(keepOn())

        runBlocking { controller.wake() }
        controller.setWindowBrightness(0.7f)
        compose.waitForIdle()
        assertEquals(0.7f, brightness())

        shown = false
        compose.waitForIdle()
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, brightness())
        assertFalse(keepOn())
    }
}
