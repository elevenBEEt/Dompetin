# Dompetin – Implementation status

Single progress record (PRD §31, §37.2). Only things actually run are marked as passed.

## M1 Foundation (approved)
Decisions in force: ADR 0001 (name), 0002 (planning decisions), 0003 (M1 toolchain). C2 (Safe to Spend leads Home) and C3 (accounts/bills/reserve replace limit inputs) were proposed and you said "do milestone 1" without objecting – treated as accepted for M2 unless you say otherwise.

### Done (evidence = command actually run in this sandbox, 2026-12-21)
| Item | Evidence |
|---|---|
| Rust workspace `finance` (checked `Money`/`Currency`), `dompetin_ffi` (UniFFI), `uniffi-bindgen` | `cargo test --workspace`: finance 8 passed (incl. 3 proptest properties), ffi 3 passed; `cargo clippy --workspace --all-targets -D warnings` clean (denies unwrap/expect/panic/unchecked arithmetic); `cargo fmt --check` clean |
| Native build for arm64-v8a, armeabi-v7a, x86_64 + Kotlin bindings | `scripts/build-native.sh release` → 3 `.so` (≈250–400 KB each) + generated `dompetin_ffi.kt` |
| Kotlin↔Rust round trip, typed errors, off-main-thread suspend API | `:core:bridge:testDebugUnitTest`: **5 tests, 0 failures** – real Rust via JNA, no mocks (incl. regression test for scale truncation bug found in review) |
| Room 3 schema v1 (`settings` table), exported schema `core/database/schemas/.../1.json` | KSP generated and exported the schema during build |
| App shell (Compose) wired to engine + database | `:app:assembleDebug` OK (APK 15 MB, debug), `:app:assembleRelease` OK (unsigned, R8-minified, **2.3 MB**) |
| `androidTest` compiles | `:core:database:assembleDebugAndroidTest` OK |
| Privacy gate: no INTERNET/SMS/notification-listener/microphone | `scripts/check-manifest.sh` OK on release APK |
| One-command check | `scripts/check.sh` → "ALL CHECKS PASSED (device/instrumented tests not executed)", exit 0 |

