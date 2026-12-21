# ADR 0002 – Decisions from the planning review
Status: accepted (user answers), except where marked pending.

| Item | Decision | Source |
|---|---|---|
| C4 tab/filter naming | **"Owed"** (mockup wording); screen has "Owed to me" and "I owe" sections | user |
| C6 voice input | Dropped from v1; no microphone permission | user |
| C8 missing screens | I design them in the mockup's style, incl. a good end-to-end flow (add transaction, scan, IOU, first-time setup); each design is shown for approval before it is final | user |
| Name | Dompetin (ADR 0001) | user |
| OCR | ML Kit (bundled model) accepted as initial candidate; M4 benchmark still required before shipping | user |
| Device/emulator | None available. Visual/perf QA pending unless SDK tooling runs in sandbox; deliver debug APK + checklist for the user's own phone | user |
| App ID | `app.dompetin` (my recommendation, not yet contradicted) | assistant |
| minSdk 26; ABIs arm64-v8a, armeabi-v7a (+x86_64 debug); IDR-first with currency-generic engine; backups include receipts via Settings toggle | defaults, user did not object | assistant |
| C1 visual authority (mockup over PRD §15) | **pending** – treated as mockup wins until told otherwise | — |
| C2 hero = Safe to Spend (mockup card styling) | **pending confirmation** | — |
| C3 replace limit/starting-balance inputs with accounts + bills + reserve (PRD model) | **pending confirmation** | — |

## Update: application id (user asked not to clash with a friend's app of the same idea)
Application id changed from `app.dompetin` to `io.github.elevenbeet.dompetin` (namespaced to the owner's GitHub handle, so it cannot collide with another Dompetin build); debug builds add `.debug`. Kotlin `namespace` stays `app.dompetin` (internal only, not what Android uses to identify the app). Verified with aapt2: debug `io.github.elevenbeet.dompetin.debug`, release `io.github.elevenbeet.dompetin`; privacy gate OK.
