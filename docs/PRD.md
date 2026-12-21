# SafeSpend
## Product Requirements Document (PRD)

**Version:** 1.3 — Native Android / hybrid receipt recognition / engineering quality framework  
**Product type:** Personal finance and receipt management application  
**Platform:** Native Android application (APK/AAB); no web app or WebView UI  
**Architecture:** Local-first, offline-first  
**Design language:** Paper & Ink — Soft Editorial Tactile  
**Development scope:** Full-stack implementation, including frontend, backend logic, database, testing, and deployment.

---

# 1. Product Vision

SafeSpend is a private, lightweight personal finance application designed to make everyday money tracking effortless.

Unlike traditional budgeting applications, SafeSpend focuses on reducing the mental effort of managing money rather than requiring complicated budgets, bank connections, or constant reconciliation.

The application should answer one primary question: **How much money can I safely spend without worrying about my upcoming obligations?**

SafeSpend should feel less like accounting software and more like a personal financial companion.

## Core philosophy

- Privacy over automation.
- Simplicity over complexity.
- Reliability over feature quantity.
- Local storage over unnecessary cloud services.
- Financial clarity over excessive statistics.
- User control over automatic assumptions.
- Consistency over perfect financial tracking.

The application must remain useful even when the user has not recorded transactions for several days.

# 2. Product Objectives

## 2.1 Primary objectives

- Provide an accurate Safe-to-Spend balance.
- Make recording expenses and income extremely fast.
- Allow receipt scanning and review.
- Separate transfers from actual expenses.
- Track money borrowed and lent.
- Support automatic transaction categorization.
- Store all financial data locally.
- Work without an internet connection.
- Provide reliable backup and restoration.
- Deliver a polished, responsive mobile experience.

## 2.2 Success metrics

| Metric | Target |
|---|---|
| Manual expense entry | Under 10 seconds |
| Quick-add transaction | Under 5 seconds |
| Receipt confirmation | Under 15 seconds after processing |
| Standard receipt acceptance | 1–2 taps |
| Main navigation response | Under 100ms |
| UI animation duration | 150–320ms |
| Text contrast | Minimum 4.5:1 for normal text |
| Touch target size | Minimum 44 × 44px |
| Offline functionality | All core features |
| Financial calculation accuracy | 100% |
| Critical workflow test coverage | 100% |

These are development targets and must be verified rather than assumed.

# 3. Target Users

## 3.1 Primary users

Individuals who want to manage everyday finances without maintaining complicated spreadsheets or traditional budgeting systems.

- Students.
- Young adults.
- Casual budgeters.
- Cash and e-wallet users.
- People who frequently lend money to friends.
- Users who prefer offline financial management.

## 3.2 User pain points

- Forgetting to record expenses.
- Confusing transfers with spending.
- Difficulty tracking money owed by friends.
- Repeatedly categorizing the same merchants.
- Complicated receipt entry.
- Financial applications requiring bank credentials.
- Excessive notifications and permissions.
- Losing access to financial records without internet.
- Difficult-to-use split transaction interfaces.
- Feeling overwhelmed after falling behind on tracking.

## 3.3 Desired experience

The user should be able to open SafeSpend, understand their financial situation within a few seconds, record a transaction, and close the application without unnecessary interaction.

# 4. Product Scope

## 4.1 Core features

- Home dashboard and Safe-to-Spend calculation.
- Transaction management and quick-add input.
- Receipt scanning, OCR, and review inbox.
- Income, expense, and account transfer tracking.
- IOU management.
- Transaction categorization and automatic categorization rules.
- Split transactions.
- Spending statistics and transaction history.
- Local database.
- Backup, restoration, and CSV export.
- Light and dark themes.
- Settings.

## 4.2 Supporting features

- Transaction duplication and bookmarks.
- Recurring expense templates.
- Credit card billing cycles.
- Undo actions.
- Search and filtering.
- Custom categories and accounts.
- Offline status indicator.
- Data integrity validation.

## 4.3 Out of scope for initial release

- Mandatory user accounts.
- Bank account synchronization.
- Cloud-based financial processing.
- SMS reading or notification interception.
- Automatic bank login.
- Subscription payments.
- Social networking.
- Cryptocurrency trading.
- AI financial advice.
- Advertising.

Do not introduce these features unless explicitly requested.

# 5. Core Financial Model

## 5.1 Anti-budget philosophy

SafeSpend should focus on available spending money rather than forcing users to allocate every transaction into a strict budget.

Calculate spending availability based on current available funds, upcoming essential expenses, reserved savings, outstanding financial obligations, and the selected budgeting period.

Clearly explain how the Safe-to-Spend balance is calculated.

## 5.2 Safe-to-Spend formula

For the selected period:

**Safe to Spend = Available Funds − Reserved Obligations − Savings Reserve**

- Available Funds = Current balance across eligible liquid accounts.
- Reserved Obligations = Unpaid essential expenses due within the selected period.
- Savings Reserve = Money intentionally protected from everyday spending.

| Example | Amount |
|---|---:|
| Available funds | Rp2,000,000 |
| Upcoming essential expenses | Rp650,000 |
| Savings reserve | Rp500,000 |
| Safe to Spend | Rp850,000 |

### Important rules

- Do not count the same obligation twice.
- Do not subtract an expense again after it has already been paid.
- Do not count expected income before it is received.
- Do not count money owed by other people as available cash.
- Do not treat credit limits as available money.
- Transfers between eligible accounts must not change the combined balance.
- Negative Safe-to-Spend values must remain visible rather than being silently changed to zero.
- Implement the calculation in a centralized business logic module.

## 5.3 Daily and weekly spending views

The user may choose Today, This week, or This month. Clearly distinguish total available spending from suggested daily allowance.

**Suggested Daily Spending = Safe-to-Spend Balance ÷ Remaining Days in Period**

Handle the final day without division by zero.

# 6. Application Navigation

Four primary navigation tabs: **Home, Inbox, IOU, Stats.** Settings should be accessible through a header action rather than a primary tab.

## 6.1 Navigation behavior

- Preserve the selected tab when returning from a detail view.
- Preserve scroll position where practical.
- Highlight the active tab.
- Display the pending receipt count on Inbox.
- Support Android system back navigation and predictive back where supported.
- Close the active modal or sheet before leaving the current screen.
- Prevent accidental loss of unsaved form data.
- Respect device safe areas and system navigation bars.

# 7. Screen Specifications

## 7.1 Home Dashboard

### Purpose
Provide an immediate overview of the user's financial situation.

### Required components

1. Application header.
2. Safe-to-Spend hero card.
3. Selected period indicator.
4. Financial breakdown.
5. Subtle spending progress indicator.
6. Quick-add transaction bar.
7. Recent transactions.
8. Pending receipt indicator.
9. Account balance summary.

### Hero card

The Safe-to-Spend amount must be the strongest visual element on the screen. Example: Rp850.000, this week, after upcoming bills and savings, with a breakdown of available funds, reserved bills, and savings reserve.

### Interaction requirements

- Tapping the hero card opens its calculation breakdown.
- The period selector changes the calculation period.
- The amount updates immediately after a confirmed transaction.
- Pending receipt drafts must not affect the balance.
- The progress indicator must have a clearly defined denominator.
- If no financial data exists, show onboarding instead of invented balances.
- Negative balances must display a clear explanation.
- All displayed amounts must use the selected currency format.

