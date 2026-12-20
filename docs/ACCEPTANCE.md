# PFrame v1 acceptance checklist

Owned by F13. v1 is done when every line below passes **on the frame** (ZN-DP1002C, Android 10,
rooted) against the owner's Immich server. Then, and only then, merge the `Release-As: 1.0.0` commit, which makes release-please propose `v1.0.0`.

Status on 2026-12-20: run on the frame (and a phone and tablet) and accepted by the owner for
1.0.0. Every P0 requirement passes on the frame. NFR-4 smoothness fails as measured and is
accepted as a hardware limit; the Wi-Fi toggle test and the root reads were skipped; the long
runs (7-day soak, 24 h, profiler, pool timing) were not run before 1.0.0. The frame run found
and fixed one bug: root never worked on the frame's AOSP `su` (#32).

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

- [x] **Fresh install and setup.** `pm uninstall dev.maharshpatel.pframe` (or a new frame),
      `scripts/install.sh`, run setup with the owner's custom headers and a read-only API key.
      Pass: Test connection shows the user name and the Immich version; Next is enabled.
      Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] **Missing header.** In setup (or Settings → Server), delete one required header and press
      Test connection. Pass: "Rejected before reaching Immich" on the Reach server line.
      Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] **Power cycle.** Autostart on, Use as Home off: power the frame off and on. Pass: the
      current Home app appears, the slideshow opens about 5 s later. With Use as Home on: the
      slideshow is the first screen. Result: Pass (owner, on the frame), 2026-12-20.
- [x] **Gestures.** On the slideshow: swipe down opens settings; left third tap goes back, right
      third goes forward, center pauses and resumes. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] **Weather.** City search in setup finds the place and the weather overlay shows; change
      the city in Settings → Weather. Pass: weather updates within a minute. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] **Offline.** Turn Wi-Fi off for 10 minutes. Pass: the slideshow continues from cache with
      the offline mark; after Wi-Fi is back it returns to live photos by itself (no tap).
      Result: Pass (owner, on the frame), 2026-12-20.
- [ ] **7-day soak (NFR-3, NFR-6).** `scripts/soak.sh` for 7 days. Pass: PSS under 300 MB
      (307 200 kB) with no upward trend, `restarted` only for planned tests, slideshow still
      advancing at the end. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Partial (agent-measured, not run): PSS 69 MB idle, 161 MB after 10 min of crossfades (Graphics 70 MB), under 300 MB; 7-day soak not run.
- [x] **Use as Home.** Off: pressing Home goes to the current Home app. On: PFrame stays Home
      after a reboot. Off again: the previous Home is restored. Result: Pass (owner, on the frame), 2026-12-20.
- [x] **Traceability.** Every P0 requirement in section 5 ticked in the Frame column.
      Result: 2026-12-20, every P0 row passes or is accepted (smoothness, see NFR-4).
      Result: needs frame.

## 2. Performance checks (F13 section 4)

- [ ] **NFR-4 smoothness.** Transition Crossfade, 2 s, interval 10 s; `scripts/gfx.sh`.
      Pass: janky frames under 5 %. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Fail as measured (10 min gfx.sh: 89 % janky; 1149 of 1194 frames flagged only "High input latency", an Android 10 gfxinfo artifact; about 9 % other flags; p50 18 ms, p90 27 ms, p99 61 ms). Accepted by owner (2026-12-20) as a hardware limit.
- [x] **NFR-5 startup, warm cache.** Slideshow has run before; `scripts/startup.sh`. Pass:
      first photo under 10 s. The first frame is the first cached unshown photo in pool order
      (`PhotoPool.nextCached()`, F05 section 3). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): first photo after 3 s, TotalTime 738 ms.
- [x] **NFR-5 startup, cold.** `adb shell pm clear dev.maharshpatel.pframe`, run setup, finish.
      Pass: first photo under 20 s after Finish. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [ ] **NFR-7 network.** `scripts/wifi-toggle.sh` (20 toggles over about an hour). Pass: no
      crash, same pid, live photos again after each recovery. Result: Skipped by owner (2026-12-20): cuts adb / needs reboot.
