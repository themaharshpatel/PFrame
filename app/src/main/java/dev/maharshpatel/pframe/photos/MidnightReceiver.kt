package dev.maharshpatel.pframe.photos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives F03's exact alarm at 00:00:30 to refresh today's memories (F03 section 3).
 * Declared in the manifest by F00 (not exported). F00 stub: does nothing; F03 fills it in.
 * Reach services with `context.appContainer` (receivers are created by Android).
 */
class MidnightReceiver : BroadcastReceiver() {
    /** Stub. */
    override fun onReceive(context: Context, intent: Intent) = Unit
}
