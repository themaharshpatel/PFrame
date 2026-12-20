# F06 · Overlays (clock, date, weather, photo info)

**Wave 1 (pure UI, built on fakes). Depends on F00; reads F07's `WeatherRepository` and
F02's `detail()`. Owns `overlays`.**

Composables drawn over the photo. They are pure UI driven by parameters, so they can be
built and previewed on fakes in parallel with everything else.

Requirements covered: OVL-1 to OVL-6, WTH-5 (display), WTH-6.

## 1. Entry point

`@Composable OverlayLayer(settings: Settings.Overlays, units: Units, now: ZonedDateTime,
weather: WeatherNow?, details: OverlayDetails, modifier, safeInsets = slideshowSafeInsets())`.

`OverlayDetails` is `Single(photo: OverlayPhoto)` or `Split(left: OverlayPhoto, right: OverlayPhoto)`,
with `OverlayPhoto(detail: PhotoDetail?, yearsAgo: Int?, background: ImageBitmap? = null)`.
F05 fills `yearsAgo` from `yearsAgo(ref, today)` (F00) and `background` from F04's
`LoadedPhoto.background`, which the Blur style and Auto text colour need. Without a
background, Blur panels look like Solid panels and Auto text stays white. Both assume F05
draws that bitmap with crop scaling, centred, over the photo's area (whole screen, or its
half in split view).