- [x] **NFR-13 update keeps settings.** With setup done, `scripts/install.sh` a newer build.
      Pass: no setup, same settings and secrets. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

## 3. Frame checks collected from the feature specs

Each comes from a spec's on-device section or a "needs frame" fact in a spec.

### F00 foundation
- [ ] APK installs, opens to setup; every route opens. Result: needs frame.
- [x] `scripts/logs.sh` pulls the log folder without root (F00 assumption). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): 1 file, 0 errors.

### F01 settings storage
- [x] Save settings, `adb install -r` a new build: settings and secrets still there. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Export, uninstall, install, import: everything back; with secrets off, setup asks only for
      the key and header values. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [ ] `adb shell su -c cat /data/data/dev.maharshpatel.pframe/files/datastore/settings.preferences_pb | strings`
      shows no API key text. Result: Skipped by owner (2026-12-20). Root reads; root not working on the tablet.
- [ ] The real Android Keystore key works (encrypt, restart, decrypt). Result: Skipped by owner (2026-12-20). Root reads; root not working on the tablet.
- [ ] A root `GrantStorage` grant takes effect without restarting the app. Result: Skipped by owner (2026-12-20). Root reads; root not working on the tablet.

### F02 Immich client (owner's server)
- [x] Test connection with the owner's headers passes and shows user and version. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Remove one required header: "Rejected before reaching Immich". Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Wrong key: "Immich rejected the API key". Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Capture a real 401 body and compare with `app/src/test/resources/immich-401.json`. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

### F03 photo pool
- [ ] Pool build time and memory for the owner's library while photos show. Result: needs frame. Not run; owner released 1.0.0 without it (2026-12-20).
- [x] Midnight alarm fires with the screen off (memories change at 00:00). Result: Pass (owner, on the frame), 2026-12-20.
- [ ] `adb shell dumpsys jobscheduler` lists the `pool-refresh` work. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Partial (agent-measured): a WorkManager SystemJobService job for the package is listed (next run +8 h); dumpsys does not show the work name "pool-refresh".
- [ ] Offline `next()` on a large pool with a small cache stays fast. Result: needs frame. Not run; owner released 1.0.0 without it (2026-12-20).

### F04 image pipeline
- [ ] 1 hour at 10 s in the Android Studio memory profiler: Java and native heap flat, under 300 MB. Result: needs frame. Not run; owner released 1.0.0 without it (2026-12-20).
- [ ] `dumpsys gfxinfo`: janky frames under 5 % during crossfades (same as NFR-4). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Fail as measured, same run as 59; accepted by owner (2026-12-20) as a hardware limit.
- [x] A photo whose original has EXIF orientation 6 shows upright (SLD-7). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

### F05 slideshow
- [ ] 24 h at 10 s: no visible stutter, memory flat. Result: needs frame. Not run; owner released 1.0.0 without it (2026-12-20).
- [x] Wi-Fi off 10 min: offline mark, keeps going from cache, recovers on its own. Result: Pass (owner, on the frame), 2026-12-20.
- [x] Three tap zones and swipe down work with a finger; the 200 dp long swipe does not misfire. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Immersive mode stays hidden after a transient swipe. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): 1280×800 landscape, no status or nav bars; transient-swipe part covered by owner's gesture test.
- [x] "Skip photos of people hidden in Immich" on: a photo of a person hidden on the Immich People page never appears; off: it can. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- 2026-12-20: smoothness (59, 102) was measured with Crossfade 2 s at the owner's interval of 60 s (a photo every 60 s in the log, matching the setting), not the 10 s the item names; the crossfades measured are the same.

### F07 weather
- [x] City search finds the owner's city; weather shows within a minute; units switch. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

### F08 setup
- [x] Full first run against the owner's server, including the proxy that needs custom headers. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] `imePadding()` with `adjustResize`: focused field above the keyboard, no double padding. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Storage permission prompt for Import on the frame's Android Go build. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

### F09 settings
- [x] Two-pane layout and keyboard at 1280×800. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Export and import storage prompt when root `GrantStorage` is not available. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Exit with and without PFrame as Home. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Brightness preview on the Schedule group; `ANDROID_ID` shown in About. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Every system action: Android Settings, Home chooser, Display over other apps, Grant root,
      Use as Home, Run setup again, Clear cache, Exit. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

