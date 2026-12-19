package dev.maharshpatel.pframe.schedule

import android.content.Context
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F12's objects (screen control, active hours). Called only by `AppContainer`.
 */
object ScheduleModule {

    /**
     * Creates the [ScreenController] (F12 section 2): [RootScreenController].
     *
     * @param context application context.
     * @param appScope app-lifetime scope (unused: the controller only acts when called).
     * @param rootShell for `Sleep` and `Wake`.
     * @param settingsRepository inactive mode, dim level, brightness.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createScreenController(
        context: Context,
        appScope: CoroutineScope,
        rootShell: RootShell,
        settingsRepository: SettingsRepository,
    ): ScreenController = RootScreenController(
        rootShell = rootShell,
        settings = settingsRepository.settings,
        device = AndroidDeviceScreen(context),
    )

    /**
     * Creates the [ScheduleService] (F12 section 1): [ActiveHoursScheduleService]. The
     * constructor does not block; alarms and settings are handled in [appScope].
     *
     * @param context application context (alarms, screen-on events).
     * @param appScope app-lifetime scope.
     * @param settingsRepository schedule settings.
     * @param screenController switched on schedule changes.
     * @param clock time source.
     */
    fun createScheduleService(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        screenController: ScreenController,
        clock: AppClock,
    ): ScheduleService = ActiveHoursScheduleService(
        scope = appScope,
        settingsRepository = settingsRepository,
        screenController = screenController,
        clock = clock,
        alarm = AlarmManagerScheduleAlarm(context),
        screenOnEvents = screenOnEvents(context),
    )
}
