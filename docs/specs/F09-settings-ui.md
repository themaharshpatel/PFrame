# F09 · Settings screens and log viewer

**Wave 3. Depends on F01, F10, F11, F12 (and F07's location screen). Can start on fakes after
F00. Owns `settings`.**

The screen the owner reaches by swiping down. Every setting in the product spec catalog,
in the same groups and order.

Requirements covered: the "Changing settings" journey, NAV-4, BOOT-2, BOOT-6 (status line),
BOOT-7 (switch), CON-8 (buttons), NFR-12 (viewer), and the UI for every catalog row.

## 1. Layout

- Medium and Expanded windows (the frame): two panes. Left a list of groups (280 dp wide,
  scrolling, so all groups are reachable on a phone on its side), right the selected group's
  settings, scrolling. Top bar: "Settings" and a Close button (top right, 56 dp).
- Compact windows (phones held upright): one column. The list of groups is full width;
  tapping one opens its page with a back arrow and the group's title. System Back (Compose
  `BackHandler`, so predictive back works) returns to the list; Back on the list leaves
  settings. The page state is `SettingsUiState.groupOpen` (`selectGroup`, `closeGroup`).
- Groups in this order: Server, Photos, Slideshow, Overlays, Weather, Schedule, System, About.
- The screen has no `Surface`, so `SettingsContent` provides `onBackground` as the content
  colour and every text sets a colour (no black text on the black background).
- The slideshow stays paused underneath (F05 stops its loop on navigation).
- Back or Close returns to `slideshow`.

## 2. Editing model

- `SettingsViewModel` holds a **draft** copy of `Settings`. Controls edit the draft.
- Leaving settings (Back, Close) applies `SettingsDraft.merge(current, draft, server)` inside
  one `update`, in `appScope` so the write finishes although navigation happens at once.
  Fields other screens save while settings are open keep their stored value:
  `weather.place` (the location screen saves at once) and `system.useAsHome`,
  `previousHome`, `setupHintShown` (F11 and setup).
- **Server change** = normalised URL, trimmed API key or headers (blank rows dropped) differ
  from the stored ones; `photos.example.com/` and `https://photos.example.com` are no change.
  On leave with a server change, the draft is first validated with F01's `ServerUrl` and
  `HeaderNames` (a header with a name needs a value, "Value needed"; the API key must not be
  empty), then Test connection runs in a dialog with F08's checklist. A validation failure or
  a failed test offers "Fix" (stay; on Compact it opens the Server page) or "Discard server
  changes" (apply the rest). A server that already passed Test connection in this session is
  not tested again. A passed test stores the normalised server with `isConfigured = true`.
- Instant-apply exceptions (applied when changed, because the owner expects them at once):
  brightness (the slider updates the draft while dragging and stores on release; mode
  changes store at once), Dedicated frame mode, Use as Home app, Start on boot, Clear cache,
  export and import.
- While the Schedule group shows Manual brightness, the settings window itself uses that
  level so the owner sees it (system brightness otherwise; F12's `BrightnessEffect` runs
  only on the slideshow).
- An invalid weather API URL (not `https://` with a host) is shown as an error and the
  stored URL is kept when applying.

## 3. Controls per group

Every row of the product spec catalog maps to one control:

