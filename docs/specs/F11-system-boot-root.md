# F11 · Startup, root, Home app and restart

**Wave 1. Depends on F00 (and F01 for settings; use the fake until merged). Owns `system`,
`SystemModule`.**

Everything about how PFrame starts, stays running, uses root, and becomes or stops being
the Home app, plus frame mode (`DeviceMode`) and the shared alarm helper.

Requirements covered: BOOT-1 to BOOT-7, NAV-4 (Home chooser), NFR-13. Device traps from the
product spec apply to every command here.

## 1. Device rules (from the frame notes, never break these)

- Never disable or uninstall `com.waophoto.fota`.
- Never call `DevicePolicyManager` owner APIs, never become device owner, never create a
  work profile. No `dpm` commands.
- Do not use the wallpaper service.
- Every root command is one of the `RootCommand` entries below; no free-form shell strings.

## 2. RootShell

- Implementation `SuRootShell`: runs `su -c <command>` (Magisk/SuperSU style, tried first)
  through `ProcessBuilder`. The frame uses the AOSP/toybox `su` (`su [WHO [COMMAND...]]`, where
  `su -c id` fails with `invalid uid/gid '-c'`), confirmed on the frame 2026-12-20. When the
  `-c` form exits non-zero with "invalid uid/gid", the shell retries as
  `su 0 sh -c <command>` (text is one argv element); if that works it is used for every later
  command with no re-probing. A real denial never falls back. Reads stdout
  and stderr, timeout 5 s (kill the process on timeout), on `Dispatchers.IO`, one at a time.
- `probe()`: runs `su -c id`; `uid=0` in output gives `Granted`; exit code non-zero or "denied"
  gives `Denied`; `su` not found gives `Missing`; a probe timeout (for example the root
  manager prompt was not answered) gives `Denied`. Probed at app start and from the settings
  "Grant" button. The first probe may show the root manager's prompt on screen.
- `run` probes first when the status is still `Unknown`. Command timeout gives
  `Err(Timeout)`; a non-zero exit gives `Err(Unknown(RootCommandException))`.
- The last probe result is saved in `SharedPreferences` file `pframe_system`
  (`lastRootStatus`) for frame mode (section 6).
- `RootCommand` (sealed, the full list), mapped by `RootCommandText(steps, fallback)`:

| Command | Shell text | Used by |
| --- | --- | --- |
| `AllowOverlay` | `appops set dev.maharshpatel.pframe SYSTEM_ALERT_WINDOW allow` | section 3 |
| `GrantStorage` | two steps: `pm grant dev.maharshpatel.pframe android.permission.WRITE_EXTERNAL_STORAGE`, then the READ one | F01 export |
| `StartApp` | `am start -n dev.maharshpatel.pframe/.app.MainActivity` | section 3 fallback |
| `SetHome(component)` | `cmd role add-role-holder android.app.role.HOME <package> 0` (the trailing `0` is the FLAGS argument on Android 10); on a non-zero exit, `cmd package set-home-activity <component>` with `dev.maharshpatel.pframe/.app.HomeAlias` | section 4 |
| `RestoreHome(component)` | the same two forms: the previous package with `cmd role`, the previous component with the fallback | section 4 |
| `Sleep` | `input keyevent KEYCODE_SLEEP` | F12 |
| `Wake` | `input keyevent KEYCODE_WAKEUP` | F12 |
| `WhitelistDoze` | `dumpsys deviceidle whitelist +dev.maharshpatel.pframe` | section 5 |

Components must match `[A-Za-z0-9_.]+(/[A-Za-z0-9_.]+)?`, so no shell syntax can reach
`su -c`; others are refused.

## 3. Autostart after boot (BOOT-1, BOOT-2)

