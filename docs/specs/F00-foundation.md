# F00 · Foundation and shared contracts

**Wave 0. Exactly one agent. Every other feature starts only after this one is merged.**

This task creates the empty but compiling app: build files, the package layout, the
dependency container, navigation, theme, logging, and every **shared contract** (types and
interfaces) the other features build against. After F00, every feature agent only fills in
its own files, so agents can run in parallel without editing the same file.

Requirements covered: NFR-1, NFR-2, NFR-9 (partly), NFR-12 (logger only), NFR-13.

PFrame runs on the frame and also on phones and tablets. **Rule: the frame behaves as if
phones and tablets did not exist.** Kiosk behaviour sits behind "Dedicated frame mode"
(section 5, `FrameMode`), which is on with root, so the frame needs no migration.

---

## 1. Toolchain

| Item | Value | Notes |
| --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | [AGP release notes](https://developer.android.com/studio/releases/gradle-plugin.html) |
| Gradle | 9.6.0 (wrapper) | as AGP 9.5 requires |
| Bytecode target | Java and Kotlin target 17 | the Gradle daemon runs on the JDK named in `gradle/gradle-daemon-jvm.properties` (25, Android Studio's JBR), which AGP 9.5 accepts |
| Kotlin | 2.5.0 | see below |
| KSP | 2.3.16 | independent of the Kotlin version since KSP 2.3 |
| Compose | Compose BOM 2026.12.00 | |
| compileSdk | 37.1 (`release(37) { minorApiLevel = 1 }`) | the lowest the pinned AndroidX, Compose and OkHttp releases accept (AAR metadata) |
| minSdk / targetSdk | 29 / 37 | minSdk from the device (Android 10). A target only changes behaviour on Android versions that know it, so the frame behaves as with 29 |
| ABI | `armeabi-v7a` and `arm64-v8a`, via `ndk.abiFilters` | the frame has a 32-bit userspace; phones and tablets are 64-bit. No x86_64, so lint `ChromeOsAbiSupport` is disabled |
| Version catalog | all versions in `gradle/libs.versions.toml`; no version strings in build files | rule |

**Kotlin.** AGP 9.5.3's built-in Kotlin defaults to KGP 2.2.10, whose compiler cannot read
the metadata of the pinned libraries (`kotlin-stdlib` 2.5.0). The compiler plugins
`plugin.compose` and `plugin.serialization` are pinned to 2.5.0, which puts KGP 2.5.0 on the
build classpath, and AGP's built-in Kotlin uses it (`buildEnvironment` shows
`kotlin-gradle-plugin:2.2.10 -> 2.5.0`). No separate `kotlin-android` plugin is applied.

## 2. Allowed libraries

Only these, each pinned to the latest stable release on its own release page, at least
minSdk 29.

| Purpose | Library | Version |
| --- | --- | --- |
| UI | Compose BOM: ui, foundation, material3, ui-tooling-preview; activity-compose; core-ktx | BOM 2026.12.00, activity-compose 1.13.1, core-ktx 1.20.0. Material 3 only |
| Navigation | navigation-compose | 2.10.2 |
| Lifecycle | lifecycle-viewmodel-compose, lifecycle-runtime-compose | 2.11.1 |
| Images | Coil 3: coil-compose, coil-network-okhttp | 3.7.0 |
| HTTP | OkHttp, Retrofit, Retrofit kotlinx-serialization converter | OkHttp 5.5.1, Retrofit 3.0.0. One base client; all others via `newBuilder()` (F02) |
| JSON | kotlinx-serialization-json | 1.13.0. `ignoreUnknownKeys = true`, `explicitNulls = false` |
| Settings | DataStore Preferences | 1.3.0 |
| Database | Room with KSP | 2.8.5 |
| Background | WorkManager | 2.12.0. Pool refresh only |
| Coroutines | kotlinx-coroutines-android | 1.11.0 |
| Tests | JUnit 4, kotlinx-coroutines-test, OkHttp MockWebServer, Turbine, Robolectric, room-testing, Compose `ui-test-junit4` and `ui-test-manifest`, `androidx.test:core`, `work-testing` | JUnit 4.13.2, Turbine 1.2.1, Robolectric 4.18.1. JVM tests only |

Gradle plugins that belong to these libraries: `org.jetbrains.kotlin.plugin.serialization`
and `com.google.devtools.ksp`.

**Native libraries.** The APK contains two `.so` files per ABI that come with allowed
libraries and cannot be removed: `libandroidx.graphics.path.so` (Compose `ui-graphics`) and
`libdatastore_shared_counter.so` (DataStore). No other library may bring native code.

Not allowed: Hilt, Dagger, Koin, Glide, Picasso, Fresco, RxJava, Gson, Moshi, any WebView,
any other library with native `.so` files, a window-size-class library, Google Play
services, Firebase, analytics or crash SDKs. Adding anything else needs the owner's approval
first.

## 3. Package layout and file ownership

Root package `dev.maharshpatel.pframe`, one Gradle module `:app`. Each feature owns its
package. **An agent edits only files in packages its feature owns**, plus its own
`res/values/strings_<feature>.xml`. Shared files below are owned by F00.

| Package | Owner | Holds |
| --- | --- | --- |
| `app` | F00 | `PFrameApp`, `AppContainer`, `MainActivity`, `PFrameNavHost`, `Routes`, `NavControllerNavigator`, `SystemAppClock` |
| `core.model` | F00 (frozen) | shared data types: `Settings`, `PhotoRef`, `Failure`, `Outcome`, etc. (section 5) |
| `core.contracts` | F00 (frozen) | shared interfaces (section 6) and their fakes in `core.contracts.fakes` |
| `core.log` | F00 | `Log` wrapper with redaction and rolling file |
| `core.ui` | F00 | theme, typography per window size, `WindowSize`, preview annotations, shared composables |
| `core.store` | F01 | DataStore, `SecretStore`, settings export and import, URL and header rules |
| `core.net` | F02 | OkHttp clients, header interceptor, error mapping |
| `immich` | F02 | Retrofit API, DTOs, `ImmichRepository` implementation |
| `photos` | F03 | Room database, photo pool, refresh worker, midnight receiver |
| `images` | F04 | Coil `ImageLoader`, prefetch, blur, offline cache index |
| `slideshow` | F05 | slideshow screen, ViewModel, gestures, transitions, detail prefetch |
| `overlays` | F06 | clock, date, weather and photo info composables |
| `weather` | F07 | geocoding, forecast, `WeatherRepository` implementation, location screen |
| `setup` | F08 | first-run flow |
| `settings` | F09 | settings screens, log viewer |
| `pickers` | F10 | album and people pickers, sources panel, match count |
| `system` | F11 | boot and launch receivers, root helper, Home role, watchdog, `DeviceMode`, alarms |
| `schedule` | F12 | active hours, screen off and dim, brightness |

Each feature with services exposes one factory object, `<Feature>Module`, with `create...`
functions: `StoreModule` (F01), `NetModule` and `ImmichModule` (F02), `PhotosModule` (F03),
`ImagesModule` (F04), `WeatherModule` (F07), `SystemModule` (F11), `ScheduleModule` (F12).
Their parameter lists are fixed by `AppContainer`; only the bodies change. Services that
need settings get the `SettingsRepository`, except F02, which gets `StateFlow<Settings>`.
Kiosk-related factories (`createHomeRole`, `createWatchdog`, `createScreenController`,
`createScheduleService`, `createPhotoPool`, `onAppStart`) also take `DeviceMode` (the
watchdog also `RootShell`).

UI features (F05, F06, F08, F09, F10) have no module. Route screens have the fixed signature
`XxxScreen(container: AppContainer, navigator: Navigator)` (pickers also get `mode` and
`draft`) and build their ViewModel from the container with `viewModelFactory`.

Resources: each feature puts its strings in `res/values/strings_<package>.xml`
(`strings_store`, `strings_immich` for F02, `strings_photos`, `strings_images`,
`strings_slideshow`, `strings_overlays`, `strings_weather`, `strings_setup`,
`strings_settings`, `strings_pickers`, `strings_system`, `strings_schedule`); string names
start with the package name. Icons go in `res/drawable/<package>_*.xml` and fonts in
`res/font/<package>_*`, so no two features touch the same resource file.

## 4. App shell

- `PFrameApp : Application` installs `SystemModule.installCrashHandler` (F11), builds one
  `AppContainer` in `onCreate()`, starts the logger and calls `AppContainer.start()`, which
  creates settings, pool, weather and schedule eagerly and calls `SystemModule.onAppStart`.
  Services start their own background work in `appScope` when created.
- `AppContainer` holds every shared object as `by lazy`: `settingsRepository`,
  `secretStore`, `immichRepository`, `photoPool`, `imageService`, `weatherRepository`,
  `rootShell`, `homeRole`, `watchdog`, `deviceMode`, `screenController`,
  `scheduleService`, `appClock`, `dispatchers`, and the OkHttp clients `baseHttp`,
  `immichHttp`, `publicHttp` (the last two derived from `baseHttp`; F02). Classes receive
  dependencies as constructor parameters and never reach into the container.
  Framework-created classes (receivers, workers) reach services through
  `Context.appContainer`. ViewModels are built with `viewModelFactory { initializer { ... } }`
  reading from the container.
- WorkManager uses on-demand initialisation: the default initializer is removed in the
  manifest and `PFrameApp` supplies a `DelegatingWorkerFactory` with
  `PhotosModule.createWorkerFactory`.
- `MainActivity` (package `app`, matching F11's `StartApp` text `.app.MainActivity`) is the
  only activity. `launchMode="singleTask"`, `excludeFromRecents="false"`, theme with no
  action bar. It hosts `PFrameNavHost`, waits for `SettingsRepository.firstLoaded()` before
  picking the start route (black screen until then), reports foreground and
  `onUserLeaveHint` to the `AppWatchdog`, and calls `deviceMode.refresh()` in `onResume`.
  A HOME intent while running navigates to `slideshow`.
- Orientation: no lock in the manifest. `MainActivity` sets `SCREEN_ORIENTATION_LANDSCAPE`
  while frame mode is active, else `UNSPECIFIED`. Android 16+ ignores the lock on large
  screens (accepted).
- Edge to edge: `MainActivity` calls `enableEdgeToEdge()` on Android 15+ only (enforced
  there by targetSdk 37). Older Android, the frame included, keeps the system bars.
- Activity-alias `HomeAlias` (category `HOME` + `DEFAULT`) targeting `MainActivity`,
  `android:enabled="false"` in the manifest. F11 enables it only when "Use as Home app" is on,
  because an always-enabled HOME filter can make Android show a chooser or reset the
  current Home app after install.
- Receivers declared in the manifest, implemented in their owners' packages:
  `system.BootReceiver` (exported, `BOOT_COMPLETED`), `system.LaunchReceiver`,
  `system.ExactAlarmPermissionReceiver` (exported, as the system sends its action),
  `schedule.ScheduleReceiver`, `photos.MidnightReceiver` (not exported).
- `allowBackup="false"`, and `dataExtractionRules` exclude every domain from cloud backup
  and device transfer (Android 12+ transfers ignore `allowBackup`). Secrets are encrypted
  with a device-bound Keystore key and must not move to another device; settings export is
  the way to move settings (NFR-9).

### Routes

| Route | Screen | Owner |
| --- | --- | --- |
| `setup` | first-run flow (steps inside one screen, F08) | F08 |
| `slideshow` | full-screen slideshow | F05 |
| `settings` | settings home with its groups | F09 |
| `settings/albums?mode={include,exclude}` | album picker | F10 |
| `settings/people?mode={include,exclude}` | people picker | F10 |
| `settings/location` | city search | F07 (screen), F09 (entry) |
| `settings/logs` | log viewer | F09 |

Start destination: `slideshow` if `Settings.server.isConfigured`, else `setup`.
`PFrameNavHost` wraps every route's screen in a root tagged `screen:<route>`
(`SCREEN_TAG_PREFIX`) for tests; feature screens need no tag of their own.

Back on the slideshow is ignored by `PFrameNavHost` (OQ-4). `Navigator.back()` never pops
the last screen.

### Navigator

Screens never see the `NavController`; they get a `Navigator` (implemented in `app` by
`NavControllerNavigator`): `toSlideshow()` (clears the back stack), `toSetup()`,
`toSettings()`, `toAlbumPicker(mode, draft)`, `toPeoplePicker(mode, draft)`, `toLocation()`,
`toLogs()`, `back()`, `backWithPhotos(result)` and `photosResults: Flow<Settings.Photos>`.
Pickers get the caller's `Settings.Photos` draft and return it with `backWithPhotos`.
Drafts travel as JSON in the back stack entries' `SavedStateHandle`. Each result is
delivered once; F10's stateful `SourcesPanel` is the only collector.

## 5. Shared model (`core.model`)

Written by F00, frozen: a change updates this section and every user in the same PR.
Prefer adding a member with a default value.

### Result type

- `sealed interface Outcome<out T> { Ok(value: T); Err(failure: Failure) }`, with
  `map`, `onOk`, `onErr`, `getOrNull`.
- `sealed interface Failure`:
  `Unreachable(cause)`, `Tls(cause)`, `RejectedBeforeImmich(httpCode, hint)`,
  `InvalidApiKey`, `MissingPermission(endpoint, permission?)`, `ServerTooOld(found, required)`,
  `NotFound`, `Server(httpCode)`, `Timeout`, `BadResponse(detail)`, `RootUnavailable`,
  `Unknown(cause)`. `Failure.isConnectivityProblem` is true for `Unreachable`, `Timeout`
  and `Server` (F03, F05).
  Repositories never throw to callers; they return `Outcome`.

### Settings

One immutable `@Serializable data class Settings` with nested groups. Defaults come from the
product spec settings catalog. F01 stores it; everyone else reads it from
`SettingsRepository.settings: StateFlow<Settings>`. `SettingsLimits` holds every numeric
range below. `Settings.Server.toString()` and `HeaderPair.toString()` mask secrets (CON-7).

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
| `photos.skipHiddenPeople` | Boolean | true | skip photos of people hidden in Immich (F05) |
| `photos.dateFilter` | sealed: `None`, `LastDays(n ≥ 1)`, `Between(from: LocalDate?, to: LocalDate?)` | None | SRC-6 |
| `photos.minRating` | Int? (1..5) | null | SRC-7 |
| `photos.order` | enum `Shuffle`, `NewestFirst` | Shuffle | SLD-9 |
| `photos.refreshHours` | Int 1..168 (F09 offers 6, 12, 24) | 12 | SRC-10 |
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
| `overlays.textColor` | enum `White`, `Auto` | Auto | OVL-6 (F06 section 5) |
| `weather.place` | `Place(name, admin1?, country?, lat, lon, timezone?)`? | null | WTH-2 |
| `weather.units` | enum `Metric`, `Imperial` | Metric | WTH-5 |
| `weather.apiUrl` | String | `https://api.open-meteo.com/v1/forecast` | WTH-1 |
| `weather.geocodingUrl` | String | `https://geocoding-api.open-meteo.com/v1/search` | WTH-2 |
| `schedule.enabled` | Boolean | false | SCH-1 |
| `schedule.days` | Map<DayOfWeek, ActiveWindow(start: LocalTime, end: LocalTime)?> | 07:00–22:00 every day, used only when enabled | SCH-1 |
| `schedule.inactiveMode` | enum `ScreenOff`, `Dimmed` | ScreenOff | SCH-1 |
| `schedule.dimLevel` | Float 0.01..0.5 | 0.05 | SCH-1 |
| `display.brightness` | sealed `System`, `Manual(level 0.01..1)`, `Auto` | System | SCH-3 |
| `system.frameMode` | enum `FrameMode` `Auto`, `On`, `Off` | Auto | kiosk behaviour; see below |
| `system.startOnBoot` | Boolean | true | BOOT-1, BOOT-2 |
| `system.bootDelaySec` | Int 0..60 | 5 | BOOT-1 |
| `system.restartAfterCrash` | Boolean | true | BOOT-4 |
| `system.useAsHome` | Boolean | false | BOOT-7 |
| `system.previousHome` | String? (flattened ComponentName) | null | BOOT-7 |
| `system.cacheMb` | Int 100..4096 | 500 | OFF-1 |
| `system.setupHintShown` | Boolean | false | setup "swipe down" hint |

The product spec's catalog says Location default "Automatic". There is no automatic
location any more (WTH-2), so the default is "not set" and the weather overlay stays hidden
until a place is chosen. `Place.timezone` is null for typed coordinates (F07).

**Frame mode.** `FrameMode.isActive(root)` is `On`, or `Auto` with root `Granted`. Kiosk
behaviour (boot start, watchdog and crash restart, Home app, root screen off, landscape
lock) runs only while frame mode is active (F11, F12). The frame has root, so it is in frame
mode by default.

### Other shared types

- `PhotoRef(id: String, width: Int, height: Int, takenAt: LocalDateTime?, isMemory: Boolean)`.
  For a memory photo, the "N years ago" label (SRC-13) is `today.year - takenAt.year`, computed by
  the pure function `yearsAgo(ref, today): Int?` (null when not a memory or no date).
- `PhotoDetail(id, takenAt, city, state, country, description, people: List<String>,
  orientation, hasHiddenPerson: Boolean = false)`.
- `AlbumSummary(id, name, assetCount, coverAssetId?, shared: Boolean)`, `PersonSummary(id, name)`.
- `ServerInfo(version: SemVer, userName: String, userEmail: String, missingPermissions: List<String>)`.
- `SearchPage(items: List<PhotoRef>, nextCursor: String?, total: Int?)`.
- `PoolState`: `Empty`, `Building(progress)`, `Ready(count, builtAt)`, `Failed(failure, oldCount)`.
- `LoadedPhoto(id, sharp: ImageBitmap, background: ImageBitmap?, isPortrait: Boolean)`.
- `WeatherNow(temp: Double, high: Double, low: Double, unit: Units, code: Int, isDay: Boolean, fetchedAt: Instant)`
  (values are in the unit they were fetched in).
- `PlaceMatch(id: Long, name, admin1?, country?, lat, lon, timezone?)`.
- `RootStatus` (`Unknown`, `Granted`, `Denied`, `Missing`), `RootCommand` (sealed, no shell
  text; F11 maps each to its text), `ScreenState` (`On`, `Dimmed(level)`, `Off`),
  `PickerMode` (`Include`, `Exclude`).
- `Corner`, `SemVer(major, minor, patch)` with `compareTo`.
- `AppClock` interface: `now(): ZonedDateTime`, `ticks: Flow<ZonedDateTime>` (each minute),
  so time is fakeable in tests. `SystemAppClock` in `app` is the real one.
- `@Serializable` is on `Settings` and its parts, `PoolQuery`, `PhotoRef`, `WeatherNow`,
  `PlaceMatch` and `SemVer`, with `java.time` serializers in `core.model` (`LocalTime` as
  `HH:mm`, dates ISO), so F01 export, F03's query hash and F07's stored value share one form.

### PoolQuery

`PoolQuery` is built from `Settings.photos` by the pure function `PoolQuery.from(photos)`.
Fields: `allPhotos`, sorted `albumIds`, `personIds`, `favorites`, `includeArchived`, sorted
exclusions, `dateFilter`, `minRating`.

- With All photos on, the include lists and favorites are ignored.
- All photos off with no album, person or favorites source is treated as all photos instead
  of matching nothing: a blank frame is the worse failure. F10 still warns on 0 matches.
- `LastDays(n)` stays symbolic so the query (and F03's hash) does not change daily; F02
  resolves it to dates.

## 6. Shared interfaces (`core.contracts`)

F00 writes these interfaces and an in-memory fake of each in `core.contracts.fakes`, with
KDoc on every member. Fakes return fixed sample data so every screen can be built and
previewed before its data source exists. Fakes are used only in tests and previews (F13).

| Interface | Members | Implemented by |
| --- | --- | --- |
| `SettingsRepository` | `settings: StateFlow<Settings>`; `suspend firstLoaded(): Settings`; `suspend update(transform)`; `suspend exportTo(file, includeSecrets = false): Outcome<Unit>`; `suspend importFrom(file): Outcome<Settings>`; `suspend exportTo(out: OutputStream, includeSecrets = false)` and `suspend importFrom(input: InputStream)` (default bodies return `Err(Unknown)`) | F01 |
| `SecretStore` | `encrypt(plain: ByteArray): ByteArray`; `decrypt(blob): Outcome<ByteArray>` | F01 |
| `ImmichRepository` | `lastCallFailure: StateFlow<Failure?>`; `suspend testConnection(url, headers, apiKey): Outcome<ServerInfo>`; `suspend albums(forceReload = false)`; `suspend people(forceReload = false)`; `suspend searchPage(query: PoolQuery, cursor: String?, pageSize = 1000): Outcome<SearchPage>`; `suspend countMatches(query): Outcome<Int>`; `suspend memoriesFor(date): Outcome<List<PhotoRef>>`; `suspend detail(id): Outcome<PhotoDetail>`; `previewUrl(id)`; `thumbnailUrl(id)`; `personFaceUrl(id)` | F02 |
| `PhotoPool` | `state: StateFlow<PoolState>`; `offlineMode: StateFlow<Boolean>`; `suspend next(): PhotoRef?`; `suspend nextCached(): PhotoRef?` (default null); `suspend previous(): PhotoRef?`; `suspend peekNext(n): List<PhotoRef>`; `suspend markShown(id)`; `suspend drop(id)`; `suspend rebuild(reason)`; `suspend refreshMemories()` | F03 |
| `ImageService` | `imageLoader: ImageLoader`; `suspend load(ref): Outcome<LoadedPhoto>`; `prefetch(refs)`; `suspend isCached(id): Boolean`; `suspend clearCache()`; `cacheBytes(): Long` | F04 |
| `WeatherRepository` | `now: StateFlow<WeatherNow?>`; `suspend search(text): Outcome<List<PlaceMatch>>`; `suspend refresh()` | F07 |
| `RootShell` | `status: StateFlow<RootStatus>`; `suspend run(cmd: RootCommand): Outcome<String>`; `suspend probe()` | F11 |
| `HomeRole` | `suspend enable(): Outcome<Unit>`; `suspend disable(): Outcome<Unit>`; `isHome(): Boolean`; `openHomeChooser()` | F11 |
| `AppWatchdog` | `setInForeground(Boolean)`; `onUserLeaveHint()`; `exitOnPurpose()` | F11 |
| `DeviceMode` | `frameModeActive: StateFlow<Boolean>`; `exactAlarmsAllowed: StateFlow<Boolean>`; `refresh()` | F11 (`system.AndroidDeviceMode`) |
| `ScreenController` | `state: StateFlow<ScreenState>`; `suspend sleep()`; `suspend wake()`; `setWindowBrightness(level: Float?)` | F12 |
| `ScheduleService` | `active: StateFlow<Boolean>`; `wakeForMinutes(n)` | F12 |
| `Navigator` | section 4 | `app` |
| `DispatcherProvider` | `main`, `io`, `default`; `DefaultDispatcherProvider` | `core.contracts` |

The fake pool `FakePhotoPool.dropped` records ids passed to `drop`.

`RootCommand` is a sealed list of the only root commands the app may run (F11 defines the
text of each). No free-form root strings anywhere.

## 7. Logging (`core.log`)

- `Log.d/i/w/e(tag, message, throwable?)`. Writes to Logcat and to a rolling file:
  `getExternalFilesDir("logs")/pframe.log`, rotated at 1 MB, 3 files kept. On the frame the
  folder is pulled with `adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs`
  without root (**needs frame**). `RollingFileSink.lastLines(n)` serves F09's log viewer.
- `Log` drops messages before `Log.install(context)`, and so in JVM tests, which keeps
  `android.util.Log` out of unit tests.
- Redaction: the logger holds a `Redactor` that knows the current API key and every header
  value (F01 pushes them in on each settings change) and replaces each with `***` before
  writing. It ignores blank secrets and replaces longer ones first; very short header values
  are still redacted everywhere they appear. Never log a full URL with query string; log the
  path only (`LogUrls.pathOnly(url)`).
- File writes happen on one single-thread dispatcher. No logging in tight loops.
- Uncaught exceptions are logged by F11's handler before restart.

## 8. Conventions

- One ViewModel per screen exposing `StateFlow<UiState>`; events are function calls; no
  LiveData.
- Coroutines: `Dispatchers.IO` only inside repositories; ViewModels use `viewModelScope`.
  Inject a `DispatcherProvider` so tests can swap dispatchers.
- All times go through `AppClock`.
- Strings in `strings_<package>.xml`, English only.
- Window size: `core.ui.WindowSize` from `Configuration.screenWidthDp`/`screenHeightDp`,
  provided as `LocalWindowSize`. Compact < 600 dp wide, Medium < 840 dp, else Expanded;
  `isShort` under 480 dp tall. `textClass` is Compact for short windows, so a phone on its
  side (891×411 dp) does not get the frame's type. The frame (1138×711 dp) is Expanded.
- Text sizes: `PFrameTheme` picks `PFrameTypography` (Expanded, the frame),
  `PFrameTypographyMedium` or `PFrameTypographyCompact`. Settings body text is at least
  20 sp on Expanded and 16 sp on smaller windows. Overlay sizes in F06.
- Touch targets at least 48 dp. Material buttons keep their 40 dp look with Material's
  48 dp touch area.
- Insets: every screen root applies `safeDrawingPadding()` (system bars, cutout and
  keyboard). On the frame the window fits the system windows, so only the keyboard inset
  applies. The slideshow is the exception (F05 section 6).
- Previews use `@FramePreview` (`device = "spec:width=1138dp,height=711dp,dpi=180"`); screen
  previews use `@AllScreensPreview` (frame, phone, tablet).
- Robolectric tests run on a plain `android.app.Application` at SDK 29
  (`src/test/resources/robolectric.properties`) with the frame's qualifiers
  (`w1138dp-h711dp-land`), so `PFrameApp` does not start services in other features' tests.
  A test that needs it uses `@Config(application = PFrameApp::class)`. Phone tests use
  `PHONE_QUALIFIERS` and friends from `core.ui.Previews`; Android 11+ and 12+ checks use
  `Config.NEWEST_SDK` (API 37 in Robolectric 4.18.1). Robolectric denies exact alarms by
  default at 37, so alarm tests allow them explicitly.
- Every task ends with `./gradlew assembleDebug testDebugUnitTest lintDebug` passing.
- When the code has to differ from a spec, change the spec in the same PR.

## 9. Manifest permissions (all features, declared here once)

`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`,
`SYSTEM_ALERT_WINDOW` (needed to start an activity from the background on Android 10,
[background activity starts](https://developer.android.com/guide/components/activities/background-starts)),
`SCHEDULE_EXACT_ALARM` (Android 14+ denies it by default; F09 "Exact timing" asks for it),
`WRITE_EXTERNAL_STORAGE` and `READ_EXTERNAL_STORAGE` with `maxSdkVersion="29"` and
`requestLegacyExternalStorage="true"` (settings export on Android 10, F01), and a
`<queries>` entry for the HOME intent (F11 Home role, package visibility).
`usesCleartextTraffic="false"`.

## 10. Build variants

- `debug`: no applicationIdSuffix (so it replaces the same app on the frame), debuggable.
- `release`: R8 on, signed when `pframe.keystore.path`, `pframe.keystore.password`,
  `pframe.key.alias` and `pframe.key.password` are in `~/.gradle/gradle.properties`, never
  in the repo; without them `assembleRelease` builds an unsigned APK. Install with
  `adb install -r` (NFR-13).
- Lint: `OldTargetApi` and `ExpiredTargetSdkVersion` are on; `ChromeOsAbiSupport` is
  disabled (section 1).
- Version: the single source is the repo-root `version.txt` (currently `0.1.0`), maintained by
  release-please (section below). `versionName` is the optional Gradle project property
  `pframe.versionName` if set, else the content of `version.txt`. `versionCode` is the optional
  property `pframe.versionCode` if set, else major × 10000 + minor × 100 + patch computed from
  `versionName` (any `-suffix` is ignored). The build fails if `versionName` does not parse, if
  minor or patch is above 99, or if it is `0.0.0`. A set `pframe.versionCode` that is not a
  positive integer also fails the build. Pass properties with `-P` or as `ORG_GRADLE_PROJECT_`
  environment variables.

### CI and release (GitHub Actions)

Workflows live in `.github/workflows/`. `ci.yml` and `release.yml` use JDK 25 (Temurin) and
`gradle/actions/setup-gradle`.

- `ci.yml` runs on every pull request, on push to `main` and on manual dispatch. Job "Build and
  lint" runs `assembleDebug lintDebug` and uploads the lint report and the debug APK. Job
  "Unit tests" runs `testDebugUnitTest` and uploads the test reports only on failure.
- `pr-title.yml` runs on every pull request and checks that the PR title is a Conventional
  Commit: `type(scope)!: summary`. Types: feat, fix, perf, revert, docs, refactor, test, build,
  ci, chore, style. The scope is optional and uses the feature id (for example
  `feat(F05): ...`). `feat` bumps the minor version, `fix` and `perf` the patch, and `!` marks
  a breaking change. The changelog shows Features, Bug Fixes, Performance and Reverts; the
  other types (including `docs`) are hidden, and a hidden type never triggers a release
  (a visible `docs` section made a docs-only 1.0.1 release PR, #36, closed unmerged).
- `release.yml` runs on every push to `main`. Job "release-please" opens or updates the release
  PR "chore(main): release X.Y.Z", which bumps `version.txt` and `CHANGELOG.md`. Config is in
  `release-please-config.json` (release type "simple", tags `vX.Y.Z`, `bump-minor-pre-major`
  so breaking changes before 1.0 bump the minor) and `.release-please-manifest.json`; the
  bootstrap is the merge of PR #30. Merging the release PR creates the tag `vX.Y.Z` and the
  GitHub release with the changelog as its notes. Job "apk" runs in the same workflow, because
  a tag pushed with `GITHUB_TOKEN` does not start other workflows. It checks that `version.txt`
  equals the release version, runs the gate (`assembleDebug testDebugUnitTest lintDebug`), then
  builds a signed `assembleRelease`. It checks the signature with `apksigner`, then uploads
  `pframe-<version>.apk` to the GitHub release.
- Release PRs are opened with `GITHUB_TOKEN`, so CI does not run on them. They change only
  `version.txt` and `CHANGELOG.md`. The repo setting "Allow GitHub Actions to create and approve
  pull requests" (Settings → Actions → General) must be on.
- The first release is 1.0.0: after `docs/ACCEPTANCE.md` passes on the frame, merge a commit
  whose body has the footer `Release-As: 1.0.0`. release-please then proposes exactly 1.0.0.
- Signing uses only these repo secrets: `PFRAME_KEYSTORE_BASE64`, `PFRAME_KEYSTORE_PASSWORD`,
  `PFRAME_KEY_ALIAS`, `PFRAME_KEY_PASSWORD`. They are passed as the
  `pframe.keystore.path`, `pframe.keystore.password`, `pframe.key.alias` and
  `pframe.key.password` properties. The keystore is decoded to the runner's temp dir and
  removed afterwards. If `PFRAME_KEYSTORE_BASE64` is missing the release fails; it never
  publishes an unsigned APK.
- A `@GraphicsMode(NATIVE)` test whose first `Bitmap` would be made off the test thread (for
  example in a Coil fetcher) must first touch native graphics on the test thread in `@Before`.
  Otherwise, on the Linux runner, Robolectric's native runtime aborts the test JVM during JNI
  setup (`JniConstants: Class not found: java/nio/ShortBuffer`). See `CoilImageServiceTest`.
- First CI run: passed on PR #30. First tagged release: **not yet run**.

## 11. Done when

- `./gradlew assembleDebug testDebugUnitTest lintDebug` passes.
- The APK installs on the frame, opens to setup, and every route shows its screen.
- The APK contains only `armeabi-v7a` and `arm64-v8a` native libs, and only the two listed
  in section 2 (`unzip -l app-debug.apk | grep lib/`).
- All interfaces and fakes in sections 5 and 6 exist, with KDoc on every member.
- Unit tests: `Outcome` helpers, `SemVer` compare, `PoolQuery.from` defaults, redactor,
  `WindowSize` classes; `AppShellTest` (on the frame) and `AppShellPhoneTest`,
  `AppShellPhoneLandscapeTest` open every route. `AppShellTest` navigates through the
  `NavHostController` and the back dispatcher, never by on-screen text, and initialises a
  test WorkManager (`WorkManagerTestInitHelper`) so real screens may create the photo pool.
