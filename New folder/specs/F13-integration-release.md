# F13 · Integration, acceptance and release

**Wave 4. One agent, after every other feature is merged. Owns `docs/ACCEPTANCE.md`,
`scripts/`, and fixes found while integrating (each fix in the owning feature's package,
noted in its PR).**

Requirements covered: the product spec's acceptance criteria, NFR-3 to NFR-7, NFR-13.

## 1. Integration pass

1. Replace every fake binding: `AppContainer` must use no class from `core.contracts.fakes`
   in `release` (a unit test scans the release `AppContainer` graph by reflection, or a lint
   check forbids importing `fakes` outside tests and previews).
2. Run the full flow on the frame: install, setup with the owner's headers, pickers,
   location, slideshow, settings round trip, every system action.
3. Fix wiring bugs in the owning package; any change to a frozen F00 type goes in
   `docs/DECISIONS.md`.

## 2. Scripts (`scripts/`, POSIX shell, run from the PC)

| Script | Does |
| --- | --- |
| `install.sh` | `./gradlew assembleRelease` then `adb install -r app/build/outputs/apk/release/app-release.apk` |
| `logs.sh` | `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs ./frame-logs` |
| `soak.sh` | every 10 minutes: append `adb shell dumpsys meminfo dev.maharshpatel.pframe` total PSS and `pidof` to `soak.csv`; a changed pid means a restart |
| `gfx.sh` | reset and dump `dumpsys gfxinfo` after 10 minutes of crossfades |

The frame's ADB address comes from the `FRAME` environment variable
(`adb connect $FRAME:5555`), never hard-coded.

## 3. Acceptance checklist (`docs/ACCEPTANCE.md`)

Copy each product spec acceptance criterion as a `- [ ]` line with how to run it and the
result. v1 is done when all pass:

- [ ] Fresh install, setup with the owner's custom headers and a read-only key; Test
      connection shows user name and Immich version.
- [ ] Removing a required header gives "Rejected before reaching Immich".
- [ ] Power cycle: Home app appears, slideshow opens about 5 s later; with Use as Home app on,
      the slideshow is the first screen.
- [ ] Swipe down opens settings; left, right and center taps go back, forward and pause.
- [ ] City search in setup finds the place and weather shows; changing it in settings
      updates weather within a minute.
- [ ] Wi-Fi off 10 minutes: slideshow continues from cache with the offline mark, then
      returns to live photos.
- [ ] 7-day soak: PSS stays under 300 MB with no upward trend, no restarts except planned
      tests, slideshow still advancing (NFR-3, NFR-6).
- [ ] Use as Home off: Home goes to the current Home app. On: PFrame stays Home after a
      reboot; off again restores the previous Home.
- [ ] Every P0 requirement in the index's traceability table ticked.

## 4. Performance checks

- NFR-4: `gfx.sh` shows janky frames under 5 % during crossfades at 2 s.
- NFR-5: from `adb shell am start -W` (warm cache) first photo under 10 s; after
  `pm clear` and setup, under 20 s.
- NFR-7: toggle Wi-Fi 20 times at random intervals over an hour; no crash, recovers each time.

## 5. Release

- `versionCode` increments every release; `versionName` is `1.0.0` for v1.
- Release notes in `CHANGELOG.md`, newest first.
- Tag `v1.0.0` in git after the checklist passes.