Android 10 blocks activity starts from the background unless the app has
`SYSTEM_ALERT_WINDOW` granted, among other exceptions
([background activity starts](https://developer.android.com/guide/components/activities/background-starts)).
So:

1. At app start (and from the Root "Grant" button), if root is `Granted` and
   `Settings.canDrawOverlays()` is false, run `AllowOverlay`. Without root, settings show
   "Allow display over other apps" with a button to `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`
   for this package. Root start actions (`AllowOverlay`, `WhitelistDoze`) run whenever root
   is granted, also with frame mode `Off`: they only make the app more reliable.
2. `BootReceiver` (manifest, `BOOT_COMPLETED`, `exported=true` with the system permission
   check, `directBootAware=false`) decides with the pure
   `bootAction(settings, root, lastRoot, isHome)`: only in frame mode, if `startOnBoot` and
   not Home (when PFrame is Home, Android opens it itself), it sets an
   `ELAPSED_REALTIME_WAKEUP` alarm at `now + bootDelaySec` through `AlarmSetter` (section 7)
   with a broadcast `PendingIntent` to `LaunchReceiver`.
3. `LaunchReceiver` starts `MainActivity` with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_REORDER_TO_FRONT`
   through `AppLauncher`. If `Settings.canDrawOverlays()` is false and root is granted, it
   uses `RootCommand.StartApp` instead. It logs which path was used.
   `LaunchReceiver.intent(context, reason)` with `LaunchReason` (`Boot`, `Crash`,
   `Heartbeat`, `Wake`) is also how F12 brings PFrame to the front at the end of inactive
   hours.
4. Delay 0 means start at once from `BootReceiver`.
5. Receivers read settings with `goAsync()`, once, with a 5 s timeout; on timeout they use
   the defaults (start after 5 s). They decide from the loaded settings, not from
   `DeviceMode.frameModeActive`, which in a fresh process may still be built from defaults.

**Background starts on Android 14+** (phones and tablets; these paths only run in frame
mode): `AppLauncher.startActivity` starts `MainActivity` through an activity
`PendingIntent` created with the creator opt-in (Android 15+) and sent with the sender
opt-in (Android 14+), `MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS` on 16+ and `ALLOWED`
before; it falls back to `startActivity` if the PendingIntent is cancelled. Below Android 14
(the frame) it is plain `startActivity`. The alarm PendingIntents stay broadcasts to
`LaunchReceiver` (there is no opt-in for alarm broadcasts); the exemption that matters is
still "display over other apps".

## 4. Use as Home app (BOOT-7, BOOT-3)

`AndroidHomeRole` implements `HomeRole`:

- `enable()`:
  0. Outside frame mode it returns `Err(Failure.Unknown(IllegalStateException("Not in frame mode")))`
     without touching the alias or root (F09 hides the switch then).
  1. Remember the current Home: `packageManager.resolveActivity(Intent(ACTION_MAIN).addCategory(CATEGORY_HOME), MATCH_DEFAULT_ONLY)`;
     if it is not PFrame and not a resolver (package `android`, or a class ending in
     `ResolverActivity`, `ChooserActivity` or `FallbackHome`, Settings' boot-time Home),
     save it to `system.previousHome`.
  2. Enable the `HomeAlias` activity-alias (`setComponentEnabledSetting(ENABLED, DONT_KILL_APP)`).
  3. With root: `RootCommand.SetHome`, then resolve the HOME intent again; it must now
     resolve to PFrame. Without root, or if the check fails: `openHomeChooser()` and tell the
     owner to "Pick PFrame, then Always".
  4. Returns `Ok` and saves `useAsHome = true` only when the check passes. Otherwise it
     returns `Err` (`RootUnavailable` without root). After the chooser, `isHome()` finishes
     the job: when a chooser fallback is pending and `isHome()` sees PFrame, it saves
     `useAsHome = true`. F09 calls `isHome()` on every resume.
- `disable()` (always works, also outside frame mode):
  1. With root and a saved `previousHome`: `RootCommand.RestoreHome(previousHome)`.
  2. Disable `HomeAlias`. Android then has to pick another Home; if none is the default, the
     chooser appears on the next Home press, which is acceptable.
  3. Without root, or when root failed to restore a saved previous Home: open the chooser so
     the owner picks the old Home. With root and no saved previous Home it only disables the
     alias.
  4. Save `useAsHome = false`.
- `openHomeChooser()`: `Intent(Settings.ACTION_HOME_SETTINGS)`; if that activity does not
  exist on this build, fall back to `Settings.ACTION_SETTINGS`. It marks "left on purpose"
  through the watchdog, so the heartbeat does not pull PFrame back over the chooser.
- If PFrame is Home when frame mode turns off, it stays Home and a warning is logged
  (`watchFrameMode`, started by `SystemModule`).
- While Home: pressing Home brings `MainActivity` to the slideshow (`onNewIntent` with
  `CATEGORY_HOME` navigates to `slideshow` and closes settings). Back on the slideshow does
  nothing (F00).
- Lockout protection: Settings always has "Open Android Settings", Open Home chooser stays
  visible while PFrame is Home, and "Exit" opens Android Settings when Home.

When not Home (BOOT-3), pressing Home simply leaves the app; no code needed. Back on the
slideshow also does nothing (OQ-4: the frame has no visible nav bar in immersive mode; this
avoids accidental exits).

## 5. Restart after crash or kill (BOOT-4)

`AndroidAppWatchdog` implements `AppWatchdog`. Restarts are enabled (`restartEnabled`) only
in frame mode with `restartAfterCrash` and `startOnBoot` on, and when the owner did not exit
on purpose. Outside frame mode there is no heartbeat alarm and no crash restart,
`onUserLeaveHint` does nothing, and `shouldLaunch` refuses every reason, `Boot` and `Wake`
included. In frame mode `Boot`, `Wake` and restarts wait (5 s at most) for settings.

- **Crash**: `Thread.setDefaultUncaughtExceptionHandler` logs the stack trace (redacted),
  flushes the log file (1 s max), schedules `LaunchReceiver` 5 s later, then calls the
  previous handler.
- **Kill** (low-memory killer, force stop by the system): a heartbeat. While `MainActivity`
  is visible (the watchdog is told about the activity, not the route, so this includes
  settings screens), every 20 s set (replace) an alarm 30 s ahead that fires
  `LaunchReceiver`. If the process dies, the last alarm fires within 30 s and reopens the
  app.
- When the activity stops without leaving on purpose, the heartbeat stops renewing but the
  last alarm stays. A heartbeat alarm that fires in a process that has already shown the
  activity is ignored (the process was not killed); in a fresh process it restarts the app.
  This avoids reopening PFrame over Android Settings or while F12 has the screen off (F12's
  root `Sleep` stops the activity; the last alarm is then ignored, and if the process died
  first, the new process sees inactive hours and sleeps again).
- **Leaving on purpose**: `exitOnPurpose()` (Exit, Android Settings, overlay permission,
  Home chooser, exact alarm screen, document pickers; F09) and a Home press when not Home
  (`onUserLeaveHint`) cancel the alarm and set the "exited on purpose" flag. Showing PFrame
  again clears it.
- Run `WhitelistDoze` once with root after the first success (flag in `SharedPreferences`)
  so alarms and network are not deferred on Android Go.
- An app that a user force-stops from Android Settings gets no alarms; that counts as "on
  purpose".
- **Crash loop guard**: 3 restarts (crash or kill) within 5 minutes are allowed; the 4th
  trips the guard, which then stays tripped (no restart every 5 minutes) until boot or until
  the owner opens the app themselves (activity shown in a process not started by a restart).
  History lives in `SharedPreferences` file `pframe_system`, written with `commit` because
  the process may die right after.
- `SystemActions.throwTestCrash` (debug menu) is a no-op in release.

## 6. Frame mode (`DeviceMode`)

`system.AndroidDeviceMode` implements `DeviceMode`:

- `frameModeActive`: one rule, `system.FrameModeRule.isActive(mode, root, lastRoot)`, used
  by `AndroidDeviceMode`, `BootReceiver` and the watchdog: `On`, or `Auto` with root
  `Granted`. While root is `Unknown` in this process (before the probe, for example in a
  receiver), `Auto` uses the saved `lastRootStatus`. `FrameModeGate.isActiveProbing` probes
  root once when `Auto` has nothing to go on (never probed and never saved, for example the
  first boot after an update from a build without the saved status), so the frame keeps
  restarting then too.
- `exactAlarmsAllowed`: `AlarmManager.canScheduleExactAlarms()` on Android 12+, true below.
  `refresh()` reads it again; `MainActivity.onResume` calls it.

The frame has root and Android 10, so it is in frame mode, exact alarms are always allowed,
and none of the Android 14+ launch code runs.

## 7. Alarms (`AlarmSetter`)

One `system.AlarmSetter` per process (`SystemModule.alarmSetter`), used by F11's launch
alarms, F12's schedule alarm and F03's midnight alarm:

- Exact (`setExactAndAllowWhileIdle`) when `DeviceMode.exactAlarmsAllowed` and, on API 31+,
  `canScheduleExactAlarms()`; otherwise, or on `SecurityException`,
  `setAndAllowWhileIdle`. It never throws.
- It remembers pending alarms by key, and `rescheduleAll()` sets those not yet due again (as
  exact).
- Reschedule on grant: the manifest receiver `ExactAlarmPermissionReceiver` for
  `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (exported, as the system sends it;
  the action is protected and the receiver ignores others) calls `deviceMode.refresh()` and
  `rescheduleAll()`. `SystemModule.onAppStart` also reschedules whenever
  `exactAlarmsAllowed` turns from false to true. Both may run for one grant; setting an
  alarm again is harmless.

## 8. Settings status lines

Offered to F09 as `SystemStatus` and `SystemActions` (`grantRoot`, `canDrawOverlays`,
`overlaySettingsIntent`, `throwTestCrash`):

- Root: Granted / Denied / Not available.
- Autostart readiness: "Ready" when overlay permission is granted (or root can start the app),
  else "Needs Display over other apps" with a button.
- Home: "PFrame is the Home app" or "Home app: <label of current Home>".

## 9. Tests

- `RootCommand` text table (exact strings); component validation.
- `SuRootShell` with a fake process factory: granted, denied, missing, timeout.
- `bootAction` as a pure function: (settings, root, last root, isHome) to action.
- HomeRole with fake package manager and fake root: enable saves previous Home and verifies;
  failure falls back to chooser; `isHome()` saves after the chooser; disable restores the
  previous one; enable outside frame mode is refused.
- Watchdog: heartbeat scheduled while in front, cancelled on purposeful exit; a heartbeat in
  a live process is ignored; crash loop guard; outside frame mode nothing restarts.
- `DeviceModeTest` and `KioskGatingTest`: frame mode rule with saved root status.
- `AlarmSetterTest`: exact when allowed, inexact otherwise and on `SecurityException`,
  `rescheduleAll`. `BackgroundStartTest`: the PendingIntent path on 14+, plain start below.
  Alarm and launch tests run at SDK 29 and 37.

## 10. On-device checks (needs frame)

No device was attached while building, so these are coded as above and checked on the frame:

| Check | How |
| --- | --- |
| `cmd role` syntax on this Android 10 build | `adb shell cmd role` help text; then `su -c` it and `adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME` |
| `cmd package set-home-activity` syntax | `adb shell cmd package` help text |
| `dumpsys deviceidle whitelist` helps alarms on Android Go | `adb shell dumpsys deviceidle whitelist` lists the package; kill test below |
| `appops set … SYSTEM_ALERT_WINDOW allow` grants background starts | power-cycle test below |
| `su -c id` prints `uid=0` with the frame's root manager | settings Root line shows Granted |

- Power cycle with autostart on: current Home appears, slideshow opens about 5 s later.
- Delay 0 and 30 s behave as set; autostart off: no launch.
- Use as Home on: reboot shows the slideshow first; Home press returns to it; off: previous
  Home is back.
- `adb shell am kill` is not enough on a foreground app; use
  `adb shell su -c "kill -9 $(pidof dev.maharshpatel.pframe)"`: app reopens within 30 s.
- A thrown test exception from the debug menu (debug builds only) restarts in about 5 s.
