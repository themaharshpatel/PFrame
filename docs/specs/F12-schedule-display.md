# F12 · Schedule and display (active hours, screen off, brightness)

**Wave 2. Depends on F11 (`RootShell` for sleep and wake, `DeviceMode`, `AlarmSetter`,
`LaunchReceiver`; use the fakes until merged). Owns `schedule`, `ScheduleModule`.**

Requirements covered: SCH-1, SCH-2, SCH-3, BOOT-5 (screen on/off side).

## 1. ScheduleService

- Pure functions `ActiveHours.isActive(settings.schedule, now): Boolean` and
  `ActiveHours.nextChange(settings.schedule, now): ZonedDateTime?`, public so F09 could show
  "Screen turns off at …". `schedule.enabled = false` means always active. Window rules:
  - A day's window starts that day; `end <= start` ends the next day, so `start == end` is
    24 hours (start 22:00, end 06:00 means active overnight).
  - A day with no window starts none, but the previous day's overnight window still runs
    into it (Fri 22:00–06:00 keeps Sat active until 06:00 even if Sat is off).
  - Touching windows are one span (no off-on at midnight).
  - Times inside a DST gap move forward by the gap; in an overlap the earlier offset is used.
  - `nextChange` looks 8 days ahead; no change within that horizon means `null` (never).
- `active: StateFlow<Boolean>` is recomputed on every `AppClock.ticks` minute and on
  settings change while the process runs.
- One `RTC_WAKEUP` alarm to `ScheduleReceiver` is kept at `min(nextChange, end of tap
  wake)`, through F11's `AlarmSetter` (exact when allowed, otherwise inexact: "may run a few
  minutes late", F09 Exact timing), so the change happens even when the screen is off and
  the CPU sleeps.
- `wakeForMinutes(5)` (SCH-2): active until now + 5 min, then back to the schedule. It never
  shortens a running wake.
- At process start: inactive → `sleep()`; active → nothing, except when started by the
  schedule alarm, which always calls `wake()`.

## 2. ScreenController

`RootScreenController` implements `ScreenController`. `sleep()` follows
`settings.schedule.inactiveMode` (the contract has no separate dim call). Root sleep and
wake are used only in frame mode with root (`keepOnWhileInactive`); otherwise Screen off is
the black layer.

| Transition | Screen off, frame mode with root | Screen off, otherwise (no root, or not frame mode) | Dimmed |
| --- | --- | --- | --- |
| becomes inactive | state `Off` is published (the window drops `FLAG_KEEP_SCREEN_ON`), then `RootCommand.Sleep` 300 ms later | state `Off`: a full black layer over the slideshow, window brightness 0.01, slideshow loop stopped | state `Dimmed(dimLevel)`: window brightness = `dimLevel`; slideshow keeps running |
| becomes active | `RootCommand.Wake`, bring `MainActivity` to front, restore brightness and keep-on flag | remove black layer, restore brightness, resume loop | restore brightness |
| tap while inactive | screen is off; the power button wakes the device and PFrame shows | tap anywhere: `wakeForMinutes(5)` | tap: `wakeForMinutes(5)` |

- If `Sleep` fails, the black layer is used. The black layer is shown for every `Off` (with
  root the screen is off anyway).
- `wake()` runs `RootCommand.Wake` (root) and brings `MainActivity` to the front whenever the
  screen is off, so a process killed during the night still turns the screen on at the
  window start. It is a no-op while the state is `On` and the screen is on. Bringing PFrame
  to the front is a broadcast of F11's `LaunchReceiver.intent(context, LaunchReason.Wake)`,
  so F11 picks the overlay or root path and logs it. Outside frame mode or without root,
  `Sleep` and `Wake` are never run and PFrame is never brought to the front.
- A mode or dim-level change while inactive applies `sleep()` again; switching Screen off
  (root) to Dimmed turns the screen on first.
