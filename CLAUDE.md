# PFrame

Native Kotlin + Jetpack Compose photo frame app for one rooted Android 10 frame
(armeabi-v7a, 1280×800, ~180 dpi). Talks to Immich v3.4.2 directly with an API key and
optional custom headers. No WebView, no ImmichFrame server.

## Commands

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug     # the gate: must pass before any PR/merge
./gradlew testDebugUnitTest --tests '*RoomPhotoPoolTest*'   # one test class
./gradlew assembleRelease    # signed only if keystore props are in ~/.gradle/gradle.properties
```

Tests are JVM only (JUnit 4, Robolectric at SDK 29, MockWebServer over HTTPS, Turbine,
in-memory Room). There are no instrumented tests. Frame scripts are in `scripts/` and read the
frame's address from `$FRAME`; never hard-code it.

## Delegation (token budget)

The main session (Opus) plans, decides and reviews; it delegates the rest to the project
subagents in `.claude/agents/`. This is a standing request to use them:

- Finding files, symbols, call sites or spec sections: `scout` (Haiku). Read at most about
  3 files yourself; ask `scout` for anything wider.
- Writing or changing code and tests: `coder` (Sonnet), with the goal, files and spec section.
- Updating `docs/specs` or `docs/ACCEPTANCE.md` after a change: `doc-writer` (Haiku).
- Running the gradle gate or long commands: `runner` (Haiku).
- Review the `git diff` from `coder` and `doc-writer` yourself before committing.

## Where things are

- `docs/specs/INDEX.md`: the spec entry point. It lists features F00 to F13, which package each
  owns, and the requirement traceability. Each `docs/specs/Fnn-*.md` is one feature's spec.
- The specs describe the code as it is. Read a feature's spec before changing it; when you
  change behaviour or decide something, update that spec in the same PR. Facts not yet
  checked on the frame are marked "needs frame".
- `docs/ACCEPTANCE.md`: on-device checklist (all items "needs frame" until run on the frame).

Root package `dev.maharshpatel.pframe`, one module `:app`. Each feature owns a package:
`core.store` F01, `core.net` + `immich` F02, `photos` F03, `images` F04, `slideshow` F05,
`overlays` F06, `weather` F07, `setup` F08, `settings` F09, `pickers` F10, `system` F11,
`schedule` F12. F00 owns `app`, `core.model`, `core.contracts`, `core.log`, `core.ui`, the
manifest and the build files.

## Architecture rules

- **Shared contracts are frozen.** Types are in `core.model` and interfaces in
  `core.contracts` (with in-memory fakes in `core.contracts.fakes`). Changing one means
  updating F00's spec and every implementer and caller. Prefer
  adding an interface member with a default body.
- **Wiring:** `AppContainer` builds every service lazily by calling `<Feature>Module.create...`.
  Classes get dependencies through constructor parameters and never reach into the
  container. ViewModels are built with `viewModelFactory { initializer { ... } }`.
- **No DI framework:** no Hilt, Dagger or Koin. Only the libraries listed in F00 section 2
  are allowed; ask before adding any other.
- **Repositories never throw.** They return `Outcome<T>` with a `Failure`, and use
  `Dispatchers.IO` only inside, through `DispatcherProvider`.
- **All time goes through `AppClock`.**
- **HTTP:** every OkHttp client comes from `baseHttp` via `newBuilder()`; only `NetModule`
  creates clients, and a test enforces this. `immichHttp` adds the key and headers only to the
  configured Immich host. `publicHttp` (weather) never carries them.
- **Root:** commands are only the sealed `RootCommand` entries; no free-form root strings.
  Never touch `com.waophoto.fota`, device-owner APIs or the wallpaper service.
- **Screens:** one ViewModel per screen exposing `StateFlow<UiState>`. `PFrameNavHost` tags
  each route's root `screen:<route>` for tests. Strings go in
  `res/values/strings_<package>.xml`, English only. Settings body text is at least 20 sp.
  Previews use `@FramePreview`.
- **Settings:** `SettingsRepository.update` silently keeps the old value on a bad URL or
  header name. Validate first with `core.store.ServerUrl` and `core.store.HeaderNames`, the
  single URL and header rules.
- **Keep the release graph free of fakes.** `NoFakesInReleaseTest` checks this; fakes are
  allowed only in previews and tests.

## Interface points between features

- **Photo pool:** `PhotoPool.next()` does not mark a photo; call `markShown(id)` when it is
  on screen. `nextCached()` is for the first frame after start.
- **Navigation:** picker results come back once through `Navigator.photosResults`.
  `pickers.SourcesPanel` collects them; don't collect them yourself.
- **Screen:** F12 owns `FLAG_KEEP_SCREEN_ON` (`schedule.BrightnessEffect`).
- **Leaving the app on purpose:** call `watchdog.exitOnPurpose()` before opening Android
  Settings or any screen outside the app. Otherwise F11's heartbeat brings PFrame back on top.
- **Immich search:** `SearchPage.total` is always null (Immich 3.4.2 counts per page). Use
  `countMatches` (`/search/statistics`, which needs the `asset.statistics` key permission).

## Secrets and safety

- **Never log or commit secrets.** That covers API keys, header values and server URLs.
  `core.log` redacts known secrets and logs URL paths only.
- **Test placeholders:** tests use `https://immich.test` and `test-key`. The only certificate
  in the repo is the test-only `app/src/test/resources/tls/immich-test.p12`.
