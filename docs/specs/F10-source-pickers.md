# F10 · Photo source pickers

**Wave 2. Depends on F02 (albums, people, count, thumbnail URLs) and F04 (ImageLoader for
covers and faces). Owns `pickers`.**

Interactive pickers filled live from the Immich server, shared by setup (F08) and settings
(F09), for both include and exclude.

Requirements covered: SRC-2, SRC-3, SRC-4 (toggles), SRC-5, SRC-11, SRC-12, SRC-13 (setting).

## 1. Pieces

| Composable | Where used | Content |
| --- | --- | --- |
| `SourcesPanel(container, navigator, photos, onChange)` (stateful) | F08 step 5, F09 Photos group | runs the match count, opens the pickers with the current draft, and collects `Navigator.photosResults`, handing each picker result to `onChange` |
| `SourcesPanel(photos, onChange, onOpenPicker, matchCount, onRetryCount)` (stateless) | inside the stateful one, previews, tests | All photos switch; rows "Albums (3)", "People (2)"; Favorites switch; archived switch; Memories (Off, Mix in, Memories first, SRC-13); "Skip photos of people hidden in Immich" switch (`photos.skipHiddenPeople`); "Excluded albums (1)", "Excluded people (0)"; live match line |
| `AlbumPicker` | route `settings/albums?mode=` | full screen |
| `PeoplePicker` | route `settings/people?mode=` | full screen |

**F08 and F09 never collect `photosResults` themselves**: each result is delivered once.
`MemoriesSetting`, `MatchCountLine`, `SourceSwitchRow`, `SourceLinkRow`, `SegmentedChoice`
and `failureText` are public for F08 and F09 to reuse.

When "All photos" is on, the album, people and Favorites rows are shown but disabled with
the text "Turn off All photos to choose". "Favorites" is an ORed source
(`PoolQuery.favorites`), disabled like albums and people. Excludes, archived and skip
hidden people stay active in both cases.

`SegmentedChoice` (used for Memories, and by F09): equal-width segments filling the row,
labels on one line. M3's `SingleChoiceSegmentedButtonRow` is `width(IntrinsicSize.Min)`,
which sizes each segment to its longest word, so it is not used as is. When the segments
cannot hold the widest label (label + 60 dp for padding, check icon and border),
`SegmentedChoice` shows a full-width dropdown with the selected label instead.
`MemoriesSetting` puts its choice under its title.

## 2. Album picker

- Loads `immich.albums()` (owned and shared, merged by id). Sorted by name.
- Each row (72 dp): cover thumbnail 56 dp (`thumbnailUrl(albumThumbnailAssetId)`, grey box
  if none), album name, "1 234 photos", a "Shared" tag if shared, a check mark if selected.
  Titles keep one line with an ellipsis.
- Search box at the top filters by name, case and accent insensitive, as you type.
- Selected albums show as removable chips in a horizontal row under the search box; tapping
  a chip's close icon unselects it.
- Done returns the draft with `Navigator.backWithPhotos`; Back cancels (with no prompt).
- Selected ids the server no longer lists stay selected and show as a chip "Not on the
  server", so the owner can remove them; nothing is dropped silently.

**Include/exclude conflicts** follow the effective sources:
- Include mode always disables excluded items ("Already excluded").
- Exclude mode disables included items ("Already included") only while All photos is off.
  With All photos on, `PoolQuery.from` ignores the include lists, so stale ids there must not
  stop the owner from excluding that album or person.
- A selected item with a conflict can still be unselected.

## 3. People picker

- Loads `immich.people()` (named, not hidden). Sorted by name.
- Grid of faces: round face 96 dp (`personFaceUrl(id)`), name under it, a check badge if
  selected. `GridCells.Adaptive(200.dp)` (5 columns on the frame); 112 dp cells on Compact
  windows (3 columns on a 411 dp phone).
- Same search, chips, Done, Back and include/exclude rules as albums.

## 4. Live match count (SRC-12)

- Under the panel: "About 12 345 photos match" from `immich.countMatches(PoolQuery.from(draft))`
  (F02: `/search/statistics`, slow paging fallback without `asset.statistics`). Counts use a
  no-break space between groups of three ("12 345"), not the locale's separator.
- Recomputed 500 ms after the last change (debounce), with the previous count greyed while
  loading. A change that gives the same `PoolQuery` (memories, order, refresh hours, skip
  hidden people) does not count again; a newer change cancels a running count
  (`collectLatest`). Memories are not counted (they change daily); a note says "plus today's
  memories" for Mix in, or "today's memories first" for Memories first.
- 0 matches: the line turns amber: "No photos match. The frame will show nothing."
- If `countMatches` fails: "Couldn't count photos" with a retry icon; the last good number
  is not shown with it. Never blocks saving.

## 5. Loading and errors

- First load shows 8 skeleton rows. Errors show F08's error text (`pickers.failureText`
  returns `SetupRules.failureText`) and a Retry button, which reloads with
  `forceReload = true`.
- Lists over 1 000 items stay smooth: `LazyColumn` / `LazyVerticalGrid` with stable keys.
- Thumbnails at 160 px through the shared `ImageLoader` (disk cached).
- Icons are vector drawables `pickers_*` with Material icon paths (no icon library).

## 6. Tests

- Filter function: case and accent insensitive ("Zoë" matches "zoe"), keeps order.
- Include/exclude conflict rules, including exclude mode with All photos on; toggling never
  selects a conflict but always unselects.
- Count debounce with a test dispatcher: 5 fast changes give 1 call; a change that keeps the
  query does not count again; a newer change cancels a running count; failure shows retry.
- Counts grouped with no-break spaces.
- Compose test: select two albums, chips appear, remove one by its chip, Done returns one id.
- Missing ids stay as "Not on the server" chips; load failure then retry.
- `PickersPhoneTest`: the people grid has 3 columns, the album picker and the Memories choice
  fit on a phone.