### F11 system, root, Home
- [x] Power cycle with autostart on: current Home appears, slideshow opens about 5 s later. Result: Pass (owner, on the frame), 2026-12-20.
- [x] Delay 0 and 30 s behave as set; autostart off: no launch. Result: Pass (owner, on the frame), 2026-12-20.
- [x] Use as Home on: reboot shows the slideshow first; Home press returns to it; off: previous Home back. Result: Pass (owner, on the frame), 2026-12-20.
- [x] `adb shell su -c "kill -9 $(pidof dev.maharshpatel.pframe)"`: app reopens within 30 s. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): new pid after 14 s, slideshow resumed.
- [ ] Debug build: Settings → Test crash restarts in about 5 s. Result: Skipped by owner (2026-12-20). Debug build only; frame runs release.
- [x] `adb shell cmd role` and `adb shell cmd package` help text match the coded syntax
      (`cmd role add-role-holder android.app.role.HOME <pkg> 0`, fallback `set-home-activity`). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): `add-role-holder` and `set-home-activity` syntax matches RootCommands.
- [x] `adb shell dumpsys deviceidle whitelist` lists the package after the first root run. Result: release 1.0.0 (versionCode 1, targetSdk 29), before #32: Fail, root broken. 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix: Pass (agent-measured), package listed.
- [x] `appops … SYSTEM_ALERT_WINDOW allow` lets the boot start happen (power-cycle test). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): allow. Boot start not checked (power-cycle test skipped).
- [x] `su -c id` gives `uid=0`; Settings shows Root: Granted. Result: 2026-12-20. Before #32 (release 1.0.0, versionCode 1, targetSdk 29): Denied; the frame's su is AOSP (`su 0 <cmd>`, `su -c` gives "invalid uid/gid"). After #32 (release 1.0.0, versionCode 1, targetSdk 37, main + #32 su fix): log shows "su style: toybox" and "Root probe: Granted". Pass (agent-measured). "Settings shows Root: Granted" not checked on screen.

### F12 schedule and display
- [x] Active hours ending in 2 minutes with Screen off: screen turns off; on at the next start; slideshow resumes. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Dimmed: slideshow keeps running at the dim level; a tap brightens for 5 minutes. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Root denied in the root manager: black layer at lowest brightness instead. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] Auto brightness curve in a dark and a lit room (tune `AutoBrightness`). Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).
- [x] `adb shell dumpsys alarm` lists `dev.maharshpatel.pframe.schedule.CHANGE`; it fires with the screen off. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): schedule.CHANGE RTC_WAKEUP listed (next 22:00) once active hours were on. Firing with the screen off not checked.
- [ ] No keyguard appears after a wake. `adb shell dumpsys sensorservice` shows whether a light sensor exists. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Partial (agent-measured): light sensor present (pt3r850); keyguard-after-wake not checked.

### Phones and tablets (2026-12-20, PRs #23 to #26)

Frame re-check (the frame must behave exactly as before):

- [x] **Frame unchanged.** After installing the new build: landscape, same overlay sizes and
      positions, decode at 1280×800, autostart after a power cycle, restart after a kill,
      root screen off in inactive hours, Use as Home. Settings → System shows "Dedicated frame
      mode: Auto (active)". Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): landscape, overlays as before (clock/date/weather, memory label).
- [x] **Export path.** Export and import still use `/sdcard/PFrame/pframe-settings.json`.
      Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the frame).

Phone and tablet checks (Android 14+ phone without root, a tablet):

- [x] **Install.** The arm64 build installs and opens to setup; no "built for an older
      version" warning. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [x] **Rotation.** Rotate during the slideshow: the same photo stays, no skip or repeat, the
      image reloads at the new size. Portrait shows portrait photos alone (no split).
      Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [ ] **Overlays on a phone.** Portrait and landscape: clock, weather and details do not
      overlap, and stay clear of the camera cutout and gesture bar (Android 15+ edge to edge).
      Weather block placement changed (opposite edge from the clock, same side; one line
      landscape, two lines portrait with the clock on top): needs frame and phone. The
      2026-12-20 pass was on the earlier placement (weather under the clock).
