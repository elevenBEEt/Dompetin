---
paths: ["rust/**"]
---
# Rust rules
- Pure, deterministic, no I/O, no DB, no clock (pass time in). Money = checked i64 minor units + currency; overflow = error, never wrap/saturate silently.
- Public API returns typed `Result`s; no panics across FFI. `ffi` crate contains no logic.
- Every financial rule needs unit + proptest coverage (conservation, transfer net-zero, split sum, idempotency).
- `cargo test --workspace` and `cargo clippy -- -D warnings` before reporting done. Bump the versioned `ExtractionResult` schema deliberately.
