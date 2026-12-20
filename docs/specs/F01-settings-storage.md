# F01 · Settings and secret storage

**Wave 1. Depends on F00. Owns `core.store` and `StoreModule`.**

Stores the `Settings` object from F00, keeps the API key and header values encrypted, and
exports and imports settings to a file.

Requirements covered: CON-7, CON-8, NFR-9, NFR-13.

## 1. What it provides

- `SettingsRepository` implementation `DataStoreSettingsRepository`.
- `SecretStore`: encrypt and decrypt small strings with an Android Keystore key.
- `SettingsExporter`: settings to and from JSON (file or stream).
- `ServerUrl` and `HeaderNames`: the single URL and header-name rules (section 4), public so
  setup and settings validate before calling `update`.
- `SettingsFiles.defaultFile()` and `SettingsDocuments` / `AndroidSettingsDocuments` for
  export and import (section 5).

## 2. Storage layout

| Data | Where | Format |
| --- | --- | --- |
| Non-secret settings | DataStore Preferences file `settings` | one key per leaf field, named `group.field` (for example `slideshow.intervalSec`) |
| Header names | same DataStore | `server.headerNames` as a JSON array of strings, in order |
| API key and header values | same DataStore, key `server.secrets` | Base64 of `iv (12 bytes) + AES-GCM ciphertext` of a JSON object `{"apiKey": "...", "headerValues": ["..."]}` |
| Schema version | same DataStore, key `schemaVersion` | Int, starts at 1 |

Rules:
- Sets are stored as `stringSetPreferencesKey`. Enums by `name`. `LocalTime` as `HH:mm`.
  `LocalDate` as ISO.
- Sealed and structured values are JSON strings under one key each: `Place`,
  `photos.dateFilter`, `display.brightness` and `schedule.days`. `schedule.days` is stored
  as `{"MONDAY": {"start": "07:00", "end": "22:00"}, "SUNDAY": null, ...}`; a day missing
  from the map keeps the default window.
- Nullable settings (`photos.minRating`, `weather.place`, `system.previousHome`) have no key
  when null.
- A missing key means the F00 default. Unknown enum names fall back to the default and log
  a warning. Numbers are clamped to the F00 ranges when read; `LastDays(n)` to n ≥ 1.
- `schemaVersion` lets a later version migrate keys. Version 1 needs no migration.

## 3. SecretStore

- Key: AES-256, alias `pframe_secrets_v1`, in `AndroidKeyStore`, purposes encrypt and
  decrypt, block mode GCM, no padding, `setRandomizedEncryptionRequired(true)`, no user
  authentication.
- `encrypt(plain: ByteArray): ByteArray` returns `iv + ciphertext` (GCM tag 128 bits).
  `decrypt(blob): Outcome<ByteArray>`.
- If the key is missing or decrypt fails (for example after a factory reset of the
  keystore), return `Err`; the repository then exposes empty secrets and sets
  `server.isConfigured = false`, so the app goes to setup. Log one warning, never the blob.
  The next `update` that changes or clears secrets replaces the blob.
- Do not use `androidx.security:security-crypto` (deprecated, and not on the allowed list).

## 4. Repository behavior

- `settings: StateFlow<Settings>` is started in the app scope with `SharingStarted.Eagerly`.
  `firstLoaded()` returns the first value read from disk; `MainActivity` waits for it
  before picking its start route and shows a black screen until then (no splash library).
- `update { }` runs the transform inside one DataStore `edit`, on the settings as they are
  on disk, so updates made one after another build on each other. It writes only changed
  keys, re-encrypts secrets only if the key or a header value changed, and sets `settings`
  before it returns. Writes are serialized with a `Mutex`.
- `update` never throws: a failure, such as a key store error, is logged and nothing is
  written.
- After every emission, push the current API key and header values to the logger's
  `Redactor` (F00).
- **`update` is lenient, import is strict.** If `update` gets a server URL that does not
  normalise or a header name that is not allowed, it keeps the previous URL or header list
  and logs a warning. Setup and settings validate first with `ServerUrl` and `HeaderNames`.
  Import fails with `Failure.BadResponse(detail)` on a bad URL or header name. Numbers are
  clamped in both cases.
