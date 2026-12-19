# F02 · Immich client and networking

**Wave 1. Depends on F00. Owns `core.net`, `immich`, `NetModule`, `ImmichModule`.**

Everything that talks to the Immich server: HTTP clients, the owner's custom headers, error
mapping, the endpoint contract and `ImmichRepository`.

Requirements covered: CON-1, CON-2 (sending), CON-4, CON-5, CON-6, NFR-8, NFR-9, NFR-10, NFR-11.

## 1. HTTP clients

One base OkHttp client, `baseHttp`, built once in `NetModule`. Every other client is made
from it with `baseHttp.newBuilder()`, so all of them share **one thread pool (`Dispatcher`)
and one `ConnectionPool`**. Nothing in the app calls `OkHttpClient()` or
`OkHttpClient.Builder()` except `NetModule` for `baseHttp` (lint or a unit test enforces it).

| Client | Built as | Used for | Interceptors | Timeouts |
| --- | --- | --- | --- | --- |
| `baseHttp` | `OkHttpClient.Builder()` | never used directly | `LoggingInterceptor` (path and status only) | connect 10 s, read 15 s |
| `immichHttp` | `baseHttp.newBuilder()` | every Immich call and Coil image loads (F04) | adds `ImmichAuthInterceptor` | read 30 s, call 60 s |
| `publicHttp` | `baseHttp.newBuilder()` | weather and geocoding (F07) | none added | as base |
| test client | `baseHttp.newBuilder()` | `testConnection` only, built per call | adds a one-off auth interceptor with the unsaved url, headers and key | as `immichHttp` |

- Shared `Dispatcher`: `maxRequests = 16`, `maxRequestsPerHost = 6` (assumption: enough
  for image prefetch plus API calls on this frame; tune in F13).
- `ImmichAuthInterceptor` reads the current `Settings.server` from a `StateFlow` on every
  request (no restart after a settings change). It adds `x-api-key` and every custom header
  **only when the request host equals the configured server host and port** (CON-4). Any
  other host gets no secrets, even through a redirect.
- Secrets never leak across clients: `publicHttp` and the test client are built from
  `baseHttp`, never from `immichHttp`, so they do not carry `ImmichAuthInterceptor`. The
  base client has no auth interceptor. A unit test asserts each client's interceptor list.
- `followRedirects(false)` and `followSslRedirects(false)` on `immichHttp` and the test
  client: a 3xx is a signal for CON-6, not something to follow.
- HTTPS only: Immich requests to `http://` URLs fail with `Failure.BadResponse("https required")`.
- `retryOnConnectionFailure(true)` on the base.
- `testConnection` must use the url, headers and key passed in, not the saved ones, so setup
  can test before saving.

## 2. Endpoint contract

