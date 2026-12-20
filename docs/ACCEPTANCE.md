# PFrame v1 acceptance checklist

Owned by F13. v1 is done when every line below passes **on the frame** (ZN-DP1002C, Android 10,
rooted) against the owner's Immich server. Then, and only then, merge the `Release-As: 1.0.0` commit, which makes release-please propose `v1.0.0`.

Status on 2026-12-20: built and unit-tested off-device only. No frame was attached, so every
on-device line is still open and marked **needs frame**. The JVM column of the traceability
table (section 5) says which requirements unit tests already prove in logic.

## How to run

All scripts are POSIX `sh`, run from the repository root on the PC, and read the frame's adb
address from `FRAME` (a host, or `host:port`; port 5555 by default). Nothing is hard-coded.

| Script | Does |
| --- | --- |
| `FRAME=<ip> scripts/install.sh` | `./gradlew assembleRelease`, then `adb install -r` of the signed `app-release.apk` |
| `FRAME=<ip> scripts/logs.sh` | pulls `/sdcard/Android/data/dev.maharshpatel.pframe/files/logs` to `./frame-logs` |
| `FRAME=<ip> scripts/soak.sh` | every 10 min appends time, total PSS (kB), pid and "restarted" to `soak.csv` |
| `FRAME=<ip> scripts/gfx.sh` | resets `dumpsys gfxinfo`, waits 10 min of crossfades, dumps it and checks janky < 5 % |
| `FRAME=<ip> scripts/startup.sh` | force-stops, `am start -W`, waits for the first `Slideshow: Showing` log line |
| `FRAME=<ip> scripts/wifi-toggle.sh` | toggles Wi-Fi (root `svc wifi`) 20 times at random intervals, checks the pid did not change |

Release signing needs `pframe.keystore.path`, `pframe.keystore.password`, `pframe.key.alias`
and `pframe.key.password` in `~/.gradle/gradle.properties` (F00 section 10). Without them
`assembleRelease` builds only `app-release-unsigned.apk` and `install.sh` stops.

Record each result as: date, build (`versionName` and commit), what was seen, pass or fail.

## 1. Product acceptance criteria (F13 section 3)

- [ ] **Fresh install and setup.** `pm uninstall dev.maharshpatel.pframe` (or a new frame),
      `scripts/install.sh`, run setup with the owner's custom headers and a read-only API key.
      Pass: Test connection shows the user name and the Immich version; Next is enabled.
      Result: needs frame.
- [ ] **Missing header.** In setup (or Settings → Server), delete one required header and press
      Test connection. Pass: "Rejected before reaching Immich" on the Reach server line.
      Result: needs frame.
- [ ] **Power cycle.** Autostart on, Use as Home off: power the frame off and on. Pass: the
      current Home app appears, the slideshow opens about 5 s later. With Use as Home on: the
      slideshow is the first screen. Result: needs frame.
- [ ] **Gestures.** On the slideshow: swipe down opens settings; left third tap goes back, right
      third goes forward, center pauses and resumes. Result: needs frame.
- [ ] **Weather.** City search in setup finds the place and the weather overlay shows; change
      the city in Settings → Weather. Pass: weather updates within a minute. Result: needs frame.
- [ ] **Offline.** Turn Wi-Fi off for 10 minutes. Pass: the slideshow continues from cache with
      the offline mark; after Wi-Fi is back it returns to live photos by itself (no tap).
      Result: needs frame.
- [ ] **7-day soak (NFR-3, NFR-6).** `scripts/soak.sh` for 7 days. Pass: PSS under 300 MB
      (307 200 kB) with no upward trend, `restarted` only for planned tests, slideshow still
      advancing at the end. Result: needs frame.
- [ ] **Use as Home.** Off: pressing Home goes to the current Home app. On: PFrame stays Home
      after a reboot. Off again: the previous Home is restored. Result: needs frame.
- [ ] **Traceability.** Every P0 requirement in section 5 ticked in the Frame column.
      Result: needs frame.

## 2. Performance checks (F13 section 4)

- [ ] **NFR-4 smoothness.** Transition Crossfade, 2 s, interval 10 s; `scripts/gfx.sh`.
      Pass: janky frames under 5 %. Result: needs frame.
