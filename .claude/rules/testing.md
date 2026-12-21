---
paths: ["**/test/**", "**/androidTest/**", "rust/**/tests/**", "tests/**"]
---
# Testing rules
- Never claim a test passed unless it was run; paste/record the command and result in IMPLEMENTATION_STATUS.md.
- Bug fix flow: reproduce → failing test → fix → targeted → related → full suite (PRD §26.5).
- Fixtures are synthetic or licensed/consented and redacted; no real receipts or financial data in git.
- Cover process death, cancellation, retry idempotency, low storage, migration and restore failure.
- Unavailable checks (no device/emulator) are reported as unverified with reproducible commands.