### Quick-add bar

The quick-add bar should resemble a chat input. Example: `Lunch 30000, Transport 15000`.

Parse multiple transactions into separate drafts. If input is ambiguous, show a review interface before saving. Never silently invent missing amounts or transaction types.

## 7.2 Receipt Inbox

### Purpose
Provide a centralized queue for receipts and transactions requiring review.

### Required components

- Receipt upload button and camera or image selection.
- Receipt queue and filter controls.
- Receipt thumbnail, merchant, extracted amount, date, and suggested category.
- Processing status and accept/edit actions.

### Filters
All, Needs Review, IOU, Transfer.

### Receipt states
Imported, Processing, Needs Review, Accepted, Failed, Archived.

### Receipt processing workflow

1. User selects or captures a receipt.
2. Validate the image and store it locally.
3. Local OCR extracts available text.
4. Parse merchant, total, date, and possible transaction type.
5. Categorization rules generate suggestions.
6. Place the receipt in the review queue.
7. User reviews, accepts, or edits the transaction.
8. Save the transaction, recalculate totals, and mark the receipt accepted.

### Review card

Display merchant, amount, date, two or three suggested category chips, Accept, and Edit or Split. Keep advanced fields hidden until requested.

### Expanded receipt view

Support full receipt image and zoom, editable merchant, amount and date, category, account, transaction type, notes, split editor, duplicate warning, and OCR text inspection.

### Error handling

If OCR fails, preserve the original image, show a clear error, offer manual entry and retry, and never discard the receipt automatically.

### Duplicate detection

Compare image fingerprint, merchant, amount, date, and existing receipt reference. Flag potential duplicates rather than automatically deleting them.

## 7.3 IOU Screen

### Purpose
Track money the user has lent or borrowed.

### Required sections
Total owed to me, Total I owe, Outstanding IOUs, Settled IOUs, and Add IOU action.

### IOU data
Unique identifier, person's name, original amount, remaining amount, direction, creation date, optional due date and note, related transaction, repayment history, and status.

### IOU types and statuses
Types: Money lent, Money borrowed.
Statuses: Outstanding, Partially repaid, Settled, Overdue.

### Lending workflow
Reduce the selected account balance, create an outstanding IOU, do not classify it as ordinary spending, and track the expected return.

### Borrowing workflow
Increase the selected account balance, create a liability, do not classify borrowed money as earned income, and include relevant repayment obligations in planning.

### Repayment workflow
Allow full or partial repayment, update the remaining balance, record a linked repayment transaction, update the account balance and IOU status, and prevent repayment exceeding the outstanding amount.

Repayment of borrowed principal is not a normal expense. Receiving repayment for money lent is not normal income. Record interest or additional fees separately.

## 7.4 Statistics Screen

### Required components
Total income, total expenses, net cash flow, spending by category, spending over time, transfer summary, IOU summary, and period selector.

### Period options
This week, This month, Previous month, This year, Custom date range.

### Calculation rules

- Exclude transfers from income and expenses.
- Exclude loan principal from ordinary income and expenses.
- Refunds reduce the relevant expense total.
- Do not count split transactions twice.
- Deleted transactions and pending receipt drafts must not affect statistics.

Charts must be responsive, readable, accessible through text summaries, consistent in color, and restrained in animation. Display a meaningful empty state.

## 7.5 Transaction History

View all transactions; search by merchant and notes; filter by category, account, type, and date; edit, delete, duplicate, and bookmark transactions.

Group transactions by date.

Editing must reverse previous financial effects before applying updated values. Related balances, statistics, and IOUs must remain consistent.

Use reversible deletion where possible with a five-second Undo toast. Require explicit confirmation for destructive actions that cannot safely be reversed.

# 8. Transaction System

## 8.1 Supported transaction types

| Type | Account effect | Spending effect |
|---|---|---|
| Expense | Decrease | Yes |
| Income | Increase | No |
| Transfer | Move between accounts | No |
| Money lent | Decrease | No |
| Money borrowed | Increase | No |
| IOU repayment received | Increase | No |
| IOU repayment paid | Decrease | No |
| Refund | Increase | Reduces expense |
| Balance adjustment | Adjust | No |

Credit card purchases require separate liability handling as described in Section 13.

## 8.2 Transaction fields

ID, transaction type, amount, currency, date and time, merchant or description, category ID, account ID, optional destination account ID, optional receipt ID, optional IOU ID, optional notes, creation and modification timestamps, and status.

## 8.3 Validation

- Amount must be greater than zero.
- Invalid numbers must be rejected.
- Required accounts must exist.
- Transfer source and destination must differ.
- Categories and dates must be valid.
- Currency must be supported.
- Split totals must match the original amount.
- Duplicate submissions must be prevented.
- Use integer minor units or a reliable decimal representation for monetary calculations.
- Never use ordinary floating-point arithmetic for stored monetary balances.

# 9. Quick-Add System

## 9.1 Purpose
Allow users to record transactions using natural, compact text input.

## 9.2 Supported examples

- Coffee 25000
- Lunch 30000, Bus 15000
- Salary +1500000
- Transfer cash to ewallet 100000
- Lent Alex 50000
- Borrowed from Sam 100000

## 9.3 Parsing requirements
Identify amount, description, transaction type, suggested category, account when specified, and person when relevant.

## 9.4 Confirmation behavior
For clearly understood input, show a compact confirmation preview. For ambiguous input, request correction.

Never guess missing amounts, automatically save uncertain transaction types, interpret transfers as expenses or loans as income, or silently discard unrecognized text.

## 9.5 Localization
Support Indonesian number formatting and common currency expressions: `25000`, `25.000`, `Rp25.000`, `25k`, `1,5 juta`.

Ambiguous numerical formats must be reviewed before saving.

# 10. Automatic Categorization Rules

## 10.1 Purpose
Reduce repetitive categorization without relying on cloud AI.

## 10.2 Rule conditions
Match merchant name, description, exact amount, amount range, account, transaction type, and day of week. Support multiple conditions.

Example: Merchant contains "Shell" AND amount between Rp10,000 and Rp50,000 → Snacks. Merchant contains "Shell" AND amount above Rp100,000 → Fuel.

## 10.3 Rule actions
Assign category, suggest account, suggest transaction type, add a tag, mark for review, or suggest an IOU.

## 10.4 Rule priority
Explicit user rules take priority over learned suggestions. More specific rules take priority over general rules. Resolve conflicts predictably. Financially sensitive transaction types require confirmation.

## 10.5 Learning behavior
Repeated category corrections may trigger a suggestion to create a rule. Do not silently create irreversible rules. Users must be able to view, edit, disable, delete, and test rules against sample transactions.

# 11. Split Transactions

## 11.1 Purpose
Allow one receipt to contain multiple spending categories.

Example: Supermarket receipt Rp150,000: groceries Rp100,000, personal care Rp30,000, snacks Rp20,000.

## 11.2 Required functionality
Add and remove split rows, edit amounts, select categories, add notes, display remaining unallocated amount, calculate totals, and validate the final split.

## 11.3 Validation rules
**Sum of Split Amounts = Original Transaction Amount**

