# F04 · Image pipeline (loading, cache, blur)

**Wave 2. Depends on F02 (uses `immichHttp` and URL builders). Owns `images`, `ImagesModule`.**

Downloads, decodes and caches photos at screen size, makes the blurred background copy, and
tells the slideshow whether a photo is portrait.

Requirements covered: SLD-4, SLD-7, SLD-8, OFF-1, OFF-2 (cache side), NFR-3, NFR-4, NFR-8.

## 1. Coil ImageLoader

One `ImageLoader` built in `ImagesModule`, shared by the slideshow and the pickers:

| Setting | Value | Why |
| --- | --- | --- |
| Network fetcher | `OkHttpNetworkFetcherFactory(callFactory = { immichHttp })` | auth headers (F02) |
| Memory cache | max 48 MB | about 8 screen-size bitmaps at 1280×800×4 B ≈ 4 MB, plus picker thumbnails (NFR-3) |
| Disk cache | `getCacheDir()/images`, max `Settings.system.cacheMb` | OFF-1 |
| Bitmap config | `ARGB_8888`; hardware bitmaps allowed for display | API 29 supports them |
| Crossfade | off (F05 owns transitions) | |
| Cache headers | ignore server cache headers (`respectCacheHeaders(false)`) | preview images for an id do not change |

Cache key: the image URL without query, plus `size`. Disk cache size change: Coil fixes the
size when the loader is built, so a new size applies after the next app start; settings say
so under the slider (F09). "Clear cache" calls `diskCache.clear()` and `memoryCache.clear()`.

## 2. load(ref) for the slideshow

Returns `LoadedPhoto(id, sharp: ImageBitmap, background: ImageBitmap?, isPortrait: Boolean)`.

1. Request `previewUrl(id)` with `size(1280, 800)`, `Scale.FIT`, `precision(INEXACT)`.
   Coil decodes with subsampling, so the bitmap is never larger than 1280×800 (NFR-3).
2. Orientation (SLD-7): Immich's `preview` is generated upright from EXIF, so no rotation is
   applied on the device (assumption: check with a photo that has EXIF orientation 6; if it
   is sideways, read `exifInfo.orientation` from `detail(id)` and rotate in a Coil
   `Transformation`). Record the result in `docs/DECISIONS.md`.
3. `isPortrait = height > width` of the decoded bitmap.
4. Background (SLD-4, only for `FitBlur`): a second request for the same URL with
   `size(64, 40)` (cache hit on disk, cheap decode) and `BlurTransformation(radius)` from
   section 3; returned as a small bitmap that F05 scales up to fill the screen with
   `FilterQuality.Low`. Radius by `blurStrength`: Light 4, Medium 8, Strong 14 (pixels at
   64 px width). Darken by multiplying RGB by 0.75.
5. Timeout 30 s. Errors map to `Failure` (404 gives `NotFound`, so F05 calls `pool.drop`).

## 3. Blur without RenderEffect

`RenderEffect` needs API 31, so the blur is pure Kotlin on the small bitmap:
- Stack blur (or three box-blur passes) on an `IntArray` from `getPixels`, horizontal then
  vertical, radius from section 2. At 64×40 this is under 1 ms.
- Runs in Coil's transformation dispatcher. No RenderScript (deprecated).
- The blurred bitmap is stored in the memory cache under its own key.

## 4. Prefetch (SLD-8)

- `prefetch(refs)` enqueues `ImageRequest`s with `memoryCachePolicy(ENABLED)` for the next
  photo and `DISABLED` for photos 2 and 3 (disk only), so memory holds at most the current,
  next and outgoing photo.
- F05 calls `prefetch(peekNext(3))` right after each photo appears. The next photo must be
  fully decoded before its turn; if not ready when the interval ends, F05 waits for it (no
  blank screen) up to 30 s, then skips it.

## 5. Offline cache index

`isCached(id)`: `imageLoader.diskCache?.openSnapshot(previewKey(id))?.use { true } ?: false`.
Cheap file check; F03 calls it in batches of 20.

## 6. Memory budget (NFR-3)

- Never keep `LoadedPhoto` objects outside F05's current, next and outgoing slots.
- Picker thumbnails load at 160×160 dp.
- On `onTrimMemory(TRIM_MEMORY_RUNNING_LOW)` or worse, clear the memory cache except the
  current photo (F05 holds a strong reference).

## 7. Tests

- Blur: a white square on black blurs into a smooth ramp; output size equals input size;
  radius 0 returns input.
- `load` with a fake fetcher returns `isPortrait` correctly for 600×900 and 900×600.
- 404 maps to `NotFound`.
- Disk cache key is stable for the same id.

## 8. On-device check

- Profile 1 hour of slideshow at 10 s interval in Android Studio memory profiler: Java +
  native heap stays flat and the app stays under 300 MB.
- Transition frames measured with `adb shell dumpsys gfxinfo dev.maharshpatel.pframe`:
  janky frames under 5 % during crossfades (NFR-4).
