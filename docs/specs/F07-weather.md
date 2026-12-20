# F07 · Weather and place search

**Wave 1. Depends on F00 (uses `publicHttp` from F02's `NetModule`; until F02 merges, build
a plain OkHttp client in tests). Owns `weather`, `WeatherModule`, and the
`settings/location` screen.**

Requirements covered: WTH-1 to WTH-6, CON-4 (never sends Immich secrets).

## 1. Services (both free, no key)

The facts below were checked by live calls on 2026-12-20.

### Geocoding (WTH-2)

`GET {settings.weather.geocodingUrl}?name=<text>&count=10&language=en&format=json`
([Open-Meteo Geocoding API](https://open-meteo.com/en/docs/geocoding-api)).

- Response `results[]` with `id`, `name`, `latitude`, `longitude` always present;
  `timezone`, `country`, `country_code`, `admin1` may be missing. No `results` key means no
  match.
- Search only when the text has 2 or more characters (1 character returns no `results`; 2
  match exactly, for example "Pa"; 3+ match by prefix), debounced 400 ms.
- The owner can narrow with a comma: "Paris, France" gives only places in France, "Paris,
  Texas" the one in Texas.

### Forecast (WTH-1, WTH-3)

`GET {settings.weather.apiUrl}?latitude=..&longitude=..&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=<place.timezone or auto>&forecast_days=1&temperature_unit=<celsius|fahrenheit>`
([Open-Meteo forecast docs](https://open-meteo.com/en/docs)).

- `current` is an object with `time`, `interval` and one number per variable.
- `daily` has `time[]` and one array per variable; use index 0.
- `timezone` is always sent (`place.timezone` or `auto`): without it the API answers 200 with
  `timezone: GMT`, and `daily` would be the UTC day.
- Coordinates are sent in plain decimal (`BigDecimal.toPlainString`), never `1.0E-4`.
- The URL setting is the base URL; PFrame appends the query. A custom URL must accept the
  same parameters (stated under the setting in F09).

### Errors (both APIs)

| What happened | Failure |
| --- | --- |
| 4xx with body `{"error": true, "reason": "..."}` | `BadResponse(reason)`; the location screen shows the reason |
| 5xx | `Server` |
| DNS or connect error | `Unreachable` |
| timeout | `Timeout` |
| TLS error | `Tls` |

## 2. WeatherRepository

- `now: StateFlow<WeatherNow?>`. Fetch in the unit the owner chose; `WeatherNow.unit`
  records it.
- Refresh every 30 minutes while the app runs (a coroutine in the app scope with `delay`,
  not WorkManager).
- A place change clears `now` until the new place's value arrives (the old place's weather
  would be wrong). A units change keeps the old value until the new one arrives (F06 hides
  the mismatch). A change of the forecast URL also restarts the cycle.
- Network `onAvailable` (`registerDefaultNetworkCallback`) fetches early only when the value
  is missing, in another unit, or 30 minutes old.
- On failure keep the last value; F06 hides it once older than 2 hours (WTH-6). Backoff on
  failure: 1, 2, 5, then 30 minutes.
- The last good value is stored with its place (`SavedWeather(place, weather)`) as JSON under
  `weather.lastJson` in F07's own DataStore file `weather.preferences_pb`, so the overlay
  shows at once after a reboot. A restored value is shown only if it is for the saved place;
  if it is younger than 30 minutes and in the current unit, the first fetch waits until it is
  30 minutes old.
- No place set: no calls, `now` stays null.

## 3. Location screen (`settings/location`, WTH-2, WTH-4)

Used from settings, and inside setup through `weather.LocationPicker(container, modifier,
onPlaceSaved)`, the same content `LocationScreen` shows under its title row.

- Search field, results list (up to 10): `name`, then `admin1, country` in smaller text.
- Tap a result: save `Place(name, admin1, country, lat, lon, timezone)` at once and show it as
  the current place with its coordinates (4 decimals).
- "Enter coordinates" expands two fields (lat −90..90, lon −180..180). They accept `,` as
  the decimal separator and use a text keyboard (number pads often lack the minus sign).
  Saving stores `Place(name = "lat, lon", timezone = null)` with 4 decimals and `.` as
  separator; the forecast then uses `timezone=auto`.
- Offline or error: inline message, the saved place is not touched.
- Layout: two panes on Medium and Expanded windows; on Compact one scrolling column with the
  current place, the search field above its results, then coordinates.

## 4. Tests

- MockWebServer: geocoding query string; parse with and without optional fields; no
  `results` key gives an empty list; a 400 body gives its reason.
- Forecast query string for °C and °F, with timezone and with `auto`; plain-decimal
  coordinates.
- Parse `current` and `daily[0]` from the captured real response
  `src/test/resources/openmeteo-forecast.json` (Paris, °C).
- Requests carry none of the Immich headers (assert header names).
- Refresh timing with a test dispatcher: 30 min cadence, backoff on failure, stored value
  restored only for the same place, place change clears `now`.
- `DataStoreLastWeatherStoreTest` reopens the file only after `cancelAndJoin()` of the first
  store's scope.
