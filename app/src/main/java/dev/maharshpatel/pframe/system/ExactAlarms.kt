package dev.maharshpatel.pframe.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.maharshpatel.pframe.app.appContainer
import dev.maharshpatel.pframe.core.log.Log
import java.util.concurrent.ConcurrentHashMap

/** The `AlarmManager` calls [AlarmSetter] needs; faked in tests. */
interface AlarmOps {
    /** `AlarmManager.canScheduleExactAlarms()` on Android 12+, true below. */
    fun canScheduleExact(): Boolean

    /** `setExactAndAllowWhileIdle`; may throw [SecurityException] on Android 12+. */
    fun setExact(type: Int, triggerAtMs: Long, operation: PendingIntent)

    /** `setAndAllowWhileIdle` (inexact, needs no permission). */
    fun setInexact(type: Int, triggerAtMs: Long, operation: PendingIntent)

    /** `cancel`. */
    fun cancel(operation: PendingIntent)

    /** Current time on the clock of alarm [type] (wall clock for RTC, else elapsed realtime). */
    fun now(type: Int): Long
}

/** [AlarmOps] backed by the system [AlarmManager]. Does nothing if there is none. */
class AndroidAlarmOps(private val context: Context) : AlarmOps {

    private val alarmManager: AlarmManager? get() = context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExact(): Boolean = AndroidDeviceMode.canScheduleExactAlarms(context)

    override fun setExact(type: Int, triggerAtMs: Long, operation: PendingIntent) {
        alarmManager?.setExactAndAllowWhileIdle(type, triggerAtMs, operation)
    }

    override fun setInexact(type: Int, triggerAtMs: Long, operation: PendingIntent) {
        alarmManager?.setAndAllowWhileIdle(type, triggerAtMs, operation)
    }

    override fun cancel(operation: PendingIntent) {
        alarmManager?.cancel(operation)
    }

    override fun now(type: Int): Long = when (type) {
        AlarmManager.RTC, AlarmManager.RTC_WAKEUP -> System.currentTimeMillis()
        else -> SystemClock.elapsedRealtime()
    }
}

/**
 * Sets PFrame's one-shot alarms (F03 midnight, F11 launch, F12 active hours) as exact when
 * allowed, else inexact (phones and tablets, 2026-12-20).
 *
 * - Exact (`setExactAndAllowWhileIdle`) when [exactAllowed] (`DeviceMode.exactAlarmsAllowed`)
 *   and the platform allows it (always below Android 12, so the frame is unchanged).
 * - Otherwise, or if Android still throws [SecurityException], `setAndAllowWhileIdle`: the
 *   alarm may fire some minutes late. Never throws.
 * - Remembers each pending alarm by key, so [rescheduleAll] can set them again as exact once
 *   the permission is granted.
 *
 * @param ops the alarm manager.
 * @param exactAllowed reads `DeviceMode.exactAlarmsAllowed`.
 */
class AlarmSetter(
    private val ops: AlarmOps,
    private val exactAllowed: () -> Boolean,
) {
    private data class Pending(val type: Int, val triggerAtMs: Long, val operation: PendingIntent, val exact: Boolean)

    private val pending = ConcurrentHashMap<String, Pending>()

    @Volatile
    private var lastExact: Boolean? = null

    /**
     * Sets (replaces) the alarm [key] of [type] at [triggerAtMs] delivering [operation].
     * Returns true if it was set as exact.
     */
    fun set(key: String, type: Int, triggerAtMs: Long, operation: PendingIntent): Boolean {
        val exact = setNow(type, triggerAtMs, operation)
        pending[key] = Pending(type, triggerAtMs, operation, exact)
        return exact
    }

    /** Cancels the alarm [key] delivering [operation]. */
    fun cancel(key: String, operation: PendingIntent) {
        pending.remove(key)
        try {
            ops.cancel(operation)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cancel failed", e)
        }
    }

    /**
     * Sets every remembered alarm that has not fired yet again, now as exact if allowed.
     * Alarms whose time has passed are forgotten. Returns how many were set again.
     */
    fun rescheduleAll(): Int {
        var count = 0
        for ((key, alarm) in pending.entries.toList()) {
            if (alarm.triggerAtMs <= ops.now(alarm.type)) {
                pending.remove(key, alarm)
                continue
            }
            val exact = setNow(alarm.type, alarm.triggerAtMs, alarm.operation)
            pending.replace(key, alarm, alarm.copy(exact = exact))
            count++
        }
        if (count > 0) Log.i(TAG, "Set $count pending alarms again")
        return count
    }

    /** Keys of the remembered alarms that were set inexact (for tests). */
    fun inexactKeys(): Set<String> = pending.filterValues { !it.exact }.keys

    private fun setNow(type: Int, triggerAtMs: Long, operation: PendingIntent): Boolean {
        var exact = exactAllowed() && safe { ops.canScheduleExact() } == true
        if (exact) {
            try {
                ops.setExact(type, triggerAtMs, operation)
            } catch (_: SecurityException) {
                exact = false
            }
        }
        if (!exact) {
            try {
                ops.setInexact(type, triggerAtMs, operation)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Alarm not set", e)
            }
        }
        if (lastExact != exact) {
            lastExact = exact
            Log.i(TAG, if (exact) "Alarms are exact" else "Exact alarms not allowed: alarms may fire a few minutes late")
        }
        return exact
    }

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (_: RuntimeException) {
        null
    }

    private companion object {
        const val TAG = "Alarms"
    }
}

/**
 * Android's `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (Android 12+): the owner
 * allowed exact alarms. Reads the permission again and sets the pending alarms again as exact.
 */
class ExactAlarmPermissionReceiver : BroadcastReceiver() {

    /** Ignores anything but the permission change. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) return
        val container = context.appContainer
        val deviceMode = container.deviceMode
        deviceMode.refresh()
        Log.i(TAG, "Exact alarm permission changed: allowed=${deviceMode.exactAlarmsAllowed.value}")
        if (deviceMode.exactAlarmsAllowed.value) SystemModule.alarmSetter(context, deviceMode).rescheduleAll()
    }

    private companion object {
        const val TAG = "ExactAlarmReceiver"
    }
}
