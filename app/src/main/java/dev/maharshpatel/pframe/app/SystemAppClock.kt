package dev.maharshpatel.pframe.app

import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** The real [AppClock]: device time in the device's current time zone. */
class SystemAppClock : AppClock {

    /** `ZonedDateTime.now()`. */
    override fun now(): ZonedDateTime = ZonedDateTime.now()

    /** Emits now, then just after each minute starts. */
    override val ticks: Flow<ZonedDateTime> = flow {
        while (true) {
            val now = now()
            emit(now)
            val next = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
            delay(Duration.between(now(), next).toMillis().coerceAtLeast(1))
        }
    }
}
