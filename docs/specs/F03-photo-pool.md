# F03 · Photo pool

**Wave 2. Depends on F01, F02 (interfaces only, so it can start once F00 is merged and use
fakes). Owns `photos`, `PhotosModule`.**

Builds and stores the list of photos to show, decides the order, remembers what was shown,
and answers "what is next" and "what was before".

Requirements covered: SRC-1 to SRC-11 (selection logic), SRC-8, SRC-10, SRC-13, SLD-9, OFF-2 (with F04).

## 1. Room database `PFrameDb`

| Table | Columns | Purpose |
| --- | --- | --- |
| `pool_asset` | `id` TEXT, `generation` INT, `width` INT, `height` INT, `taken_at` TEXT null, `sort_key` INT, `is_memory` INT, `memory_date` TEXT null; primary key (`id`, `generation`) | current pool |
| `shown` | `asset_id` TEXT PK, `cycle` INT, `shown_at` INT | which photos were shown in the current cycle |
| `excluded_asset` | `id` TEXT PK | assets in excluded albums or of excluded people (used to filter memories) |
| `pool_meta` | single row, primary key `key` (always 0): `generation`, `built_at` (epoch millis), `query_hash` (SHA-256 hex), `cycle`, `memories_date` | state |

The primary key includes `generation` so a new generation can be inserted next to the old
one and dropped again if the build fails. Memory rows (`mem:<id>`) have `generation = 0`;
the generation commit does not touch them, only `refreshMemories()` replaces them.

Indexes: `pool_asset(generation, sort_key)`, `pool_asset(is_memory, memory_date)`.
Database version 1, `exportSchema = true` to `app/schemas`. No destructive migration in release.

Size: 100 000 photos are 100 pages and **16 MB** for one generation in Room (measured on the
JVM with UUID ids; the three indexes make it larger than the rows alone). A rebuild keeps
the old generation until commit, so the peak is about 32 MB. Inserting took about 5 s on a
desktop JVM; the on-device build time is **needs frame**.

## 2. Building the pool

`rebuild(reason)` runs on `Dispatchers.IO`, one at a time (a `Mutex`; a second call while
building is dropped and logged, except from the settings collector, below).

1. Compute `PoolQuery.from(settings.photos)` and its `query_hash`: the SHA-256 of the
   query's JSON plus `photos.order`, so switching Shuffle/NewestFirst rebuilds with new
   `sort_key`s.
2. Page `searchPage` with `pageSize = 1000` until `nextCursor` is null. Insert into
   `pool_asset` with `generation = old + 1`, one transaction per page.
   Progress: `SearchPage.total` is always null (F02), so `countMatches` runs in parallel
   with the paging and is used when it arrives; until then the old pool size is the
   estimate (0 progress on a first build). The count is cancelled when the paging ends, so a
   key without `asset.statistics` (slow fallback) never delays the build.
3. Order (SLD-9): `Shuffle` assigns `sort_key` from a seeded `Random` (seed = `built_at`), so
   the order is stable across restarts. `NewestFirst` (P2): `sort_key` = negative epoch of
   `taken_at`.
4. Commit: in one transaction, delete rows of older generations, set `pool_meta.generation`.
   If any page fails, delete the new generation's rows and keep the old pool; state becomes
   `Failed(failure, oldCount)`.
5. Exclusion set: after the commit, when `memories` is not `Off`, search
   `PoolQuery(allPhotos = false, albumIds = excludedAlbums)` and
   `PoolQuery(allPhotos = false, personIds = excludedPeople)`, both with
   `includeArchived = true`, and replace `excluded_asset`. On failure the old set is kept.
   On success, memory rows of excluded assets are deleted at once.
6. If `memories` is not `Off`, run `refreshMemories()` (section 3).

Only `IMAGE` assets reach the pool: F02's search filters by type and `memoriesFor` returns
images only (`PhotoRef` has no type).

Triggers:
- **Settings collector**: `(isConfigured, query_hash)`, `distinctUntilChanged`, debounced
  2 s. It rebuilds when configured and either the hash differs from `pool_meta.query_hash`
  or the pool is empty. This covers the first run after setup, app start with an empty pool,
  and settings changes (2 s after the last change; the pool cannot see navigation). Its
  rebuild waits for a running build instead of being dropped, so a change during a periodic
  build is not lost.
- Memories mode and refresh hours are not in the hash: a memories mode change reloads
  memories (and the exclusion set); a refresh-hours change re-enqueues the worker.
- Every `refreshHours` (default 12) by a `PeriodicWorkRequest` `PoolRefreshWorker` with a
  network constraint (SRC-10), unique work name `pool-refresh`. App start enqueues with
  `KEEP`; a refresh-hours change with `UPDATE`. The worker's first run is one interval after
  enqueueing; it returns `retry` when the build failed.
- Never while the slideshow would go blank: the old pool serves until the new one commits.
  The build must not block the slideshow.

## 3. Memories (SRC-13, "On this day")

Setting `photos.memories`: `Off`, `MixIn` (default) or `First`.

`refreshMemories()`:
- Runs at app start (which covers boot), at local midnight, and after each pool rebuild.
- Midnight: a collector of `AppClock.ticks` reacts to a date change, and an `RTC_WAKEUP`
  `AlarmManager` alarm at 00:00:30 (through F11's `AlarmSetter`: exact when allowed,
  inexact otherwise) covers the case where the CPU was asleep. The alarm goes to
  `MidnightReceiver` and is re-armed at start, at each date change and when it fires. Either
  one refreshes only when `memories_date != today` and no retry for today is running.
