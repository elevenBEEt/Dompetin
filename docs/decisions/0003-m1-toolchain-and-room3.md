# ADR 0003 – Milestone 1 toolchain choices
Status: accepted for M1 (revisit if friction appears). Versions were read from Google Maven / Maven Central / crates.io on 2026-12-21 and Context7 docs, restricted to stable releases.

| Choice | Decision | Why / alternatives |
|---|---|---|
| Room | **Room 3 (`androidx.room3` 3.0.3)** with `AndroidSQLiteDriver` | Current stable per Android docs; Room 2.8.5 is the fallback. Platform SQLite driver avoids bundling a native SQLite (+size); trade-off: SQLite version varies by device (acceptable, no exotic features used). |
| AGP / Gradle | AGP 9.5.3 (built-in Kotlin; no `kotlin-android` plugin), Gradle 9.9.4 wrapper | AGP 9 requires Gradle 9. Sandbox's system Gradle 8.14 cannot run the build – always use `./gradlew`. |
| Kotlin / Compose | Kotlin 2.4.21 + compose compiler plugin same version, BOM 2026.12.00 | 2.5.0 exists but is newest; stay one step behind for ecosystem compatibility. |
| compileSdk | 37.1 (required by current Compose/Material libraries); targetSdk 36; minSdk 26 | AARs failed `checkAarMetadata` at 36. |
| Rust ↔ Kotlin | UniFFI 0.33 proc-macros, **library-mode bindings generated from an unstripped host build**; Kotlin side uses JNA 5.19.1 (AAR) | Release `.so` is stripped (size) and strips UniFFI metadata, so bindings are generated from the host debug library of identical sources. Generated code is not committed. |
| Native build | cargo-ndk 4.1.2, NDK 28.2 (16 KB page-size capable), ABIs arm64-v8a, armeabi-v7a, x86_64 | `scripts/build-native.sh`. |
| Rust crates in M1 | `finance`, `dompetin_ffi`, `uniffi-bindgen` only | `receipt-parser` deferred to M4 so no empty crate exists (supersedes the 3-crate target in IMPLEMENTATION_PLAN for M1). |
| Modules in M1 | `app`, `core:bridge`, `core:database` | `core:designsystem` is created in M2 when it has content. |
| Backups | `allowBackup=false` for now | Conservative privacy default; revisit with the backup feature (open question: Android Auto Backup scope). |
| Dependency hygiene | JNA's dead ABIs (mips, x86, armeabi) excluded from the APK | Size. |
