---
paths: ["android/**"]
---
# Android rules
- Kotlin + Compose only; no WebView, no HTML. Gradle Kotlin DSL; pin versions; no unapproved dependencies (ADR first).
- Feature code = packages in `app`; shared: `core:designsystem` (no business types), `core:database`, `core:bridge`.
- UI never computes money or touches DAOs; `AppController` calls repositories/bridge. Native/Room/OCR work off the main thread (coroutines, cancellable).
- Save state across process death; preserve unsaved form input; system + predictive back; respect insets.
- Release manifest: no INTERNET, ACCESS_NETWORK_STATE, SMS, notification-listener or microphone permissions (`scripts/check-manifest.sh`). Never log financial data or receipt text.
- Demo/mock data only in the `debug` source set (`app/src/debug/kotlin/app/dompetin/demo`), never reachable from release builds.
