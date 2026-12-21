---
paths: ["android/**"]
---
# Android rules
- Kotlin + Compose only; no WebView, no HTML. Gradle Kotlin DSL; pin versions; no unapproved dependencies (ADR first).
- Feature code = packages in `app`; shared: `core:designsystem` (no business types), `core:database`, `core:bridge`.
- UI never computes money or touches DAOs; ViewModels call repositories/bridge. Native/Room/OCR work off the main thread (coroutines, cancellable).
- Save state across process death; preserve unsaved form input; system + predictive back; respect insets.
- Release manifest: no INTERNET, no SMS/notification-listener permissions. Never log financial data or receipt text.
- Demo/mock data only in a `demo` source set, never reachable from release builds.
