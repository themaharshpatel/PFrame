package dev.maharshpatel.pframe.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives F12's exact alarms at each active-hours change (F12 section 1). Not exported.
 * F00 stub: does nothing; F12 fills it in. Reach services with `context.appContainer`.
 */
class ScheduleReceiver : BroadcastReceiver() {
    /** Stub. */
    override fun onReceive(context: Context, intent: Intent) = Unit
}