- [ ] **NFR-5 startup, warm cache.** Slideshow has run before; `scripts/startup.sh`. Pass:
      first photo under 10 s. The first frame is the first cached unshown photo in pool order
      (`PhotoPool.nextCached()`, F05 section 3). Result: needs frame.
- [ ] **NFR-5 startup, cold.** `adb shell pm clear dev.maharshpatel.pframe`, run setup, finish.
      Pass: first photo under 20 s after Finish. Result: needs frame.
- [ ] **NFR-7 network.** `scripts/wifi-toggle.sh` (20 toggles over about an hour). Pass: no
      crash, same pid, live photos again after each recovery. Result: needs frame.
- [ ] **NFR-13 update keeps settings.** With setup done, `scripts/install.sh` a newer build.
      Pass: no setup, same settings and secrets. Result: needs frame.

## 3. Frame checks collected from the feature specs

Each comes from a spec's on-device section or a "needs frame" fact in a spec.

### F00 foundation
- [ ] APK installs, opens to setup; every route opens. Result: needs frame.
- [ ] `scripts/logs.sh` pulls the log folder without root (F00 assumption). Result: needs frame.

### F01 settings storage
- [ ] Save settings, `adb install -r` a new build: settings and secrets still there. Result: needs frame.
- [ ] Export, uninstall, install, import: everything back; with secrets off, setup asks only for
      the key and header values. Result: needs frame.
- [ ] `adb shell su -c cat /data/data/dev.maharshpatel.pframe/files/datastore/settings.preferences_pb | strings`
      shows no API key text. Result: needs frame.
- [ ] The real Android Keystore key works (encrypt, restart, decrypt). Result: needs frame.
- [ ] A root `GrantStorage` grant takes effect without restarting the app. Result: needs frame.

### F02 Immich client (owner's server)
- [ ] Test connection with the owner's headers passes and shows user and version. Result: needs frame.
- [ ] Remove one required header: "Rejected before reaching Immich". Result: needs frame.
- [ ] Wrong key: "Immich rejected the API key". Result: needs frame.
- [ ] Capture a real 401 body and compare with `app/src/test/resources/immich-401.json`. Result: needs frame.

### F03 photo pool
- [ ] Pool build time and memory for the owner's library while photos show. Result: needs frame.
- [ ] Midnight alarm fires with the screen off (memories change at 00:00). Result: needs frame.
- [ ] `adb shell dumpsys jobscheduler` lists the `pool-refresh` work. Result: needs frame.
- [ ] Offline `next()` on a large pool with a small cache stays fast. Result: needs frame.

### F04 image pipeline
- [ ] 1 hour at 10 s in the Android Studio memory profiler: Java and native heap flat, under 300 MB. Result: needs frame.
- [ ] `dumpsys gfxinfo`: janky frames under 5 % during crossfades (same as NFR-4). Result: needs frame.
- [ ] A photo whose original has EXIF orientation 6 shows upright (SLD-7). Result: needs frame.

### F05 slideshow
- [ ] 24 h at 10 s: no visible stutter, memory flat. Result: needs frame.
- [ ] Wi-Fi off 10 min: offline mark, keeps going from cache, recovers on its own. Result: needs frame.
- [ ] Three tap zones and swipe down work with a finger; the 200 dp long swipe does not misfire. Result: needs frame.
- [ ] Immersive mode stays hidden after a transient swipe. Result: needs frame.
- [ ] "Skip photos of people hidden in Immich" on: a photo of a person hidden on the Immich People page never appears; off: it can. Result: needs frame.

### F07 weather
- [ ] City search finds the owner's city; weather shows within a minute; units switch. Result: needs frame.

### F08 setup
- [ ] Full first run against the owner's server, including the proxy that needs custom headers. Result: needs frame.
- [ ] `imePadding()` with `adjustResize`: focused field above the keyboard, no double padding. Result: needs frame.
- [ ] Storage permission prompt for Import on the frame's Android Go build. Result: needs frame.