- Power-button wake during inactive hours: a runtime `ACTION_SCREEN_ON` receiver
  (`screenOnEvents`, a not-exported receiver through `ContextCompat`); when inactive and the
  state is `Off`, it calls `wakeForMinutes(5)` (SCH-2), then the schedule sleeps again.
- `setWindowBrightness(level)` is an override used instead of the brightness setting while
  `On` (clamped 0.01..1; null clears it). Dimmed and the black layer win over it.

**Keep screen on.** `windowPlan(..., keepOnWhileInactive)` decides the flag:
`FLAG_KEEP_SCREEN_ON` is on while the slideshow is shown and the state is `On`. While `Off`
or `Dimmed` it stays on only in frame mode with root; otherwise it is dropped and the
device's own screen timeout applies (frame mode `On` without root included).

## 3. Brightness (SCH-3)

Brightness is set per window (`WindowManager.LayoutParams.screenBrightness`), which needs no
`WRITE_SETTINGS` permission and only applies while PFrame is in front.

- `System`: `BRIGHTNESS_OVERRIDE_NONE` (-1).
- `Manual(level)`: that level (0.01 to 1).
- `Auto` (P2, `schedule.AutoBrightness`): `SensorManager` light sensor, sampled every 2 s
  while in front, smoothed with an exponential moving average (alpha 0.2 on lux), mapped with
  `level = clamp(0.05 + 0.25 × log10(lux + 1), 0.05, 1)`, changes under 0.03 ignored.
  Unregister the sensor in `onStop`. Without a light sensor: system brightness and one log
  line "No light sensor".
- Dimmed mode and the black layer override any of these while inactive.

**For F05:** `@Composable schedule.BrightnessEffect(container)` is called once in the
slideshow screen. It reads `ScreenController.state` and the brightness setting, applies the
level to the current `Activity` window, and owns `FLAG_KEEP_SCREEN_ON` (section 2; cleared on
dispose, so keep-screen-on only applies while the slideshow shows). F05 never sets the flag
itself (or passes `manageKeepScreenOn = false` and follows `windowPlan(...).keepScreenOn`).
`schedule.InactiveBlackLayer(container.screenController)` goes above the slideshow and
overlays. Settings screens use system brightness (F09 previews Manual on its Schedule
group).

## 4. Tests

- `isActive` and `nextChange` table: normal window, overnight window, overnight into a day
  that is off, touching windows, empty day, `start == end`, disabled, DST days in
  Europe/London (2026-03-29 and 2026-10-25), using a fixed `AppClock`.
- Transition table with fake root (granted, missing), frame mode on and off, and each
  inactive mode; `windowPlan` keep-on rules.
- `wakeForMinutes` returns to inactive after 5 minutes and never shortens a wake.
- Alarm at `min(nextChange, end of wake)` through `AlarmSetter`.
- Auto brightness mapping and smoothing as pure functions.

## 5. On-device checks (needs frame)

No device was attached while building, so these are coded as above and checked on the frame:

| Check | How |
| --- | --- |
| Auto brightness curve | Brightness Auto in a dark and a lit room; tune the constants in `AutoBrightness` |
| `KEYCODE_SLEEP` turns the screen off once the flag is dropped | active hours ending in 2 minutes with Screen off |
| The `RTC_WAKEUP` alarm fires on time with the screen off on this Android Go build | the screen turns on at the next start; `adb shell dumpsys alarm` lists `dev.maharshpatel.pframe.schedule.CHANGE` |
| No keyguard on the frame | a power-button or `Wake` wake shows PFrame directly; if a lock screen appears, it needs a separate decision |
| The frame has a light sensor | `adb shell dumpsys sensorservice` |

- Active hours ending in 2 minutes with Screen off: the screen turns off; it turns on at the
  next start; the slideshow resumes.
- Dimmed: slideshow keeps running at the dim level; a tap brightens for 5 minutes.
- Without root (deny in the root manager): black layer at lowest brightness instead.