- Calls `memoriesFor(today)`. Keeps only assets not in `excluded_asset` (excluded albums
  and excluded people still apply). Deletes memory rows whose date is not today, then
  inserts the new ones as `is_memory = 1`, `memory_date = today`. Sets
  `pool_meta.memories_date = today` only after a successful load.
- If the call fails, keep no memories for today (yesterday's are already deleted) and retry
  with backoff 1, 5, 15, then every 60 minutes until it succeeds or the date changes. This
  backoff is the only retry path.
- Memory rows of a date other than today are ignored by every query even before they are
  deleted, so the switch at midnight happens at the next `next()`.
- A photo that is both in the normal pool and a memory appears once: memory rows use their
  own id form `mem:<id>` in `pool_asset`, and the normal row with the same id is skipped
  today while the memory row exists. `PhotoRef.id` is always the real Immich asset id (the
  `mem:` prefix never leaves this package).

How memories are chosen:
- `MixIn`: memory rows get random `sort_key`s between the lowest and highest unshown normal
  key, so they show among the normal photos once each.
- `First`: `next()` returns only today's memory rows while there are any; each round is a
  new random order of today's memories, and after all were shown it starts a new round
  (tracked in memory, not in `shown`). On a day with no memories (or after the memories call
  failed), `next()` uses the normal pool.
- `Off`: no memory rows exist; `refreshMemories()` deletes any.
- Back stack and split view work the same for memory photos.

## 4. Choosing photos (SRC-8)

- A **cycle** is one pass through the pool. `next()` returns the row with the lowest
  `sort_key` whose id is not in `shown` for the current `cycle`.
- When every row is shown, `cycle++` and clear `shown`. `Shuffle` reshuffles normal rows
  with a new seed (clock millis), then moves any of the last 10 shown photos found among the
  first 10 of the new cycle to the end. `NewestFirst` keeps its order.
- `markShown(id)` is called by F05 once a photo is actually on screen. It records both `id`
  and `mem:<id>` in `shown` when both rows exist, so neither row shows it again this cycle.
- `drop(id)` (404, broken file, hidden person) deletes the row and its `shown` entry and
  removes the id from the back stack. The next rebuild brings it back.
- `peekNext(n)` returns the next `n` without marking them; F05 uses it for prefetch and to
  find a second portrait for split view.
- `nextCached()`: like `next()`, but only a photo already in the image cache: the first
  cached one among the next unshown photos in pool order (at most 200 checked). It does not
  mark the photo. F05 uses it for the very first frame after start (NFR-5).
- Back stack: an in-memory list of the last 50 shown ids. `previous()` walks it backwards.
  `next()` after `previous()` returns the next back-stack entry, and `markShown` of it only
  moves the cursor; `markShown` of any other id drops the forward part.
- Split view needs two portraits in a row. `peekNext(10)` gives F05 candidates; F05 takes
  both and calls `markShown` for both. The pool knows nothing about orientation beyond
  `width/height`.

## 5. Offline mode (OFF-2, with F04)

- `offlineMode` follows `ImmichRepository.lastCallFailure`: true when the last Immich call
  failed with a connectivity problem (`Unreachable`, `Timeout` or `Server`), false after the
  next success of any F02 call. F05 shows the offline mark.
- In offline mode `next()` and `peekNext()` only return photos for which
  `ImageService.isCached(id)` is true, checked in batches of 20 in `sort_key` order (the
  scan is not capped; on a 100 000-photo pool with a small cache it can take a while,
  **needs frame**).
- When no cached photo is left in this cycle, `next()` repeats cached photos already shown
  this cycle, least recently shown first, rather than freezing the frame on one photo. With
  an empty cache it returns null and F05 keeps the current photo.
- Backoff for leaving offline mode is in F05 (it owns the loop); the pool only reports.

## 6. PoolState for the UI

`Empty` (no photos match; F05 shows "No photos match your settings" with the swipe hint),
`Building(progress)` (F05 shows a small progress line only if nothing was shown yet),
`Ready(count, builtAt)`, `Failed(failure, oldCount)`.

## 7. Tests

- Room in-memory DB (Robolectric). Fake `ImmichRepository` returning 2 500 assets over
  3 pages.
- Rebuild success replaces the generation; rebuild failure on page 2 keeps the old pool.
- `next()` returns each id once per cycle, then starts a new cycle; first 10 of the new
  cycle exclude the last 10 shown. `NewestFirst` order.
- `previous()` then `next()` returns the same sequence.
- Memories added only for today, excluded ids skipped. `MemoriesWithImmichTest` checks
  "images only" end to end with the real F02 repository.
- `MixIn`: memories appear once among normal photos. `First`: only memories until none left,
  then they repeat; a day with none falls back to the pool. `Off` deletes memory rows.
- Midnight: with `FakeAppClock`, crossing 00:00 replaces yesterday's memories once.
- A photo that is both normal and a memory shows once that day.
- `query_hash` change triggers one rebuild after debounce; no change, no rebuild.
- Offline: only cached ids returned; repeats cached photos when none is left; empty cache
  returns null. `nextCached` returns the first cached unshown photo.
- Worker enqueued with `KEEP` and a network constraint; `UPDATE` on a refresh-hours change.

## 8. On-device checks (needs frame)

- Build time and memory for the owner's library while photos are showing.
- The midnight alarm fires with the screen off.
- `pool-refresh` is visible in `adb shell dumpsys jobscheduler`.
