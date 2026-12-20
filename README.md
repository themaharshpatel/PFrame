# PFrame

A native Kotlin and Jetpack Compose photo frame app for one rooted Android 10 frame
(ZN-DP1002C, armeabi-v7a, 1280×800). It talks to [Immich](https://immich.app) (v3.4.2 or
newer) directly with an API key and optional custom headers. There is no WebView and no
ImmichFrame server.

## Features

- First-run setup with server URL, custom headers, API key and a connection test
- Photo sources: all photos, albums, people and favorites, with exclusions and filters
- Full-screen slideshow with crossfade or slide transitions and blurred-fill fit
- Overlays (clock, date, weather, place) and "N years ago" memories
- Schedule and display brightness control
- Start on boot, Home app and watchdog restart on the rooted frame

See [CHANGELOG.md](CHANGELOG.md) for the full list.

## Build

Requires the Android SDK and JDK 17 or newer.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug   # the gate: must pass before any PR
./gradlew testDebugUnitTest --tests '*RoomPhotoPoolTest*'   # one test class
./gradlew assembleRelease                              # signed only if keystore props are set
```

Release signing reads `pframe.keystore.path`, `pframe.keystore.password`, `pframe.key.alias`
and `pframe.key.password` from `~/.gradle/gradle.properties`. Never commit keystores,
passwords or `local.properties`.

Tests are JVM only (JUnit 4, Robolectric, MockWebServer, Turbine, in-memory Room).

## Install on the frame

The scripts in `scripts/` read the frame's address from `$FRAME`:

```sh
FRAME=<frame-ip> scripts/install.sh   # build the signed release and install over the current app
FRAME=<frame-ip> scripts/logs.sh      # read logs
```

Also available: `startup.sh`, `soak.sh`, `gfx.sh`, `wifi-toggle.sh`.

## Project layout

One module, `:app`, root package `dev.maharshpatel.pframe`. Each feature owns a package
(`core.store`, `core.net`, `immich`, `photos`, `images`, `slideshow`, `overlays`, `weather`,
`setup`, `settings`, `pickers`, `system`, `schedule`). Dependencies are wired by hand in
`AppContainer`; there is no DI framework.

## Documentation

| File | Contents |
| --- | --- |
| [docs/specs/INDEX.md](docs/specs/INDEX.md) | Spec entry point, features F00 to F13, requirement traceability |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Where the code differs from a spec, and assumptions checked |
| [docs/CONTRACT_REQUESTS.md](docs/CONTRACT_REQUESTS.md) | Requested changes to shared contracts |
| [docs/ACCEPTANCE.md](docs/ACCEPTANCE.md) | On-device acceptance checklist |
| [CLAUDE.md](CLAUDE.md) | Architecture rules and conventions for contributors |

## Contributing

`main` stays green. Work on a `feat/...` or `chore/...` branch, open a PR, and squash-merge.
`v1.0.0` is tagged only after `docs/ACCEPTANCE.md` passes on the frame.
