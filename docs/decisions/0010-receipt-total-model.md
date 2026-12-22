# 0010 – A small trained model picks the receipt total (0.4.6, parser v4)

Status: **chosen by the user** (2026-12-21: hand-written picking isn't good enough, use a really small model, test it
honestly).

## Decision
- ML Kit still reads the text (ADR 0009). The rules still read every field. A trained scorer then chooses the total
  among the amounts printed on the receipt.
- Model: 300 boosted decision trees (depth 4, 8,748 nodes, 65 layout features), stored as plain arrays in
  `rust/crates/receipt/src/total_model.rs`. Inference is about 60 lines of Rust. **No new app dependency**, on-device.
- The model only ranks integers read from the receipt. It never produces an amount.
- Guards that beat the model's confidence: a receipt that contradicts itself and any total under Rp 1.000 stay "Check
  this"; cash minus change stands when the total isn't printed; with nothing found by the rules, an unsure model
  stays silent.

## Data and protocol
- CORD v2 (Indonesian photos, official splits) and SROIE 2019 (Malaysian photos; official test, part of train as dev),
  each as annotated text and as Tesseract OCR of the photo. Both CC-BY-4.0, downloaded by the tool, never committed.
- Generated Indonesian bank / e-wallet receipts with invented data, split by layout.
- Features come from the same Rust code in training and in the app; a unit test checks Rust gives the trainer's
  probabilities.
- Fit on train; model and cut-offs chosen on dev, capped at the rules' number of unflagged wrong totals. The model was
  committed (a173309) before the test split was scored.

## Known limits
- No public set has real Indonesian e-receipts, so those test layouts are ours, clean and easy: they show no
  regression, not real-world accuracy. An amount fused with the date line is only covered by a training layout and a
  hand-written test.
- Earlier rules were written while looking at CORD's test receipts, so CORD test scores are flattering to both sides.
- Photo text came from Tesseract, not ML Kit (ML Kit can't run here). Accuracy on a phone is unmeasured.
- SROIE amounts are nearly all under 1.000 (ringgit), so the under-Rp 1.000 guard flags them all; SROIE shows picking
  accuracy, not flagging.

## Alternatives
Layout transformers (Donut, LayoutLM: hundreds of MB), Gemini Nano (few phones), more hand-written rules (72.5% on the
same test receipts).

## Update 0.4.7 (parser v5): shop, dates, ranking
- **Trainer:** scikit-learn → LightGBM (MIT, dev tool only). A *ranker* (lambdarank) makes the numbers on one receipt
  compete; for the total a second *checker* forest says how likely the winner is right. On dev, ranking beat yes/no
  scoring (86.6–87.9% → 88.3–89.1%) and a retrain takes about 10 s instead of minutes. `compare.py` has the comparison.
  Only our own trained numbers ship; still no new app dependency.
- **Shop:** same method over the top 12 rows. A name printed after "Penerima"/"Merchant" stands without the model. The
  Malaysian training receipts call the legal company the shop and never print "PT", so a rule prefers the brand line
  above "PT …"; that rule is only covered by hand-written tests. A single candidate is never "sure".
- **Date:** no model. A scanner finds dates; an unclear day/month is settled only by evidence on the receipt (Indonesian
  words, or the same day written unambiguously). Otherwise it stays empty.
- **Photos:** also read with RapidOCR (Apache-2.0, dev tool only), nearer to ML Kit in quality than Tesseract.
- **Research:** published receipt models we found (LayoutLMv3, BROS, Donut, SmolDocling) have over 100 million parameters;
  no small published model was verified to beat candidate scoring here. The bigger gap is reading the photo.
- **More limits:** SROIE repeats shop templates between its training and test receipts (arXiv 2304.14936), so its scores,
  the shop's above all, flatter us: on dev the shop ranker got 74% for shops not in training and 89% for shops that
  were. SROIE dates are scored as if the receipt were Indonesian ("date-id"). The total test split had been scored once
  before, for 0.4.6; nothing was tuned on it.

## Update 0.4.9 (parser v7): shop names on Indonesian receipts
0.4.7 and 0.4.8 doubted clear Indonesian names, because every training receipt with a known shop was Malaysian (SROIE);
CORD's publisher removed the shop names. No public Indonesian set with shop names was found (2026-12-21).
- `headers.py` puts invented Indonesian headers on the real CORD photos' text: three per train and dev photo, with other
  names, wording and line orders in dev. 42 exam headers for the test photos were written by hand before training.
- Five new clues: company words (PT, CV, Tbk) on, below and above the line, city names, till words.
- An address or till line is never a sure shop. "Sure" must hold for Malaysian and Indonesian dev receipts separately.

Test, scored once after freezing (16aefe1); 0.4.8 → 0.4.9:
| | Right | Right, not flagged | Wrong, not flagged |
|---|---|---|---|
| Exam headers (172) | 66.9 → 82.6% | 33 → 88 | 8 → 5 |
| SROIE, RapidOCR (361) | 84.5 → 84.2% | 277 → 272 | 22 → 34 |

Honest limits:
- The exam's text is ours, not real receipts. The plain first-line rule gets 89.0% right there (14 wrong and not flagged),
  so the model is still too eager to look further down; the exam mostly has the brand on top.
- On Malaysian scans hidden mistakes went over the 5% aim (34 of 361). The dev set of 114 was too small to show it.
- Names printed over two lines are not joined yet: about half of the remaining dev misses.
