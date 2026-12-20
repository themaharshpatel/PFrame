package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.ActiveWindow
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveHoursScheduleServiceTest {

    private class RecordingScreen : ScreenController {
        val calls = mutableListOf<String>()
        val screenState = MutableStateFlow<ScreenState>(ScreenState.On)
        override val state: StateFlow<ScreenState> = screenState
        override suspend fun sleep() {
            calls += "sleep"
            screenState.value = ScreenState.Off
        }
        override suspend fun wake() {
            calls += "wake"
            screenState.value = ScreenState.On
        }
        override fun setWindowBrightness(level: Float?) = Unit
    }

    private class FakeAlarm : ScheduleAlarm {
        var time: ZonedDateTime? = null
        var cancels = 0
        override fun setAt(time: ZonedDateTime) {
            this.time = time
        }
        override fun cancel() {
            this.time = null
            cancels++
        }
    }

    private val zone = ZoneId.of("Europe/London")
    private val monday = LocalDate.of(2026, 12, 21)
    private fun t(day: LocalDate, hhmm: String) = ZonedDateTime.of(day, LocalTime.parse(hhmm), zone)

    private val sevenToTen = Settings.Schedule(
        enabled = true,
        days = DayOfWeek.entries.associateWith { ActiveWindow(LocalTime.of(7, 0), LocalTime.of(22, 0)) },
    )

    private val clock = FakeAppClock(t(monday, "12:00"))
    private val screen = RecordingScreen()
    private val alarm = FakeAlarm()
    private val screenOn = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val repo = FakeSettingsRepository(Settings(schedule = sevenToTen))

    private fun TestScope.service() =
        ActiveHoursScheduleService(backgroundScope, repo, screen, clock, alarm, screenOn)

    @Test
    fun disabledScheduleIsActiveWithoutAlarm() = runTest(UnconfinedTestDispatcher()) {
        repo.update { it.copy(schedule = it.schedule.copy(enabled = false)) }
        clock.set(t(monday, "23:00"))
        val s = service()
        assertTrue(s.active.value)
        assertEquals(null, alarm.time)
        assertEquals(1, alarm.cancels)
        assertEquals(emptyList<String>(), screen.calls)
    }

    @Test
    fun startingActiveDoesNothingButSetsTheAlarm() = runTest(UnconfinedTestDispatcher()) {
        val s = service()
        assertTrue(s.active.value)
        assertEquals(t(monday, "22:00"), alarm.time)
        assertEquals(emptyList<String>(), screen.calls)
    }

    @Test
    fun startingInactiveSleeps() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "23:00"))
        val s = service()
        assertFalse(s.active.value)
        assertEquals(listOf("sleep"), screen.calls)
        assertEquals(t(monday.plusDays(1), "07:00"), alarm.time)
    }

    @Test
    fun followsWindowEdges() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "21:59"))
        val s = service()
        clock.set(t(monday, "22:00"))
        assertFalse(s.active.value)
        assertEquals(listOf("sleep"), screen.calls)
        clock.set(t(monday.plusDays(1), "07:00"))
        assertTrue(s.active.value)
        assertEquals(listOf("sleep", "wake"), screen.calls)
        // The alarm always wakes (for a fresh process); RootScreenController makes a second
        // wake a no-op while the screen is on.
        s.onAlarm()
        assertEquals(listOf("sleep", "wake", "wake"), screen.calls)
        assertEquals(t(monday.plusDays(1), "22:00"), alarm.time)
    }

    @Test
    fun wakeForMinutesReturnsToInactiveAfterFiveMinutes() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "23:00"))
        val s = service()
        s.wakeForMinutes(5)
        assertTrue(s.active.value)
        assertEquals(listOf("sleep", "wake"), screen.calls)
        assertEquals(t(monday, "23:05"), alarm.time)

        clock.advanceBy(Duration.ofMinutes(4))
        assertTrue(s.active.value)

        clock.advanceBy(Duration.ofMinutes(1))
        assertFalse(s.active.value)
        assertEquals(listOf("sleep", "wake", "sleep"), screen.calls)
        assertEquals(t(monday.plusDays(1), "07:00"), alarm.time)
    }

    @Test
    fun wakeForMinutesWhileActiveChangesNothing() = runTest(UnconfinedTestDispatcher()) {
        val s = service()
        s.wakeForMinutes(5)
        clock.advanceBy(Duration.ofMinutes(10))
        assertTrue(s.active.value)
        assertEquals(emptyList<String>(), screen.calls)
        assertEquals(t(monday, "22:00"), alarm.time)
    }

    @Test
    fun alarmInAFreshProcessAtWindowStartWakes() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "07:00"))
        val s = service()
        assertEquals(emptyList<String>(), screen.calls)
        s.onAlarm()
        assertEquals(listOf("wake"), screen.calls)
    }

    @Test
    fun powerButtonDuringInactiveHoursWakesForFiveMinutes() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "23:00"))
        val s = service()
        screenOn.emit(Unit)
        assertTrue(s.active.value)
        assertEquals(t(monday, "23:05"), alarm.time)
        clock.set(t(monday, "23:05"))
        assertFalse(s.active.value)
        assertEquals(listOf("sleep", "wake", "sleep"), screen.calls)
    }

    @Test
    fun screenOnWhileActiveIsIgnored() = runTest(UnconfinedTestDispatcher()) {
        val s = service()
        screenOn.emit(Unit)
        assertEquals(t(monday, "22:00"), alarm.time)
        assertTrue(s.active.value)
        assertEquals(emptyList<String>(), screen.calls)
    }

    @Test
    fun settingsChangesApplyAtOnce() = runTest(UnconfinedTestDispatcher()) {
        clock.set(t(monday, "23:00"))
        repo.update { it.copy(schedule = it.schedule.copy(enabled = false)) }
        val s = service()
        assertTrue(s.active.value)

        repo.update { it.copy(schedule = it.schedule.copy(enabled = true)) }
        assertFalse(s.active.value)
        assertEquals(listOf("sleep"), screen.calls)

        // Mode or dim level change while inactive: apply again.
        repo.update { it.copy(schedule = it.schedule.copy(inactiveMode = InactiveMode.Dimmed)) }
        repo.update { it.copy(schedule = it.schedule.copy(dimLevel = 0.2f)) }
        assertEquals(listOf("sleep", "sleep", "sleep"), screen.calls)

        repo.update { it.copy(schedule = it.schedule.copy(enabled = false)) }
        assertTrue(s.active.value)
        assertEquals(listOf("sleep", "sleep", "sleep", "wake"), screen.calls)
        assertEquals(null, alarm.time)
    }
}
