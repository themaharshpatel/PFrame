package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.model.Settings
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Active hours as pure functions of [Settings.Schedule] and a time (F12 section 1, SCH-1).
 *
 * Rules:
 * - `enabled = false`: always active, no change ever.
 * - A day's window starts on that day at `start`. If `end` is after `start` it ends the same
 *   day; otherwise (`end <= start`, for example 22:00 to 06:00) it ends at `end` on the next
 *   day. `start == end` is therefore a 24-hour window.
 * - A day with no window (`null` or missing) starts no window; the previous day's overnight
 *   window still runs into it until its end.
 * - Windows that touch or overlap are one active span, so there is no change at the seam
 *   (Mon 07:00–00:00 and Tue 00:00–22:00 are active from Mon 07:00 to Tue 22:00).
 * - Times are local wall-clock times in the zone of `now`; on a daylight-saving gap a start or
 *   end inside the gap moves forward by the gap length, on an overlap the earlier offset is
 *   used (`ZonedDateTime.of` rules).
 *
 * F09 may call [nextChange] to show "screen turns off at …".
 */
object ActiveHours {

    /** Changes further away than this are treated as "never" (a week plus a day of margin). */
    private const val HORIZON_DAYS = 8L

    /** True if [now] is inside active hours of [schedule] (always true when disabled). */
    fun isActive(schedule: Settings.Schedule, now: ZonedDateTime): Boolean {
        if (!schedule.enabled) return true
        val today = now.toLocalDate()
        return windows(schedule, today.minusDays(1), today, now.zone).any { it.contains(now) }
    }

    /**
     * The next time after [now] at which [isActive] changes, or null if it never changes
     * (schedule disabled, every day empty, or active around the clock).
     */
    fun nextChange(schedule: Settings.Schedule, now: ZonedDateTime): ZonedDateTime? {
        if (!schedule.enabled) return null
        val today = now.toLocalDate()
        val limit = now.plusDays(HORIZON_DAYS)
        val spans = merge(windows(schedule, today.minusDays(1), today.plusDays(HORIZON_DAYS + 1), now.zone))
        for (span in spans) {
            if (!span.end.isAfter(now)) continue
            val change = if (span.start.isAfter(now)) span.start else span.end
            return change.takeIf { !it.isAfter(limit) }
        }
        return null
    }

    /** One active span `[start, end)`. */
    private data class Span(val start: ZonedDateTime, val end: ZonedDateTime) {
        fun contains(t: ZonedDateTime) = !t.isBefore(start) && t.isBefore(end)
    }

    /** The windows starting on each day from [first] to [last], in start order. */
    private fun windows(schedule: Settings.Schedule, first: LocalDate, last: LocalDate, zone: ZoneId): List<Span> {
        val out = mutableListOf<Span>()
        var day = first
        while (!day.isAfter(last)) {
            schedule.days[day.dayOfWeek]?.let { w ->
                val start = ZonedDateTime.of(day, w.start, zone)
                val endDay = if (w.end.isAfter(w.start)) day else day.plusDays(1)
                val end = ZonedDateTime.of(endDay, w.end, zone)
                if (end.isAfter(start)) out += Span(start, end)
            }
            day = day.plusDays(1)
        }
        return out
    }

    /** Joins spans that touch or overlap; input in start order. */
    private fun merge(spans: List<Span>): List<Span> {
        val out = mutableListOf<Span>()
        for (span in spans) {
            val last = out.lastOrNull()
            if (last != null && !span.start.isAfter(last.end)) {
                if (span.end.isAfter(last.end)) out[out.lastIndex] = last.copy(end = span.end)
            } else {
                out += span
            }
        }
        return out
    }
}
