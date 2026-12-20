package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F12's [ScreenController] (section 2). [sleep] follows `settings.schedule.inactiveMode`:
 *
 * | Mode | Root granted | No root |
 * | --- | --- | --- |
 * | ScreenOff | state `Off` (window drops the keep-on flag), then `RootCommand.Sleep` | state `Off` with the black layer, lowest brightness, screen kept on |
 * | Dimmed | state `Dimmed(dimLevel)` | same |
 *
 * [wake] sets `On`; after a root sleep, or whenever the screen is off, it runs
 * `RootCommand.Wake` (root only) and brings `MainActivity` to the front.
 * If `Sleep` fails, the controller falls back to the black layer.
 *
 * The window itself is changed by [BrightnessEffect], which reads [state], [offByRoot] and
 * [brightnessOverride].
 *
 * @param flagSettleMs pause between setting `Off` and `Sleep`, so the window has dropped
 *   `FLAG_KEEP_SCREEN_ON` first.
 */
class RootScreenController(
    private val rootShell: RootShell,
    private val settings: StateFlow<Settings>,
    private val device: DeviceScreen,
    private val flagSettleMs: Long = 300,
) : ScreenController {

    private val mutex = Mutex()
    private val screenState = MutableStateFlow<ScreenState>(ScreenState.On)
    private val rootOff = MutableStateFlow(false)
    private val overrideLevel = MutableStateFlow<Float?>(null)

    override val state: StateFlow<ScreenState> = screenState.asStateFlow()

    /** True while `Off` was reached with `RootCommand.Sleep` (no black layer needed; keep-on flag off). */
    val offByRoot: StateFlow<Boolean> = rootOff.asStateFlow()

    /** Level set by [setWindowBrightness], used in place of the brightness setting while `On`. */
    val brightnessOverride: StateFlow<Float?> = overrideLevel.asStateFlow()

    override suspend fun sleep(): Unit = mutex.withLock {
        val schedule = settings.value.schedule
        when (schedule.inactiveMode) {
            InactiveMode.Dimmed -> {
                if (rootOff.value) turnOnAndShow()
                rootOff.value = false
                screenState.value = ScreenState.Dimmed(schedule.dimLevel.coerceIn(SettingsLimits.DIM_LEVEL))
                Log.i(TAG, "Inactive: dimmed to ${schedule.dimLevel}")
            }
            InactiveMode.ScreenOff -> sleepScreenOff()
        }
    }

    private suspend fun sleepScreenOff() {
        if (!rootGranted()) {
            rootOff.value = false
            screenState.value = ScreenState.Off
            Log.i(TAG, "Inactive: no root, black layer")
            return
        }
        rootOff.value = true
        screenState.value = ScreenState.Off
        delay(flagSettleMs)
        when (val result = rootShell.run(RootCommand.Sleep)) {
            is Outcome.Ok -> Log.i(TAG, "Inactive: screen off with root")
            is Outcome.Err -> {
                rootOff.value = false
                Log.w(TAG, "Sleep failed (${result.failure}): black layer instead")
            }
        }
    }

    override suspend fun wake(): Unit = mutex.withLock {
        val wasRootOff = rootOff.value
        val wasOn = screenState.value == ScreenState.On
        rootOff.value = false
        screenState.value = ScreenState.On
        if (wasRootOff || !device.isInteractive()) {
            turnOnAndShow()
        }
        if (!wasOn) Log.i(TAG, "Active: screen on")
        Unit
    }

    /** Screen on with root if it is off, then `MainActivity` to the front. */
    private suspend fun turnOnAndShow() {
        if (!device.isInteractive() && rootGranted()) {
            val result = rootShell.run(RootCommand.Wake)
            if (result is Outcome.Err) Log.w(TAG, "Wake failed (${result.failure})")
        }
        device.bringAppToFront()
    }

    override fun setWindowBrightness(level: Float?) {
        overrideLevel.value = level?.coerceIn(SettingsLimits.BRIGHTNESS)
    }

    private suspend fun rootGranted(): Boolean {
        if (rootShell.status.value == RootStatus.Unknown) rootShell.probe()
        return rootShell.status.value == RootStatus.Granted
    }

    private companion object {
        const val TAG = "Screen"
    }
}
