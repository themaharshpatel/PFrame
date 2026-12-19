# F01 · Settings and secret storage

**Wave 1. Depends on F00. Owns `core.store` and `StoreModule`.**

Stores the `Settings` object from F00, keeps the API key and header values encrypted, and
exports and imports settings to a file.

Requirements covered: CON-7, CON-8, NFR-9, NFR-13.

## 1. What it provides

- `SettingsRepository` implementation `DataStoreSettingsRepository`.
- `SecretStore`: encrypt and decrypt small strings with an Android Keystore key.
- `SettingsExporter`: settings to and from a JSON file.

## 2. Storage layout

| Data | Where | Format |
| --- | --- | --- |
| Non-secret settings | DataStore Preferences file `settings` | one key per leaf field, named `group.field` (for example `slideshow.intervalSec`) |
| Header names | same DataStore | `server.headerNames` as a JSON array of strings, in order |
| API key and header values | same DataStore, key `server.secrets` | Base64 of `iv (12 bytes) + AES-GCM ciphertext` of a JSON object `{"apiKey": "...", "headerValues": ["..."]}` |
| Schema version | same DataStore, key `schemaVersion` | Int, starts at 1 |

Rules:
- Sets are stored as `stringSetPreferencesKey`. Enums by `name`. `LocalTime` as `HH:mm`.
  `LocalDate` as ISO. `Place` and `schedule.days` as JSON strings.
- A missing key means the F00 default. Unknown enum names fall back to the default and log
  a warning.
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
- Do not use `androidx.security:security-crypto` (deprecated, and not on the allowed list).

## 4. Repository behavior

- `settings: StateFlow<Settings>` is started in the app scope with `SharingStarted.Eagerly`.
  The first value is read before `MainActivity` picks its start route; `MainActivity` shows a
  black screen until it arrives (no splash library).
- `update { }` runs the transform, writes only changed keys in one `edit` call, and
  re-encrypts secrets only if the key or a header value changed.
- After every emission, push the current API key and header values to the logger's
  `Redactor` (F00).
- Writes are serialized with a `Mutex`.
- Validation lives here, not in the UI, so setup and settings share it:
  - header name: RFC 7230 token, `^[!#$%&'*+.^_`|~0-9A-Za-z-]+$`; reject `x-api-key`
    and `host` (case-insensitive) since the app sets them.
  - server URL normalisation: trim; add `https://` if no scheme; refuse `http://`
    (NFR-9 says HTTPS only); strip trailing `/` and a trailing `/api`; must parse with
    `HttpUrl`. Exposed as `ServerUrl.normalize(text): Outcome<HttpUrl>`.
  - numeric ranges clamp to the F00 table.

## 5. Export and import (CON-8)

- File: `/sdcard/PFrame/pframe-settings.json` (legacy external storage, targetSdk 29,
  `requestLegacyExternalStorage`). This path survives uninstall, unlike the app's own
  folders, which is the point of CON-8.
- Storage permission: on export or import, if `WRITE_EXTERNAL_STORAGE` is not granted, ask
  `RootShell` (F11) to run `RootCommand.GrantStorage`; if root is missing, show the normal
  runtime permission prompt.
- Content: every setting, plus `exportedAt`, `appVersion`, `schemaVersion`.
- **Secrets**: the export has a switch "Include API key and header values", off by default.
  When on, they are written in plain text and the UI warns that anyone with the file can use
  the key. When off, import restores everything except secrets and setup asks only for them.
  (Confirmed by the owner, 2026-12-19.)
- Import validates every field with the same rules as `update`, shows a summary (server
  URL, number of headers, sources), and applies only after the owner confirms. After import,
  `server.isConfigured` is false until Test connection passes.
- The owner can also push a file with `adb push pframe-settings.json /sdcard/PFrame/`.

## 6. Tests (JVM, Robolectric where Android classes are needed)

- Round trip of a fully non-default `Settings` through DataStore gives an equal object.
- Missing keys give F00 defaults; a bad enum string gives the default.
- `SecretStore`: Robolectric has no AndroidKeyStore, so put the cipher behind a
  `CipherProvider` interface and test the repository with a plain AES key; test the real
  keystore class by hand on the frame (checklist item below).
- Header name validation table: valid, empty, space, colon, `x-api-key`.
- URL normalisation table: `photos.example.com`, `https://photos.example.com/`,
  `https://photos.example.com/api`, `http://x` (refused), `https://x:2283/sub/`.
- Export with secrets off contains no API key text (search the file for it); import of
  that file leaves secrets empty and `isConfigured` false.
- Redactor gets the new key after `update`.

## 7. On-device check

- Save settings, `adb install -r` a new build: settings and secrets still there (NFR-13).
- Export, uninstall, install, import: everything back; with secrets off, setup asks only
  for the key and header values.
- `adb shell su -c cat /data/data/dev.maharshpatel.pframe/files/datastore/settings.preferences_pb | strings`
  shows no API key text.
