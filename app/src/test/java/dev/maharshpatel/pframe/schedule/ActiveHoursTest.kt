package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.model.ActiveWindow
import dev.maharshpatel.pframe.core.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ActiveHoursTest {

    private val london = ZoneId.of("Europe/London")

    /** 2026-12-21 is a Monday. */
    private val monday = LocalDate.of(2026, 12, 21)

    private fun t(day: LocalDate, hhmm: String): ZonedDateTime = ZonedDateTime.of(day, LocalTime.parse(hhmm), london)

    private fun w(start: String, end: String) = ActiveWindow(LocalTime.parse(start), LocalTime.parse(end))

    private fun everyDay(window: ActiveWindow?) = Settings.Schedule(
        enabled = true,
        days = DayOfWeek.entries.associateWith { window },
    )

    private fun week(vararg days: Pair<DayOfWeek, ActiveWindow?>) =
        Settings.Schedule(enabled = true, days = DayOfWeek.entries.associateWith { null as ActiveWindow? } + days)

    /** One row: at [time] the schedule is [active] and the next change is [next]. */
    private fun check(schedule: Settings.Schedule, time: ZonedDateTime, active: Boolean, next: ZonedDateTime?) {
        assertEquals("isActive at $time", active, ActiveHours.isActive(schedule, time))
        assertEquals("nextChange at $time", next?.toInstant(), ActiveHours.nextChange(schedule, time)?.toInstant())
    }

    @Test
    fun mondayIsMonday() {
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
    }

    @Test
    fun normalWindow() {
        val s = everyDay(w("07:00", "22:00"))
        check(s, t(monday, "06:00"), false, t(monday, "07:00"))
        check(s, t(monday, "06:59"), false, t(monday, "07:00"))
        check(s, t(monday, "07:00"), true, t(monday, "22:00"))
        check(s, t(monday, "12:00"), true, t(monday, "22:00"))
        check(s, t(monday, "21:59"), true, t(monday, "22:00"))
        check(s, t(monday, "22:00"), false, t(monday.plusDays(1), "07:00"))
        check(s, t(monday, "23:30"), false, t(monday.plusDays(1), "07:00"))
    }

    @Test
    fun overnightWindow() {
        val s = everyDay(w("22:00", "06:00"))
        check(s, t(monday, "12:00"), false, t(monday, "22:00"))
        check(s, t(monday, "22:00"), true, t(monday.plusDays(1), "06:00"))
        check(s, t(monday, "23:00"), true, t(monday.plusDays(1), "06:00"))
        check(s, t(monday, "03:00"), true, t(monday, "06:00"))
        check(s, t(monday, "05:59"), true, t(monday, "06:00"))
        check(s, t(monday, "06:00"), false, t(monday, "22:00"))
    }

    @Test
    fun overnightWindowRunsIntoAnEmptyDay() {
        val s = week(DayOfWeek.MONDAY to w("22:00", "06:00"))
        val tuesday = monday.plusDays(1)
        check(s, t(monday, "21:00"), false, t(monday, "22:00"))
        check(s, t(tuesday, "03:00"), true, t(tuesday, "06:00"))
        check(s, t(tuesday, "07:00"), false, t(monday.plusWeeks(1), "22:00"))
    }

    @Test
    fun emptyDayIsInactiveAllDay() {
        val s = everyDay(w("07:00", "22:00")).let { it.copy(days = it.days + (DayOfWeek.WEDNESDAY to null)) }
        val tuesday = monday.plusDays(1)
        val wednesday = monday.plusDays(2)
        check(s, t(tuesday, "22:00"), false, t(wednesday.plusDays(1), "07:00"))
        check(s, t(wednesday, "00:00"), false, t(wednesday.plusDays(1), "07:00"))
        check(s, t(wednesday, "12:00"), false, t(wednesday.plusDays(1), "07:00"))
    }

    @Test
    fun missingDayKeyIsLikeAnEmptyDay() {
        val s = Settings.Schedule(enabled = true, days = mapOf(DayOfWeek.MONDAY to w("07:00", "22:00")))
        check(s, t(monday.plusDays(1), "12:00"), false, t(monday.plusWeeks(1), "07:00"))
    }

    @Test
    fun everyDayEmptyNeverChanges() {
        check(everyDay(null), t(monday, "12:00"), false, null)
    }

    @Test
    fun disabledIsAlwaysActive() {
        val s = everyDay(null).copy(enabled = false)
        check(s, t(monday, "03:00"), true, null)
        check(Settings.Schedule(), t(monday, "23:00"), true, null)
    }

    @Test
    fun touchingWindowsAreOneSpan() {
        val s = week(DayOfWeek.MONDAY to w("07:00", "00:00"), DayOfWeek.TUESDAY to w("00:00", "22:00"))
        check(s, t(monday, "23:00"), true, t(monday.plusDays(1), "22:00"))
    }

    @Test
    fun startEqualsEndIsAroundTheClock() {
        check(everyDay(w("00:00", "00:00")), t(monday, "12:00"), true, null)
        val oneDay = week(DayOfWeek.MONDAY to w("08:00", "08:00"))
        check(oneDay, t(monday, "07:00"), false, t(monday, "08:00"))
        check(oneDay, t(monday.plusDays(1), "07:59"), true, t(monday.plusDays(1), "08:00"))
    }

    @Test
    fun springForwardInLondon() {
        // Last Sunday of March 2026: 01:00 GMT jumps to 02:00 BST.
        val dstDay = LocalDate.of(2026, 3, 29)
        assertEquals(DayOfWeek.SUNDAY, dstDay.dayOfWeek)
        val saturday = dstDay.minusDays(1)

        val day = everyDay(w("07:00", "22:00"))
        val at = t(saturday, "22:00")
        val next = ActiveHours.nextChange(day, at)!!
        assertEquals(ZonedDateTime.of(dstDay, LocalTime.of(7, 0), london).toInstant(), next.toInstant())
        assertEquals(Duration.ofHours(8), Duration.between(at, next)) // 9 wall-clock hours, one skipped

        val night = everyDay(w("22:00", "06:00"))
        assertTrue(ActiveHours.isActive(night, t(dstDay, "03:00")))
        assertEquals(Duration.ofHours(7), Duration.between(at, ActiveHours.nextChange(night, at)!!))

        // A start inside the gap (01:30 does not exist) moves forward by the gap: 02:30 BST.
        val inGap = everyDay(w("01:30", "05:00"))
        val beforeGap = t(dstDay, "00:30")
        assertFalse(ActiveHours.isActive(inGap, beforeGap))
        assertEquals(ZonedDateTime.of(dstDay, LocalTime.of(2, 30), london).toInstant(), ActiveHours.nextChange(inGap, beforeGap)!!.toInstant())
        assertTrue(ActiveHours.isActive(inGap, t(dstDay, "03:00")))
    }

    @Test
    fun fallBackInLondon() {
        // Last Sunday of October 2026: 02:00 BST goes back to 01:00 GMT.
        val dstDay = LocalDate.of(2026, 10, 25)
        assertEquals(DayOfWeek.SUNDAY, dstDay.dayOfWeek)
        val night = everyDay(w("22:00", "06:00"))
        val at = t(dstDay.minusDays(1), "22:00")
        assertEquals(Duration.ofHours(9), Duration.between(at, ActiveHours.nextChange(night, at)!!))
    }

    @Test
    fun changeIsFoundAcrossAWeekGap() {
        val s = week(DayOfWeek.MONDAY to w("07:00", "22:00"))
        check(s, t(monday, "22:30"), false, t(monday.plusWeeks(1), "07:00"))
    }
}
