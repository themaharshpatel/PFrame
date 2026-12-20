# PFrame tech specs: index

PFrame is a native Kotlin and Jetpack Compose Immich photo frame app for one rooted Android 10
frame (armeabi-v7a, 1280×800), which also runs on phones and tablets. It talks to Immich
v3.4.2 directly with an API key; no ImmichFrame server and no WebView.

This folder is the full tech spec, split by feature so several Claude Code agents can build
it in parallel. Each feature spec describes what the code does now: when the code has to
differ from a spec, the spec is changed in the same PR. This index is the entry point: it
says what each spec covers, the order to build them in, the rules every agent follows, and
which spec implements each product requirement.

| Source | Link |
| --- | --- |
| Product spec (requirement IDs such as SRC-12 come from here) | [Native Immich Frame: Product Spec](https://claude.ai/artifact/6ppnwjKN2fyyDCNyUm7XPt) |
| Device notes | [Calendar frame ZN-DP1002C notes](https://claude.ai/artifact/Cwk3VkQPGU56Lr18DGfwHH) |
| Earlier single-doc tech spec | [PFrame: Tech Spec](https://claude.ai/artifact/5NBFd37yb43besfCTEQAb1) (superseded by this folder; its content is carried into F00 and F02) |

As of 2026-12-20.

**Phones and tablets:** PFrame runs on phones and tablets too (any rotation, 64-bit,
targetSdk 37). Kiosk behaviour (boot start, watchdog, crash restart, Home app, root screen
off, landscape lock) runs only in "Dedicated frame mode", which is on with root, so the
frame behaves as if phones did not exist. Layout and type follow `core.ui.LocalWindowSize`
(F00 sections 4, 5 and 8; F11 section 6). Each spec says where phones and tablets differ;
everything else applies to all devices.

## 1. Feature specs

| ID | Spec | Wave | Needs merged first | Owns (packages) | Product requirements |
| --- | --- | --- | --- | --- | --- |
| F00 | [Foundation and shared contracts](F00-foundation.md) | 0 | none | `app`, `core.model`, `core.contracts`, `core.log`, `core.ui`, build files, manifest | NFR-1, NFR-2, NFR-12 (logger), NFR-13 |
| F01 | [Settings and secret storage](F01-settings-storage.md) | 1 | F00 | `core.store` | CON-7, CON-8, NFR-9 |
| F02 | [Immich client and networking](F02-immich-client.md) | 1 | F00 | `core.net`, `immich` | CON-1, CON-4 to CON-6, NFR-8 to NFR-11 |
| F06 | [Overlays](F06-overlays.md) | 1 | F00 | `overlays` | OVL-1 to OVL-6, WTH-6 (display), SRC-13 (label) |
| F07 | [Weather and place search](F07-weather.md) | 1 | F00 | `weather` | WTH-1 to WTH-6 |
| F11 | [Startup, root, Home app, restart](F11-system-boot-root.md) | 1 | F00 | `system` | BOOT-1 to BOOT-7, NAV-4 (chooser) |
| F03 | [Photo pool](F03-photo-pool.md) | 2 | F01, F02 | `photos` | SRC-1, SRC-4, SRC-8 to SRC-11, SRC-13, SLD-9 |
| F04 | [Image pipeline](F04-image-pipeline.md) | 2 | F02 | `images` | SLD-4, SLD-7, SLD-8, OFF-1, NFR-3 |
| F10 | [Source pickers](F10-source-pickers.md) | 2 | F02 | `pickers` | SRC-2 to SRC-5, SRC-11 to SRC-13 |
| F12 | [Schedule and display](F12-schedule-display.md) | 2 | F11 | `schedule` | SCH-1 to SCH-3 |
| F05 | [Slideshow screen](F05-slideshow.md) | 3 | F03, F04, F06, F12 | `slideshow` | SLD-1 to SLD-9, NAV-1, NAV-2, BOOT-5, OFF-2, OFF-3 |
| F08 | [First-run setup](F08-setup-flow.md) | 3 | F01, F02, F07, F10 | `setup` | CON-2, CON-5, CON-6 (UI), setup journey |
| F09 | [Settings screens and log viewer](F09-settings-ui.md) | 3 | F01, F07, F10, F11, F12 | `settings` | settings catalog, NAV-4, BOOT-6, CON-8 (UI), NFR-12 (viewer) |
| F13 | [Integration, acceptance, release](F13-integration-release.md) | 4 | all | `docs/ACCEPTANCE.md`, `scripts/` | acceptance criteria, NFR-3 to NFR-7 |

## 2. Build order

```mermaid
flowchart LR
  F00[F00 Foundation] --> F01[F01 Settings store]
  F00 --> F02[F02 Immich client]
  F00 --> F06[F06 Overlays]
  F00 --> F07[F07 Weather]
  F00 --> F11[F11 System, root, Home]
  F01 --> F03[F03 Photo pool]
  F02 --> F03
  F02 --> F04[F04 Image pipeline]
  F02 --> F10[F10 Pickers]
  F11 --> F12[F12 Schedule, display]
  F03 --> F05[F05 Slideshow]
  F04 --> F05
  F06 --> F05
  F12 --> F05
  F01 --> F08[F08 Setup]
  F02 --> F08
  F07 --> F08
  F10 --> F08
  F01 --> F09[F09 Settings UI]
  F07 --> F09
  F10 --> F09
  F11 --> F09
  F12 --> F09
  F05 --> F13[F13 Integration]
  F08 --> F13
  F09 --> F13
```

| Wave | Agents in parallel | Starts when |
| --- | --- | --- |
| 0 | 1: F00 | now |
| 1 | 5: F01, F02, F06, F07, F11 | F00 merged |
| 2 | 4: F03, F04, F10, F12 | their "needs merged first" are merged |
| 3 | 3: F05, F08, F09 | their "needs merged first" are merged |
| 4 | 1: F13 | everything merged |

Because F00 ships an interface and a fake for every shared service, any feature can start
right after F00 and code against fakes. The waves only make sure real implementations exist
before the features that need them are tested end to end. If agents are idle, a later-wave
feature may start early on fakes, but it merges only after its dependencies.

## 3. Rules for every agent

1. Read this index, [F00](F00-foundation.md) (ground rules and contracts), then your own
   spec. Read another feature's spec only to understand an interface you call.
2. Edit only the packages your feature owns (table above), your
   `res/values/strings_<package>.xml`, your `res/drawable/<package>_*` files, your
   `<Feature>Module` body, your own spec, and tests under your packages. Never edit
   `core.model`, `core.contracts`, `AppContainer`, the manifest or build files (F00 owns
   them).
3. If you need a change to a shared contract, stop and say so in your PR (what, why, who is
   affected). Do not change it yourself. The orchestrator, as F00's owner, makes the change,
   updates F00's spec and every implementer and caller. Prefer an interface member with a
   default body.
4. Use only the allowed libraries in F00. Anything else: stop and ask.
5. A fact a spec marks **needs frame** (or that no spec states) must be checked (on the
   frame, against the Immich OpenAPI file or server source, or by a live call) before code
   depends on it. Write the result into your spec. Anything that can only be checked on the
   frame goes in your spec's on-device checks and in `docs/ACCEPTANCE.md`.
6. Git: work only in your own git worktree, on your own branch `feat/F<nn>-<short-name>`,
   created from the latest `main`. Commit and push only that branch. Never commit to,
   push to, rebase, merge into or delete `main` or any other agent's branch, and never
   touch another worktree. To pick up newer `main`, merge `origin/main` into your own
   branch.
7. Pull request: when done, push your branch and open a PR to `main` with the local GitHub
   CLI: `gh pr create --base main --head feat/F<nn>-<short-name> --title "F<nn>: <feature name>"`
   with a body that has: what you built, spec sections covered, spec changes, tests added,
   facts checked and their results, on-device checks (or "needs frame"), and any contract
   change you need. Fix review comments by pushing to the same branch.
   Do not merge your own PR.
8. Done means: your spec describes what you built; everything in its Tests section exists
   and passes;
   `./gradlew assembleDebug testDebugUnitTest lintDebug` passes on your branch; your
   `<Feature>Module` returns the real implementation; and your PR is open with the body
   above.
9. Never log or commit secrets: no API key, header value or server URL in code, tests or
   fixtures (use `https://immich.test` and `test-key`).
10. Device traps: never touch `com.waophoto.fota`, never use device-owner or work-profile
   APIs, never rely on the wallpaper service.

## 4. Orchestrator prompt for Claude Code

Put this folder in the repo at `docs/specs/`, then give the main Claude Code session:

> Read `docs/specs/INDEX.md`. Build PFrame wave by wave as section 2 says. For each feature
> in the current wave, spawn one agent in its own git worktree with the prompt below. Wait
> for every agent in the wave to open its PR. Review each PR against its spec's Tests and
> Done rules and comment on it with `gh` if changes are needed; the agent fixes on its own
> branch. Merge passing PRs into `main` in table order with `gh pr merge <n> --squash`, run
> `./gradlew assembleDebug testDebugUnitTest lintDebug` on `main`, then start the next wave.
> Feature agents never merge; only you, the orchestrator, merge into `main`.
> Collect the contract changes PRs ask for between waves and make them yourself as F00's
> owner (code and F00's spec) before the next wave starts.

Per-agent prompt (replace `<Fnn>`):

> You are building feature `<Fnn>` of PFrame. Read `docs/specs/INDEX.md` section 3,
> `docs/specs/F00-foundation.md`, then `docs/specs/<Fnn>-*.md`. Implement exactly that spec
> in your own worktree on branch `feat/<Fnn>-...`, following the index rules. Change only
> your own branch and worktree. Code against the interfaces in `core.contracts`; use fakes
> for anything not yet merged. When all tests in your spec pass, push your branch and open
> a PR to `main` with `gh pr create` as rule 7 says, then reply with the PR link and a short
> summary: what you built, facts you checked and their results, anything left for the frame.

## 5. Requirement traceability

Every product spec requirement and the spec that implements it. F13 ticks this table at
acceptance.

| Requirement | Priority | Spec |
| --- | --- | --- |
| CON-1 API key and custom headers on every Immich request | P0 | F02 |
| CON-2 Editable header list | P0 | F08 (editor), F01 (validation), F02 (sending) |
| CON-4 Headers only to the Immich host | P0 | F02, F07 |
| CON-5 Test connection | P0 | F02, F08 |
| CON-6 Specific connection errors | P0 | F02 (mapping), F08 (texts) |
| CON-7 Secrets encrypted, never logged | P0 | F01, F00 (redactor) |
| CON-8 Export and import settings | P1 | F01, F09 |
| SRC-1 All photos by default | P0 | F03, F02 |
| SRC-2 Albums | P0 | F10, F02 |
| SRC-3 People | P1 | F10, F02 |
| SRC-4 Favorites only, include archived | P1 | F02 (query), F10 (toggles) |
| SRC-5 Excluded albums | P1 | F02, F10 |
| SRC-6 Date filter (optional) | P2 | F02, F09 |
| SRC-7 Minimum rating (optional) | P2 | F02, F09 |
| SRC-8 Union minus exclusions, no repeats per cycle | P0 | F02, F03 |
| SRC-9 Photos only | P0 | F02, F03 (memories) |
| SRC-10 12 h refresh | P1 | F03 |
| SRC-11 Excluded people | P1 | F02, F03, F10 |
| SRC-12 Interactive pickers and live count | P0 | F10 |
| SRC-13 Memories: Off, Mix in (default), Memories first; "N years ago" label; midnight and boot refresh; exclusions apply | P0 | F03 (logic), F02 (endpoint), F06 (label), F10 (setting) |
| SLD-1 Full screen, immersive | P0 | F05 |
| SLD-2 Interval | P0 | F05, F09 |
| SLD-3 Transitions | P0 (crossfade), P1 (slide, none) | F05 |
| SLD-4 Fit with blurred fill | P0 (fill and crop P1) | F04, F05 |
| SLD-5 No motion while shown | P0 | F05 |
| SLD-6 Split view for portraits | P1 | F05 |
| SLD-7 Upright by EXIF | P0 | F04 |
| SLD-8 Prefetch, never blank | P0 | F04, F05 |
| SLD-9 Shuffle (newest first P2) | P1 | F03 |
| OVL-1 to OVL-6 Overlays | P0/P1 | F06 |
| WTH-1 to WTH-6 Weather | P0 | F07, F06 (display) |
| NAV-1 Swipe down to settings | P0 | F05 |
| NAV-2 Tap zones | P0 | F05 |
| NAV-4 Android Settings and Home chooser buttons | P1 | F09, F11 |
| BOOT-1, BOOT-2 Autostart with delay, can be off | P0 | F11 |
| BOOT-3 Home leaves the app | P0 | F11 |
| BOOT-4 Restart after crash or kill | P1 | F11 |
| BOOT-5 Screen stays on | P0 | F05, F12 |
| BOOT-6 Root use with fallback and status | P1 | F11, F09 |
| BOOT-7 Use as Home app | P1 | F11, F09 |
| SCH-1 Active hours, screen off or dimmed | P1 | F12 |
| SCH-2 Tap wakes 5 min | P1 | F12, F05 |
| SCH-3 Brightness, auto (P2) | P2 | F12 |
| OFF-1 Disk cache 500 MB | P0 | F04 |
| OFF-2 Offline from cache with mark | P0 | F03, F04, F05 |
| OFF-3 Retry with backoff | P0 | F05 |
| NFR-1, NFR-2 API 29, armeabi-v7a, Compose only | — | F00 |
| NFR-3 to NFR-7 Memory, smoothness, startup, stability, network | — | F04, F05, F13 |
| NFR-8 Preview-size images | — | F02, F04 |
| NFR-9 Security | — | F01, F02, F00 |
| NFR-10, NFR-11 Read-only, Immich 3.4.2 | — | F02 |
| NFR-12 Rolling log, viewer | — | F00, F09 |
| NFR-13 adb install -r keeps settings | — | F00, F01, F13 |

## 6. Open questions for the owner

Decided (2026-12-19): split view shows photo info for both photos (F06). Settings export leaves out the API key and header values unless the owner turns on a switch, which writes them in plain text with a warning (F01).

| ID | Question | Default used until answered |
| --- | --- | --- |
| OQ-3 | Swipe down from anywhere with a long drag, or only from the top edge? | Both: top 15 % with 80 dp, anywhere with 200 dp (F05) |
| OQ-4 | Back button on the slideshow: ignore, or leave the app? | Ignore (F11) |

Two small fixes for the product spec: its settings catalog still says Location default
"Automatic" (now "not set", since location is typed in), and the Custom headers row cites
CON-3, which no longer exists (should be CON-2).

## 7. Checked facts and what still needs the frame

| Fact | Result | Spec |
| --- | --- | --- |
| Kotlin version bundled with AGP 9.5 | 2.2, too old for the pinned libraries; Kotlin 2.5.0 through the compiler plugins | F00 §1 |
| compileSdk | 37.1 (the pinned libraries need it) | F00 §1 |
| Log folder under `Android/data` pullable without root | needs frame | F00 §7 |
| Immich `or` branches, `personIds.none`, `size` 1000, `/server/ping` | hold (v3.4.2 source) | F02 §3 |
| Immich `assets.total` counts every match | does not hold; counting uses `/search/statistics` | F02 §3, §6 |
| Immich error body shape | `{"message": ...}` only; a real 401 capture needs frame | F02 §4 |
| Hidden people come back with `isHidden: true` | needs frame | F02 §8 |
| `preview` images are already upright | holds (v3.4.2 source); EXIF 6 photo needs frame | F04 §2 |
| Pool size for 100 000 photos | 16 MB per generation, about 32 MB at rebuild peak; build time needs frame | F03 §1 |
| Open-Meteo response and error shapes | hold (live calls); `timezone` must always be sent | F07 §1 |
| `cmd role` / `set-home-activity` syntax, Doze whitelist, `appops`, `su -c id` | needs frame | F11 §10 |
| Auto-brightness curve, `KEYCODE_SLEEP`, exact alarm with screen off, no keyguard, light sensor | needs frame | F12 §5 |
| Long swipe down from below the top 15 % | needs frame | F05 §10 |
