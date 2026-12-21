"""Builds the receipt model data set from public receipt sets (never committed).

Output: <work>/receipts.tsv, one block per receipt:
    ### id<TAB>split<TAB>source<TAB>total<TAB>date_days<TAB>shop
    text<TAB>left<TAB>top<TAB>right<TAB>bottom      (one OCR line each)
split is train / dev / test. The split is fixed per *image*, so every OCR version of a photo lands in the same split.
Sources: CORD v2 (CC-BY-4.0, naver-clova-ix/cord-v2), SROIE 2019 (CC-BY-4.0, jsdnrs/ICDAR2019-SROIE).
Usage: python3 -I prepare.py <work> [--tesseract]
"""
import datetime, glob, hashlib, json, os, re, subprocess, sys, urllib.request
import pyarrow.parquet as pq

W = sys.argv[1]
TESS = '--tesseract' in sys.argv
os.makedirs(W, exist_ok=True)
HF = 'https://huggingface.co/datasets/'
CORD = {'train': ['train-00000-of-00004-b4aaeceff1d90ecb', 'train-00001-of-00004-7dbbe248962764c5',
                  'train-00002-of-00004-688fe1305a55e5cc', 'train-00003-of-00004-2d0cd200555ed7fd'],
        'dev': ['validation-00000-of-00001-cc3c5779fe22e8ca'], 'test': ['test-00000-of-00001-9c204eb3f4e11791']}
SROIE = {'train': 'train-00000-of-00001', 'test': 'test-00000-of-00001'}


def fetch(url, path):
    if not os.path.exists(path) or os.path.getsize(path) == 0:
        print('download', url, file=sys.stderr)
        urllib.request.urlretrieve(url, path)
    return path


def whole(s):
    """Printed amount -> whole currency units (drops 2-digit decimals; '60.000' is 60000 rupiah)."""
    if isinstance(s, list):  # a few CORD receipts list the total more than once
        s = s[0] if s else None
    s = re.sub(r'[^0-9.,]', '', s or '')
    s = re.sub(r'[.,]\d{1,2}$', '', s)
    d = re.sub(r'[^0-9]', '', s)
    return int(d) if d else None


def days(s):
    s = (s or '').strip()
    for f in ('%d/%m/%Y', '%d-%m-%Y', '%d.%m.%Y', '%d/%m/%y', '%d-%m-%y', '%Y-%m-%d', '%d %b %Y', '%d-%b-%Y',
              '%d %B %Y', '%b %d, %Y', '%d %b %y', '%d-%b-%y', '%d/%b/%Y'):
        try:
            return (datetime.datetime.strptime(s, f).date() - datetime.date(1970, 1, 1)).days
        except ValueError:
            pass
    return None


def split_gaps(words):
    """Words of one text line -> OCR lines, cut where the gap is wider than 1.5x the text height (like ML Kit)."""
    words = sorted(words, key=lambda w: w[1])
    h = max(w[4] - w[2] for w in words)
    out, seg = [], [words[0]]
    for w in words[1:]:
        if w[1] - seg[-1][3] > 1.5 * h:
            out.append(seg)
            seg = [w]
        else:
            seg.append(w)
    out.append(seg)
    return [(' '.join(s[0] for s in g), min(s[1] for s in g), min(s[2] for s in g), max(s[3] for s in g),
             max(s[4] for s in g)) for g in out]


def rows_from_words(words):
    """Annotated words -> visual text lines (vertical overlap), then split on gaps."""
    words = sorted(words, key=lambda w: (w[2] + w[4]) / 2)
    rows = []
    for w in words:
        c = (w[2] + w[4]) / 2
        if rows and abs(rows[-1]['c'] - c) < 0.5 * (w[4] - w[2]):
            rows[-1]['w'].append(w)
        else:
            rows.append({'c': c, 'w': [w]})
    lines = []
    for r in rows:
        lines += split_gaps(r['w'])
    return lines


def tesseract_lines(png, cache):
    if not os.path.exists(cache + '.tsv'):
        subprocess.run(['tesseract', png, cache, '-l', 'ind+eng', '--psm', '4', 'tsv'],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env={**os.environ, 'OMP_THREAD_LIMIT': '1'})
    groups = {}
    import csv
    with open(cache + '.tsv', newline='') as fh:
        for r in csv.DictReader(fh, delimiter='\t', quoting=csv.QUOTE_NONE):
            if r['level'] != '5' or not (r['text'] or '').strip() or float(r['conf']) < 0:
                continue
            l, t, w, h = int(r['left']), int(r['top']), int(r['width']), int(r['height'])
            groups.setdefault((r['block_num'], r['par_num'], r['line_num']), []).append((r['text'], l, t, l + w, t + h))
    lines = []
    for ws in groups.values():
        lines += split_gaps(ws)
    return lines


