package dev.maharshpatel.pframe.core.model

import kotlinx.coroutines.flow.Flow
import java.time.ZonedDateTime

/**
 * The only source of time in PFrame (F00 section 8), so tests can fake it.
 * The real one is `app.SystemAppClock`; the fake is `core.contracts.fakes.FakeAppClock`.
 */
interface AppClock {

    /** Current time in the device's time zone. */
    fun now(): ZonedDateTime

    /** Emits the current time at once, then at the start of each minute. */
    val ticks: Flow<ZonedDateTime>
}
