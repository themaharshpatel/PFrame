# F04 · Image pipeline (loading, cache, blur)

**Wave 2. Depends on F02 (uses `immichHttp` and URL builders). Owns `images`, `ImagesModule`.**

Downloads, decodes and caches photos at screen size, makes the blurred background copy, and
tells the slideshow whether a photo is portrait.

Requirements covered: SLD-4, SLD-7, SLD-8, OFF-1, OFF-2 (cache side), NFR-3, NFR-4, NFR-8.

## 1. Coil ImageLoader

One `ImageLoader` built in `ImagesModule`, shared by the slideshow and the pickers:

| Setting | Value | Why |
| --- | --- | --- |
| Network fetcher | only `OkHttpNetworkFetcherFactory(callFactory = { immichHttp })`; `serviceLoaderEnabled(false)` | auth headers (F02); Coil cannot pick up its service-loaded fetcher with a default, unauthenticated client |
| Memory cache | max 48 MB | about 8 screen-size bitmaps at 1280×800×4 B ≈ 4 MB, plus picker thumbnails (NFR-3) |
| Disk cache | `getCacheDir()/images`, max `Settings.system.cacheMb` | OFF-1 |
| Bitmap config | `ARGB_8888`; hardware bitmaps allowed for display | API 29 supports them |
| Crossfade | off (F05 owns transitions) | |
| Cache headers | ignored | Coil 3's default `CacheStrategy` stores every 2xx response and serves the disk copy without asking the server; preview images for an id do not change |

- Disk cache key: URL without query plus the `size` value, for example
  `https://<server>/api/assets/<id>/thumbnail#size=preview` (`ImageKeys.diskKey`). Changing
  the server URL starts a new cache, which is right for a different server.
- Memory cache keys are Coil's defaults (URL, size and transformation key), so the blurred
  copy has its own entry, plus the screen size as the extra `pframe.screen` = `WxH`, so a
  bitmap fitted to the old orientation is not reused after a rotation (Coil would otherwise
  accept a larger cached bitmap). The disk copy is shared.
- Disk cache size: read when Coil first opens the cache, after waiting up to 2 s for
  `SettingsRepository.firstLoaded()`; `system.cacheMb` clamped to 100..4096. A new size
  applies after the next app start; settings say so under the slider (F09).
- "Clear cache" calls `diskCache.clear()` and `memoryCache.clear()`.

## 2. load(ref) for the slideshow

Returns `LoadedPhoto(id, sharp: ImageBitmap, background: ImageBitmap?, isPortrait: Boolean)`.

1. Request `previewUrl(id)` at screen size, `Scale.FIT`, `precision(INEXACT)`. Coil decodes
   with subsampling, so the bitmap is never larger than the screen (NFR-3). The screen size
   comes from the constructor parameter `screenSize: () -> PixelSize`, default
   `images.DisplayScreenSize`: the default display's real size on Android 10 (the frame:
   1280×800, bars included, as the slideshow is immersive),
   `WindowManager.maximumWindowMetrics` on Android 11+. It is read on every sharp request,
   so after a rotation the next request has the new size without a listener. In
   split-screen or freeform windows the decode is the display size, a bit larger than the
   window (accepted; never larger than the screen).
2. Orientation (SLD-7): no rotation on the device, and `detail(id)` is not called for it.
   Immich 3.4.2's `preview` is already upright: `server/src/services/media.service.ts`
   (`extractOriginalImage`) decodes a non-RAW original with `orientation: null`, and
   `media.repository.ts` (`getImageDecodingPipeline`) calls sharp `rotate(undefined)`, which
   in sharp 0.35 is `autoOrient()` (rotate and mirror from EXIF, then drop the tag). A RAW
   file's preview gets the EXIF orientation passed explicitly
   (`ORIENTATION_TO_SHARP_ROTATION`). The preview is written from raw pixels, so it carries
   no orientation tag and Coil cannot rotate it a second time. **Needs frame:** a photo
   whose original has EXIF orientation 6 shows upright.
