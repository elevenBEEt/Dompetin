#!/usr/bin/env bash
# Builds the Rust engine for Android ABIs (cargo-ndk) and generates the Kotlin UniFFI bindings.
# Usage: scripts/build-native.sh [debug|release]   (default: release)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/env.sh"
PROFILE="${1:-release}"
FLAG=$([ "$PROFILE" = release ] && echo --release || echo "")
JNI="$ROOT/android/core/bridge/src/main/jniLibs"
GEN="$ROOT/android/core/bridge/src/main/generated-kotlin"

cd "$ROOT/rust"
rm -rf "$JNI" "$GEN"; mkdir -p "$JNI" "$GEN"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o "$JNI" --platform 26 build $FLAG -p dompetin_ffi
# Library-mode generation reads UniFFI metadata symbols, which the stripped release .so lacks.
# Generate from an unstripped host build of the same sources (metadata is ABI-independent).
cargo build -q -p dompetin_ffi
cargo run -q -p uniffi-bindgen -- generate \
  --library "target/debug/libdompetin_ffi.so" \
  --language kotlin --no-format --out-dir "$GEN"
echo "native libs: $(find "$JNI" -name '*.so' | wc -l) ; bindings: $(find "$GEN" -name '*.kt')"