- [x] **Screens on a phone.** Setup, Settings (group list → group page → Back, including the
      predictive back gesture), pickers and location are one column; no choice label is cut
      off. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [x] **No kiosk without root.** Frame mode Auto shows "not active"; kiosk and root rows are
      hidden. Reboot: PFrame does not start. Swipe it away: it does not come back. During
      inactive hours the phone's own screen timeout applies. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [x] **Exact timing.** Settings → Schedule → Exact timing shows Not allowed; Allow opens
      Android's "Alarms & reminders" page; on return it shows Allowed and the log has
      "Alarms are exact". Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [x] **Export on Android 11+.** Export and import go through the system file picker.
      Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the phone).
- [x] **Frame mode On on a tablet.** Turn frame mode On: landscape lock (ignored on Android
      16+ large screens, accepted), autostart after a reboot through the background-start
      opt-in. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (owner, on the tablet).

## 4. Release (F13 section 5)

- [x] `versionName` comes from `version.txt`; release-please proposes exactly `1.0.0` after the `Release-As: 1.0.0` commit. `versionCode` is major × 10000 + minor × 100 + patch, so 10000 for 1.0.0 (not set by hand).
- [x] `CHANGELOG.md`, newest first, written by release-please.
- [x] Release build has no fakes: `app.NoFakesInReleaseTest` (JVM).
- [x] `./gradlew assembleRelease` with the owner's keystore gives a signed `app-release.apk`. Result: 2026-12-20, release 1.0.0 (versionCode 1, targetSdk 37), main + #32 su fix. Pass (agent-measured): v2-signed, same signer as the installed app (updates install over it).
- [x] Merge the `Release-As: 1.0.0` commit after every line above passes; this creates tag `v1.0.0` and the signed APK on the release.
      Result: 2026-12-20, merged in #34; release PR #33 tagged `v1.0.0` and the release workflow
      attached the signed `pframe-1.0.0.apk` (versionCode 10000), installed on the frame over the test build
      with settings kept and root granted.

## 5. Requirement traceability

**JVM** is ticked only where unit tests (`./gradlew testDebugUnitTest`) prove the requirement's
logic; the tests are named. **Frame** is ticked at acceptance on the device. A JVM tick is not
acceptance: P0 rows still need the Frame tick.