| Group | Rows (control) |
| --- | --- |
| Server | Server URL (text), API key (masked text), Custom headers (header editor with F08's rules; on Compact the value field sits under the name), Test connection (button + F08's checklist lines), Run setup again (button: applies the rest of the draft and opens setup) |
| Photos | F10 stateful `SourcesPanel` (includes "Skip photos of people hidden in Immich", F10); Date range (off / last N days with a number field / between two dates with date pickers, either end clearable); Minimum rating (off, 1 to 5 stars); Order (Shuffle, Newest first); Refresh every (6, 12, 24 h); "Refresh now" button with pool state line |
| Slideshow | Interval (slider 10 s to 10 min, steps 10, 15, 20, 30, 45 s, 1, 2, 3, 5, 10 min); Transition (Crossfade, Slide, None); Transition length (slider 0.5 to 5 s, step 0.5); Fit mode ("Fit + blur", "Fill + crop"); Blur strength (Light, Medium, Strong; hint "Only for Fit + blur", disabled for Fill + crop); Split view for portraits (switch) |
| Overlays | Clock (switch) + 12/24 h; Date format (choice of 5 patterns: `EEE, d MMM`, `EEEE, d MMMM`, `d/M/yyyy`, `M/d/yyyy`, `yyyy-MM-dd`; each row is radio, example such as "Sun, 20 Dec", then the pattern in small muted text, left-aligned); Weather (switch); Photo date, place, people, description (4 switches); Clock corner, Info corner (a 2×2 corner picker each); Style (None, Solid, Blur); Text size (Small, Medium, Large); Text colour (White, Auto; catalog id `text_color`); a live preview card at 30 % scale |
| Weather | Location (current place and coordinates, "Change" opens `settings/location`); Units (Metric, Imperial); Weather API URL (text, with "Reset to Open-Meteo" and a note that a custom URL must accept the same query parameters) |
| Schedule | Active hours (switch; when on, 7 rows Mon to Sun, each with on/off and start and end time pickers, the times on a line under the day on Compact; "Copy Monday to all"); Inactive mode (Screen off, Dimmed); Dim level (slider, 1 % steps); Brightness (System, Manual slider with its percent beside it, Auto); Exact timing (section 4) |
| System | Dedicated frame mode (first row, section 4); Start on boot (switch); Autostart readiness (status line with the overlay button, F11 section 8); Boot delay (slider 0 to 60 s, 5 s steps); Restart after crash (switch); Use as Home app (switch, section 4); Root status (section 4); Cache size (slider 100, 250, 500, 1000, 1500, 2000, 3000, 4096 MB, "applies after restart"; current use); Clear cache (button); Open Android Settings; Open Home chooser; Export settings, Import settings (section 4); View log; Exit PFrame; Test crash (debug builds only) |
| About | App version (versionName + versionCode), Immich server version (from the last successful Test connection in this session, nothing stores it; before that "Run Test connection to see it"), device ID (`Settings.Secure.ANDROID_ID`), open-source licences: AndroidX, Compose, Material 3, Room, DataStore, WorkManager, Kotlin and kotlinx, Coil, OkHttp and Retrofit (Apache 2.0), Open-Meteo data (CC BY 4.0), `overlays_icons_license` and "Outfit font, SIL Open Font License 1.1" (`overlays_clock_font_license`) |

Controls:
- Sliders (`SliderRow`) use the `SliderState` overload with a custom thumb
  (`SliderDefaults.Thumb` plus a bubble that takes no layout space) that shows the row's
  value text while pressed or dragged; the value on the right stays. A stored value between
  steps shows the nearest step and changes only when moved.
- Choices (`Segmented`, `ChoiceRow`) use F10's `pickers.SegmentedChoice`: equal-width
  segments filling the row, labels on one line; when the segments cannot hold the widest
  label (label + 60 dp), a full-width dropdown with the selected label. Every choice on the
  frame fits, so the frame stays segmented.
- Rows that show only in some modes (section 4) are listed in `SettingsCatalog` like the
  rest, except Exact timing, which exists only on Android 12+ (the catalog test runs on
  Android 10).

## 4. System actions (NAV-4, BOOT-6, BOOT-7)

- **Leaving the app on purpose:** Open Android Settings, the overlay permission screen, the
  Home chooser, the exact alarm screen and the export/import document pickers all call
  `watchdog.exitOnPurpose()` first, so F11's heartbeat does not pull PFrame back over them.
- Open Android Settings: `startActivity(Intent(Settings.ACTION_SETTINGS))`.
- Open Home chooser: `HomeRole.openHomeChooser()` (F11).
- **Dedicated frame mode:** Auto / On / Off bound to `system.frameMode`, applied at once so
  `DeviceMode`, the landscape lock and the rows follow without leaving settings. The hint
  says whether it is active now (`DeviceMode.frameModeActive`) and, for Auto, that root
  turns it on.
  - Kiosk rows (Start on boot, Autostart readiness, Boot delay, Restart after crash, Use as
    Home app) show only while frame mode is active. Open Home chooser shows while frame mode
    is active or PFrame is the Home app (the way out must stay reachable).
  - The Root row shows when root is `Granted`, or when frame mode is `On` without root
    (with Grant). In Auto or Off without root it is hidden.
  - Inactive mode "Screen off" stays visible without root (F12 falls back to a black layer).
