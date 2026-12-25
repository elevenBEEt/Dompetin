# Dompetin – Implementation Plan (awaiting approval)

Rule: one milestone at a time; each ends with a report and waits for approval. A milestone is "done" only with its
evidence (PRD §37.2). Statuses tracked in `docs/IMPLEMENTATION_STATUS.md` (created in M1).

## Repo review (your proposed structure)
| Item | Verdict |
|---|---|
| Overall layout, `docs/`, `.claude/rules`, `tests/`, `scripts/` | Keep. `docs/` uses your names (PRD, ARCHITECTURE, UI_SPEC, IMPLEMENTATION_PLAN); PRD §31/§36 name others (DATABASE, TESTING, IMPLEMENTATION_STATUS, DESIGN, lowercase) – I'll add DATABASE/TESTING/IMPLEMENTATION_STATUS/REQUIREMENTS only when they have content and skip DESIGN (= UI_SPEC). |
| `android/core/{designsystem,database,bridge}` | Keep – each has a real boundary (UI kit, persistence, native). |
| `android/feature/{home,scanner,inbox,owed,stats,settings}` as 6 Gradle modules | **Simplify**: start as packages inside `app`; extract later if justified. Add missing areas: transactions/quick-add, accounts, (IOU not "owed" – pending C4). |
| `rust/crates/{finance,receipt-parser,categorization,ffi}` | **Merge `categorization` into `finance`** (rules need Money/tx types; parser consumes the same suggestions). 3 crates until it hurts. |
| `docs/design-reference/{mockup.html,screenshots}` | Done; screenshots already captured. |
| `tests/screenshots` | Keep for baselines; unit tests stay beside code. |
| Empty dirs | Created locally only as needed; git does not track empty dirs. |

## Milestones
**M0 – Planning (this session).** Docs only. Exit: your approval + answers to open questions.

**M1 – Foundation & reproducible build.** Gradle (Kotlin DSL) + Cargo workspace, `app` shell, Room v1 empty schema + migration test harness, UniFFI "hello" round-trip proving Kotlin↔Rust incl. error types, cargo-ndk build script, toolchain pins, CI-style `scripts/check.sh`, no-INTERNET-permission check, IMPLEMENTATION_STATUS.md. *Gate:* determine if Android SDK/NDK can be installed here. Exit evidence: `cargo test`, `./gradlew test`, `assembleDebug` outputs (or documented blocker), FFI test. Does **not** include UI.

**M2 – Design system & core UI with mock data.** Theme tokens (light/dark), components, then screens one at a time (Home → Inbox → review sheet → IOU → Stats → Settings/new screens per approved C8 designs), fed by deterministic fixtures in a `demo` source set. Per screen: render, compare to `docs/design-reference/screenshots`, log deviations. Exit: screenshots inspected (JVM screenshot tests if emulator absent – else *visual QA pending* with commands), font-scale/dark/compact checks, 48dp targets.

**M3a – Financial engine (Rust) + persistence.** Money, rounding, ledger effects for every PRD §8.1 type, accounts, transfers, balances, validation, Room repositories with atomic posting + idempotency, categories. Property tests for conservation/transfer net-zero. Exit: all invariants tested; 10k-tx benchmark of recompute (decides whether a verified cache is needed).
**M3b – Advanced finance.** IOU (lend/borrow/repay/overpayment), splits, rules engine (+test-against-sample), credit-card cycles, obligations, savings reserves, Safe-to-Spend with breakdown, period boundaries (leap years, tz), quick-add parser (`25k`, `1,5 juta`, `Rp25.000`). Exit: PRD §25.1 unit list + §27 edge cases covered.

**M4 – Receipt intelligence.** ADR + spike comparing OCR engines (ML Kit bundled vs alternatives) on licensing/offline/size/latency; `OcrEngine` interface; Rust layout parser; merchant aliases; category suggestion; confidence tiers; evaluation harness + frozen test set (synthetic/consented only, none committed with private data); parser-only baseline numbers. Exit: *measured* report, no unmeasured accuracy claims; optional ML stays P2.

**M5 – Integration.** Wire UI to Rust/Room; scanner/import (photo picker, camera, PDF), draft Inbox, review w/ source crops, duplicate detection, atomic accept + Undo, rules UX, settings, accounts management, backup/restore (staging validation, safety backup, optional encryption), CSV. Re-run visual QA after integration. Exit: Journeys A–F (PRD §25.3).

**M6 – QA & release.** Integration/instrumented/e2e tests, process-death/low-storage/migration failure, performance budgets (§37.5; p50/p95, device labelled), accessibility (TalkBack, large text), offline audit, signing/AAB docs (no keys committed), known limitations, test report.

## Risks
| Risk | Mitigation |
|---|---|
| No Android SDK/emulator in this sandbox → visual/device QA unverifiable | Probe in M1; JVM screenshot tests; otherwise mark pending + provide user commands |
| Mockup vs PRD conflicts (C1–C12) | Resolve before M2 |
| Rust-computed balances over thousands of rows (FFI cost, "Rust never touches DB") | Batch/stream rows; benchmark M3a; verified cache only if needed |
| Receipt accuracy targets (95–98%) are aspirational; CORD v2 lacks store/payment labels; Indonesian local receipts need consented data | Measure, report, keep manual fallback; no claims |
| ML Kit = proprietary Google SDK, size/ABI cost | ADR + alternatives benchmark; interface isolation |
| Compose lacks native backdrop-blur before API 31 | Fallback tint; documented deviation |
| UniFFI/NDK toolchain churn | Pin versions, script the build |
| Backup encryption done wrong | Vetted primitives only, round-trip tests, no recovery promise |
| Scope: PRD is huge (credit cards, obligations, reminders…) | Strict P0→P1→P2; milestones gated |
| PRD web leftovers (CLS, 1440px, semantic HTML) | Translate to Android equivalents (jank/frame timing, window size classes, a11y semantics) – listed for your OK |
| Contrast of mockup tertiary/transfer text < 4.5:1 | Flag in M2; propose tweaks for approval |

## Open questions (need your answers; ★ = blocks M2)
1. ★ C1 Visual authority: mockup's Apple-style palette/Inter, overriding PRD §15 Paper & Ink? (recommend yes)
2. ★ C2/C3 Home hero & budget-limit UI vs PRD Safe-to-Spend/anti-budget – which wins?
3. ★ C4 Label "Owed" vs "IOU".
4. C6 Voice input: drop for v1 (recommend) or on-device-only?
5. C8 OK for me to design missing screens in the mockup's style (and share for approval)?
6. Name/ids: confirm **Dompetin** (I read "domeptin" as a typo of your repo name) and applicationId `app.dompetin`.
7. Platform baseline: minSdk 26, ABIs arm64-v8a/armeabi-v7a(+x86_64 debug)? Backups include receipt images by default?
8. Currency: IDR-first with the engine generic over currency/scale (PRD §8.3 "supported currencies") – ok?
9. Is Google ML Kit acceptable as OCR candidate (proprietary, bundled model), pending the M4 benchmark?
10. Any physical device/emulator you can run for visual/perf QA, and consented sample receipts for M4?

## After 1.0 (written 2026-12-25, waiting for the user's review; nothing is built before 1.0 is out)
- 1.1 hide amounts, tap-to-show widget, app lock: [design](superpowers/specs/2026-12-25-privacy-1.1-design.md), [steps](superpowers/plans/2026-12-25-privacy-1.1.md)
- 1.2 own categories and budgets, then repeating income: [outline](superpowers/specs/2026-12-25-categories-budgets-1.2-design.md)
