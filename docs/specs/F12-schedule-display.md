# F12 · Schedule and display (active hours, screen off, brightness)

**Wave 2. Depends on F11 (`RootShell` for sleep and wake; use the fake until merged). Owns
`schedule`, `ScheduleModule`.**

Requirements covered: SCH-1, SCH-2, SCH-3, BOOT-5 (screen on/off side).

## 1. ScheduleService

- Pure function `isActive(settings.schedule, now): Boolean` and
  `nextChange(settings.schedule, now): ZonedDateTime?`. A window may cross midnight
  (start 22:00, end 06:00 means active overnight); a day with no window is inactive all day;
  `schedule.enabled = false` means always active.
- `active: StateFlow<Boolean>` recomputed at each `nextChange` and on settings change.
- Exact alarms (`setExactAndAllowWhileIdle`, `RTC_WAKEUP`) at each `nextChange`, so the
  change happens even when the screen is off and the CPU sleeps. Receiver `ScheduleReceiver`.
- `wakeForMinutes(5)` (SCH-2): active until now + 5 min, then back to the schedule.

## 2. ScreenController

| Transition | Inactive mode Screen off, root granted | Screen off, no root | Dimmed |
| --- | --- | --- | --- |
| becomes inactive | clear `FLAG_KEEP_SCREEN_ON`, `RootCommand.Sleep` | keep screen on, show a full black layer over the slideshow, window brightness 0.01, stop the slideshow loop | window brightness = `dimLevel`; slideshow keeps running |
| becomes active | `RootCommand.Wake`, bring `MainActivity` to front (F11 `LaunchReceiver`), restore brightness and keep-on flag | remove black layer, restore brightness, resume loop | restore brightness |
| tap while inactive | screen is off; the power button wakes the device and PFrame shows (no tap possible) | tap anywhere: `wakeForMinutes(5)` | tap: `wakeForMinutes(5)` |

- `state: StateFlow<ScreenState>` drives F05: `Off` with no root shows the black layer;
  `Dimmed(level)` sets brightness.
- After a power-button wake while the schedule says inactive, treat it as a 5-minute wake
  (SCH-2), then sleep again.

## 3. Brightness (SCH-3)

Brightness is set per window (`WindowManager.LayoutParams.screenBrightness`), which needs no
`WRITE_SETTINGS` permission and only applies while PFrame is in front.

- `System`: `BRIGHTNESS_OVERRIDE_NONE` (-1).
- `Manual(level)`: that level (0.01 to 1).
- `Auto` (P2): `SensorManager` light sensor, sampled every 2 s while in front, smoothed with
  an exponential moving average (alpha 0.2), mapped with
  `level = clamp(0.05 + 0.25 × log10(lux + 1), 0.05, 1)`, changes under 0.03 ignored
  (assumption: curve to tune on the frame). Unregister the sensor in `onStop`.
- Dimmed mode and the no-root black layer override any of these while inactive.

`@Composable BrightnessEffect()` reads `ScreenController.state` and the brightness setting and
applies the level to the current `Activity` window via `LocalActivity` (or
`LocalContext.findActivity()`); F05 calls it once inside the slideshow screen. Settings
screens use system brightness.

## 4. Tests

- `isActive` and `nextChange` table: normal window, overnight window, empty day, disabled,
  DST change day (Europe/London last Sunday of March) using a fixed `AppClock`.
- Transition table with fake root (granted, missing) and each inactive mode.
- `wakeForMinutes` returns to inactive after 5 minutes.
- Auto brightness mapping and smoothing as pure functions.

## 5. On-device checks

- Active hours ending in 2 minutes with Screen off: the screen turns off; it turns on at the
  next start; the slideshow resumes.
- Dimmed: slideshow keeps running at the dim level; a tap brightens for 5 minutes.
- Without root (deny in the root manager): black layer at lowest brightness instead.