Disable Save until valid. Clearly indicate unallocated money, overallocated money, or a balanced split. Split entries must not create additional account deductions.

# 12. Accounts and Transfers

## 12.1 Account types
Cash, Bank account, E-wallet, Savings, Credit card, Other.

## 12.2 Account properties
Name, type, currency, opening balance, current balance, inclusion in Safe-to-Spend, and archived status.

## 12.3 Transfer workflow
Example: Cash → E-wallet, Rp100,000. Cash decreases by Rp100,000; e-wallet increases by Rp100,000. Total owned funds, income, and expenses remain unchanged.

## 12.4 Transfer integrity
Save both sides atomically. If either side fails, roll back the entire operation. Editing or deleting a transfer must update both accounts consistently.

# 13. Credit Card and Billing Cycles

## 13.1 Required account settings
Credit limit, billing cycle cutoff date, payment due date, outstanding balance, statement balance, and minimum payment if entered.

## 13.2 Purchase handling
A credit card purchase counts as an expense when it occurs, increases the credit card liability, does not immediately reduce a cash account, and is assigned to the correct billing statement.

## 13.3 Bill payment
Paying a credit card bill reduces the selected cash account and credit card liability. It must not count as a second expense.

## 13.4 Billing cycle rules

- Purchases before or on the cutoff date belong to the applicable statement cycle.
- Purchases after the cutoff belong to the next cycle.
- Calculate payment due dates separately.
- Handle short months and partial payments.
- Keep unpaid obligations visible.
- Reserve relevant card obligations in Safe-to-Spend without double-counting purchases or payments.

# 14. Bookmarks and Transaction Templates

Allow users to bookmark frequently repeated or irregular transactions, such as internet payments, transport fares, family transfers, subscriptions, and merchant purchases.

Users must be able to bookmark an existing transaction, duplicate it with one action, edit amount, date, account, and category, and save it as a new transaction. Duplication must never modify the original.

Automatic recurring transactions are optional and require explicit user configuration.

# 15. Design System — Paper & Ink

## 15.1 Design direction

Combine the calm visual hierarchy of Apple Wallet, the clarity of Things 3, the financial readability of Copilot Money, and the tactile quality of printed receipts and stationery.

The interface should feel calm, warm, minimal, trustworthy, tactile, modern, easy to scan, and comfortable to use with one hand.

Avoid neon colors, excessive gradients, heavy shadows, glass effects on every component, cluttered dashboards, excessive borders, decorative animations, and generic fintech templates.

## 15.2 Light mode color tokens

| Token | Color |
|---|---|
| Canvas | #F6F5F1 |
| Surface | #FFFFFF |
| Border | #E5E3DC |
| Primary Ink | #17181A |
| Secondary Ink | #5F6268 |
| Safe to Spend | #1B6B50 |
| Safe Tint | #E6F2ED |
| IOU | #3A4FB8 |
| IOU Tint | #EBEEFA |
| Needs Review | #B86B14 |
| Review Tint | #FDF2E3 |
| Transfer | #646870 |
| Transfer Tint | #EFEFEF |
| Error | #B83232 |

## 15.3 Dark mode

| Token | Color |
|---|---|
| Canvas | #111214 |
| Surface | #1A1C1F |
| Border | #2B2E33 |
| Primary Ink | #F4F3EF |

Use appropriately adjusted semantic colors. Do not simply invert the light mode palette. All text and interactive states must meet accessibility contrast requirements.

## 15.4 Semantic color rules

- Green: Safe-to-Spend and successful confirmation.
- Indigo: IOUs and repayments.
- Amber: Receipts requiring review.
- Gray: Transfers and neutral information.
- Red: Errors and overdue obligations.

Color must never be the only indicator of a transaction's meaning.

## 15.5 Typography

Primary font: Plus Jakarta Sans. Fallback: system sans-serif stack. Receipt metadata: JetBrains Mono or system monospace fallback.

| Element | Size |
|---|---|
| Hero amount | 32–40px |
| Screen heading | 28–32px |
| Section heading | 20–24px |
| Card heading | 17–18px |
| Body | 16px |
| Secondary text | 14px |
| Metadata | 12–13px |

Use medium and semibold weights for hierarchy. All monetary values must use tabular numerals.

## 15.6 Spacing system

| Element | Spacing |
|---|---|
| Small gap | 4px |
| Standard gap | 8px |
| Inner component gap | 12px |
| Card padding | 16px |
| Section spacing | 24px |
| Large section spacing | 32px |

## 15.7 Shape system

Outer cards: 20px radius. Nested components: 14px radius. Buttons and chips: pill-shaped where appropriate. Borders: subtle 1px hairline. Shadows: restrained and used only when elevation is meaningful.

## 15.8 Signature receipt motif

Expanded receipt cards should include a subtle perforated divider separating merchant information from the transaction total. Keep it understated.

## 15.9 Glass material

Use translucent glass only for floating bottom navigation, bottom sheets, and floating confirmation toasts. Suggested opacity around 78%, blur 20px, saturation 180%. Provide an opaque fallback when backdrop filtering is unsupported or performs poorly.

# 16. Motion and Micro-Interactions

## 16.1 Motion principles

Motion must communicate state changes rather than decorate the interface. It should feel responsive, be interruptible, avoid blocking input and unnecessary layout shifts, and respect reduced-motion preferences.

## 16.2 Motion specifications

| Interaction | Duration | Behavior |
|---|---:|---|
| Button press | 150ms | Scale to 0.97 |
| Receipt acceptance | 220ms | Checkmark and exit |
| Receipt ready | 260ms | Fade and 8px lift |
| Bottom sheet | 280–320ms | Slide and fade |
| Filter selection | 200ms | Sliding indicator |
| IOU settlement | 220ms | Checkmark and fade |
| Safe-to-Spend update | 300ms | Smooth numeric transition |
| Undo toast | 200ms | Fade and slide |

Prefer transform and opacity animations. Numeric animation must not change the underlying financial value or delay access to the updated amount.

## 16.3 Reduced motion

Disable sliding transitions, number rolling, and decorative scanning effects when reduced motion is enabled. Use instant state changes or minimal fades.

# 17. Mobile and Responsive Design

## 17.1 Mobile-first requirements

Design for Android phones, supporting small and large screens, portrait and landscape orientation, and tablets.

## 17.2 Touch interaction

- Minimum touch target: 44 × 44px.
- Minimum spacing between adjacent actions: 8px where practical.
- Important actions should be reachable with one hand.
- Avoid hover-only interactions.
- Bottom sheets should support scrolling.
- Keyboard appearance must not hide active inputs.
- Floating navigation must not cover page content.

## 17.3 Android compatibility

Test on Android emulators and physical Android devices where available, including low-end hardware. Test system back, lifecycle recreation, permissions, and offline use.

## 17.4 Accessibility

Keyboard-accessible controls, visible focus indicators, accessible form labels, screen reader descriptions, semantic HTML, sufficient contrast, dynamic text scaling, reduced-motion support, and no reliance on color alone.

# 18. Backend and Application Architecture

## 18.1 Architecture principle

SafeSpend must use a local-first architecture. The backend consists of application business logic, local persistence, transaction processing, OCR processing, and data management. A remote server is not required for core functionality.

