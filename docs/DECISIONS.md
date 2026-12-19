# Decisions

Decisions that differ from a spec, and results of checked **assumptions** (index rule 5),
newest last. Each entry has the date, the feature and the reason.

## 2026-12-20 · F00 · Toolchain

| Item | Spec | Used | Why |
| --- | --- | --- | --- |
| AGP | 9.5.x | 9.5.3 | latest stable on Google Maven |
| Gradle | 9.6.0+ | 9.6.0 (wrapper) | as AGP 9.5 requires |
| Bytecode target | JDK 17 | Java and Kotlin target 17 | spec. The Gradle daemon runs on the JDK in `gradle/gradle-daemon-jvm.properties` (25, Android Studio's JBR), which AGP 9.5 accepts |
| Kotlin | the version AGP 9.5's built-in Kotlin uses | **2.5.0** | see below |
| compileSdk | 36 (assumption) | **37.1** | see below |
| minSdk / targetSdk | 29 / 29 | 29 / 29 | AGP 9.5.3 accepts targetSdk 29 (build, tests and lint pass). Lint checks `OldTargetApi` and `ExpiredTargetSdkVersion` are disabled on purpose |
| ABI | armeabi-v7a | `ndk.abiFilters += "armeabi-v7a"` | spec |

**Assumption: Kotlin version bundled with AGP 9.5 — checked, does not hold as written.**
AGP 9.5.3's POM depends on `kotlin-gradle-plugin` 2.2.10, so its built-in Kotlin defaults to
compiler 2.2. The latest stable releases of the allowed libraries (coroutines 1.11.0,
serialization 1.13.0, Compose BOM 2026.12.00) bring `kotlin-stdlib` 2.5.0, and a 2.2 compiler
can only read metadata up to 2.3: the first build failed with "Module was compiled with an
incompatible version of Kotlin". Fix: the Kotlin compiler plugins (`plugin.compose`,
`plugin.serialization`) are pinned to 2.5.0, which puts KGP 2.5.0 on the build classpath, and
AGP's built-in Kotlin uses it (`buildEnvironment` shows `kotlin-gradle-plugin:2.2.10 -> 2.5.0`).
No separate `kotlin-android` plugin is applied. Downgrading every library to Kotlin 2.2-era
releases was the alternative; it would break the "latest stable" rule.

**Assumption: compileSdk 36 is the latest installed — checked, does not hold.** Installed
platforms are android-34, android-36, android-37.0 and android-37.1. The pinned AndroidX,
Compose and OkHttp releases refuse compileSdk 36 (AAR metadata: 11 need 37, 12 need 37.1),
so compileSdk is 37.1 (`release(37) { minorApiLevel = 1 }`). targetSdk stays 29.

KSP 2.3.16 (independent of the Kotlin version since KSP 2.3) works with Kotlin 2.5.0.

## 2026-12-20 · F00 · Library versions

Pinned in `gradle/libs.versions.toml`, each the latest stable on its repository on
2026-12-20: core-ktx 1.20.0, activity-compose 1.13.1, Compose BOM 2026.12.00,
navigation-compose 2.10.2, lifecycle 2.11.1, Coil 3.7.0 (spec said 3.6.3 at time of writing),
OkHttp and MockWebServer 5.5.1, Retrofit and its kotlinx-serialization converter 3.0.0,
kotlinx-serialization-json 1.13.0, kotlinx-coroutines 1.11.0, DataStore 1.3.0, Room 2.8.5,
WorkManager 2.12.0, JUnit 4.13.2, Turbine 1.2.1, Robolectric 4.18.1.

Additions that are part of an allowed library, not new libraries (owner may veto):
- Gradle plugins `org.jetbrains.kotlin.plugin.serialization` (needed by kotlinx-serialization)
  and `com.google.devtools.ksp` (needed by Room with KSP).
