# Requirements matrix (PRD §37.1)

Compact index; PRD sections are canonical. Status: NS not started · IP in progress · V verified · B blocked. Evidence filled when work lands.
P = PRD §34 priority where stated (P0 reliability, P1, P2; blank = core scope).

| ID | Requirement | PRD § | P | Status |
|---|---|---|---|---|
| FIN-001 | Money as checked integer minor units + currency; no floats; rounding defined once | 8.3, 37.3 | | IP (checked Money/Currency + proptests in M1; rounding rule M3a) |
| FIN-002 | Safe-to-Spend = funds − obligations − reserve, negative shown, itemised breakdown | 5.2, 34 | P0 | NS |
| FIN-003 | Suggested daily spend, no divide-by-zero | 5.3 | | NS |
| FIN-004 | Transaction type effects table (9 types) | 8.1 | | NS |
| FIN-005 | Atomic transfers; combined balance unchanged; not expense/income | 12.3-4 | | NS |
| FIN-006 | Edit reverses prior effect; delete reversible w/ 5 s undo | 7.5, 23.2 | | NS |
| FIN-007 | Balances reproducible from ledger | 19.12 | | NS |
| FIN-008 | Period boundaries (month ends, leap, tz, billing cutoff) | 27.11 | P0 | NS |
| FIN-009 | Split: sum = total, no extra deductions, exact allocation | 11, 37.3 | | NS |
| FIN-010 | Credit card purchase/liability/bill payment/cycles | 13 | | NS |
| FIN-011 | Obligations & savings reserves (no double count) | 5.2, 19.7-8 | | NS |
| IOU-001 | Lend/borrow create IOU, not income/expense | 7.3 | | NS |
| IOU-002 | Partial/full repayment, no overpayment, status incl. overdue | 7.3, 27.5 | P0 | NS |
| TXN-001 | Quick-add parsing (`25k`, `1,5 juta`, `Rp25.000`), multi-entry, never guess | 9 | | NS |
| TXN-002 | History: search/filter/group by date, duplicate, bookmark | 7.5, 14 | P1 | NS |
| TXN-003 | Validation rules & duplicate-submission prevention | 8.3 | | NS |
| RUL-001 | Rules: conditions, actions, priority, preview/test, undo, no silent creation | 10, 34 | P1 | NS |
| OCR-001 | Local-only hybrid pipeline: import→OCR→Rust parse→draft | 20.2 | P0 | NS |
| OCR-002 | Unknown merchants; aliases user-controlled | 20.2 | P0 | NS |
| OCR-003 | Evidence-linked review, confidence tiers, never auto-accept low confidence | 20.3-5 | P0 | NS |
| OCR-004 | Duplicate detection warns, never deletes | 7.2 | P0 | NS |
| OCR-005 | Drafts don't affect balances; accept atomic + idempotent | 20.3 | P0 | NS |
| OCR-006 | Failure/cancel/retry/manual entry preserve original | 7.2, 34 | P0 | NS |
| OCR-007 | Evaluation harness, frozen set, measured report | 20.6, 37.4 | P0 | NS |
| DB-001 | Room schema v1, UUIDs, indexes, versioned migrations preserving data | 19 | | IP (v1 settings table + schema export done in M1; rest M3a) |
| DB-002 | Failed/interrupted writes leave no partial records | 23.3, 27.12 | | NS |
| BAK-001 | Full backup/restore with staging validation + safety backup | 22, 34 | P0 | NS |
| BAK-002 | Optional password-encrypted backup; CSV clearly unencrypted | 34, 37.3 | P0 | NS |
| PRV-001 | No INTERNET use, analytics, SMS/notification access, uploads, PII logs | 21 | | IP (manifest gate passes on release APK; rest ongoing) |
| UI-001 | Design tokens/components from mockup (blocked by C1) | 35 | | B |
| UI-002 | 4-tab nav, header Settings, back/predictive-back, state preserved | 6 | | NS |
| UI-003 | Home, Inbox, IOU, Stats, Settings screens incl. empty/loading/error | 7 | | NS |
| UI-004 | Light/dark, reduced motion, large text, 48dp targets, TalkBack | 15-17, 16.3 | | NS |
| UI-005 | Per-screen visual QA vs reference | 35.4 | | NS |
| PERF-001 | Budgets measured (cold start, dashboard, search, OCR, frames) | 28, 37.5 | | NS |
| QA-001 | Journeys A–F pass | 25.3 | | NS |