F05 supplies `now` from `AppClock.ticks` (once a minute), `weather` from
`WeatherRepository.now`, and the details from `immich.detail(id)` for each photo on screen
(each info block fades in when its detail arrives). In split view both photos get their own
info (owner's decision, 2026-12-19).

The locale is `LocalLocale.current.platformLocale` (lint `NonObservableLocale` rejects
`Locale.getDefault()` in composables; same value, but it follows locale changes).

## 2. Blocks and placement (OVL-4)

Three blocks, each placed in its own corner:

| Block | Content | Corner setting |
| --- | --- | --- |
| Clock block | time, date under it | `clockCorner` (default bottom left) |
| Weather block | condition icon, temperature, condition and H/L | opposite edge from `clockCorner`, same side (bottom left → top left, bottom right → top right, top left → bottom left, top right → bottom right) |
| Info block | memory label, date taken, place, people, description | `infoCorner` (default bottom right) |

The `clock` switch hides the time and the date. The weather block is not part of the clock
block: it has its own backdrop and its own auto text colour pick. It has its own switch and
still shows when the `clock` switch is off (weather alone), in the corner from the rule above.
If both corners are the same, the info block stacks above the clock block. If the info block is
on the weather block's edge (top or bottom), they stack in one column, each on its own
corner's side: the weather block nearest the screen edge, the info block inward, with a 12 dp
gap. Side by side, a wide info block would run into the weather line. Text aligns to the screen edge of its
corner (right-aligned in right corners).

Margins and width by window size (F00 `LocalWindowSize`):

| Window | Block margin | Info block max width |
| --- | --- | --- |
| Expanded (the frame) | 32 dp | 60 % of the width |
| Medium | 24 dp | 50 % |
| Compact landscape (a phone on its side) | 16 dp | 50 % |
| Compact portrait (a phone held upright) | 16 dp | full width |

Every edge gets the larger of the block margin and `displayCutout ∪ systemGestures`
(`safeInsets`). The padding sits inside the area, so the Blur backdrop is still measured on
the whole area.

Compact portrait: blocks on the same edge (top or bottom) stack in one column, clock above
the details, each on its corner's side; blocks on opposite edges stay apart. Corner settings
still apply. The weather block is on the edge opposite the clock, so it never joins the
clock's column.

Split view: two info blocks, one per photo, each drawn inside its own half at the
`infoCorner` position of that half (for bottom right: the bottom right of the left half and
the bottom right of the right half). Each block's max width is 45 % of its half. The clock
block stays at its screen corner; if it lands in the same corner of a half as that half's
info block, that info block stacks above the clock block. On windows smaller than Expanded,
blocks in a half stack the same way as Compact portrait. People are capped at 3 names then
`+N` in split view, and the description is hidden if it would take more than one line (the
check subtracts the icon's width).

Known and kept: on the frame a Large clock beside a long info block, or split view with clock
and info on the same edge, can touch. `OverlayScreensTest` checks for no overlap only where
the frame never overlapped.

## 3. Content rules

- Time (OVL-1): `h:mm` with a smaller AM/PM marker for 12 hour, `HH:mm` for 24 hour. Uses the
  device time zone. Updates on the minute.
- Date: `DateTimeFormatter.ofPattern(settings.datePattern, locale)`. A bad pattern falls back
  to `EEE, d MMM` (validated in F09 too).
- Weather (OVL-2), one line: condition icon (1.1 × line height), the current temperature
  rounded, then `Partly cloudy · H 21° L 12°` (`OverlayFormat.weatherDetail`) at date size,
  ellipsized. `°C` or `°F` from `units`. Text follows the weather block's alignment (the clock's
  side). In a portrait window (any size class) with the clock on a top corner it is two lines:
  icon and temperature; then text and range. Hidden entirely when `weather` is null, fetched in
  another unit than `units` (not converted), or older than 2 hours; exactly 2 hours still shows
  (WTH-6).
- Memory label (SRC-13): when `yearsAgo` is set, a first line in the info block, "1 year ago"
  or "N years ago", shown even if the photo date switch is off. Hidden when `yearsAgo` is 0
  or null.
- Photo date (OVL-3): `d MMM yyyy` from `takenAt`.
- Place: `city, state, country` with empty parts skipped; at most 2 lines.
- People: names joined with `, `, at most 4 then `+N`; at most 2 lines.
- Description: one line, ellipsized at the block's max width.
- Each item hides itself when its switch is off or its value is empty.
- Info icons: Material Symbols Outlined `history`, `calendar_today`, `location_on`, `person`,
  `notes` as `overlays_ic_memory/date/place/people/description`, 0.9 × text size, centred on
  the first line, always at the start of the line (right corners too), drawn in the text
  colour.

## 4. Weather icons and text

Icons are Google's [Material Symbols](https://github.com/google/material-design-icons)
(Apache License 2.0), Outlined style, downloaded as Android vector drawables into
`res/drawable/`, renamed, with `android:tint` white (drawn in the text colour). No icon
library dependency. The licence line is the string `overlays_icons_license`, listed on F09's
About screen.

Source pattern:
`https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/<name>/materialsymbolsoutlined/<name>_24px.xml`

Map WMO `weather_code` ([Open-Meteo docs](https://open-meteo.com/en/docs)) to an icon and
a short English text. `is_day` picks the day or night icon for clear and partly cloudy.

| Codes | Material Symbol (day / night) | Drawable | Text |
| --- | --- | --- | --- |
| 0 | `sunny` / `clear_night` | `overlays_wx_clear_day`, `overlays_wx_clear_night` | Clear |
| 1, 2 | `partly_cloudy_day` / `partly_cloudy_night` | `overlays_wx_partly_day`, `overlays_wx_partly_night` | Partly cloudy |
| 3 | `cloud` | `overlays_wx_cloud` | Cloudy |
| 45, 48 | `foggy` | `overlays_wx_fog` | Fog |
| 51, 53, 55, 56, 57 | `rainy_light` | `overlays_wx_drizzle` | Drizzle |
| 61, 63, 65, 66, 67, 80, 81, 82 | `rainy` | `overlays_wx_rain` | Rain |
| 71, 73, 75, 77, 85, 86 | `weather_snowy` | `overlays_wx_snow` | Snow |
| 95, 96, 97, 99 | `thunderstorm` | `overlays_wx_storm` | Thunderstorm |
| anything else | `cloud` | `overlays_wx_cloud` | (no text) |

## 5. Style and readability (OVL-5, OVL-6)

| Style | Look |
| --- | --- |
| None | text with the shadow only |
| Solid | rounded 16 dp panel, black at 45 % alpha, 16 dp padding |
| Blur | same panel shape filled with a crop of the photo's blurred background bitmap from F04 (already blurred), plus black at 30 % alpha. No `RenderEffect` (API 31) |

**Shadow**, in every style: three layers, black 75 % blur 12 dp (1.5 dp down), 60 % blur
4 dp, 90 % blur 1 dp (a tight outline). Icons use the same layers as blurred alpha masks
(`Bitmap.extractAlpha` with `BlurMaskFilter`), made once per icon and size.

**Clock font:** Outfit (SIL OFL 1.1), static Bold and SemiBold TTFs from Outfit's own repo
(`Outfitio/Outfit-Fonts`, `fonts/ttf`) as `res/font/overlays_clock_bold.ttf` and
`overlays_clock_semibold.ttf` (static files avoid depending on variable-font support on API
29). Licence text in `docs/licenses/Outfit-OFL.txt`; the About line is the string
`overlays_clock_font_license`. The time is Bold with tabular figures (`tnum`); the date,
AM/PM marker and weather lines are SemiBold. The marker aligns to the time's baseline.

**Text sizes** (sp) on Expanded (the frame, about 1138×711 dp):

| Size | Time | Date | Info |
| --- | --- | --- | --- |
| Small | 64 | 22 | 16 |
| Medium | 88 | 28 | 20 |
| Large | 112 | 34 | 24 |

The AM/PM marker is 0.36 × time; the weather temperature is 1.4 × date and the condition and range the date size (on one
line or two).
`OverlayFormat.textSizes(size, textClass)` scales them by `WindowScale`: Expanded 1; Medium
time 0.8, date and weather 0.85, info 0.9; Compact time 0.6, date and weather 0.7, info 0.8.

**Text colour** (`overlays.textColor`). `White`, or no background bitmap: white text with a
black shadow. `Auto` (default; pure rules in `OverlayColors`): each panel samples the part
of `OverlayPhoto.background` under itself with the Blur panel's crop mapping and takes the
mean colour plus a chroma-weighted circular mean hue. The background the text sees is the
sample ÷ 0.75 (None, undoing F04's darkening), × 0.55 / 0.75 (Solid) or × 0.7 (Blur, which
draws the dimmed bitmap). Whichever of white or black contrasts more decides dark or bright:
- dark → an HSL pastel of the hue (lightness 0.86 to 0.94, saturation 0.25 + 0.35 × chroma,
  0 for greys) with a black shadow;
- bright → a deep tone (lightness 0.22 to 0.10), then #141414, with a white shadow at 75 %.

The first candidate reaching 4.5:1 contrast wins, else white or pure black (mid-grey photos
need pure black). The first value applies at once; later changes fade over 2 s. The picked
ink is exposed as a test-only semantics property.

## 6. Tests

- Pure formatting functions: 12/24 h and the separate marker, date pattern fallback, place
  joining, people `+N`, temperature in °C and °F, weather code table, stale or other-unit
  weather hidden, memory label, text size table and window scaling.
- `OverlayColors`: contrast ratio, HSL round trip, area sampling, pastel on dark and deep
  tone on bright areas, grey and mid-grey fallbacks, every grey level keeps 4.5:1 in every
  style.
- Robolectric Compose: weather absent when `weather = null`; info block absent until its
  detail arrives; info lines and icons follow the switches; split view has two info blocks
  and one clock; every style renders with and without a backdrop.
- Weather block layout (Robolectric Compose, test tag `WEATHER_BLOCK`): the weather block is
  not inside the clock block; it sits on the opposite vertical edge from `clockCorner` on the
  same side, for all four corners, and still shows with the clock switch off; one line in
  landscape, two lines in portrait with the clock on a top corner; with the info block on the
  same edge, weather is nearest the edge with a 12 dp gap; split view has one weather block,
  in the half holding the clock.
- `OverlayScreensTest`: frame, phone and tablet layouts; Compact portrait stacking; no
  overlap inside the margins and inside cutout and gesture insets (where the frame never
  overlapped). Exception: on a short window (a phone on its side) the weather block is only
  checked for bounds, not overlap. With every info line on, the clock and info column on
  one edge can reach the weather line on the other edge by a few dp (known limit, frame not
  affected).
- Previews (`@AllScreensPreview`) for each corner, style and size on a white and a black
  photo (visual review; no screenshot tests).
