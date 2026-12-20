package dev.maharshpatel.pframe.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dev.maharshpatel.pframe.system.AlarmSetter
import dev.maharshpatel.pframe.system.LaunchReason
import dev.maharshpatel.pframe.system.LaunchReceiver
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.time.ZonedDateTime

/** The device screen as F12 needs it; faked in tests. */
interface DeviceScreen {
    /** True while the screen is on (`PowerManager.isInteractive`). */
    fun isInteractive(): Boolean

    /** Brings `MainActivity` to the front (F11's `LaunchReceiver` with [LaunchReason.Wake]). */
    fun bringAppToFront()
}

/** [DeviceScreen] on Android. */
class AndroidDeviceScreen(private val context: Context) : DeviceScreen {

    override fun isInteractive(): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive ?: true

    /**
     * Sends the explicit broadcast F11's `LaunchReceiver` handles: it starts the activity with
     * the overlay permission or with root, and logs the path. `Wake` starts are never
     * blocked by F11's watchdog.
     */
    override fun bringAppToFront() {
        context.sendBroadcast(LaunchReceiver.intent(context, LaunchReason.Wake))
    }
}

/** The single exact alarm of active hours; faked in tests. */
interface ScheduleAlarm {
    /** Sets (replaces) the alarm to fire at [time], also while the device is idle. */
    fun setAt(time: ZonedDateTime)

    /** Cancels the alarm. */
    fun cancel()
}

/**
 * [ScheduleAlarm] with an `RTC_WAKEUP` alarm firing [ScheduleReceiver], set through F11's
 * [AlarmSetter]: exact when allowed (always on the frame, API 29), else inexact, so on a phone
 * without "Alarms & reminders" a change may come a few minutes late. Wall-clock (RTC) so a
 * window start follows time-zone and clock changes at the next recomputation.
 */
class AlarmManagerScheduleAlarm(private val context: Context, private val setter: AlarmSetter) : ScheduleAlarm {

    override fun setAt(time: ZonedDateTime) {
        setter.set(KEY, AlarmManager.RTC_WAKEUP, time.toInstant().toEpochMilli(), pendingIntent())
    }

    override fun cancel() {
        setter.cancel(KEY, pendingIntent())
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        ScheduleReceiver.intent(context),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val KEY = "schedule"
    }
}

/**
 * Emits each `ACTION_SCREEN_ON` (screen turned on by the power button or by `RootCommand.Wake`).
 * The receiver is registered while collected; this broadcast can only be received by a
 * receiver registered at run time.
 */
fun screenOnEvents(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) trySend(Unit)
        }
    }
    ContextCompat.registerReceiver(
        context,
        receiver,
        IntentFilter(Intent.ACTION_SCREEN_ON),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    awaitClose { context.unregisterReceiver(receiver) }
}
