# F08 · First-run setup

**Wave 3. Depends on F01, F02, F07 (location composable), F10 (pickers). Can start on fakes
after F00. Owns `setup`.**

A step-by-step flow on the touch screen that ends with a working slideshow.

Requirements covered: the "First run setup" journey, CON-2 (editing), CON-5, CON-6 (showing
errors), SRC-12 (via F10), WTH-2 (via F07).

## 1. Steps

One route, `setup`. The steps are a state machine in `SetupViewModel` (`step: SetupStep`,
whose `route` names the step), not a nested `NavHost`: the flow is strictly linear, Next is
gated by ViewModel state, and resume must land on a stored step. The screen swaps the step
content; system Back goes one step back. Back and Next buttons sit at the bottom right
(56 dp tall), with a step indicator at the top ("Step 2 of 6"). The pickers (F10) still
navigate on the app's `NavController` through `Navigator`; the ViewModel lives on the
`setup` back stack entry, so drafts survive the trip.

| # | Step | Content | Next is enabled when |
| --- | --- | --- | --- |
| 1 | `setup/welcome` | what is needed: server URL, API key with the 6 read permissions (listed) and `asset.statistics` (optional), any extra headers. "Import settings" button (section 4). "Cancel" when a server is already configured | always |
| 2 | `setup/server` | server URL field (`KeyboardType.Uri`), live normalised preview ("Will connect to https://photos.example.com/api") | URL normalises without error |
| 3 | `setup/headers` | header list editor (section 2); Next reads "Skip" while there are no rows | every row has a valid name and a value |
| 4 | `setup/key` | API key field, masked, with show toggle; "Test connection" button and its result checklist (section 3) | Test connection passed |
| 5 | `setup/photos` | F10 stateful `SourcesPanel` (All photos switch, albums, people, favorites, memories, archived, excludes, live match count). Date and rating are left to settings | always (All photos is valid) |
| 6 | `setup/location` | F07 `LocationPicker` (it saves the place itself); "Skip, no weather"; Next reads "Finish" | always |

**Finish** (also "Skip, no weather", which does not clear a place chosen earlier): save the
photo sources, set `isConfigured = true` again, call `PhotoPool.rebuild("setup finished")` in
`appScope`, and open the slideshow (`Navigator.toSlideshow`, back stack cleared). Finish
without a passed test and without a configured server (only possible after an odd resume)
goes to the key step instead. The photo pool is passed to the ViewModel as a provider and
read only at Finish, so opening setup does not create it.

**Cancel** (welcome step, "Run setup again" only): drops the draft and opens the slideshow;
saved settings are unchanged. Setup is opened with a cleared back stack, so without it the
owner would be trapped.

## 2. Header editor (CON-2)

- List of rows: name field, value field (masked, show toggle), delete icon. On Compact
  windows the value field sits under the name, with the delete icon beside the name.
- "Add header" adds an empty row and focuses the name.
- Name validated live with F01's `HeaderNames`: empty → "Name needed", reserved →
  "<name> is set by PFrame", otherwise the allowed characters. Names are trimmed when sent
  and saved. Duplicate names are allowed.
- Values may be empty while editing; Next is blocked if a row has a name and an empty value
  (show "Value needed").
- No presets and no hints about Cloudflare or any specific proxy.
- The editor works on `HeaderRow`s with stable ids, saved in the resume draft. F09 has its
  own editor over `HeaderPair`s with the same rules.

## 3. Test connection (CON-5, CON-6)

Calls `ImmichRepository.testConnection(url, headers, key)` with the **unsaved** values. The
result is one `Outcome`, shown as four lines (`setup.checklist`, also used by F09) with a
spinner, tick, cross or warning:

1. Reach server
2. Server version (shows "Immich 3.4.2")
3. API key (shows "Signed in as <name>")
4. Permissions (warning list if any missing; never blocks, `asset.statistics` included)

While the call runs, "Reach server" spins and the rest wait. On failure the failed line is
chosen by failure type (F02 section 5 order): `ServerTooOld` → Server version;
`InvalidApiKey` and `MissingPermission` → API key; everything else → Reach server. Lines
before it are ticked.

