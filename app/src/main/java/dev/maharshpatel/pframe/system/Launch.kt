package dev.maharshpatel.pframe.system

import android.app.ActivityOptions
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.RequiresApi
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

/**
 * [LaunchAlarms] with `ELAPSED_REALTIME_WAKEUP` alarms through [AlarmSetter]: exact when
 * allowed (always on the frame), else inexact.
 */
class AlarmManagerLaunchAlarms(private val context: Context, private val setter: AlarmSetter) : LaunchAlarms {

    override fun set(reason: LaunchReason, delayMs: Long) {
        setter.set(key(reason), AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, pendingIntent(reason))
    }

    override fun cancel(reason: LaunchReason) {
        setter.cancel(key(reason), pendingIntent(reason))
    }

    private fun key(reason: LaunchReason) = "launch:${reason.name}"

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
        if (path != LaunchPath.Root) startActivity(context)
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

        /**
         * Starts `MainActivity` from the background. Below Android 14 (the frame):
         * `startActivity`, as before. On Android 14+ through an activity `PendingIntent` that
         * opts in to background activity starts as creator (Android 15+) and as sender
         * (Android 14+), so the app's own exemption (display over other apps) applies; if
         * sending fails it falls back to `startActivity`.
         */
        fun startActivity(context: Context) {
            val intent = mainActivityIntent(context)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                context.startActivity(intent)
                return
            }
            try {
                val pending = PendingIntent.getActivity(
                    context,
                    LAUNCH_REQUEST_CODE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    BackgroundStart.creatorOptions(),
                )
                pending.send(context, 0, null, null, null, null, BackgroundStart.senderOptions())
            } catch (e: PendingIntent.CanceledException) {
                Log.w(TAG, "Launch PendingIntent cancelled: startActivity instead", e)
                context.startActivity(intent)
            }
        }

        private const val LAUNCH_REQUEST_CODE = 100
    }
}

/**
 * `ActivityOptions` that allow background activity starts for PendingIntents PFrame creates
 * and sends itself (Android 14+). Only used on the frame-mode launch paths.
 */
internal object BackgroundStart {

    /** Options for `PendingIntent.getActivity`: creator opt-in on Android 15+, else null. */
    fun creatorOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
        return ActivityOptions.makeBasic()
            .setPendingIntentCreatorBackgroundActivityStartMode(allowedMode())
            .toBundle()
    }

    /** Options for `PendingIntent.send`: sender opt-in on Android 14+, else null. */
    fun senderOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        return ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(allowedMode())
            .toBundle()
    }

    /** `MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS` on Android 16+, `ALLOWED` before. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Suppress("DEPRECATION")
    private fun allowedMode(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
    } else {
        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
    }
}
