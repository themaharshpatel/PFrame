# Contract requests

Shared contracts (`core.model`, `core.contracts`, `AppContainer`, `PFrameNavHost`, the
manifest and the build files) are owned by F00 and frozen. A feature agent that needs a
change does not make it: it adds an entry here and says so in its PR (index rule 3). The
orchestrator resolves open entries as F00's owner between waves.

## Format

Add new entries at the end, one `###` heading each:

```markdown
### <date> · <Fnn> · <short title>

- **What:** the exact change (type, member, signature, manifest entry, dependency).
- **Why:** what the feature cannot do without it.
- **Who is affected:** every feature that uses or implements the changed contract.
- **Requesting feature:** Fnn, branch, PR link if open.
- **Status:** open | accepted (commit) | rejected (reason)
```

## Entries

### 2026-12-20 · F07 · AppShellTest should not depend on placeholder tags and texts

- **What:** in `app/src/test/.../app/AppShellTest.kt` (F00), stop finding real screens by
  `placeholder:<route>` tags and the exact text `back`. Suggested: each route screen sets
  `Modifier.testTag("screen:<route>")` on its root (placeholders included), and the test goes
  back with `Navigator.back()` through the activity's back dispatcher or a `screen:` tag check,
  not by clicking text.
- **Why:** F07 replaces the `settings/location` placeholder. To keep the test green without
  editing `app`, `LocationScreen` still tags its root `placeholder:settings/location` and its
  "Back" button carries the semantics text `back`. Both are workarounds to drop once the test
  changes. Every later feature that replaces a route placeholder (F05, F08, F09, F10) will hit
  the same problem.
- **Who is affected:** F00 (owns the test), F05, F07, F08, F09, F10.
- **Requesting feature:** F07, branch `feat/F07-weather`.
- **Status:** accepted (2026-12-20, orchestrator as F00 owner). `PFrameNavHost` wraps every
  route's screen in a root tagged `screen:<route>` (`SCREEN_TAG_PREFIX`); `AppShellTest`
  navigates through the `NavHostController` and the back dispatcher, never by on-screen text.
  F07's two workarounds in `LocationScreen` are removed. Feature screens need no test tag of
  their own for the shell test.

### 2026-12-20 · F09 · AppShellTest container cannot create the photo pool

- **What:** in `app/src/test/.../app/AppShellTest.kt` (F00), initialise WorkManager for the
  test (`WorkManagerTestInitHelper.initializeTestWorkManager(context)` from `work-testing`,
  or a `Configuration.Provider` test application), or run the test with a container whose
  services are fakes.
