#!/usr/bin/env bash
# Rebuilds the receipt total model from public data (dev tool, needs python3 + pyarrow + numpy + scikit-learn, tesseract).
# Usage: tools/receipt-model/run.sh [workdir]            retrain, show dev results, write workdir/total_model.rs
#        tools/receipt-model/run.sh --score [workdir]    score the parser as committed on dev and test
set -euo pipefail
cd "$(dirname "$0")"
SCORE=0; [ "${1:-}" = --score ] && { SCORE=1; shift; }
W="${1:-${TMPDIR:-/tmp}/dompetin-receipt-model}"; mkdir -p "$W"
cargo build --release -q
[ -s "$W/receipts.tsv" ] || python3 -I prepare.py "$W" --tesseract
python3 -I synth.py "$W/synth.tsv" 150
cat "$W/receipts.tsv" "$W/synth.tsv" > "$W/all.tsv"
if [ $SCORE = 1 ]; then
  ./target/release/receipt-model eval < "$W/all.tsv" > "$W/eval.tsv"
  python3 -I score.py "$W/eval.tsv" dev; python3 -I score.py "$W/eval.tsv" test
else
  ./target/release/receipt-model features < "$W/all.tsv" > "$W/feat.csv"
  python3 -I train.py "$W/feat.csv" "$W/total_model.rs"
  echo "To use it: copy $W/total_model.rs to rust/crates/receipt/src/, cargo fmt, cargo test, then --score."
fi
