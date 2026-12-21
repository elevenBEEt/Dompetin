# ADR 0004 – Bundle Inter (variable, latin subset)
Status: accepted (C1 → mockup authoritative, C10 → Inter; user said "go with your recommendation", 2026-12-21)

- **Why:** mockup's stack `-apple-system,…,Inter,system-ui` rendered as Inter in the reference screenshots; Android has no SF. System font would change the look.
- **What:** `@fontsource-variable/inter` 5.3.2 latin subset (covers Indonesian), converted woff2→ttf with fonttools (lossless container change). Single `wght` axis, 123 KB.
- **License:** SIL OFL 1.1 – bundling allowed; license text shipped at `core/designsystem/INTER-LICENSE-OFL.txt`.
- **Trade-offs:** +123 KB APK; no network/privacy impact (local resource); variable axes need API 26+ (= our minSdk). latin-ext not bundled (not needed for id/en).
- **Rejected:** system sans (look drift), Plus Jakarta Sans (PRD §15, superseded by C1).
