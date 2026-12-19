package dev.maharshpatel.pframe.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.maharshpatel.pframe.app.MainActivity
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import android.provider.Settings as AndroidSettings

/**
 * Why [LaunchReceiver] is asked to start `MainActivity`. Each reason has its own alarm, so
 * setting one never replaces another.
 *
 * @property requestCode `PendingIntent` request code.
 */
enum class LaunchReason(val requestCode: Int) {
    /** Delayed start after boot (BOOT-1). */
    Boot(1),

    /** Restart 5 s after a crash (BOOT-4). */
    Crash(2),

    /** Heartbeat alarm: fires only if the process died (BOOT-4). */
    Heartbeat(3),

    /** Start requested by another feature, for example F12 at the end of inactive hours. */
    Wake(4),
}

/** Sets and cancels the alarms that fire [LaunchReceiver]. */
interface LaunchAlarms {
    /** Sets (replaces) the alarm for [reason] to fire [delayMs] from now, also while idle. */
    fun set(reason: LaunchReason, delayMs: Long)

    /** Cancels the alarm for [reason]. */
    fun cancel(reason: LaunchReason)
}

/** [LaunchAlarms] with `AlarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP)`. */
class AlarmManagerLaunchAlarms(private val context: Context) : LaunchAlarms {

    private val alarmManager: AlarmManager get() = context.getSystemService(AlarmManager::class.java)

    override fun set(reason: LaunchReason, delayMs: Long) {
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + delayMs,
            pendingIntent(reason),
        )
    }

    override fun cancel(reason: LaunchReason) {
        alarmManager.cancel(pendingIntent(reason))
    }

    private fun pendingIntent(reason: LaunchReason): PendingIntent = PendingIntent.getBroadcast(
        context,
        reason.requestCode,
        LaunchReceiver.intent(context, reason),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Which way [AppLauncher] started the app. */
enum class LaunchPath {
    /** `startActivity` with overlay permission. */
    Activity,

    /** `am start` with root (no overlay permission). */
    Root,

    /** `startActivity` without overlay permission or root; Android may block it. */
    ActivityMaybeBlocked,
}

/**
 * Starts `MainActivity` from the background (F11 section 3): `startActivity` when
 * "display over other apps" is allowed, else `RootCommand.StartApp` with root.
 */
class AppLauncher(private val context: Context, private val rootShell: RootShell) {

    /** Starts the app and logs which path was used. */
    suspend fun launch(reason: LaunchReason): LaunchPath {
        val path = when {
            AndroidSettings.canDrawOverlays(context) -> LaunchPath.Activity
            rootAvailable() && rootShell.run(RootCommand.StartApp) is Outcome.Ok -> LaunchPath.Root
            else -> LaunchPath.ActivityMaybeBlocked
        }
        if (path != LaunchPath.Root) context.startActivity(mainActivityIntent(context))
        Log.i(TAG, "Launch for $reason via $path")
        return path
    }

    private suspend fun rootAvailable(): Boolean {
        if (rootShell.status.value == RootStatus.Unknown) rootShell.probe()
        return rootShell.status.value == RootStatus.Granted
    }

    /** Intent helpers. */
    companion object {
        private const val TAG = "AppLauncher"

        /** `MainActivity` with `NEW_TASK | REORDER_TO_FRONT`. */
        fun mainActivityIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
    }
}
