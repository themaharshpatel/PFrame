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
## 2026-12-20 · F07 · Weather and place search

**Open-Meteo facts checked by live calls (2026-12-20).**

| Fact (F07 section 1) | Result |
| --- | --- |
| Geocoding `results[]` fields; empty fields omitted | holds: `id`, `name`, `latitude`, `longitude` always there; `admin1`, `country`, `timezone` can be missing |
| 1 character returns nothing | holds: `?name=P` gives `{"generationtime_ms":…}` with no `results` key |
| 2 characters match exactly | holds: `?name=Pa` returns places named "Pa" |
| Comma narrows | holds: "Paris, France" gives 10 results, all in France; "Paris, Texas" gives 1 in Texas |
| HTTP 400 body `{"error": true, "reason": "..."}` | holds for both APIs (`count=1000` on geocoding, `latitude=148` on forecast) |
| Forecast `current` object and `daily` arrays | holds; captured in `app/src/test/resources/openmeteo-forecast.json` (Paris, °C) |
| `timezone` required with daily variables | **does not hold**: without it the API answers 200 with `timezone: GMT`, so `daily` would be the UTC day. PFrame always sends it (`place.timezone` or `auto`) |

Decisions:
- An Open-Meteo 4xx with a `reason` maps to `Failure.BadResponse(reason)`; the location screen
  shows the reason. 5xx maps to `Failure.Server`, DNS/connect errors to `Unreachable`,
  timeouts to `Timeout`, TLS to `Tls`.
- Coordinates are sent in plain decimal (`BigDecimal.toPlainString`), never `1.0E-4`.
- The last good value is stored with its place (`SavedWeather(place, weather)`) as JSON under
  `weather.lastJson` in F07's own DataStore file `weather.preferences_pb`. A restored value is
  shown only if it is for the saved place; if it is younger than 30 minutes and in the current
  unit, the first fetch waits until it is 30 minutes old.
- A place change clears `now` until the new place's value arrives (old place's weather would be
  wrong); a units change keeps the old value (F06 hides the mismatch) until the new one arrives.
  A change of the forecast URL also restarts the cycle.
- Network `onAvailable` uses `registerDefaultNetworkCallback`; it fetches early only when the
  value is missing, in another unit, or 30 minutes old.
- Typed coordinates are saved as `Place(name = "lat, lon")` with 4 decimals, `.` separator;
  the fields accept `,` as decimal separator and use a text keyboard (number pads often lack
  the minus sign).
- F08 embeds `weather.LocationPicker(container, modifier, onPlaceSaved)`, the same content
  `LocationScreen` shows under its title row.
- `LocationScreen` keeps the root test tag `placeholder:settings/location` and a "back"
  semantics text so F00's `AppShellTest` still passes; see `docs/CONTRACT_REQUESTS.md`.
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
## 2026-12-20 · F02 · Immich API assumptions (checked against v3.4.2)

Checked against the Immich v3.4.2 OpenAPI file (`info.version` 3.4.2, copied to
`app/src/test/resources/immich-openapi-3.4.2.json`) and, where the OpenAPI file says nothing
about behaviour, against the server source at the `v3.4.2` tag (`server/src/...` files named
below). No live server was available; nothing below was tried against a real Immich, so the
F02 section 8 checks on the owner's server are still open ("needs frame").

| # | Assumption (F02 section 3 and 4) | Result | Evidence |
| --- | --- | --- | --- |
| 1 | `or` branches are ORed, then ANDed with top-level fields | **holds** | `utils/database.ts` `searchAssetBuilder`: top-level predicates plus `eb.or(branches.map(eb.and(...)))`, all in one `eb.and` |
| 2 | `personIds.none` drops an asset when any listed person is tagged | **holds** (visible faces) | `idsPredicates`: `none` → `NOT EXISTS` visible face of any listed person |
| 3 | `size` up to 1000 is accepted | **holds** | OpenAPI has no maximum on `MetadataSearchDto.size`, but `dtos/search.dto.ts` validates `z.int().min(1).max(1000)` (default 250). `GET /people` `size` max 1000 is in the OpenAPI file |
| 4 | `assets.total` counts every match | **does not hold** | `total` is deprecated since v3.0.0, and `services/search.service.ts` `mapResponse` sets `total: assets.length` (this page only) |
| 5 | `/server/ping` returns `{"res":"pong"}` | **holds** | `ServerPingResponse` requires `res` (example `pong`); `server.service.ts` returns `{ res: 'pong' }` |
| – | Immich error body is `message`, `error`, `statusCode` | **does not hold as written** | `middleware/global-exception.filter.ts` deletes `error` and `statusCode`; 3.4.2 sends `{"message": "..."}` with `Content-Type: application/json` (validation errors add `errors`). 401 for a bad key is `Invalid API key`; 403 is `Missing required permission: <perm>` |
| – | `PhotoRef.width/height` from `AssetResponseDto` | **holds** | `width` and `height` exist (nullable integers); 0 when null |

Consequences, all inside F02:

- **Match count uses `POST /search/statistics`** (`searchAssetStatistics`, body
  `StatisticsSearchDto` with only `filter`, answer `{"total": n}`), not `searchPage(size=1).total`
  as section 6 said, because of row 4. This is an 11th endpoint outside the section 2 table. It
  needs key permission `asset.statistics`, so Test connection lists it among missing
  permissions too. If the key lacks it (403 from Immich), `countMatches` falls back to paging
  `/search/metadata` at 1000 and counting (slow on big libraries, but correct).
- `searchPage` returns `SearchPage.total = null` (the server value is only the page size).
  F03 must not use `total` for progress.
- "Immich error body" = JSON object with a string `message` (and a JSON or missing
  `Content-Type`). Older `error`/`statusCode` bodies still count. A 403 with an Immich body
  carries the permission parsed from the message in `MissingPermission.permission`.
  `src/test/resources/immich-401.json` is built from the source above, **not captured from
  the owner's server**; capture a real one on the frame and replace it if it differs.
- `exifInfo.orientation` is a **string** in 3.4.2; it is parsed to `Int` (1..8, else null).
- `takenAt` comes from the asset's `localDateTime` (local wall time written with a `Z`; the
  offset is dropped, not applied). This field is not in the section 2 table, but the search
  runs with `withExif=false`, and `exifInfo.dateTimeOriginal` is UTC, which would show the
  wrong local time. `detail` falls back to `dateTimeOriginal` converted to the device zone.
- `orderBy` is `{"field":"fileCreatedAt","direction":"desc"}` (the server default), so cursor
  pages (offset-based in 3.4.2) are stable.
- Date filters: `LastDays(n)` starts at local midnight `n` days before today; `Between` covers
  whole local days (end 23:59:59.999). Both are sent as UTC instants.
- Section 2 says `/memories` items with `type == IMAGE`; memories of any type other than
  `on_this_day` are dropped as well, and assets are de-duplicated by id.

## 2026-12-20 · F02 · Networking

- Server URL normalisation (section 5 step 1) is F01's `ServerUrl.normalize`, not merged
  when F02 was built. F02 has the same rule in `core.net.ServerUrls.normalize` (trim, add
  `https://`, lower-case host, drop query, trailing `/` and `/api`) so it does not depend on
  F01's package. The two must agree; F01 or F13 may replace one with the other.
- HTTPS only: the repository refuses an `http://` server with `BadResponse("https required")`
  before any request, and `ImmichAuthInterceptor` throws `HttpsRequiredException` (mapped to the
  same failure) for a plain-http request to the configured host, so Coil cannot send secrets
  in clear text either. Secrets go only to `https` requests whose host and port equal the
  configured server's.
- `ping` and `version` in Test connection send the custom headers but not the API key
  (section 5 says "headers only" for ping; version needs no permission either).
- A 404 outside `/assets/...` maps to `BadResponse("HTTP 404")`; other unlisted 4xx too.
  `SocketException` (for example connection reset) maps to `Unreachable`; any other
  `IOException` to `Unknown`.
- The rule "only `NetModule` calls `OkHttpClient.Builder()`" is enforced by the unit test
  `NoStrayOkHttpClientsTest`, which scans `src/main/java`.
- Tests talk HTTPS to MockWebServer at `https://immich.test:<port>`: a test-only self-signed
  certificate (`src/test/resources/tls/immich-test.p12`, password `test-only`, names
  `immich.test`, `other.test`, `localhost`) and a test DNS that maps `*.test` to loopback.
  The keystore is a test fixture, not a secret; the app never loads it.
## 2026-12-20 · F01 · Settings and secret storage

F01's spec marks no facts as **assumption**. These are choices where the spec leaves room:

- `photos.dateFilter` and `display.brightness` are sealed types, so they are stored as JSON
  strings (like `Place` and `schedule.days`) under one key each. `schedule.days` is stored
  as `{"MONDAY": {"start": "07:00", "end": "22:00"}, "SUNDAY": null, ...}`; a day missing
  from the map keeps the default window. Nullable settings (`photos.minRating`,
  `weather.place`, `system.previousHome`) have no key when null.