Before calling, inputs are validated with `ServerUrl.normalizeToString` and
`HeaderNames.validate` (F01's `update` is lenient). URL errors: http → "PFrame needs
https…", another scheme → "Use an https:// address.", otherwise "This is not a valid server
address."

Error texts, one per `Failure` (`strings_setup.xml`, `SetupRules.failureText`, which returns
a `UiText` so the mapping is unit-tested without Android). F09 and F10
(`pickers.failureText`) use these same texts.

| Failure | Text |
| --- | --- |
| `Unreachable` | Can't reach the server. Check the URL and that the frame is online. |
| `Tls` | Secure connection failed (TLS). Check the server's certificate. |
| `Timeout` | The server took too long to answer. |
| `RejectedBeforeImmich` | Rejected before reaching Immich. A proxy or access gate refused the request; check the custom headers. |
| `InvalidApiKey` | Immich rejected the API key. |
| `MissingPermission` | The API key lacks a needed permission: <name>. |
| `ServerTooOld` | Immich <found> is too old. PFrame needs <required> or newer. |
| other | Unexpected answer from the server (<detail>): `BadResponse.detail`, `HTTP <code>`, `HTTP 404`, `root`, or the cause's class name. |

## 4. Saving rules

- Nothing becomes the active configuration until Test connection passes (journey rule).
- **A passed test saves at once** with one `SettingsRepository.update`: normalised URL,
  headers, key, `isConfigured = true` (F01 encrypts the secrets). Step 5's live match count
  needs the saved server. Any later edit of URL, headers or key resets the test, and Next on
  step 4 needs a new pass.
- **Resume draft**: F08's own DataStore file `setup_draft.preferences_pb`, key
  `setup.draftJson` (step, URL as typed, header names), written on every change of those,
  not into `Settings` (that would change the active configuration during "Run setup again"
  before Test connection passes). Removed at Finish and at Cancel.
- `SavedStateHandle` holds step, URL, header names and the photo draft, but not the API key
  or header values (CON-7: saved state is a plain Bundle). After process death they come back
  from saved settings if a server was configured; otherwise the owner types them again.
- If setup is re-entered with `isConfigured = true` (from settings "Run setup again"), fields
  are pre-filled.
- **Import settings** (welcome step), through F01: on Android 10 it reads
  `SettingsFiles.defaultFile()`, and if F01 returns `MissingPermission("storage")` it asks
  for the storage permissions once and retries; on Android 11+ it opens the system "open
  document" picker (F01 section 5; the watchdog is told first, since the picker is outside
  PFrame). A confirmation shows the server, the number of headers and whether secrets are in
  the file. On confirm, every group except `server` is saved at once; URL, headers and key go
  into the drafts, so they become active only when Test connection passes.

## 5. Keyboard, touch and layout

- On-screen keyboard only: each field uses `ImeAction.Next` or `Done`; Done on the last field
  triggers the main action.
- The root applies `safeDrawingPadding()` (F00), so the focused field sits above the
  keyboard (the manifest uses `adjustResize`).
- Tap targets at least 48 dp.
- Compact windows: 16 dp side padding; the import button and its hint, and the API key
  field and Test button, stack instead of sitting side by side.

## 6. Tests

- ViewModel: Next enabled rules per step; Test connection success saves secrets and
  `isConfigured`; failure saves nothing; an edit after a pass needs a new test; missing
  permissions warn but do not block; error text for each `Failure`.
- Resume: leaving at step 3 and reopening lands on step 3 with URL and header names filled;
  saved state wins over the disk draft; "Run setup again" pre-fills from settings.
- Finish saves the photos, starts the pool and clears the draft; Finish without a passed
  test goes to the key step.
- Import fills the drafts and saves the other groups only; on Android 11+ it uses the picked
  document; import errors.
- Compose test: header add, edit, delete; invalid name shows error.
- `DataStoreSetupDraftStoreTest` reopens the file only after `cancelAndJoin()` of the first
  store's scope.

## 7. On-device checks (needs frame)

- The focused field sits above the frame's keyboard without double padding.
- The storage permission prompt for Import on the frame's Android Go build.
- A full first run against the owner's server, including a proxy that needs custom headers.
