package dev.maharshpatel.pframe.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives `BOOT_COMPLETED` and schedules the delayed start (F11 section 3, BOOT-1, BOOT-2).
 * Declared exported in the manifest by F00. F00 stub: does nothing; F11 fills it in.
 * Reach services with `context.appContainer` (receivers are created by Android).
 */
class BootReceiver : BroadcastReceiver() {
    /** Stub: ignores anything but `BOOT_COMPLETED`, then does nothing. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
    }
}

/**
 * Starts `MainActivity` from an alarm (boot delay, restart after crash or kill, schedule wake;
 * F11 sections 3 and 5, F12). Not exported. F00 stub: does nothing; F11 fills it in.
 */
class LaunchReceiver : BroadcastReceiver() {
    /** Stub. */
    override fun onReceive(context: Context, intent: Intent) = Unit
}
