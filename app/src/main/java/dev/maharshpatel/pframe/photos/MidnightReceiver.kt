package dev.maharshpatel.pframe.photos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.maharshpatel.pframe.app.appContainer
import dev.maharshpatel.pframe.core.log.Log
import kotlinx.coroutines.launch

/**
 * Receives F03's exact alarm at 00:00:30 to refresh today's memories (F03 section 3).
 * Declared in the manifest by F00 (not exported). If the in-app midnight coroutine already
 * loaded today's memories, the pool does nothing.
 */
class MidnightReceiver : BroadcastReceiver() {

    /** Hands the alarm to the pool and keeps the receiver alive until it is done. */
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.appContainer
        val pool = container.photoPool as? RoomPhotoPool ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                pool.onMidnightAlarm()
            } catch (e: Exception) {
                Log.w(TAG, "midnight alarm failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "MidnightReceiver"
    }
}