3. `isPortrait = height > width` of the decoded bitmap.
4. Background (SLD-4): a second request for the same URL with `size(64, 40)`, `Scale.FILL`,
   `Precision.EXACT` (cache hit on disk, cheap decode) and `BlurTransformation(radius)` from
   section 3, so the bitmap is 64 px wide for landscape and 40 px tall for portrait photos
   and covers the photo's aspect; F05 draws it scaled up with `ContentScale.Crop` and
   `FilterQuality.Low`. Radius by `blurStrength`: Light 4, Medium 8, Strong 14 (pixels at
   64 px width). Made when `fitMode` is `FitBlur`, **or** `overlays.style` is `Blur`, **or**
   `overlays.textColor` is `Auto`, because F06 needs the bitmap for Blur panels and for
   picking the text colour. A failed background leaves it null; the photo still loads.
5. Errors: Coil keeps no error body, so a JSON `Content-Type` stands in for "Immich wrote
   it" when mapping 401/403 through F02's `ErrorMapping`; 404 on `/assets/...` is `NotFound`
   (F05 then calls `pool.drop`). A preview URL that is not absolute (server not set) gives
   `BadResponse("server not configured")` without a request. More than 30 s gives `Timeout`.

## 3. Blur without RenderEffect

`RenderEffect` needs API 31, so the blur is pure Kotlin on the small bitmap:
- Stack blur (triangular weights, edges clamped) on all four channels of an `IntArray` from
  `getPixels`, horizontal then vertical, then RGB × 0.75 to darken. It works on any size; on
  the frame the input is the 64×40 copy (under 1 ms).
- Runs in Coil's transformation dispatcher. No RenderScript (deprecated).
- The blurred bitmap is stored in the memory cache under its own key.

## 4. Prefetch (SLD-8)

- `prefetch(refs)`: the first ref gets the sharp request (memory and disk) plus its
  background; refs 2 and 3 get a 64×40 decode with the memory cache off, which downloads the
  full preview to disk while decoding cheaply. So memory holds at most the current, next and
  outgoing photo.
- Requests for one photo id are serialised by a per-id lock, so a `load` during a prefetch
  of the same photo waits and then hits the cache instead of downloading twice (Coil's own
  de-dupe is `@ExperimentalCoilApi`, so not used).
- F05 calls `prefetch(peekNext(3))` right after each photo appears. If the next photo is not
  ready when the interval ends, F05 keeps the current one until it is (no blank screen).

## 5. Offline cache index

`isCached(id)`: `imageLoader.diskCache?.openSnapshot(diskKey(id))?.use { true } ?: false`.
Cheap file check; F03 calls it in batches of 20.

## 6. Memory budget (NFR-3)

- Never keep `LoadedPhoto` objects outside F05's current, next and outgoing slots.
- Picker thumbnails load at 160×160 dp.
- `TRIM_MEMORY_RUNNING_LOW` or a higher level (and `onLowMemory`) clears the memory cache;
  F05's strong reference keeps the photo on screen.

## 7. Tests

`CoilImageServiceTest` runs Robolectric in `GraphicsMode.NATIVE`: the legacy shadows cannot
decode with `ImageDecoder`, which Coil uses on API 29.

- Blur: a white square on black blurs into a smooth ramp; output size equals input size;
  radius 0 returns input.
- `load` with a fake fetcher returns `isPortrait` correctly for 600×900 and 900×600, from
  the decoded bitmap.
- Background is a darkened copy for `FitBlur` and absent for `FillCrop` without Blur
  overlays.
- 404 maps to `NotFound`, and the request carries the API key.
- Disk cache key is stable for the same id; a second load is a memory cache hit.
- A downloaded preview is on disk, `isCached` sees it, `clearCache` removes it; prefetch
  puts the next photos on disk.

## 8. On-device checks (needs frame)

- Profile 1 hour of slideshow at 10 s interval in Android Studio memory profiler: Java +
  native heap stays flat and the app stays under 300 MB.
- Transition frames measured with `adb shell dumpsys gfxinfo dev.maharshpatel.pframe`:
  janky frames under 5 % during crossfades (NFR-4).
- The EXIF orientation 6 photo in section 2 shows upright.
