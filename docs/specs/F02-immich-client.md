# F02 · Immich client and networking

**Wave 1. Depends on F00. Owns `core.net`, `immich`, `NetModule`, `ImmichModule`.**

Everything that talks to the Immich server: HTTP clients, the owner's custom headers, error
mapping, the endpoint contract and `ImmichRepository`.

Requirements covered: CON-1, CON-2 (sending), CON-4, CON-5, CON-6, NFR-8, NFR-9, NFR-10, NFR-11.

## 1. HTTP clients

One base OkHttp client, `baseHttp`, built once in `NetModule`. Every other client is made
from it with `baseHttp.newBuilder()`, so all of them share **one thread pool (`Dispatcher`)
and one `ConnectionPool`**. Nothing in the app calls `OkHttpClient()` or
`OkHttpClient.Builder()` except `NetModule` for `baseHttp`; the unit test
`NoStrayOkHttpClientsTest` scans `src/main/java` to enforce it.

| Client | Built as | Used for | Interceptors | Timeouts |
| --- | --- | --- | --- | --- |
| `baseHttp` | `OkHttpClient.Builder()` | never used directly | `LoggingInterceptor` (path and status only) | connect 10 s, read 15 s |
| `immichHttp` | `baseHttp.newBuilder()` | every Immich call and Coil image loads (F04) | adds `ImmichAuthInterceptor` | read 30 s, call 60 s |
| `publicHttp` | `baseHttp.newBuilder()` | weather and geocoding (F07) | none added | as base |
| test client | `baseHttp.newBuilder()` | `testConnection` only, built per call | adds a one-off auth interceptor with the unsaved url, headers and key | as `immichHttp` |

- Shared `Dispatcher`: `maxRequests = 16`, `maxRequestsPerHost = 6`.
- `ImmichAuthInterceptor` reads the current `Settings.server` from a `StateFlow` on every
  request (no restart after a settings change). It adds `x-api-key` and every custom header
  **only to `https` requests whose host and port equal the configured server's** (CON-4).
  Any other host gets no secrets, even through a redirect. A plain-http request to the
  configured host throws `HttpsRequiredException` (mapped to
  `BadResponse("https required")`), so Coil cannot send secrets in clear text either.
- Secrets never leak across clients: `publicHttp` and the test client are built from
  `baseHttp`, never from `immichHttp`, so they do not carry `ImmichAuthInterceptor`. The
  base client has no auth interceptor. A unit test asserts each client's interceptor list.
- `followRedirects(false)` and `followSslRedirects(false)` on `immichHttp` and the test
  client: a 3xx is a signal for CON-6, not something to follow.
- HTTPS only: the repository refuses an `http://` server with
  `Failure.BadResponse("https required")` before any request.
- `retryOnConnectionFailure(true)` on the base.
- `testConnection` uses the url, headers and key passed in, not the saved ones, so setup
  can test before saving.

## 2. Endpoint contract