- `update` is lenient, import is strict. If `update` gets a server URL that does not
  normalise, or a header name that is not allowed, it keeps the previous URL or header list
  and logs a warning. Setup and settings validate first with the public `ServerUrl` and
  `HeaderNames` objects in `core.store`. Import fails with
  `Failure.BadResponse(detail)` on a bad URL or header name. Numbers are clamped in both
  cases and also when settings are read from disk. `DateFilter.LastDays(n)` is clamped to
  n >= 1.
- `update` runs the transform inside one DataStore `edit`, on the settings as they are on
  disk, so updates made one after another build on each other. `update` sets `settings`
  before it returns. `update` never throws: a failure, such as a key store error, is
  logged and nothing is written.
- If the secrets blob cannot be decrypted, the next `update` that changes secrets or
  clears them replaces the blob.
- Export file: `{"schemaVersion", "appVersion", "exportedAt", "includesSecrets",
  "settings": {...}}`, pretty-printed. Without secrets, the API key and header values are
  empty strings and the header names are kept. When the file has
  `includesSecrets: true`, import restores the secrets. Import ignores unknown fields,
  uses the default for an unknown enum name, and refuses a file with a newer
  `schemaVersion`. A missing file gives `Failure.NotFound`.
- Storage permission: `exportTo` and `importFrom` check `WRITE_EXTERNAL_STORAGE` and
  `READ_EXTERNAL_STORAGE`. If either is missing, they run `RootCommand.GrantStorage`. If a
  permission is still missing after that, they return
  `Failure.MissingPermission("storage", WRITE_EXTERNAL_STORAGE)`, and F09 then shows the
  runtime prompt. `SettingsFiles.defaultFile()` returns `/sdcard/PFrame/pframe-settings.json`.
- `exportedAt` uses `Instant.now()` and does not go through `AppClock`, because
  `StoreModule.createSettingsRepository` has no clock parameter. Tests inject the time
  through the constructor.
- The repository and codec tests use plain JUnit with real DataStore files in a temp
  folder, not Robolectric. DataStore needs no Android classes in single-process mode.

**On-device checks: need frame** (F01 section 7):
- The real Keystore key works.
- Settings and secrets survive `adb install -r`.
- Export, uninstall, reinstall, import restores the settings.
- `strings` on `settings.preferences_pb` shows no API key.
- A root `GrantStorage` grant takes effect without restarting the app.

## 2026-12-20 · F12 · Schedule and display

**Assumptions — needs frame.** No device was attached, so none of these were checked on the
frame. They are coded as the spec says:

| Assumption | Coded as | Check on the frame |
| --- | --- | --- |
| Auto brightness curve (F12 section 3) | `level = clamp(0.05 + 0.25 × log10(lux + 1), 0.05, 1)`, EMA alpha 0.2 on lux, sample every 2 s, changes < 0.03 ignored (`schedule.AutoBrightness`) | Brightness Auto in a dark and a lit room; tune the constants in `AutoBrightness` |
| `KEYCODE_SLEEP` turns the screen off even with `FLAG_KEEP_SCREEN_ON` still set | the window drops the flag first (state `Off` is published, then `Sleep` runs 300 ms later) | Active hours ending in 2 minutes with Screen off (F12 section 5) |
| `RTC_WAKEUP` exact alarm fires on time with the screen off on this Android Go build | `setExactAndAllowWhileIdle(RTC_WAKEUP)` to `ScheduleReceiver`; F11 whitelists Doze with root | screen turns on at the next start; `adb shell dumpsys alarm` lists `dev.maharshpatel.pframe.schedule.CHANGE` |
| No keyguard on the frame | a power-button or `Wake` wake shows PFrame directly | if a lock screen appears after wake, it needs a separate decision |
| The frame has a light sensor | none: falls back to system brightness and logs "No light sensor" | `adb shell dumpsys sensorservice` |

**Decisions within F12's scope:**

- Window rules (`ActiveHours`): a day's window starts that day; `end <= start` ends the next
  day, so `start == end` is 24 hours. A day with no window starts none, but the previous
  day's overnight window still runs into it (Fri 22:00–06:00 keeps Sat active until 06:00
  even if Sat is off). Touching windows are one span (no off-on at midnight). Times inside
  a DST gap move forward by the gap; in an overlap the earlier offset is used. Tested with
  Europe/London on 2026-03-29 and 2026-10-25.
- `nextChange` looks 8 days ahead; no change within that horizon means `null` (never).
- One exact alarm is kept at `min(nextChange, end of tap wake)`. `active` is also recomputed
  on every `AppClock.ticks` minute and settings change while the process runs.
- At process start: inactive → `sleep()`; active → nothing, except when started by the
  schedule alarm, which always calls `wake()`. `RootScreenController.wake()` then runs
  `RootCommand.Wake` (root) and brings `MainActivity` to the front whenever the screen is
  off, so a process killed during the night still turns the screen on at the window start.
  `wake()` is a no-op while the state is `On` and the screen is on.
- `ScreenController.sleep()` follows `settings.schedule.inactiveMode` (the contract has no
  separate dim call): Dimmed → `Dimmed(dimLevel)`; ScreenOff → root `Sleep`, or the black
  layer without root (also when `Sleep` fails). A mode or dim-level change while inactive
  applies `sleep()` again; switching ScreenOff (root) → Dimmed turns the screen on first.
- Power-button wake during inactive hours: a runtime `ACTION_SCREEN_ON` receiver; when
  inactive and the state is `Off`, it calls `wakeForMinutes(5)` (SCH-2), then the schedule
  sleeps again. `wakeForMinutes` never shortens a running wake.
- Bringing PFrame to the front uses F11's `LaunchReceiver.intent(context, LaunchReason.Wake)`
  as a broadcast, so F11 picks the overlay or root path and logs it.
- `ScreenController.setWindowBrightness(level)` is an override used instead of the brightness
  setting while `On` (clamped 0.01..1; null clears it). Dimmed and the black layer win over it.
- **F11 watchdog interaction (checked in code):** root `Sleep` makes `MainActivity` stop, so
  F11's heartbeat stops renewing; its last alarm fires up to 30 s later in the live process
  and is ignored (`AndroidAppWatchdog.shouldLaunch`: heartbeat with `activitySeen`). F12's
  sleep is therefore not fought. If the process dies before that last alarm, F11 restarts
  the app once; the new process sees inactive hours and sleeps again. The morning start
  comes from F12's alarm (`Wake` reason, never blocked by the watchdog), and `onStart` turns
  the heartbeat back on.
- **For F05:** call `schedule.BrightnessEffect(container)` once in the slideshow screen. It
  sets the window brightness and also owns `FLAG_KEEP_SCREEN_ON` (on while the slideshow is
  shown, off only when the screen was turned off with root; restored on dispose). F05 should
  not set the flag itself (or pass `manageKeepScreenOn = false` and follow
  `windowPlan(...).keepScreenOn`). Put `schedule.InactiveBlackLayer(container.screenController)`
  above the slideshow and overlays, stop the loop while the state is `Off`, and on a tap while
  the state is not `On` call `scheduleService.wakeForMinutes(5)`. The black layer is shown for
  every `Off` (with root the screen is off anyway).
- **For F09:** no UI is owned by F12; `ActiveHours.isActive` / `nextChange` are public if the
  schedule group wants to show "Screen turns off at …".
## 2026-12-20 · F10 · Source pickers

F10 has no **assumption** items of its own. It relies on F02's checked results (count through
`/search/statistics` with slow fallback; `albums`/`people` cached 5 minutes; absolute image
URLs). Choices where the spec is open:

- **Exclude-mode conflict follows the effective sources.** "Already included" disables an
  item in exclude mode only while All photos is off. With All photos on, `PoolQuery.from`
  ignores the include lists, so stale ids there must not stop the owner from excluding that
  album or person. Include mode always disables excluded items ("Already excluded").
  A selected item with a conflict can still be unselected.
- `SourcesPanel` comes in two forms: a stateless one (`photos`, `onChange`, `onOpenPicker`,
  `matchCount`, `onRetryCount`) and `SourcesPanel(container, navigator, photos, onChange)`,
  which runs the match count and opens the pickers with the current draft. **The stateful one
  collects `Navigator.photosResults` and hands each picker result to `onChange`; F08 and F09
  must not collect `photosResults` themselves** (each result is delivered once).
  `MemoriesSetting`, `MatchCountLine`, `SourceSwitchRow`, `SourceLinkRow` and `failureText`
  are public for F08/F09 to reuse.
- Match count: changes that give the same `PoolQuery` (memories, order, refresh hours) do not
  count again; a newer change cancels a running count (`collectLatest`), as F02's fallback
  paging can be slow. A failed count shows "Couldn't count photos" with a retry icon; the
  last good number is not shown with it.
- Counts are written with a no-break space between groups of three ("12 345"), as the spec
  writes them, not with the locale's separator.
