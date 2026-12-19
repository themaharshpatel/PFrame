# F05 · Slideshow screen

**Wave 3. Depends on F03, F04 (and F06 for overlay composables, F12 for brightness; use F00
fakes until merged). Owns `slideshow`.**

The full-screen screen that runs all day: timing, transitions, split view, gestures,
immersive mode and the offline mark.

Requirements covered: SLD-1 to SLD-9, NAV-1, NAV-2, BOOT-5, OFF-2, OFF-3, NFR-4, NFR-5, NFR-6, NFR-7.

## 1. State

`SlideshowViewModel` exposes `StateFlow<SlideshowUiState>`:

| Field | Meaning |
| --- | --- |
| `current: Frame?` | what is on screen: `Single(LoadedPhoto)` or `Split(left, right)` |
| `outgoing: Frame?` | the frame fading or sliding out, null when idle |
| `paused: Boolean` | NAV-2 center tap |
| `offline: Boolean` | from `PhotoPool.offlineMode` |
| `message: SlideMessage?` | `NoPhotos`, `NotConfigured`, `Loading(progress)`, or null |
| `showSwipeHint: Boolean` | first time only (`system.setupHintShown` false) |
| `pauseIcon: Boolean` | brief pause or play icon, 1 s |

The ViewModel owns one coroutine loop (in `viewModelScope`, restarted on `onStart`, stopped
on `onStop`):

```
loop:
  frame = nextFrame()            // waits for decode, see section 3
  show(frame); pool.markShown(ids)
  images.prefetch(pool.peekNext(3))
  wait(interval) unless paused or a tap skips
```

`interval` and transition settings are read from `Settings` on each turn, so changes apply
without a restart.

## 2. Screen layout (Compose)

- Root `Box(fillMaxSize, background Black)`.
- Layer 1, background: if `FitBlur`, the blurred bitmap drawn with `ContentScale.Crop`,
  scaled up (SLD-4). If `FillCrop`, nothing.
- Layer 2, photo: `Image(bitmap, contentScale = Fit or Crop)`. No motion while shown (SLD-5).
- Split view: `Row` of two equal halves, each with its own blurred background and its photo
  fitted, 8 dp black gap between.
- Layer 3, overlays: F06's `OverlayLayer(...)` with `OverlayDetails.Single` or, in split view,
  `OverlayDetails.Split(left, right)`, loading `immich.detail(id)` for every photo on screen,
  with `yearsAgo` set for memory photos (SRC-13).
- Layer 4, status: offline mark (a small cloud-off icon, 24 dp, 40 % white, top right),
  pause icon, messages, swipe hint.
- Layer 5, gestures (section 5).

## 3. Next frame and split view (SLD-6, SLD-8)

1. `ref = pool.next()`; if null: offline with nothing cached keeps the current frame; empty
   pool shows `NoPhotos`.
2. `photo = images.load(ref)`. `NotFound` calls `pool.drop(ref.id)` and tries the next
   (max 5 tries per turn, then wait one interval).
3. If `splitPortraits` and `photo.isPortrait`: look through `pool.peekNext(10)` for a ref with
   `height > width` (from the pool row; skip if 0), load it, and confirm `isPortrait` after
   decode. If confirmed, show `Split(photo, second)` and mark both shown. Otherwise show
   `Single`.
4. The next frame is decoded before the interval ends (prefetch). If the interval ends
   before it is ready, keep the current photo and show the new one as soon as it is ready.
   Never show a blank or loading screen once a first photo was shown.

## 4. Transitions (SLD-3)

- Crossfade (default 2 s): both frames drawn, incoming alpha animates 0 to 1 with
  `animateFloatAsState`, `LinearEasing`. Outgoing frame stays at alpha 1 underneath, then is
  dropped.
- Slide: incoming slides in from the right with `Animatable` on `graphicsLayer.translationX`
  (direction from the left when going back).
- None: swap instantly.
- Use `graphicsLayer` for alpha and translation only; no recomposition per frame of the
  bitmaps (NFR-4). Previous-photo taps use the same transition.

## 5. Gestures (NAV-1, NAV-2)

One `pointerInput` on the root:

| Gesture | Rule | Action |
| --- | --- | --- |
| Swipe down | pointer down within the top 15 % of height, vertical drag > 80 dp, more vertical than horizontal | navigate to `settings` (pauses the loop) |
| Tap left third | x < width / 3 | `previous()`, reset timer |
| Tap right third | x > 2 × width / 3 | next now, reset timer |
| Tap center | otherwise | toggle `paused`, show icon 1 s |
| Tap while screen is dimmed or off by schedule | any | `scheduleService.wakeForMinutes(5)` (SCH-2), no navigation |

A swipe down that starts lower on the screen also opens settings if the vertical drag is
> 200 dp (assumption: makes the gesture forgiving on a frame where the top edge is hard to
reach; drop if it misfires). The first swipe-down hides the hint and sets
`setupHintShown = true`.

## 6. Window (SLD-1, BOOT-5)

- Immersive sticky: `WindowCompat.setDecorFitsSystemWindows(false)` and
  `WindowInsetsControllerCompat.hide(systemBars())`,
  `systemBarsBehavior = BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`. Re-apply in `onResume` and
  on focus change.
- `FLAG_KEEP_SCREEN_ON` while the slideshow is in front and the schedule says active
  (F12 clears it before sleeping).
- Brightness: call F12's `BrightnessEffect()` composable inside the screen.

## 7. Network recovery (OFF-3, NFR-7)

- While `offline`, a recovery job calls `immich.searchPage(..., size=1)` or `/server/ping`
  with backoff 5 s, 10 s, 20 s, 40 s, then every 60 s. On success: clear `offline`, and if
  the pool is empty or older than `refreshHours`, `pool.rebuild("recovered")`.
- Also listen to `ConnectivityManager.registerDefaultNetworkCallback`; on `onAvailable`,
  retry at once.
- No exception from networking may reach the loop; every call returns `Outcome`.

## 8. Lifecycle

- `onStop` (Home pressed, screen off) cancels the loop; `onStart` resumes with the current
  frame still shown, then continues.
- Process start to first photo: show the newest cached photo first if the pool has any
  cached entry (NFR-5: 10 s with cache, 20 s cold).
- Returning from settings: if photo settings changed, the loop keeps showing the old pool
  until the rebuild commits.
- `NotConfigured` (no server) navigates to `setup`.

## 9. Tests

- ViewModel with fake pool, fake image service and `StandardTestDispatcher`: advances one
  photo per interval; pause stops it; left tap goes back; right tap skips and resets timer.
- Split view: portrait + portrait within the next 10 gives `Split`; portrait + landscape gives
  `Single`; a pool `width/height` of 0 is not chosen as the second.
- Slow decode: the current photo stays until the next is ready; no `null` frame emitted.
- 404 drops and continues.
- Offline: backoff schedule, recovery on success, rebuild if stale.
- Gesture rule function (pure, unit-tested): table of start points and drags to actions.

## 10. On-device check

- 24 h run at 10 s interval: no stutter visible, memory flat (NFR-3, NFR-4).
- Wi-Fi off 10 min: keeps going from cache with the offline mark, recovers on its own.
- All three tap zones and the swipe down work with a finger on the real screen.
