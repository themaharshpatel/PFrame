# F03 · Photo pool

**Wave 2. Depends on F01, F02 (interfaces only, so it can start once F00 is merged and use
fakes). Owns `photos`, `PhotosModule`.**

Builds and stores the list of photos to show, decides the order, remembers what was shown,
and answers "what is next" and "what was before".

Requirements covered: SRC-1 to SRC-11 (selection logic), SRC-8, SRC-10, SRC-13, SLD-9, OFF-2 (with F04).

## 1. Room database `PFrameDb`

| Table | Columns | Purpose |
| --- | --- | --- |
| `pool_asset` | `id` TEXT PK, `width` INT, `height` INT, `taken_at` TEXT null, `generation` INT, `sort_key` INT, `is_memory` INT, `memory_date` TEXT null | current pool |
| `shown` | `asset_id` TEXT PK, `cycle` INT, `shown_at` INT | which photos were shown in the current cycle |
| `excluded_asset` | `id` TEXT PK | assets in excluded albums or of excluded people (used to filter memories) |
| `pool_meta` | single row: `generation`, `built_at`, `query_hash`, `cycle`, `memories_date` | state |

Indexes: `pool_asset(generation, sort_key)`, `pool_asset(is_memory, memory_date)`.
Database version 1, `exportSchema = true` to `app/schemas`. No destructive migration in release.

## 2. Building the pool

`rebuild(reason)` runs on `Dispatchers.IO`, one at a time (a `Mutex`; a second call while
building is dropped and logged).

1. Compute `PoolQuery.from(settings.photos)` and its `query_hash` (stable JSON hash).
2. Page `searchPage` with `size=1000` until `nextCursor` is null. Insert into `pool_asset`
   with `generation = old + 1` in batches of 1000 inside one transaction per page.
   Progress = loaded / `total`.
3. Shuffle (SLD-9): assign `sort_key` from a seeded `Random` (seed = `built_at`), so the
   order is stable across restarts. For `NewestFirst` order (P2), `sort_key` = negative
   epoch of `taken_at`.
4. If `memories` is not `Off`, run `refreshMemories()` (section 3) after the commit in step 5.
5. Commit: in one transaction, delete rows of older generations, set `pool_meta.generation`.
   If any page fails, delete the new generation's rows and keep the old pool; state becomes
   `Failed(failure, oldCount)`.
6. Exclusion set: only when `memories` is not `Off` and there are exclusions, run `searchPage` with
   `{"albumIds":{"any":excluded}}` and `{"personIds":{"any":excluded}}` (IDs only) and
   replace `excluded_asset`.

Triggers:
- First run after setup, and on app start if the pool is empty.
- When `query_hash` changes (settings collector, debounced 2 s after leaving settings).
- Every `refreshHours` (default 12) by a `PeriodicWorkRequest` `PoolRefreshWorker` with a
  network constraint (SRC-10). Unique work name `pool-refresh`, `KEEP`.
- Never while the slideshow would go blank: the old pool serves until the new one commits.

A pool of 100 000 photos is about 100 pages and about 10 MB in Room (assumption: estimate).
The build must not block the slideshow; it must work with the screen showing photos.

## 3. Memories (SRC-13, "On this day")

Setting `photos.memories`: `Off`, `MixIn` (default) or `First`.

`refreshMemories()`:
- Runs at app start (which covers boot), at local midnight, and after each pool rebuild.
  Midnight: a coroutine in the app scope waits until the next local midnight from `AppClock`,
  and an exact `AlarmManager` alarm at 00:00:30 covers the case where the CPU was asleep;
  whichever fires first runs it, the other sees `memories_date == today` and does nothing.
- Calls `memoriesFor(today)`. Keeps only `IMAGE` assets that are not in `excluded_asset`
  (excluded albums and excluded people still apply). Deletes memory rows whose date is not
  today, then inserts the new ones as `is_memory = 1`, `memory_date = today`. Sets
  `pool_meta.memories_date = today`.
