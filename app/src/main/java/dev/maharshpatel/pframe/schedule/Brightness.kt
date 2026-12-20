package dev.maharshpatel.pframe.schedule

import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.SettingsLimits
import kotlin.math.abs
import kotlin.math.log10

/**
 * Auto brightness (F12 section 3, SCH-3 P2) as pure functions.
 *
 * Curve and smoothing are an **assumption to tune on the frame**:
 * `level = clamp(0.05 + 0.25 × log10(lux + 1), 0.05, 1)`, exponential moving average of lux
 * with [ALPHA], changes under [MIN_CHANGE] ignored, one sample every [SAMPLE_MS].
 */
object AutoBrightness {

    /** Smoothing factor of the exponential moving average. */
    const val ALPHA = 0.2f

    /** Level changes smaller than this are not applied. */
    const val MIN_CHANGE = 0.03f

    /** Sensor sampling period while PFrame is in front. */
    const val SAMPLE_MS = 2_000L

    /** Lowest level the curve gives. */
    const val MIN_LEVEL = 0.05f

    /** Maps a (smoothed) lux value to a window brightness 0.05..1. */
    fun levelForLux(lux: Float): Float =
        (MIN_LEVEL + 0.25f * log10(lux.coerceAtLeast(0f) + 1f)).coerceIn(MIN_LEVEL, 1f)

    /** One step of the moving average: [sample] alone when there is no [previous] value. */
    fun smooth(previous: Float?, sample: Float, alpha: Float = ALPHA): Float =
        if (previous == null) sample else previous + alpha * (sample - previous)
}

/**
 * Turns raw lux samples into levels to apply: smooths with [AutoBrightness.smooth], maps
 * with [AutoBrightness.levelForLux] and drops changes under [AutoBrightness.MIN_CHANGE].
 */
class AutoBrightnessTracker {

    private var smoothedLux: Float? = null
    private var applied: Float? = null

    /** Feeds one lux sample; returns the new level to apply, or null to keep the current one. */
    fun onSample(lux: Float): Float? {
        val smoothed = AutoBrightness.smooth(smoothedLux, lux)
        smoothedLux = smoothed
        val level = AutoBrightness.levelForLux(smoothed)
        val last = applied
        if (last != null && abs(level - last) < AutoBrightness.MIN_CHANGE) return null
        applied = level
        return level
    }
}

/**
 * What PFrame's window should do (F12 sections 2 and 3).
 *
 * @property brightness `WindowManager.LayoutParams.screenBrightness`: 0.01..1, or
 *   [SYSTEM_BRIGHTNESS] (-1, `BRIGHTNESS_OVERRIDE_NONE`).
 * @property keepScreenOn whether `FLAG_KEEP_SCREEN_ON` is set.
 * @property blackLayer whether the slideshow shows the full black layer and stops its loop.
 */
data class WindowPlan(val brightness: Float, val keepScreenOn: Boolean, val blackLayer: Boolean)

/** `WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE`. */
const val SYSTEM_BRIGHTNESS = -1f

/** Lowest window brightness PFrame uses (black layer without root). */
const val LOWEST_BRIGHTNESS = 0.01f

/**
 * The window plan for a screen [state].
 *
 * - `Off` by root: keep-on flag cleared (the screen is off; a power-button wake shows black
 *   until the 5-minute wake turns the state back to `On`).
 * - `Off` without root (or root `Sleep` failed): black layer, lowest brightness; the screen
 *   is kept on only in frame mode with root.
 * - `Dimmed(level)`: the dim level; the slideshow keeps running.
 * - `On`: [override] (from `ScreenController.setWindowBrightness`) if set, else the
 *   [setting]: System → -1, Manual → its level, Auto → [autoLevel] (-1 until the sensor has
 *   given a value, or when there is no light sensor).
 *
 * Outside frame mode or without root ([keepOnWhileInactive] false), `Off` and `Dimmed` drop
 * the keep-on flag, so the device's own screen timeout applies during inactive hours.
 *
 * @param offByRoot the screen was turned off with root (`RootCommand.Sleep`).
 * @param keepOnWhileInactive keep the screen on during inactive hours (frame mode with root).
 */
fun windowPlan(
    state: ScreenState,
    offByRoot: Boolean,
    setting: Brightness,
    override: Float?,
    autoLevel: Float?,
    keepOnWhileInactive: Boolean = true,
): WindowPlan = when (state) {
    ScreenState.Off -> WindowPlan(LOWEST_BRIGHTNESS, keepScreenOn = !offByRoot && keepOnWhileInactive, blackLayer = true)
    is ScreenState.Dimmed -> WindowPlan(
        state.level.coerceIn(SettingsLimits.DIM_LEVEL),
        keepScreenOn = keepOnWhileInactive,
        blackLayer = false,
    )
    ScreenState.On -> {
        val level = override?.coerceIn(SettingsLimits.BRIGHTNESS) ?: when (setting) {
            Brightness.System -> SYSTEM_BRIGHTNESS
            is Brightness.Manual -> setting.level.coerceIn(SettingsLimits.BRIGHTNESS)
            Brightness.Auto -> autoLevel ?: SYSTEM_BRIGHTNESS
        }
        WindowPlan(level, keepScreenOn = true, blackLayer = false)
    }
}