## 18.2 Recommended architecture

1. Presentation layer: Dashboard, Inbox, IOU, Stats.
2. Application services: Transactions, OCR, Rules, Backups.
3. Business logic: Financial calculations, Validation, Ledger.
4. Local persistence: SQLite via Room, app-private receipt storage.

## 18.3 Technology selection

Build a native Android app using Kotlin and Jetpack Compose for the UI, with a Rust native library for the financial engine and performance-sensitive processing. No React, TypeScript, HTML/CSS, WebView, PWA, browser runtime, or remote server is required in production.

- Kotlin: Android lifecycle, Compose UI, navigation, permissions, camera/gallery integration, background scheduling, repositories and app services.
- Rust: deterministic financial calculations, validation, transaction rules and receipt text parsing; keep the core independent of Android for fast unit testing. Use integer minor units or a checked decimal representation, never binary floating point for money.
- Kotlin/Rust boundary: use UniFFI or a narrowly scoped JNI interface, with typed results, explicit error handling and documented ownership. Batch calls; avoid crossing the boundary per UI frame. Build Android native libraries with the NDK and cargo-ndk or equivalent reproducible tooling.
- Persistence: Room over SQLite, managed by Kotlin; use transactions, indexes and migrations. Store receipt files in app-private storage with stable references. Rust must not independently mutate the same database.
- Background work: Kotlin coroutines and WorkManager where durable deferred work is needed; do not block the main thread with OCR, disk I/O or Rust computation.
- OCR: select a bundled, on-device Android-compatible OCR engine and models; validate offline availability, Indonesian receipt accuracy, APK size and device performance. Parse results in Rust; require user review. No cloud OCR dependency.
- Build: Gradle Kotlin DSL, Android Gradle Plugin, Android SDK/NDK and Cargo workspace. Pin compatible toolchain versions and document reproducible builds. Produce signed release APK/AAB instructions; never commit signing secrets. Define supported Android API levels and ABIs in architecture documentation before implementation.
- Testing: Rust unit/property tests for money and ledger invariants; Kotlin JVM tests, Room migration/instrumentation tests, Compose UI tests and end-to-end device tests. Test the FFI boundary and process-death recovery.

## 18.4 Separation of responsibilities

UI components must not directly implement financial calculations. Business logic must be independent of the interface. Centralize database access through a repository or persistence layer. Separate OCR processing from transaction confirmation.

# 19. Database Specification

## 19.1 Accounts
id, name, type, currency, opening_balance, include_in_safe_to_spend, archived, created_at, updated_at.

## 19.2 Transactions
id, type, amount, currency, account_id, destination_account_id, category_id, merchant, description, transaction_date, receipt_id, iou_id, status, created_at, updated_at, deleted_at.

## 19.3 Categories
id, name, icon, semantic_color, parent_id, transaction_type, archived.

## 19.4 Receipts
id, local_file_reference, image_fingerprint, merchant, extracted_text, extracted_amount, extracted_date, confidence, processing_status, linked_transaction_id, created_at.

## 19.5 IOUs
id, person_name, direction, original_amount, remaining_amount, currency, creation_date, due_date, status, notes, linked_transaction_id.

## 19.6 Rules
id, name, conditions, actions, priority, enabled, created_at, updated_at.

## 19.7 Obligations
id, name, amount, due_date, category_id, account_id, payment_status, linked_transaction_id, recurrence_configuration.

## 19.8 Savings reserves
id, name, amount, account_id, active, created_at.

## 19.9 Transaction splits
id, transaction_id, category_id, amount, notes.

## 19.10 Bookmarks
id, source_transaction_id, template_data, created_at.

## 19.11 Settings
theme, currency, locale, selected_period, reduced_motion, default_account_id, database_version.

## 19.12 Data integrity

Every record must have a unique identifier. Validate relationships. Migrations must preserve existing data. Failed operations must not leave partial records. Account balances must be reproducible from the ledger. Calculate monetary totals consistently. Implement database versioning from the beginning.

# 20. Receipt OCR System

## 20.1 Privacy requirements
OCR and extraction must run locally. Receipt images and extracted text must not be uploaded to external servers. No cloud OCR or model service is required. Any bundled model must be usable offline from first launch; verify its license and redistribution rights. Corrections and merchant aliases remain on-device and are deletable.

## 20.2 Hybrid processing pipeline
1. Import camera photo, gallery screenshot or supported PDF; validate file type, size and page limits. Preserve the original locally. For PDFs with a usable text layer, try local text extraction with coordinates before rendering pages for OCR; fall back to OCR for scans. Avoid double-counting text from both paths.
2. Offer crop/rotate and retake for unreadable images. Apply bounded preprocessing (orientation, contrast) only where testing shows benefit; retain original.
3. Run bundled on-device OCR (evaluate Google ML Kit Text Recognition v2 Latin as initial candidate). Preserve blocks, lines, elements, bounding boxes and available OCR confidence. OCR confidence is not field correctness.
4. Rust layout-aware parser generates merchant, date, total, items, tax, discount and payment candidates using spatial position, nearby labels, numeric patterns and arithmetic. Identify unknown merchants from header context; no exhaustive merchant database required. Keep raw text and source coordinates.
5. Local merchant alias lookup and user corrections normalize known names; unknown merchants remain valid. Match conservatively; do not silently merge similarly named stores or infer a branch. User can edit, disable or clear learned mappings.
6. Optional lightweight on-device ML ranks ambiguous field candidates or suggests categories using text and layout features. Train/evaluate offline on appropriately licensed data; do not require a model to ship the baseline. Enable only if benchmark gains justify latency, size and memory. Model must not invent missing values. Keep a parser-only fallback.
7. Validate candidates: distinguish total from subtotal, tax, discounts, cash tendered and change. Account for quantities, line discounts, rounding and tax-inclusive prices; do not assume item sum always equals total. Flag inconsistencies instead of silently changing amounts.
8. Suggest transaction category separately from optional item categories. Use explicit user rules first, then confirmed local merchant/category history, then keyword/model suggestions. Unknown or ambiguous cases remain uncategorized or require review. Merchant type is not necessarily item category.
9. Present a review draft with field-level evidence and uncertainty; highlight missing/conflicting fields. Require explicit confirmation before posting any financial transaction. Allow manual entry, edit, retry and cancel without losing the original.

## 20.3 Architecture and data contracts
- Kotlin owns Android input, OCR, lifecycle, review UI and Room persistence; Rust owns deterministic parsing, candidate ranking/validation and financial rules. Optional inference may use an Android-compatible runtime; choose only after profiling and license review.
- Define a versioned extraction result with field value, source text/box, method, alternatives, warnings and confidence tier (high/medium/low/unknown). Do not present uncalibrated scores as probabilities. Store engine/model version for reproducibility.
- Keep extraction, category suggestion, alias matching and validation modular. A user correction overrides suggestions; apply learned mappings only after explicit confirmation, with a way to undo. No global merchant catalog required.
- Receipt drafts must not change balances until accepted. Commit transaction, receipt link and ledger effects atomically; retry must not duplicate transactions.

