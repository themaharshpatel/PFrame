package dev.maharshpatel.pframe.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.maharshpatel.pframe.app.appContainer
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What [BootReceiver] does (F11 section 3). */
sealed interface BootAction {
    /** Autostart is off, PFrame is Home (Android opens it itself), or not in frame mode. */
    data object None : BootAction

    /** Delay 0: start at once. */
    data object StartNow : BootAction

    /** Start after [seconds] with an alarm. */
    data class StartAfter(val seconds: Int) : BootAction
}

/**
 * Boot decision as a pure function of (startOnBoot, isHome, delay, frame mode). Delay is
 * clamped to 0..60. Outside frame mode (phones and tablets) the app is never started.
 */
fun bootAction(startOnBoot: Boolean, isHome: Boolean, delaySec: Int, frameMode: Boolean = true): BootAction {
    if (!frameMode || !startOnBoot || isHome) return BootAction.None
    val delay = delaySec.coerceIn(SettingsLimits.BOOT_DELAY_SEC)
    return if (delay == 0) BootAction.StartNow else BootAction.StartAfter(delay)
}

/**
 * The boot decision from loaded [settings], the root status now and the saved last probe
 * result (the same rule as `AndroidDeviceMode`): frame mode is decided first, so outside
 * frame mode [isHome] is not even asked.
 */
fun bootAction(settings: Settings, root: RootStatus, lastRoot: RootStatus, isHome: () -> Boolean): BootAction {
    val frameMode = FrameModeRule.isActive(settings.system.frameMode, root, lastRoot)
    return bootAction(
        startOnBoot = settings.system.startOnBoot,
        isHome = frameMode && isHome(),
        delaySec = settings.system.bootDelaySec,
        frameMode = frameMode,
    )
}

/** Reads settings once with a 5 s timeout; defaults on timeout (F11 section 3 step 5). */
internal suspend fun SettingsRepository.loadOrDefaults(): Settings =
    withTimeoutOrNull(RECEIVER_SETTINGS_TIMEOUT_MS) { firstLoaded() } ?: run {
        Log.w("Receivers", "Settings not read within 5 s: using defaults")
        Settings()
    }

private const val RECEIVER_SETTINGS_TIMEOUT_MS = 5_000L

/**
 * Receives `BOOT_COMPLETED` and schedules the delayed start (F11 section 3, BOOT-1, BOOT-2).
 * Settings are read with `goAsync()`.
 */
class BootReceiver : BroadcastReceiver() {

    /** Ignores anything but `BOOT_COMPLETED`. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val container = context.appContainer
        container.appScope.launch {
            try {
                (container.watchdog as? AndroidAppWatchdog)?.onBoot()
                val settings = container.settingsRepository.loadOrDefaults()
                val rootShell = container.rootShell
                val lastRoot = SharedPrefsLastRootStore(context)
                // Auto with nothing known yet (first boot after an update): ask root once.
                FrameModeGate({ rootShell.status.value }, { lastRoot.last }, { rootShell.probe() })
                    .isActiveProbing(settings)
                val action = bootAction(settings, rootShell.status.value, lastRoot.last) { container.homeRole.isHome() }
                Log.i(TAG, "Boot: $action")
                when (action) {
                    BootAction.None -> Unit
                    BootAction.StartNow -> AppLauncher(context.applicationContext, rootShell).launch(LaunchReason.Boot)
                    is BootAction.StartAfter -> AlarmManagerLaunchAlarms(
                        context.applicationContext,
                        SystemModule.alarmSetter(context, container.deviceMode),
                    ).set(LaunchReason.Boot, action.seconds * 1_000L)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Boot start failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}

/**
 * Starts `MainActivity` from an alarm (boot delay, restart after crash or kill, wake; F11
 * sections 3 and 5). Build its intent with [intent]. Not exported.
 */
class LaunchReceiver : BroadcastReceiver() {

    /** Checks with the watchdog whether to start, then starts the app. */
    override fun onReceive(context: Context, intent: Intent) {
        val reason = intent.getStringExtra(EXTRA_REASON)
            ?.let { name -> LaunchReason.entries.firstOrNull { it.name == name } }
            ?: LaunchReason.Wake
        val pending = goAsync()
        val container = context.appContainer
        container.appScope.launch {
            try {
                val watchdog = container.watchdog as? AndroidAppWatchdog
                if (watchdog == null || watchdog.shouldLaunch(reason)) {
                    AppLauncher(context.applicationContext, container.rootShell).launch(reason)
                } else {
                    Log.i(TAG, "Launch for $reason skipped")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Launch failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** Intent builder. */
    companion object {
        private const val TAG = "LaunchReceiver"
        private const val EXTRA_REASON = "dev.maharshpatel.pframe.system.REASON"

        /** Explicit broadcast intent to this receiver for [reason]. */
        fun intent(context: Context, reason: LaunchReason): Intent =
            Intent(context, LaunchReceiver::class.java)
                .setAction("dev.maharshpatel.pframe.system.LAUNCH_${reason.name}")
                .putExtra(EXTRA_REASON, reason.name)
    }
}
