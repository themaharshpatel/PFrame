package dev.maharshpatel.pframe.system

import android.app.Application
import android.content.Context
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppWatchdog
import dev.maharshpatel.pframe.core.contracts.fakes.FakeHomeRole
import dev.maharshpatel.pframe.core.contracts.fakes.FakeRootShell
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F11's objects (root, Home role, restart, startup actions). Called only by
 * `AppContainer` and `PFrameApp`. F00 stub: fakes and no-ops. F11 replaces the bodies.
 */
object SystemModule {

    /**
     * Creates the `su`-backed [RootShell] (F11 section 2).
     *
     * @param dispatchers dispatchers; processes run on `io`.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createRootShell(dispatchers: DispatcherProvider): RootShell = FakeRootShell()

    /**
     * Creates the [HomeRole] (F11 section 4).
     *
     * @param context application context (package manager, component state).
     * @param rootShell for `SetHome` and `RestoreHome`.
     * @param settingsRepository saves `useAsHome` and `previousHome`.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createHomeRole(
        context: Context,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
    ): HomeRole = FakeHomeRole()

    /**
     * Creates the [AppWatchdog] for restart after crash or kill (F11 section 5).
     *
     * @param context application context (alarms).
     * @param appScope app-lifetime scope for the heartbeat.
     * @param settingsRepository `restartAfterCrash`, `startOnBoot`.
     * @param clock time source (crash loop guard).
     */
    @Suppress("UNUSED_PARAMETER")
    fun createWatchdog(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        clock: AppClock,
    ): AppWatchdog = FakeAppWatchdog()

    /**
     * Installs the uncaught exception handler that logs (redacted) and schedules a restart,
     * then calls the previous handler (F11 section 5). Called first in `PFrameApp.onCreate`
     * after the logger starts.
     *
     * @param app the application.
     * @param settingsRepository restart settings.
     * @param watchdog restart state (crash loop guard).
     */
    @Suppress("UNUSED_PARAMETER")
    fun installCrashHandler(app: Application, settingsRepository: SettingsRepository, watchdog: AppWatchdog) = Unit

    /**
     * One-time actions at app start: probe root, then with root `AllowOverlay` and
     * `WhitelistDoze` (F11 sections 2, 3, 5). Must not block; run in [appScope].
     *
     * @param context application context.
     * @param appScope app-lifetime scope.
     * @param rootShell root access.
     * @param settingsRepository settings.
     */
    @Suppress("UNUSED_PARAMETER")
    fun onAppStart(
        context: Context,
        appScope: CoroutineScope,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
    ) = Unit
}