- Rules:
  - Header name (`HeaderNames`): RFC 7230 token, `^[!#$%&'*+.^_`|~0-9A-Za-z-]+$`; reject
    `x-api-key` and `host` (case-insensitive) since the app sets them. Duplicate names are
    allowed.
  - Server URL (`ServerUrl`): `ServerUrl.canonical` is the only shape rule: trim, add
    `https://` if no scheme, lower-case scheme and host, drop the default port, query,
    fragment, trailing `/` and a trailing `/api`; must parse with `HttpUrl`.
    `ServerUrl.normalize(text): Outcome<HttpUrl>` adds the HTTPS-only check (NFR-9), and
    `normalizeToString` gives the stored text. F02's `core.net.ServerUrls.normalize`
    delegates to `canonical`.

## 5. Export and import (CON-8)

- Content: `{"schemaVersion", "appVersion", "exportedAt", "includesSecrets", "settings": {...}}`,
  pretty-printed. `exportedAt` uses `Instant.now()` (`StoreModule` has no clock parameter;
  tests inject the time through the constructor).
- **Secrets**: the export has a switch "Include API key and header values", off by default.
  When on, they are written in plain text and the UI warns that anyone with the file can use
  the key. When off, the API key and header values are empty strings and the header names
  are kept. Import restores the secrets only when the file says `includesSecrets: true`.
  (Confirmed by the owner, 2026-12-19.)
- `importFrom` reads and validates only (strict rules, section 4) and returns the
  `Settings`; the caller shows a summary (server URL, number of headers, sources) and applies
  it with `update` after the owner confirms. It ignores unknown fields, uses the default for
  an unknown enum name (an old file without `overlays.textColor` imports as `Auto`, without
  `photos.skipHiddenPeople` as `true`), and refuses a file with a newer `schemaVersion`.
  A missing file gives `Failure.NotFound`. After import, `server.isConfigured` is false
  until Test connection passes.

**Android 10 (the frame): a file.**

- `SettingsFiles.defaultFile()` is `/sdcard/PFrame/pframe-settings.json` (legacy external
  storage, `requestLegacyExternalStorage`). This path survives uninstall, unlike the app's
  own folders, which is the point of CON-8. The owner can also
  `adb push pframe-settings.json /sdcard/PFrame/`.
- `exportTo(file)` and `importFrom(file)` check `WRITE_EXTERNAL_STORAGE` and
  `READ_EXTERNAL_STORAGE`. If either is missing they run `RootCommand.GrantStorage`; if one
  is still missing they return `Failure.MissingPermission("storage", WRITE_EXTERNAL_STORAGE)`,
  and the caller shows the runtime permission prompt.

**Android 11+ (phones and tablets): the system file picker.** Apps cannot write
`/sdcard/PFrame` there, and targetSdk 37 has no legacy storage.

- `SettingsDocuments.usePicker` is true from Android 11. Export opens the "create document"
  picker (`application/json`, suggested name `pframe-settings.json`); import opens the "open
  document" picker (JSON, plain text or octet-stream, since pushed files often have no JSON
  type). No storage permission is involved.
- `AndroidSettingsDocuments` opens the content streams on the IO dispatcher and never
  throws. `exportTo(out: OutputStream)` and `importFrom(input: InputStream)` write and parse
  the same JSON with the same validation and secret rules as the file versions; the caller
  opens and closes the stream.

## 6. Tests (JVM)

The repository and codec tests use plain JUnit with real DataStore files in a temp folder
(DataStore needs no Android classes in single-process mode).

- Round trip of a fully non-default `Settings` through DataStore gives an equal object.
- Missing keys give F00 defaults; a bad enum string gives the default.
- `SecretStore`: Robolectric has no AndroidKeyStore, so the cipher is behind a
  `CipherProvider` interface and the repository is tested with a plain AES key; the real
  keystore class is checked on the frame.
- Header name validation table: valid, empty, space, colon, `x-api-key`.
- URL normalisation table: `photos.example.com`, `https://photos.example.com/`,
  `https://photos.example.com/api`, `http://x` (refused), `https://x:2283/sub/`, a query
  and fragment (dropped). `ValidationTest.f01AndF02ShareOneUrlRule`.
- `update` with a bad URL or header name keeps the old value; import of the same refuses.
- Export with secrets off contains no API key text (search the file for it); import of
  that file leaves secrets empty and `isConfigured` false.
- Stream export and import give the same JSON as the file versions.
- Redactor gets the new key after `update`.

## 7. On-device checks (needs frame)

- The real Keystore key works.
- Save settings, `adb install -r` a new build: settings and secrets still there (NFR-13).
- Export, uninstall, install, import: everything back; with secrets off, setup asks only
  for the key and header values.
- `adb shell su -c cat /data/data/dev.maharshpatel.pframe/files/datastore/settings.preferences_pb | strings`
  shows no API key text.
- A root `GrantStorage` grant takes effect without restarting the app.
