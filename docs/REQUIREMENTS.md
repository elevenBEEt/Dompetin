# Requirements matrix (PRD §37.1)

Compact index; PRD sections are canonical. Status: NS not started · IP in progress · V verified · B blocked. Evidence filled when work lands.
P = PRD §34 priority where stated (P0 reliability, P1, P2; blank = core scope).

| ID | Requirement | PRD § | P | Status |
|---|---|---|---|---|
| FIN-001 | Money as checked integer minor units + currency; no floats; rounding defined once | 8.3, 37.3 | | V (JVM/Rust tests; ADR 0006) |
| FIN-002 | Safe-to-Spend = funds − obligations − reserve, negative shown, itemised breakdown | 5.2, 34 | P0 | IP (built + tested; device unverified) |
| FIN-003 | Suggested daily spend, no divide-by-zero | 5.3 | | IP (built + tested) |
| FIN-004 | Transaction type effects table (9 types) | 8.1 | | V (Rust tests) |
| FIN-005 | Atomic transfers; combined balance unchanged; not expense/income | 12.3-4 | | V (Rust + repository tests) |
| FIN-006 | Edit reverses prior effect; delete reversible w/ 5 s undo | 7.5, 23.2 | | IP (built + tested; device unverified) |
| FIN-007 | Balances reproducible from ledger | 19.12 | | V (derived only) |
| FIN-008 | Period boundaries (month ends, leap, tz, billing cutoff) | 27.11 | P0 | IP (Rust tests; device tz unverified) |
| FIN-009 | Split: sum = total, no extra deductions, exact allocation | 11, 37.3 | | IP (engine done; no UI) |
| FIN-010 | Credit card purchase/liability/bill payment/cycles | 13 | | IP (accounts + cycle engine; no cycle UI) |
| FIN-011 | Obligations & savings reserves (no double count) | 5.2, 19.7-8 | | IP (bills + single reserve; ADR 0007) |
| IOU-001 | Lend/borrow create IOU, not income/expense | 7.3 | | IP (built + tested) |
| IOU-002 | Partial/full repayment, no overpayment, status incl. overdue | 7.3, 27.5 | P0 | IP (no overdue dates yet) |
| IOU-003 | Forgive a loan, all or part; no money moves (user request, ADR 0016) | – | | IP (built + tested) |
| TXN-001 | Quick-add parsing (`25k`, `1,5 juta`, `Rp25.000`), multi-entry, never guess | 9 | | Parser done and tested (`quickentry.rs`). The typing bar was on Home in 0.6.x; the user replaced it with four add buttons in 0.7.0 (`AddSheet.kt`), so text entry of several entries is no longer reachable |
| TXN-002 | History: search/filter/group by date, duplicate, bookmark | 7.5, 14 | P1 | IP – built 0.5.0 (`HistoryTest`, `AppControllerTest`, `RealDataScreenshotTest`); device test pending |
| TXN-003 | Validation rules & duplicate-submission prevention | 8.3 | | IP (idempotency keys + validation) |
| RUL-001 | Rules: conditions, actions, priority, preview/test, undo, no silent creation | 10, 34 | P1 | IP (engine + storage; no UI) |
| OCR-001 | Local-only hybrid pipeline: import→OCR→Rust parse→draft | 20.2 | P0 | IP – built 0.4.0 (ADR 0009, ML Kit bundled + Rust `receipt`); device test pending |
| OCR-002 | Unknown merchants; aliases user-controlled | 20.2 | P0 | IP – merchant memory on accept; no alias management screen yet |
| OCR-003 | Evidence-linked review, confidence tiers, never auto-accept low confidence | 20.3-5 | P0 | IP – tiers + Check this + OCR text; one-tap only when all sure; no per-field image highlight yet |
| OCR-004 | Duplicate detection warns, never deletes | 7.2 | P0 | Done – same photo / same amount ±1 day (`ReceiptFlowTest`, `ReceiptRepositoryTest`) |
| OCR-005 | Drafts don't affect balances; accept atomic + idempotent | 20.3 | P0 | Done – `ReceiptRepositoryTest`, `ReceiptFlowTest` |
| OCR-006 | Failure/cancel/retry/manual entry preserve original | 7.2, 34 | P0 | Done (JVM) – interrupted reads requeue on start; device kill test pending |
| OCR-007 | Evaluation harness, frozen set, measured report | 20.6, 37.4 | P0 | IP – synthetic parser tests (11); no frozen photo set / accuracy report yet (needs consented receipts) |
| DB-001 | Room schema v1, UUIDs, indexes, versioned migrations preserving data | 19 | | IP (v3; v1→v3 and v2→v3 migration tests) |
| DB-002 | Failed/interrupted writes leave no partial records | 23.3, 27.12 | | IP (write transactions + rollback test) |
| BAK-001 | Full backup/restore with staging validation + safety backup | 22, 34 | P0 | IP – built 0.3.0 (ADR 0008); receipt photos 0.5.0 (ADR 0012, `PhotoBackupTest`); device test pending |
| BAK-002 | Optional password-encrypted backup; CSV clearly unencrypted | 34, 37.3 | P0 | IP – built 0.3.0 (AES-GCM/PBKDF2; CSV = entries only) |
| PRV-001 | No INTERNET use, analytics, SMS/notification access, uploads, PII logs | 21 | | IP (manifest gate passes on release APK; rest ongoing) |
| UI-001 | Design tokens/components from mockup (blocked by C1) | 35 | | B |
| UI-002 | 4-tab nav, header Settings, back/predictive-back, state preserved | 6 | | IP (device unverified) |
| UI-003 | Home, Inbox, IOU, Stats, Settings screens incl. empty/loading/error | 7 | | IP (real data, receipt Inbox 0.4.0) |
| UI-004 | Light/dark, reduced motion, large text, 48dp targets, TalkBack | 15-17, 16.3 | | NS |
| UI-005 | Per-screen visual QA vs reference | 35.4 | | IP (JVM renders inspected; device pending) |
| PERF-001 | Budgets measured (cold start, dashboard, search, OCR, frames) | 28, 37.5 | | NS |
| QA-001 | Journeys A–F pass | 25.3 | | NS |
