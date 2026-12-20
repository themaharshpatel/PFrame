package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeRootShell
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.schedule.DeviceScreen
import dev.maharshpatel.pframe.schedule.RootScreenController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Frame mode (On, Off, Auto) × root (Granted, Denied, Missing, Unknown with each saved last
 * status) against every kiosk behaviour: watchdog heartbeat, boot launch, crash restart,
 * Home enable and root screen off (phones and tablets, 2026-12-20).
 */
class KioskGatingTest {

    private data class Case(val mode: FrameMode, val root: RootStatus, val last: RootStatus) {
        /** The expected frame mode, written out independently of [FrameModeRule]. */
        val expected: Boolean = when (mode) {
            FrameMode.On -> true
            FrameMode.Off -> false
            FrameMode.Auto -> root == RootStatus.Granted || (root == RootStatus.Unknown && last == RootStatus.Granted)
        }

        /** Root status after a probe in this process. */
        val probed: RootStatus = if (root != RootStatus.Unknown) root else last.takeIf { it != RootStatus.Unknown } ?: RootStatus.Missing

        override fun toString() = "$mode root=$root last=$last"
    }

    private val cases = FrameMode.entries.flatMap { mode ->
        RootStatus.entries.flatMap { root ->
            listOf(RootStatus.Unknown, RootStatus.Granted, RootStatus.Denied).map { last -> Case(mode, root, last) }
        }
    }

    private class FakeAlarms : LaunchAlarms {
        val events = mutableListOf<String>()
        override fun set(reason: LaunchReason, delayMs: Long) {
            events += "set $reason"
        }
        override fun cancel(reason: LaunchReason) {
            events += "cancel $reason"
        }
    }

    private class MemoryStore : RestartStore {
        override var restartTimes: List<Long> = emptyList()
        override var tripped: Boolean = false
    }

    private class FakePlatform : HomePlatform {
        var aliasEnabled = false
        override fun currentHome(): String? = "com.android.launcher3/.Launcher"
        override fun setHomeAliasEnabled(enabled: Boolean) {
            aliasEnabled = enabled
        }
        override fun openActivity(action: String) = true
        override fun labelOf(component: String) = "Launcher"
    }

    private class FakeDevice : DeviceScreen {
        var fronts = 0
        override fun isInteractive() = true
        override fun bringAppToFront() {
            fronts++
        }
    }

    private fun settings(mode: FrameMode) = Settings().let {
        it.copy(
            system = it.system.copy(frameMode = mode, startOnBoot = true, restartAfterCrash = true, bootDelaySec = 5),
            schedule = it.schedule.copy(inactiveMode = InactiveMode.ScreenOff),
        )
    }

    @Test
    fun frameModeRuleTable() {
        for (c in cases) assertEquals("$c", c.expected, FrameModeRule.isActive(c.mode, c.root, c.last))
    }

    @Test
    fun watchdogHeartbeatCrashRestartAndHomeKey() = runTest {
        for (c in cases) {
            val alarms = FakeAlarms()
            val gate = FrameModeGate({ c.root }, { c.last }, {})
            val repo = FakeSettingsRepository(settings(c.mode))
            val watchdog = AndroidAppWatchdog(backgroundScope, repo, alarms, CrashLoopGuard(MemoryStore()), FakeAppClock(), frameMode = gate)

            watchdog.setInForeground(true)
            runCurrent()
            assertEquals("heartbeat $c", c.expected, "set Heartbeat" in alarms.events)
            assertEquals("crash restart $c", c.expected, watchdog.onCrash())

            alarms.events.clear()
            watchdog.onUserLeaveHint()
            assertEquals("Home key $c", if (c.expected) listOf("cancel Heartbeat") else emptyList<String>(), alarms.events)
            watchdog.setInForeground(false)
        }
    }

    @Test
    fun launchAlarmsAreIgnoredOutsideFrameMode() = runTest {
        for (c in cases) {
            val gate = FrameModeGate({ c.root }, { c.last }, {})
            val watchdog = AndroidAppWatchdog(
                backgroundScope,
                FakeSettingsRepository(settings(c.mode)),
                FakeAlarms(),
                CrashLoopGuard(MemoryStore()),
                FakeAppClock(),
                frameMode = gate,
            )
            assertEquals("boot $c", c.expected, watchdog.shouldLaunch(LaunchReason.Boot))
            assertEquals("restart $c", c.expected, watchdog.shouldLaunch(LaunchReason.Heartbeat))
        }
    }