## 20.4 Parsing requirements
Recognize Total, Grand Total, Amount, Jumlah, Total Bayar, Tunai, Cash, Change and Kembalian. Distinguish actual purchase total from subtotal, tax, discount, cash tendered and change. Support Indonesian rupiah separators and ambiguous dates without guessing; preserve original text. Handle multiline items, quantities, unit prices, discounts, unknown merchants and incomplete receipts. Missing information must stay missing.

## 20.5 Performance and review
OCR must not freeze the interface. Use cancellable background processing, progress where available, retry and manual entry. Bound image decoding and PDF rendering memory. Show source crop on tapping an extracted field; allow correction without retyping the whole receipt. Never silently accept a low-confidence amount or date. Warn about possible duplicates using local fingerprints and transaction similarity; allow user override.

## 20.6 Evaluation and release gate
- Establish parser-only baseline; compare with parser plus local aliases and optional ML on the same frozen test set. Keep training, tuning and testing separate; include unseen merchants and receipt layouts. Do not tune on test data.
- CORD v2 (NAVER CLOVA) is a starting dataset for Indonesian receipt parsing, not a complete merchant/category ground truth: public release omits store_info and payment_info target labels. Supplement with consented, manually labeled local receipts and digital screenshots; redact sensitive details and document licenses. Do not bundle raw training receipts in the app.
- Measure exact total/date/merchant accuracy, item extraction precision/recall, category accuracy, correction rate, and false high-confidence results. Report results separately for clean, faded, crumpled, handwritten, screenshot and unseen-merchant cases; report sample sizes and failures.
- Measure cold/warm latency, peak RAM, installed size and battery on representative low-end Android hardware. Define acceptance thresholds before testing; record device and test protocol. No accuracy or speed claims without measured results.
- Ship the simplest approach meeting requirements. Enable ML only if held-out results improve meaningful user outcomes without unacceptable regressions; otherwise retain parser and local learning. Maintain manual fallback and regression fixtures.

## 20.7 Reference material
- Google ML Kit Android text recognition: https://developers.google.com/ml-kit/vision/text-recognition/v2/android
- NAVER CLOVA CORD dataset and label limitations: https://github.com/clovaai/cord
- CORD v2: https://huggingface.co/datasets/naver-clova-ix/cord-v2
- References inform design; they do not establish SafeSpend accuracy or guarantee suitability.

# 21. Privacy and Data Ownership

## 21.1 Privacy guarantees

- No mandatory account or bank credentials.
- No SMS permissions or notification-reading permissions.
- No external analytics or advertising trackers.
- No remote receipt processing or hidden data uploads.

## 21.2 Local storage transparency

Display a subtle Stored Locally indicator. Settings must explain where data is stored, how to export and restore data, what happens when app data is cleared or the app is uninstalled, and whether receipt images are included in backups. Do not present local storage as automatically encrypted or permanently protected if it is not.

## 21.3 Offline assets

Bundle fonts, icons, OCR models, and required application assets locally. Core functionality must not depend on external CDNs.

# 22. Backup and Export

## 22.1 CSV export

Export all transactions, filtered transactions, account summaries, and IOU records. Use consistent headers and properly escape text.

## 22.2 Full backup

Include accounts, transactions, categories, receipts, IOUs, rules, obligations, savings reserves, settings, bookmarks, and database version.

## 22.3 Restoration

1. Validate the backup format.
2. Check the version.
3. Preview included data.
4. Explain whether restoration merges or replaces data.
5. Create a safety backup before replacement.
6. Restore records.
7. Validate relationships.
8. Recalculate financial totals.
9. Report success or failure.

Never overwrite existing data without explicit confirmation.

# 23. Error Handling and Undo

## 23.1 Error handling

Every user action must have defined success and failure states. Errors must be understandable, actionable, non-destructive, and non-technical where possible.

## 23.2 Undo system

Use a five-second Undo toast for reversible actions: transaction deletion, receipt acceptance, category change, IOU settlement, transaction duplication, and bookmark removal. Undo must restore both the interface and underlying financial data.

## 23.3 Critical errors

For database failures, do not claim success. Preserve unsaved input, display retry options, prevent duplicate writes, and avoid partial financial updates.

# 24. Development Workflow

## Phase 1 — Requirements and architecture

Deliver feature and screen inventories, database schema, financial calculation specification, component architecture, testing strategy, and project folder structure. Do not implement isolated screens without understanding the complete financial model.

## Phase 2 — Design system

Implement color tokens, typography, spacing, buttons, cards, inputs, bottom sheets, navigation, toasts, loading states, empty states, error states, and dark mode. All screens must use the shared design system.

## Phase 3 — Data foundation

Implement database initialization, schema versioning, repositories, financial calculation engine, validation, transaction integrity, and account management. Test financial calculations before connecting them to the UI.

## Phase 4 — Core transactions

Implement expenses, income, transfers, transaction history, editing, deletion, undo, and quick-add parsing. Verify how every transaction affects balances.

## Phase 5 — Receipt system

Implement image import, local storage, OCR, parsing, review queue, duplicate detection, acceptance, and manual fallback.

## Phase 6 — Advanced finance

Implement IOUs, partial repayments, split transactions, automatic rules, credit card cycles, obligations, savings reserves, and Safe-to-Spend calculations.

## Phase 7 — Statistics and data management

Implement charts, filters, export, backup, restore, bookmarks, and settings.

## Phase 8 — Quality assurance

Perform functional, visual, accessibility, mobile, offline, financial integrity, performance, and regression testing.

## Phase 9 — Final delivery

Deliver complete source code, runnable application, installation instructions, architecture documentation, database documentation, testing report, known limitations, backup instructions, and deployment instructions.

# 25. Quality Assurance Strategy

## 25.1 Unit testing

Test Safe-to-Spend calculation, account balance calculation, transfers, transaction editing and deletion, IOU repayment, split validation, rule matching, quick-add parsing, billing cycles, currency formatting, and backup validation.

## 25.2 Integration testing

Verify that creating an expense updates the balance; accepting a receipt creates exactly one transaction; transfers update both accounts; IOU repayments update outstanding amounts; editing updates statistics; and restoring a backup preserves totals.

## 25.3 End-to-end testing

### Journey A — Record an expense

Open Home, enter an expense, review amount, select category, save, and verify history, account balance, Safe-to-Spend, and statistics.

### Journey B — Scan a receipt

Open Inbox, import an image, run local OCR, review extracted information, correct an incorrect amount, accept, verify exactly one transaction, and verify the receipt leaves the pending queue.

### Journey C — Transfer money

Select source and destination accounts, enter amount, confirm, verify both balances, and verify income and expenses remain unchanged.

### Journey D — IOU repayment

Create a loan, record partial repayment, verify remaining balance, record final repayment, verify settled status and account balance, and verify ordinary income remains unchanged.

### Journey E — Offline usage

Load the application, disable internet, create transactions, import a receipt, run available local OCR, review statistics, restart the application, and verify data persists.

### Journey F — Backup restoration

Create sample records, export a full backup, restore into a clean environment, compare record counts, account balances, statistics, and receipt images.

# 26. UI Bug Prevention Workflow

## 26.1 Component-level testing

Test every reusable component in default, active, disabled, loading, error, and empty states, in both light and dark modes.

## 26.2 Responsive testing

Test viewport widths of 320px, 360px, 390px, 412px, 768px, 1024px, and 1440px.

