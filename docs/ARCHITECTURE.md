# Dompetin – Architecture (proposal, pending approval)

PRD refs: §18, §19, §20, §22, §37. Status: **proposal**; versions below are *candidates to verify*, not decisions.

## 1. Principles
Local-first. Kotlin owns Android + persistence + UI; Rust owns deterministic money/ledger/rules/parsing as
**pure functions** (data in → typed result out). Rust never opens the database. UI never computes money.

## 2. Repository layout (reviewed – see IMPLEMENTATION_PLAN §Repo review)
```
android/   app/ (Compose screens, feature packages)  core/{designsystem,database,bridge}
rust/      crates/{finance, receipt-parser, ffi}
docs/ tests/{fixtures,benchmarks,screenshots} scripts/
```
Feature packages inside `app`: `home, transactions(+quickadd), inbox, scanner, iou, stats, settings, accounts`.
Extract a feature to a Gradle module only when build time or independent testing justifies it.

## 3. Layers & dependency rule (enforce with a Gradle/ArchUnit-style check)
```
app(features) ──► core:bridge ──► rust ffi ──► finance, receipt-parser
      │                ▲
      ├──► core:database (Room) ──► core:bridge (domain types only)
      └──► core:designsystem  (no deps on database/bridge)
```
- `designsystem`: tokens, theme, components. No business types.
- `bridge`: UniFFI-generated Kotlin + thin typed wrappers; single place that touches native code. Batch calls; never per frame; always off main thread.
- `database`: Room entities/DAOs/migrations/repositories. Returns rows; **posting a transaction = one Room transaction** that stores ledger rows after Rust validated/computed effects.
- `app`: ViewModels, navigation, WorkManager jobs, CameraX/photo picker, OCR adapter.

## 4. Rust crates
| Crate | Responsibility |
|---|---|
| `finance` | `Money`(checked i64 minor units + `Currency{code,scale}`), rounding/split allocation, ledger effects per tx type (PRD §8.1), balances, transfers, IOU/repayment rules, credit-card cycles, Safe-to-Spend with itemised breakdown, quick-add parser, categorization rules engine (PRD §10; kept as a module here, split into its own crate only if it grows), validation, backup-integrity checks |
| `receipt-parser` | Layout-aware candidate generation from OCR blocks+boxes (merchant/date/total/items/tax/discount), arithmetic validation, confidence tiers, versioned `ExtractionResult` with evidence. Depends on `finance` for `Money`. |
| `ffi` | UniFFI surface only; no logic. |
Property tests (proptest) for money conservation, transfer net-zero, split sums, idempotent posting.

## 5. Data & invariants
- Room v1 schema from PRD §19 (+ `ledger`-derived balances: **no stored balance is authoritative**; balances are recomputed by Rust from ledger rows; a cached column, if added for speed, must be verifiable against recompute). Soft-delete (`deleted_at`), UUID ids, explicit schema export + migration tests from v1.
- Posting is idempotent via client-generated idempotency key (receipt id / draft id) with a unique index.
- Safe-to-Spend = Available − Reserved obligations − Savings reserve (PRD §5.2) returned with a breakdown object the UI renders verbatim.
- Open spec gaps to fix in feature specs *before* implementing (PRD §37.3): transfers to excluded accounts, refund edge cases, edit/delete of repaid IOUs, rounding rule, card statement attribution.

## 6. Receipt pipeline (PRD §20)
Import (photo picker/CameraX/PDF) → validate+store original in app-private storage → Kotlin OCR adapter (candidate: ML Kit Text Recognition v2 **bundled** Latin model) → `receipt-parser` (Rust) → alias/rules suggestions → draft in Inbox (no ledger effect) → user review with field evidence → atomic accept. OCR behind an `OcrEngine` interface so engines are swappable (ADR required before adding any engine/model). Optional ML ranking only if benchmark justifies (P2).

## 7. Platform baseline (proposed – needs approval, PRD §18.3 requires it pre-implementation)
minSdk 26, target/compile = latest stable, ABIs arm64-v8a + armeabi-v7a (+ x86_64 for emulator, debug only), Kotlin + Compose BOM, Room, WorkManager, CameraX, UniFFI, cargo-ndk. Exact versions pinned when M1 verifies a green build.

## 8. Build/tooling reality in this environment
JDK, Gradle, Cargo available; Android SDK/NDK/emulator are **not installed** here. M1 must first establish whether the SDK can be fetched through the sandbox proxy; if not, Android build/device/visual checks are reported as *unverified* with reproducible commands, and the Rust engine is still fully testable.

## 9. Security/privacy
No INTERNET permission in release manifest (enforced by a lint/CI check); no analytics; log redaction; backups: JSON/zip with schema version + checksum, optional password encryption (AES-GCM + Argon2/PBKDF2, tested recovery), unencrypted CSV clearly labelled. Android Auto Backup disabled or explicitly scoped (decision needed).