def write(out, rid, split, source, total, day, shop, lines):
    clean = lambda s: str(s).replace('\t', ' ').replace('\n', ' ')
    out.write('### %s\t%s\t%s\t%s\t%s\t%s\n' % (rid, split, source, total if total is not None else '-',
                                              day if day is not None else '-', clean(shop) if shop else '-'))
    for t, l, tp, r, b in lines:
        if t.strip():
            out.write('%s\t%d\t%d\t%d\t%d\n' % (clean(t), l, tp, r, b))


jobs = []  # (png, cache, header) for the Tesseract pass
with open(os.path.join(W, 'receipts.tsv'), 'w') as out:
    os.makedirs(os.path.join(W, 'img'), exist_ok=True)
    os.makedirs(os.path.join(W, 'ocr'), exist_ok=True)
    for split, files in CORD.items():
        for fi, f in enumerate(files):
            p = fetch(HF + 'naver-clova-ix/cord-v2/resolve/main/data/%s.parquet' % f, os.path.join(W, f + '.parquet'))
            t = pq.read_table(p)
            for i, (gt, img) in enumerate(zip(t.column('ground_truth').to_pylist(), t.column('image').to_pylist())):
                g = json.loads(gt)
                tot = g['gt_parse'].get('total', {})
                if isinstance(tot, list):
                    tot = tot[0]
                total = whole(tot.get('total_price')) if isinstance(tot, dict) else None
                words = []
                for vl in g['valid_line']:
                    for w in vl['words']:
                        q = w['quad']
                        words.append((w['text'], min(q['x1'], q['x4']), min(q['y1'], q['y2']),
                                      max(q['x2'], q['x3']), max(q['y3'], q['y4'])))
                rid = 'cord-%s-%d-%03d' % (split, fi, i)
                write(out, rid, split, 'cord-words', total, None, None, rows_from_words(words))
                png = os.path.join(W, 'img', rid + '.png')
                if not os.path.exists(png):
                    open(png, 'wb').write(img['bytes'])
                jobs.append((png, os.path.join(W, 'ocr', rid), (rid, split, 'cord-tess', total, None, None)))
    for part, f in SROIE.items():
        p = fetch(HF + 'jsdnrs/ICDAR2019-SROIE/resolve/main/data/%s.parquet' % f, os.path.join(W, 'sroie-' + f + '.parquet'))
        for r in pq.read_table(p).to_pylist():
            key = r['key']
            if part == 'test':
                split = 'test'
            else:  # a fixed ~16% of SROIE train becomes dev (by key hash, so it never changes)
                split = 'dev' if int(hashlib.sha256(key.encode()).hexdigest(), 16) % 100 < 16 else 'train'
            e = r['entities']
            lines = [(w, b[0], b[1], b[2], b[3]) for w, b in zip(r['words'], r['bboxes'])]
            rid = 'sroie-' + key
            write(out, rid, split, 'sroie-words', whole(e.get('total')), days(e.get('date')), e.get('company'), lines)
            png = os.path.join(W, 'img', rid + '.png')
            if not os.path.exists(png):
                open(png, 'wb').write(r['image']['bytes'])
            jobs.append((png, os.path.join(W, 'ocr', rid),
                         (rid, split, 'sroie-tess', whole(e.get('total')), days(e.get('date')), e.get('company'))))
    if TESS:
        from concurrent.futures import ThreadPoolExecutor
        with ThreadPoolExecutor(os.cpu_count() or 2) as ex:
            results = list(ex.map(lambda j: tesseract_lines(j[0], j[1]), jobs))
        for (png, cache, h), lines in zip(jobs, results):
            write(out, h[0] + '-tess', h[1], h[2], h[3], h[4], h[5], lines)
    # RapidOCR readings, if ocr_rapid.py has been run: the closest thing to a phone's text reader.
    n = 0
    for png, _, h in jobs:
        f = os.path.join(W, 'rapid', h[0] + '.tsv')
        if os.path.exists(f):
            lines = [l.rstrip('\n').split('\t') for l in open(f)]
            lines = [(l[0], *map(int, l[1:])) for l in lines if len(l) == 5]
            write(out, h[0] + '-rapid', h[1], h[2].replace('tess', 'rapid'), h[3], h[4], h[5], lines)
            n += 1
print('photos', len(jobs), 'read by RapidOCR', n, file=sys.stderr)