### F09 settings
- [ ] Two-pane layout and keyboard at 1280×800. Result: needs frame.
- [ ] Export and import storage prompt when root `GrantStorage` is not available. Result: needs frame.
- [ ] Exit with and without PFrame as Home. Result: needs frame.
- [ ] Brightness preview on the Schedule group; `ANDROID_ID` shown in About. Result: needs frame.
- [ ] Every system action: Android Settings, Home chooser, Display over other apps, Grant root,
      Use as Home, Run setup again, Clear cache, Exit. Result: needs frame.

### F11 system, root, Home
- [ ] Power cycle with autostart on: current Home appears, slideshow opens about 5 s later. Result: needs frame.
- [ ] Delay 0 and 30 s behave as set; autostart off: no launch. Result: needs frame.
- [ ] Use as Home on: reboot shows the slideshow first; Home press returns to it; off: previous Home back. Result: needs frame.
- [ ] `adb shell su -c "kill -9 $(pidof dev.maharshpatel.pframe)"`: app reopens within 30 s. Result: needs frame.
- [ ] Debug build: Settings → Test crash restarts in about 5 s. Result: needs frame.
- [ ] `adb shell cmd role` and `adb shell cmd package` help text match the coded syntax
      (`cmd role add-role-holder android.app.role.HOME <pkg> 0`, fallback `set-home-activity`). Result: needs frame.
- [ ] `adb shell dumpsys deviceidle whitelist` lists the package after the first root run. Result: needs frame.
- [ ] `appops … SYSTEM_ALERT_WINDOW allow` lets the boot start happen (power-cycle test). Result: needs frame.
- [ ] `su -c id` gives `uid=0`; Settings shows Root: Granted. Result: needs frame.

### F12 schedule and display
- [ ] Active hours ending in 2 minutes with Screen off: screen turns off; on at the next start; slideshow resumes. Result: needs frame.
- [ ] Dimmed: slideshow keeps running at the dim level; a tap brightens for 5 minutes. Result: needs frame.
- [ ] Root denied in the root manager: black layer at lowest brightness instead. Result: needs frame.
- [ ] Auto brightness curve in a dark and a lit room (tune `AutoBrightness`). Result: needs frame.
- [ ] `adb shell dumpsys alarm` lists `dev.maharshpatel.pframe.schedule.CHANGE`; it fires with the screen off. Result: needs frame.
- [ ] No keyguard appears after a wake. `adb shell dumpsys sensorservice` shows whether a light sensor exists. Result: needs frame.

### Phones and tablets (2026-12-20, PRs #23 to #26)

Frame re-check (the frame must behave exactly as before):

- [ ] **Frame unchanged.** After installing the new build: landscape, same overlay sizes and
      positions, decode at 1280×800, autostart after a power cycle, restart after a kill,
      root screen off in inactive hours, Use as Home. Settings → System shows "Dedicated frame
      mode: Auto (active)". Result: needs frame.
- [ ] **Export path.** Export and import still use `/sdcard/PFrame/pframe-settings.json`.
      Result: needs frame.

Phone and tablet checks (Android 14+ phone without root, a tablet):

- [ ] **Install.** The arm64 build installs and opens to setup; no "built for an older
      version" warning. Result: needs device.
- [ ] **Rotation.** Rotate during the slideshow: the same photo stays, no skip or repeat, the
      image reloads at the new size. Portrait shows portrait photos alone (no split).
      Result: needs device.
- [ ] **Overlays on a phone.** Portrait and landscape: clock, weather and details do not
      overlap, and stay clear of the camera cutout and gesture bar (Android 15+ edge to edge).
      Result: needs device.
- [ ] **Screens on a phone.** Setup, Settings (group list → group page → Back, including the
      predictive back gesture), pickers and location are one column; no choice label is cut
      off. Result: needs device.
- [ ] **No kiosk without root.** Frame mode Auto shows "not active"; kiosk and root rows are
      hidden. Reboot: PFrame does not start. Swipe it away: it does not come back. During
      inactive hours the phone's own screen timeout applies. Result: needs device.
- [ ] **Exact timing.** Settings → Schedule → Exact timing shows Not allowed; Allow opens
      Android's "Alarms & reminders" page; on return it shows Allowed and the log has
      "Alarms are exact". Result: needs device.
