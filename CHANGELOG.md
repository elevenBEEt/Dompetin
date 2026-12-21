# Changelog
Demo/debug APKs are shared as `dompetin-<versionName>-debug.apk`. Bump `versionName` (patch) for small changes, minor for milestones; `versionCode` +1 every shared build.

## Unreleased – M3a (no APK change; engine not wired to UI yet)
- Rust ledger engine, bridge, Room schema v2 with auto-migration, `LedgerRepository`. See ADR 0006.

## 0.1.3 – 2026-12-21
- Contrast (approved): text-only colours for Safe green (#17703C), Review amber (#9A4A06), Error red (#B3261E) in light mode and Owed indigo (#A3A1FF) in dark mode, all at least 4.5:1 on their tints. Fills, dots and icons keep the mockup colours.

## 0.1.2 – 2026-12-21
- Contrast (approved): secondary and tertiary text darkened (light) / lightened (dark) to meet 4.5:1; Transfer badge and avatar text now use their own darker text colour. Nav background slightly more opaque (.97).
- Launcher icon (adaptive, themed/monochrome variant): white wallet on Safe green.
- Release workflow can be started from the Actions tab ("Run workflow"), no tag push needed.

## 0.1.1 – 2026-12-21
- Stats tabs (All / Spending / Income / Owed) now switch title, donut, legend, bars and item count (demo fixtures).
- Pill swipe from the mockup: Home filter, Stats tabs and bottom nav (swipe right = next, as in the mockup).
- Debug build lists a single launcher entry; application id `io.github.elevenbeet.dompetin(.debug)`.

## 0.1.0 – M2 first demo build
- Design system, Home, Inbox, Review sheet, Owed, Stats, Settings (proposed), demo host.