- If the call fails, keep no memories for today (yesterday's are already deleted) and retry
  with backoff 1, 5, 15, then 60 minutes until it succeeds or the day ends.
- If `excluded_asset` could not be built, F05 checks excluded people at display time with
  `detail(id).people` (fallback, logged); excluded albums cannot be checked that way, so the
  memory is skipped only if the exclusion search succeeds later.
- A photo that is both in the normal pool and a memory appears once: memory rows use their
  own primary key form `mem:<id>` in `pool_asset`, and the normal row with the same id is
  skipped today while the memory row exists. `PhotoRef.id` is always the real Immich asset id (the `mem:`
  prefix never leaves this package).

How memories are chosen:
- `MixIn`: memory rows get random `sort_key`s spread through what is left of the current
  cycle, so they show among the normal photos once each.
- `First`: `next()` returns only today's memory rows while there are any, in random order;
  after all were shown it starts over with them (a new memory round, tracked in memory, not
  in `shown`). On a day with no memories (or after the memories call failed), `next()` uses
  the normal pool. At midnight, the switch to the new day's memories (or back to the pool)
  happens at the next `next()`.
- `Off`: no memory rows exist; `refreshMemories()` deletes any.
- Back stack and split view work the same for memory photos.

## 4. Choosing photos (SRC-8)

- A **cycle** is one pass through the pool. `next()` returns the row with the lowest
  `sort_key` whose id is not in `shown` for the current `cycle`.
- When every row is shown, `cycle++`, clear `shown`, reshuffle `sort_key`s with a new seed,
  and avoid starting the new cycle with any of the last 10 shown photos.
- `markShown(id)` is called by F05 once a photo is actually on screen.
- `drop(id)` (on a 404) deletes the row and its `shown` entry.
- `peekNext(n)` returns the next `n` without marking them; F05 uses it for prefetch and to
  find a second portrait for split view.
- Back stack: an in-memory list of the last 50 shown ids. `previous()` walks it backwards;
  a `next()` after going back walks forward again before taking new photos.
- Split view needs two portraits in a row. `peekNext(10)` gives F05 candidates; if the next
  is portrait and another portrait is among the next 10, F05 takes both and calls
  `markShown` for both. The pool does not know about orientation beyond `width/height`.

## 5. Offline mode (OFF-2, with F04)

- `offlineMode` is true when the last Immich call failed with `Unreachable`, `Timeout` or
  `Server`, and false after the next success (any F02 call). F05 shows the offline mark.
- In offline mode `next()` only returns photos for which `ImageService.isCached(id)` is true,
  checked in batches of 20 in `sort_key` order. If none is cached, return null and F05
  keeps the current photo.
- Backoff for leaving offline mode is in F05 (it owns the loop); the pool only reports.

## 6. PoolState for the UI

`Empty` (no photos match; F05 shows "No photos match your settings" with the swipe hint),
`Building(progress)` (F05 shows a small progress line only if nothing is cached yet),
`Ready(count, builtAt)`, `Failed(failure, oldCount)`.

## 7. Tests

- Room in-memory DB (Robolectric). Fake `ImmichRepository` returning 2 500 assets over
  3 pages.
- Rebuild success replaces the generation; rebuild failure on page 2 keeps the old pool.
- `next()` returns each id once per cycle, then starts a new cycle; first 10 of the new
  cycle exclude the last 10 shown.
- `previous()` then `next()` returns the same sequence.
- Memories added only for today, excluded ids skipped, videos skipped.
- `MixIn`: memories appear once among normal photos. `First`: only memories until none left,
  then they repeat; a day with none falls back to the pool. `Off` deletes memory rows.
- Midnight: with a fixed `AppClock`, crossing 00:00 replaces yesterday's memories once.
- A photo that is both normal and a memory shows once that day.
- `query_hash` change triggers one rebuild after debounce; no change, no rebuild.
- Offline: only cached ids returned; empty cache returns null.
- Worker enqueued with `KEEP` and a network constraint.
