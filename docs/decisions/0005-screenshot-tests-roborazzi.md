# ADR 0005 – Roborazzi (+Robolectric) for JVM screenshot tests
Status: accepted (test-only dependency)

- **Why:** no emulator/KVM here (docs/TESTING.md); PRD §35 needs rendered output to compare to the mockup screenshots.
- **What:** `io.github.takahirom.roborazzi` 1.82.0 (supports AGP 9 per its plugin source), Robolectric 4.18.1 (native graphics), test scope only – never in the APK.
- **License/privacy:** Apache-2.0 / MIT; test-time only; Maven downloads at build time, no runtime effect.
- **Caveat:** Robolectric rendering ≠ real device (fonts/blur/shadows differ slightly). Output counts as "rendered JVM check", not device QA; device QA stays pending.
- **Rejected:** Paparazzi (layoutlib; Roborazzi chosen for Robolectric parity with later UI tests); hand-rolled rendering.
