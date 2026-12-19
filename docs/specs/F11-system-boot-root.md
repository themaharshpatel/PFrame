# F11 · Startup, root, Home app and restart

**Wave 1. Depends on F00 (and F01 for settings; use the fake until merged). Owns `system`,
`SystemModule`.**

Everything about how PFrame starts, stays running, uses root, and becomes or stops being
the Home app.

Requirements covered: BOOT-1 to BOOT-7, NAV-4 (Home chooser), NFR-13. Device traps from the
product spec apply to every command here.

## 1. Device rules (from the frame notes, never break these)

- Never disable or uninstall `com.waophoto.fota`.
- Never call `DevicePolicyManager` owner APIs, never become device owner, never create a
  work profile. No `dpm` commands.
- Do not use the wallpaper service.
- Every root command is one of the `RootCommand` entries below; no free-form shell strings.

## 2. RootShell

- Implementation `SuRootShell`: runs `su -c <command>` through `ProcessBuilder`, reads stdout
  and stderr, timeout 5 s (kill the process on timeout), on `Dispatchers.IO`, one at a time.
- `probe()`: runs `su -c id`; `uid=0` in output gives `Granted`; exit code non-zero or "denied"
  gives `Denied`; `su` not found gives `Missing`. Probed once at app start and from the
  settings "Grant" button. The first probe may show the root manager's prompt on screen.
- `RootCommand` (sealed, the full list):

| Command | Shell text | Used by |
| --- | --- | --- |
| `AllowOverlay` | `appops set dev.maharshpatel.pframe SYSTEM_ALERT_WINDOW allow` | section 3 |
| `GrantStorage` | `pm grant dev.maharshpatel.pframe android.permission.WRITE_EXTERNAL_STORAGE` and the READ one | F01 export |
| `StartApp` | `am start -n dev.maharshpatel.pframe/.app.MainActivity` | section 3 fallback |
| `SetHome(component)` | `cmd role add-role-holder android.app.role.HOME dev.maharshpatel.pframe 0`, fallback `cmd package set-home-activity <component>` | section 4 |
| `RestoreHome(component)` | same two forms with the previous package or component | section 4 |
| `Sleep` | `input keyevent KEYCODE_SLEEP` | F12 |
| `Wake` | `input keyevent KEYCODE_WAKEUP` | F12 |
| `WhitelistDoze` | `dumpsys deviceidle whitelist +dev.maharshpatel.pframe` | section 5 |

The exact `cmd role` and `cmd package set-home-activity` syntax on this Android 10 build is
an assumption: run `adb shell cmd role` and `adb shell cmd package` once on the frame, read
the help text, and record the working forms in `docs/DECISIONS.md` before coding section 4.

## 3. Autostart after boot (BOOT-1, BOOT-2)

