# Dompetin (formerly "SafeSpend" in the source PRD/mockup)

Private, local-first, offline-first personal finance + receipt app for **native Android**
(Kotlin + Jetpack Compose UI, Rust financial/parser engine, Room/SQLite). It answers one
question: *how much can I safely spend?* No accounts, no cloud, no WebView.

> **Naming:** the product is **Dompetin**. `docs/PRD.md` and `docs/design-reference/mockup.html`
> are preserved verbatim and still say "SafeSpend" – never edit them; apply the new name in code,
> UI strings, app id and all new docs. Application id: `io.github.elevenbeet.dompetin` (debug build adds `.debug`); Kotlin namespace stays `app.dompetin`.

## Status
Plan approved; **M1, M2, M3a approved; M3b + real-data UI (0.2.x) and backup/restore (0.3.x) and M4 receipt scanning (0.4.x) and history/bookmarks/photo backup (0.5.x) and polish + quick add buttons (0.6–0.7) and Indonesian + animations (0.8.0) shipped as local builds (awaiting user test); user: features are enough for students; next: fixes from phone tests, release** – see `docs/IMPLEMENTATION_STATUS.md` (the progress
record). Report at the end of each milestone, then wait for approval. Decisions: `docs/decisions/`.

## Authority (in order)
1. Financial correctness, privacy, data safety (PRD §5, §8, §12, §20–23, §37).
2. `docs/PRD.md` – functional spec. 3. `docs/design-reference/mockup.html` (+ screenshots) – visual spec.
If PRD and mockup conflict → **stop and ask** (known conflicts: `docs/UI_SPEC.md` §Conflicts).
Do not invent features, remove requirements, or restyle approved screens without approval.

## Docs map (read only what the task needs)
| Need | File |
|---|---|
| Requirement IDs / status / evidence | `docs/REQUIREMENTS.md` |
| Architecture, modules, Kotlin↔Rust boundary | `docs/ARCHITECTURE.md` |
| Extracted design tokens, screens, conflicts | `docs/UI_SPEC.md` |
| Milestones, risks, open questions | `docs/IMPLEMENTATION_PLAN.md` |
| Decisions | `docs/decisions/` (ADRs) |
Scoped rules: `.claude/rules/{android,rust,ui,testing}.md`.

## Non-negotiables
- Money = checked integer minor units + currency; **never** floats. Rounding defined once (Rust `finance`).
- All financial logic lives in Rust `finance`; UI/Kotlin never computes balances/totals. Rust never touches the DB.
- Pending receipt drafts never affect balances. Posting is atomic and idempotent.
- OCR/parsing 100% on-device; no analytics, no uploads, never log receipt text or amounts.
- No placeholder logic, fake OCR, non-functional buttons, or hardcoded totals in production paths.
  Mock data only in clearly named fixtures/demo source sets. Mockup's "Simulate…"/"Reset Demo" never ship.
- Don't add dependencies without an ADR (trade-offs: size, license, offline, privacy).

- Every text in the app is `tr("English", "Indonesia")` (ADR 0013); presets are stored in English and translated only for display.

## Commands (details: `docs/TESTING.md`)
- Everything runnable: `scripts/check.sh` (Rust fmt/clippy/tests → native libs + bindings → Gradle tests/APKs → privacy gate)
- Rust: `cd rust && cargo test --workspace`; native: `scripts/build-native.sh`; Android: `cd android && ./gradlew …` (**wrapper only**, Gradle 9.9.4)
- Env: `source scripts/env.sh` (SDK at /opt/android-sdk). No `/dev/kvm` → no emulator; device/visual checks are *unverified* until run on a device.

## UI verification (PRD §35)
Per screen: read mockup → extract values into `docs/UI_SPEC.md` → build in Compose → render (emulator or
Paparazzi/Roborazzi JVM screenshots) → compare with `docs/design-reference/screenshots/` → fix → log.
Never claim visual QA without having inspected rendered output; otherwise mark "pending".

## Workflow
**Builds (user rule, 2026-12-21):** develop and test locally and send the user a locally built debug APK directly
(`./gradlew :app:assemblePreview` since 0.6.0: same app id and key as debug but not debuggable, because debuggable builds animate badly; verify package + `scripts/check-manifest.sh`). Commit and push code to the branch as
usual; pushes do **not** build a release. The CI-signed release (Actions "Run workflow" or a `v*` tag) only happens when
the user says so, typically once a batch of features is done. Local builds use this machine's debug key, so they don't
install over CI builds (and vice versa) – say so whenever switching.
One milestone at a time; at the end report: implemented, files, tests actually run, PRD match, UI match,
open issues, next milestone – then **wait for approval**. Never claim a test passed unless it ran.
