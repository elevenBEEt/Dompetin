"""Does cleaning the photo before OCR help? Compares clean-ups on CORD photos (train + dev; never the test split).
    python3 -I cleanup.py <work> [photos per split]     -> <work>/cleanup.tsv, prepare.py format, scored by cleanup_score.py
Each photo is read by two engines, as it is ("real") and, for dev, also made worse with a fixed seed ("hard": tilt, shadow,
faded print, noise), after each clean-up in VARIANTS. The clean-ups use only OpenCV core + imgproc, so the app can do the same.
"""
import os

os.environ.update(OMP_NUM_THREADS='1', OPENBLAS_NUM_THREADS='1', OMP_THREAD_LIMIT='1')
import csv, multiprocessing as mp, subprocess, sys, tempfile, zlib
import cv2
import numpy as np

cv2.setNumThreads(1)
MAX_SIDE = 1600


def shrink(img, side=MAX_SIDE):
    k = side / max(img.shape[:2])
    return cv2.resize(img, None, fx=k, fy=k, interpolation=cv2.INTER_AREA) if k < 1 else img


def flatten(img):
    """Grey page divided by its own background: shadows and uneven light go, ink keeps its shades."""
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY) if img.ndim == 3 else img
    k = max(15, max(g.shape) // 40) | 1
    small = cv2.resize(g, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA)
    ks = max(5, k // 4) | 1
    bg = cv2.morphologyEx(small, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (ks, ks)))
    bg = cv2.GaussianBlur(bg, (ks * 2 + 1, ks * 2 + 1), 0)
    bg = cv2.resize(bg, (g.shape[1], g.shape[0]), interpolation=cv2.INTER_LINEAR)
    return cv2.divide(g, np.maximum(bg, 1), scale=255)


def stretch(g):
    """Gentle contrast: the darkest 1% becomes near black, paper stays white. Limited, so noise isn't blown up."""
    lo = min(float(np.percentile(g, 1)), 170.0)
    return np.clip((g.astype(np.float32) - lo) * (255.0 / (250.0 - lo)), 0, 255).astype(np.uint8)


def black_white(img):
    g = flatten(img)
    k = max(15, max(g.shape) // 40) | 1
    return cv2.adaptiveThreshold(cv2.GaussianBlur(g, (3, 3), 0), 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY, k, 12)


def clahe(img):
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    return cv2.createCLAHE(2.0, (8, 8)).apply(g)


def find_page(img):
    """The receipt's four corners, or None when not clearly found: a wrong crop loses text, no crop loses nothing."""
    k = 480 / max(img.shape[:2])
    s = cv2.resize(img, None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
    lab = cv2.cvtColor(s, cv2.COLOR_BGR2LAB)
    L = cv2.GaussianBlur(lab[:, :, 0], (7, 7), 0)
    _, m = cv2.threshold(L, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((15, 15), np.uint8))
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((9, 9), np.uint8))
    cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not cs:
        return None
    c = max(cs, key=cv2.contourArea)
    page = s.shape[0] * s.shape[1]
    hull = cv2.convexHull(c)
    if not 0.15 * page < cv2.contourArea(c) < 0.92 * page:
        return None
    quad = None
    for e in (0.02, 0.03, 0.05, 0.08):
        q = cv2.approxPolyDP(hull, e * cv2.arcLength(hull, True), True)
        if len(q) == 4:
            quad = q.reshape(4, 2).astype(np.float32)
            break
    if quad is None or cv2.contourArea(c) / max(cv2.contourArea(quad), 1) < 0.88 or cv2.contourArea(quad) < 0.9 * cv2.contourArea(hull):
        return None
    t = quad.sum(1)
    d = quad[:, 0] - quad[:, 1]
    q = np.float32([quad[t.argmin()], quad[d.argmax()], quad[t.argmax()], quad[d.argmin()]])  # tl tr br bl
    if len({tuple(p) for p in q}) < 4:
        return None
    return (q - q.mean(0)) * 1.02 / k + q.mean(0) / k


def cuts_text(img, q):
    """True if marks the size of letters lie outside the page: then it's a shadow's edge or a fold, not the paper's."""
    k = 1000 / max(img.shape[:2])
    s = cv2.resize(img, None, fx=min(k, 1), fy=min(k, 1), interpolation=cv2.INTER_AREA)
    ink = cv2.threshold(flatten(s), 215, 255, cv2.THRESH_BINARY_INV)[1]
    _, _, st, mid = cv2.connectedComponentsWithStats(ink, connectivity=8)
    w, h, a = st[:, 2], st[:, 3], st[:, 4]
    side = max(ink.shape)
    letter = (h > 0.006 * side) & (h < 0.05 * side) & (w < 0.08 * side) & (a > 0.15 * w * h) & (w > 1)
    poly = (q * min(k, 1)).astype(np.float32)
    out = sum(cv2.pointPolygonTest(poly, (float(x), float(y)), False) < 0 for x, y in mid[letter])
    return out > max(5, 0.12 * letter.sum())


def crop(img):
    q = find_page(img)
    if q is None or cuts_text(img, q):
        return img
    n = np.linalg.norm
    w = int(max(n(q[1] - q[0]), n(q[2] - q[3])))
    h = int(max(n(q[3] - q[0]), n(q[2] - q[1])))
    M = cv2.getPerspectiveTransform(q.astype(np.float32), np.float32([[0, 0], [w, 0], [w, h], [0, h]]))
    return cv2.warpPerspective(img, M, (w, h), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)


VARIANTS = {
    'as-is': lambda i: shrink(i),
    'clahe': lambda i: clahe(shrink(i)),
    'gentle': lambda i: stretch(flatten(shrink(i))),
    'black-white': lambda i: black_white(shrink(i)),
    'crop': lambda i: shrink(crop(i)),
    'crop+gentle': lambda i: stretch(flatten(shrink(crop(i)))),
}


def worsen(img, seed):
    r = np.random.default_rng(seed)
    img = shrink(img)
    h, w = img.shape[:2]
    f = img.astype(np.float32)
    f = 255 - (255 - f) * r.uniform(0.45, 0.8)  # faded print
    a, off = r.uniform(0, 2 * np.pi), r.uniform(-0.25, 0.25)
    y, x = np.mgrid[0:h, 0:w]
    side = ((x / w - 0.5) * np.cos(a) + (y / h - 0.5) * np.sin(a) - off) / r.uniform(0.02, 0.2)
    f *= (1 - r.uniform(0.35, 0.65) / (1 + np.exp(-side)))[:, :, None]  # a shadow with a soft or hard edge
    f = f * r.uniform(0.6, 0.95) + r.normal(0, r.uniform(2, 7), f.shape)
    s = np.float32([[0, 0], [w, 0], [w, h], [0, h]])
    ang = np.radians(r.uniform(-9, 9))
    R = np.float32([[np.cos(ang), -np.sin(ang)], [np.sin(ang), np.cos(ang)]])
    c = np.float32([w / 2, h / 2])
    d = (s - c) @ R.T * 0.88 + c + r.uniform(-0.05, 0.05, (4, 2)) * [w, h]
    M = cv2.getPerspectiveTransform(s, d.astype(np.float32))
    out = cv2.warpPerspective(np.clip(f, 0, 255).astype(np.uint8), M, (w, h), borderValue=(38, 46, 58))
    return cv2.imdecode(cv2.imencode('.jpg', out, [cv2.IMWRITE_JPEG_QUALITY, 70])[1], 1)


engine = None


def start():
    global engine
    import onnxruntime as ort
    make = ort.InferenceSession

    def single(*args, **kw):
        o = kw.get('sess_options') or ort.SessionOptions()
        o.intra_op_num_threads = o.inter_op_num_threads = 1
        kw['sess_options'] = o
        return make(*args, **kw)
    ort.InferenceSession = single
    from rapidocr_onnxruntime import RapidOCR
    engine = RapidOCR()


def rapid(img):
    if img.ndim == 2:
        img = cv2.cvtColor(img, cv2.COLOR_GRAY2BGR)
    res, _ = engine(img)
    return [(t, min(p[0] for p in b), min(p[1] for p in b), max(p[0] for p in b), max(p[1] for p in b)) for b, t, _ in res or []]


def tesseract(img):
    with tempfile.TemporaryDirectory() as d:
        cv2.imwrite(d + '/i.png', img)
        subprocess.run(['tesseract', d + '/i.png', d + '/o', '-l', 'ind+eng', '--psm', '4', 'tsv'], stderr=subprocess.DEVNULL)
        g = {}
        for r in csv.DictReader(open(d + '/o.tsv', newline=''), delimiter='\t', quoting=csv.QUOTE_NONE):
            if r['level'] == '5' and (r['text'] or '').strip() and float(r['conf']) >= 0:
                l, t, w, h = (int(r[k]) for k in ('left', 'top', 'width', 'height'))
                g.setdefault((r['block_num'], r['par_num'], r['line_num']), []).append((r['text'], l, t, l + w, t + h))
    out = []
    for ws in g.values():  # one line per word group, cut at wide gaps as prepare.py does
        ws.sort(key=lambda w: w[1])
        gap, seg = 1.5 * max(w[4] - w[2] for w in ws), [ws[0]]
        for w in ws[1:] + [None]:
            if w is None or w[1] - seg[-1][3] > gap:
                out.append((' '.join(s[0] for s in seg), min(s[1] for s in seg), min(s[2] for s in seg), max(s[3] for s in seg), max(s[4] for s in seg)))
                seg = [w]
            else:
                seg.append(w)
    return out


def job(a):
    png, rid, split, total, kind, variant = a
    img = cv2.imread(png)
    if kind == 'hard':
        img = worsen(img, zlib.crc32(rid.encode()))
    img = VARIANTS[variant](img)
    out = []
    for name, read in (('rapid', rapid), ('tess', tesseract)):
        out.append('### %s\t%s\t%s|%s|%s\t%s\t-\t-\n' % (rid, split, name, kind, variant, total))
        out += ['%s\t%d\t%d\t%d\t%d\n' % (t.replace('\t', ' ').replace('\n', ' '), *map(int, b)) for t, *b in read(img) if t.strip()]
    return ''.join(out)


if __name__ == '__main__':
    W, n = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 100
    pick = {'dev': [], 'train': []}
    for l in open(W + '/receipts.tsv'):
        if l.startswith('### cord-'):
            rid, split, source, total = l[4:].rstrip('\n').split('\t')[:4]
            if source == 'cord-words' and total != '-' and split in pick:
                pick[split].append((W + '/img/' + rid + '.png', rid, split, total))
    pick['train'] = pick['train'][::7]
    todo = [(*r, kind, v) for i in range(n) for split, kinds in (('dev', ('real', 'hard')), ('train', ('real',)))
            for r in pick[split][i:i + 1] for kind in kinds for v in VARIANTS]
    with mp.Pool(4, start) as pool, open(W + '/cleanup.tsv', 'w') as out:
        for i, r in enumerate(pool.imap(job, todo), 1):
            out.write(r)
            if i % 18 == 0:
                out.flush()
                print(i, '/', len(todo), flush=True)
