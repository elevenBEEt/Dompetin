#!/usr/bin/env bash
# Scores the receipt reader against CORD v2 (public Indonesian receipt photos, CC-BY-4.0, naver-clova-ix/cord-v2).
# Data is downloaded to a work folder outside the repo and never committed. Needs: python3 + pyarrow, curl;
# optional tesseract (+ ind) for the photo-OCR run. Usage: tools/receipt-eval/run.sh [workdir]
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
W="${1:-${TMPDIR:-/tmp}/dompetin-receipt-eval}"
mkdir -p "$W/img" "$W/ocr"
BASE=https://huggingface.co/datasets/naver-clova-ix/cord-v2/resolve/main/data
FILES=(test-00000-of-00001-9c204eb3f4e11791 validation-00000-of-00001-cc3c5779fe22e8ca)
P=""
for f in "${FILES[@]}"; do
  [ -s "$W/$f.parquet" ] || curl -sfL -o "$W/$f.parquet" "$BASE/$f.parquet"
  P="${P:+$P,}$W/$f.parquet"
done
cargo build -q --release --manifest-path "$HERE/Cargo.toml"
BIN="$HERE/target/release/receipt-eval"
score() { paste "$W/expected.txt" "$1" | python3 -I -c '
import sys,collections
n=ok=sure=0; tiers=collections.Counter()
for l in sys.stdin:
    p=l.rstrip("\n").split("\t"); e,g,t=p[0],p[1],p[2]
    if e=="-": continue
    n+=1; ok+=g==e; sure+= g!=e and t in ("Medium","High"); tiers[("ok-" if g==e else "bad-")+t]+=1
print(f"  total correct {ok}/{n} ({100*ok/n:.1f}%), wrong but not flagged: {sure}"); print("  ", dict(sorted(tiers.items())))'; }
python3 -I "$HERE/cord_lines.py" "$P" "$W/lines.tsv" "$W/expected.txt"
"$BIN" < "$W/lines.tsv" > "$W/got.tsv"
echo "CORD, annotated words (real layouts, clean text):"; score "$W/got.tsv"
if command -v tesseract >/dev/null; then
  if [ "$(ls "$W/ocr" | wc -l)" -lt 200 ]; then
    python3 -I -c "
import pyarrow.parquet as pq,sys
i=0
for f in sys.argv[1].split(','):
    for im in pq.read_table(f, columns=['image']).column('image').to_pylist():
        open('$W/img/%03d.png'%i,'wb').write(im['bytes']); i+=1" "$P"
    ls "$W"/img/*.png | xargs -P "$(nproc)" -I{} sh -c 'b=$(basename {} .png); OMP_THREAD_LIMIT=1 tesseract {} '"$W"'/ocr/$b -l ind+eng --psm 4 tsv >/dev/null 2>&1'
  fi
  python3 -I "$HERE/tess_lines.py" "$W/ocr" "$W/tess.tsv"
  "$BIN" < "$W/tess.tsv" > "$W/tgot.tsv"
  echo "CORD photos through Tesseract OCR (noisy text; Tesseract is weaker than ML Kit on photos):"; score "$W/tgot.tsv"
fi