PFrame uses 10 read-only endpoints, checked against the
[Immich v3.4.2 OpenAPI spec](https://raw.githubusercontent.com/immich-app/immich/v3.4.2/open-api/immich-openapi-specs.json)
(`info.version` = 3.4.2). Copy that file to
`app/src/test/resources/immich-openapi-3.4.2.json`; a test checks every DTO field name and
every path below against it. **No endpoint or field outside this table may be used.**

Base path: server URL + `/api`. Auth: header `x-api-key` (security scheme `api_key`).

| Use | Method and path | Operation ID | Key permission | Notes |
| --- | --- | --- | --- | --- |
| Reachability | `GET /server/ping` | pingServer | none | expects `{"res":"pong"}` (assumption: check here) |
| Version | `GET /server/version` | getServerVersion | none | `major`, `minor`, `patch`; require ≥ 3.4.0 |
| Who am I | `GET /users/me` | getMyUser | `user.read` | `name`, `email` |
| Key permissions | `GET /api-keys/me` | getMyApiKey | none | `permissions[]`; warn on missing |
| Albums | `GET /albums` | getAllAlbums | `album.read` | `id`, `albumName`, `assetCount`, `albumThumbnailAssetId`, `shared`; call once with no params and once with `isShared=true`, merge by `id` |
| People | `GET /people` | getAllPeople | `person.read` | `page`, `size` (max 1000), `withHidden=false`; `people[]` with `id`, `name`, `isHidden`; page until `hasNextPage` false; drop empty names |
| Photo search | `POST /search/metadata` | searchAssets | `asset.read` | body in section 3; page with `cursor` until `assets.nextCursor` is null |
| Memories | `GET /memories` | searchMemories | `memory.read` | `for=<yyyy-MM-dd>`, `type=on_this_day`; use `assets[]` of each memory, keep `type == IMAGE` |
| Photo detail | `GET /assets/{id}` | getAssetInfo | `asset.read` | `exifInfo` (`dateTimeOriginal`, `city`, `state`, `country`, `description`, `orientation`), `people[].name` |
| Image bytes | `GET /assets/{id}/thumbnail?size=preview` | viewAsset | `asset.view` | `preview` for display, `thumbnail` for pickers (NFR-8: never `original`) |
| Person face | `GET /people/{id}/thumbnail` | getPersonThumbnail | `person.read` | people picker |

Needed key permissions: `user.read`, `album.read`, `person.read`, `asset.read`,
`asset.view`, `memory.read`. All exist in the spec's `Permission` enum. Test connection lists
any that `GET /api-keys/me` does not report (unless it reports `all`).

## 3. Photo search query

Immich 3.4.2 deprecates the flat filter fields of `MetadataSearchDto` in favor of one
`filter` object of type `SearchFilter`. PFrame sends only `filter`, `size`, `cursor`,
`withExif=false`, `withPeople=false`, `orderBy`.

`PoolQuery` (F00) maps to `filter`:

| Setting | `SearchFilter` field | Value |
| --- | --- | --- |
| Photos only (SRC-9) | `type` | `{"eq":"IMAGE"}` |
| Archived off / on (SRC-4) | `visibility` | `{"eq":"timeline"}` / `{"in":["timeline","archive"]}` |
| Excluded albums (SRC-5) | `albumIds` | `{"none":[ids]}` |
| Excluded people (SRC-11) | `personIds` | `{"none":[ids]}` |
| Date range (SRC-6), only when set | `takenAt` | `{"gte":from, "lte":to}` ISO date-times, either end optional |
| Minimum rating (SRC-7), only when set | `rating` | `{"gte":n}` |
| Chosen albums, people, favorites | `or` | one `SearchFilterBranch` per chosen source: `{"albumIds":{"any":[ids]}}`, `{"personIds":{"any":[ids]}}`, `{"isFavorite":{"eq":true}}`. Omit `or` for All photos |

"Favorites only" (SRC-4) with no other source means the single branch
`{"isFavorite":{"eq":true}}`.

**Assumptions to prove first, one live call each, before building on them**, recorded in
`docs/DECISIONS.md`:
1. `or` branches are ORed, then ANDed with top-level fields.
2. `personIds.none` drops an asset when any listed person is tagged.
3. `size` up to 1000 is accepted.
4. `assets.total` counts every match, not just the page (used by the match count).
5. `/server/ping` returns `{"res":"pong"}`.

If 1 or 2 fails, the fallback is: one search per source, merge IDs on the device, and apply
exclusions from separate `any` searches of the excluded albums and people (F03 already
keeps those sets for memories). Write the fallback only if needed.

## 4. Error mapping (CON-6)

One function `mapError(response or exception): Failure`, unit-tested:

| What happened | Failure |
| --- | --- |
| `UnknownHostException`, `ConnectException`, `NoRouteToHostException` | `Unreachable` |
| `SSLException` and subclasses | `Tls` |
| `SocketTimeoutException`, `InterruptedIOException` | `Timeout` |
| 3xx, or 2xx with `Content-Type` text/html, on any Immich path | `RejectedBeforeImmich(code, "redirected to a login page")` |
| 401 with an Immich error body | `InvalidApiKey` |
| 403 with an Immich error body | `MissingPermission(endpoint)` |
| 401 or 403 without an Immich error body | `RejectedBeforeImmich(code, "a proxy or access gate refused the request")` |
| 404 on `/assets/{id}...` | `NotFound` |
| 5xx | `Server(code)` |
| JSON parse error | `BadResponse` |

An Immich error body is JSON with `message`, `error` and `statusCode` (assumption: the 3.4.2
spec defines no error schema; capture a real 401 from the owner's server as
`src/test/resources/immich-401.json`).

## 5. testConnection steps (CON-5)

1. Normalise URL (F01 `ServerUrl.normalize`).
2. `GET /server/ping` with headers only. Failure here gives `Unreachable`, `Tls`,
   `Timeout` or `RejectedBeforeImmich`.
3. `GET /server/version`. Below 3.4.0 gives `ServerTooOld`.
4. `GET /users/me` with the key. 401 gives `InvalidApiKey`.
5. `GET /api-keys/me` for missing permissions (a warning, not a failure).
6. Return `ServerInfo`.

Each step has its own result line in the UI (F08 shows them as a checklist).

## 6. Repository rules

- Album and people lists are cached in memory for 5 minutes; pickers can force reload.
- `searchPage` returns `SearchPage(items: List<PhotoRef>, nextCursor: String?, total: Int?)`;
  `PhotoRef.width/height` come from the asset's `width`/`height` fields if present in the
  3.4.2 `AssetResponseDto`, else 0 (check the spec file).
- `countMatches` = `searchPage` with `size=1`, returns `total`.
- `detail(id)` results are kept in an LRU of 30.
- URL builders (`previewUrl`, etc.) return absolute URLs on the configured host so Coil's
  requests go through `immichHttp` and get the auth headers.
- Retries: none inside the repository; callers (F03, F05) own backoff.

## 7. Tests

- MockWebServer: each endpoint's request path, query and body match the contract; the
  `x-api-key` and custom headers are present.
- A request to a different host through `immichHttp` carries no secrets.
- `publicHttp` never carries them.
- `immichHttp`, `publicHttp` and the test client share the same `Dispatcher` and
  `ConnectionPool` instance as `baseHttp` (identity check).
- Every row of the error table.
- `testConnection` step order and stop-on-first-failure.
- `PoolQuery` to JSON: all photos; albums + people + favorites; excludes; date `LastDays(30)`;
  rating 3; archived on. Compare against golden JSON files.
- Contract test: every `@SerialName` in `immich` DTOs exists in the OpenAPI file's schema.

## 8. On-device check (owner's server)

- Test connection with the owner's headers passes and shows user and version.
- Remove one required header: result is "rejected before reaching Immich".
- Wrong key: "invalid API key".