### Not verified (honest list)
- **Nothing has run on a device/emulator** (no `/dev/kvm`): the app shell launching, Room persistence on-device (instrumented test only compiled), JNA/UniFFI loading on-device, and **R8 release minification with JNA/UniFFI keep rules** (release APK builds, runtime behaviour unknown – needs a device run).
- The regression test for the scale bug was written together with the fix; I did not run it against the unfixed code.
- Context7 was used for UniFFI/Room 3/AGP 9 API facts; versions were read from Maven/crates.io. No third-party Claude plugins/skills were installed (the plugin catalog entries are community/privileged; Anthropic's `rust-analyzer-lsp` and `kotlin-lsp` exist if you want them).
- Migration v1→v2 is tested on the JVM only (Robolectric, real SQLite); no on-device MigrationTestHelper test yet.
- Debug `app-debug.apk` size is not a size metric (debug, all ABIs).

### Known issues / limits
| ID | Sev | Note |
|---|---|---|
| K1 | Med | Sandbox system Gradle 8.14 cannot build this project; always use `android/gradlew` (9.9.4). |
| K2 | Low | `receipt-parser` crate and `core:designsystem` intentionally not created yet (M4 / M2). |
| K3 | Low | UI is a plain diagnostic shell (not the design). Replaced in M2. |
| K4 | Info | No launcher icon yet (default). Part of M2 design system. |

### Next
M2 – design system + mock-data UI. Needs from you: nothing blocking (C1–C4/C6 decided; C2/C3 assumed). I will start with tokens + Home and show screenshots produced by JVM screenshot tests (device QA remains pending).

## M2 – UI with mock data (APPROVED by user; polish shipped as 0.1.2)
| Item | State | Evidence |
|---|---|---|
| `core:designsystem`: tokens, Inter, icons, primitives, segmented control, floating nav, bottom sheet, undo toast, motion (reduced-motion aware) | Built | `:core:designsystem:assembleDebug` |
| Screens: Home, Inbox (+empty state), Review sheet, Owed, Stats, Settings (**proposed, C8**) + shell | Built | `:app:assembleDebug` |
| Demo host `DemoActivity` + synthetic fixtures | Debug source set only | `app/src/debug`; release manifest/APK unaffected |
| JVM interaction tests (review→accept, accept→undo, Owed filter, Settings/theme) | 4/4 passed | `:app:testDebugUnitTest` |
| JVM screenshot renders (home, inbox, owed, stats, review × light/dark) | 10/10 rendered, **inspected by me** against `docs/design-reference/screenshots/` | `:app:recordRoborazziDebug` → `app/build/outputs/roborazzi/` |
| `scripts/check.sh` after UI work | ALL CHECKS PASSED (device tests not executed); release APK + privacy gate OK | run in this session |

**Visual QA is JVM-approximate (Robolectric), not device QA. Device QA pending.**

### Deviations / unverified (M2)
- Home hero is Safe-to-Spend-first (C2, decided) → differs from mockup by design. Mic dropped (C6). Header theme toggle replaced by Settings (C9).
- Nav glass is a near-opaque fallback (alpha .95; no backdrop blur in Compose, C11). Dark nav may show faint ghost text behind it.
- `switchOff` colour sampled approximately from the reference screenshot.
- Segmented control and nav keep designed visual size with 48dp hit targets.
- Contrast flagged, not changed (needs your call): tertiary text ≈3.3:1 on white; Transfer badge text on its tint is low.
- Not built: Stats history drawer, excluded-from-spending tiles, recipient-memory rules, CSV export, Safe-to-Spend itemisation (M3b). Limit/starting-balance editors intentionally dropped (C3).
- Split drawer is explanatory text only. Quick-add/Scan/Upload/Partial pay/Mark All Repaid are no-op callbacks in the demo host (wired in M5).
- Strings hard-coded English (no resources / id-en localisation yet). Nav badge not announced to TalkBack yet. Sheet drag-to-dismiss and reduced-motion not exercised.
- Release `MainActivity` is still the M1 diagnostic shell: the real UI is wired to data in M5.

### Found by user testing, fixed in 0.1.1
- Stats tabs only moved the highlight (selection was stored but never used) → now switch the breakdown (fixtures per tab). Verified: `InteractionTest.statsTabsSwitchTheBreakdown`, rendered `stats-spending-light.png`, `stats-owed-light.png`.
- Pill swipe (mockup `attachPillSwipe`) was not built → added for Home filter, Stats tabs, bottom nav. Verified in JVM touch tests; **feel on a real device unverified**. Direction follows the mockup (swipe right = next), which is the opposite of the usual convention – tell me if you want it flipped.
- Two identical launcher icons (debug listed MainActivity + DemoActivity) → one entry.
- Breakdown colours use the app tones, not the mockup's per-tab palettes (income/owed variants) – small deviation.

### Mockup interactions still not built (audit of mockup JS)
Stats history drawer (search, show more), Settings-style editors for balance/limit (dropped, C3), recipient-memory rules, CSV export, theme circle-reveal animation, quick-add chip suggestions/live preview, split rows add/remove in the review sheet, voice (dropped), Simulate/Reset Demo (never ship). Real data behind every tab = M3/M5.

### Approved by user
Settings screen, Inbox empty state, contrast fixes (see UI_SPEC "Contrast fixes"; amber/green text still below 4.5:1, flagged), launcher icon, M2. Release pipeline: GitHub Actions → `dompetin-<version>-debug.apk` (see docs/RELEASING.md); v0.1.1 built and published by CI (run passed); not yet verified that an update installs over it.

### (was) Needs your approval (C8)
Settings screen (Appearance, Privacy statement, Version) and the Inbox empty state were designed in mockup style by me.

### Next
### M3a – financial engine: implemented, awaiting approval
Rust `finance` ledger (balances, eligible total, net spending, post plan, idempotency, validation), UniFFI bridge,
Room schema v2 (accounts, categories, transactions; auto-migration 1→2), `LedgerRepository`. Rules: ADR 0006 (pending approval).
Tests run: `cargo test --workspace` (finance 10 unit + 17 integration incl. 5 property tests; ffi 5), clippy `-D warnings`,
bridge JVM 8, database JVM 12 (real SQLite via Robolectric + real Rust via JNA, incl. overflow rollback and v1→v2 migration),
`scripts/check.sh` ALL CHECKS PASSED. Host benchmark: recompute of 10k transactions ≈0.45 ms release (not a phone measurement; FFI marshalling cost unmeasured).
Not done / unverified: on-device runs, UI wiring (M5), IOU/splits/Safe-to-Spend/quick-add/rules (M3b).
Approved by user ("Yeah, do it").

## M3b + real UI wiring – built, shipped as 0.2.0 (awaiting your test on the phone)
Built under the user's blanket approval; rules in ADR 0007.
| Item | State | Evidence |
|---|---|---|
| Rust: IOU (per person, no overpayment), Safe to Spend + breakdown + daily, quick-add parser, splits (largest remainder), category rules, calendar/periods, monthly due dates, card cycle, money formatting, period report, daily average / percent helpers | Built | `cargo test --workspace`: finance unit 37, integration 28 (1 ignored benchmark), ffi 6 – passed; clippy `-D warnings` clean |
| Room v3 (bills/obligations, rules, counterparty, transaction date) with auto-migration from v1 and v2 | Built | `MigrationFromV1Test` 2/2 (v1→v3, v2→v3) |
| `LedgerRepository`: bills (add/pay/undo/remove), IOU repay check, restore (undo delete), settings (reserve, period), rules, dashboard, period report | Built | `LedgerRepositoryTest` 16/16 (real SQLite + real Rust) |
| `AppController` + real `MainActivity`: Home, Owed, Stats, Settings (accounts, bills, reserve, period), entry/detail/repay/account/bill sheets, undo | Built | `AppControllerTest` 7/7, `RealDataScreenshotTest` 12/12, `InteractionTest` 8/8, `ScreenshotTest` 13/13 |
| Full gate | ALL CHECKS PASSED (device tests not executed) | `scripts/check.sh`, 2026-12-21 |

Visual QA (JVM renders, inspected by me): real-home light, breakdown dark, owed, stats, settings, entry light, lent dark,
detail, repay, account, first run. Fixed after inspection: single-word names now give one initial ("B", as the mockup);
settings account rows compacted (switch + label + Archive on one line); account/bill sheet switches got visible labels;
empty activity no longer mentions scanning. Device QA pending.

### Deviations (logged)
- No OCR in this build: Scan/Upload hidden, Inbox explains it (OCR is M4).
- IOU table derived from the ledger instead of the §19.5 stored "remaining" (ADR 0007). Savings reserve is one amount, not §19.8 goals.
- Real app is the only launcher in debug too; demo via adb only.
- Stats period chips scroll horizontally at default font size ("This year" partly off-screen until scrolled).
- Five-option type control in the entry sheet is tight at large font scale (unverified on device).

### Not built yet (PRD gaps)
Receipt OCR + Inbox drafts (M4), history search/bookmarks, rules UI
(engine done), custom stats period and history drawer, split editor UI (engine done), credit-card cycle UI (engine done),
overdue IOU dates, localisation (id-en), perf measurements on a phone.

### Unverified
Everything on a real device: install as an update over 0.1.3 (same signing key expected), real time zone, TalkBack, large fonts.

## Backup, restore, CSV – built, shipped as 0.3.0 (local debug build, awaiting your test)
Rules in ADR 0008.
| Item | State | Evidence |
|---|---|---|
| `.dompetin` format (gzip JSON, SHA-256; optional AES-256-GCM + PBKDF2 310k), validation, safety copy (keep 3), atomic replace + Rust ledger check | Built | `BackupTest` 8/8 (round trip, wrong/needed password, damaged/foreign file unchanged, engine-rejected restore rolls back, broken refs and newer schema rejected, safety copy rotation, CSV, deterministic) |
| Controller: back up, check (preview / password), restore, CSV, error sentences, "Last backup" | Built | `AppControllerTest` 10/10 |
| Settings "Backup" card, Back up / Restore password / Restore confirm sheets, system file picker | Built | `RealDataScreenshotTest` 16/16; renders inspected: settings-full, backup, restore-password, restore-confirm |

Gaps: no receipt images in backups yet (none exist), no button to restore the automatic safety copy, CSV is entries
only (no filtered/account/IOU exports). Unverified on device: the file picker, Google Drive as target, large files.

### 0.3.1 – backup folder, daily automatic backup, saved password (user request)
| Item | State | Evidence |
|---|---|---|
| Choose folder once, Back up now into it, daily auto backup on leaving the app if changed, keep 7, restore list, saved password (AndroidKeyStore) | Built | `AppControllerTest` 13/13 (folder + saved password + restore from folder, saved password mismatch asks, once a day and only when changed, keep 7 and never other files, auto off, failure shown) |
| Settings Backup card (folder, daily switch, password), password sheet, restore list | Built | `RealDataScreenshotTest` 18/18; renders inspected: settings-backup-on, backup-password, restore-list |

Unverified on device (no emulator): the folder picker and persisted permission (incl. Google Drive), AndroidKeyStore
sealing (Robolectric has no keystore, tests use an in-memory place), backup on leaving the app before Android kills it.

## M4 Receipt scanning – built, shipped as 0.4.0 (local debug build, awaiting your test)
Rules in ADR 0009.
| Item | State | Evidence |
|---|---|---|
| Rust `receipt` parser (merchant, total, date with ambiguity, subtotal/tax/cash/change, hints, tiers, warnings) + FFI | Built | `cargo test --workspace` (receipt 11, ffi 7 incl. boundary test); clippy clean |
| Room v4: `receipts`, `merchant_aliases` (AutoMigration 3→4), backup includes both | Built | `MigrationFromV1Test` 4/4, `BackupTest` 10/10, `ReceiptRepositoryTest` 11/11 |
| Storage (size/type/space checks, SHA-256), ML Kit OCR (bounded decode, EXIF), background queue, requeue on start | Built | `ReceiptFlowTest` 6/6 with fake OCR/files; real ML Kit unverified (needs a device) |
| Inbox cards, one-tap Accept when sure, review sheet (Check this, warnings, duplicate, zoom, OCR text), Retry, Discard, undo | Built | `ReceiptFlowTest`; renders inspected: real-receipt-inbox, real-receipt-inbox-empty (dark), real-receipt-review |
| Camera (system app + FileProvider, no CAMERA permission), photo picker | Built | Unverified on device |
| Manifest: ML Kit INTERNET / NETWORK_STATE / datatransport service removed | Built | merged manifest inspected; `scripts/check-manifest.sh` on the APK |

Deviations: receipts post as Expense only (no split/transfer from a receipt yet); the photo isn't highlighted per field
(OCR text listed instead); Inbox filters (All / Needs Review / IOU / Transfer) not built; photos not in backups.
Visual QA vs mockup: Inbox card follows the mockup card; the review sheet is a new screen in mockup style (pending your look).

### 0.4.1 – screenshots (user report: Upload showed only camera photos)
Upload uses the system file browser (`OpenDocument`, `image/*`) instead of the photo picker. New share target
(`SEND` / `SEND_MULTIPLE`, `image/*`, content URIs only, max 10, `singleTask`). Evidence: `ShareTargetTest` 2/2; app
suite 63/63. Unverified on device: the file browser on your phone, sharing from GoPay/Tokopedia/Gallery.

### 0.4.2 – Upload started in the backup folder (user report)
`ReceiptCamera.PickImage` sets `EXTRA_INITIAL_URI` to Pictures/Screenshots (or DCIM/Screenshots, Pictures, DCIM).
Evidence: `PickImageTest` 1/1, app suite 64/64. Unverified on device: that the phone's file browser honours the start folder.

### 0.4.3 – camera or gallery, like QRIS scanners (user request with bank-app screenshots)
Scan opens "Add a receipt" (Take a photo / Choose from gallery). Gallery and Upload use `GET_CONTENT image/*`, so the
phone shows its own Gallery/Files chooser. `PickImage` (OpenDocument + start folder) removed. Evidence: `InteractionTest`
9/9 (scan → sheet → gallery starts GET_CONTENT image/*), app suite 65/65; render inspected: real-add-receipt. The
sheet is a new screen in mockup style (visual QA pending on device).

### 0.4.4 – receipt reader v2: bank / e-wallet e-receipts (user report "It's not good.")
Reproduced on a synthetic copy of a bank QRIS layout: shop "Bca", amount = the account number on the "Dari" row.
Parser v2 (`PARSER_VERSION = 2`): an `Identifier` label (PAN, terminal, ref, rekening, dari, ID…) keeps ID rows out of
totals; admin-fee rows are ignored; with no total line, an amount marked "Rp"/"IDR" wins (one distinct amount →
Medium, no warning) and bare runs of 8+ digits never count; the shop comes from labelled rows ("Pembayaran ke",
"Penerima", "Ke", "Merchant"; generic labels need a colon or a separate OCR block), and bank/app header names are
skipped. Evidence: `cargo test --workspace` (receipt 14 incl. 3 new synthetic e-receipt tests, ffi 7, finance 37 + 28),
`cargo clippy --workspace --all-targets -D warnings` clean; Gradle app 65, bridge 9, database 39, designsystem 2, all
pass; debug APK 0.4.4 / 13 checked with aapt2 + manifest gate. Not verified on real phone OCR output yet.

### 0.4.5 – reader scored on real receipts (CORD v2), parser v3
User asked for testing on real data. `tools/receipt-eval/run.sh` downloads CORD v2 (200 public Indonesian receipt
photos, CC-BY-4.0; kept outside the repo, never committed) and scores the total field (CORD masks shop and date).
| Input | Before (v2) | After (v3) | Wrong but not flagged |
|---|---|---|---|
| CORD annotated words (real layouts, clean text) | 176/193 (91%) | 188/193 (97.4%) | 2 |
| CORD photos → Tesseract 5 OCR (noisy) | 50/193 (26%) | 55/193 (28.5%) | 19 → 12 |
Tesseract got the true total into its text on only 61/193 photos, so that row is bounded by Tesseract, not the
parser; ML Kit (used on the phone) can't run here, so **phone OCR accuracy is still unmeasured**. Fixes: skew-aware
row grouping (median label→value slope), one-word GRANDTOTAL/CHANGED, group subtotals and quantity rows ignored,
subtotal-only bills, a "Grand Total" amount on the card line below, OCR-split thousands rejoined, card last digits
never an amount, totals under Rp 1.000 Low. Evidence: `cargo test --workspace` (receipt 21: 1 unit + 20, ffi 7,
finance 37 + 28), clippy clean; the tilted-photo test fails on v2 (picks Rp 100.000) and passes on v3; Gradle app 65,
bridge 9, database 39, designsystem 2 pass; APK 0.4.5 / 14 aapt2 + manifest gate OK.

### 0.4.6 – trained total scorer, parser v4 (ADR 0010)
Test split, scored once after the model was committed (a173309), `tools/receipt-model/run.sh --score`:

| Source | Receipts | Right: rules → model | Wrong, not flagged: rules → model |
|---|---|---|---|
| CORD, annotated text | 95 | 93 → 95 | 0 → 0 |
| CORD photos, Tesseract | 95 | 27 → 30 | 8 → 3 |
| SROIE, annotated text | 361 | 253 → 331 | 3 → 0 |
| SROIE photos, Tesseract | 361 | 171 → 244 | 11 → 8 |
| Generated e-receipts, unseen layouts | 450 | 443 → 444 | 2 → 2 |
| **All** | 1,362 | 987 (72.5%) → 1,144 (84.0%) | 24 → 13 |

Right and not flagged: 553 → 548. Limits of these numbers: ADR 0010. Tests proven by breaking the code: model off,
tree branch flipped, each guard removed; every one fails a test. Not caught: `<` for `<=` at a tree branch (cut-offs
lie between observed values). Shop and date still use rules. On-device accuracy: **unverified**.
`scripts/check.sh` passes: Rust ffi 7, finance 37 + 28 (1 ignored), receipt 4 + 23; Gradle app 65, bridge 9, database 39,
designsystem 2. APK 0.4.6 / 15 aapt2 + manifest gate OK. Native library (arm64) 615 KB → 745 KB. Retraining reproduces
the committed model exactly.

### 0.4.7 – trained shop scorer, better total, evidence-based dates, parser v5 (ADR 0010 update)
Test split, scored once after the models were committed (7eb9451). Rules → app; "hidden" = wrong and not flagged.

| Text from | Total right | hidden | Shop right | hidden | Date right* | hidden |
|---|---|---|---|---|---|---|
| CORD annotated (95) | 97.9 → 100.0% | 0 → 0 | – | – | – | – |
| CORD photos, RapidOCR | 85.3 → 89.5% | 1 → 0 | – | – | – | – |
| CORD photos, Tesseract | 28.4 → 31.6% | 8 → 1 | – | – | – | – |
| SROIE annotated (361) | 70.1 → 98.3% | 3 → 0 | 60.1 → 90.0% | 129 → 9 | 64.2 → 98.3% | 3 → 4 |
| SROIE photos, RapidOCR | 62.6 → 93.1% | 13 → 5 | 57.9 → 84.5% | 141 → 22 | 59.2 → 89.9% | 2 → 3 |
| SROIE photos, Tesseract | 47.4 → 77.0% | 11 → 8 | 40.2 → 76.2% | 187 → 25 | 50.0 → 71.5% | 9 → 20 |
| E-receipts, clean | 99.7 → 100.0% | 0 → 0 | 99.5 → 99.5% | 0 → 0 | 98.0 → 99.7% | 0 → 0 |
| E-receipts, hard | 85.0 → 98.3% | 10 → 2 | 99.0 → 97.5% | 1 → 1 | 94.0 → 97.3% | 0 → 0 |
| **All** | 71.4 → 90.1% | 46 → 16 | 65.3 → 87.6% | 458 → 57 | 71.5 → 90.9% | 14 → 27 |

\* SROIE dates scored with Indonesian evidence added. Right and not flagged: total 733 → 722, shop 963 → 1,228, date
1,197 → 1,521. Tests proven by breaking the code in 13 places; the two gaps found got their own tests, then all were
caught. Retraining gives identical files. On-device accuracy with ML Kit: **unverified**.
`scripts/check.sh` passed: Rust ffi 7, finance 37 + 28 (1 ignored), receipt 6 + 33; Gradle bridge 9. APK 0.4.7 / 16 aapt2 +
manifest gate OK. **Correction (found while building 0.4.8):** the app, database and design tests were reported as passed
but had not been run: check.sh only built them, and old result files were counted. One app test failed on 0.4.7: a clear
receipt lost its quick accept button because the shop model was unsure. Balances were not affected. check.sh runs them now.

### 0.4.8 – every photo read twice, parser v6 (ADR 0011)
- Original and a cleaned copy (OpenCV, on the phone) are parsed separately and compared per field. Measurements: ADR 0011.
- Big photos are scaled to 2,560 px instead of being halved until they fit.
- `scripts/check.sh` passed: Rust ffi 7, finance 37 + 28 (1 ignored), receipt 6 + 33 + 9; Gradle app 68, bridge 10,
  database 39, designsystem 2, no failures. APK 0.4.8 / 17: manifest gate OK, photo library present for all three ABIs.
- Unverified: ML Kit's gain, reading time and memory on a real phone.
- Next: shop model is too unsure about Indonesian shop headers (no quick accept on some clear receipts); learned chooser.

### 0.4.9 – Indonesian shop names, better pick between the two copies, parser v7 (ADR 0010, 0011 updates)
- `scripts/check.sh` passed on 16aefe1: Rust ffi 7, finance 37 + 28 (1 ignored), receipt 6 + 35 + 10; Gradle {'app': 69, 'bad': 0, 'database': 39, 'designsystem': 2, 'bridge': 10}.
- Six deliberate breaks of the new code were all caught by tests. APK 0.4.9 / 18: manifest gate OK.
- Unverified: everything on a real phone (ML Kit's text, time, memory).
- Next for shops: names over two lines; fewer sure mistakes on names never seen; real Indonesian receipts to test on.

### 0.5.0 – history, duplicate, bookmarks, dated entries, receipt photos in backups (ADR 0012, Room v5)
- `scripts/check.sh` passed: Rust ffi 7, finance 37 + 30 (1 ignored), receipt 6 + 35 + 10; Gradle app 91, database 48,
  bridge 10, designsystem 2, no failures. APK 0.5.0 / 19: manifest gate OK.
- Nine deliberate breaks of the new code (engine totals, day edge, bookmark follow, photo hash check, bookmark validation,
  half-written photo, safety-copy photos, first backup after updating, duplicate posting twice) each failed a test.
- Bug found by a new test and fixed: with two receipts of the same photo, the older discard could delete the photo from the
  folder while a kept backup still needed it.
- History search over 10,000 entries: p50 77 ms, max 111 ms on the build machine (JVM). PRD's 300 ms on a phone: unverified.
- Visual: JVM renders inspected (history light, filters dark, details, entry with bookmark, settings); deviations in UI_SPEC.
- Unverified: everything on a real phone, above all photo backup with real folder apps (Downloads, Drive).

### 0.5.1 – fixes from the user's first look at 0.5.0
- History defaulted to the Stats period, so an older receipt that lowered the balance showed as 0 entries: now all time.
- Dates outside this year show the year. "1 items" fixed.
- Bold text was thin on the phone: fixed font files (ADR 0004 update). **To be confirmed on the phone.**
- New tests `anOldEntryIsInHistoryAndShowsItsYear` and `FontFilesTest` failed before the fix.

### 0.5.2 – receipt date from the phone (user's decision, changes PRD §20.2 for the date)
- User on 0.5.1: bold text confirmed on the phone. "I think the date should just take on from your phone clock and date."
- Date = day of the scan (not of accepting). A clearly read printed date on another day is offered as a button, never applied
  by itself. Date no longer blocks quick accept or shows warnings. Duplicate check looks around both days.
- `scripts/check.sh` passed: Rust ffi 7, finance 37 + 30 (1 ignored), receipt 6 + 35 + 10; app 96, database 48, bridge 10,
  designsystem 3. New tests failed when the scan day, printed-date filter, duplicate days and date warnings were broken.
  Review sheet render inspected (light). Phone: unverified.

### 0.6.0 – polish: motion, quick add, clearer screens (asked for by the user)
- Causes of the stutter found by reading the code: thumbs, progress bars and switches composed on every frame; the sheet was
  composed again on every keyboard frame and emptied before it slid away; whole screens cross-faded with all rows; the default
  press feedback was a dark square; and the APKs were debuggable, which Android runs much slower. All changed.
- New build type `preview`: debug's id and key, not debuggable, not shrunk. This is what the user now gets.
- Quick add: Rust `parse_entries` (several entries, transfer, lent/borrowed, person, account, category hint, eight kinds of
  "unclear"); preview, save-all-or-none, idempotent, Undo.
- `scripts/check.sh` passed: Rust ffi 7, finance 43 + 32 (1 ignored), receipt 6 + 35 + 10; Gradle app 109 (0 failed), database 48 (0 failed), bridge 10 (0 failed), designsystem 8 (0 failed). Manifest gate OK on release and preview.
- Deliberate breaks, each caught by a test: thumb, nav, progress and switch composing per frame; default press feedback;
  sheet emptied on close; saving quick entries one by one; guessing a transfer's source; shifting chart colours; comma
  splitting, small amounts, two amounts, unclear loans, an account name in the middle of a note.
- Not caught by a test, only by reading: keyboard resizing of the sheet, and scroll position kept per screen.
- Renders inspected: home (light, dark, full, large text, empty), first run, quick add (examples, two, unclear, saved), stats
  (light, dark, empty), owed, new entry, duplicate, history, settings. Deviations from the mockup: UI_SPEC.
- Unverified: smoothness on a phone (nothing here can measure it), keyboard behaviour, the preview build starting on a phone.

### 0.6.1 – quick add asks "How much?" (asked for by the user)
- An entry typed without an amount gets an amount box in its own preview row; Done moves there, Done again saves. The answer
  goes through the same Rust reader, belongs to one entry (place + text), and small or unreadable numbers are asked about.
- `scripts/check.sh` passed: Gradle app 111 (0 failed), database 48 (0 failed), bridge 10 (0 failed), designsystem 8 (0 failed); Rust unchanged since 0.6.0 and passing. Manifest gate OK.
- New tests `quickAddAsksHowMuchWhenOnlyTheLabelIsTyped` and `quickAddAsksHowMuch`; three deliberate breaks each failed a test (answer
  matched by place only, small-amount warning dropped, focus not moved). Light renders inspected.
- Unverified: the number keyboard and focus on a real phone.

### 0.6.2 – slimmer quick add with names used before (asked for by the user)
- The list of examples is gone; one short hint at a time sits inside the empty box, and a thin green edge shows it is active.
- One row of names logged before. Tap one: kind, category and account come back as they were last time (an edit counts as
  the last time) and only the amount is asked. Typing filters. Order: most used in the last 90 days; older ones are only
  found by typing. Nothing extra is stored: names are read from the entries, so deleting an entry forgets its name.
- Order of trust: what the text says ("+", an account) > the user's category rule > last time > a guess from the words.
- Names that read as an amount ("Toko 88") or as an unclear loan ("Budi pinjam") are not offered.
- `scripts/check.sh` passed: Gradle app 116 (0 failed), database 48 (0 failed), bridge 10 (0 failed), designsystem 8 (0 failed); Rust unchanged since 0.6.0 and passing. Manifest gate OK.
- Deliberate breaks, each caught by a test: "+" ignored, a typed account ignored, category not remembered, first instead of
  last use, order by use, deleted entries kept, amount not focused after a tap, a hint that saves the wrong thing, the two
  checks on offered names. Renders inspected (light: open, names, amount asked; dark: preview).
- Unverified: on a real phone.

### 0.7.0 – four add buttons instead of the typing bar (user's decision)
- The user found the bar confusing: it assumed spending and other kinds needed special words. Home now has Spent, Got, Lend
  and Transfer; each opens one short sheet (`AddSheet.kt`): amount, name, Save. Names used before are offered per kind.
  Category, account and day are filled in and shown in one line; "Change" opens them. What is changed by hand is kept.
- Given up knowingly, told to the user first: several entries in one line, and typing the kind or account as words. The Rust
  reader (`quickentry.rs`) stays, tested, and still supplies the category guess and the missing-zeros warning.
- An amount under Rp 1.000 without k/rb gets a warning but can be saved (the bar refused it).
- Edit and Duplicate keep the full form.
- `scripts/check.sh` passed: Gradle app 114 (0 failed), database 48 (0 failed), bridge 10 (0 failed), designsystem 8 (0 failed); Rust unchanged since 0.6.0 and passing. Manifest gate OK.
- Nine deliberate breaks, each caught by a test: income memory leaking into spending, one person becoming two, a remembered
  account becoming the usual one, no zeros warning, a hand-picked category overwritten, the remembered account ignored, names of
  the wrong kind offered, Undo losing the entry, a transfer target guessed. Not tested: Save waiting for a name's defaults.
- Renders inspected: home, Got (empty, filled), Spent (dark, opened), Lend, Transfer, nothing logged.
- Unverified: on a real phone, above all that the number keyboard opens by itself and doesn't hide Save.

### 0.8.0 – Indonesian, dots while typing, clearer words, animations (2026-12-22)
- Ran: `scripts/check.sh` → ALL CHECKS PASSED; app 131, database 48, bridge 10, designsystem 13 tests, 0 failures.
  APK 0.8.0/26, not debuggable, local key 362aaa44…, no permissions beyond Android's own receiver one.
- `nothingStaysEnglishInIndonesian` reads every screen and sheet in both languages; `everyLabelFits…` measures every label at
  360dp in both languages at 1.0× and 1.3× text. The latter failed on the old layouts (e.g. the time cut off in activity rows).
- 15 deliberate breaks, 14 caught. One (no refresh after a language change) got past the first version of its test, which was
  then fixed and shown to fail. Not caught: Android's old code "in" for Indonesian, because the JVM here already reports "id".
- Not covered by a test: the tab slide, rolling totals, ring sweep, scan line and press effect (code only).
- Renders inspected: Home, add sheets, Loans, Stats, Settings, edit, receipt review; Indonesian also with large text.
- Unverified: smoothness on a real phone, and whether the Indonesian wording sounds natural.

### 0.10.0 – Money-in and money-out receipts (2026-12-31)
Asked for and approved by the user; design: `docs/superpowers/specs/2026-12-31-money-receipts-design.md`.
- Rust `receipt::money_movement` (direction, fee, cash in/out; `PARSER_VERSION` 8), worked out from stored rows, so no
  migration. `ReceiptRepository.accept` posts the fee in the same transaction. Loans and repayments use the typed-entry
  ledger kinds.
- Public-data check (22,868 distinct OCR readings: CORD, SROIE and generated app screens): the only ones taken for a
  movement are the 417 generated transfer readings (none missed). The first run also took 129 Mandiri QRIS payments for
  transfers; a printed NMID now rules that out. No real transfer proof has been tried.
- One older parser test changed on purpose: with the fee printed, the amount is now what was sent, not sent + fee.
- Tests: `money.rs`, `ReceiptFlowTest` (movements), `MovementReviewTest`; renders inspected (light, dark, large text).
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (203 app tests). Not run on a device or emulator.

### 0.9.9 – Share and Back fixes (2026-12-31)
- Sharing one picture did nothing since 0.4.1: the action was cleared before it was read. Back with a receipt or the
  camera/gallery choice open first changed tab underneath: the screen-level handlers were registered after the sheets'.
- Tests `SharedImagesTest` and `BackTest`, seen failing on the old code for those reasons. `PhotoBackupTest` read `.tmp`
  files while they were renamed (failed once); it now reads finished photos and checks none are left half-written.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (184 app tests). Not run on a device or emulator.

### 0.9.8 – Smaller, same behaviour (2026-12-30)
- arm64 `preview` APK 25.6 MB → 16.9 MB: R8 and resource shrinking on (names kept), library texts limited to `en` and `in`,
  Kotlin metadata files left out, photo library built with LTO + `--icf=safe`. Measured and rejected: renaming (17 KB),
  Rust `opt-level=z` (22 KB), compressing native libraries (smaller download, but takes more room once installed).
- Photo library: old and new gave identical pixels on 24 real receipt photos (x86_64 on the emulator; arm64 not run). Same
  speed within noise.
- Emulator (Android 11, x86_64, software mode, no screenshots), shrunk build: account, expense, income, loan, forgive,
  second account, transfer, three synthetic receipts read with the same shop and amounts as the unshrunk build, one saved,
  Stats, Settings, Indonesian, bill, all three widgets (in a test widget host) and an expense added from one. Balances
  matched hand sums; no class, method or native-link errors in the log.
- **Not run:** backup, restore and CSV export (the emulator has no file picker), camera scan, arm64, a real phone.
- Found, not fixed (also in the unshrunk build): with a receipt review open, the first Back changes tab behind the sheet and
  only the second closes it (the tab `BackHandler` in `DompetinShell` ignores `receiptId`).

### 0.9.7 – One APK per processor (2026-12-30)
- arm64 build 51.7 MB → 25.6 MB. Shrinking the test build (→ 18.3 MB) is **not** switched on.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 176, database 53, bridge 10, designsystem 18).
- Emulator (Android 11, x86_64, software mode, no screenshots), unshrunk build: account, expense, loan, restart, three synthetic
  receipts read. Shrunk build: the same screens up to Receipts, then **every receipt failed**: the shrinker had removed the
  constructors of ML Kit's registrars. This applies to `release` too, which never ran on a device. Rule added; the three
  constructors are present in the rebuilt APK, but receipt reading in a shrunk build is **not yet verified at runtime**.
- Also fixed for shrunk builds: receipt warnings were stored under class names; the words are now written out (test added,
  failed with a wrong word).
- Found, not fixed: sharing **one** image to the app does nothing. `handleShare` clears `intent.action` before `sharedUris` reads it
  (since 0.4.1). Confirmed with a throwaway Robolectric probe.
- Parser on receipts it was never trained or tuned on (WildReceipt, annotated text, not phone OCR; never committed): total right
  82.0% (rules alone 67.0%), 0.2% wrong and unflagged; shop right 58.4% (rules alone 66.1%), 8.1% wrong and unflagged; unambiguous
  dates 80.6%; all 419 ambiguous dates left empty. Same method: CORD test total 100%, SROIE test total 98.3%, shop 89.2%. So the
  shop model is fitted to the receipts it knows. Nothing was retuned.

### 0.9.6 – Forgive button on its own row (2026-12-30)
- The user wanted it apart from the payment buttons.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 176, database 52, bridge 10, designsystem 18).
- The run before it failed once: `bookmarkFillsANewEntry`, "Connection pool is closed". `RealDataScreenshotTest` closed the database
  without waiting for cancelled background work; it waits now. Not reproduced on its own, so the cause is our reading of the error.
- The new layout test failed on the 0.9.5 one-row screen. Renders inspected: English, and Indonesian with large text, both dark.
- Not tested: a real phone.

### 0.9.5 – Forgive button placed properly (2026-12-30)
- Reported on the phone: the button floated alone under the other two.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 177, database 52, bridge 10, designsystem 18).
- New layout tests: one row on the phone's width and on 360 dp; its own full-width row with 1.3x text. The first failed on the 0.9.4 layout.
- Renders inspected: English, Indonesian, Indonesian with large text, all dark. Not tested: a real phone.

### 0.9.4 – Forgive a loan (2026-12-30)
- Asked for by the user. New kinds `LoanForgiven` / `DebtForgiven` in Rust, `check_loan_change`, `ForgiveSheet` (ADR 0016).
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 174, database 52, bridge 10, designsystem 18; finance 44 + 38).
- 15 deliberate breaks (11 in Rust, 4 in Kotlin), each caught. New property test: no order of lending, paying back, forgiving and
  deleting leaves a debt below zero.
- Bug found on the way, not reported by the user: deleting a borrowed amount that was already paid back stopped the screens from updating.
- Renders inspected: Loans in light, dark and Indonesian with large text; the sheet for all, for a part and in Indonesian; the Undo message.
- Not tested: a real phone. The Indonesian word "Ikhlaskan" is our choice, not confirmed by the user.

### 0.9.3 – See-through widget and text colour (2026-12-23)
- Asked for by the user: an adjustable widget background. New: `DompetinSlider`, `SampleWallpaper`, `WidgetPreview`, themed widget layouts.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 165, database 49, bridge 10, designsystem 18). The run before it failed one test: it
  looked for the only "Dark" button in Settings and there are two now; the test was changed, and also checks that the widget is left alone.
- 9 deliberate breaks in the new code, each caught. A drag on the real slider in Settings is checked against all three placed widgets.
- Solid widget compared with the 0.9.2 renders before the bars and soft edges were changed: at most 2 of 255 steps apart. Afterwards only
  looked at by eye; the bars' edges differ slightly.
- Widget tests also run once on Android 8, 11 and 12 (Robolectric, not kept in the suite). On 8 and 11 one thing differs: with Auto the
  small grey words stay grey on a see-through widget (ADR 0014, Limits).
- Renders inspected: 24 combinations of wallpaper, text colour and slider; Settings in light, dark and Indonesian.
- Not tested: a real phone. Whether a Redmi Home screen with an icon theme draws something of its own behind the widget is unknown.

### 0.9.2 – New icon and launch animation (2026-12-23)
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 155, database 49, bridge 10, designsystem 13).
- Merged from `launch-animation` (made in another session). Uses the system launch screen, so no new dependency.
- Frames and icon inspected as our own drawing of the XML, not a recording. No automatic test covers the animation.
- On the user's phone (Redmi with a Nothing-style icon theme): 0.9.1 widget shows amounts and accounts. The theme redraws the icon as an
  outline; leaving out the monochrome layer or making the D green didn't change that. Icon kept white on black.
- The user approved the merge after trying it; scanning from the widget was not specifically confirmed.
- `icon-widget` branch: a widget that looks like the icon, stopped by the user, unfinished, not merged.

### 0.9.1 – Widget forms over the Home screen, three widgets (2026-12-22)
- Reported on the phone: a tall widget with only six buttons. That is what 0.9.0 drew when it had no amounts (no account yet, amounts
  hidden, or app not run yet). Which of these it was on that phone is not confirmed. It now says what is missing.
- New: `QuickActivity`, `AccountsWidget`, `ButtonsWidget`, `widget_start.xml`.
- Ran: `scripts/check.sh` → ALL CHECKS PASSED (app 155, database 49, bridge 10, designsystem 13).
- `QuickAddWidgetTest`: widgets now drawn after a parcel round trip; new tests for the floating form (save, cancel, gallery, leaving
  the gallery, rotation), Buttons only, the no-account text, and the app refreshing an old widget. Each new test failed on code broken on purpose.
- Renders inspected: the widgets, and the expense, scan and reading forms (`real-over-home-*.png`).
- Not tested: a real phone, the real camera from the floating form, the phone's own widget list. No Undo after saving from the widget.

### 0.9.0 – Home screen widget (2026-12-22)
- Ran: `scripts/check.sh` → ALL CHECKS PASSED. Drawn at 55+ sizes in both languages, with large text and very long amounts; any cut, squeezed
  or overlapping part fails the test. 22 deliberate breaks, each caught (one only after a missing height was added to the test).
  Renders inspected: light, dark, tall, smallest, buttons only.
- Unverified: on a real phone and launcher, including the opening animation.

### 0.8.1 – "You can spend" explains itself (2026-12-22)
- Ran: `scripts/check.sh` → ALL CHECKS PASSED. Three deliberate breaks (debts counted as bills, shortage ignored, the hint opening
  the wrong form), each caught. Renders inspected: no bills, one bill, short, Indonesian.
- Voice through Gemini/Google Assistant looked into, not built: calling an app's functions (AppFunctions, Android 16+) needs
  Google's Connected Apps developer preview; Assistant custom phrases support only en-US (developer.android.com, 2026-12-22).
- Unverified: on a real phone.