- [ ] **Export on Android 11+.** Export and import go through the system file picker.
      Result: needs device.
- [ ] **Frame mode On on a tablet.** Turn frame mode On: landscape lock (ignored on Android
      16+ large screens, accepted), autostart after a reboot through the background-start
      opt-in. Result: needs device.

## 4. Release (F13 section 5)

- [x] `versionName` comes from `version.txt`; release-please proposes exactly `1.0.0` after the `Release-As: 1.0.0` commit. `versionCode` is major × 10000 + minor × 100 + patch, so 10000 for 1.0.0 (not set by hand).
- [x] `CHANGELOG.md`, newest first, written by release-please.
- [x] Release build has no fakes: `app.NoFakesInReleaseTest` (JVM).
- [ ] `./gradlew assembleRelease` with the owner's keystore gives a signed `app-release.apk`. Result: needs owner's keystore.
- [ ] Merge the `Release-As: 1.0.0` commit after every line above passes; this creates tag `v1.0.0` and the signed APK on the release. Not done.

## 5. Requirement traceability

**JVM** is ticked only where unit tests (`./gradlew testDebugUnitTest`) prove the requirement's
logic; the tests are named. **Frame** is ticked at acceptance on the device. A JVM tick is not
acceptance: P0 rows still need the Frame tick.

