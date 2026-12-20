package dev.maharshpatel.pframe.system

import android.content.Context
import androidx.core.content.edit
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Restart history that survives process death, for [CrashLoopGuard]. */
interface RestartStore {
    /** Wall-clock times (epoch ms) of recent restarts. */
    var restartTimes: List<Long>

    /** The guard stopped restarting. */
    var tripped: Boolean
}

/** [RestartStore] in a private `SharedPreferences` file (written with `commit`). */
class SharedPrefsRestartStore(context: Context) : RestartStore {
    private val prefs = context.getSharedPreferences("pframe_system", Context.MODE_PRIVATE)

    override var restartTimes: List<Long>
        get() = prefs.getString(KEY_TIMES, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        set(value) = prefs.edit(commit = true) { putString(KEY_TIMES, value.joinToString(",")) }

    override var tripped: Boolean
        get() = prefs.getBoolean(KEY_TRIPPED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_TRIPPED, value) }

    /** Whether `WhitelistDoze` already ran with success. */
    var dozeWhitelisted: Boolean
        get() = prefs.getBoolean(KEY_DOZE, false)
        set(value) = prefs.edit { putBoolean(KEY_DOZE, value) }

    private companion object {
        const val KEY_TIMES = "restart_times"
        const val KEY_TRIPPED = "restart_tripped"
        const val KEY_DOZE = "doze_whitelisted"
    }
}

/**
 * Crash loop guard (F11 section 5): at most [maxRestarts] restarts within [windowMs]; the next
 * one trips the guard, which then stops all restarts until [reset] (boot or an app start by
 * the owner).
 */
class CrashLoopGuard(
    private val store: RestartStore,
    private val windowMs: Long = 5 * 60_000L,
    private val maxRestarts: Int = 3,
) {
    /** True if a restart at [nowMs] would be allowed; records nothing. */
    fun allows(nowMs: Long): Boolean = !store.tripped && recent(nowMs).size < maxRestarts

    /** Records a restart at [nowMs] if allowed; trips the guard and returns false if not. */
    fun tryRecord(nowMs: Long): Boolean {
        if (store.tripped) return false
        val recent = recent(nowMs)
        if (recent.size >= maxRestarts) {
            store.tripped = true
            Log.w(TAG, "$maxRestarts restarts within ${windowMs / 60_000} min: stop restarting")
            return false
        }
        store.restartTimes = recent + nowMs
        return true
    }

    /** Clears the history and the tripped state. */
    fun reset() {
        if (store.tripped || store.restartTimes.isNotEmpty()) {
            store.tripped = false
            store.restartTimes = emptyList()
        }
    }

    private fun recent(nowMs: Long) = store.restartTimes.filter { nowMs - it in 0 until windowMs }

    private companion object {
        const val TAG = "CrashLoopGuard"
    }
}

/**
 * Restart after crash or kill (F11 section 5, BOOT-4).
 *
 * - While `MainActivity` is in front, every [heartbeatEveryMs] it sets (replaces) a
 *   [LaunchReason.Heartbeat] alarm [heartbeatAheadMs] ahead. If the process dies, the last
 *   alarm reopens the app. An alarm that fires in a process that already showed the activity
 *   means the app was not killed, so it is ignored.
 * - [onCrash] sets a [LaunchReason.Crash] alarm 5 s ahead.
 * - Leaving on purpose (Home press when PFrame is not Home, Exit) cancels the heartbeat alarm
 *   and blocks restarts until the activity is shown again.
 * - Only when `restartAfterCrash` and `startOnBoot` are on and in frame mode ([frameMode]);
 *   [guard] stops crash loops. Outside frame mode (phones and tablets) there is no
 *   heartbeat, no crash restart, and the Home key is an ordinary exit.
 */