    @Test
    fun bootLaunch() {
        for (c in cases) {
            var homeAsked = false
            val action = bootAction(settings(c.mode), c.root, c.last) {
                homeAsked = true
                false
            }
            assertEquals("$c", if (c.expected) BootAction.StartAfter(5) else BootAction.None, action)
            assertEquals("Home is only asked in frame mode: $c", c.expected, homeAsked)
        }
    }

    @Test
    fun bootWithFrameModeOffNeverStarts() {
        for (delay in listOf(0, 5, 60)) {
            val s = settings(FrameMode.Off).let { it.copy(system = it.system.copy(bootDelaySec = delay)) }
            assertEquals(BootAction.None, bootAction(s, RootStatus.Granted, RootStatus.Granted) { error("not asked") })
            assertEquals(BootAction.None, bootAction(startOnBoot = true, isHome = false, delaySec = delay, frameMode = false))
        }
    }

    @Test
    fun receiverProbesRootOnlyWhenAutoHasNothingToGoOn() = runTest {
        var root = RootStatus.Unknown
        var probes = 0
        val gate = FrameModeGate({ root }, { RootStatus.Unknown }, {
            probes++
            root = RootStatus.Granted
        })
        assertFalse(gate.isActive(settings(FrameMode.Auto)))
        assertTrue(gate.isActiveProbing(settings(FrameMode.Auto)))
        assertEquals(1, probes)
        assertTrue(gate.isActiveProbing(settings(FrameMode.Auto)))
        assertEquals(1, probes)

        val saved = FrameModeGate({ RootStatus.Unknown }, { RootStatus.Granted }, { probes++ })
        assertTrue(saved.isActiveProbing(settings(FrameMode.Auto)))
        assertFalse(saved.isActiveProbing(settings(FrameMode.Off)))
        assertEquals(1, probes)
    }

    @Test
    fun homeEnable() = runTest {
        for (c in cases) {
            val platform = FakePlatform()
            val shell = FakeRootShell(statusAfterProbe = c.probed)
            val role = AndroidHomeRole(platform, shell, FakeSettingsRepository(settings(c.mode)), backgroundScope, MutableStateFlow(c.expected))
            val result = role.enable()
            if (c.expected) {
                assertTrue("alias enabled $c", platform.aliasEnabled)
            } else {
                assertTrue("refused $c", result is Outcome.Err)
                assertFalse("alias untouched $c", platform.aliasEnabled)
                assertTrue("no root command $c", shell.commands.isEmpty())
            }
        }
    }

    @Test
    fun homeStaysWhenFrameModeTurnsOff() = runTest {
        val platform = object : HomePlatform by FakePlatform() {
            override fun currentHome() = RootCommands.HOME_COMPONENT
        }
        val frameMode = MutableStateFlow(true)
        val settings = FakeSettingsRepository()
        val role = AndroidHomeRole(platform, FakeRootShell(), settings, backgroundScope, frameMode)
        role.watchFrameMode(backgroundScope)
        runCurrent()
        frameMode.value = false
        runCurrent()
        assertTrue(role.isHome())
        assertEquals(0, settings.updateCount)
    }

    @Test
    fun rootScreenOff() = runTest {
        for (c in cases) {
            val shell = FakeRootShell(statusAfterProbe = c.probed)
            shell.rootStatus.value = c.root
            val device = FakeDevice()
            val controller = RootScreenController(
                rootShell = shell,
                settings = MutableStateFlow(settings(c.mode)),
                device = device,
                flagSettleMs = 0,
                frameModeActive = MutableStateFlow(c.expected),
            )
            controller.sleep()
            val rootOff = c.expected && c.probed == RootStatus.Granted
            assertEquals("Sleep $c", rootOff, RootCommand.Sleep in shell.commands)
            assertEquals("keep on while inactive $c", rootOff, controller.keepOnWhileInactive.value)
            controller.wake()
            assertEquals("Wake and front $c", rootOff, device.fronts == 1)
            if (!c.expected) assertTrue("no root outside frame mode $c", shell.commands.isEmpty())
        }
    }
}
