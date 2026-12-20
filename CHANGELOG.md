# Changelog

Release notes for PFrame, newest first. New entries are written by release-please from the
Conventional Commit PR titles; `versionCode` is major×10000 + minor×100 + patch.

## [1.0.1](https://github.com/themaharshpatel/PFrame/compare/v1.0.0...v1.0.1) (2026-12-20)


### Documentation

* rewrite README for non-developers ([#37](https://github.com/themaharshpatel/PFrame/issues/37)) ([1e8c9de](https://github.com/themaharshpatel/PFrame/commit/1e8c9deab41b04444def6fb0e96f29cbae8b6064))
* tick the 1.0.0 release line in ACCEPTANCE.md ([#35](https://github.com/themaharshpatel/PFrame/issues/35)) ([f807afb](https://github.com/themaharshpatel/PFrame/commit/f807afb627efa56216575fefe6ba4ee0b7ac6d5a))

## [1.0.0](https://github.com/themaharshpatel/PFrame/compare/v0.1.0...v1.0.0) (2026-12-20)


### Bug Fixes

* **F11:** support AOSP su (su 0 sh -c) alongside su -c ([#32](https://github.com/themaharshpatel/PFrame/issues/32)) ([d0599ca](https://github.com/themaharshpatel/PFrame/commit/d0599cae1887a5ed12b95fe68ab6515b0026800e))


### Documentation

* record frame acceptance results of 2026-12-20 ([#34](https://github.com/themaharshpatel/PFrame/issues/34)) ([a5474bb](https://github.com/themaharshpatel/PFrame/commit/a5474bb30d58859536a78ad350de5cd9eeb44a82))

## 1.0.0 highlights

First release: a native Kotlin and Jetpack Compose Immich photo frame for the ZN-DP1002C
frame (Android 10, armeabi-v7a, 1280×800). Released after `docs/ACCEPTANCE.md` was run and
accepted on the frame (2026-12-20).

- **Setup:** first-run flow with server URL, custom header editor, API key and a four-line
  Test connection (reach, version, key, permissions) with specific error texts; resumes where
  it stopped; settings import.
- **Immich:** direct API access (Immich 3.4.2 or newer), API key and custom headers sent only
  to the Immich host, HTTPS only, preview-size images.
- **Photos:** all photos by default, or albums, people and favorites, with excluded albums and
  people, archived, date and rating filters; live match count in the pickers; shuffle or newest
  first with no repeats per cycle; refresh every 12 hours; memories ("N years ago") mixed in,
  first, or off.
- **Slideshow:** full screen, crossfade, slide or no transition, fit with blurred fill or
  fill and crop, split view for two portraits, prefetch so the screen never goes blank, first
  photo from cache at start.
- **Overlays:** clock, date, weather and photo info (date, place, people, description) in any
  corner, with solid or blurred backdrops and three text sizes.
- **Weather:** Open-Meteo forecast for a city found by search or typed coordinates, metric or
  imperial, refreshed every 30 minutes.
- **Offline:** 500 MB image cache (adjustable); keeps showing cached photos with an offline
  mark and recovers by itself with backoff.
- **System:** autostart after boot with a delay, optional "Use as Home app", restart after a
  crash or kill, root helpers with fallbacks and status.
- **Schedule and display:** active hours per day with screen off or dimmed, tap to wake for
  5 minutes, system, manual or automatic brightness.
- **Settings:** every option in grouped screens, export and import (secrets optional), log
  viewer, Android Settings and Home chooser shortcuts.
- **Logs:** rolling log files with secrets redacted, pullable with `scripts/logs.sh`.
- **Tools:** `scripts/` for install, logs, soak, smoothness, startup and Wi-Fi tests (the frame
  address comes from `FRAME`).
