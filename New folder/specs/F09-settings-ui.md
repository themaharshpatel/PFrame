# F09 · Settings screens and log viewer

**Wave 3. Depends on F01, F10, F11, F12 (and F07's location screen). Can start on fakes after
F00. Owns `settings`.**

The screen the owner reaches by swiping down. Every setting in the product spec catalog,
in the same groups and order.

Requirements covered: the "Changing settings" journey, NAV-4, BOOT-2, BOOT-6 (status line),
BOOT-7 (switch), CON-8 (buttons), NFR-12 (viewer), and the UI for every catalog row.

## 1. Layout

- Two panes for the landscape screen: left a list of groups (280 dp wide), right the selected
  group's settings, scrolling. Top bar: "Settings" and a Close button (top right, 56 dp).
- Groups in this order: Server, Photos, Slideshow, Overlays, Weather, Schedule, System, About.
- The slideshow stays paused underneath (F05 stops its loop on navigation).
- Back or Close returns to `slideshow`.

## 2. Editing model

- `SettingsViewModel` holds a **draft** copy of `Settings`. Controls edit the draft.
- Leaving settings (Back, Close) applies the draft with `SettingsRepository.update`. If the
  Server group changed (URL, key or headers), run Test connection first on a dialog with the
  F08 result lines; if it fails, offer "Fix" (stay) or "Discard server changes" (apply the
  rest).
- Instant-apply exceptions (applied when changed, because the owner expects them at once):
  brightness slider, Use as Home app, Start on boot, Clear cache, export and import.

## 3. Controls per group

Every row of the product spec catalog maps to one control:

| Group | Rows (control) |
| --- | --- |
| Server | Server URL (text), API key (masked text), Custom headers (F08 header editor), Test connection (button + result lines), Run setup again (button) |
| Photos | F10 `SourcesPanel`; Date range (off / last N days with a number field / between two dates with date pickers, either end clearable); Minimum rating (off, 1 to 5 stars); Order (Shuffle, Newest first); Refresh every (6, 12, 24 h); "Refresh now" button with pool state line |
| Slideshow | Interval (slider 10 s to 10 min, non-linear steps: 10, 15, 20, 30, 45 s, 1, 2, 3, 5, 10 min); Transition (segmented: Crossfade, Slide, None); Transition length (slider 0.5 to 5 s, step 0.5); Fit mode (Fit with blurred fill, Fill and crop); Blur strength (Light, Medium, Strong; disabled for Fill and crop); Split view for portraits (switch) |
| Overlays | Clock (switch) + 12/24 h; Date format (choice of 5 patterns with a live sample: `EEE, d MMM`, `EEEE, d MMMM`, `d/M/yyyy`, `M/d/yyyy`, `yyyy-MM-dd`); Weather (switch); Photo date, place, people, description (4 switches); Clock corner, Info corner (a 2×2 corner picker each); Style (None, Solid, Blur); Text size (Small, Medium, Large); a live preview card at 30 % scale |
| Weather | Location (current place and coordinates, "Change" opens `settings/location`); Units (Metric, Imperial); Weather API URL (text, with "Reset to Open-Meteo" and a note that a custom URL must accept the same query parameters) |
| Schedule | Active hours (switch; when on, 7 rows Mon to Sun, each with on/off and start and end time pickers; "Copy Monday to all"); Inactive mode (Screen off, Dimmed + dim level slider); Brightness (System, Manual slider, Auto) |
| System | Start on boot (switch); Boot delay (slider 0 to 60 s); Restart after crash (switch); Use as Home app (switch, see section 4); Root status (line + "Grant" button that re-probes `su`); Cache size (slider 100 MB to 4 GB, "applies after restart"; current use; Clear cache button); Open Android Settings; Open Home chooser; Export settings, Import settings (F01); View log; Exit PFrame |
| About | App version (versionName + versionCode), Immich server version (from last test), device ID (`Settings.Secure.ANDROID_ID`), open-source licences list (static text) |

## 4. System actions (NAV-4, BOOT-7)

- Open Android Settings: `startActivity(Intent(Settings.ACTION_SETTINGS))`.
- Open Home chooser: `HomeRole.openHomeChooser()` (F11).
- Use as Home app: calls `HomeRole.enable()` or `disable()` and shows the result; on failure,
  the switch returns to its old state and shows why.
- Exit PFrame: sets an "exited on purpose" flag for F11 (so no auto restart), then
  `finishAndRemoveTask()`. If PFrame is Home, Exit opens Android Settings instead and says
  "PFrame is the Home app; turn that off to leave".
- Root status: `RootShell.status` shown as Granted, Denied (with "Grant" to retry and a hint
  to allow it in the root manager), or Not available ("Some features use a fallback").

## 5. Log viewer (NFR-12)

- Route `settings/logs`: the last 500 lines of the rolling log (already redacted), newest at
  the bottom, monospace 14 sp, with "Copy path" showing the `adb pull` command and a "Share"
  disabled (no share targets needed).

## 6. Tests

- Draft apply on leave; Server change triggers Test connection; failure keeps the rest.
- Every catalog row exists: a test walks `SettingsCatalog` (a list in this package mirroring
  the product spec table) and asserts each row has a control id rendered in its group.
- Date pattern list only contains patterns that format without error.
- Exit flag set before finishing.