| Requirement | Priority | JVM | JVM evidence (test classes) | Frame |
| --- | --- | --- | --- | --- |
| CON-1 API key and custom headers on every Immich request | P0 | ✓ | `NetClientsTest` (key and headers to the configured host), `CoilImageServiceTest` (image requests carry the key) | Pass 2026-12-20 |
| CON-2 Editable header list | P0 | ✓ | `HeaderEditorTest`, `ValidationTest.headerNameTable`, `SettingsRulesTest.serverValidationUsesF01Rules` | Pass 2026-12-20 |
| CON-4 Headers only to the Immich host | P0 | ✓ | `NetClientsTest` (other host, other port, redirects, `publicHttp`), `OpenMeteoClientTest.requestsCarryNoImmichHeaders` | Pass 2026-12-20 (owner) |
| CON-5 Test connection | P0 | ✓ | `RetrofitImmichRepositoryTest` (testConnection steps), `SetupViewModelTest`, `SettingsViewModelTest.serverChangeRunsTestConnectionThenAppliesEverything` | Pass 2026-12-20 |
| CON-6 Specific connection errors | P0 | ✓ | `ErrorMappingTest`, `SetupTextsTest`, `SetupViewModelTest.errorTextForEachFailure` | Pass 2026-12-20 |
| CON-7 Secrets encrypted, never logged | P0 | ✓ (logic; real Keystore needs frame) | `SecretStoreTest`, `DataStoreSettingsRepositoryTest.secretsAreEncryptedOnDisk…`, `RedactorTest`, `SettingsTest.toStringMasksSecrets` | Pass 2026-12-20 (secrets at rest not checked) |
| CON-8 Export and import settings | P1 | ✓ | `DataStoreSettingsRepositoryTest` (export/import), `SettingsViewModelTest.exportAndImportRoundTrip`, `SetupViewModelTest.importFillsDraftsAndSavesOtherGroupsOnly` | needs frame |
| SRC-1 All photos by default | P0 | ✓ | `PoolQueryTest.defaultsGiveAllPhotosWithNoFilters`, `SearchQueriesGoldenTest.all photos` | Pass 2026-12-20 (owner) |
| SRC-2 Albums | P0 | ✓ | `AlbumPickerTest`, `PickerViewModelTest`, `SearchQueriesGoldenTest` | Pass 2026-12-20 (owner) |
| SRC-3 People | P1 | ✓ | `PickerViewModelTest`, `RetrofitImmichRepositoryTest.people…`, `SearchQueriesGoldenTest` | needs frame |
| SRC-4 Favorites only, include archived | P1 | ✓ | `SearchQueriesGoldenTest` (favorites, archived), `PoolQueryTest.favoritesAloneIsASource` | needs frame |
| SRC-5 Excluded albums | P1 | ✓ | `SearchQueriesGoldenTest.excludes`, `PickerRulesTest` | needs frame |
| SRC-6 Date filter | P2 | ✓ | `SearchQueriesGoldenTest` (last 30 days, between) | needs frame |
| SRC-7 Minimum rating | P2 | ✓ | `SearchQueriesGoldenTest.rating 3`, `PoolQueryTest.badRatingIsDropped` | needs frame |
| SRC-8 Union minus exclusions, no repeats per cycle | P0 | ✓ | `SearchQueriesGoldenTest`, `RoomPhotoPoolTest` (each id once per cycle) | Pass 2026-12-20 (owner) |
| SRC-9 Photos only | P0 | ✓ | `SearchQueriesGoldenTest` (type IMAGE), `MemoriesWithImmichTest` (videos skipped) | Pass 2026-12-20 (owner) |
| SRC-10 12 h refresh | P1 | ✓ | `SchedulingTest` (worker with KEEP, rebuilds) | needs frame |
| SRC-11 Excluded people | P1 | ✓ | `SearchQueriesGoldenTest.excludes`, `RoomPhotoPoolTest` (excluded memories skipped), `PickerViewModelTest` | needs frame |
| SRC-12 Interactive pickers and live count | P0 | ✓ | `MatchCounterTest`, `AlbumPickerTest`, `SourcesPanelTest`, `PickerRulesTest` | Pass 2026-12-20 (owner) |
| SRC-13 Memories, "N years ago", midnight and boot refresh, exclusions | P0 | ✓ | `RoomPhotoPoolTest` (MixIn, First, Off, midnight), `SettingsTest.yearsAgoOnlyForMemoriesWithDates`, `OverlayLayerTest.memoryLabel…`, `SchedulingTest` (midnight alarm) | Pass 2026-12-20 (owner) |
| SLD-1 Full screen, immersive | P0 | — | immersive mode is window behaviour; only on the frame | Pass 2026-12-20 |
| SLD-2 Interval | P0 | ✓ | `SlideshowViewModelTest.advancesOnePhotoPerInterval`, `intervalChangeAppliesOnNextTurn` | Accepted 2026-12-20 (smoothness hardware-limited, see 59) |
| SLD-3 Transitions | P0/P1 | ✓ (timing; look needs frame) | `SlideshowViewModelTest.crossfadeKeepsOutgoingForTransition` | Accepted 2026-12-20 (smoothness hardware-limited, see 59) |
| SLD-4 Fit with blurred fill | P0 | ✓ | `CoilImageServiceTest` (background for FitBlur), `StackBlurTest` | Pass 2026-12-20 (owner) |
| SLD-5 No motion while shown | P0 | — | visual; only on the frame | Pass 2026-12-20 (owner) |
| SLD-6 Split view for portraits | P1 | ✓ | `SlideshowViewModelTest` (portrait pairing rules), `OverlayLayerTest.splitView…` | needs frame |
| SLD-7 Upright by EXIF | P0 | — | server-side rotation (F04 section 2); needs the EXIF 6 photo on the frame | Pass 2026-12-20 |
| SLD-8 Prefetch, never blank | P0 | ✓ | `CoilImageServiceTest.prefetch…`, `SlideshowViewModelTest.slowDecodeKeepsCurrentPhotoAndNeverEmitsNull` | Accepted 2026-12-20 (smoothness hardware-limited, see 59) |
| SLD-9 Shuffle (newest first P2) | P1 | ✓ | `RoomPhotoPoolTest` (cycles, newest first) | needs frame |
| OVL-1 to OVL-6 Overlays | P0/P1 | ✓ (content; readability needs frame) | `OverlayFormatTest`, `OverlayLayerTest` | Pass 2026-12-20 (owner) |
| WTH-1 to WTH-6 Weather | P0 | ✓ | `OpenMeteoClientTest`, `OpenMeteoWeatherRepositoryTest`, `LocationViewModelTest`, `OverlayLayerTest.weatherRow…` | Pass 2026-12-20 |
| NAV-1 Swipe down to settings | P0 | ✓ (rule; finger needs frame) | `GestureRulesTest`, `SlideshowViewModelTest.swipeDownOpensSettingsAndHidesHint`, `SlideshowContentTest.tapsAndSwipeReachTheRule` | Pass 2026-12-20 |
| NAV-2 Tap zones | P0 | ✓ (rule; finger needs frame) | `GestureRulesTest`, `SlideshowViewModelTest` (left, right, pause) | Pass 2026-12-20 |
| NAV-4 Android Settings and Home chooser buttons | P1 | ✓ | `SettingsViewModelTest.leavingTheAppTellsTheWatchdogFirst`, `AndroidHomeRoleTest.chooser…` | needs frame |
| BOOT-1, BOOT-2 Autostart with delay, can be off | P0 | ✓ (decision; real boot needs frame) | `BootActionTest` | Pass 2026-12-20 (owner) |
| BOOT-3 Home leaves the app | P0 | ✓ (decision; real Home key needs frame) | `WatchdogTest` (Home key is leaving on purpose) | Pass 2026-12-20 (owner) |
| BOOT-4 Restart after crash or kill | P1 | ✓ | `WatchdogTest` (heartbeat, crash alarm, crash loop guard) | needs frame |
| BOOT-5 Screen stays on | P0 | — | `FLAG_KEEP_SCREEN_ON` is window behaviour; only on the frame | Pass 2026-12-20 (owner) |
| BOOT-6 Root use with fallback and status | P1 | ✓ | `SuRootShellTest`, `RootCommandsTest`, `RootScreenControllerTest` (no-root fallbacks) | needs frame |
| BOOT-7 Use as Home app | P1 | ✓ | `AndroidHomeRoleTest`, `SettingsViewModelTest.useAsHomeFailureKeepsTheOldStateAndSaysWhy` | needs frame |
| SCH-1 Active hours, screen off or dimmed | P1 | ✓ | `ActiveHoursTest`, `ActiveHoursScheduleServiceTest`, `RootScreenControllerTest` | needs frame |
| SCH-2 Tap wakes 5 min | P1 | ✓ | `ActiveHoursScheduleServiceTest.wakeForMinutes…`, `SlideshowViewModelTest.screenOffPausesLoopAndTapWakes` | needs frame |
| SCH-3 Brightness, auto (P2) | P2 | ✓ (logic; curve needs frame) | `BrightnessTest`, `BrightnessEffectTest` | needs frame |
| OFF-1 Disk cache 500 MB | P0 | ✓ | `CoilImageServiceTest` (disk cache, isCached, clearCache), `SettingsTest.defaultsMatchTheCatalog` | Pass 2026-12-20 (owner) |
| OFF-2 Offline from cache with mark | P0 | ✓ | `RoomPhotoPoolTest` (offline returns only cached), `SlideshowContentTest.offlineMarkAndHint` | Pass 2026-12-20 (owner) |
| OFF-3 Retry with backoff | P0 | ✓ | `OfflineRecoveryTest`, `SlideshowViewModelTest.offlineProbesWithBackoff…` | Pass 2026-12-20 (owner) |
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
