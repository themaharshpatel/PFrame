# F06 · Overlays (clock, date, weather, photo info)

**Wave 1 (pure UI, built on fakes). Depends on F00; reads F07's `WeatherRepository` and
F02's `detail()`. Owns `overlays`.**

Composables drawn over the photo. They are pure UI driven by parameters, so they can be
built and previewed on fakes in parallel with everything else.

Requirements covered: OVL-1 to OVL-6, WTH-5 (display), WTH-6.

## 1. Entry point

`@Composable OverlayLayer(settings: Settings.Overlays, units: Units, now: ZonedDateTime,
weather: WeatherNow?, details: OverlayDetails, modifier)`.

`OverlayDetails` is `Single(photo: OverlayPhoto)` or `Split(left: OverlayPhoto, right: OverlayPhoto)`,
with `OverlayPhoto(detail: PhotoDetail?, yearsAgo: Int?)`. F05 fills `yearsAgo` from
`yearsAgo(ref, today)` (F00).

F05 supplies `now` from `AppClock.ticks` (once a minute), `weather` from
`WeatherRepository.now`, and the details from `immich.detail(id)` for each photo on screen
(loaded after the photos appear; each info block fades in when its detail arrives). In split
view both photos get their own info (owner's decision, 2026-12-19).

## 2. Blocks and placement (OVL-4)

Two blocks, each placed in its own corner with 32 dp margin:

| Block | Content | Corner setting |
| --- | --- | --- |
| Clock block | time, date under it, weather row under the date | `clockCorner` (default bottom left) |
| Info block | date taken, place, people, description | `infoCorner` (default bottom right) |

If both corners are the same, stack the info block above the clock block. Text aligns to
the screen edge of its corner (right-aligned in right corners).

Split view: two info blocks, one per photo, each drawn inside its own half at the
`infoCorner` position of that half (for bottom right: the bottom right of the left half and
the bottom right of the right half). Each block's max width is 45 % of its half. The clock
block stays at its screen corner; if it lands in the same corner of a half as that half's
info block, that info block stacks above the clock block. People are capped at 3 names
then `+N` in split view, and the description is hidden if it would take more than one line.

## 3. Content rules

- Time (OVL-1): `h:mm` with a smaller `a` marker for 12 hour, `HH:mm` for 24 hour. Uses the
  device time zone. Updates on the minute.
- Date: `DateTimeFormatter.ofPattern(settings.datePattern, Locale.getDefault())`. A bad
  pattern falls back to `EEE, d MMM` (validated in F09 too).
- Weather row (OVL-2): condition icon, current temperature rounded, short text, then
  `H 12° L 4°`. `°C` or `°F` from `units`. Hidden entirely when `weather` is null or older
  than 2 hours (WTH-6).
- Photo date (OVL-3): `d MMM yyyy` from `takenAt`.
- Memory label (SRC-13): when `yearsAgo` is set, a small first line in the info block,
  "1 year ago" or "N years ago", shown even if the photo date switch is off. Hidden when
  `yearsAgo` is 0 or null.
- Place: `city, state, country` with empty parts skipped.
- People: names joined with `, `, at most 4 then `+N`.
- Description: one line, ellipsized at 60 % of screen width.
- Each item hides itself when its switch is off or its value is empty.

## 4. Weather icons and text

Icons are Google's [Material Symbols](https://github.com/google/material-design-icons)
(Apache License 2.0), Outlined style. The repo already ships each one as an Android vector
drawable XML, so nothing needs converting: the agent downloads the 10 files below into
`res/drawable/`, renames them, sets `android:tint` to white, and adds the licence line to the
About screen's open-source list (F09). No icon library dependency is added. All 10 URLs were
checked on 2026-12-19 and return the file.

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

Icons are drawn at the weather row's text height (about 1.2 × the date text size) with the
same shadow as the text.

## 5. Style and readability (OVL-5, OVL-6)

| Style | Look |
| --- | --- |
| None | white text with a 2-layer shadow (black 60 %, blur 8 dp, and black 40 %, blur 2 dp) |
| Solid | rounded 16 dp panel, black at 45 % alpha, 16 dp padding |
| Blur | same panel shape filled with a crop of the photo's blurred background bitmap from F04 (already blurred), plus black at 30 % alpha. No `RenderEffect` (API 31). |

Text sizes (sp, at density 180 the screen is about 1138×711 dp):

| Size | Time | Date / weather | Info |
| --- | --- | --- | --- |
| Small | 48 | 20 | 16 |
| Medium | 64 | 26 | 20 |
| Large | 84 | 32 | 24 |

Every style keeps text readable on white and on black photos; the shadow stays on in all
styles.

## 6. Tests

- Pure formatting functions: 12/24 h, date pattern fallback, place joining, people `+N`,
  temperature in °C and °F, weather code table, stale weather hidden.
- Compose previews for each corner, each style, each size, on a white and a black photo
  (used for a quick visual review; screenshot tests are not required).
- Robolectric Compose test: weather row absent when `weather = null`.
