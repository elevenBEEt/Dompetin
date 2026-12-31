# 0009 – Receipt OCR: ML Kit bundled text recognition, Rust parser (0.4.0)

Status: **engineer's calls under the user's blanket approval** ("develop all of the things in the PRD"). The user
named ML Kit as an acceptable OCR candidate and asked to start receipt scanning on 2026-12-21. Each call is reversible.

## Decision
- **OCR:** `com.google.mlkit:text-recognition:16.0.1`, the **bundled** Latin model. The model ships inside the APK, so
  reading works offline from first launch and never downloads anything (the unbundled Play-services variant would).
- **Parsing:** a new pure Rust crate `receipt` (`PARSER_VERSION = 1`) turns OCR lines + boxes into merchant, total,
  date, subtotal/tax/cash/change, a category hint, per-field confidence and warnings. Kotlin never interprets amounts.
- **Flow:** photo → app-private `files/receipts/` (size, type and free-space checks, SHA-256 fingerprint) → Room
  `receipts` row (Imported) → background read (Processing) → NeedsReview or Failed. Drafts never touch balances.
  Accept posts one Expense (0.10.0: or, for a money movement, the kind the user picks, plus a fee expense) with key `receipt:<receipt id>:<entry id>` in the same transaction that marks the receipt
  Accepted; a repeated accept is a no-op; undo voids the entry and returns the receipt to the Inbox.
- **Camera:** the system camera app via `ActivityResultContracts.TakePicture` into a one-shot cache file shared through
  `androidx.core.content.FileProvider` (already in the APK through `activity`; no CAMERA permission). Gallery via the
  system photo picker (`PickVisualMedia`, no storage permission).

## Trade-offs
- **License:** ML Kit is free to use but proprietary (Google APIs Terms / ML Kit terms), not open source. Acceptable
  per the user; documented here and in the About/licenses work later.
- **Size:** the bundled model is ~18 MB of AAR (text-recognition-bundled-common), adding roughly 4–5 MB per ABI of
  native code + model to an APK (measured on the 0.4.0 debug build, see IMPLEMENTATION_STATUS).
- **Privacy / network:** ML Kit's merged manifest adds `INTERNET`, `ACCESS_NETWORK_STATE` and Google data transport's
  `TransportBackendDiscovery` service (usage logging). All three are removed with `tools:node="remove"` in
  `app/src/main/AndroidManifest.xml`; without INTERNET nothing can leave the phone. `scripts/check-manifest.sh` now also
  fails on `ACCESS_NETWORK_STATE`. Receipt text and amounts are never logged.
- **Alternatives:** Tesseract (open source, but larger, slower and weaker on phone photos; needs our own JNI build);
  unbundled ML Kit (smaller APK, but downloads the model through Play services). Rejected for now.
- **Fallback:** if OCR fails ("no text", missing photo, decoder error) the receipt stays in the Inbox as Failed with
  Retry and manual entry; nothing is lost. Parsing can be re-run against stored text later (versioned parser).

## Not yet
Receipt photos are not inside `.dompetin` backups (receipt rows and merchant memory are); a restored receipt without
its photo still shows its text and can be accepted or discarded. Images in backups is a later item.
