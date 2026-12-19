package dev.maharshpatel.pframe.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.maharshpatel.pframe.app.appContainer
import dev.maharshpatel.pframe.core.log.Log
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives F12's exact alarm at each active-hours change (F12 section 1). Not exported.
 * Recomputes [ActiveHoursScheduleService] with `goAsync()`, so the alarm's wake lock lasts
 * until the screen was switched.
 */
class ScheduleReceiver : BroadcastReceiver() {

    /** Ignores anything but [ACTION]. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val container = context.appContainer
        val service = container.scheduleService as? ActiveHoursScheduleService ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                withTimeoutOrNull(TIMEOUT_MS) { service.onAlarm() } ?: Log.w(TAG, "Alarm handling timed out")
            } catch (e: Exception) {
                Log.e(TAG, "Alarm handling failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** Intent builder. */
    companion object {
        private const val TAG = "ScheduleReceiver"
        private const val TIMEOUT_MS = 9_000L

        /** Action of the schedule alarm. */
        const val ACTION = "dev.maharshpatel.pframe.schedule.CHANGE"

        /** Explicit broadcast intent to this receiver. */
        fun intent(context: Context): Intent = Intent(context, ScheduleReceiver::class.java).setAction(ACTION)
    }
}
