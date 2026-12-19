package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.ScreenState
import kotlinx.coroutines.flow.StateFlow

/**
 * Turns the screen off, on or dim (implemented by F12 in `schedule`).
 */
interface ScreenController {

    /** What the screen is doing now. */
    val state: StateFlow<ScreenState>

    /** Turns the screen off (root) or shows the black layer (no root). */
    suspend fun sleep()

    /** Turns the screen on and restores brightness. */
    suspend fun wake()

    /** Sets PFrame's window brightness 0..1, or null for the system brightness. */
    fun setWindowBrightness(level: Float?)
}

/**
 * Active hours (implemented by F12, SCH-1, SCH-2).
 */
interface ScheduleService {

    /** True while inside active hours, or the schedule is off, or during a tap wake. */
    val active: StateFlow<Boolean>

    /** Stays active for [n] minutes, then follows the schedule again (SCH-2). */
    fun wakeForMinutes(n: Int)
}
