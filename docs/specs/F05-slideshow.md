# F05 · Slideshow screen

**Wave 3. Depends on F03, F04 (and F06 for overlay composables, F12 for brightness and screen
state; use F00 fakes until merged). Owns `slideshow`.**

The full-screen screen that runs all day: timing, transitions, split view, gestures,
immersive mode and the offline mark.

Requirements covered: SLD-1 to SLD-9, NAV-1, NAV-2, BOOT-5, OFF-2, OFF-3, NFR-4, NFR-5, NFR-6, NFR-7.

## 1. State

`SlideshowViewModel` exposes `StateFlow<SlideshowUiState>`:

| Field | Meaning |
| --- | --- |
| `current: Frame?` | what is on screen: `Single(SlidePhoto)` or `Split(left, right)`, where `SlidePhoto(ref, loaded)` keeps the ref for the memory "years ago" value. Each shown frame has a `key` and a `direction` (forward or back) |
| `outgoing: Frame?` | the frame fading or sliding out, null when idle |
| `paused: Boolean` | NAV-2 center tap |
| `offline: Boolean` | from `PhotoPool.offlineMode` |
| `message: SlideMessage?` | `NoPhotos`, `Loading(progress?)` (progress only while the pool is `Building`), or null |
| `details` | `PhotoDetail`s of the photos on screen, fetched only when a photo info overlay is on |
| `showSwipeHint: Boolean` | first time only (`system.setupHintShown` false) |
| `pauseIcon: Boolean` | brief pause or play icon, 1 s |

The ViewModel owns one coroutine loop (started with the screen's `onStart`, stopped on
`onStop`):

```
loop:
  frame = nextFrame()            // waits for decode, see section 3
  show(frame); pool.markShown(ids)
  images.prefetch(pool.peekNext(3)); details.prefetch()
  wait(interval) unless paused or a tap skips
```

- `interval` and transition settings are read from `Settings` on each turn, so changes apply
  without a restart.
- The loop does not start a turn while `ScreenController.state` is `Off`; a turn that fell
  due meanwhile runs as soon as the screen is on again.
- A turn with no photo available ends early when `PhotoPool.state` changes (for example the
  first build finishing), not only after one interval.
- Taps queue commands. A right tap shows the next photo and restarts the interval; resuming
  from pause restarts the full interval.
- Messages: `NoPhotos` when the last `next()` returned null and the pool is `Empty` (drawn
  over the last photo if there is one); `Loading` only while nothing was shown yet. Once a
  photo was shown, no turn ever clears it.

## 2. Screen layout (Compose)

- Root `Box(fillMaxSize, background Black)`. Photos are full-bleed.
- Layer 1, background: if `FitBlur`, the blurred bitmap drawn with `ContentScale.Crop`,
  scaled up (SLD-4). If `FillCrop`, nothing.
- Layer 2, photo: `Image(bitmap, contentScale = Fit or Crop)`. No motion while shown (SLD-5).
- Split view: `Row` of two equal halves with an 8 dp black gap, each half always fitted over
  its own blurred background (when F04 made one). Each half is 4 dp narrower than the halves
  F06 lays out its info blocks in.
- Layer 3, overlays: F06's `OverlayLayer(...)` with `OverlayDetails.Single` or, in split view,
  `OverlayDetails.Split(left, right)`, each `OverlayPhoto` carrying the photo's detail,
  `yearsAgo` (SRC-13) and its blurred `background`.
- Layer 4, status: offline mark (a small cloud-off icon, 24 dp, 40 % white, top right),
  pause icon, messages, swipe hint. Status marks keep out of
  `displayCutout ∪ systemGestures` (`overlays.slideshowSafeInsets()`), but only where that
  inset is larger than 16 dp, so the frame (insets 0 in immersive mode) is unchanged.
- Layer 5: F12's `InactiveBlackLayer(container.screenController)`, above photo, overlays
  and status marks. The gesture handler sits on the root, so touches still reach it.

## 3. Next frame and split view (SLD-6, SLD-8)

1. The very first frame after start comes from `pool.nextCached()` (NFR-5), falling back to
   `next()`; every later frame from `pool.next()`. If null: offline with nothing cached keeps
   the current frame; an empty pool shows `NoPhotos`.