Check for horizontal overflow, clipped text, overlapping elements, hidden buttons, broken navigation, incorrect modal positioning, keyboard obstruction, bottom navigation overlap, and unreadable charts.

## 26.3 Visual regression testing

Capture reference screenshots and compare them after major changes. Required screens: Home, Inbox, receipt review, split editor, IOU, Stats, transaction history, Settings, light mode, and dark mode. Investigate unexpected differences.

## 26.4 Interaction testing

Verify every button performs its intended action, forms validate input, modals can be closed, navigation and filters work, dropdowns display valid options, destructive actions behave safely, rapid repeated taps do not create duplicates, and back navigation works correctly.

## 26.5 Regression testing

After fixing a bug:

1. Reproduce the original bug.
2. Add a test covering the failure.
3. Implement the fix.
4. Run the new test.
5. Run related tests.
6. Run the existing test suite.
7. Verify the affected interface.
8. Document the result.

A bug is not considered fixed merely because the code was changed.

# 27. Financial Edge Cases

## 27.1 Zero balance
Display zero correctly.

## 27.2 Negative Safe-to-Spend
Display a clear deficit without hiding the negative amount.

## 27.3 Transfer between accounts
Combined balances must remain unchanged.

## 27.4 Partial IOU repayment
Remaining debt must be accurate.

## 27.5 Overpayment
Reject repayment exceeding the outstanding amount unless explicitly recorded as a separate transaction.

## 27.6 Receipt duplicate
Warn before creating another transaction.

## 27.7 Missing OCR amount
Require manual entry.

## 27.8 Incorrect OCR date
Allow correction before acceptance.

## 27.9 Split mismatch
Prevent saving an unbalanced split.

## 27.10 Deleted account
Prevent deletion when historical transactions depend on the account. Offer archiving instead.

## 27.11 Month boundaries
Handle December to January, February, leap years, months with fewer than 31 days, billing cutoff dates, and timezone changes.

## 27.12 Interrupted operation
A failed or interrupted save must not leave incomplete financial records.

## 27.13 Device storage limitations
Handle insufficient storage gracefully and warn before receipt storage becomes unavailable.

## 27.14 Data import
Reject malformed or incompatible backups without damaging existing records.

## 27.15 Large datasets
Remain responsive with thousands of transactions. Use pagination, indexed queries, or virtualized lists where appropriate.

# 28. Performance Requirements

## 28.1 Targets

Fast initial rendering, immediate button feedback, no unnecessary full-screen reloads, non-blocking OCR, smooth scrolling, minimal layout shifts, efficient queries, lazy-loaded receipt images, and responsive filtering.

## 28.2 Layout stability

Reserve space for receipt thumbnails, hero cards, charts, loading placeholders, and navigation bars. Target cumulative layout shift below 0.1 under tested conditions.

## 28.3 Resource management

Avoid unnecessary dependencies. Compress previews while preserving originals when required. Release unused image resources. Avoid loading all historical images simultaneously or recalculating unrelated data after every interaction.

# 29. Acceptance Criteria

A feature is complete only when:

- Requirements are implemented.
- The interface is functional.
- Data persists correctly.
- Business logic is validated.
- Error, empty, and loading states are implemented.
- Mobile layout and dark mode are verified.
- Accessibility is checked.
- Automated tests pass.
- Manual workflow has been tested.
- Documentation is updated.

A visually complete screen with incomplete functionality is not a completed feature.

# 30. Development Quality Rules

The implementation must not contain non-functional buttons, fake database operations, hardcoded financial totals, fake OCR results presented as real, placeholder business logic, unimplemented navigation, silent data loss, unverified financial calculations, hidden external data uploads, unresolved critical bugs, or TODO comments replacing required features.

Sample data may exist only in an explicitly identified demo or testing environment. Production functionality must use actual persisted data.

Do not claim a feature has been tested unless the test was actually executed. If testing cannot be performed in the available environment, clearly identify unverified behavior.

# 31. Project Continuity

Maintain these project documents:

- PRD.md
- DESIGN.md
- ARCHITECTURE.md
- DATABASE.md
- TESTING.md
- IMPLEMENTATION_STATUS.md
- CHANGELOG.md
- README.md

The implementation status document must track completed features, features in progress, remaining features, known bugs, failed tests, unverified requirements, and next development steps.

Before continuing work in a new session, review these documents and the existing codebase. Do not restart or rewrite the project unnecessarily.

# 32. Final Delivery Requirements

The final application must include:

1. Complete frontend.
2. Complete local backend and business logic.
3. Persistent database.
4. Functional receipt OCR.
5. Financial calculation engine.
6. Transaction management.
7. IOU management.
8. Automatic categorization.
9. Statistics.
10. Backup and restoration.
11. Offline functionality.
12. Responsive mobile design.
13. Light and dark mode.
14. Automated tests.
15. Setup instructions.
16. Android build, signing and installation instructions.
17. Known limitations.

The final product must be usable without requiring a paid subscription or mandatory cloud service. Deliver it in a state where the user can install or open it, enter real financial information, manage transactions, and safely retain data.

# 33. Definition of Done

SafeSpend is ready for its initial release when all core workflows function correctly, financial calculations are verified, data survives application restarts, backup restoration works, the interface is responsive, and no critical or high-severity bugs remain.

The product must not merely look finished. **It must behave like a finished financial application.**

---

# Implementation Reference

Use the original SafeSpend HTML mockup only as a visual reference and this PRD as the functional specification. Recreate the design in native Jetpack Compose; do not embed the HTML mockup or ship a web application. Implement in phases, maintaining IMPLEMENTATION_STATUS.md after each phase. Build and verify the Rust financial engine, Kotlin/Rust bridge and Room database before polishing animations. Measure cold start, frame times, memory, OCR latency and APK size on representative Android hardware; optimize based on profiling rather than assuming Rust is automatically faster. Do not unnecessarily redesign the original mockup.


# 34. Improvement backlog and implementation priorities

## P0 — Reliability and usability
- Implement the hybrid receipt pipeline in section 20, including unknown merchants, evidence-linked review, local corrections and benchmark harness.
- Test duplicate import, interrupted processing, failed OCR, cancellation and atomic acceptance. Provide clear recovery and manual entry.
- Add a balance explanation showing each obligation and reserve; test transfers, partial IOU repayments and period boundaries against ledger invariants.
- Validate backup restoration in a staging transaction before replacing existing data; show backup date and contents, warn about replacement, and preserve current data on failure. Protect exports with an optional password-encrypted backup format; clearly distinguish unencrypted CSV exports.

## P1 — Reduce repeated work
- Add merchant aliases and user-controlled category rules with preview, priority, undo and conflict handling. Learn only from confirmed edits; never silently overwrite existing transactions.
- Provide quick review of multiple imported receipts, with per-receipt errors and explicit confirmation. Support retry of individual failures.
- Improve search with merchant, date, amount and category filters; show pending drafts separately from posted transactions.
- Add optional recurring obligation reminders with permission and clear schedule controls; reminders must not create paid transactions automatically.

## P2 — Experiments, not release blockers
- Evaluate lightweight field-ranking/category models against rules and user history; retain only if measured gains justify device cost.
- Evaluate receipt item-level category suggestions and split allocation; require review and enforce exact split totals.
- Profile long receipts, multi-page PDFs and low-memory devices before adding heavier image enhancement or models.

