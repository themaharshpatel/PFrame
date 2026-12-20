# F00 · Foundation and shared contracts

**Wave 0. Exactly one agent. Every other feature starts only after this one is merged.**

This task creates the empty but compiling app: build files, the package layout, the
dependency container, navigation, theme, logging, and every **shared contract** (types and
interfaces) the other features build against. After F00, every feature agent only fills in
its own files, so agents can run in parallel without editing the same file.

Requirements covered: NFR-1, NFR-2, NFR-9 (partly), NFR-12 (logger only), NFR-13.

---

## 1. Toolchain

| Item | Value | Status |
| --- | --- | --- |
| Android Gradle Plugin | 9.5.x (9.5.3 at time of writing) | verified, [AGP release notes](https://developer.android.com/studio/releases/gradle-plugin.html) |
| Gradle | 9.6.0 or newer, as AGP 9.5 requires | verified, same page |
| JDK | 17 | verified, same page |
| Kotlin | the version AGP 9.5's built-in Kotlin uses; no separate Kotlin Gradle plugin | assumption: confirm in this task |
| Compose | Compose BOM 2026.12.00 | verified, [Compose BOM page](https://developer.android.com/develop/ui/compose/bom) |
| compileSdk | 36 | assumption: latest stable SDK installed |
| minSdk / targetSdk | 29 / 37 | minSdk from the device (Android 10). targetSdk 37 since phones and tablets (2026-12-20, `docs/DECISIONS.md`); the frame behaves as with 29 |
| ABI | `armeabi-v7a` and `arm64-v8a`, via `ndk.abiFilters` | the frame has a 32-bit userspace; phones and tablets are 64-bit |
| Version catalog | all versions in `gradle/libs.versions.toml`; no version strings in build files | rule |

Phones and tablets (2026-12-20): see `docs/DECISIONS.md` "Phones and tablets: foundations".

## 2. Allowed libraries

Only these. Pin each to the latest stable release on its own release page, at least minSdk 29,
no native `.so` files.

| Purpose | Library | Notes |
| --- | --- | --- |
| UI | Compose BOM: ui, foundation, material3, ui-tooling-preview; activity-compose | Material 3 only |
| Navigation | navigation-compose | setup and settings screens only |
| Lifecycle | lifecycle-viewmodel-compose, lifecycle-runtime-compose | `collectAsStateWithLifecycle` |
| Images | Coil 3: coil-compose, coil-network-okhttp | 3.6.3 at time of writing, [Coil releases](https://github.com/coil-kt/coil/releases) |
| HTTP | OkHttp, Retrofit, Retrofit kotlinx-serialization converter | one base client; all others via `newBuilder()` so they share a thread pool (F02) |
| JSON | kotlinx-serialization-json | `ignoreUnknownKeys = true`, `explicitNulls = false` |
| Settings | DataStore Preferences | |
| Database | Room with KSP | |
| Background | WorkManager | pool refresh only |
| Coroutines | kotlinx-coroutines-android | |
| Tests | JUnit 4, kotlinx-coroutines-test, OkHttp MockWebServer, Turbine, Robolectric, room-testing | JVM tests only |

Not allowed: Hilt, Dagger, Koin, Glide, Picasso, Fresco, RxJava, Gson, Moshi, any WebView,
any library with native `.so` files, Google Play services, Firebase, analytics or crash SDKs.
Adding anything else needs the owner's approval first.

## 3. Package layout and file ownership

Root package `dev.maharshpatel.pframe`, one Gradle module `:app`. Each feature owns its
package. **An agent edits only files in packages its feature owns**, plus its own
`res/values/strings_<feature>.xml`. Shared files below are owned by F00 and frozen after it.

| Package | Owner | Holds |
| --- | --- | --- |
| `app` | F00 | `PFrameApp`, `AppContainer`, `MainActivity`, `PFrameNavHost`, `Routes` |
| `core.model` | F00 (frozen) | shared data types: `Settings`, `PhotoRef`, `Failure`, `Outcome`, etc. (section 5) |
| `core.contracts` | F00 (frozen) | shared interfaces (section 6) |
| `core.log` | F00 | `Log` wrapper with redaction and rolling file |
| `core.ui` | F00 | theme, typography sized for 1280×800 at 180 dpi, shared composables |
| `core.store` | F01 | DataStore, `SecretStore`, settings export and import |
| `core.net` | F02 | OkHttp clients, header interceptor, error mapping |
| `immich` | F02 | Retrofit API, DTOs, `ImmichRepository` implementation |
| `photos` | F03 | Room database, photo pool, refresh worker |
| `images` | F04 | Coil `ImageLoader`, prefetch, blur, offline cache index |
| `slideshow` | F05 | slideshow screen, ViewModel, gestures, transitions |
| `overlays` | F06 | clock, date, weather and photo info composables |
| `weather` | F07 | geocoding, forecast, `WeatherRepository` implementation |
| `setup` | F08 | first-run flow |
| `settings` | F09 | settings screens, log viewer |
| `pickers` | F10 | album and people pickers, match count |
| `system` | F11 | boot receiver, root helper, Home role, crash and kill restart |
| `schedule` | F12 | active hours, screen off and dim, brightness |

Each feature also exposes one factory object, `<Feature>Module` (for example
`photos.PhotosModule`), with `create(...)` functions. F00 writes these objects with stub
bodies that return fakes from `core.contracts.fakes`. A feature agent replaces only the body
of its own `<Feature>Module`. `AppContainer` calls the module functions and is never edited
after F00.

Resources: each feature puts its strings in `res/values/strings_<feature>.xml` and its icons
in `res/drawable/<feature>_*.xml` so no two agents touch the same resource file.

## 4. App shell

- `PFrameApp : Application` builds one `AppContainer` in `onCreate()`, installs the crash
  handler from `SystemModule` (F11), and starts the logger.
- `AppContainer` holds every shared object as `by lazy`: `settingsRepository`,
  `secretStore`, `immichRepository`, `photoPool`, `imageService`, `weatherRepository`,
  `rootShell`, `homeRole`, `screenController`, `scheduleService`, `appClock`, and the OkHttp
  clients `baseHttp`, `immichHttp`, `publicHttp` (the last two derived from `baseHttp` so they
  share one thread pool and connection pool; F02). Classes receive dependencies as constructor
  parameters and never reach into the container. ViewModels are built with
  `viewModelFactory { initializer { ... } }` reading from the container.
- `MainActivity` is the only activity. `launchMode="singleTask"`, no fixed orientation (landscape only in frame mode, `DeviceMode`),
  `excludeFromRecents="false"`, theme with no action bar. It hosts `PFrameNavHost`.
- Activity-alias `HomeAlias` (category `HOME` + `DEFAULT`) targeting `MainActivity`,
  `android:enabled="false"` in the manifest. F11 enables it only when "Use as Home app" is on.
  Reason: an always-enabled HOME filter can make Android show a chooser or reset the
  current Home app after install (assumption, avoided by design).

### Routes

| Route | Screen | Owner |
| --- | --- | --- |
| `setup` | first-run flow (nested graph with its own steps) | F08 |
| `slideshow` | full-screen slideshow | F05 |
| `settings` | settings home, with nested routes per group | F09 |
| `settings/albums?mode={include,exclude}` | album picker | F10 |
| `settings/people?mode={include,exclude}` | people picker | F10 |
| `settings/location` | city search | F07 (screen), F09 (entry) |
| `settings/logs` | log viewer | F09 |

Start destination: `slideshow` if `Settings.server.isConfigured`, else `setup`. F00 writes
each route with a placeholder composable in the owning package (`<Feature>Screen.kt`
showing the route name). Owners replace the placeholder.

## 5. Shared model (`core.model`)

Written by F00, frozen. Changing a frozen type later needs a note in `docs/DECISIONS.md`
and a check of every user of it.

### Result type

- `sealed interface Outcome<out T> { Ok(value: T); Err(failure: Failure) }`, with
  `map`, `onOk`, `onErr`, `getOrNull`.
- `sealed interface Failure`:
  `Unreachable(cause)`, `Tls(cause)`, `RejectedBeforeImmich(httpCode, hint)`,
  `InvalidApiKey`, `MissingPermission(endpoint, permission?)`, `ServerTooOld(found, required)`,
  `NotFound`, `Server(httpCode)`, `Timeout`, `BadResponse(detail)`, `RootUnavailable`,
  `Unknown(cause)`.
  Repositories never throw to callers; they return `Outcome`.

### Settings

One immutable `data class Settings` with nested groups. Defaults come from the product
spec settings catalog. F01 stores it; everyone else reads it from
`SettingsRepository.settings: StateFlow<Settings>`.

| Group / field | Type | Default | Req |
| --- | --- | --- | --- |
| `server.url` | String | "" | CON-1 |
| `server.headers` | List<HeaderPair(name, value)> | empty | CON-2 |
| `server.apiKey` | String (secret, in memory only) | "" | CON-1, CON-7 |
| `server.isConfigured` | Boolean | false | set true once Test connection passed |
| `photos.useAllPhotos` | Boolean | true | SRC-1 |
| `photos.albumIds` | Set<String> | empty | SRC-2 |
| `photos.personIds` | Set<String> | empty | SRC-3 |
| `photos.favoritesOnly` | Boolean | false | SRC-4 |
| `photos.memories` | enum `Off`, `MixIn`, `First` | MixIn | SRC-13 |
| `photos.includeArchived` | Boolean | false | SRC-4 |
| `photos.excludedAlbumIds` | Set<String> | empty | SRC-5 |
| `photos.excludedPersonIds` | Set<String> | empty | SRC-11 |
| `photos.dateFilter` | sealed: `None`, `LastDays(n)`, `Between(from: LocalDate?, to: LocalDate?)` | None | SRC-6 |
| `photos.minRating` | Int? (1..5) | null | SRC-7 |
| `photos.order` | enum `Shuffle`, `NewestFirst` | Shuffle | SLD-9 |
| `photos.refreshHours` | Int | 12 | SRC-10 |
| `slideshow.intervalSec` | Int 10..600 | 45 | SLD-2 |
| `slideshow.transition` | enum `Crossfade`, `Slide`, `None` | Crossfade | SLD-3 |
| `slideshow.transitionMs` | Int 500..5000 | 2000 | SLD-3 |
| `slideshow.fitMode` | enum `FitBlur`, `FillCrop` | FitBlur | SLD-4 |
| `slideshow.blurStrength` | enum `Light`, `Medium`, `Strong` | Medium | SLD-4 |
| `slideshow.splitPortraits` | Boolean | true | SLD-6 |
| `overlays.clock` | Boolean | true | OVL-1 |
| `overlays.use24h` | Boolean | false | OVL-1 |
| `overlays.datePattern` | String | "EEE, d MMM" | OVL-1 |
| `overlays.weather` | Boolean | true | OVL-2 |
| `overlays.photoDate`, `photoPlace`, `photoPeople`, `photoDescription` | Boolean | true, true, false, false | OVL-3 |
| `overlays.clockCorner`, `infoCorner` | enum `TopLeft`, `TopRight`, `BottomLeft`, `BottomRight` | BottomLeft, BottomRight | OVL-4 |
| `overlays.style` | enum `None`, `Solid`, `Blur` | Blur | OVL-5 |
| `overlays.textSize` | enum `Small`, `Medium`, `Large` | Medium | OVL-5 |
| `weather.place` | `Place(name, admin1?, country?, lat, lon, timezone)`? | null | WTH-2 |
| `weather.units` | enum `Metric`, `Imperial` | Metric | WTH-5 |
| `weather.apiUrl` | String | `https://api.open-meteo.com/v1/forecast` | WTH-1 |
| `weather.geocodingUrl` | String | `https://geocoding-api.open-meteo.com/v1/search` | WTH-2 |
| `schedule.enabled` | Boolean | false | SCH-1 |
| `schedule.days` | Map<DayOfWeek, ActiveWindow(start: LocalTime, end: LocalTime)?> | 07:00–22:00 every day, used only when enabled | SCH-1 |
| `schedule.inactiveMode` | enum `ScreenOff`, `Dimmed` | ScreenOff | SCH-1 |
| `schedule.dimLevel` | Float 0.01..0.5 | 0.05 | SCH-1 |
| `display.brightness` | sealed `System`, `Manual(level 0.01..1)`, `Auto` | System | SCH-3 |
| `system.startOnBoot` | Boolean | true | BOOT-1, BOOT-2 |
| `system.bootDelaySec` | Int 0..60 | 5 | BOOT-1 |
| `system.restartAfterCrash` | Boolean | true | BOOT-4 |
| `system.useAsHome` | Boolean | false | BOOT-7 |
| `system.previousHome` | String? (flattened ComponentName) | null | BOOT-7 |
| `system.cacheMb` | Int 100..4096 | 500 | OFF-1 |
| `system.setupHintShown` | Boolean | false | setup "swipe down" hint |
| `system.frameMode` | `FrameMode` (Auto, On, Off) | Auto | kiosk behaviour; Auto is on with root |

Note: the product spec's catalog says Location default "Automatic". There is no automatic
location any more (WTH-2), so the default is "not set" and the weather overlay stays hidden
until a place is chosen.

### Other shared types

- `PhotoRef(id: String, width: Int, height: Int, takenAt: LocalDateTime?, isMemory: Boolean)`.
  For a memory photo, the "N years ago" label (SRC-13) is `today.year - takenAt.year`, computed by
  the pure function `yearsAgo(ref, today): Int?` in `core.model` (null when not a memory or no date).
- `PhotoDetail(id, takenAt, city, state, country, description, people: List<String>, orientation)`
- `AlbumSummary(id, name, assetCount, coverAssetId?, shared: Boolean)`
- `PersonSummary(id, name)`
- `ServerInfo(version: SemVer, userName: String, userEmail: String, missingPermissions: List<String>)`
- `WeatherNow(temp: Double, high: Double, low: Double, unit: Units, code: Int, isDay: Boolean, fetchedAt: Instant)`
  (values are in the unit they were fetched in)
- `PlaceMatch(id: Long, name, admin1?, country?, lat, lon, timezone)`
- `Corner`, `SemVer(major, minor, patch)` with `compareTo`.
- `AppClock` interface: `now(): ZonedDateTime`, `ticks: Flow<ZonedDateTime>` (each minute),
  so time is fakeable in tests.

## 6. Shared interfaces (`core.contracts`)

F00 writes these interfaces and an in-memory fake of each in `core.contracts.fakes`.
Fakes return fixed sample data so every screen can be built and previewed before its data
source exists.

| Interface | Members (names and types only) | Implemented by |
| --- | --- | --- |
| `SettingsRepository` | `settings: StateFlow<Settings>`; `suspend update(transform: (Settings) -> Settings)`; `suspend exportTo(file): Outcome<Unit>`; `suspend importFrom(file): Outcome<Settings>` | F01 |
| `ImmichRepository` | `suspend testConnection(url, headers, apiKey): Outcome<ServerInfo>`; `suspend albums(): Outcome<List<AlbumSummary>>`; `suspend people(): Outcome<List<PersonSummary>>`; `suspend searchPage(query: PoolQuery, cursor: String?): Outcome<SearchPage>`; `suspend countMatches(query: PoolQuery): Outcome<Int>`; `suspend memoriesFor(date: LocalDate): Outcome<List<PhotoRef>>`; `suspend detail(id): Outcome<PhotoDetail>`; `previewUrl(id): String`; `thumbnailUrl(id): String`; `personFaceUrl(id): String` | F02 |
| `PhotoPool` | `state: StateFlow<PoolState>` (Empty, Building(progress), Ready(count, builtAt), Failed(failure, oldCount)); `suspend next(): PhotoRef?`; `suspend previous(): PhotoRef?`; `suspend peekNext(n: Int): List<PhotoRef>`; `suspend markShown(id)`; `suspend drop(id)`; `suspend rebuild(reason)`; `suspend refreshMemories()`; `offlineMode: StateFlow<Boolean>` | F03 |
| `ImageService` | `imageLoader: ImageLoader`; `suspend load(ref): Outcome<LoadedPhoto>` (decoded sharp bitmap, blurred background bitmap, isPortrait); `prefetch(refs)`; `suspend isCached(id): Boolean`; `suspend clearCache()`; `cacheBytes(): Long` | F04 |
| `WeatherRepository` | `now: StateFlow<WeatherNow?>`; `suspend search(text): Outcome<List<PlaceMatch>>`; `suspend refresh()` | F07 |
| `RootShell` | `status: StateFlow<RootStatus>` (Unknown, Granted, Denied, Missing); `suspend run(cmd: RootCommand): Outcome<String>`; `suspend probe()` | F11 |
| `HomeRole` | `suspend enable(): Outcome<Unit>`; `suspend disable(): Outcome<Unit>`; `isHome(): Boolean`; `openHomeChooser()` | F11 |
| `DeviceMode` (2026-12-20) | `frameModeActive: StateFlow<Boolean>`; `exactAlarmsAllowed: StateFlow<Boolean>`; `refresh()` | F11 (written by F00) |
| `ScreenController` | `suspend sleep()`; `suspend wake()`; `setWindowBrightness(level: Float?)`; `state: StateFlow<ScreenState>` (On, Dimmed(level), Off) | F12 |
| `ScheduleService` | `active: StateFlow<Boolean>`; `wakeForMinutes(n)` | F12 |

`PoolQuery` (in `core.model`) is built from `Settings.photos` by a pure function
`PoolQuery.from(settings.photos)`, written in F00 and tested in F02.

`RootCommand` is a sealed list of the only root commands the app may run (F11 defines the
text of each). No free-form root strings anywhere.

## 7. Logging (`core.log`)

- `Log.d/i/w/e(tag, message, throwable?)`. Writes to Logcat and to a rolling file:
  `getExternalFilesDir("logs")/pframe.log`, rotated at 1 MB, 3 files kept. That folder is
  readable with `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs` without
  root on API 29 (assumption: confirm in this task).
- Redaction: the logger holds a `Redactor` that knows the current API key and every header
  value (F01 pushes them in on each settings change) and replaces each with `***` before
  writing. Never log a full URL with query string; log path only.
- File writes happen on one single-thread dispatcher. No logging in tight loops.
- Uncaught exceptions are logged by F11's handler before restart.

## 8. Conventions

- One ViewModel per screen exposing `StateFlow<UiState>`; events are function calls; no
  LiveData.
- Coroutines: `Dispatchers.IO` only inside repositories; ViewModels use `viewModelScope`.
  Inject a `DispatcherProvider` so tests can swap dispatchers.
- All times go through `AppClock`.
- Strings in `strings_<feature>.xml`, English only.
- Text sizes: body 20 sp minimum on settings screens when the window is Expanded (the frame),
  16 sp on Compact and Medium windows; `PFrameTheme` picks the typography from
  `LocalWindowSize`. Overlay sizes in F06.
- Screen sizes: read `LocalWindowSize` (Compact <600 dp, Medium <840 dp, Expanded; `isShort`
  under 480 dp tall). Screen previews use `@AllScreensPreview` (frame, phone, tablet).
  Robolectric tests default to the frame; phone tests use `PHONE_QUALIFIERS`.
- Compose previews at `device = "spec:width=1138dp,height=711dp,dpi=180"`.
- Every task ends with `./gradlew assembleDebug testDebugUnitTest lintDebug` passing.
- Decisions that differ from a spec go in `docs/DECISIONS.md` with the date and reason.

## 9. Manifest permissions (all features, declared here once)

`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`,
`SYSTEM_ALERT_WINDOW` (needed to start an activity from the background on Android 10,
[background activity starts](https://developer.android.com/guide/components/activities/background-starts)),
`SCHEDULE_EXACT_ALARM` (Android 14+ denies it by default; F09 "Exact timing" asks for it),
`WRITE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` with `maxSdkVersion="29"` (settings
export, F01) with `requestLegacyExternalStorage="true"`; a `<queries>` entry for the HOME
intent (F11 Home role, package visibility),
`FOREGROUND_SERVICE` (only if F11 needs it). `usesCleartextTraffic="false"`.

## 10. Build variants

- `debug`: applicationIdSuffix none (so it replaces the same app on the frame), debuggable.
- `release`: R8 on, signed with a local keystore whose path and passwords come from
  `~/.gradle/gradle.properties`, never from the repo. `./gradlew assembleRelease` outputs
  `app-release.apk`; install with `adb install -r` (NFR-13).

## 11. Done when

- `./gradlew assembleDebug testDebugUnitTest lintDebug` passes.
- The APK installs on the frame, opens to the setup placeholder, and every route shows its
  placeholder.
- APK contains only `armeabi-v7a` native libs or none (`unzip -l app-debug.apk | grep lib/`).
- All interfaces and fakes in sections 5 and 6 exist, with KDoc on every member.
- Unit tests: `Outcome` helpers, `SemVer` compare, `PoolQuery.from` defaults, redactor.