2. Hidden people: when `photos.skipHiddenPeople` is on, read `immich.detail(id)` before
   decoding. `hasHiddenPerson` true means `pool.drop(id)` and take the next photo. These
   skips do not use the 5 load attempts below, but there are at most 20 per turn, after which
   the next photo is shown anyway. Offline or a detail error shows the photo (fail open, so a
   flaky server never blanks the frame). A photo with both a hidden and a visible person is
   skipped. The split-view partner is checked the same way; photos shown going back are not
   re-checked. Immich search has no hidden-person filter, and sending every hidden person's
   id in a `none` filter could be thousands of ids, hence the check here. A dropped photo is
   back after the next pool rebuild and is dropped again when reached; turning the setting
   off needs no rebuild.
3. `photo = images.load(ref)`:
   - `NotFound` drops the photo and tries the next (max 5 per turn, then wait one interval).
   - `BadResponse` or `Unknown` (undecodable) drop the photo on its second failure, so a
     broken file cannot block the pool, which returns the same unmarked photo again.
   - Any other failure (connectivity, auth) keeps the current photo and waits one interval;
     nothing is dropped.
4. If `splitPortraits`, the window is landscape, and `photo.isPortrait`: the first ref in
   `pool.peekNext(10)` (other than the photo itself) with `height > width` (from the pool
   row; 0 is never chosen) is loaded; only that one candidate is tried per turn. If it is
   portrait after decode, show `Split(photo, second)` and mark both shown. Otherwise show
   `Single`. In portrait windows (a phone held upright, `onWindow(portrait)` fed from
   `LocalWindowSize`) split view is off and a portrait fills the screen alone.
5. The next frame is decoded before the interval ends (prefetch). If the interval ends
   before it is ready, keep the current photo and show the new one as soon as it is ready.
   Never show a blank or loading screen once a first photo was shown.

Previous (left tap): skips back-stack photos already on screen (so going back from a split
frame does not show its left photo alone), shows a `Single`, and calls `markShown`, which F03
ignores for back-stack entries. The next turn replays the forward back stack.

**Detail prefetch** (`DetailPrefetcher`): when "skip hidden people" or a photo info overlay
is on, after each photo is shown it loads `immich.detail` for the next 20 photos, and again
when 5 or fewer upcoming photos still have their details (topping up to 20 ahead). The first
failure ends a run, so an offline frame does not queue requests; the next photo tries again.
F02's detail LRU of 30 holds 20 ahead plus the current photo and the split partner.

## 4. Transitions (SLD-3)

- An `Animatable` (linear, `transitionMs`) read inside `graphicsLayer`, so only the draw
  phase runs per animation frame; no recomposition per frame of the bitmaps (NFR-4).
- Crossfade (default 2 s): the incoming frame's alpha goes 0 to 1 over the outgoing frame at
  alpha 1.
- Slide: only the incoming frame moves, from the right over the outgoing one (from the left
  when going back).
- None: swap instantly.
- The ViewModel drops the outgoing frame after `transitionMs`. Previous-photo taps use the
  same transition.

## 5. Gestures (NAV-1, NAV-2)

One `pointerInput` on the root; the rules are the pure `GestureRules`:

| Gesture | Rule | Action |
| --- | --- | --- |
| Swipe down | pointer down within the top 15 % of height, vertical drag > 80 dp, more vertical than horizontal; or from anywhere with a vertical drag > 200 dp (`LONG_SWIPE_DP`, OQ-3) | navigate to `settings` (pauses the loop) |
| Tap left third | x < width / 3 | `previous()`, reset timer |
| Tap right third | x > 2 × width / 3 | next now, reset timer |
| Tap center | otherwise | toggle `paused`, show icon 1 s |
| Any gesture while `ScreenController.state` is not `On` | any | `scheduleService.wakeForMinutes(5)` (SCH-2), nothing else (no navigation, no pause) |

The first swipe-down hides the hint and sets `setupHintShown = true`. On gesture-navigation
phones the system takes edge swipes first; taps and the long swipe down still work away
from the edges.

