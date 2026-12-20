package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BrightnessTest {

    private val eps = 1e-4f

    @Test
    fun luxCurve() {
        assertEquals(0.05f, AutoBrightness.levelForLux(0f), eps)
        assertEquals(0.05f + 0.25f, AutoBrightness.levelForLux(9f), eps) // log10(10) = 1
        assertEquals(0.05f + 0.5f, AutoBrightness.levelForLux(99f), eps)
        assertEquals(0.05f + 0.75f, AutoBrightness.levelForLux(999f), eps)
        assertEquals(1f, AutoBrightness.levelForLux(100_000f), eps) // clamped
        assertEquals(0.05f, AutoBrightness.levelForLux(-5f), eps) // bad sensor value
    }

    @Test
    fun movingAverage() {
        assertEquals(100f, AutoBrightness.smooth(null, 100f), eps)
        assertEquals(80f, AutoBrightness.smooth(100f, 0f), eps)
        assertEquals(64f, AutoBrightness.smooth(80f, 0f), eps)
        assertEquals(20f, AutoBrightness.smooth(0f, 100f), eps)
    }

    @Test
    fun trackerSmoothsAndIgnoresSmallChanges() {
        val tracker = AutoBrightnessTracker()
        assertEquals(AutoBrightness.levelForLux(99f), tracker.onSample(99f)!!, eps)
        // Same light: no change to apply.
        assertNull(tracker.onSample(99f))
        // Sudden darkness is smoothed: the first dark sample (lux 99 -> 79.2) moves the level
        // by < 0.03, so nothing is applied; the second (lux 63.36) is applied.
        assertNull(tracker.onSample(0f))
        val dark = tracker.onSample(0f)
        assertNotNull(dark)
        assertEquals(AutoBrightness.levelForLux(63.36f), dark!!, 1e-3f)
    }

    @Test
    fun trackerConvergesToTheNewLevel() {
        val tracker = AutoBrightnessTracker()
        tracker.onSample(999f)
        var last = 0f
        repeat(60) { tracker.onSample(0f)?.let { last = it } }
        assertEquals(0.05f, last, 0.03f)
    }

    @Test
    fun windowPlanOn() {
        assertEquals(WindowPlan(-1f, true, false), windowPlan(ScreenState.On, false, Brightness.System, null, null))
        assertEquals(WindowPlan(0.4f, true, false), windowPlan(ScreenState.On, false, Brightness.Manual(0.4f), null, null))
        assertEquals(WindowPlan(0.01f, true, false), windowPlan(ScreenState.On, false, Brightness.Manual(0f), null, null))
        assertEquals(WindowPlan(-1f, true, false), windowPlan(ScreenState.On, false, Brightness.Auto, null, null))
        assertEquals(WindowPlan(0.3f, true, false), windowPlan(ScreenState.On, false, Brightness.Auto, null, 0.3f))
        assertEquals(WindowPlan(0.7f, true, false), windowPlan(ScreenState.On, false, Brightness.Manual(0.4f), 0.7f, null))
    }

    @Test
    fun windowPlanInactiveOverridesBrightness() {
        for (setting in listOf(Brightness.System, Brightness.Manual(0.9f), Brightness.Auto)) {
            assertEquals(WindowPlan(0.05f, true, false), windowPlan(ScreenState.Dimmed(0.05f), false, setting, 0.8f, 0.6f))
            assertEquals(WindowPlan(0.01f, true, true), windowPlan(ScreenState.Off, false, setting, 0.8f, 0.6f))
            assertEquals(WindowPlan(0.01f, false, true), windowPlan(ScreenState.Off, true, setting, 0.8f, 0.6f))
        }
    }

    @Test
    fun windowPlanOutsideFrameModeLetsTheScreenTimeOut() {
        assertEquals(WindowPlan(0.01f, false, true), windowPlan(ScreenState.Off, false, Brightness.System, null, null, keepOnWhileInactive = false))
        assertEquals(WindowPlan(0.05f, false, false), windowPlan(ScreenState.Dimmed(0.05f), false, Brightness.System, null, null, keepOnWhileInactive = false))
        // Active: the slideshow always keeps the screen on.
        assertEquals(WindowPlan(-1f, true, false), windowPlan(ScreenState.On, false, Brightness.System, null, null, keepOnWhileInactive = false))
    }
}