class AndroidAppWatchdog(
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val alarms: LaunchAlarms,
    private val guard: CrashLoopGuard,
    private val clock: AppClock,
    private val frameMode: FrameModeGate = FrameModeGate.ROOTED,
    private val heartbeatEveryMs: Long = 20_000,
    private val heartbeatAheadMs: Long = 30_000,
    private val crashDelayMs: Long = 5_000,
) : AppWatchdog {

    @Volatile
    private var exitedOnPurpose = false

    /** The activity was shown in this process (so this process was not killed). */
    @Volatile
    private var activitySeen = false

    /** This process was started by a restart alarm. */
    @Volatile
    private var startedByRestart = false

    private var heartbeat: Job? = null

    /** True in frame mode when restarts are on in settings and the owner did not leave on purpose. */
    fun restartEnabled(settings: Settings = settingsRepository.settings.value): Boolean =
        settings.system.restartAfterCrash && settings.system.startOnBoot && !exitedOnPurpose &&
            frameMode.isActive(settings)

    @Synchronized
    override fun setInForeground(inForeground: Boolean) {
        heartbeat?.cancel()
        heartbeat = null
        if (!inForeground) return
        exitedOnPurpose = false
        activitySeen = true
        if (!startedByRestart) guard.reset()
        heartbeat = scope.launch {
            while (isActive) {
                if (restartEnabled()) alarms.set(LaunchReason.Heartbeat, heartbeatAheadMs) else alarms.cancel(LaunchReason.Heartbeat)
                delay(heartbeatEveryMs)
            }
        }
    }

    override fun onUserLeaveHint() {
        val settings = settingsRepository.settings.value
        // Outside frame mode nothing is scheduled, so there is nothing to cancel.
        if (!frameMode.isActive(settings)) return
        // When PFrame is Home, the Home key returns to PFrame: not leaving.
        if (settings.system.useAsHome) return
        leaveOnPurpose("Home key")
    }

    override fun exitOnPurpose() = leaveOnPurpose("Exit")

    /** Uncaught exception: sets the restart alarm if allowed. Returns true if set. */
    fun onCrash(): Boolean {
        if (!restartEnabled()) return false
        if (!guard.allows(nowMs())) {
            Log.w(TAG, "Crash loop guard: no restart")
            return false
        }
        alarms.set(LaunchReason.Crash, crashDelayMs)
        return true
    }

    /**
     * A [LaunchReceiver] alarm fired: true if the app should be started. Never outside frame
     * mode. Boot and wake starts always proceed; restarts follow the settings, the "exited on
     * purpose" flag and the guard.
     */
    suspend fun shouldLaunch(reason: LaunchReason): Boolean {
        if (reason == LaunchReason.Heartbeat && activitySeen) {
            Log.d(TAG, "Heartbeat alarm in a live process: ignored")
            return false
        }
        val settings = withTimeoutOrNull(SETTINGS_TIMEOUT_MS) { settingsRepository.firstLoaded() }
            ?: settingsRepository.settings.value
        if (!frameMode.isActiveProbing(settings)) {
            Log.i(TAG, "Launch for $reason skipped: not in frame mode")
            return false
        }
        if (reason == LaunchReason.Boot || reason == LaunchReason.Wake) return true
        if (!restartEnabled(settings)) return false
        if (!guard.tryRecord(nowMs())) return false
        startedByRestart = true
        Log.i(TAG, "Restarting after ${if (reason == LaunchReason.Crash) "crash" else "kill"}")
        return true
    }

    /** Boot: a fresh start by the frame, so restart history is cleared. */
    fun onBoot() = guard.reset()

    @Synchronized
    private fun leaveOnPurpose(why: String) {
        exitedOnPurpose = true
        heartbeat?.cancel()
        heartbeat = null
        alarms.cancel(LaunchReason.Heartbeat)
        Log.i(TAG, "Left on purpose ($why): restarts off until next start")
    }

    private fun nowMs() = clock.now().toInstant().toEpochMilli()

    private companion object {
        const val TAG = "Watchdog"
        const val SETTINGS_TIMEOUT_MS = 5_000L
    }
}

/**
 * Uncaught exception handler (F11 section 5): logs the stack trace (redacted by `Log`),
 * schedules a restart through [watchdog], flushes the log, then calls [previous].
 */
class RestartingCrashHandler(
    private val previous: Thread.UncaughtExceptionHandler?,
    private val watchdog: AndroidAppWatchdog?,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(t: Thread, e: Throwable) {
        try {
            Log.e(TAG, "Uncaught exception in thread ${t.name}", e)
            val scheduled = watchdog?.onCrash() == true
            Log.i(TAG, if (scheduled) "Restart scheduled in 5 s" else "No restart")
            Log.file?.flush(1_000)
        } catch (_: Throwable) {
            // Never stop the previous handler from running.
        } finally {
            previous?.uncaughtException(t, e)
        }
    }

    private companion object {
        const val TAG = "Crash"
    }
}
