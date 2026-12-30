# 0011 – Every receipt photo is read twice: as it is, and cleaned up (0.4.8, parser v6)

Status: **asked for by the user** (2026-12-21: scanner-style clean-up with OpenCV; then: give the reader both the
original and the cleaned photo, because strong clean-up can remove information).

## Decision
- ML Kit reads the original photo and a gently cleaned copy: shadows removed (page divided by its own background), faded
  print lifted. Same size and layout, so a line has the same place in both.
- The two texts are never mixed. Each is parsed on its own (`receipt::parse_readings`), then per field the surer answer
  wins. Amount or date differs, or only one copy shows it: "Check this". Agreement never makes anything surer, because
  the reader can make the same mistake twice. A shop name the original is sure of stands.
- The original image is stored unchanged. The cleaned copy only exists in memory.
- Large photos are now scaled to 2,560 px; halving only had shrunk some to 1,300 px.

## Dependency: OpenCV 4.14 (Apache-2.0)
| | Installed (arm64) | Download |
|---|---|---|
| Official Android package | 25 MB | about 10 MB |
| Ours: `core` + `imgproc` linked into `libdompetin_photo.so` | 2.3 MB | about 0.8 MB |

Since 0.9.8 the Android library is built with link-time optimisation and identical-code folding (arm64 2.3 MB → 1.1 MB,
pixel output unchanged).

`scripts/build-photo.sh` builds it from the official source package on PyPI, pinned by SHA-256. One function
(`native/photo/clean.cpp`), no network, no permission. If it can't load, the app reads the original only. Licence texts
ship in `assets/licenses/`. Alternatives: FairScan (GPL-3.0, would bind the whole app), MIT scanner libraries (old),
Google's document scanner (needs Play services and a first download).

## What was measured (train/dev photos, never the test split)
198 real CORD photos, RapidOCR: amount right 186 original only, 184 cleaned only, **191 both**. Tesseract: 61 → 103.
Wrong and not flagged: 0 → 1 with RapidOCR, 2 → 0 with Tesseract.
| Option | Result |
|---|---|
| Hard black and white | Worst: 155 of 198. Dropped |
| Crop and straighten | 183 of 198 on its own, 182 with gentle clean-up; once cut the total off. Helped on photos we damaged ourselves (86 against 82 of 98). Dropped |
| Zoom on the total line | Nothing on top of a learned chooser. Dropped |
| Learned chooser between the copies | 344 against 335 of 424 dev readings for the simple rule. **Next version** |
| Screenshots (96 drawn ones, light, dark, coloured) | Amount and shop right on all, either way |

### Test photos (never used for training or choices), scored once after freezing (5d02c5a), RapidOCR
| | Original only | Both |
|---|---|---|
| Amount right, CORD phone photos | 85 of 95 | 88 of 95 |
| Amount right, SROIE flat scans | 336 of 361 | 335 of 361 |
| Amount wrong and not flagged | 5 | 2 |
| Date right / wrong and not flagged (SROIE, 358) | 212 / 2 | 218 / 2 |
| Shop right / wrong and not flagged (SROIE, 361) | 305 / 22 | 307 / 23 |

A small gain, few enough photos that chance plays a part. The practice photos had promised a little more.

The app's native code gives the same pixels as the measured Python version (12 photos, at most 1 of 255 apart).

## Known limits
- ML Kit itself can't run here, so gain, time and memory on a phone are **unmeasured**. Reading takes about twice as long.
- On flat scans (SROIE) the double reading doesn't help: 100 against 102 of 114 with RapidOCR.
- Half of the 198 photos were training data for the amount model; on the 98 it never saw the gain is 93 → 96 with the final code.

## Update 0.4.9: which copy's amount to show
When the copies differ, the amount the total model scores higher is shown (before: the surer copy's), always as "Check
this". `chooser.py`, five-fold over 1,502 train and dev photos (2,902 readings), each judged by models that never saw it:
| | Right | Against the 0.4.8 rule |
|---|---|---|
| Rule of 0.4.8 | 2,418 | |
| **Highest score over both copies (chosen)** | **2,439** | +38 −17 |
| Trained chooser, small | 2,429 | +35 −24 |
| Trained chooser, full | 2,436 | +43 −25 |
| Scores added up | 2,279 | +23 −162 |

A trained chooser gained nothing over reusing the model we have, so none ships. Test photos, 0.4.8 → 0.4.9: CORD 88 → 90
of 95, SROIE 335 → 334 of 361; wrong and not flagged 2 → 2.
