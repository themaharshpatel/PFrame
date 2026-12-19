package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.ScreenState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime

/**
 * F12's [ScheduleService] (section 1, SCH-1, SCH-2).
 *
 * - [active] is recomputed on every settings change, every [AppClock.ticks] minute while the
 *   CPU runs, every [wakeForMinutes], and when the exact alarm fires ([onAlarm]).
 * - One exact alarm ([ScheduleAlarm]) is kept at the next change (window edge or end of a tap
 *   wake), so the change happens while the CPU sleeps or after the process was killed.
 * - On each change it calls [ScreenController.sleep] or [ScreenController.wake]. A change of
 *   inactive mode or dim level while inactive applies `sleep()` again.
 * - At process start it sleeps if inactive and does nothing if active, except when started
 *   by the alarm ([onAlarm]): then it wakes, which turns the screen on and shows PFrame if a
 *   killed process had left it off.
 * - A screen-on event ([screenOnEvents], power button) while inactive and `Off` starts a
 *   5-minute wake (F12 section 2).
 */
class ActiveHoursScheduleService(
    scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val screenController: ScreenController,
    private val clock: AppClock,
    private val alarm: ScheduleAlarm,
    screenOnEvents: Flow<Unit>,
) : ScheduleService {

    private sealed interface Target {
        data object Active : Target
        data class Inactive(val mode: InactiveMode, val dimLevel: Float) : Target
    }

    private val mutex = Mutex()
    private val activeState = MutableStateFlow(true)
    private val wakeUntil = MutableStateFlow<ZonedDateTime?>(null)
    private var applied: Target? = null
    private var alarmAt: ZonedDateTime? = null
    private var alarmSet = false

    override val active: StateFlow<Boolean> = activeState.asStateFlow()

    init {
        scope.launch {
            settingsRepository.firstLoaded()
            combine(
                settingsRepository.settings.map { it.schedule }.distinctUntilChanged(),
                wakeUntil,
                clock.ticks,
            ) { _, _, _ -> }.collect { evaluate(fromAlarm = false) }
        }
        scope.launch {
            screenOnEvents.collect { onScreenOn() }
        }
    }

    override fun wakeForMinutes(n: Int) {
        val until = clock.now().plusMinutes(n.toLong())
        wakeUntil.update { current -> if (current != null && current.isAfter(until)) current else until }
        Log.i(TAG, "Wake for $n min")
    }

    /** The exact alarm fired ([ScheduleReceiver]): recompute now and apply. */
    suspend fun onAlarm() {
        settingsRepository.firstLoaded()
        evaluate(fromAlarm = true)
    }

    private fun onScreenOn() {
        if (!activeState.value && screenController.state.value == ScreenState.Off) {
            Log.i(TAG, "Screen turned on during inactive hours")
            wakeForMinutes(POWER_BUTTON_WAKE_MIN)
        }
    }

    private suspend fun evaluate(fromAlarm: Boolean): Unit = mutex.withLock {
        val schedule = settingsRepository.settings.value.schedule
        val now = clock.now()
        val until = wakeUntil.value?.takeIf { it.isAfter(now) }
        val inHours = ActiveHours.isActive(schedule, now)
        val isActive = inHours || until != null
        activeState.value = isActive

        val next = listOfNotNull(ActiveHours.nextChange(schedule, now), until).minByOrNull { it.toInstant() }
        updateAlarm(next)

        val target = if (isActive) Target.Active else Target.Inactive(schedule.inactiveMode, schedule.dimLevel)
        val previous = applied
        applied = target
        when {
            target is Target.Inactive && target != previous -> {
                Log.i(TAG, "Inactive (${schedule.inactiveMode}); next change $next")
                screenController.sleep()
            }
            target == Target.Active && previous != null && previous != target -> {
                Log.i(TAG, "Active${if (until != null && !inHours) " (tap wake)" else ""}; next change $next")
                screenController.wake()
            }
            target == Target.Active && fromAlarm -> screenController.wake()
        }
    }

    private fun updateAlarm(next: ZonedDateTime?) {
        if (alarmSet && next == alarmAt) return
        if (next == null) alarm.cancel() else alarm.setAt(next)
        alarmAt = next
        alarmSet = true
    }

    private companion object {
        const val TAG = "Schedule"
        const val POWER_BUTTON_WAKE_MIN = 5
    }
}
