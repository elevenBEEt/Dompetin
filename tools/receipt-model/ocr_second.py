"""Second looks at the training photos (train + dev only; `--test` does the test photos, once, after freezing).
    python3 -I ocr_second.py <work> [--test] [--quick]      --quick: only the cleaned copy, only RapidOCR
<work>/second/<engine>-gentle/<id>.tsv : the whole photo again after the gentle clean-up (cleanup.py)
<work>/second/<engine>-zoom/<id>.tsv   : only the strip around "Total", cleaned and enlarged
Coordinates are those of the first reading (rapid: photo shrunk to 1600 px, tess: full photo), so the same price sits in the
same place. Resumable."""
import importlib.util, os, sys
spec = importlib.util.spec_from_file_location('cleanup', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'cleanup.py'))
c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c)
import multiprocessing as mp, re
import cv2

W = sys.argv[1]
QUICK = '--quick' in sys.argv
LABEL = re.compile(r'\b(grand\s*)?t[o0]ta[l1i]|\bjumlah|\btagihan|\bbayar|\bamount', re.I)
SUB = re.compile(r'sub|item|qty|disc|quant', re.I)


def strip(first, h, w):
    """Rows from just above the first total label to a little below the last one, in the first reading's coordinates."""
    hits = [l for l in first if LABEL.search(l[0]) and not SUB.search(l[0])]
    if not hits:
        return None
    tall = sorted(l[4] - l[2] for l in hits)[len(hits) // 2]
    top, bottom = min(l[2] for l in hits) - 1.5 * tall, max(l[4] for l in hits) + 1.5 * tall
    if bottom - top > 0.4 * h:  # labels all over the page: keep to the last one
        top, bottom = hits[-1][2] - 2 * tall, hits[-1][4] + 2 * tall
    return max(0, int(top)), min(h, int(bottom)), tall


def save(path, lines):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path + '.part', 'w') as fh:
        for t, *b in lines:
            t = t.replace('\t', ' ').replace('\n', ' ').strip()
            if t:
                fh.write('%s\t%d\t%d\t%d\t%d\n' % (t, *map(round, b)))
    os.rename(path + '.part', path)


def job(rid):
    done = [W + '/second/%s-%s/%s.tsv' % (e, k, rid) for e in (('rapid',) if QUICK else ('rapid', 'tess')) for k in (('gentle',) if QUICK else ('gentle', 'zoom'))]
    if all(map(os.path.exists, done)):
        return
    img = cv2.imread(W + '/img/' + rid + '.png')
    small = c.shrink(img)
    page = c.stretch(c.flatten(small))
    k = max(img.shape[:2]) / max(small.shape[:2])
    for e, read, unit in (('rapid', c.rapid, 1.0), ('tess', c.tesseract, k)):
        if QUICK and e != 'rapid':
            continue
        full = [(t, *(v * unit for v in b)) for t, *b in read(page)]
        save(W + '/second/%s-gentle/%s.tsv' % (e, rid), full)
        if QUICK:
            continue
        zoom, s = [], strip([(t, *(v / unit for v in b)) for t, *b in full], *small.shape[:2])
        if s:
            top, bottom, tall = s
            part = img[int(top * k):int(bottom * k)]
            up = min(4.0, max(1.0, 44 / max(tall * k, 1)))  # letters about 44 px tall, from the full-size photo
            part = cv2.resize(part, None, fx=up, fy=up, interpolation=cv2.INTER_CUBIC)
            zoom = [(t, *((v / up / k + (top if i % 2 else 0)) * unit for i, v in enumerate(b))) for t, *b in read(c.stretch(c.flatten(part)))]
        save(W + '/second/%s-zoom/%s.tsv' % (e, rid), zoom)


if __name__ == '__main__':
    want = {'test'} if '--test' in sys.argv else {'train', 'dev'}
    ids = [l[4:].split('\t') for l in open(W + '/receipts.tsv') if l.startswith('### ')]
    ids = [p[0] for p in ids if p[1] in want and p[2] in ('cord-words', 'sroie-words')]
    with mp.Pool(4, c.start) as pool:
        for i, _ in enumerate(pool.imap_unordered(job, ids, chunksize=4), 1):
            if i % 50 == 0:
                print(i, '/', len(ids), flush=True)
