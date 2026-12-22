# Dompetin – Testing

Exact commands and environment. Results of actual runs are recorded in `IMPLEMENTATION_STATUS.md` (never here as claims).

## Environment used so far (sandbox, Linux x86_64, 4 CPU, no KVM)
JDK 21 · Gradle wrapper 9.9.4 · AGP 9.5.3 · Kotlin 2.4.21 · KSP 2.3.16 · Room 3.0.3 · Compose BOM 2026.12.00 ·
Rust 1.97.0 (pinned in `rust/rust-toolchain.toml`) · UniFFI 0.33 · cargo-ndk 4.1.2 · NDK 28.2.13676358 ·
Android SDK platform 37.1, build-tools 36.0.0, installed under `/opt/android-sdk` (`scripts/env.sh`).
SDK setup: download Google `commandlinetools-linux-*_latest.zip`, `sdkmanager --licenses`, then
`sdkmanager "platform-tools" "platforms;android-37.1" "build-tools;36.0.0" "ndk;28.2.13676358"`;
`rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android`; `cargo install cargo-ndk --locked`.

## Commands
| What | Command |
|---|---|
| Everything runnable here | `scripts/check.sh` |
| Rust fmt / lint / tests | `cd rust && cargo fmt --all --check && cargo clippy --workspace --all-targets -- -D warnings && cargo test --workspace` |
| Native libs + Kotlin bindings | `scripts/build-native.sh [debug\|release]` (generated output is git-ignored) |
| Photo clean-up library (OpenCV) | `scripts/build-photo.sh` (all ABIs; first run downloads and builds OpenCV, then cached) |
| Bridge round-trip (real Rust via JNA, JVM) | `cd android && ./gradlew :core:bridge:testDebugUnitTest` (needs `target/debug/libdompetin_ffi.so`, produced by `build-native.sh`) |
| Build APKs | `./gradlew :app:assembleDebug :app:assembleRelease` (release is **unsigned**; no keys in git) |
| APK for phone testing | `./gradlew :app:assemblePreview` (debug id and key, not debuggable) |
| Privacy gate | `scripts/check-manifest.sh [apk]` – fails on INTERNET/SMS/notification-listener/microphone |
| Instrumented tests (needs device/emulator) | `./gradlew :core:database:connectedDebugAndroidTest` |

## Classification
- **Executed in sandbox:** Rust unit + property tests, clippy, fmt; bridge JVM tests; Gradle assemble; manifest gate.
- **Compiled only:** `androidTest` sources (`assembleDebugAndroidTest`).
- **Not executable here:** anything needing a device/emulator (no `/dev/kvm`): instrumented tests, on-device visual QA, perf, camera/OCR on hardware, TalkBack. These stay *unverified* until run on a device; provide steps with each milestone.
- **Planned for visual QA without a device (M2):** JVM Compose screenshot tests (Paparazzi/Roborazzi) compared against `docs/design-reference/screenshots/`.

## Conventions
Bug fixes: reproduce → failing test → fix → targeted → related → full (`PRD §26.5`). Fixtures synthetic/consented only.

## UI screenshots (M2)
`cd android && ./gradlew :app:recordRoborazziDebug` renders the screens (Robolectric, JVM) to `app/build/outputs/roborazzi/*.png`
(a plain `testDebugUnitTest` runs the assertions but writes no PNGs). Compare by eye with `docs/design-reference/screenshots/`.
This is not device QA. Demo app on a phone: `assembleDebug`, launcher "Dompetin demo (fixtures)".

## Real-data app tests (0.2.0)
`cd android && ./gradlew :app:testDebugUnitTest` also runs `AppControllerTest` and `RealDataScreenshotTest`, which use a real
SQLite database (Robolectric) and the real Rust library via JNA (`jna.library.path` = `rust/target/debug`, so run
`scripts/build-native.sh` first). Renders: add `-Proborazzi.test.record=true`; files `real-*.png`.
Demo host on a debug install: `adb shell am start -n io.github.elevenbeet.dompetin.debug/app.dompetin.DemoActivity`.

## Receipt reader accuracy (real receipts)
`tools/receipt-eval/run.sh [workdir]` scores the parser against CORD v2 (public Indonesian receipt photos, CC-BY-4.0).
The data is downloaded into the work folder (default `$TMPDIR/dompetin-receipt-eval`) and is never committed. It
reports total-field accuracy on the annotated words and, if `tesseract` (+ `ind`) is installed, on Tesseract OCR of
the photos. Needs python3 with pyarrow. Run it after every parser change; a drop is a regression.

`tools/receipt-model/run.sh` retrains the total and shop models (ADR 0010); `run.sh --score` scores the committed parser, rules
next to model, on the dev and test splits. Never tune on the test split.