- **Use as Home app:** the switch shows the stored `useAsHome` (F11 saves it). It calls
  `HomeRole.enable()` or `disable()`; a failed `enable` leaves it off and shows the reason
  plus F11's "Pick PFrame, then Always" hint. `homeRole.isHome()` runs on every resume (it
  records a chooser choice, F11).
- **Exit PFrame:** applies the draft without untested server changes, then
  `exitOnPurpose()`, then `finishAndRemoveTask()`. If PFrame is Home, Exit opens Android
  Settings instead and says "PFrame is the Home app; turn that off to leave".
- **Root status:** `RootShell.status` shown as Granted, Denied (with "Grant" to probe again
  and a hint to allow it in the root manager), or Not available ("Some features use a
  fallback").
- **Exact timing** (Schedule group, Android 12+ only, id `exact_timing`): "Allowed" or "Not
  allowed: active hours and the midnight refresh may run a few minutes late", from
  `DeviceMode.exactAlarmsAllowed`. "Allow" calls `exitOnPurpose()` and then
  `SettingsPlatform.openExactAlarmSettings()` (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`,
  `package:<packageName>`, new task). The row updates on return because
  `MainActivity.onResume` calls `deviceMode.refresh()`.
- **Export and import** (F01 section 5): with the "Include API key and header values" switch
  and its warning.
  - Android 10: the file `/sdcard/PFrame/pframe-settings.json`; on
    `MissingPermission("storage")` the runtime prompt is shown and the action retried.
  - Android 11+: the ViewModel raises a one-shot request, the screen launches the system
    "create document" or "open document" picker, and the result comes back through the
    launcher, which survives rotation.
  - Import confirms first. API key and header values missing from the file are kept when the
    file's server URL equals the stored one; the Home app state is never imported.
    Everything but the server is applied at once; the imported server goes into the draft,
    so leaving settings tests it like any server change.
- **Clear cache** is its own row; the cache size slider shows current use.

## 5. Log viewer (NFR-12)

- Route `settings/logs`: the last 500 lines of the rolling log (already redacted), newest at
  the bottom, monospace 14 sp.
- Buttons: Reload (reads the file again), "Copy path" (copies and shows
  `adb pull <Log.logDirectory>`), and Share (disabled; no share targets needed). On Compact
  windows they go on their own wrapping line under the title.

## 6. Tests

- Draft applied only on leave; leaving keeps values other screens saved.
- Server change runs Test connection, then applies everything; a failure offers Fix or
  Discard, and Discard keeps the rest; invalid server input fails without calling Immich; a
  passed test is not repeated on leave; equivalent server text is no change.
- Every catalog row exists: a test walks `SettingsCatalog` (a list in this package mirroring
  the product spec table) and asserts each row has a control id rendered in its group, in
  order with unique ids.
- Date pattern list only contains patterns that format without error; slider steps stay
  inside the limits.
- Exit sets the flag before finishing; Exit while Home opens Android Settings; leaving the
  app tells the watchdog first.
- Use as Home failure keeps the old state and says why; Grant probes root again.
- Export and import round trip; missing storage permission prompts and retries; Android
  11+ document flow; import keeps secrets of the same server only.
- `SettingsLayoutTest` (native graphics, frame size): every segment label in every group
  fits on one line, and no text is drawn black.
- `SettingsDeviceModeTest`: kiosk, Root and Exact timing rows follow frame mode, root and
  Android version. `SettingsPhoneTest`: the one-column layout and Back.

## 7. On-device checks (needs frame)

- Two-pane layout, segment widths and the slider bubble position at 1280×800; the bubble
  follows a real touch drag.
- The keyboard does not cover the focused field.
- The storage permission prompt for export and import when root `GrantStorage` is not
  available.
- Exit with and without PFrame as Home.
- Brightness preview on the Schedule group.
- `ANDROID_ID` shown in About.
