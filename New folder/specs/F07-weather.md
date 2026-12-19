# F07 · Weather and place search

**Wave 1. Depends on F00 (uses `publicHttp` from F02's `NetModule`; until F02 merges, build
a plain OkHttp client in tests). Owns `weather`, `WeatherModule`, and the
`settings/location` screen.**

Requirements covered: WTH-1 to WTH-6, CON-4 (never sends Immich secrets).

## 1. Services (both free, no key)

### Geocoding (WTH-2)

`GET {settings.weather.geocodingUrl}?name=<text>&count=10&language=en&format=json`
([Open-Meteo Geocoding API](https://open-meteo.com/en/docs/geocoding-api)).

- Response `results[]` with `id`, `name`, `latitude`, `longitude`, `timezone`, `country`,
  `country_code`, `admin1` (empty fields are omitted, so all but `id`, `name`, `latitude`,
  `longitude` are nullable). No `results` key means no match.
- Search only when the text has 2 or more characters (1 character returns nothing; 2 match
  exactly; 3+ match by prefix), debounced 400 ms.
- The owner can narrow with a comma: "Paris, France" (supported by the API).
- HTTP 400 returns `{"error": true, "reason": "..."}`: show the reason.

### Forecast (WTH-1, WTH-3)

`GET {settings.weather.apiUrl}?latitude=..&longitude=..&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=<place.timezone or auto>&forecast_days=1&temperature_unit=<celsius|fahrenheit>`
([Open-Meteo forecast docs](https://open-meteo.com/en/docs)).

- `current` is an object with `time`, `interval` and one number per variable.
- `daily` has `time[]` and one array per variable; use index 0.
- `timezone` is required when daily variables are requested.
- The URL setting is the base URL; PFrame appends the query. A custom URL must accept the
  same parameters (stated under the setting in F09).

## 2. WeatherRepository

- `now: StateFlow<WeatherNow?>`. Fetch in the unit the owner chose; `WeatherNow.unit`
  records it. A unit change triggers a refresh, and F06 hides a value whose unit does not
  match the setting until it arrives.
- Refresh every 30 minutes while the app runs (a coroutine in the app scope with `delay`,
  not WorkManager), on place or unit change, and on network `onAvailable` if the value is
  older than 30 minutes.
- On failure keep the last value; F06 hides it once older than 2 hours (WTH-6). Backoff on
  failure: 1, 2, 5, then 30 minutes.
- Last good value is persisted to DataStore (key `weather.lastJson`) so the overlay shows at
  once after a reboot.
- No place set: no calls, `now` stays null.

## 3. Location screen (`settings/location`, WTH-2, WTH-4)

Used inside setup (F08 embeds the same composable) and from settings.

- Search field, results list (up to 10): `name`, then `admin1, country` in smaller text.
- Tap a result: save `Place(name, admin1, country, lat, lon, timezone)` and show it as the
  current place with its coordinates (4 decimals).
- "Enter coordinates" expands two number fields (lat −90..90, lon −180..180). Saving them
  stores `Place(name = "lat, lon", timezone = null)` and the forecast uses `timezone=auto`.
- Offline or error: inline message, the saved place is not touched.

## 4. Tests

- MockWebServer: geocoding query string; parse with and without optional fields; no
  `results` key gives an empty list; 400 body gives its reason.
- Forecast query string for °C and °F, with timezone and with `auto`.
- Parse `current` and `daily[0]` from a captured real response saved under
  `src/test/resources/openmeteo-forecast.json` (capture once by hand).
- Requests carry none of the Immich headers (assert header names).
- Refresh timing with a test dispatcher: 30 min cadence, backoff on failure, persisted
  value restored.
