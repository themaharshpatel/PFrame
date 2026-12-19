package dev.maharshpatel.pframe.schedule

import android.content.Context
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScheduleService
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScreenController
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F12's objects (screen control, active hours). Called only by `AppContainer`.
 * F00 stub: fakes. F12 replaces the bodies.
 */
object ScheduleModule {

    /**
     * Creates the [ScreenController] (F12 section 2).
     *
     * @param context application context.
     * @param appScope app-lifetime scope.
     * @param rootShell for `Sleep` and `Wake`.
     * @param settingsRepository inactive mode, dim level, brightness.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createScreenController(
        context: Context,
        appScope: CoroutineScope,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
    ): ScreenController = FakeScreenController()

    /**
     * Creates the [ScheduleService] (F12 section 1). The constructor must not block; schedule
     * alarms and collect settings in [appScope].
     *
     * @param context application context (alarms).
     * @param appScope app-lifetime scope.
     * @param settingsRepository schedule settings.
     * @param screenController switched on schedule changes.
     * @param clock time source.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createScheduleService(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        screenController: ScreenController,
        clock: AppClock,
    ): ScheduleService = FakeScheduleService()
}
