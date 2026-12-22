# ADR 0004 – Bundle Inter (variable, latin subset)
Status: accepted (C1 → mockup authoritative, C10 → Inter; user said "go with your recommendation", 2026-12-21)

- **Why:** mockup's stack `-apple-system,…,Inter,system-ui` rendered as Inter in the reference screenshots; Android has no SF. System font would change the look.
- **What:** `@fontsource-variable/inter` 5.3.2 latin subset (covers Indonesian), converted woff2→ttf with fonttools (lossless container change). Single `wght` axis, 123 KB.
- **License:** SIL OFL 1.1 – bundling allowed; license text shipped at `core/designsystem/INTER-LICENSE-OFL.txt`.
- **Trade-offs:** +123 KB APK; no network/privacy impact (local resource); variable axes need API 26+ (= our minSdk). latin-ext not bundled (not needed for id/en).
- **Rejected:** system sans (look drift), Plus Jakarta Sans (PRD §15, superseded by C1).

## Update 0.5.1 – fixed files instead of the variable one
On the user's phone every weight showed as Regular; JVM renders were right, so it went unnoticed (visible in their
screenshots since 0.4.x). Why the phone ignores the weight axis is not known. Now three fixed files (400, 500, 600) made
from the same font with fontTools `instancer`, +77 KB. The variable file moved to `tools/receipt-model/` (dev only).
