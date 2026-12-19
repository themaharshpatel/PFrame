package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * [AppClock] whose time only moves when told. [ticks] emits each new time set.
 *
 * @param start starting time.
 */
class FakeAppClock(
    start: ZonedDateTime = ZonedDateTime.of(2026, 12, 19, 9, 0, 0, 0, ZoneId.of("Europe/Lisbon")),
) : AppClock {

    private val time = MutableStateFlow(start)

    /** The fake current time. */
    override fun now(): ZonedDateTime = time.value

    /** Emits the current time and every change. */
    override val ticks: Flow<ZonedDateTime> = time.asStateFlow()

    /** Sets the time to [to]. */
    fun set(to: ZonedDateTime) {
        time.value = to
    }

    /** Moves the time forward by [duration]. */
    fun advanceBy(duration: Duration) {
        time.value = time.value.plus(duration)
    }
}