## Delivery discipline
Implement P0 before P1; do not silently expand scope. Update ARCHITECTURE.md, DATABASE.md, TESTING.md and IMPLEMENTATION_STATUS.md for each phase. Preserve the native Kotlin/Rust/Room architecture and Paper & Ink design. Run automated tests and device checks where available; report untested items honestly.

# 35. Mandatory UI implementation and visual QA workflow

## 35.1 Design authority
The supplied HTML mockup and user-approved reference screenshots are the visual source of truth; this PRD governs functionality. Inspect the actual mockup, including its interactive states, before implementing. Recreate it in native Jetpack Compose, never embed HTML or a WebView. Do not invent a new visual style. If references conflict or a native adaptation materially changes the design, document the conflict and ask for approval before changing it. Use Android accessibility and system conventions without silently redesigning the interface.

## 35.2 Design extraction and system
Before coding screens, inventory all screens, navigation, overlays, interaction states and responsive behavior. Extract actual colors (including dark mode), typography, spacing, radii, borders, shadows, icon sizes and motion from the mockup into a UI_SPEC.md with reference locations. Do not substitute illustrative values for measured ones. Centralize tokens in Compose theme and create reusable components (cards, buttons, fields, navigation, lists, sheets and dialogs). Document any unavailable fonts or assets and proposed native equivalents. Include accessible labels, scalable text, contrast and adequate touch targets.

## 35.3 Implementation sequence
1. Extract design tokens and implement shared components with previews.
2. Build dashboard, transactions, scanner, receipt review, budgets, IOUs, transfers and settings one screen at a time, using realistic deterministic mock data first. Include all relevant navigation and interaction states.
3. Build and run the app on an emulator or device. Capture each screen at a documented viewport, density, font scale, theme and fixture state. Capture matching mockup references at comparable dimensions where possible.
4. Compare side by side: hierarchy, layout, typography, spacing, colors, icons, component shape, navigation and interaction behavior. Record discrepancies, fix them and repeat before marking the screen complete. Pixel differences caused by platform rendering must be documented, not hidden.
5. Integrate real Rust/Room/OCR data without changing the approved appearance. Repeat visual and functional tests after integration and before release.

## 35.4 Visual acceptance gate
A screen is not complete just because it compiles. Verify reference-matched design tokens and layout, navigation and interaction behavior, empty/loading/error/populated states where applicable, keyboard and back behavior, and no clipping or overflow. Test compact and larger phone sizes, supported themes, and increased font scale. Confirm accessibility and touch targets. Test real scanner permissions, cancellation, review and retry flows separately from static screenshot fixtures.

Use Compose previews and screenshot regression tests where supported; maintain approved baseline images and reproducible fixtures. Baselines must be reviewed against the original mockup before approval. Never update baselines merely to make a failing test pass. Use emulator/device screenshots and ADB where available. If the environment cannot run a device or inspect screenshots, explicitly mark visual verification as pending, explain the blocker and provide reproducible commands for the user; never claim visual QA was performed.

## 35.5 Persistent instructions and evidence
Create CLAUDE.md with these rules and links to the PRD, UI_SPEC.md, UI_WORKFLOW.md and reference assets. Put the detailed workflow in UI_WORKFLOW.md and maintain IMPLEMENTATION_STATUS.md with each screen's reference, implementation status, screenshot paths, test results, unresolved differences and verification status. Keep references and screenshots in docs/design-reference/ and tests/screenshots/ respectively. Record exact build and test commands and device configuration in TESTING.md. Do not mark a screen visually approved without inspecting rendered output; distinguish automated checks from user approval.

## 35.6 Change control
Do not arbitrarily simplify, restyle or redesign approved screens during backend integration, refactoring or animation work. Significant deviations require user approval. Minor platform adaptations must be documented with rationale. Preserve native Kotlin/Compose architecture and offline-first functionality. Visual fidelity and functional correctness are both release criteria.

## 35.7 Instruction to the implementation agent
Read this section and the original mockup before implementing UI. Create the design specification and persistent project instructions first. Work screen by screen with mock data, capture and inspect the rendered result, fix differences, then integrate the backend and repeat QA. Keep an honest status log and ask for approval for significant design changes. Do not claim a visual check you could not perform.

# 36. Repository-first context engineering and project structure

## 36.1 Operating principle
The repository is the durable source of project knowledge. Use one primary coding agent for normal development, retrieving only the context relevant to the task. Subagents are optional for independent review, research or isolated parallel work; do not require multi-agent orchestration for routine changes. Keep the PRD as the master product specification; split actionable details into focused, linked documents during initialization. Do not silently change requirements when extracting them.

## 36.2 Proposed repository layout
```text
SafeSpend/
├── CLAUDE.md
├── README.md
├── .claude/
│   └── rules/                 # scoped rules, only where useful
│       ├── android.md
│       ├── rust.md
│       ├── ui.md
│       └── testing.md
├── docs/
│   ├── index.md
│   ├── SafeSpend_PRD.md
│   ├── architecture.md
│   ├── product/               # overview, requirements, user flows
│   ├── design/
│   │   ├── design-tokens.md
│   │   ├── components.md
│   │   ├── visual-qa.md
│   │   └── references/        # original HTML and approved screenshots
│   ├── features/              # dashboard, transactions, scanner, etc.
│   ├── engineering/           # database, Rust, bridge, testing
│   ├── decisions/             # architecture decision records (ADRs)
│   └── plans/
│       ├── active/
│       └── completed/
├── android/                   # Gradle project; app, core and feature modules
├── rust/                      # Cargo workspace; focused crates
├── tests/                     # shared fixtures, benchmarks, visual baselines
└── scripts/                   # reproducible build and QA entry points
```
This is a starting map, not a mandate to create empty folders or dozens of modules. Keep existing Gradle/Cargo conventions valid. Use feature-oriented code organization, high cohesion and low coupling. Split into modules only when boundaries, build costs or independent testing justify it. Keep unit tests near their code and Android instrumented tests in the relevant module. Android resources belong in appropriate resource directories; do not duplicate assets unnecessarily.

## 36.3 Progressive disclosure and instructions
Keep root CLAUDE.md short: project purpose, non-negotiable constraints, build/test commands, documentation map and task routing. Do not paste the entire PRD into it. Use docs/index.md to point to feature specs, design references, architecture, decisions and tests. Place detailed rules in focused documents; use path-scoped .claude/rules where supported and verify their scope. Avoid conflicting instructions and duplicate copies of requirements. Link to canonical documents instead. Read the relevant spec and code before editing; consult the full PRD when requirements are unclear or cross-cutting.

Example: for merchant recognition, read root instructions, scanner feature spec, Rust engine/bridge documentation and relevant parser tests, then inspect implementation. Run targeted tests and update the relevant spec or decision record if behavior changes. Do not load unrelated features by default.