- **Keystores:** never commit keystores, passwords or `local.properties`.

## Git

`main` stays green. Work on a `feat/...` or `chore/...` branch, open a PR with `gh`, and
squash-merge. **PR titles are Conventional Commits** (checked by `pr-title.yml`), because
release-please builds the version and changelog from them: `feat(F05): ...` bumps minor,
`fix(F02): ...` or `perf:` bumps patch, `!` before the colon marks a breaking change;
`docs`, `refactor`, `test`, `build`, `ci`, `chore`, `style` don't bump.

**Version:** `version.txt` is the single source; Gradle reads it (`versionCode = major*10000 +
minor*100 + patch`). Never edit it or `CHANGELOG.md` release entries by hand, and never push
`v*` tags: release-please does both. The first `1.0.0` is made only after `docs/ACCEPTANCE.md`
passes on the frame, by merging a commit with the footer `Release-As: 1.0.0`.

**CI** (`.github/workflows/ci.yml`) runs the gate on every PR and push to `main`.
**Release** (`.github/workflows/release.yml`) runs on push to `main`: release-please keeps a
"chore(main): release X.Y.Z" PR open; merging it tags `vX.Y.Z`, creates the GitHub release and
builds the signed `pframe-<version>.apk` onto it. Signing comes only from the repo secrets
`PFRAME_KEYSTORE_BASE64`, `PFRAME_KEYSTORE_PASSWORD`, `PFRAME_KEY_ALIAS` and
`PFRAME_KEY_PASSWORD`; without them the release fails rather than shipping an unsigned APK.

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

Rules:
- When graphify-out/graph.json exists, use the graph before your first grep, search or source-file read for a codebase question, and put this rule in every subagent prompt that explores code. For a precise structural lookup, run a terse `file:line` command — `graphify def NAME`, `graphify callers NAME` / `graphify callees NAME` (add `--depth 3` for callers of callers), `graphify chain FROM TO`, `graphify importers FILE`, `graphify tests NAME`, or `graphify outline FILE`; `callers` already cross-checks with rg, so do not grep again to confirm. Use `graphify query "<question>"` for a broad question about how a feature spans files. Read raw files only for the lines these commands point to. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. When the answer is under a Markdown heading, `graphify section "<heading>"` prints that section's text, so the .md need not be opened. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
