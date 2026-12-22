#!/usr/bin/env bash
# One-command verification: Rust (fmt, clippy, tests) -> native build + bindings -> Gradle tests/assemble -> privacy gate.
# Instrumented (device/emulator) tests are compiled but NOT run here; see docs/TESTING.md.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; source "$ROOT/scripts/env.sh"
cd "$ROOT/rust"
cargo fmt --all --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
"$ROOT/scripts/build-native.sh" release
"$ROOT/scripts/build-photo.sh"
cd "$ROOT/android"
./gradlew --no-daemon :core:bridge:testDebugUnitTest :core:database:testDebugUnitTest \
  :core:designsystem:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assemblePreview :app:assembleRelease :core:database:assembleDebugAndroidTest
"$ROOT/scripts/check-manifest.sh"
"$ROOT/scripts/check-manifest.sh" "$ROOT/android/app/build/outputs/apk/preview/app-preview.apk"
echo "ALL CHECKS PASSED (device/instrumented tests not executed)"