- Test only: Compose `ui-test-junit4` and `ui-test-manifest` (from the Compose BOM, for F06's
  Robolectric Compose test), `androidx.test:core` (Robolectric's `ApplicationProvider`),
  `work-testing` (F03's "worker enqueued with KEEP" test).

**Native libraries.** The debug APK contains two `.so` files, both armeabi-v7a only:
`libandroidx.graphics.path.so` (Compose `ui-graphics`) and `libdatastore_shared_counter.so`
(DataStore). Both come from allowed libraries that cannot be used without them. They satisfy
F00 section 11 ("only armeabi-v7a native libs") but not the literal "no native `.so` files"
rule of section 2. Kept; flagged for the owner.

## 2026-12-20 · F00 · Contracts beyond the F00 tables

Added so features can work in parallel without editing shared files. All are in
`core.model` and `core.contracts` with KDoc.

- `SettingsRepository.firstLoaded()`: `MainActivity` must wait for the first value read from
  disk (F01 section 4), which a `StateFlow` with an initial default cannot signal.
- `SettingsRepository.exportTo(file, includeSecrets = false)`: F01's "include secrets" switch.
- `SettingsRepository.importFrom(file)` reads and validates only; the caller applies the
  result with `update` after the owner confirms (F01 section 5).
- `SecretStore` interface in `core.contracts` (the container holds `secretStore`).
- `ImmichRepository.lastCallFailure: StateFlow<Failure?>`: F03's offline mode depends on "the
  last Immich call" and "the next success (any F02 call)"; without it F03 only sees its own
  calls and F05's recovery job could not clear offline mode.
- `ImmichRepository.searchPage(..., pageSize = 1000)`: F03 pages at 1000, F05 and `countMatches`
  use 1.
- `ImmichRepository.albums(forceReload)` and `people(forceReload)`: "pickers can force reload".
- `AppWatchdog` (F11): `MainActivity` reports foreground and `onUserLeaveHint`, F09's Exit calls
  `exitOnPurpose()`. F11's heartbeat and "exited on purpose" flag had no contract.
- `Navigator` (implemented in `app` by `NavControllerNavigator`): screens never see the
  `NavController`. Pickers get the caller's `Settings.Photos` draft and return it with
  `backWithPhotos`; the caller collects `photosResults`. Drafts travel as JSON in the back
  stack entries' `SavedStateHandle`.
- `DispatcherProvider` lives in `core.contracts` with `DefaultDispatcherProvider`.
- `SearchPage`, `PoolState`, `LoadedPhoto`, `RootStatus`, `RootCommand` (no shell text; F11
  maps it), `ScreenState`, `PickerMode` live in `core.model`.
- `Place.timezone` is nullable (F07 stores typed coordinates with `timezone = null`).
- `@Serializable` on `Settings` and its parts, `PoolQuery`, `PhotoRef`, `WeatherNow`,
  `PlaceMatch`, `SemVer`, with `java.time` serializers in `core.model` (`LocalTime` as `HH:mm`,
  dates ISO), so F01 export, F03's query hash and F07's persisted value share one form.
- `Settings.Server.toString()` and `HeaderPair.toString()` mask secrets (CON-7).
- `SettingsLimits` holds every numeric range of the catalog; `REFRESH_HOURS` is 1..168
  (the catalog has no range; F09 offers 6, 12, 24).
- `PoolQuery` fields: `allPhotos`, sorted `albumIds`, `personIds`, `favorites`,
  `includeArchived`, sorted exclusions, `dateFilter`, `minRating`. `PoolQuery.from` treats
  "All photos off with no album, person or favorites source" as all photos instead of
  matching nothing (a blank frame is the worse failure; F10 still warns on 0 matches).
  `LastDays(n)` stays symbolic so the hash does not change daily; F02 resolves it to dates.
- `Failure.isConnectivityProblem` (Unreachable, Timeout, Server) for F03 and F05.

## 2026-12-20 · F00 · Module and screen wiring

- Factory objects exist for the features that have services: `StoreModule` (F01),
  `NetModule` and `ImmichModule` (F02), `PhotosModule` (F03), `ImagesModule` (F04),
  `WeatherModule` (F07), `SystemModule` (F11), `ScheduleModule` (F12). Their parameter lists
  are fixed by `AppContainer`; only the bodies change. Services needing settings get the
  `SettingsRepository`, except F02, which gets `StateFlow<Settings>` as its spec says.
- UI features (F05, F06, F08, F09, F10) have no module. Route screens have the fixed signature
  `XxxScreen(container: AppContainer, navigator: Navigator)` (pickers also get `mode` and
  `draft`) and build their ViewModel from the container with `viewModelFactory`.
- Services start their own background work in `appScope` when created; `AppContainer.start()`
  creates settings, pool, weather and schedule eagerly and calls `SystemModule.onAppStart`.
  `PFrameApp` installs `SystemModule.installCrashHandler` before that.
- Receivers are declared in the manifest by F00 with stub classes in the owners' packages:
  `system.BootReceiver` (exported, `BOOT_COMPLETED`), `system.LaunchReceiver`,
  `schedule.ScheduleReceiver`, `photos.MidnightReceiver` (not exported). Framework-created
  classes reach services through `Context.appContainer`.
- WorkManager uses on-demand initialization: the default initializer is removed in the
  manifest and `PFrameApp` supplies a `DelegatingWorkerFactory` with
  `PhotosModule.createWorkerFactory`.
- `MainActivity` is in the `app` package, matching F11's `StartApp` text
  `.app.MainActivity`. A HOME intent while running navigates to `slideshow`.
- Back on the slideshow is ignored by `PFrameNavHost` (OQ-4 default), because F11 owns that
  rule but cannot edit `app`. `Navigator.back()` never pops the last screen.
- `allowBackup="false"`: secrets are encrypted with a device-bound Keystore key and would not
  restore elsewhere (NFR-9).
- Strings: `res/values/strings_<package>.xml` per feature (`strings_store`, `strings_immich`
  for F02, `strings_photos`, `strings_images`, `strings_slideshow`, `strings_overlays`,
  `strings_weather`, `strings_setup`, `strings_settings`, `strings_pickers`, `strings_system`,
  `strings_schedule`); string names start with the package name.
- Robolectric tests run on a plain `android.app.Application` at SDK 29
  (`src/test/resources/robolectric.properties`), so `PFrameApp` does not start services in
  other features' tests. A test that needs it uses `@Config(application = PFrameApp::class)`.
- Release signing reads `pframe.keystore.path`, `pframe.keystore.password`, `pframe.key.alias`
  and `pframe.key.password` from `~/.gradle/gradle.properties`; without them
  `assembleRelease` builds an unsigned APK. versionName is 0.1.0 until F13 sets 1.0.0.

## 2026-12-20 · F00 · Logging

- `Log` drops messages before `Log.install(context)` (and so in JVM tests), which keeps
  `android.util.Log` out of unit tests.
- The `Redactor` ignores blank secrets and replaces longer ones first. Very short header
  values are still redacted everywhere they appear, at the cost of some log readability.
- `LogUrls.pathOnly(url)` is the helper for "log path only".
- `RollingFileSink.lastLines(n)` serves F09's log viewer.

**Assumption: the log folder under `Android/data` is pullable without root on the frame —
needs frame.** Check: `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs`
after the app has run once.

## 2026-12-20 · F11 · System, root, Home app, restart

**Assumptions — needs frame.** No device was attached (`adb devices` empty), so none of these
could be checked. They are coded as the spec says; check them on the frame before release:

| Assumption | Coded as | Check on the frame |
| --- | --- | --- |
| `cmd role` syntax on this Android 10 build | `cmd role add-role-holder android.app.role.HOME <pkg> 0` (the trailing `0` is the FLAGS argument on Android 10) | `adb shell cmd role` help text; then `su -c` it and `adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME` |
| `cmd package set-home-activity` syntax | fallback when `cmd role` exits non-zero: `cmd package set-home-activity <flattened component>` with `dev.maharshpatel.pframe/.app.HomeAlias` | `adb shell cmd package` help text |
| `dumpsys deviceidle whitelist` helps alarms on Android Go | run once with root after the first success (flag in `SharedPreferences`) | `adb shell dumpsys deviceidle whitelist` lists the package; kill test (F11 section 8) |
| `appops set … SYSTEM_ALERT_WINDOW allow` grants background starts | run at app start with root when `Settings.canDrawOverlays()` is false | power-cycle test (F11 section 8) |
| `su -c id` prints `uid=0` with Magisk/SuperSU on the frame | probe as spec | settings Root line shows Granted |

**Decisions within F11's scope:**

- `RootCommandText(steps, fallback)`: `GrantStorage` is two steps; `SetHome` and `RestoreHome`
  run the `cmd role` form and on a non-zero exit the `set-home-activity` form. Both forms use
  the package of the given component, so `RestoreHome(previousHome)` restores the old package
  with `cmd role` and the old component with the fallback. Components must match
  `[A-Za-z0-9_.]+(/[A-Za-z0-9_.]+)?` (no shell syntax can reach `su -c`); others are refused.
- `SuRootShell.run` probes first when status is still `Unknown`. A probe timeout (5 s, e.g.
  the root manager prompt was not answered) gives `Denied`; the settings "Grant" button probes
  again. Command timeout gives `Err(Timeout)`, non-zero exit `Err(Unknown(RootCommandException))`.
- `HomeRole.enable()` returns `Ok` only when HOME resolves to PFrame afterwards. Otherwise it
  has opened the chooser and returns `Err` (`RootUnavailable` without root). The deferred
  "save `useAsHome = true` after the chooser on the next resume" is done by `isHome()`: when a
  chooser fallback is pending and `isHome()` sees PFrame, it saves `useAsHome = true`.
  **F09 should call `homeRole.isHome()` on resume** (it needs it for the Home status line anyway).
- `disable()` opens the chooser when there is no root, and also when root failed to restore
  a saved previous Home. With root and no saved previous Home it only disables the alias.
- Resolver detection: package `android`, or class ending in `ResolverActivity`,
  `ChooserActivity` or `FallbackHome` (Settings' boot-time Home) is never saved as previous Home.
- Heartbeat runs while `MainActivity` is visible (the `AppWatchdog` contract reports the
  activity, not the route), so it also runs on settings screens. When the activity stops
  without leaving on purpose, the heartbeat stops renewing but the last alarm stays. A
  heartbeat alarm that fires in a process that has already shown the activity is ignored
  (the process was not killed); in a fresh process it restarts the app. This avoids reopening
  PFrame over Android Settings or while F12 has the screen off.
- Opening Android's Home chooser from `HomeRole` marks "left on purpose" through the
  watchdog, so the heartbeat does not pull PFrame back over the chooser. **F09 should call
  `watchdog.exitOnPurpose()` before opening Android Settings or the overlay permission screen**
  for the same reason; showing PFrame again clears it.
- Crash loop guard: 3 restarts (crash or kill) within 5 minutes are allowed; the 4th trips
  the guard, which then stays tripped (no sliding-window restarts every 5 minutes) until boot
  or until the owner opens the app themselves (activity shown in a process not started by a
  restart). History lives in `SharedPreferences` file `pframe_system` (framework API, not a
  new library), written with `commit` because the process may die right after.
- The crash handler flushes the log file (1 s max) before calling the previous handler.
- `LaunchReason.Wake` and `LaunchReceiver.intent(context, reason)` let F12 start the app at the
  end of inactive hours through the same receiver (overlay or root path, logged).
- Status lines (section 6) and the overlay intent are offered to F09 as `SystemStatus` and
  `SystemActions` (`grantRoot`, `canDrawOverlays`, `overlaySettingsIntent`,
  `throwTestCrash` for the debug menu, a no-op in release).