PFrame uses 11 read-only endpoints, checked against the
[Immich v3.4.2 OpenAPI spec](https://raw.githubusercontent.com/immich-app/immich/v3.4.2/open-api/immich-openapi-specs.json)
(`info.version` = 3.4.2), copied to `app/src/test/resources/immich-openapi-3.4.2.json`. A
test checks every DTO field name and every path below against it. Where the OpenAPI file
says nothing about behaviour, the server source at the `v3.4.2` tag was read (files named in
section 3). **No endpoint or field outside this table may be used.**

Base path: server URL + `/api`. Auth: header `x-api-key` (security scheme `api_key`).

| Use | Method and path | Operation ID | Key permission | Notes |
| --- | --- | --- | --- | --- |
| Reachability | `GET /server/ping` | pingServer | none | `{"res":"pong"}` |
| Version | `GET /server/version` | getServerVersion | none | `major`, `minor`, `patch`; require ≥ 3.4.0 |
| Who am I | `GET /users/me` | getMyUser | `user.read` | `name`, `email` |
| Key permissions | `GET /api-keys/me` | getMyApiKey | none | `permissions[]`; warn on missing |
| Albums | `GET /albums` | getAllAlbums | `album.read` | `id`, `albumName`, `assetCount`, `albumThumbnailAssetId`, `shared`; call once with no params and once with `isShared=true`, merge by `id` |
| People | `GET /people` | getAllPeople | `person.read` | `page`, `size` (max 1000), `withHidden=false`; `people[]` with `id`, `name`, `isHidden`; page until `hasNextPage` false; drop empty names |
| Photo search | `POST /search/metadata` | searchAssets | `asset.read` | body in section 3; page with `cursor` until `assets.nextCursor` is null |
| Match count | `POST /search/statistics` | searchAssetStatistics | `asset.statistics` | body `StatisticsSearchDto` with only `filter`; answer `{"total": n}` |
| Memories | `GET /memories` | searchMemories | `memory.read` | `for=<yyyy-MM-dd>`, `type=on_this_day`; use `assets[]` of each memory; keep only memories of type `on_this_day` and assets of type `IMAGE`; de-duplicate assets by id |
| Photo detail | `GET /assets/{id}` | getAssetInfo | `asset.read` | `localDateTime`, `exifInfo` (`dateTimeOriginal`, `city`, `state`, `country`, `description`, `orientation`), `people[]` (`name`, `isHidden`) |
| Image bytes | `GET /assets/{id}/thumbnail?size=preview` | viewAsset | `asset.view` | `preview` for display, `thumbnail` for pickers (NFR-8: never `original`) |
| Person face | `GET /people/{id}/thumbnail` | getPersonThumbnail | `person.read` | people picker |

Needed key permissions: `user.read`, `album.read`, `person.read`, `asset.read`,
`asset.view`, `memory.read`, plus `asset.statistics` (optional: without it counting is only
slower, section 6). All exist in the spec's `Permission` enum. Test connection lists any
that `GET /api-keys/me` does not report (unless it reports `all`).

Field mapping:
- `PhotoRef.width/height` from the asset's `width` and `height` (nullable integers); 0 when
  null.
- `takenAt` comes from the asset's `localDateTime`: local wall time written with a `Z`; the
  offset is dropped, not applied. `exifInfo.dateTimeOriginal` is UTC and would show the
  wrong local time, and search runs with `withExif=false`. `detail` falls back to
  `dateTimeOriginal` converted to the device zone.
- `exifInfo.orientation` is a string in 3.4.2; it is parsed to `Int` (1..8, else null).
- `PhotoDetail.hasHiddenPerson` is true when any of `people[]` has `isHidden: true`
  (F05 skips such photos). `PhotoDetail.people` still lists every name.

## 3. Photo search query

Immich 3.4.2 deprecates the flat filter fields of `MetadataSearchDto` in favor of one
`filter` object of type `SearchFilter`. PFrame sends only `filter`, `size`, `cursor`,
`withExif=false`, `withPeople=false` and
`orderBy = {"field":"fileCreatedAt","direction":"desc"}` (the server default, so cursor
pages, which are offset-based in 3.4.2, stay stable).

`PoolQuery` (F00) maps to `filter`:

| Setting | `SearchFilter` field | Value |
| --- | --- | --- |
| Photos only (SRC-9) | `type` | `{"eq":"IMAGE"}` |
| Archived off / on (SRC-4) | `visibility` | `{"eq":"timeline"}` / `{"in":["timeline","archive"]}` |
| Excluded albums (SRC-5) | `albumIds` | `{"none":[ids]}` |
| Excluded people (SRC-11) | `personIds` | `{"none":[ids]}` |
| Date range (SRC-6), only when set | `takenAt` | `{"gte":from, "lte":to}` UTC instants, either end optional |
| Minimum rating (SRC-7), only when set | `rating` | `{"gte":n}` |
| Chosen albums, people, favorites | `or` | one `SearchFilterBranch` per chosen source: `{"albumIds":{"any":[ids]}}`, `{"personIds":{"any":[ids]}}`, `{"isFavorite":{"eq":true}}`. Omit `or` for All photos |

"Favorites only" (SRC-4) with no other source means the single branch
`{"isFavorite":{"eq":true}}`. Date filters: `LastDays(n)` starts at local midnight `n` days
before today; `Between` covers whole local days (end 23:59:59.999). Both are sent as UTC
instants.

Server behaviour this relies on (Immich v3.4.2 source):

| Behaviour | Evidence |
| --- | --- |
| `or` branches are ORed, then ANDed with the top-level fields | `utils/database.ts` `searchAssetBuilder`: top-level predicates plus `eb.or(branches.map(eb.and(...)))`, all in one `eb.and` |
| `personIds.none` drops an asset when any listed person has a visible face on it | `idsPredicates`: `none` → `NOT EXISTS` visible face of any listed person |
| `size` up to 1000 is accepted | `dtos/search.dto.ts` validates `z.int().min(1).max(1000)` (default 250); the OpenAPI file has no maximum |
| `assets.total` is only the page size | deprecated since v3.0.0; `services/search.service.ts` `mapResponse` sets `total: assets.length`. Hence `/search/statistics` for counting |
| `/server/ping` answers `{"res":"pong"}` | `ServerPingResponse` requires `res`; `server.service.ts` returns `{ res: 'pong' }` |
| There is no filter for hidden people | F05 checks `hasHiddenPerson` at display time instead |

## 4. Error mapping (CON-6)

One function `mapError(response or exception): Failure` (`ErrorMapping`), unit-tested:

| What happened | Failure |
| --- | --- |
| `UnknownHostException`, `ConnectException`, `NoRouteToHostException`, other `SocketException` (for example connection reset) | `Unreachable` |
| `SSLException` and subclasses | `Tls` |
| `SocketTimeoutException`, `InterruptedIOException` | `Timeout` |
| 3xx, or 2xx with `Content-Type` text/html, on any Immich path | `RejectedBeforeImmich(code, "redirected to a login page")` |
| 401 with an Immich error body | `InvalidApiKey` |
| 403 with an Immich error body | `MissingPermission(endpoint, permission)`, the permission parsed from the message |
| 401 or 403 without an Immich error body | `RejectedBeforeImmich(code, "a proxy or access gate refused the request")` |
| 404 on `/assets/{id}...` | `NotFound` |
| other 404 and other unlisted 4xx | `BadResponse("HTTP <code>")` |
| 5xx | `Server(code)` |
| JSON parse error | `BadResponse` |
| any other `IOException` | `Unknown` |

An Immich error body is a JSON object with a string `message` (and a JSON or missing
`Content-Type`); bodies with the older `error`/`statusCode` fields also count. Immich 3.4.2
sends `{"message": "..."}` (`middleware/global-exception.filter.ts` deletes `error` and
`statusCode`; validation errors add `errors`). A bad key gives 401 `Invalid API key`; a
missing permission gives 403 `Missing required permission: <perm>`.
`src/test/resources/immich-401.json` is built from that source, not captured from the
owner's server (**needs frame**: capture a real one and replace it if it differs).

## 5. testConnection steps (CON-5)

1. Normalise URL (F01 `ServerUrl.normalize`).
2. `GET /server/ping` with the custom headers but not the key. Failure here gives
   `Unreachable`, `Tls`, `Timeout` or `RejectedBeforeImmich`.
3. `GET /server/version`, also without the key (it needs no permission). Below 3.4.0 gives
   `ServerTooOld`.
4. `GET /users/me` with the key. 401 gives `InvalidApiKey`.
5. `GET /api-keys/me` for missing permissions (a warning, not a failure).
6. Return `ServerInfo`.

`testConnection` returns only the final `Outcome`; F08 turns it into a checklist.

## 6. Repository rules

- `lastCallFailure: StateFlow<Failure?>` is set by every call: the failure of the last call,
  or null after any success. F03's offline mode and F05's recovery read it.
- Album and people lists are cached in memory for 5 minutes; `albums(forceReload = true)`
  and `people(forceReload = true)` bypass it.
- `searchPage(query, cursor, pageSize = 1000)` returns
  `SearchPage(items, nextCursor, total = null)`: the server's `total` is only the page size,
  so it is never reported. F03 pages at 1000; F05's recovery probe uses 1.
- `countMatches` uses `POST /search/statistics`. If the key lacks `asset.statistics` (403
  from Immich), it falls back to paging `/search/metadata` at 1000 and counting (slow on
  big libraries, but correct).
- `detail(id)` results are kept in an LRU of 30.
- URL builders (`previewUrl`, etc.) return absolute URLs on the configured host so Coil's
  requests go through `immichHttp` and get the auth headers.
- Retries: none inside the repository; callers (F03, F05) own backoff.

## 7. Tests

Tests talk HTTPS to MockWebServer at `https://immich.test:<port>`: a test-only self-signed
certificate (`src/test/resources/tls/immich-test.p12`, password `test-only`, names
`immich.test`, `other.test`, `localhost`) and a test DNS that maps `*.test` to loopback. The
keystore is a test fixture, not a secret; the app never loads it.

- Each endpoint's request path, query and body match the contract; the `x-api-key` and
  custom headers are present.
- A request to a different host through `immichHttp` carries no secrets; a plain-http
  request to the configured host is refused.
- `publicHttp` never carries them.
- `immichHttp`, `publicHttp` and the test client share the same `Dispatcher` and
  `ConnectionPool` instance as `baseHttp` (identity check).
- Every row of the error table.
- `testConnection` step order, stop-on-first-failure, ping and version without the key.
- `countMatches` through `/search/statistics`, and the paging fallback on 403.
- `PoolQuery` to JSON: all photos; albums + people + favorites; excludes; date `LastDays(30)`;
  rating 3; archived on. Compare against golden JSON files.
- `detail` maps `localDateTime`, a string `orientation`, and `hasHiddenPerson`.
- Contract test: every `@SerialName` in `immich` DTOs exists in the OpenAPI file's schema.

## 8. On-device checks (owner's server, needs frame)

- Test connection with the owner's headers passes and shows user and version.
- Remove one required header: result is "rejected before reaching Immich".
- Wrong key: "invalid API key".
- `GET /assets/{id}` returns hidden people in `people` with `isHidden: true` (only covered by
  a MockWebServer test so far).