- **Why:** the test builds a real `AppContainer` on a plain `Application`. Any route screen
  that reads `container.photoPool` starts `RoomPhotoPool`, whose start job calls
  `WorkManager.getInstance` and crashes a background coroutine ("WorkManager is not
  initialized properly"), failing the test at random. F09 works around it by touching the
  pool only once the Photos group is shown; F05's slideshow cannot avoid the pool.
- **Who is affected:** F00 (owns the test), F05, F09.
- **Requesting feature:** F09, branch `feat/F09-settings-ui`.
- **Status:** accepted (2026-12-20, orchestrator as F00 owner). `AppShellTest` calls
  `WorkManagerTestInitHelper.initializeTestWorkManager` before building the container, so real
  screens may read `container.photoPool`. F09's and F08's lazy pool access can stay; it is no
  longer required.

### 2026-12-20 · F05 · First frame from cache (NFR-5)

- **What:** new `PhotoPool.nextCached(): PhotoRef?` with a default body returning null: like
  `next()`, but only a photo already in the image cache (first cached among the next unshown
  photos in pool order; F03 checks at most 200). Does not mark the photo.
- **Why:** F05 section 8 asks to show a cached photo first after process start (NFR-5: first
  photo under 10 s with a warm cache). No contract let the slideshow ask for one, so F05 left
  it out (PR #13).
- **Who is affected:** F03 (implements it in `RoomPhotoPool`), F05 (calls it for the very first
  frame, then `next()` as before). Fakes and delegates keep compiling through the default body.
- **Requesting feature:** F05 (raised in its PR report), resolved by the orchestrator.
- **Status:** accepted (2026-12-20). Meaning narrowed from "newest cached" to "first cached in
  pool order": the cache keeps no recency the pool can query, and the goal is time to the first
  photo, which either meets.

### 2026-12-20 · Orchestrator · Overlay text colour setting

- **What:** `Settings.Overlays.textColor: OverlayTextColor` (enum `White`, `Auto`), default
  `Auto`. Stored by F01 under `overlays.textColor` and included in export. F04 also makes the
  blurred background when it is `Auto`, because the colour is picked from it.
- **Why:** owner request (cosmetic pass): white overlay text blends into bright photos. Auto
  picks a pastel colour per overlay block from the photo under it, with at least 4.5:1
  contrast; White keeps the old look.
- **Who is affected:** F01 (codec), F04 (background needed), F06 (uses it), F09 (settings row
  in the Overlays group), export files (an old file without the key imports as `Auto`).
- **Requesting feature:** owner, via the orchestrator.
- **Status:** accepted (2026-12-20).


### 2026-12-20 · Owner · Skip photos of people hidden in Immich

- **What:** `Settings.Photos.skipHiddenPeople: Boolean`, default `true`, stored by F01 under
  `photos.skipHiddenPeople` and included in export (an old file imports as `true`).
  `PhotoDetail.hasHiddenPerson: Boolean = false`, set by F02 from the `isHidden` flag of the
  people on `GET /assets/{id}`. `FakePhotoPool.dropped` records ids passed to `drop`.
- **Why:** Immich search has no filter for hidden people, so photos that show them reach the
  slideshow although the picker lists only visible people. Sending every hidden person's id in
  a `none` filter would make the query huge.
- **Who is affected:** F01 (codec), F02 (detail mapping), F05 (check before showing), F10
  (switch in the sources panel). F03 is unchanged and `PoolQuery` has no new field, so
  toggling does not rebuild the pool.
- **Requesting feature:** owner, via the orchestrator.
- **Status:** accepted (2026-12-20).

### 2026-12-20 · F00 (orchestrator) · Phones and tablets

- **What:** `FrameMode { Auto, On, Off }` and `FrameMode.isActive(root)` in `core.model`;
  `Settings.System.frameMode` (default `Auto`, key `system.frameMode`); new interface
  `DeviceMode` (`frameModeActive`, `exactAlarmsAllowed`, `refresh()`) with `FakeDeviceMode`;
  `AppContainer.deviceMode`; `core.ui.WindowSize`, `LocalWindowSize`, the phone and tablet
  preview annotations and Robolectric qualifier constants.
- **Why:** phones and tablets must not get kiosk behaviour, and screens need the window size.
- **Who is affected:** F01 (codec), F04-F06 (sizes), F07-F10 (layouts, frame mode and exact
  timing rows), F11 (owns `AndroidDeviceMode`, gates kiosk features), F12 (gates root screen
  off, exact alarm fallback), F03 (exact alarm fallback).
- **Requesting feature:** owner, via the orchestrator.
- **Status:** accepted (2026-12-20).

### 2026-12-20 · F01/F09 (phones and tablets) · Stream export and import

- **What:** two members with default bodies on `SettingsRepository`:
  `suspend fun exportTo(out: OutputStream, includeSecrets: Boolean = false): Outcome<Unit>` and
  `suspend fun importFrom(input: InputStream): Outcome<Settings>`. Same JSON, validation and
  secret rules as the `File` versions, no storage permission check; the caller opens and
  closes the stream. Defaults return `Err(Unknown)`. Implemented by
  `DataStoreSettingsRepository` and `FakeSettingsRepository`.
- **Why:** from Android 11 apps cannot write `/sdcard/PFrame`, and targetSdk 37 has no
  legacy storage; export and import there use the system file picker, which gives a
  `content://` document, not a file.
- **Who is affected:** F01 (implementation), F08 and F09 (callers through
  `core.store.SettingsDocuments`). No existing caller changes; the frame keeps the file.
- **Requesting feature:** F01/F09, phones and tablets.
- **Status:** accepted by orchestrator (pre-authorized), 2026-12-20.
