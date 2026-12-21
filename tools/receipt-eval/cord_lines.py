# Turns CORD ground truth into OCR-like lines (words split where a wide gap is, like ML Kit) + expected total.
import json, sys, re
import pyarrow.parquet as pq
def rupiah(s):
    s = re.sub(r'[.,]\d{2}$', '', s.strip()); d = re.sub(r'[^0-9]', '', s)
    return int(d) if d else None
out = open(sys.argv[2], 'w'); exp = open(sys.argv[3], 'w')
for f in sys.argv[1].split(','):
    t = pq.read_table(f, columns=['ground_truth'])
    for gt in t.column('ground_truth').to_pylist():
        g = json.loads(gt)
        tot = g['gt_parse'].get('total', {})
        if isinstance(tot, list): tot = tot[0]
        tp = tot.get('total_price') if isinstance(tot, dict) else None
        exp.write(f"{rupiah(tp) if tp else '-'}\n")
        words = []
        for vl in g['valid_line']:
            for w in vl['words']:
                q = w['quad']
                words.append((w['text'], min(q['x1'],q['x4']), min(q['y1'],q['y2']), max(q['x2'],q['x3']), max(q['y3'],q['y4'])))
        # group into visual rows by vertical overlap, then split on wide gaps
        words.sort(key=lambda w: (w[2]+w[4])/2)
        rows = []
        for w in words:
            c = (w[2]+w[4])/2
            if rows and abs(rows[-1]['c'] - c) < 0.5*(w[4]-w[2]):
                rows[-1]['w'].append(w)
            else:
                rows.append({'c': c, 'w': [w]})
        for r in rows:
            ws = sorted(r['w'], key=lambda w: w[1]); h = max(w[4]-w[2] for w in ws)
            seg = [ws[0]]
            def emit(seg):
                out.write("%s\t%d\t%d\t%d\t%d\n" % (" ".join(s[0] for s in seg).replace('\t',' '), min(s[1] for s in seg), min(s[2] for s in seg), max(s[3] for s in seg), max(s[4] for s in seg)))
            for w in ws[1:]:
                if w[1] - seg[-1][3] > 1.5*h: emit(seg); seg = [w]
                else: seg.append(w)
            emit(seg)
        out.write("===\n")
