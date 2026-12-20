# PFrame

**Turn an Android screen into a digital photo frame that shows your own photos from
[Immich](https://immich.app).**

Immich is a self-hosted photo library, like a private Google Photos running on your own server.
PFrame connects to it and plays your photos as a full-screen slideshow, with the time, the
date and the weather on top. It runs on a dedicated photo frame, an old tablet or a phone.

It was built for a wall-mounted Android 10 photo frame, so it starts by itself, keeps
running for weeks, and needs nobody to touch it.

## What it does

- **Shows your photos, full screen.** It changes photos with a smooth crossfade or slide.
  Two portrait photos can share the screen. A blurred background fills the empty space,
  so no photo is cropped (cropping to fill the screen is also available).
- **Lets you choose which photos.** It shows all your photos by default. You can choose
  albums, people or favourites instead, and hide albums or people you don't want to see.
  You can also filter by date or rating. It shuffles them or shows the newest first, and it
  doesn't repeat a photo until all of them have been shown.
- **"On this day" memories.** It mixes in photos from the same day in earlier years, with an
  "N years ago" label.
- **Shows the time, date and weather.** You can place the clock, date, weather and photo
  details (when, where, who) in any corner, in three text sizes. The weather is free and
  needs no account.
- **Keeps working when the internet drops.** It keeps showing photos it has already
  downloaded (up to 500 MB by default), shows a small offline mark, and catches up when the
  connection returns.
- **Follows a daily schedule.** Set active hours for each day. Outside them, the screen
  turns off or dims, and a tap wakes it for 5 minutes. Brightness can be automatic, manual or
  follow the system.
- **Looks after itself on a dedicated frame.** It starts after a power cut, comes back if it
  crashes, and can replace the home screen so the frame only ever shows photos.

## How to use it

Swipe down to open the settings. Tap the left third of the screen to go back a photo, the
right third to go forward, and the middle to pause.

## What you need

- **An Immich server**, version 3.4.2 or newer, that the device can reach over HTTPS.
- **An Immich API key.** Create one in Immich under *Account settings → API keys*. Give it
  these permissions:
  - `asset.read`, `asset.view` and `asset.statistics`
  - `album.read`, `person.read`, `memory.read` and `user.read`
- **An Android device with Android 10 or newer.** Phones, tablets and photo frames all
  work, on 32-bit or 64-bit ARM.
- **Optional: a rooted device**, for the full photo-frame behaviour: starting
  automatically, staying in front, and turning the screen fully off at night. Without root,
  PFrame works as a normal app, and on tablets you can turn on *Frame mode* for
  landscape lock and autostart.

## Install

1. Download `pframe-<version>.apk` from the
   [latest release](https://github.com/themaharshpatel/PFrame/releases/latest).
2. Open it on the device and allow installing from this source when Android asks. Or, from
   a computer: `adb install pframe-<version>.apk`.
3. Open **PFrame** and follow the setup:
   - Enter your Immich address.
   - Add any extra headers your server needs, for example for a proxy such as
     Cloudflare Access.
   - Paste your API key.
   - Press **Test connection**. It checks that the server is reachable, its version, the
     key and its permissions, and tells you exactly what's wrong if one fails.
   - Pick your city for the weather.

The slideshow starts as soon as setup is done. To move your setup to another device, use
Settings → Export, then Import on the other device.

To update, install the new APK over the old one. Your settings are kept.

## Privacy

- PFrame talks only to **your** Immich server, plus [Open-Meteo](https://open-meteo.com) for
  the weather.
- Your API key and custom headers are stored encrypted on the device. They are only ever
  sent to your Immich server, never to the weather service or anywhere else.
- There are no ads, no analytics and no account. Logs stay on the device, and secrets are
  removed from them.

---

## For developers

PFrame is a native Kotlin and Jetpack Compose app. It has one module (`:app`) and no WebView,
no DI framework and no backend of its own.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug   # build, test, lint: must pass before a PR
./gradlew assembleRelease                              # signed if the keystore props are set
```

- **Requirements:** the Android SDK and JDK 17 or newer. Tests run on the JVM only (JUnit 4,
  Robolectric, MockWebServer, Turbine, in-memory Room).
- **Release signing:** reads `pframe.keystore.*` and `pframe.key.*` from
  `~/.gradle/gradle.properties`. Never commit keystores or passwords.
- **Device scripts:** `scripts/` holds scripts for a real device (install, logs, startup time,
  smoothness, memory soak). They read the device address from `FRAME`, for example
  `FRAME=<device-ip> scripts/logs.sh`.

### Documentation

- [docs/specs/INDEX.md](docs/specs/INDEX.md): the specifications for each feature (F00–F13)
  and requirement traceability.
- [docs/ACCEPTANCE.md](docs/ACCEPTANCE.md): the on-device acceptance checklist and its
  results.
- [CHANGELOG.md](CHANGELOG.md): what changed in each release.
- [CLAUDE.md](CLAUDE.md): architecture rules and conventions for contributors.

### Contributing and releases

- **Branches:** `main` stays green. Work on a `feat/...` or `fix/...` branch, open a pull
  request, and squash-merge it.
- **PR titles:** use [Conventional Commits](https://www.conventionalcommits.org), such as
  `feat(F05): ...` or `fix(F02): ...`. A check enforces this, because the titles decide the
  next version number.
- **Releases are automatic.** [release-please](https://github.com/googleapis/release-please)
  keeps a release pull request open. Merging it tags the version, writes the changelog, and
  attaches a signed APK to the GitHub release. The version lives in `version.txt`; don't
  edit it by hand.