## 6. Window (SLD-1, BOOT-5)

- Immersive sticky: `WindowCompat.setDecorFitsSystemWindows(false)` and
  `WindowInsetsControllerCompat.hide(systemBars())`,
  `systemBarsBehavior = BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`. Re-applied in `onResume` and
  on focus change. When the slideshow leaves composition the bars are shown again and, below
  Android 15 (the frame), `decorFitsSystemWindows` is restored so settings screens keep
  their normal layout; on Android 15+ `MainActivity` made the window edge to edge and it
  stays so.
- Screen on and brightness are F12's: the screen calls `schedule.BrightnessEffect(container)`
  once. It sets the window brightness and owns `FLAG_KEEP_SCREEN_ON`; the slideshow never
  sets the flag itself.

## 7. Network recovery (OFF-3, NFR-7)

- While `offline`, a recovery job probes with
  `immich.searchPage(PoolQuery.from(photos), null, pageSize = 1)` with backoff 5 s, 10 s,
  20 s, 40 s, then every 60 s. A success clears F03's offline mode through
  `lastCallFailure`.
- When offline mode ends (by the probe or by any other call) and the pool is stale
  (`Empty`, `Failed`, or `Ready` older than `refreshHours`): `pool.rebuild("recovered")`.
- `ConnectivityManager.registerDefaultNetworkCallback`: `onAvailable` ends the current
  backoff wait at once.
- No exception from networking may reach the loop; every call returns `Outcome`.

## 8. Lifecycle

- `onStop` (Home pressed, screen off) cancels the loop; `onStart` resumes with the current
  frame still shown, then continues after an interval.
- Rotation: the ViewModel outlives activity recreation; the loop stops with the old
  activity and resumes with the new one without taking a photo (a photo is taken only when
  nothing is on screen). `RunningSlideshow` delegates to an internal
  `SlideshowRunner(vm, ...)` so a test can host it in a recreated activity.
- Process start to first photo: NFR-5 (10 s with cache, 20 s cold), helped by
  `nextCached()` (section 3).
- Returning from settings: if photo settings changed, the loop keeps showing the old pool
  until the rebuild commits.
- Not configured: without a configured server the screen creates nothing (no ViewModel, no
  pool, no loop), shows "No server is set up. Tap to set up." and any touch opens `setup`. It
  opens `setup` by itself only when the server stops being configured while the slideshow is
  shown (remembered with `rememberSaveable`). `setup` is already the start route without a
  server, so this covers Home pressed during setup.

## 9. Tests

- ViewModel with fake pool, fake image service and `StandardTestDispatcher`: advances one
  photo per interval; interval change applies on the next turn; pause stops it; left tap
  goes back; right tap skips and resets the timer; stop keeps the frame and start continues.
- First frame prefers a cached photo, then follows the pool.
- Split view: portrait + portrait within the next 10 gives `Split`; portrait + landscape gives
  `Single`; a second that is not portrait after decode gives `Single`; split off and portrait
  windows show portraits alone.
- Slow decode: the current photo stays until the next is ready; no `null` frame emitted.
- 404 drops and continues; 5 missing in a row waits one interval; an undecodable photo is
  dropped on its second failure.
- Hidden people skipped and dropped when on, shown when off.
- Detail prefetch loads the next 20, waits until 5 are left, stops at the first failure.
- Screen `Off` pauses the loop and a tap wakes; a tap while dimmed wakes without navigation.
- Offline: backoff schedule, recovery on success, rebuild if stale (also when offline mode
  ends by itself), no rebuild of a fresh pool, network available retries at once.
- Rotation keeps the photo and does not advance the pool.
- Gesture rule function (pure): table of start points and drags to actions.

## 10. On-device checks (needs frame)

- 24 h run at 10 s interval: no stutter visible, memory flat (NFR-3, NFR-4).
- Wi-Fi off 10 min: keeps going from cache with the offline mark, recovers on its own.
- All three tap zones and the swipe down work with a finger on the real screen; the long
  swipe down from below the top 15 % does not misfire (drop it if it does).
- Immersive mode stays hidden after a transient swipe.
- On a gesture-navigation phone: taps and swipe down work away from the edges.
