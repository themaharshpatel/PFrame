package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.contracts.fakes.FakeRootShell
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** F12 section 2 transition table with a fake root shell. */
class RootScreenControllerTest {

    private class FakeDevice : DeviceScreen {
        var interactive = true
        var fronts = 0
        override fun isInteractive() = interactive
        override fun bringAppToFront() {
            fronts++
        }
    }

    private class Rig(root: RootStatus, mode: InactiveMode, dimLevel: Float = 0.05f) {
        val settings = MutableStateFlow(Settings().let { it.copy(schedule = it.schedule.copy(inactiveMode = mode, dimLevel = dimLevel)) })
        val shell = FakeRootShell(statusAfterProbe = root)
        val device = FakeDevice()
        val controller = RootScreenController(shell, settings, device, flagSettleMs = 0)

        fun plan() = windowPlan(controller.state.value, controller.offByRoot.value, Brightness.Manual(0.8f), null, null)

        /** What Android does on `KEYCODE_SLEEP` / `KEYCODE_WAKEUP`. */
        fun followRoot() {
            if (shell.commands.lastOrNull() == RootCommand.Sleep) device.interactive = false
            if (shell.commands.lastOrNull() == RootCommand.Wake) device.interactive = true
        }
    }

    @Test
    fun screenOffWithRoot() = runTest {
        val r = Rig(RootStatus.Granted, InactiveMode.ScreenOff)
        r.controller.sleep()
        r.followRoot()
        assertEquals(listOf<RootCommand>(RootCommand.Sleep), r.shell.commands)
        assertEquals(ScreenState.Off, r.controller.state.value)
        assertEquals(WindowPlan(0.01f, keepScreenOn = false, blackLayer = true), r.plan())

        r.controller.wake()
        assertEquals(listOf(RootCommand.Sleep, RootCommand.Wake), r.shell.commands)
        assertEquals(1, r.device.fronts)
        assertEquals(ScreenState.On, r.controller.state.value)
        assertFalse(r.controller.offByRoot.value)
        assertEquals(WindowPlan(0.8f, keepScreenOn = true, blackLayer = false), r.plan())
    }

    @Test
    fun screenOffWithoutRootShowsTheBlackLayer() = runTest {
        for (status in listOf(RootStatus.Missing, RootStatus.Denied)) {
            val r = Rig(status, InactiveMode.ScreenOff)
            r.controller.sleep()
            assertEquals(emptyList<RootCommand>(), r.shell.commands)
            assertEquals(ScreenState.Off, r.controller.state.value)
            assertEquals(WindowPlan(0.01f, keepScreenOn = true, blackLayer = true), r.plan())

            r.controller.wake()
            assertEquals(emptyList<RootCommand>(), r.shell.commands)
            assertEquals(0, r.device.fronts)
            assertEquals(ScreenState.On, r.controller.state.value)
            assertEquals(WindowPlan(0.8f, keepScreenOn = true, blackLayer = false), r.plan())
        }
    }

    @Test
    fun dimmedWithAndWithoutRoot() = runTest {
        for (status in listOf(RootStatus.Granted, RootStatus.Missing)) {
            val r = Rig(status, InactiveMode.Dimmed, dimLevel = 0.1f)
            r.controller.sleep()
            assertEquals(emptyList<RootCommand>(), r.shell.commands)
            assertEquals(ScreenState.Dimmed(0.1f), r.controller.state.value)
            assertEquals(WindowPlan(0.1f, keepScreenOn = true, blackLayer = false), r.plan())

            r.controller.wake()
            assertEquals(emptyList<RootCommand>(), r.shell.commands)
            assertEquals(0, r.device.fronts)
            assertEquals(WindowPlan(0.8f, keepScreenOn = true, blackLayer = false), r.plan())
        }
    }

    @Test
    fun powerButtonWakeThenScheduleWakeDoesNotSendWakeAgain() = runTest {
        val r = Rig(RootStatus.Granted, InactiveMode.ScreenOff)
        r.controller.sleep()
        r.followRoot()
        r.device.interactive = true // owner pressed the power button
        r.controller.wake()
        assertEquals(listOf<RootCommand>(RootCommand.Sleep), r.shell.commands)
        assertEquals(1, r.device.fronts)
    }

    @Test
    fun wakeTurnsAnOffScreenOnEvenInAFreshProcess() = runTest {
        val r = Rig(RootStatus.Granted, InactiveMode.ScreenOff)
        r.device.interactive = false
        r.controller.wake()
        assertEquals(listOf<RootCommand>(RootCommand.Wake), r.shell.commands)
        assertEquals(1, r.device.fronts)
    }

    @Test
    fun wakeWhileOnAndInteractiveDoesNothing() = runTest {
        val r = Rig(RootStatus.Granted, InactiveMode.ScreenOff)
        r.controller.wake()
        assertEquals(emptyList<RootCommand>(), r.shell.commands)
        assertEquals(0, r.device.fronts)
    }

    @Test
    fun switchingFromScreenOffToDimmedWhileInactiveTurnsTheScreenOn() = runTest {
        val r = Rig(RootStatus.Granted, InactiveMode.ScreenOff)
        r.controller.sleep()
        r.followRoot()
        r.settings.value = r.settings.value.copy(schedule = r.settings.value.schedule.copy(inactiveMode = InactiveMode.Dimmed))
        r.controller.sleep()
        assertEquals(listOf(RootCommand.Sleep, RootCommand.Wake), r.shell.commands)
        assertEquals(ScreenState.Dimmed(0.05f), r.controller.state.value)
        assertEquals(1, r.device.fronts)
    }

    @Test
    fun setWindowBrightnessClampsAndClears() {
        val r = Rig(RootStatus.Missing, InactiveMode.ScreenOff)
        r.controller.setWindowBrightness(3f)
        assertEquals(1f, r.controller.brightnessOverride.value)
        r.controller.setWindowBrightness(0.5f)
        assertEquals(0.5f, r.controller.brightnessOverride.value)
        r.controller.setWindowBrightness(null)
        assertNull(r.controller.brightnessOverride.value)
    }
}
