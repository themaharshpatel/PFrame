package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class WatchdogTest {

    private class FakeAlarms : LaunchAlarms {
        val events = mutableListOf<String>()
        override fun set(reason: LaunchReason, delayMs: Long) {
            events += "set $reason $delayMs"
        }
        override fun cancel(reason: LaunchReason) {
            events += "cancel $reason"
        }
    }

    private class MemoryStore : RestartStore {
        override var restartTimes: List<Long> = emptyList()
        override var tripped: Boolean = false
    }

    private val clock = FakeAppClock()
    private val alarms = FakeAlarms()
    private val store = MemoryStore()

    private fun settings(restart: Boolean = true, boot: Boolean = true, home: Boolean = false) =
        FakeSettingsRepository(
            Settings().let { it.copy(system = it.system.copy(restartAfterCrash = restart, startOnBoot = boot, useAsHome = home)) },
        )

    private fun TestScope.watchdog(repo: FakeSettingsRepository = settings()) =
        AndroidAppWatchdog(backgroundScope, repo, alarms, CrashLoopGuard(store), clock)

    @Test
    fun `heartbeat sets the alarm 30 s ahead every 20 s while in front`() = runTest {
        val w = watchdog()
        w.setInForeground(true)
        runCurrent()
        assertEquals(listOf("set Heartbeat 30000"), alarms.events)
        advanceTimeBy(20_001)
        assertEquals(2, alarms.events.count { it == "set Heartbeat 30000" })
        advanceTimeBy(40_000)
        assertEquals(4, alarms.events.count { it == "set Heartbeat 30000" })
    }

    @Test
    fun `heartbeat stops renewing in the background without cancelling the alarm`() = runTest {
        val w = watchdog()
        w.setInForeground(true)
        runCurrent()
        w.setInForeground(false)
        advanceTimeBy(60_000)
        assertEquals(listOf("set Heartbeat 30000"), alarms.events)
    }

    @Test
    fun `exit on purpose cancels the alarm and blocks restarts`() = runTest {
        val w = watchdog()
        w.setInForeground(true)
        runCurrent()
        w.exitOnPurpose()
        w.setInForeground(false)
        advanceTimeBy(60_000)
        assertEquals(listOf("set Heartbeat 30000", "cancel Heartbeat"), alarms.events)
        assertFalse(w.onCrash())
    }

    @Test
    fun `Home key when not Home is leaving on purpose`() = runTest {
        val w = watchdog(settings(home = false))
        w.setInForeground(true)
        runCurrent()
        w.onUserLeaveHint()
        assertEquals("cancel Heartbeat", alarms.events.last())
        assertFalse(w.restartEnabled())
    }

    @Test
    fun `Home key when PFrame is Home is not leaving`() = runTest {
        val w = watchdog(settings(home = true))
        w.setInForeground(true)
        runCurrent()
        w.onUserLeaveHint()
        assertFalse(alarms.events.contains("cancel Heartbeat"))
        assertTrue(w.restartEnabled())
    }

    @Test
    fun `showing the app again clears the on-purpose flag`() = runTest {
        val w = watchdog()
        w.exitOnPurpose()
        assertFalse(w.restartEnabled())
        w.setInForeground(true)
        assertTrue(w.restartEnabled())
    }

    @Test
    fun `no heartbeat or crash restart when settings are off`() = runTest {
        val w = watchdog(settings(restart = false))
        w.setInForeground(true)
        runCurrent()
        assertEquals(listOf("cancel Heartbeat"), alarms.events)
        assertFalse(w.onCrash())

        val w2 = watchdog(settings(boot = false))
        assertFalse(w2.onCrash())
    }

    @Test
    fun `crash sets the restart alarm 5 s ahead`() = runTest {
        val w = watchdog()
        assertTrue(w.onCrash())
        assertEquals("set Crash 5000", alarms.events.last())
    }

    @Test
    fun `heartbeat alarm in a live process is ignored, in a fresh one it restarts`() = runTest {
        val live = watchdog()
        live.setInForeground(true)
        assertFalse(live.shouldLaunch(LaunchReason.Heartbeat))

        val fresh = watchdog()
        assertTrue(fresh.shouldLaunch(LaunchReason.Heartbeat))
        assertEquals(1, store.restartTimes.size)
    }

    @Test
    fun `boot and wake always launch`() = runTest {
        val w = watchdog(settings(restart = false, boot = false))
        assertTrue(w.shouldLaunch(LaunchReason.Boot))
        assertTrue(w.shouldLaunch(LaunchReason.Wake))
    }

    @Test
    fun `crash loop guard stops after 3 restarts within 5 minutes`() = runTest {
        repeat(3) {
            assertTrue(watchdog().shouldLaunch(LaunchReason.Crash))
            clock.advanceBy(Duration.ofSeconds(30))
        }
        val fourth = watchdog()
        assertFalse(fourth.onCrash())
        assertFalse(fourth.shouldLaunch(LaunchReason.Crash))
        assertTrue(store.tripped)

        // Still stopped later, until boot or an app start by the owner.
        clock.advanceBy(Duration.ofMinutes(10))
        assertFalse(watchdog().shouldLaunch(LaunchReason.Heartbeat))
        watchdog().onBoot()
        assertTrue(watchdog().shouldLaunch(LaunchReason.Crash))
    }

    @Test
    fun `restarts spread over more than 5 minutes are allowed`() = runTest {
        repeat(6) {
            assertTrue(watchdog().shouldLaunch(LaunchReason.Crash))
            clock.advanceBy(Duration.ofMinutes(3))
        }
    }

    @Test
    fun `owner opening the app resets the guard but a restarted process does not`() = runTest {
        repeat(3) { watchdog().shouldLaunch(LaunchReason.Crash) }
        val restarted = watchdog()
        restarted.shouldLaunch(LaunchReason.Boot) // not a restart
        restarted.setInForeground(true)
        assertTrue(store.restartTimes.isEmpty())

        repeat(2) { watchdog().shouldLaunch(LaunchReason.Crash) }
        val third = watchdog()
        assertTrue(third.shouldLaunch(LaunchReason.Crash))
        third.setInForeground(true)
        assertEquals(3, store.restartTimes.size)
    }

    @Test
    fun `crash handler logs, schedules and calls the previous handler`() = runTest {
        val w = watchdog()
        var previousCalled = false
        val handler = RestartingCrashHandler({ _, _ -> previousCalled = true }, w)
        handler.uncaughtException(Thread.currentThread(), IllegalStateException("test"))
        assertTrue(previousCalled)
        assertEquals("set Crash 5000", alarms.events.last())
    }
}
