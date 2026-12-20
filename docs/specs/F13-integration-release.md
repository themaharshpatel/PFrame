# F13 · Integration, acceptance and release

**Wave 4. One agent, after every other feature is merged. Owns `docs/ACCEPTANCE.md`,
`scripts/`, `CHANGELOG.md`, and fixes found while integrating (each fix in the owning
feature's package, noted in its PR).**

Requirements covered: the product spec's acceptance criteria, NFR-3 to NFR-7, NFR-13.

## 1. Integration pass

1. **No fakes in release.** `app.NoFakesInReleaseTest` builds the real `AppContainer` under
   Robolectric, creates every object it holds and walks their fields (PFrame classes and
   Kotlin `Lazy` holders) by reflection: no class from `core.contracts.fakes` may be
   reachable. It also checks that no `src/release` or `src/debug` sources replace `main` (so
   the debug graph it walks is the release graph), and scans `src/main` so a fake is
   referenced only inside a preview function or a `*Previews.kt` file. (A custom lint check
   would need a separate lint module, a build-file change.)
   F12's `screenOnEvents` registers a not-exported receiver through `ContextCompat`, which
   below API 33 checks the `<pkg>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` that androidx.core
   adds to the merged manifest. Android grants it to the app itself; Robolectric does not,
   so a JVM test that builds the whole container must grant it.
2. Review the wiring of `AppContainer`, `PFrameApp`, `MainActivity` and every
   `<Feature>Module`: each module returns its real implementation; the OkHttp clients share
   one base; `start()` creates settings, pool, weather and schedule and runs F11's start
   actions; WorkManager gets the pool's worker factory; the watchdog is told about
   foreground, Home and Exit; the slideshow applies F12's brightness and calls `nextCached()`
   for the first frame.
3. One rule, one place: F01's `ServerUrl.canonical` is the only URL shape rule (F02
   delegates to it); F09 shows F08's Test connection checklist; F10's `failureText` returns
   F08's texts. The two header editors (F08 over `HeaderRow`s with stable ids saved in the
   resume draft, F09 over `HeaderPair`s) share F01's `HeaderNames` rules and stay separate
   until after v1, since merging them is a UI change that can only be checked on the frame.
4. Run the full flow on the frame: install, setup with the owner's headers, pickers,
   location, slideshow, settings round trip, every system action (**needs frame**).
5. Fix wiring bugs in the owning package; a change to a shared F00 type updates F00's spec.

## 2. Scripts (`scripts/`, POSIX `sh`, run from the PC)

All take the frame's address only from `FRAME` (`adb connect $FRAME:5555`), never
hard-coded, share `scripts/frame.sh`, and pass `sh -n`.

| Script | Does |
| --- | --- |
| `install.sh` | `./gradlew assembleRelease` then `adb install -r app/build/outputs/apk/release/app-release.apk`; stops with a message when the APK is unsigned (no keystore configured) |
| `logs.sh` | `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs ./frame-logs` |
| `soak.sh` | every 10 minutes: append `adb shell dumpsys meminfo dev.maharshpatel.pframe` total PSS and `pidof` to `soak.csv`; a changed pid means a restart |
| `gfx.sh` | reset and dump `dumpsys gfxinfo` after 10 minutes of crossfades |
| `startup.sh` | NFR-5: waits for the slideshow's first `Showing` log line |
| `wifi-toggle.sh` | NFR-7: root `svc wifi` scheduled on the frame itself, because adb over Wi-Fi drops with it |

The `dumpsys meminfo` and `gfxinfo` parsing follows Android 10's format (**needs frame**).

## 3. Acceptance checklist (`docs/ACCEPTANCE.md`)

Copy each product spec acceptance criterion as a `- [ ]` line with how to run it and the
result, plus every on-device check from the feature specs, and the phones and tablets
checks. Every item stays "needs frame" (or "needs device") until run. v1 is done when all
pass:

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
- NFR-5: from `adb shell am start -W` (warm cache) first photo under 10 s, measured against
  `nextCached()` (the first cached unshown photo in pool order); after `pm clear` and setup,
  under 20 s.
- NFR-7: toggle Wi-Fi 20 times at random intervals over an hour; no crash, recovers each time.

## 5. Release

- The version comes from `version.txt`, maintained by release-please (F00 section 10). The
  first release is `1.0.0`; `versionCode` is major × 10000 + minor × 100 + patch, so 1.0.0
  gives 10000 (no earlier release was published). Do not edit `version.txt` by hand.
- Release notes in `CHANGELOG.md`, newest first, written by release-please from Conventional
  Commit PR titles.
- Release signing needs the keystore properties in `~/.gradle/gradle.properties` (F00
  section 10); without them `assembleRelease` builds only an unsigned APK. The GitHub release
  workflow never publishes an unsigned APK.
- The `v1.0.0` tag is created by merging the release-please PR, and only after the checklist
  passes on the frame. Before that, merge a commit with the footer `Release-As: 1.0.0`.

## 6. Test hygiene

Tests that open a second DataStore on a file right after cancelling the first one's scope
must `cancelAndJoin()` it: cancel does not wait, so under load the second store can see the
first still active (`DataStoreLastWeatherStoreTest`, `DataStoreSetupDraftStoreTest`).