- The Favorites switch is labelled "Favorites" (it is an ORed source, `PoolQuery.favorites`),
  disabled like albums and people while All photos is on.
- Selected ids the server no longer lists stay selected and show as a chip "Not on the
  server", so the owner can remove them; nothing is dropped silently.
- Load errors reuse the F08 texts (copied into `strings_pickers.xml`, since F08 is not built
  yet; F08 may switch to `pickers.failureText`). Retry reloads with `forceReload = true`.
- People grid: `GridCells.Adaptive(200.dp)` gives 5 columns at 1138 dp minus padding.
- Icons are vector drawables `pickers_*` with Material icon paths (no icon library).
## 2026-12-20 · F04 · Image pipeline

**Assumption: Immich `preview` images are already upright (SLD-7) — holds by the v3.4.2
server source; still needs one check on the frame.** No live server was available. In
`server/src/services/media.service.ts` (`extractOriginalImage`), a non-RAW original is
decoded with `orientation: null`, and `server/src/repositories/media.repository.ts`
(`getImageDecodingPipeline`) then calls sharp `rotate(undefined)`. In sharp 0.35
(`lib/operation.mjs`, Immich 3.4.2 depends on `^0.35.3`), `rotate()` without an angle is
`autoOrient()`: rotate and mirror from the EXIF `Orientation` tag, then drop the tag. For a
RAW file's extracted preview, the asset's EXIF orientation is passed explicitly
(`ORIENTATION_TO_SHARP_ROTATION`). The preview file is written from raw pixels
(`generateThumbnail` → `tag()`), so it carries no orientation tag and Coil's own EXIF
handling cannot rotate it a second time. So PFrame applies no rotation and does not call
`detail(id)` for orientation. Frame check: show a photo whose original has EXIF orientation 6
and confirm it is upright.

Decisions within F04's scope:

- Server cache headers: Coil 3 has no `respectCacheHeaders` any more. Its default
  `CacheStrategy` stores every 2xx response and serves the disk copy without asking the
  server, which is the spec's intent (tested with a `Cache-Control: no-store` response).
- The loader is built with `serviceLoaderEnabled(false)`, so Coil cannot pick up its
  service-loaded OkHttp fetcher with a default, unauthenticated client; the only network
  fetcher is `OkHttpNetworkFetcherFactory(callFactory = { immichHttp })`.
- Disk cache key: URL without query plus the `size` value, for example
  `https://<server>/api/assets/<id>/thumbnail#size=preview` (`ImageKeys.diskKey`). Changing the
  server URL starts a new cache, which is right for a different server. Memory cache keys are
  Coil's defaults (URL, size and transformation key), so the blurred copy has its own entry.
- The disk cache size is read when Coil first opens the cache: it waits up to 2 s for
  `SettingsRepository.firstLoaded()`, then uses `system.cacheMb` clamped to 100..4096.