## 36.4 Initialization and ongoing workflow
1. Inspect the PRD and original mockup; establish the repository map and concise CLAUDE.md.
2. Extract feature, design and engineering specifications with links back to PRD sections. Preserve priorities and acceptance criteria.
3. Record architectural choices and alternatives in short ADRs, including Kotlin/Rust boundaries, persistence and module boundaries.
4. Maintain an active implementation plan with milestones, dependencies, acceptance tests, status and blockers. Archive completed plans; keep progress factual.
5. For each task, retrieve relevant context, make a focused change, run targeted tests, then run broader checks when shared contracts change. Update documentation and plan status as needed.
6. Preserve the visual QA gate in Section 35. Keep screenshot evidence and fixture instructions reproducible; never mark unverified work complete.
7. Before release, run the full available build and test suite, check documentation consistency and report remaining limitations.

## 36.5 Guardrails
Do not create a sprawling documentation tree, unnecessary agents, empty modules or redundant instruction files. Do not reorganize unrelated code without a reason. When architecture changes, document the decision and migration impact; ask for approval for material product or design changes. Prefer executable tests and reproducible scripts over prose-only guarantees. If a command or visual check cannot run, report it honestly. Keep secrets, personal receipts and private financial data out of committed fixtures; use synthetic or appropriately licensed, sanitized samples.

## 36.6 Research basis and references
The following are design inputs, not proof that a particular structure guarantees better agent performance. Re-evaluate the layout as the project grows.
- OpenAI, Harness engineering: https://openai.com/index/harness-engineering/ — repository knowledge and navigable instructions.
- Anthropic, Effective context engineering for AI agents: https://www.anthropic.com/research/effective-context-engineering-for-ai-agents — selective context retrieval.
- Anthropic, Claude Code best practices: https://www.anthropic.com/engineering/claude-code-best-practices — project instructions, planning and verification.
- Android Developers, Modularization: https://developer.android.com/topic/modularization — cohesion, coupling and modularization trade-offs.

## 36.7 Acceptance criteria
A new session can locate the relevant feature specification, implementation, tests and design reference from the root instructions and documentation index. Build/test commands are reproducible; requirements are traceable; no conflicting duplicated instructions exist. Claude must use this workflow throughout implementation, not just create the files at initialization.

# 37. Engineering quality and acceptance framework (v1.3)

This section consolidates the quality improvements discussed for the native Android release. It supplements Sections 20 and 25–36; it does not change the approved product scope or visual reference. Where instructions conflict, preserve financial correctness, privacy and data safety; document the conflict and seek approval for material product changes. No requirement is satisfied merely by writing documentation.

## 37.1 Requirement traceability
Assign stable IDs to testable requirements (e.g. FIN-001, OCR-001, UI-001, DB-001). Maintain one compact requirements matrix linking ID, canonical PRD section, priority, implementation, test or manual evidence, and status (not started / in progress / verified / blocked). Split broad requirements into testable cases as needed. Never mark verified without evidence; mark unavailable checks blocked with reason. Avoid duplicating full specifications in the matrix.

## 37.2 Session handover and milestones
Use the existing IMPLEMENTATION_STATUS.md as the single progress record, with links to active plans and known issues. At session end record changes, tests actually run and results, outstanding failures, unverified items and next action. Maintain a small known-issues list with severity, reproduction and status. On restart read CLAUDE.md, the status and relevant feature spec, not the entire repository.

Milestone order: (1) foundation and reproducible build; (2) design tokens and native UI with clearly marked mock data; (3) financial engine and persistence; (4) receipt pipeline; (5) integration and end-to-end journeys; (6) release QA and packaging. Targeted testing and visual checks occur throughout, not only at the end. A milestone requires its applicable acceptance evidence before completion. Mock data must never be mistaken for production data.

## 37.3 Financial invariants and recovery
Use checked integer minor units with explicit currency and scale; reject overflow and invalid inputs. Define rounding once, including split allocation, and test exact conservation. Transfers are atomic paired effects and not expenses; exclude transfers across eligible accounts from spending totals. Define behavior for transfers across excluded accounts, refunds, edits, deletion, partial IOUs and overpayment in the relevant feature spec before implementation. Do not count expected income, receivables, credit limits or pending drafts as available cash. Test Safe-to-Spend against a transparent breakdown and period boundaries.

Test atomic posting and retry idempotency across receipt acceptance, transfers and repayments. Test process death, cancellation, low storage, migration failure and restoration failure. Validate backup schema/version and contents in staging before replacing data; obtain explicit confirmation, preserve existing data on failure, and test round-trip including receipt attachments. Explain backup scope and unencrypted exports; offer password-encrypted backups with tested recovery and no claim of recovery without the password. Never log private receipt text or financial data in production.

## 37.4 Receipt evaluation
Use Section 20's parser-first hybrid pipeline. Freeze a labeled, consented or licensed held-out set before tuning; separate merchants/layouts where practical. Include Indonesian, faded, crumpled, long, blurry and digital receipts. Compare parser-only, alias-assisted and optional ML on identical inputs; report sample sizes, exact field accuracy, item precision/recall, category accuracy, correction rate and false high-confidence results. Separate clean and difficult cases. Never claim targets are achieved without evidence. Manual correction and confirmation remain mandatory for uncertain values.

Initial aspirational targets, to validate rather than promise: merchant 95%, total 98%, date 95%, item extraction 90% and category 90%. Define the item metric (precision and recall separately), date eligibility, missing-field handling and denominators before evaluation. Report uncertainty and failures; do not force guesses to improve coverage. Optional ML is a release decision only if held-out gains justify latency, memory, size and licensing costs; otherwise ship the parser baseline.

## 37.5 Performance budgets
Initial targets: cold start under 2 s, dashboard under 500 ms, local search under 300 ms, receipt processing under 5 s, and smooth 60 Hz interaction. These are proposed budgets, not measured results. Define start/end events, device, dataset size, OS, cold/warm state and p50/p95 before testing; report misses and memory, APK size and frame timing. Test representative low/mid-range hardware where available; emulator-only results must be labeled. OCR must remain cancellable and non-blocking. Never sacrifice data integrity to meet a latency target.

## 37.6 Verification and release gates
Run unit tests for financial rules and parser, integration tests for Kotlin/Rust/Room boundaries and migrations, UI/visual tests for approved references, and end-to-end tests for expense entry, scan/review/save, transfer, IOU repayment, offline use and backup restore. Cover empty, error, loading, large-text, accessibility and supported light/dark states. Keep screenshot baselines reviewed; do not automatically accept changed baselines. If emulator/device access is unavailable, mark visual or device checks unverified and provide reproducible manual steps.

Enforce dependency boundaries and financial invariants with automated checks where practical. No UI database access, placeholder production behavior, silent design changes or fabricated test results. For each feature, require applicable requirements mapped to evidence, passing tests, visual review, offline and error handling, documentation updates and no unresolved critical/high issues. Report blocked checks explicitly; do not claim release readiness while mandatory checks are unverified. Release delivery includes reproducible build commands, APK/AAB, signing guidance (no committed keys), known limitations and test report.

## 37.7 Documentation discipline
The PRD is the canonical product specification; feature documents are linked implementation views, not competing sources. Use a short root CLAUDE.md and scoped rules. Keep status, decisions and test evidence in existing documents rather than creating duplicate trackers. Record significant architecture changes in ADRs; obtain approval for material scope or design changes. Prefer focused changes and executable tests over additional agents or instructions. Do not create empty modules or unnecessary documentation.