| Requirement | Priority | JVM | JVM evidence (test classes) | Frame |
| --- | --- | --- | --- | --- |
| CON-1 API key and custom headers on every Immich request | P0 | ✓ | `NetClientsTest` (key and headers to the configured host), `CoilImageServiceTest` (image requests carry the key) | needs frame |
| CON-2 Editable header list | P0 | ✓ | `HeaderEditorTest`, `ValidationTest.headerNameTable`, `SettingsRulesTest.serverValidationUsesF01Rules` | needs frame |
| CON-4 Headers only to the Immich host | P0 | ✓ | `NetClientsTest` (other host, other port, redirects, `publicHttp`), `OpenMeteoClientTest.requestsCarryNoImmichHeaders` | needs frame |
| CON-5 Test connection | P0 | ✓ | `RetrofitImmichRepositoryTest` (testConnection steps), `SetupViewModelTest`, `SettingsViewModelTest.serverChangeRunsTestConnectionThenAppliesEverything` | needs frame |
| CON-6 Specific connection errors | P0 | ✓ | `ErrorMappingTest`, `SetupTextsTest`, `SetupViewModelTest.errorTextForEachFailure` | needs frame |
| CON-7 Secrets encrypted, never logged | P0 | ✓ (logic; real Keystore needs frame) | `SecretStoreTest`, `DataStoreSettingsRepositoryTest.secretsAreEncryptedOnDisk…`, `RedactorTest`, `SettingsTest.toStringMasksSecrets` | needs frame |
| CON-8 Export and import settings | P1 | ✓ | `DataStoreSettingsRepositoryTest` (export/import), `SettingsViewModelTest.exportAndImportRoundTrip`, `SetupViewModelTest.importFillsDraftsAndSavesOtherGroupsOnly` | needs frame |
| SRC-1 All photos by default | P0 | ✓ | `PoolQueryTest.defaultsGiveAllPhotosWithNoFilters`, `SearchQueriesGoldenTest.all photos` | needs frame |
| SRC-2 Albums | P0 | ✓ | `AlbumPickerTest`, `PickerViewModelTest`, `SearchQueriesGoldenTest` | needs frame |
| SRC-3 People | P1 | ✓ | `PickerViewModelTest`, `RetrofitImmichRepositoryTest.people…`, `SearchQueriesGoldenTest` | needs frame |
| SRC-4 Favorites only, include archived | P1 | ✓ | `SearchQueriesGoldenTest` (favorites, archived), `PoolQueryTest.favoritesAloneIsASource` | needs frame |
| SRC-5 Excluded albums | P1 | ✓ | `SearchQueriesGoldenTest.excludes`, `PickerRulesTest` | needs frame |
| SRC-6 Date filter | P2 | ✓ | `SearchQueriesGoldenTest` (last 30 days, between) | needs frame |
| SRC-7 Minimum rating | P2 | ✓ | `SearchQueriesGoldenTest.rating 3`, `PoolQueryTest.badRatingIsDropped` | needs frame |
| SRC-8 Union minus exclusions, no repeats per cycle | P0 | ✓ | `SearchQueriesGoldenTest`, `RoomPhotoPoolTest` (each id once per cycle) | needs frame |
| SRC-9 Photos only | P0 | ✓ | `SearchQueriesGoldenTest` (type IMAGE), `MemoriesWithImmichTest` (videos skipped) | needs frame |
| SRC-10 12 h refresh | P1 | ✓ | `SchedulingTest` (worker with KEEP, rebuilds) | needs frame |
| SRC-11 Excluded people | P1 | ✓ | `SearchQueriesGoldenTest.excludes`, `RoomPhotoPoolTest` (excluded memories skipped), `PickerViewModelTest` | needs frame |
| SRC-12 Interactive pickers and live count | P0 | ✓ | `MatchCounterTest`, `AlbumPickerTest`, `SourcesPanelTest`, `PickerRulesTest` | needs frame |
| SRC-13 Memories, "N years ago", midnight and boot refresh, exclusions | P0 | ✓ | `RoomPhotoPoolTest` (MixIn, First, Off, midnight), `SettingsTest.yearsAgoOnlyForMemoriesWithDates`, `OverlayLayerTest.memoryLabel…`, `SchedulingTest` (midnight alarm) | needs frame |
| SLD-1 Full screen, immersive | P0 | — | immersive mode is window behaviour; only on the frame | needs frame |
| SLD-2 Interval | P0 | ✓ | `SlideshowViewModelTest.advancesOnePhotoPerInterval`, `intervalChangeAppliesOnNextTurn` | needs frame |
| SLD-3 Transitions | P0/P1 | ✓ (timing; look needs frame) | `SlideshowViewModelTest.crossfadeKeepsOutgoingForTransition` | needs frame |
| SLD-4 Fit with blurred fill | P0 | ✓ | `CoilImageServiceTest` (background for FitBlur), `StackBlurTest` | needs frame |
| SLD-5 No motion while shown | P0 | — | visual; only on the frame | needs frame |
| SLD-6 Split view for portraits | P1 | ✓ | `SlideshowViewModelTest` (portrait pairing rules), `OverlayLayerTest.splitView…` | needs frame |
| SLD-7 Upright by EXIF | P0 | — | server-side rotation (F04 section 2); needs the EXIF 6 photo on the frame | needs frame |
| SLD-8 Prefetch, never blank | P0 | ✓ | `CoilImageServiceTest.prefetch…`, `SlideshowViewModelTest.slowDecodeKeepsCurrentPhotoAndNeverEmitsNull` | needs frame |
| SLD-9 Shuffle (newest first P2) | P1 | ✓ | `RoomPhotoPoolTest` (cycles, newest first) | needs frame |
| OVL-1 to OVL-6 Overlays | P0/P1 | ✓ (content; readability needs frame) | `OverlayFormatTest`, `OverlayLayerTest` | needs frame |
| WTH-1 to WTH-6 Weather | P0 | ✓ | `OpenMeteoClientTest`, `OpenMeteoWeatherRepositoryTest`, `LocationViewModelTest`, `OverlayLayerTest.weatherRow…` | needs frame |
| NAV-1 Swipe down to settings | P0 | ✓ (rule; finger needs frame) | `GestureRulesTest`, `SlideshowViewModelTest.swipeDownOpensSettingsAndHidesHint`, `SlideshowContentTest.tapsAndSwipeReachTheRule` | needs frame |
| NAV-2 Tap zones | P0 | ✓ (rule; finger needs frame) | `GestureRulesTest`, `SlideshowViewModelTest` (left, right, pause) | needs frame |
| NAV-4 Android Settings and Home chooser buttons | P1 | ✓ | `SettingsViewModelTest.leavingTheAppTellsTheWatchdogFirst`, `AndroidHomeRoleTest.chooser…` | needs frame |
| BOOT-1, BOOT-2 Autostart with delay, can be off | P0 | ✓ (decision; real boot needs frame) | `BootActionTest` | needs frame |
| BOOT-3 Home leaves the app | P0 | ✓ (decision; real Home key needs frame) | `WatchdogTest` (Home key is leaving on purpose) | needs frame |
| BOOT-4 Restart after crash or kill | P1 | ✓ | `WatchdogTest` (heartbeat, crash alarm, crash loop guard) | needs frame |
| BOOT-5 Screen stays on | P0 | — | `FLAG_KEEP_SCREEN_ON` is window behaviour; only on the frame | needs frame |
| BOOT-6 Root use with fallback and status | P1 | ✓ | `SuRootShellTest`, `RootCommandsTest`, `RootScreenControllerTest` (no-root fallbacks) | needs frame |
| BOOT-7 Use as Home app | P1 | ✓ | `AndroidHomeRoleTest`, `SettingsViewModelTest.useAsHomeFailureKeepsTheOldStateAndSaysWhy` | needs frame |
| SCH-1 Active hours, screen off or dimmed | P1 | ✓ | `ActiveHoursTest`, `ActiveHoursScheduleServiceTest`, `RootScreenControllerTest` | needs frame |
| SCH-2 Tap wakes 5 min | P1 | ✓ | `ActiveHoursScheduleServiceTest.wakeForMinutes…`, `SlideshowViewModelTest.screenOffPausesLoopAndTapWakes` | needs frame |
| SCH-3 Brightness, auto (P2) | P2 | ✓ (logic; curve needs frame) | `BrightnessTest`, `BrightnessEffectTest` | needs frame |
| OFF-1 Disk cache 500 MB | P0 | ✓ | `CoilImageServiceTest` (disk cache, isCached, clearCache), `SettingsTest.defaultsMatchTheCatalog` | needs frame |
| OFF-2 Offline from cache with mark | P0 | ✓ | `RoomPhotoPoolTest` (offline returns only cached), `SlideshowContentTest.offlineMarkAndHint` | needs frame |
| OFF-3 Retry with backoff | P0 | ✓ | `OfflineRecoveryTest`, `SlideshowViewModelTest.offlineProbesWithBackoff…` | needs frame |
| NFR-1, NFR-2 API 29, armeabi-v7a, Compose only | — | ✓ (build) | `app/build.gradle.kts` (minSdk 29, targetSdk 37 since 2026-12-20, `abiFilters` armeabi-v7a + arm64-v8a), `assembleDebug` | needs frame |
| NFR-3 Memory | — | — | only measurable on the frame (soak) | needs frame |
| NFR-4 Smoothness | — | — | `scripts/gfx.sh` | needs frame |
| NFR-5 Startup | — | ✓ (cached first frame) | `SlideshowViewModelTest.firstFramePrefersACachedPhotoThenFollowsThePool`, `RoomPhotoPoolTest.nextCached…` | needs frame |
| NFR-6 Stability | — | — | 7-day soak | needs frame |
| NFR-7 Network | — | ✓ (recovery logic) | `SlideshowViewModelTest.networkAvailableRetriesAtOnce`, `OpenMeteoWeatherRepositoryTest.backsOff…`, `RoomPhotoPoolTest.offline clears…` | needs frame |
| NFR-8 Preview-size images | — | ✓ | `RetrofitImmichRepositoryTest.URL builders…`, `ImmichContractTest.image URL paths exist` | needs frame |
| NFR-9 Security | — | ✓ | `NetClientsTest.plain http…`, `ValidationTest.urlNormalisationTable`, `SecretStoreTest`, `NoStrayOkHttpClientsTest` | needs frame |
| NFR-10, NFR-11 Read-only, Immich 3.4.2 | — | ✓ | `ImmichContractTest` (against the 3.4.2 OpenAPI file) | needs frame |
| NFR-12 Rolling log, viewer | — | ✓ | `RollingFileSinkTest`, `RedactorTest`, `SettingsScreenTest.logViewerShowsLinesAndThePullCommand` | needs frame |
| NFR-13 adb install -r keeps settings | — | — | `scripts/install.sh` on the frame | needs frame |
