# F08 · First-run setup

**Wave 3. Depends on F01, F02, F07 (location composable), F10 (pickers). Can start on fakes
after F00. Owns `setup`.**

A step-by-step flow on the touch screen that ends with a working slideshow.

Requirements covered: the "First run setup" journey, CON-2 (editing), CON-5, CON-6 (showing
errors), SRC-12 (via F10), WTH-2 (via F07).

## 1. Steps

A nested nav graph `setup/*`, one screen per step, with Back and Next buttons at the
bottom right (56 dp tall), and a step indicator at the top ("Step 2 of 6").

| # | Route | Content | Next is enabled when |
| --- | --- | --- | --- |
| 1 | `setup/welcome` | what is needed: server URL, API key with the 6 read permissions (listed), any extra headers. "Import settings" button (F01) | always |
| 2 | `setup/server` | server URL field (`KeyboardType.Uri`), live normalised preview ("Will connect to https://photos.example.com/api") | URL normalises without error |
| 3 | `setup/headers` | header list editor (section 2); "Skip" if none | every row has a valid name |
| 4 | `setup/key` | API key field, masked, with show toggle; "Test connection" button and its result checklist (section 3) | Test connection passed |
| 5 | `setup/photos` | F10 `SourcesPanel` (All photos switch, albums, people, favorites, memories, archived, excludes, live match count). Date and rating are left to settings | always (All photos is valid) |
| 6 | `setup/location` | F07 location composable; "Skip, no weather" allowed | always |
| — | finish | save, set `isConfigured = true`, start pool build, navigate to `slideshow` and clear the back stack | |

## 2. Header editor (CON-2)

- List of rows: name field, value field (masked, show toggle), delete icon.
- "Add header" adds an empty row and focuses the name.
- Name validated live with F01's rule; error text under the field.
- Values may be empty while editing; Next is blocked if a row has a name and an empty value
  (show "Value needed").
- No presets and no hints about Cloudflare or any specific proxy.

## 3. Test connection (CON-5, CON-6)

Calls `ImmichRepository.testConnection(url, headers, key)` with the **unsaved** values and
shows each step of F02 section 5 as a line with a spinner, tick or cross:

1. Reach server
2. Server version (shows "Immich 3.4.2")
3. API key (shows "Signed in as <name>")
4. Permissions (warning list if any missing; does not block)

Error texts, one per `Failure`:

| Failure | Text |
| --- | --- |
| `Unreachable` | Can't reach the server. Check the URL and that the frame is online. |
| `Tls` | Secure connection failed (TLS). Check the server's certificate. |
| `Timeout` | The server took too long to answer. |
| `RejectedBeforeImmich` | Rejected before reaching Immich. A proxy or access gate refused the request; check the custom headers. |
| `InvalidApiKey` | Immich rejected the API key. |
| `MissingPermission` | The API key lacks a needed permission: <name>. |
| `ServerTooOld` | Immich <found> is too old. PFrame needs 3.4.0 or newer. |
| other | Unexpected answer from the server (<detail>). |

## 4. Saving rules

- Drafts live in the `SetupViewModel` (saved with `SavedStateHandle` so rotation or process
  death does not lose them), and URL plus header names are also written to DataStore as a
  draft after each step, so setup can be left and resumed. The API key and header values
  are written only through `SecretStore` and only when Test connection passes.
- Nothing becomes the active configuration until Test connection passes (journey rule).
- If setup is re-entered with `isConfigured = true` (from settings "Run setup again"), fields
  are pre-filled.

## 5. Keyboard and touch

- On-screen keyboard only: each field uses `ImeAction.Next` or `Done`; Done on the last field
  triggers the main action.
- Content scrolls so the focused field is above the keyboard (`imePadding()`).
- Tap targets at least 48 dp.

## 6. Tests

- ViewModel: Next enabled rules per step; Test connection success saves secrets and
  `isConfigured`; failure saves nothing; error text for each `Failure`.
- Resume: leaving at step 3 and reopening lands on step 3 with URL and header names filled.
- Compose test: header add, edit, delete; invalid name shows error.
