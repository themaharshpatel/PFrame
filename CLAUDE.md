# PFrame

Native Kotlin + Jetpack Compose photo frame app for one rooted Android 10 frame
(armeabi-v7a, 1280×800, ~180 dpi). Talks to Immich v3.4.2 directly with an API key and
optional custom headers. No WebView, no ImmichFrame server.

## Commands

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug     # the gate: must pass before any PR/merge
./gradlew testDebugUnitTest --tests '*RoomPhotoPoolTest*'   # one test class
./gradlew assembleRelease    # signed only if keystore props are in ~/.gradle/gradle.properties
```

Tests are JVM only (JUnit 4, Robolectric at SDK 29, MockWebServer over HTTPS, Turbine,
in-memory Room). There are no instrumented tests. Frame scripts are in `scripts/` and read the
frame's address from `$FRAME`; never hard-code it.

## Where things are

- `docs/specs/INDEX.md`: the spec entry point. It lists features F00 to F13, which package each
  owns, and the requirement traceability. Each `docs/specs/Fnn-*.md` is one feature's spec.
- `docs/DECISIONS.md`: every place the code differs from a spec, and every assumption
  checked. Read it before changing a feature; add a dated section at the end when you decide
  something.
- `docs/CONTRACT_REQUESTS.md`: requested changes to shared contracts, and how each was resolved.
- `docs/ACCEPTANCE.md`: on-device checklist (all items "needs frame" until run on the frame).

Root package `dev.maharshpatel.pframe`, one module `:app`. Each feature owns a package:
`core.store` F01, `core.net` + `immich` F02, `photos` F03, `images` F04, `slideshow` F05,
`overlays` F06, `weather` F07, `setup` F08, `settings` F09, `pickers` F10, `system` F11,
`schedule` F12. F00 owns `app`, `core.model`, `core.contracts`, `core.log`, `core.ui`, the
manifest and the build files.

## Architecture rules

- **Shared contracts are frozen.** Types are in `core.model` and interfaces in
  `core.contracts` (with in-memory fakes in `core.contracts.fakes`). Changing one means
  recording it in `docs/DECISIONS.md` and updating every implementer and caller. Prefer
  adding an interface member with a default body.
- **Wiring:** `AppContainer` builds every service lazily by calling `<Feature>Module.create...`.
  Classes get dependencies through constructor parameters and never reach into the
  container. ViewModels are built with `viewModelFactory { initializer { ... } }`.
- **No DI framework:** no Hilt, Dagger or Koin. Only the libraries listed in F00 section 2
  are allowed; ask before adding any other.
- **Repositories never throw.** They return `Outcome<T>` with a `Failure`, and use
  `Dispatchers.IO` only inside, through `DispatcherProvider`.
- **All time goes through `AppClock`.**
- **HTTP:** every OkHttp client comes from `baseHttp` via `newBuilder()`; only `NetModule`
  creates clients, and a test enforces this. `immichHttp` adds the key and headers only to the
  configured Immich host. `publicHttp` (weather) never carries them.
- **Root:** commands are only the sealed `RootCommand` entries; no free-form root strings.
  Never touch `com.waophoto.fota`, device-owner APIs or the wallpaper service.
- **Screens:** one ViewModel per screen exposing `StateFlow<UiState>`. `PFrameNavHost` tags
  each route's root `screen:<route>` for tests. Strings go in
  `res/values/strings_<package>.xml`, English only. Settings body text is at least 20 sp.
  Previews use `@FramePreview`.
- **Settings:** `SettingsRepository.update` silently keeps the old value on a bad URL or
  header name. Validate first with `core.store.ServerUrl` and `core.store.HeaderNames`, the
  single URL and header rules.
- **Keep the release graph free of fakes.** `NoFakesInReleaseTest` checks this; fakes are
  allowed only in previews and tests.

## Interface points between features

- **Photo pool:** `PhotoPool.next()` does not mark a photo; call `markShown(id)` when it is
  on screen. `nextCached()` is for the first frame after start.
- **Navigation:** picker results come back once through `Navigator.photosResults`.
  `pickers.SourcesPanel` collects them; don't collect them yourself.
- **Screen:** F12 owns `FLAG_KEEP_SCREEN_ON` (`schedule.BrightnessEffect`).
- **Leaving the app on purpose:** call `watchdog.exitOnPurpose()` before opening Android
  Settings or any screen outside the app. Otherwise F11's heartbeat brings PFrame back on top.
- **Immich search:** `SearchPage.total` is always null (Immich 3.4.2 counts per page). Use
  `countMatches` (`/search/statistics`, which needs the `asset.statistics` key permission).

## Secrets and safety

- **Never log or commit secrets.** That covers API keys, header values and server URLs.
  `core.log` redacts known secrets and logs URL paths only.
- **Test placeholders:** tests use `https://immich.test` and `test-key`. The only certificate
  in the repo is the test-only `app/src/test/resources/tls/immich-test.p12`.
- **Keystores:** never commit keystores, passwords or `local.properties`.

## Git

`main` stays green. Work on a `feat/...` or `chore/...` branch, open a PR with `gh`, and
squash-merge. Don't tag `v1.0.0` until `docs/ACCEPTANCE.md` passes on the frame.
