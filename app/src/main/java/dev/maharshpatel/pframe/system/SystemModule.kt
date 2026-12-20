package dev.maharshpatel.pframe.system

import android.app.Application
import android.content.Context
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Factory of F11's objects (root, Home role, restart, startup actions). Called only by
 * `AppContainer` and `PFrameApp`.
 */
object SystemModule {

    /** The watchdog, so the Home role can mark "left on purpose" before opening the chooser. */
    @Volatile
    private var watchdogRef: AndroidAppWatchdog? = null

    @Volatile
    private var alarmSetterRef: AlarmSetter? = null

    /**
     * The process-wide [AlarmSetter] (F03, F11 and F12 alarms), created on first use. One
     * instance, so [AlarmSetter.rescheduleAll] sees every pending alarm.
     *
     * @param context any context (the application context is kept).
     * @param deviceMode `exactAlarmsAllowed`.
     */
    fun alarmSetter(context: Context, deviceMode: DeviceMode): AlarmSetter =
        alarmSetterRef ?: synchronized(this) {
            alarmSetterRef ?: AlarmSetter(AndroidAlarmOps(context.applicationContext)) {
                deviceMode.exactAlarmsAllowed.value
            }.also { alarmSetterRef = it }
        }

    /**
     * Creates the `su`-backed [RootShell] (F11 section 2).
     *
     * @param dispatchers dispatchers; processes run on `io`.
     */
    fun createRootShell(dispatchers: DispatcherProvider): RootShell = SuRootShell(JavaProcessFactory, dispatchers)

    /**
     * Creates the [HomeRole] (F11 section 4).
     *
     * @param context application context (package manager, component state).
     * @param rootShell for `SetHome` and `RestoreHome`.
     * @param settingsRepository saves `useAsHome` and `previousHome`.
     * @param deviceMode frame mode: "Use as Home app" only in frame mode.
     */
    fun createHomeRole(
        context: Context,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
        deviceMode: DeviceMode,
    ): HomeRole {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return AndroidHomeRole(
            platform = AndroidHomePlatform(context),
            rootShell = rootShell,
            settingsRepository = settingsRepository,
            scope = scope,
            beforeLeavingApp = { watchdogRef?.exitOnPurpose() },
            frameModeActive = deviceMode.frameModeActive,
        ).also { it.watchFrameMode(scope) }
    }

    /**
     * Creates the [DeviceMode]: frame mode and the exact alarm permission (phones and tablets,
     * 2026-12-20).
     *
     * @param context application context (alarm manager, preferences).
     * @param appScope app-lifetime scope.
     * @param settingsRepository `system.frameMode`.
     * @param rootShell root status.
     */
    fun createDeviceMode(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        rootShell: RootShell,
    ): DeviceMode = AndroidDeviceMode(
        scope = appScope,
        settings = settingsRepository.settings,
        rootStatus = rootShell.status,
        lastRoot = SharedPrefsLastRootStore(context),
        canScheduleExact = { AndroidDeviceMode.canScheduleExactAlarms(context) },
    )

    /**
     * Creates the [AppWatchdog] for restart after crash or kill (F11 section 5).
     *
     * @param context application context (alarms).
     * @param appScope app-lifetime scope for the heartbeat.
     * @param settingsRepository `restartAfterCrash`, `startOnBoot`.
     * @param clock time source (crash loop guard).
     * @param rootShell root status for frame mode.
     * @param deviceMode exact alarm permission.
     */
    fun createWatchdog(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        clock: AppClock,
        rootShell: RootShell,
        deviceMode: DeviceMode,
    ): AppWatchdog {
        val lastRoot = SharedPrefsLastRootStore(context)
        return AndroidAppWatchdog(
            scope = appScope,
            settingsRepository = settingsRepository,
            alarms = AlarmManagerLaunchAlarms(context, alarmSetter(context, deviceMode)),
            guard = CrashLoopGuard(SharedPrefsRestartStore(context)),
            clock = clock,
            frameMode = FrameModeGate({ rootShell.status.value }, { lastRoot.last }, { rootShell.probe() }),
        ).also { watchdogRef = it }
    }

    /**
     * Installs the uncaught exception handler that logs (redacted) and schedules a restart,
     * then calls the previous handler (F11 section 5). Called first in `PFrameApp.onCreate`
     * after the logger starts.
     *
     * @param app the application.
     * @param settingsRepository restart settings (read through [watchdog]).
     * @param watchdog restart state (crash loop guard).
     */
    @Suppress("UNUSED_PARAMETER")
    fun installCrashHandler(app: Application, settingsRepository: SettingsRepository, watchdog: AppWatchdog) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is RestartingCrashHandler) return
        Thread.setDefaultUncaughtExceptionHandler(RestartingCrashHandler(previous, watchdog as? AndroidAppWatchdog))
    }

    /**
     * One-time actions at app start: probe root, then with root `AllowOverlay` and
     * `WhitelistDoze` (F11 sections 2, 3, 5). Also sets every pending alarm again as exact
     * whenever `exactAlarmsAllowed` turns true. Does not block; runs in [appScope].
     *
     * @param context application context.
     * @param appScope app-lifetime scope.
     * @param rootShell root access.
     * @param settingsRepository settings.
     * @param deviceMode exact alarm permission (creating it also saves each root probe result).
     */
    @Suppress("UNUSED_PARAMETER")
    fun onAppStart(
        context: Context,
        appScope: CoroutineScope,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
        deviceMode: DeviceMode,
    ) {
        appScope.launch {
            try {
                SystemActions.grantRoot(context, rootShell)
            } catch (e: Exception) {
                Log.e("SystemModule", "Start actions failed", e)
            }
        }
        rescheduleWhenExactAllowed(appScope, deviceMode.exactAlarmsAllowed) { alarmSetter(context, deviceMode) }
    }

    /**
     * Calls [AlarmSetter.rescheduleAll] each time [exactAllowed] turns from false to true while
     * [scope] runs.
     */
    fun rescheduleWhenExactAllowed(scope: CoroutineScope, exactAllowed: StateFlow<Boolean>, setter: () -> AlarmSetter) {
        scope.launch {
            var previous = exactAllowed.value
            exactAllowed.collect { allowed ->
                if (allowed && !previous) {
                    Log.i("SystemModule", "Exact alarms allowed now")
                    setter().rescheduleAll()
                }
                previous = allowed
            }
        }
    }
}
