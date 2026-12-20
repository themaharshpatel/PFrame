package dev.maharshpatel.pframe.schedule

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.ScreenState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Applies F12's window plan ([windowPlan]) to the current activity's window while it is in
 * composition: window brightness (SCH-3, dim level, lowest level for the black layer) and
 * `FLAG_KEEP_SCREEN_ON` (BOOT-5; set while the slideshow is active, cleared when the screen
 * was turned off with root, and during inactive hours outside frame mode or without root so
 * a phone's own timeout applies). F05 calls this once inside the slideshow screen, so the
 * flag is never set on other screens. On dispose it restores the system
 * brightness and clears the keep-on flag, so settings screens use system brightness.
 *
 * @param container app dependencies (reads `screenController` and `settingsRepository`).
 * @param manageKeepScreenOn false if the caller manages `FLAG_KEEP_SCREEN_ON` itself.
 */
@Composable
fun BrightnessEffect(container: AppContainer, manageKeepScreenOn: Boolean = true) {
    BrightnessEffect(container.screenController, container.settingsRepository, manageKeepScreenOn)
}

/**
 * [BrightnessEffect] with explicit dependencies (for previews and tests).
 *
 * @param screenController screen state; extra signals are read when it is F12's [RootScreenController].
 * @param settingsRepository the brightness setting.
 * @param manageKeepScreenOn false if the caller manages `FLAG_KEEP_SCREEN_ON` itself.
 */
@Composable
fun BrightnessEffect(
    screenController: ScreenController,
    settingsRepository: SettingsRepository,
    manageKeepScreenOn: Boolean = true,
) {
    val activity = LocalActivity.current ?: return
    val state by screenController.state.collectAsStateWithLifecycle()
    val settings by settingsRepository.settings.collectAsStateWithLifecycle()
    val root = screenController as? RootScreenController
    val offByRoot by (root?.offByRoot ?: NO_ROOT_OFF).collectAsStateWithLifecycle()
    val override by (root?.brightnessOverride ?: NO_OVERRIDE).collectAsStateWithLifecycle()
    val keepOnWhileInactive by (root?.keepOnWhileInactive ?: KEEP_ON).collectAsStateWithLifecycle()
    val setting = settings.display.brightness
    val autoLevel = rememberAutoBrightnessLevel(enabled = setting == Brightness.Auto && state == ScreenState.On)
    val plan = windowPlan(state, offByRoot, setting, override, autoLevel, keepOnWhileInactive)

    DisposableEffect(activity, plan, manageKeepScreenOn) {
        applyToWindow(activity, plan.brightness, if (manageKeepScreenOn) plan.keepScreenOn else null)
        onDispose {
            applyToWindow(activity, SYSTEM_BRIGHTNESS, if (manageKeepScreenOn) false else null)
        }
    }
}

/**
 * Full-screen black layer while [ScreenController.state] is `Off` (F12 section 2). Without
 * root it is what the owner sees during inactive hours; with root the screen is off anyway.
 * It does not consume touches, so F05's tap handler still calls `wakeForMinutes(5)`.
 * F05 places it above the slideshow and overlays, and stops its loop while the state is `Off`.
 *
 * @param screenController screen state.
 * @param modifier layout modifier.
 */
@Composable
fun InactiveBlackLayer(screenController: ScreenController, modifier: Modifier = Modifier) {
    val state by screenController.state.collectAsStateWithLifecycle()
    if (state == ScreenState.Off) Box(modifier.fillMaxSize().background(Color.Black))
}

private val NO_ROOT_OFF: StateFlow<Boolean> = MutableStateFlow(false)
private val NO_OVERRIDE: StateFlow<Float?> = MutableStateFlow(null)
private val KEEP_ON: StateFlow<Boolean> = MutableStateFlow(true)

/** Sets the window brightness and, unless [keepScreenOn] is null, the keep-on flag. */
private fun applyToWindow(activity: Activity, brightness: Float, keepScreenOn: Boolean?) {
    val window = activity.window ?: return
    val attrs = window.attributes
    if (attrs.screenBrightness != brightness) {
        attrs.screenBrightness = brightness
        window.attributes = attrs
    }
    when (keepScreenOn) {
        true -> window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        false -> window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        null -> Unit
    }
}

/**
 * Auto brightness level from the light sensor while [enabled] and the activity is started
 * (F12 section 3): sampled every [AutoBrightness.SAMPLE_MS], smoothed and mapped by
 * [AutoBrightnessTracker]. The listener is registered in `onStart` and unregistered in
 * `onStop`. Null until the first sample, or when the device has no light sensor.
 */
@Composable
private fun rememberAutoBrightnessLevel(enabled: Boolean): Float? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var level by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(enabled, lifecycleOwner) {
        if (!enabled) {
            level = null
            return@LaunchedEffect
        }
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (sensorManager == null || sensor == null) {
            Log.w(TAG, "No light sensor: auto brightness uses the system brightness")
            return@LaunchedEffect
        }
        val tracker = AutoBrightnessTracker()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var latestLux: Float? = null
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    latestLux = event.values.firstOrNull()
                }

                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            }
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            try {
                while (true) {
                    latestLux?.let { lux -> tracker.onSample(lux)?.let { level = it } }
                    delay(AutoBrightness.SAMPLE_MS)
                }
            } finally {
                sensorManager.unregisterListener(listener)
            }
        }
    }
    return level
}

private const val TAG = "Brightness"
