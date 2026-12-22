#!/usr/bin/env bash
# Rebuilds the receipt models (total, shop) from public data. Dev tool; needs python3 + pyarrow numpy pillow lightgbm
# rapidocr-onnxruntime, and tesseract. The first run reads about 2,000 photos (roughly 20 min on 4 cores); after that
# they are cached and a retrain takes under a minute.
# Usage: tools/receipt-model/run.sh [workdir]            retrain, show dev results, write workdir/{total,shop}_model.rs
#        tools/receipt-model/run.sh --score [workdir]    score the parser as committed on dev and test
set -euo pipefail
cd "$(dirname "$0")"
SCORE=0; [ "${1:-}" = --score ] && { SCORE=1; shift; }
W="${1:-${TMPDIR:-/tmp}/dompetin-receipt-model}"; mkdir -p "$W"
cargo build --release -q
if [ ! -s "$W/receipts.tsv" ]; then
  python3 -I prepare.py "$W" --tesseract   # downloads the photos
  python3 -I ocr_rapid.py "$W" "$(nproc)"
  python3 -I prepare.py "$W" --tesseract   # adds the RapidOCR readings
fi
python3 -I synth.py "$W/synth.tsv" 100
python3 -I headers.py "$W"   # Indonesian shop headers on the CORD photos
cat "$W/receipts.tsv" "$W/synth.tsv" "$W/headers.tsv" > "$W/all.tsv"
if [ $SCORE = 1 ]; then
  ./target/release/receipt-model eval < "$W/all.tsv" > "$W/eval.tsv"
  python3 -I score.py "$W/eval.tsv" dev; python3 -I score.py "$W/eval.tsv" test
else
  ./target/release/receipt-model features < "$W/all.tsv" > "$W/feat.csv"
  ./target/release/receipt-model shop-features < "$W/all.tsv" > "$W/shop.csv"
  python3 -I train.py total "$W/feat.csv" "$W/total_model.rs"
  python3 -I train.py shop "$W/shop.csv" "$W/shop_model.rs"
  echo "To use them: copy $W/{total,shop}_model.rs to rust/crates/receipt/src/, cargo fmt, cargo test, commit, then --score."
fi
