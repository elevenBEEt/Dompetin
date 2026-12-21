# Tesseract TSV -> OCR lines (split a text line where there is a wide gap, like ML Kit's line blocks).
import sys, csv, glob, os
out = open(sys.argv[2], 'w')
for f in sorted(glob.glob(sys.argv[1] + '/*.tsv')):
    lines = {}
    with open(f, newline='') as fh:
        for r in csv.DictReader(fh, delimiter='\t', quoting=csv.QUOTE_NONE):
            if r['level'] != '5' or not r['text'].strip() or float(r['conf']) < 0: continue
            k = (r['block_num'], r['par_num'], r['line_num'])
            l, t, w, h = int(r['left']), int(r['top']), int(r['width']), int(r['height'])
            lines.setdefault(k, []).append((r['text'], l, t, l + w, t + h))
    for ws in lines.values():
        ws.sort(key=lambda w: w[1]); h = max(w[4] - w[2] for w in ws)
        seg = [ws[0]]
        def emit(seg):
            out.write("%s\t%d\t%d\t%d\t%d\n" % (" ".join(s[0] for s in seg), min(s[1] for s in seg), min(s[2] for s in seg), max(s[3] for s in seg), max(s[4] for s in seg)))
        for w in ws[1:]:
            if w[1] - seg[-1][3] > 1.5 * h: emit(seg); seg = [w]
            else: seg.append(w)
        emit(seg)
    out.write("===\n")
