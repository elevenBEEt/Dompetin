# Dompetin – Implementation status

Single progress record (PRD §31, §37.2). Only things actually run are marked as passed.

## Current milestone: M1 Foundation – built, **awaiting your approval**
Decisions in force: ADR 0001 (name), 0002 (planning decisions), 0003 (M1 toolchain). C2 (Safe to Spend leads Home) and C3 (accounts/bills/reserve replace limit inputs) were proposed and you said "do milestone 1" without objecting – treated as accepted for M2 unless you say otherwise.

### Done (evidence = command actually run in this sandbox, 2026-12-21)
| Item | Evidence |
|---|---|
| Rust workspace `finance` (checked `Money`/`Currency`), `dompetin_ffi` (UniFFI), `uniffi-bindgen` | `cargo test --workspace`: finance 8 passed (incl. 3 proptest properties), ffi 3 passed; `cargo clippy --workspace --all-targets -D warnings` clean (denies unwrap/expect/panic/unchecked arithmetic); `cargo fmt --check` clean |
| Native build for arm64-v8a, armeabi-v7a, x86_64 + Kotlin bindings | `scripts/build-native.sh release` → 3 `.so` (≈250–400 KB each) + generated `dompetin_ffi.kt` |
| Kotlin↔Rust round trip, typed errors, off-main-thread suspend API | `:core:bridge:testDebugUnitTest`: **5 tests, 0 failures** – real Rust via JNA, no mocks (incl. regression test for scale truncation bug found in review) |
| Room 3 schema v1 (`settings` table), exported schema `core/database/schemas/.../1.json` | KSP generated and exported the schema during build |
| App shell (Compose) wired to engine + database | `:app:assembleDebug` OK (APK 15 MB, debug), `:app:assembleRelease` OK (unsigned, R8-minified, **2.3 MB**) |
| `androidTest` compiles | `:core:database:assembleDebugAndroidTest` OK |
| Privacy gate: no INTERNET/SMS/notification-listener/microphone | `scripts/check-manifest.sh` OK on release APK |
| One-command check | `scripts/check.sh` → "ALL CHECKS PASSED (device/instrumented tests not executed)", exit 0 |

### Not verified (honest list)
- **Nothing has run on a device/emulator** (no `/dev/kvm`): the app shell launching, Room persistence on-device (instrumented test only compiled), JNA/UniFFI loading on-device, and **R8 release minification with JNA/UniFFI keep rules** (release APK builds, runtime behaviour unknown – needs a device run).
- The regression test for the scale bug was written together with the fix; I did not run it against the unfixed code.
- Context7 was used for UniFFI/Room 3/AGP 9 API facts; versions were read from Maven/crates.io. No third-party Claude plugins/skills were installed (the plugin catalog entries are community/privileged; Anthropic's `rust-analyzer-lsp` and `kotlin-lsp` exist if you want them).
- Migration tests: harness dependencies present, but a real test needs schema v2 (M3a).
- Debug `app-debug.apk` size is not a size metric (debug, all ABIs).

### Known issues / limits
| ID | Sev | Note |
|---|---|---|
| K1 | Med | Sandbox system Gradle 8.14 cannot build this project; always use `android/gradlew` (9.9.4). |
| K2 | Low | `receipt-parser` crate and `core:designsystem` intentionally not created yet (M4 / M2). |
| K3 | Low | UI is a plain diagnostic shell (not the design). Replaced in M2. |
| K4 | Info | No launcher icon yet (default). Part of M2 design system. |

### Next
M2 – design system + mock-data UI. Needs from you: nothing blocking (C1–C4/C6 decided; C2/C3 assumed). I will start with tokens + Home and show screenshots produced by JVM screenshot tests (device QA remains pending).

## M2 progress (in progress, not yet reported as done)
| Item | State | Evidence |
|---|---|---|
| C1/C2/C3 | Decided (user: "go with your recommendation") | `docs/UI_SPEC.md` |
| `core:designsystem` tokens (colour light/dark, shapes, spacing, type) | Built | `:core:designsystem:assembleDebug` OK |
| Inter variable font bundled (ADR 0004) | Built | rendered in token sheet |
| JVM screenshot pipeline (Roborazzi + Robolectric, ADR 0005) | Working | `:core:designsystem:recordRoborazziDebug` produced `build/outputs/roborazzi/token-sheet-{light,dark}.png`; inspected: Inter renders, tokens/radii look as specified |
| Screens (Home, Inbox, Owed, Stats, sheet, nav) | Not started | – |
| Visual QA vs mockup screenshots | **Pending** – token sheet only, no screen compared yet | – |
