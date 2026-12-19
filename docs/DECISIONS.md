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

## 2026-12-20 · F06 · Overlays

F06 has no **assumption** items to check. Choices where the spec is open:

- `OverlayPhoto` has a third, optional field `background: ImageBitmap? = null` (F04's
  `LoadedPhoto.background`), because the Blur style needs the photo's blurred bitmap and the
  spec's `OverlayLayer` signature has no other way to receive it. F05 passes it; when null,
  Blur panels look like Solid panels. Blur panels assume F05 draws that bitmap with crop
  scaling, centred, over the photo's area (whole screen, or its half in split view).
- `WeatherNow` fetched in another unit than `Settings.weather.units` is hidden, as the
  `WeatherNow` KDoc says, rather than converted. Weather fetched exactly 2 hours ago still
  shows; older is hidden (WTH-6).
- The `clock` switch hides the time and the date under it; the weather row has its own switch,
  so the clock block can show weather alone.
- The locale is `LocalLocale.current.platformLocale` (the Compose lint check
  `NonObservableLocale` rejects `Locale.getDefault()` in composables); same value, but it
  follows locale changes.
- Single view: the info block's max width is 60 % of the screen (so the description ellipsizes
  there); place and people wrap to at most 2 lines.
- Icon shadow: the two shadow layers of the weather icon are blurred alpha masks
  (`Bitmap.extractAlpha` with `BlurMaskFilter`), made once per icon and size. No `RenderEffect`.
- The Material Symbols licence line is the string `overlays_icons_license`, for F09's About
  screen.