- Background (section 2 step 4): `size(64, 40)`, `Scale.FILL`, `Precision.EXACT`, so the
  bitmap is 64 px wide for landscape and 40 px tall for portrait photos (it covers the
  photo's aspect; F05 draws it with `ContentScale.Crop`). It is made when `fitMode` is
  `FitBlur` **or** `overlays.style` is `Blur`, because F06's Blur panels need it in
  `FillCrop` too (otherwise they look Solid). A failed background leaves it null; the photo
  still loads.
- Blur: stack blur (triangular weights, edges clamped) on all four channels, then RGB × 0.75.
  It works on any size; on the frame the input is the 64×40 copy.
- Prefetch: the first ref gets the sharp request (memory and disk) plus its background; refs
  2 and 3 get a 64×40 decode with the memory cache off, which downloads the full preview to
  disk while decoding cheaply. Requests for one photo id are serialised by a per-id lock, so
  a `load` during a prefetch of the same photo waits and then hits the cache instead of
  downloading twice (Coil's de-dupe strategy is `@ExperimentalCoilApi`, so not used).
- Errors: Coil keeps no error body, so a JSON `Content-Type` stands in for "Immich wrote it"
  when mapping 401/403 through F02's `ErrorMapping`; 404 on `/assets/...` is `NotFound`.
  A preview URL that is not absolute (server not set) gives `BadResponse("server not configured")`
  without a request. More than 30 s gives `Timeout`.
- Memory: `TRIM_MEMORY_RUNNING_LOW` or a higher level (and `onLowMemory`) clears the memory
  cache; F05's strong reference keeps the photo on screen.
- `CoilImageServiceTest` runs Robolectric in `GraphicsMode.NATIVE`: the legacy shadows cannot
  decode with `ImageDecoder`, which Coil uses on API 29.

**On-device checks — need frame** (F04 section 8): 1 hour memory profile at 10 s interval
(flat heap, under 300 MB); `dumpsys gfxinfo` janky frames under 5 % during crossfades; the
EXIF orientation 6 photo above.
## 2026-12-20 · F03 · Photo pool

**Assumption: 100 000 photos are about 100 pages and about 10 MB in Room — checked, larger.**
Measured with a JVM test (Robolectric, file database, 100 pages of 1 000 rows with UUID ids):
**16 MB** for one generation, because of the three indexes (primary key, `generation, sort_key`,
`is_memory, memory_date`). A rebuild keeps the old generation until commit, so the peak is about
32 MB. Inserting took about 5 s on the desktop JVM. Fine for the frame's storage; the on-device
build time is **needs frame**.

Decisions where the spec leaves room or could not be followed literally:

- **`pool_asset` primary key is (`id`, `generation`)**, not `id` alone. With `id` alone the new
  generation cannot be inserted next to the old one, and "if any page fails, delete the new
  generation's rows and keep the old pool" would be impossible. Memory rows (`mem:<id>`) have
  `generation = 0` and are not touched by the generation commit; they are only replaced by
  `refreshMemories()`. `pool_meta` has a `key` column (always 0) as its primary key;
  `query_hash` is a SHA-256 hex string; `built_at` is epoch millis.
- **Build progress**: `SearchPage.total` is per page (F02), so `countMatches` runs in parallel
  with the paging and is used when it arrives; until then the old pool size is the estimate (0
  progress on a first build). It is cancelled when the paging ends, so a key without
  `asset.statistics` (slow counting fallback) never delays the build.
- **`query_hash` includes `photos.order`** so switching Shuffle/NewestFirst rebuilds with the new
  `sort_key`s. Memories mode and refresh hours are not in the hash: a memories mode change
  reloads memories (and the exclusion set), a refresh-hours change re-enqueues the worker with
  `UPDATE` (start uses `KEEP`, as the spec says, so a changed interval would otherwise never apply).
  The worker's first run is one interval after enqueueing; the first build comes from the settings
  collector instead. `PoolRefreshWorker` returns `retry` when the build failed.
- **Settings collector**: `(isConfigured, query_hash)`, `distinctUntilChanged`, debounced 2 s. It
  rebuilds when configured and either the hash differs from `pool_meta.query_hash` or the pool is
  empty. This covers first run after setup, app start with an empty pool, and settings changes
  (the spec's "after leaving settings" is approximated by "2 s after the last change"; the pool
  cannot see navigation). The collector's rebuild waits for a running build instead of being
  dropped, so a settings change during a periodic build is not lost; `rebuild()` calls from
  others are dropped while building, as specified.
- **Exclusion set** (step 6): runs after the commit and before `refreshMemories()`, with
  `PoolQuery(allPhotos = false, albumIds = excluded)` and `PoolQuery(allPhotos = false, personIds
  = excluded)`, both with `includeArchived = true`. On failure the old set is kept. When it
  succeeds, memory rows of excluded assets are deleted at once.
- **"Keeps only IMAGE assets"** is done by F02: `PhotoRef` has no type, and `memoriesFor` returns
  images only. `MemoriesWithImmichTest` checks it end to end with the real F02 repository.
- **Midnight**: the in-app coroutine is a collector of `AppClock.ticks` that reacts to a date
  change (testable with `FakeAppClock`); the exact `AlarmManager` alarm (`RTC_WAKEUP`,
  `setExactAndAllowWhileIdle`, 00:00:30) is re-armed at start, at each date change and when it
  fires. Either one only refreshes when `memories_date != today` and no retry for today is
  running. `memories_date` is set only after a successful load, so the retry backoff (1, 5, 15,
  then every 60 minutes, until success or the date changes) is the only retry path.
- Memory rows of a date other than today are ignored by every query even before they are
  deleted, so the switch at midnight happens at the next `next()`.
- `MixIn` memory keys are random between the lowest and highest unshown normal key. `First`
  starts each new round with a new random order of today's memories.
- `markShown(id)` records both `id` and `mem:<id>` in `shown` when both rows exist, so the photo is
  not shown again in this cycle by either row.
- **Back stack**: `next()` after `previous()` returns the next back-stack entry and `markShown`
  of it only moves the cursor. `markShown` of any other id drops the forward part. `drop(id)` also
  removes the id from the back stack.
- **New cycle** (Shuffle): reshuffles normal rows with a new seed (clock millis), then moves any
  of the last 10 shown photos found among the first 10 of the new cycle to the end. NewestFirst
  keeps its order.
- **Offline, nothing cached left in this cycle**: rather than returning null forever (which would
  freeze the frame on one photo once all cached photos were shown), `next()` repeats cached
  photos already shown this cycle, least recently shown first. With an empty cache it returns
  null, as specified. The scan of uncached rows is not capped (20 per batch); on a 100 000-photo
  pool with a small cache it can take a while (**needs frame**).
- `peekNext` in offline mode also returns only cached photos.

**On-device checks: needs frame.** Build time and memory for the owner's library while photos
are showing; the midnight alarm firing with the screen off; `pool-refresh` visible in
`adb shell dumpsys jobscheduler`.

## 2026-12-20 · F09 · Settings screens and log viewer

F09's spec marks no facts as **assumption**. Choices where the spec leaves room:

- **Draft merge.** Leaving applies `SettingsDraft.merge(current, draft, server)` inside one
  `update`. Fields that other screens save while settings are open keep their stored value:
  `weather.place` (F07's location screen saves at once) and `system.useAsHome`,
  `previousHome`, `setupHintShown` (F11 / setup). The draft is applied in `appScope`, so the
  write finishes even though navigation happens at once.
- **Server change** = normalised URL, trimmed API key or headers (blank rows dropped) differ
  from the stored ones; `photos.example.com/` and `https://photos.example.com` are no change.
  Before Test connection the draft is validated with F01's `ServerUrl` and `HeaderNames`, a
  header with a name needs a value ("Value needed"), and the API key must not be empty; a
  validation failure shows the same Fix / Discard dialog without calling Immich. A server
  that already passed Test connection in this session is not tested again on leave. A passed
  test stores the normalised server with `isConfigured = true`.
- The F08 header editor and Test connection lines are not merged yet (F08 is in the same
  wave), so F09 has its own in `settings` with the F08 texts (failure texts through F10's
  public `pickers.failureText`). A failure maps to a step: `ServerTooOld` → version,
  `InvalidApiKey` → API key, `MissingPermission` → permissions, everything else → reach server.
- **Immich server version** in About is the version from the last successful Test connection
  in this session (nothing stores it); before that it says "Run Test connection to see it".
- **Exit** applies the draft without untested server changes, then `exitOnPurpose()`, then
  `finishAndRemoveTask()`. Open Android Settings, the overlay permission screen and the Home
  chooser all call `watchdog.exitOnPurpose()` first.
- **Use as Home**: the switch shows the stored `useAsHome` (F11 saves it), so a failed
  `enable` leaves it off and shows the reason plus F11's "Pick PFrame, then Always" hint.
  `homeRole.isHome()` runs on every resume (records a chooser choice, F11).
- **Import** (F01 `importFrom`, then confirm): API key and header values missing from the
  file are kept when the file's server URL equals the stored one; the Home app state is
  never imported. Everything but the server is applied at once; the imported server goes
  into the draft, so leaving settings tests it like any server change.
- **Brightness**: the slider updates the draft while dragging and stores on release; mode
  changes store at once. While the Schedule group shows Manual, the settings window itself
  uses that level so the owner sees it (system brightness otherwise; F12's
  `BrightnessEffect` runs only on the slideshow).
- An invalid weather API URL (not `https://` with a host) is shown as an error and the
  stored URL is kept when applying.
- Sliders: interval uses the spec's 10 steps; transition length 0.5 s steps; boot delay 5 s
  steps; cache size 100, 250, 500, 1000, 1500, 2000, 3000, 4096 MB; dim level 1 % steps.
  A stored value between steps shows the nearest step and is only changed when moved.
- The Photos group collects `PhotoPool.state` only once it is first shown, so opening
  settings does not create the pool. Reason: `AppShellTest` builds a real `AppContainer` on a
  plain `Application` without WorkManager, and creating `RoomPhotoPool` there crashes a
  background coroutine (see `docs/CONTRACT_REQUESTS.md`).
- Extra rows not in the catalog: Autostart status with the overlay button (F11 section 6),
  Clear cache as its own row, Dim level, and a debug-only Test crash button.
- Licences list: AndroidX/Compose/Material 3/Room/DataStore/WorkManager, Kotlin and kotlinx,
  Coil, OkHttp/Retrofit (Apache 2.0), Open-Meteo data (CC BY 4.0) and F06's
  `overlays_icons_license`.
- Log viewer: "Copy path" copies and shows `adb pull <Log.logDirectory>`; Share is a
  disabled button; a Reload button reads the file again.

**On-device checks — need frame:** two-pane layout and keyboard (`imePadding`) at
1280×800; storage permission prompt for export/import when root `GrantStorage` is not
available; Exit with and without PFrame as Home; brightness preview on the Schedule group;
`ANDROID_ID` shown in About.
## 2026-12-20 · F08 · First-run setup

F08's spec marks no facts as **assumption**. Choices where the spec leaves room:

- **Steps are a state machine, not a nested `NavHost`.** `SetupViewModel.step` is a
  `SetupStep` whose `route` is `setup/welcome` … `setup/location`; the screen swaps the step
  content and system Back goes one step back. Reasons: the flow is strictly linear, Next is
  gated by ViewModel state, and resume must land on a stored step, which a nested graph's
  start destination makes awkward. The pickers (F10) still navigate on the app's
  `NavController` through `Navigator`; the setup ViewModel lives on the `setup` back stack
  entry, so drafts survive the trip.
- **Resume draft in F08's own DataStore file** `setup_draft.preferences_pb` (key
  `setup.draftJson`: step route, URL as typed, header names), written on every change of
  those, not into `Settings`. Writing the draft URL into `Settings.server` would change the
  active configuration during "Run setup again" before Test connection passes. The draft is
  removed at Finish and at Cancel.
- **SavedStateHandle holds step, URL, header names and the photo draft, not the API key or
  header values** (CON-7: saved instance state is a plain Bundle). After process death the
  key and values come back from the saved settings if a server was configured, otherwise the
  owner types them again. Rotation is not an issue (landscape only; the ViewModel survives).
- **Test connection success saves at once** (URL, headers, key, `isConfigured = true`) with
  one `SettingsRepository.update`; F01 encrypts the secrets with the `SecretStore`. This is
  what the section 6 test asks, and step 5's live match count needs the saved server. Any
  edit of URL, headers or key afterwards resets the test, and Next on step 4 needs a new pass.
  Finish then saves the photo sources, sets `isConfigured` again, calls
  `PhotoPool.rebuild("setup finished")` in `appScope` and opens the slideshow (back stack
  cleared by `Navigator.toSlideshow`). Finish without a passed test and without a configured
  server (only possible after an odd resume) goes to the key step instead.
- **Inputs are validated before `update`** with `ServerUrl.normalizeToString` and
  `HeaderNames.validate` (F01 is lenient); errors are inline: http → "PFrame needs https…",
  other scheme → "Use an https:// address.", otherwise "This is not a valid server address.";
  header name empty → "Name needed", reserved → "<name> is set by PFrame", else the allowed
  characters. A row with a name and an empty value shows "Value needed". Header names are
  trimmed when sent and saved. Duplicate names are allowed (F01 allows them).
- **Checklist from one call.** `testConnection` returns only the final `Outcome`, so while it
  runs "Reach server" spins and the rest wait. On failure, the failed line is chosen by
  failure type (F02 section 5 order): `ServerTooOld` → Server version; `InvalidApiKey` and
  `MissingPermission` → API key; everything else → Reach server. Lines before it are ticked.
- **Missing permissions are a warning, never a blocker** (spec section 3), including
  `asset.statistics`, which F02 lists and without which counting is only slower. The welcome
  step lists the 6 needed read permissions and calls `asset.statistics` optional.
- **F08 owns the CON-6 error texts** (`strings_setup.xml`, `SetupRules.failureText`, which
  returns a `UiText` so the mapping is unit-tested without Android). `ServerTooOld` uses the
  failure's `required` version (3.4.0 today) instead of a fixed "3.4.0". The "other" detail
  is the same as F10's copy: `BadResponse.detail`, `HTTP <code>`, `HTTP 404`, `root`, or the
  cause's class name. F10's `pickers.failureText` is a copy and can be switched to these
  strings later (F13).
- **Import settings (welcome step)** reads `SettingsFiles.defaultFile()` with
  `importFrom`, shows a confirmation (server, number of headers, whether secrets are in the
  file). On confirm, every group except `server` is saved at once; the server URL, headers
  and key go into the drafts, so they become active only when Test connection passes. If
  F01 returns `MissingPermission("storage")`, setup asks for the storage permissions once and
  retries.
- **Cancel** is shown on the welcome step when a server is already configured ("Run setup
  again"), so the owner is not trapped in setup (setup is opened with a cleared back stack).
  It drops the draft and opens the slideshow; saved settings are unchanged.
- **Location step**: F07's `LocationPicker` saves the place itself; "Skip, no weather" and
  Finish both finish (skip does not clear a place chosen earlier). Next is labelled "Finish"
  there, and "Skip" on the headers step while there are no rows.
- `photoPool` is passed to the ViewModel as a provider and read only at Finish, so opening
  setup does not create the pool (which would start WorkManager in `AppShellTest`).

**On-device checks — needs frame:**
- `imePadding()` with the manifest's `adjustResize` (no edge-to-edge): the focused field must
  sit above the keyboard without double padding on the frame's keyboard.
- The storage permission prompt for Import on the frame's Android Go build.
- A full first run against the owner's server, including a proxy that needs custom headers.
## 2026-12-20 · F05 · Slideshow

**Assumption: a swipe down starting below the top 15 % opens settings when it is longer than
200 dp — needs frame.** Coded as the spec says (`GestureRules.LONG_SWIPE_DP`); drop it if it
misfires on the real screen. The other gesture thresholds (top 15 %, 80 dp, thirds) are the
spec's and covered by `GestureRulesTest`.

Decisions that differ from the spec or fill a gap:

- **`FLAG_KEEP_SCREEN_ON` is owned by F12**, superseding F05 section 6: the slideshow calls
  `schedule.BrightnessEffect(container)` once and never sets the flag itself.
  `InactiveBlackLayer` is drawn above the photo, overlays and status marks; the gesture
  handler sits on the root, so touches still reach it.
- **Screen state:** the loop does not start a turn while `ScreenController.state` is `Off`; a
  turn that fell due meanwhile runs as soon as the screen is on again. Any gesture (tap or
  swipe) while the state is not `On` calls `scheduleService.wakeForMinutes(5)` and does
  nothing else (no navigation, no pause).
- **Not configured** (F05 section 8): without a configured server the screen creates nothing
  (no ViewModel, no pool, no loop), shows "No server is set up. Tap to set up." and any touch
  opens `setup`. It opens `setup` by itself only when the server stops being configured while
  the slideshow is shown (remembered with `rememberSaveable`). Reason: `MainActivity` already
  starts at `setup` without a server, and F00's `AppShellTest` shows the slideshow route with
  default (unconfigured) settings on a plain `Application`, where an automatic redirect or
  creating the real pool (WorkManager not initialised) would fail it.
- **State shape:** `Frame.Single`/`Split` hold `SlidePhoto(ref, loaded)` (the ref gives the
  memory "years ago" value) plus a `key` per shown frame and its `direction`.
  `SlideMessage.Loading(progress)` has a nullable progress (unknown unless the pool is
  `Building`). `SlideshowUiState.details` holds `PhotoDetail`s of the photos on screen; they
  are fetched only when one of the photo info overlays is on.
- **Messages:** `NoPhotos` when the last `next()` returned null and the pool is `Empty` (drawn
  over the last photo if there is one); `Loading` only while nothing was shown yet. Once a
  photo was shown, no turn ever clears it.
- **Load failures:** `NotFound` drops the photo and tries the next (max 5 per turn, then one
  interval). `BadResponse`/`Unknown` (undecodable) drop the photo on its second failure, so a
  broken file cannot block F03's pool, which returns the same unmarked photo again. Any other
  failure (connectivity, auth) keeps the current photo and waits one interval; nothing is
  dropped.
- **Waiting:** a turn with no photo available ends early when `PhotoPool.state` changes (for
  example the first build finishing), not only after one interval. Taps queue commands; a
  right tap shows the next photo and restarts the interval; resuming from pause restarts the
  full interval.
- **Split view:** the first ref in `peekNext(10)` (other than the photo itself) with
  `height > width` is loaded; only that one candidate is tried per turn. Split halves are
  always fitted over their own blurred background (when F04 made one), with an 8 dp black gap,
  so each half is 4 dp narrower than the halves F06 lays out its info blocks in.
- **Previous:** skips back-stack photos already on screen (so going back from a split frame
  does not show its left photo alone), shows a `Single`, and calls `markShown`, which F03
  ignores for back-stack entries. The next turn replays the forward back stack.
- **Transitions:** an `Animatable` (linear, `transitionMs`) read inside `graphicsLayer`
  instead of `animateFloatAsState`, so only the draw phase runs per animation frame. Slide
  moves only the incoming frame over the outgoing one (from the left when going back). The
  ViewModel drops the outgoing frame after `transitionMs`.
- **Immersive mode** is undone (bars shown, decor fits system windows) when the slideshow
  leaves composition, so settings screens keep their normal layout.
- **Recovery** (section 7): the probe is `searchPage(PoolQuery.from(photos), null, pageSize = 1)`;
  its success clears F03's offline mode through `lastCallFailure`. Stale means pool `Empty`,
  `Failed`, or `Ready` older than `refreshHours`; the check also runs when offline mode ends
  through another call before a probe succeeds. `registerDefaultNetworkCallback.onAvailable`
  ends the current backoff wait at once.
- **Not done here:** NFR-5's "show the newest cached photo first" — F05 has no contract to ask
  the pool for its newest cached entry; the first photo is whatever `PhotoPool.next()` gives.

**On-device checks — need frame** (F05 section 10): 24 h run at 10 s (no stutter, flat
memory); Wi-Fi off 10 minutes (offline mark, keeps going from cache, recovers by itself); the
three tap zones and the swipe down with a finger; immersive mode staying hidden after a
transient swipe.

## 2026-12-20 · Orchestrator · Between Wave 3 and Wave 4

- `PhotoPool.nextCached()` added (see CONTRACT_REQUESTS "F05 · First frame from cache"). The
  slideshow's first frame after start is the first cached unshown photo in pool order, not the
  newest cached one; F13 measures NFR-5 against this.
- `AppShellTest` initialises a test WorkManager (CONTRACT_REQUESTS "F09 · AppShellTest container").
- Accepted F05's section 8 change: with no server configured the slideshow shows "No server is
  set up. Tap to set up." instead of redirecting by itself. `setup` is already the start route
  when no server is configured, so this covers Home pressed during setup.
- Follow-ups for F13 (not blocking): F02 `core.net.ServerUrls.normalize` and F01
  `core.store.ServerUrl.normalize` are two copies of one rule; F08 and F09 each have a header
  editor and Test connection lines, and F10 `pickers.failureText` copies F08's texts; lint
  `UseKtx` warning in `images/BlurTransformation.kt`.


## 2026-12-20 · F13 · Integration and release

No frame and no Immich server were attached, so this pass covers everything that can be done
off-device. Every on-device check is listed in `docs/ACCEPTANCE.md` as **needs frame**.

**No fakes in release (F13 section 1 item 1).** `app.NoFakesInReleaseTest` builds the real
`AppContainer` under Robolectric, creates every object it holds and walks their fields (PFrame
classes and Kotlin `Lazy` holders) by reflection: no class from `core.contracts.fakes` is
reachable. It also checks that no `src/release` or `src/debug` sources replace `main` (so the
debug graph it walks is the release graph), and scans `src/main` so a fake is referenced only
inside a preview function (`pickers.PickerScreens.previewState`) or a `*Previews.kt` file
(`overlays.OverlayPreviews`). The Gradle scan was chosen over a custom lint check: a lint check
needs a separate lint module, which is a build-file change.

**Static wiring review of `AppContainer`, `PFrameApp`, `MainActivity` and every
`<Feature>Module`: no bug found.** Every module returns its real implementation; the OkHttp
clients share one base (F02's `NoStrayOkHttpClientsTest`); `start()` creates settings, pool,
weather and schedule and runs F11's start actions; WorkManager gets the pool's worker factory;
the watchdog is told about foreground, Home and Exit; the slideshow applies F12's brightness
and calls `nextCached()` for the first frame. One test-only finding: F12's `screenOnEvents`
registers a not-exported receiver through `ContextCompat`, which below API 33 checks the
`<pkg>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` that androidx.core adds to the merged
manifest. Android grants it to the app itself; Robolectric does not, so a JVM test that builds
the whole container must grant it (the new test does). No app change.

**Follow-ups from "Between Wave 3 and Wave 4":**

- **One server URL rule.** F01 `core.store.ServerUrl.canonical` is now the only shape rule
  (trim, default `https://`, lower-case scheme and host, drop default port, query, fragment,
  trailing `/` and `/api`); `ServerUrl.normalize` adds the HTTPS-only check, and F02's
  `core.net.ServerUrls.normalize` delegates to `canonical`. Behaviour change in F01: a URL
  typed with a query or fragment (`https://x/api?x=1`) used to be stored with them; now it is
  stored as `https://x`, as F02 already sent it. Test: `ValidationTest.f01AndF02ShareOneUrlRule`.
- **Test connection lines.** F09's `TestLines` now renders F08's `setup.checklist`, so setup
  and settings show the same four lines and texts. This fixes one difference: F09 marked a
  `MissingPermission` failure on the Permissions line, F08 (and its spec, section 3) on the API
  key line; both now use F08's rule. F09's seven `settings_test_*` line strings were removed.
  Test: `SettingsRulesTest.testLinesUseSetupChecklist` replaces `testStepOfEachFailure`.
- **Error texts.** F10's `pickers.failureText` now returns F08's `SetupRules.failureText`;
  the eight copied `pickers_error_*` strings were removed.
- **Header editor: not merged.** Both editors already validate with F01's `HeaderNames`, so
  the rules are shared. The composables differ in their state: F08 edits `HeaderRow`s with
  stable ids that are saved in the resume draft, F09 edits the `HeaderPair`s of the settings
  draft. Merging them is a UI change that can only be checked on the frame, so it is left for
  after v1.
- **Lint `UseKtx`** in `images/BlurTransformation.kt`: `createBitmap(width, height)` from
  core-ktx.

**Flaky tests fixed.** `weather.DataStoreLastWeatherStoreTest` and
`setup.DataStoreSetupDraftStoreTest` open a second DataStore on the same file right after
cancelling the first one's scope. Cancel does not wait, so under load the second store saw
the first still active and `read()` swallowed the error as null (seen once in a full run).
Both tests now `cancelAndJoin()` the scope. Test code only.

**Release.** `versionName` 1.0.0, `versionCode` stays 1 (no earlier release was published).
`CHANGELOG.md` added. No release keystore is configured on this PC
(`~/.gradle/gradle.properties` does not exist), so `assembleRelease` builds only an unsigned
APK; `scripts/install.sh` stops with a message in that case. `v1.0.0` is not tagged: F13
section 5 tags it only after the acceptance checklist passes on the frame.

**Scripts.** `scripts/install.sh`, `logs.sh`, `soak.sh`, `gfx.sh` (F13 section 2), plus
`startup.sh` (NFR-5, waits for the slideshow's first `Showing` log line) and `wifi-toggle.sh`
(NFR-7, root `svc wifi` scheduled on the frame itself because adb over Wi-Fi drops with it).
All POSIX `sh`, pass `sh -n`, take the address only from `FRAME`, and share `scripts/frame.sh`.
The `dumpsys meminfo` and `gfxinfo` parsing follows Android 10's format but is **needs frame**.

## 2026-12-20 · Orchestrator · Cosmetic pass (owner request)

- New setting `overlays.textColor` (`White` / `Auto`, default `Auto`); see CONTRACT_REQUESTS.
  The product settings catalog gains a "Text colour" row in the Overlays group.
- Clock uses a bundled open-licence font (Outfit, OFL) at bold weights, larger sizes; its
  licence line is listed in About.
- Photo info lines get small leading icons; weather shows on two lines.


## 2026-12-20 · F09 · Cosmetic pass

- **Segmented choices** (`settings.Segmented` and F10's `MemoriesSetting`) fill the row width
  with equal-width segments; labels are one line. Cause of the wrapping/clipping: M3's
  `SingleChoiceSegmentedButtonRow` is `width(IntrinsicSize.Min)`, which sizes each segment
  to its longest word. Fit mode labels are now "Fit + blur" / "Fill + crop" (and the blur
  hint "Only for Fit + blur"). `MemoriesSetting` puts its choice under its title, so F08's
  setup step 5 changes the same way. `SettingsLayoutTest` (native graphics, 1138×711 dp)
  checks every segment label in every group. `hasVisualOverflow` is not usable there: the
  semantics text layout is built at the full constraint width and always reports a width
  overflow, so the test checks line count, `didExceedMaxLines`, line end and line width.
- **Slider value bubble**: `SliderRow` uses the `SliderState` overload with a custom thumb
  (`SliderDefaults.Thumb` plus a bubble that takes no layout space) and shows the row's value
  text while the thumb is pressed or dragged. The value on the right stays. The Schedule
  group's brightness slider (not a `SliderRow`) has no bubble; its percent is next to it.
- **Black text**: the settings and log viewer screens have no `Surface`, so `Text` without a
  colour used the default `LocalContentColor` (black) on the black background. Seen on the
  date format samples, the group title, Test connection line titles, the days label, day
  rows, the brightness percent, licences and the whole log viewer. `SettingsContent` now
  provides `onBackground` as content colour, and those texts set their colour. Pickers'
  texts all had colours. `SettingsLayoutTest.noTextIsDrawnBlack` checks every group.
- Date format rows: radio, example ("Sun, 20 Dec"), then the pattern in small muted text,
  all left-aligned.
- New Overlays row "Text colour" (White / Auto) for `overlays.textColor`, in
  `SettingsCatalog` as `text_color`. About lists "Outfit font, SIL Open Font License 1.1".

**Needs frame:** segment widths and the slider bubble position at 1280×800; touch-drag
bubble on the real panel; setup step 5 Memories row.
## 2026-12-20 · F06 · Cosmetic pass

Owner-approved changes to F06 sections 4 and 5:

- **Clock font:** Outfit (SIL OFL 1.1), static Bold and SemiBold TTFs from Outfit's own repo
  (`Outfitio/Outfit-Fonts`, `fonts/ttf`) as `res/font/overlays_clock_bold.ttf` and
  `overlays_clock_semibold.ttf`. google/fonts ships only the variable `Outfit[wght].ttf`;
  static files avoid depending on variable-font weight support on API 29. The licence (same
  text in both repos) is `docs/licenses/Outfit-OFL.txt`; the About line is the string
  `overlays_clock_font_license`. Time is Bold with `tnum` (Outfit has the feature); the date,
  AM/PM marker and weather lines are SemiBold. The marker aligns to the time's baseline.
- **Sizes (sp):** time 64 / 88 / 112, date 22 / 28 / 34, info unchanged (16 / 20 / 24). The
  marker is 0.36 × time; weather line 1 is 1.4 × date.
- **Shadow:** three layers in every style: black 75 % blur 12 dp (1.5 dp down), 60 % blur
  4 dp, 90 % blur 1 dp (tight outline). Icons use the same layers as blurred alpha masks.
- **Auto colour** (`overlays.textColor == Auto`, pure rules in `OverlayColors`): each panel
  samples the part of `OverlayPhoto.background` under itself with the Blur panel's crop
  mapping. Mean colour plus chroma-weighted circular mean hue. The background seen by the
  text is the sample ÷ 0.75 (None), × 0.55 / 0.75 (Solid) or × 0.7 (Blur, which draws the
  dimmed bitmap). Whichever of white or black contrasts more decides dark vs bright: dark →
  HSL pastel (lightness 0.86 → 0.94, saturation 0.25 + 0.35 × chroma, 0 for greys) with a
  black shadow; bright → deep tone (lightness 0.22 → 0.10), then #141414, with a white shadow
  at 75 %. The first candidate reaching 4.5:1 wins, else white / pure black (mid-grey photos
  need pure black). The first value is applied at once; later changes fade over 2 s (the
  default transition; `OverlayLayer` does not get the slideshow settings). White setting, or
  no background, keeps white text and a black shadow. The picked ink is exposed as a test-only
  semantics property.
- **Info icons:** Material Symbols Outlined `history`, `calendar_today`, `location_on`,
  `person`, `notes` as `overlays_ic_memory/date/place/people/description` (tint set to white,
  drawn in the ink colour). 0.9 × text size, centred on the first line, always at the start of
  the line (right corners too). In split view the "description fits one line" check subtracts
  the icon's width.
- **Weather:** two lines: icon (1.1 × line height) and temperature, then
  `Partly cloudy · H 21° L 12°` (`OverlayFormat.weatherDetail`). Both lines follow the clock
  corner's alignment.

## 2026-12-20 · Skip photos of hidden people

- **Where checked:** at display time in F05 (`SlideshowViewModel.stepForward`), not in the pool
  query. Immich 3.4.2 search has no hidden-person filter, and a `personIds none` list of every
  hidden person could be thousands of ids (most hidden faces are unnamed).
- **How:** before decoding the next photo, `immich.detail(id)` (already used for the overlay,
  LRU of 30) is read; `hasHiddenPerson` true means `pool.drop(id)` and the next photo is taken.
  Skips do not use one of the 5 load attempts, but at most 20 per turn, then the next photo is
  shown anyway. The split-view partner is checked the same way.
- **Offline or detail error:** the photo is shown (fail open, so a flaky server never blanks
  the frame).
- **Dropped means gone until the next rebuild:** the pool rebuild (every 12 h or on settings
  change) puts the photo back, and it is dropped again when reached. Turning the setting off
  needs no rebuild for photos not yet dropped.
- **Not covered:** photos shown going back (`previous`) are not re-checked; memories go through
  the same `next()` so they are checked too. A photo with both a hidden and a visible person is
  skipped. Overlay people names still come from `PhotoDetail.people`, which includes hidden
  people's names (unchanged).
- **Assumption, unverified on a server:** `GET /assets/{id}` returns hidden people in
  `people` with `isHidden: true`. Covered by a MockWebServer test only; check on the frame.

## 2026-12-20 · Detail prefetch

- **What:** F05 `DetailPrefetcher` loads `immich.detail` for the next 20 photos after each photo
  is shown, and loads again when 5 or fewer of the upcoming photos still have their details
  (it tops up to 20 ahead, so about 15 new requests). Only runs when "skip hidden people" or an
  info overlay is on. The first failure ends a run, so an offline frame does not queue
  requests; the next photo tries again.
- **Why:** the hidden-person check and the info overlay read the details before showing a
  photo; without prefetch each one waits for a request.
- **Cache size:** F02's LRU stays at 30. At most 20 ahead plus the current one and the split
  partner fit.

## 2026-12-20 · Phones and tablets: foundations (F00, orchestrator)

Owner decisions: PFrame also runs on phones and tablets. The app rotates freely; kiosk
behaviour sits behind "Dedicated frame mode"; text and controls scale by window size;
targetSdk goes to 37; an "Exact timing" setting asks for exact alarms. **Rule: the frame
behaves as before.**

- **Frame mode:** `Settings.System.frameMode: FrameMode { Auto, On, Off }`, default `Auto`,
  stored as `system.frameMode`. `FrameMode.isActive(root)` is `On`, or `Auto` with root
  `Granted`. The new contract `DeviceMode.frameModeActive` combines it with
  `RootShell.status`. While root is `Unknown` (before the probe, e.g. in the boot receiver),
  `Auto` uses the last probe result saved in `pframe_system` prefs (`lastRootStatus`). The
  frame has root, so it is in frame mode with no migration.
- **Exact alarms:** `DeviceMode.exactAlarmsAllowed` is `AlarmManager.canScheduleExactAlarms()`
  on Android 12+, true below. `refresh()` reads it again; `MainActivity.onResume` calls it.
  `SCHEDULE_EXACT_ALARM` is declared.
- **Implementation:** `system.AndroidDeviceMode` is written by F00 (not F11) so F09, F11 and
  F12 agents can build on it in parallel; F11 owns it from here.
- **Orientation:** no manifest lock. `MainActivity` sets `SCREEN_ORIENTATION_LANDSCAPE` in
  frame mode, else `UNSPECIFIED`. Android 16+ ignores the lock on large screens (accepted).
- **Window size:** `core.ui.WindowSize` from `Configuration.screenWidthDp/screenHeightDp`
  (no window-size-class library: not in the allowed list). Compact <600 dp, Medium <840 dp,
  else Expanded; `isShort` under 480 dp tall. `textClass` is Compact for short windows, so a
  phone on its side (891x411 dp) does not get the frame's type. The frame (1138x711) is
  Expanded with `PFrameTypography` unchanged.
- **Type:** `PFrameTheme` provides `LocalWindowSize` and picks `PFrameTypography`,
  `PFrameTypographyMedium` or `PFrameTypographyCompact`. The 20 sp settings body rule now
  applies to Expanded; 16 sp on smaller windows.
- **Tests:** `robolectric.properties` now defaults to the frame (`w1138dp-h711dp-land`),
  so existing tests see the frame as before. `PHONE_QUALIFIERS` and friends are in
  `core.ui.Previews`; `AppShellPhoneTest` and `AppShellPhoneLandscapeTest` repeat the shell
  test on a phone.
- **targetSdk 37** (was 29, F00 section 1). Effects on the frame (Android 10): none, since a
  target only changes behaviour on Android versions that know it. Phones and tablets:
  storage permissions are `maxSdkVersion="29"` (F01 export uses the file picker on 11+, F09),
  a HOME `<queries>` entry for the Home role, exact alarms may be denied (F03, F11, F12 fall
  back), and edge to edge is enforced on 15+. `MainActivity` calls `enableEdgeToEdge()` on
  Android 15+ only; older Android keeps the system bars, because the slideshow's immersive
  mode restores `decorFitsSystemWindows` for other screens.
- **ABI:** `armeabi-v7a` and `arm64-v8a`; no x86_64, so lint `ChromeOsAbiSupport` stays
  disabled. Lint `OldTargetApi` and `ExpiredTargetSdkVersion` are no longer disabled.
- **Backup:** `allowBackup="false"` does not stop device-to-device transfer on Android 12+, so
  `dataExtractionRules` excludes every domain from cloud backup and device transfer (the API
  key and header values must not move to another device; settings export is the way).

## 2026-12-20 · Phones and tablets: kiosk gating and alarms (F03/F11/F12)

Rule kept: the frame behaves as before. It has root, so frame mode is active (`Auto` +
`Granted`), and it runs Android 10, where exact alarms are always allowed and none of the
Android 14+ launch code runs.

- **One frame mode rule.** `system.FrameModeRule.isActive(mode, root, lastRoot)` is used by
  `AndroidDeviceMode`, `BootReceiver` (through the pure `bootAction(settings, root, lastRoot,
  isHome)`) and the watchdog. While root is `Unknown` in this process, `Auto` uses the saved
  last probe result. `FrameModeGate.isActiveProbing` probes root once when `Auto` has nothing
  to go on (not probed and never saved, e.g. the first boot or heartbeat after an update from
  a build without the saved status), so the frame keeps restarting in that case too.
- **Receivers decide from loaded settings,** not from `DeviceMode.frameModeActive`, which in a
  fresh process may still be built from default settings.
- **Watchdog outside frame mode:** `restartEnabled` is false (no heartbeat alarm, no crash
  restart), `onUserLeaveHint` does nothing, and `shouldLaunch` refuses every reason,
  including `Boot` and `Wake`. In frame mode the order of checks is as before; `Boot` and
  `Wake` now wait (5 s at most) for settings like restarts already did.
- **Home app:** `AndroidHomeRole.enable()` outside frame mode returns
  `Err(Failure.Unknown(IllegalStateException("Not in frame mode")))` without touching the
  alias or root (no failure type fits better and `core.model` is frozen; F09 hides or explains
  the switch). `disable()` always works. If PFrame is Home when frame mode turns off it stays
  Home and a warning is logged (`watchFrameMode`, started by `SystemModule`).
- **Root actions at start** (`AllowOverlay`, `WhitelistDoze`) still run whenever root is
  granted, as before, also with frame mode `Off`: they only make the app more reliable and
  never change what the owner sees.
- **F12 outside frame mode or without root:** `RootScreenController` never runs `Sleep` or
  `Wake` and never brings PFrame to the front; Screen off uses the black layer at lowest
  brightness. New `keepOnWhileInactive` (true only in frame mode with root) feeds
  `windowPlan(..., keepOnWhileInactive)`, so `Off` and `Dimmed` drop `FLAG_KEEP_SCREEN_ON`
  and the device's own timeout applies. `BrightnessEffect` is only used in the slideshow and
  clears the flag on dispose, so keep-screen-on already applied only while the slideshow
  shows. Frame mode `On` without root also drops the flag while inactive (a change from F12
  section 2's no-root column, which assumed the frame).
- **Alarms:** one `system.AlarmSetter` per process (`SystemModule.alarmSetter`) used by F11
  launch alarms, F12's schedule alarm and F03's midnight alarm. Exact
  (`setExactAndAllowWhileIdle`) when `DeviceMode.exactAlarmsAllowed` and
  `canScheduleExactAlarms()` (API 31+); otherwise, or on `SecurityException`,
  `setAndAllowWhileIdle`. It never throws. It remembers pending alarms by key, and
  `rescheduleAll()` sets those not yet due again (as exact). Shared from `system` because the
  three owners all need the same rule; F12 already imported `system` for `LaunchReceiver`.
- **Reschedule on grant:** manifest receiver `system.ExactAlarmPermissionReceiver` for
  `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (exported, as the system sends it;
  the action is protected and the receiver ignores others) calls `deviceMode.refresh()` and
  `rescheduleAll()`. `SystemModule.onAppStart` also reschedules whenever `exactAlarmsAllowed`
  turns from false to true (e.g. `refresh()` in `MainActivity.onResume`). Both may run for one
  grant; setting an alarm again is harmless.
- **Background starts (Android 14+):** `AppLauncher.startActivity` starts `MainActivity`
  through an activity `PendingIntent` created with the creator opt-in (Android 15+) and sent
  with the sender opt-in (Android 14+), `MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS` on 16+
  and `ALLOWED` before; it falls back to `startActivity` if the PendingIntent is cancelled.
  Below Android 14 (the frame) it is plain `startActivity` as before. These paths only run in
  frame mode. The alarm PendingIntents stay broadcasts to `LaunchReceiver` (there is no
  opt-in for alarm broadcasts); the exemption that matters is still "display over other apps".
- **Factory signatures:** `createHomeRole`, `createWatchdog`, `createScreenController`,
  `createScheduleService`, `createPhotoPool` and `onAppStart` take `DeviceMode` (and the
  watchdog `RootShell`); only the matching `AppContainer` lines changed.
- **Tests:** Robolectric 4.18.1 runs SDK 37 (the target, checked by a test asserting
  `SDK_INT`); alarm and launch tests run at 29 and 37. There Robolectric denies exact alarms by
  default, so tests allow them explicitly.
## 2026-12-20 · Phones and tablets: screens (F01/F07–F10)

Builds the screens of F07 (location), F08 (setup), F09 (settings, log viewer) and F10
(pickers, sources panel) on the foundations above, and F01's export/import for Android 11+.
**The frame (Expanded, landscape, Android 10) looks and behaves as before**; the existing
frame-size tests pass unchanged.

- **One column below Medium width** (`LocalWindowSize.isCompact`, phones held upright):
  - Settings: the list of groups full width; tapping one opens its page with a back arrow
    and the group's title; system Back (Compose `BackHandler`, so predictive back works)
    returns to the list, and Back on the list leaves settings as before. The page state is
    `SettingsUiState.groupOpen` (set by `selectGroup`, cleared by `closeGroup`; "Fix" in the
    leave dialog opens the Server page). Medium and Expanded keep the two panes. The left
    group list now scrolls, so all groups are reachable on a phone on its side (411 dp tall);
    on the frame every group fits, so nothing changes there.
  - Setup: 16 dp side padding; the import button and its hint, and the API key field and
    Test button, stack instead of sitting side by side; header rows put the value field
    under the name (delete icon beside the name). Same in the settings header editor.
  - Pickers: the people grid uses 112 dp cells (3 columns on a 411 dp phone; 200 dp, 5
    columns, elsewhere as before). Titles keep one line with an ellipsis.
  - Location: one scrolling column: current place, the search field above its results,
    then coordinates. Medium and Expanded keep the two panes.
  - Log viewer: Reload, Copy path and Share go on their own (wrapping) line under the title.
  - Schedule day rows put the start and end times on a line under the day.
- **Segmented choices never wrap or cut a label.** `pickers.SegmentedChoice` (used by F09's
  `Segmented`/`ChoiceRow` and F10's Memories) measures the widest label; when the segments
  can't hold it on one line (label + 60 dp for padding, check icon and border) it shows a
  full-width dropdown with the selected label instead. Every choice on the frame still fits,
  so the frame stays segmented (`SettingsLayoutTest` still counts its 30+ segment labels).
- **Touch targets:** new controls are at least 48 dp; Material buttons keep their 40 dp look
  with Material's 48 dp touch area (tests check either). No frame control changed size.
- **Insets:** every owned screen root applies `safeDrawingPadding()` (system bars, cutout
  and keyboard), replacing `imePadding()` at the root. On Android 10 (frame) the window
  still fits the system windows, so Compose reports no bar insets and only the keyboard
  inset applies, as before.
- **Dedicated frame mode row** (Settings → System, first row, catalog id `frame_mode`):
  Auto / On / Off bound to `system.frameMode`, applied at once (like Start on boot) so
  `DeviceMode`, the landscape lock and the rows follow without leaving settings. The hint says
  whether it is active now (`DeviceMode.frameModeActive`) and, for Auto, that root turns it on.
  - Kiosk rows (Start on boot, Autostart readiness, Boot delay, Restart after crash, Use as
    Home app) show only while frame mode is active. Open Home chooser shows while frame mode
    is active or PFrame is the Home app (the way out must stay reachable).
  - The Root row shows when root is `Granted` (status line), or when frame mode is `On`
    without root (with Grant). In Auto or Off without root it is hidden.
  - Inactive mode "Screen off" stays visible without root: F12 falls back to a black layer
    (F12 section 3), so it is not a root-only control.
- **Exact timing row** (Settings → Schedule, id `exact_timing`, Android 12+ only, so it is
  not in `SettingsCatalog`, whose test runs on Android 10): "Allowed" or "Not allowed: active
  hours and the midnight refresh may run a few minutes late", from
  `DeviceMode.exactAlarmsAllowed`. "Allow" calls `watchdog.exitOnPurpose()` and then
  `SettingsPlatform.openExactAlarmSettings()` (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`,
  `package:<packageName>`, new task). The row updates on return because `MainActivity.onResume`
  calls `deviceMode.refresh()`.
- **Export and import on Android 11+ (F01 + F08 + F09):** Android 10 keeps
  `/sdcard/PFrame/pframe-settings.json` exactly as before. From Android 11
  (`SettingsDocuments.usePicker`), export opens the system "create document" picker
  (`application/json`, suggested name `pframe-settings.json`) and import the "open document"
  picker (JSON, plain text or octet-stream, since pushed files often have no JSON type);
  setup's "Import settings" does the same. No storage permission is involved. The ViewModel
  raises a one-shot request, the screen launches the picker (telling the watchdog first, since
  the picker is outside PFrame) and the result comes back through the launcher, which survives
  rotation. `core.store.SettingsDocuments`/`AndroidSettingsDocuments` open the content
  streams on the IO dispatcher and never throw; `SettingsRepository.exportTo(OutputStream)`
  and `importFrom(InputStream)` write and parse the same JSON as the file versions
  (see `docs/CONTRACT_REQUESTS.md`).
- **Previews:** screen previews use `@AllScreensPreview` (frame, phone, tablet).
- **Robolectric:** `Config.NEWEST_SDK` in 4.18.1 is Android 17 (API 37), used for the
  Android 12+ and 11+ checks; the frame default stays SDK 29.
## 2026-12-20 · Phones and tablets: F04/F05/F06

Builds on "Phones and tablets: foundations". **The frame behaves as before** (Expanded,
landscape, 1280×800 decode, same overlay sizes and positions). No shared contract changed.

**F04 images**
- `CoilImageService.SCREEN_WIDTH/HEIGHT` (1280×800) are gone. The sharp request is sized by a
  new constructor parameter `screenSize: () -> PixelSize`, default `images.DisplayScreenSize`:
  the default display's real size on Android 10 (the frame: 1280×800, bars included, as the
  slideshow is immersive), `WindowManager.maximumWindowMetrics` on Android 11+. It is read on
  every sharp request, so no configuration-change listener is needed: after a rotation the
  next request has the new size.
- The size is also a memory cache key extra (`pframe.screen` = `WxH`), so a bitmap fitted to
  the old orientation is not reused after a rotation (Coil would otherwise accept a larger
  cached bitmap). The disk copy is shared. The 64×40 background and disk-only requests are
  unchanged.
- In split-screen or freeform windows the decode is the display size, a bit larger than the
  window; accepted (never larger than the screen, NFR-3 holds).
- `ImageService` is unchanged; `ImagesModule` uses the default provider.

**F05 slideshow**
- Rotation: `SlideshowViewModel` outlives activity recreation; the loop stops with the old
  activity and resumes with the new one without taking a photo (`runLoop` only takes one
  when nothing is on screen). `RunningSlideshow` now delegates to an internal
  `SlideshowRunner(vm, ...)` so a test can host it in a recreated activity.
- Split view (SLD-6) is off in portrait windows (`SlideshowViewModel.onWindow(portrait)`,
  fed from `LocalWindowSize`): two halves of 205 dp make no sense on a phone held upright,
  and a portrait photo fills it alone. The frame is always landscape: unchanged.
- Insets: photos stay full-bleed. The status marks (offline, hint, message, pause icon)
  keep out of `displayCutout ∪ systemGestures` (`overlays.slideshowSafeInsets()`), but only
  where the inset is larger than 16 dp, so the frame (insets 0 in immersive mode) is
  unchanged.
- `ImmersiveEffect` no longer restores `decorFitsSystemWindows = true` on Android 15+, where
  `MainActivity` made the window edge to edge; below 15 (the frame) it does, as before.
- Gestures are unchanged. On gesture-navigation phones the system takes edge swipes first;
  the slideshow's taps and "swipe down" still work away from the edges (forgiving rule).
  Needs device.

**F06 overlays**
- Sizes: `OverlayFormat.textSizes(size, textClass)` multiplies F06's sizes (still picked by
  the `textSize` setting) by `WindowScale`: Expanded 1 (the frame, unchanged); Medium time
  0.8, date and weather 0.85, info 0.9; Compact time 0.6, date and weather 0.7, info 0.8.
  The block margin is 32 dp (Expanded), 24 dp (Medium), 16 dp (Compact). A phone on its side
  is Compact by `textClass` (short window).
- Info block width: 60 % of the width on Expanded (unchanged), 50 % on Medium and Compact
  landscape, the full width on Compact portrait.
- Compact portrait (phones held upright): blocks on the same edge (top or bottom) stack in
  one column, clock above the details, each on its corner's side; blocks on opposite edges
  stay apart. The weather is one line (icon, temperature, then text and range, ellipsized).
  Corner settings still apply. Split halves on windows smaller than Expanded stack the same
  way (in a phone-landscape half there is no room side by side).
- Insets: every edge gets the larger of the block margin and `displayCutout ∪
  systemGestures` (`OverlayLayer(safeInsets = ...)`, default `slideshowSafeInsets()`). The
  padding sits inside the area, so the Blur backdrop is still measured on the whole area.
- Previews use `@AllScreensPreview`.
- Known and kept (hard rule): on the frame a Large clock beside a long info block, or split
  view with clock and info on the same edge, can touch, as before this change.
  `OverlayScreensTest` checks no overlap there only where the frame never overlapped.