Android 10 blocks activity starts from the background unless the app has
`SYSTEM_ALERT_WINDOW` granted, among other exceptions
([background activity starts](https://developer.android.com/guide/components/activities/background-starts)).
So:

1. At first app start (and from the Root "Grant" button), if root is `Granted`, run
   `AllowOverlay`. Without root, settings show "Allow display over other apps" with a button
   to `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` for this package.
2. `BootReceiver` (manifest, `BOOT_COMPLETED`, `exported=true` with the system permission
   check, `directBootAware=false`): if `startOnBoot` and not Home (when PFrame is Home,
   Android opens it itself), schedule an `AlarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, now + bootDelaySec)`
   with a broadcast `PendingIntent` to `LaunchReceiver`.
3. `LaunchReceiver` starts `MainActivity` with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_REORDER_TO_FRONT`.
   If `Settings.canDrawOverlays()` is false and root is granted, use `RootCommand.StartApp`
   instead. Log which path was used.
4. Delay 0 means start at once from `BootReceiver`.
5. Reading settings in a receiver: use `goAsync()` and read the DataStore once with a 5 s
   timeout; on timeout use the defaults (start after 5 s).

## 4. Use as Home app (BOOT-7, BOOT-3)

`AndroidHomeRole` implements `HomeRole`:

- `enable()`:
  1. Remember the current Home: `packageManager.resolveActivity(Intent(ACTION_MAIN).addCategory(CATEGORY_HOME), MATCH_DEFAULT_ONLY)`;
     if it is not PFrame and not the system's resolver/chooser activity, save it to
     `system.previousHome`.
  2. Enable the `HomeAlias` activity-alias (`setComponentEnabledSetting(ENABLED, DONT_KILL_APP)`).
  3. With root: `RootCommand.SetHome`. Check by resolving the HOME intent again; it must now
     resolve to PFrame. Without root (or if the check fails): `openHomeChooser()` and tell the
     owner to pick PFrame and "Always".
  4. Save `useAsHome = true` only when the check passes (or after the chooser, on the next
     resume, if the check passes).
- `disable()`:
  1. With root and a saved `previousHome`: `RootCommand.RestoreHome(previousHome)`.
  2. Disable `HomeAlias`. Android then has to pick another Home; if none is the default, the
     chooser appears on the next Home press, which is acceptable.
  3. Without root: open the chooser so the owner picks the old Home.
  4. Save `useAsHome = false`.
- `openHomeChooser()`: `Intent(Settings.ACTION_HOME_SETTINGS)`; if that activity does not
  exist on this build, fall back to `Settings.ACTION_SETTINGS`.
- While Home: pressing Home brings `MainActivity` to the slideshow (`onNewIntent` with
  `CATEGORY_HOME` navigates to `slideshow` and closes settings). Back on the slideshow does
  nothing when Home (no exit by Back).
- Lockout protection: Settings always has "Open Android Settings" and "Exit" opens Android
  Settings when Home.

When not Home (BOOT-3), pressing Home simply leaves the app; no code needed. Back on the
slideshow when not Home also does nothing (the frame has no visible nav bar in immersive
mode; this avoids accidental exits).

## 5. Restart after crash or kill (BOOT-4)

Two parts, both only when `restartAfterCrash` and `startOnBoot` are on and the owner did not
exit on purpose:

- **Crash**: `Thread.setDefaultUncaughtExceptionHandler` logs the stack trace (redacted),
  schedules `LaunchReceiver` 5 s later with `AlarmManager`, then calls the previous handler.
- **Kill** (low-memory killer, force stop by the system): a heartbeat. While the slideshow is
  in front, every 20 s set (replace) an alarm 30 s ahead that fires `LaunchReceiver`. If the
  process dies, the last alarm fires within 30 s and reopens the app. `onStop` caused by the
  owner (Home press when not Home, Exit) cancels the alarm and sets the "exited on purpose"
  flag; the flag clears on the next start.
- Run `WhitelistDoze` once with root so alarms and network are not deferred
  (assumption: helpful on Android Go; harmless if not).
- An app that a user force-stops from Android Settings gets no alarms; that counts as "on
  purpose".
- Crash loop guard: if 3 restarts happen within 5 minutes, stop restarting and log it.

## 6. Settings status lines

- Root: Granted / Denied / Not available.
- Autostart readiness: "Ready" when overlay permission is granted (or root can start the app),
  else "Needs Display over other apps" with a button.
- Home: "PFrame is the Home app" or "Home app: <label of current Home>".

## 7. Tests

- `RootCommand` text table (exact strings).
- `SuRootShell` with a fake process factory: granted, denied, missing, timeout.
- BootReceiver logic as a pure function: (startOnBoot, isHome, delay) to action.
- HomeRole with fake package manager and fake root: enable saves previous Home and verifies;
  failure falls back to chooser; disable restores the previous one.
- Heartbeat: scheduled while in front, cancelled on purposeful exit; crash loop guard.

## 8. On-device checks

- Power cycle with autostart on: current Home appears, slideshow opens about 5 s later.
- Delay 0 and 30 s behave as set; autostart off: no launch.
- Use as Home on: reboot shows the slideshow first; Home press returns to it; off: previous
  Home is back.
- `adb shell am kill` is not enough on a foreground app; use
  `adb shell su -c "kill -9 $(pidof dev.maharshpatel.pframe)"`: app reopens within 30 s.
- A thrown test exception from a hidden debug menu (debug builds only) restarts in about 5 s.
