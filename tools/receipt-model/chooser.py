"""Which way of choosing between the original's and the cleaned copy's total is best? Five-fold over the train and dev
photos: each photo is judged only by models that never saw it. Never reads the test split.
    python3 -I chooser.py <work>    needs feat.csv, two.csv, two_tot.tsv (run.sh, two_readings.py)
rule = the app's rule; sum = the ranker's scores for an amount added over both copies (no new model);
learned = a second ranker that sees both copies' numbers side by side, trained on out-of-fold first-stage scores."""
import collections, csv, sys, zlib
import numpy as np
import lightgbm as lgb

W, K = sys.argv[1], 5
TIER = {'-': 0, 'Low': 1, 'Medium': 2, 'High': 3}
photo = lambda rid: rid.rsplit('-', 1)[0] if rid.endswith(('-rapid', '-tess', '-words')) else rid
fold = lambda rid: zlib.crc32(photo(rid).encode()) % K
P = dict(learning_rate=0.05, min_data_in_leaf=20, feature_fraction=0.5, bagging_fraction=0.8, bagging_freq=1, lambda_l2=1.0,
         num_threads=4, verbose=-1, seed=0, deterministic=True, force_row_wise=True)


def table(path, keep):
    ids, X, y = [], [], []
    with open(path, newline='') as fh:
        rd = csv.reader(fh)
        next(rd)
        for r in rd:
            if r[1] != 'test' and keep(r[2]):
                ids.append((r[0], r[2], int(r[3]))), X.append(np.array(r[6:], dtype=np.float32)), y.append(int(r[5]))
    return ids, np.stack(X), np.array(y)


def rank(X, y, group, w, leaves, rounds):
    return lgb.train(dict(P, objective='lambdarank', num_leaves=leaves), lgb.Dataset(X, y, weight=w, group=group), rounds)


def groups(ids):
    g = collections.OrderedDict()
    for i, (rid, src, _) in enumerate(ids):
        g.setdefault((rid, src), []).append(i)
    return g


# Stage one: the app's ranker, refitted without the fold it will score. Weights as in train.py.
fids, FX, Fy = table(W + '/feat.csv', lambda s: True)
fam = lambda s: s.split('-')[0] if s.startswith(('cord', 'sroie')) else 'generated'
fg = groups(fids)
per = collections.Counter(s for _, s in fg)
fams = collections.Counter(fam(s) for s in per)
tids, TX, Ty = table(W + '/two.csv', lambda s: not s.endswith('|zoom'))
tg = groups(tids)
one = np.zeros(len(tids))
for k in range(K):
    gs = [(key, ix) for key, ix in fg.items() if fold(key[0]) != k and Fy[ix].any()]
    ix = np.concatenate([g for _, g in gs])
    w = np.concatenate([np.full(len(g), {'cord': 3, 'sroie': 3, 'generated': 2}[fam(s)] / fams[fam(s)] / per[s]) for (_, s), g in gs])
    m = rank(FX[ix], Fy[ix], [len(g) for _, g in gs], w / w.mean(), 16, 300)
    mine = np.array([i for i, (rid, _, _) in enumerate(tids) if fold(rid) == k])
    one[mine] = m.predict(TX[mine], raw_score=True)

pairs = collections.OrderedDict()
for (rid, src), ix in tg.items():
    s, reading = src.split('|')
    pairs.setdefault((rid, s), {})[reading] = ix
truth, have = {}, collections.defaultdict(dict)
for l in open(W + '/two_tot.tsv'):
    split, src, rid, t, v, tier, seen = l.rstrip('\n').split('\t')
    s, reading = src.split('|')
    if split != 'test' and reading != 'zoom':
        truth[rid, s] = int(t)
keys = [k for k in truth if k in pairs]
rows = {}
for key in keys:
    out = collections.OrderedDict()
    p = pairs[key]
    top = {}
    for reading, ix in p.items():
        for i in ix:
            v = tids[i][2]
            b = out.setdefault(v, {})
            if reading not in b or one[i] > one[b[reading]]:
                b[reading] = i
        top[reading] = max(one[i] for i in ix)
    r = []
    for v, b in out.items():
        blank = np.full(TX.shape[1], -1, np.float32)
        a, g = b.get('first'), b.get('gentle')
        s = [one[x] if x is not None else -9.0 for x in (a, g)]
        d = [one[x] - top[q] if x is not None else -9.0 for x, q in ((a, 'first'), (g, 'gentle'))]
        lite = np.float32([*s, *d, a is not None, g is not None, max(s), sum(s)])
        r.append((v, s, d, np.concatenate([TX[a] if a is not None else blank, TX[g] if g is not None else blank, lite]), lite))
    rows[key] = r
learned = {}
for name, col, leaves, rounds in (('learned small', 4, 6, 100), ('learned full', 3, 16, 200)):
    got = learned[name] = {}
    for k in range(K):
        tr = [q for q in keys if fold(q[0]) != k and any(r[0] == truth[q] for r in rows[q])]
        m = rank(np.stack([r[col] for q in tr for r in rows[q]]), np.array([int(r[0] == truth[q]) for q in tr for r in rows[q]]),
                 [len(rows[q]) for q in tr], np.ones(sum(len(rows[q]) for q in tr)), leaves, rounds)
        for q in keys:
            if fold(q[0]) == k:
                got[q] = m.predict(np.stack([r[col] for r in rows[q]]), raw_score=True)


def verdict(q, score):
    """right?, share of the picked amount (the confidence)"""
    i = int(np.argmax(score))
    e = np.exp(np.array(score) - score[i])
    return rows[q][i][0] == truth[q], 1 / e.sum()


def single(q, j):
    return verdict(q, [r[1][j] for r in rows[q]])


def rule(q):
    a, b = ([r[1][j] for r in rows[q]] for j in (0, 1))
    va, vb = rows[q][int(np.argmax(a))][0], rows[q][int(np.argmax(b))][0]
    (oka, ca), (okb, cb) = verdict(q, a), verdict(q, b)
    ok, c = (okb, cb) if cb > ca else (oka, ca)
    return ok, c if va == vb else c - 1


ways = {'original only': lambda q: single(q, 0), 'cleaned only': lambda q: single(q, 1), 'rule': rule,
        'sum': lambda q: verdict(q, [max(r[1][0], -9) + max(r[1][1], -9) for r in rows[q]]),
        'max': lambda q: verdict(q, [max(r[1]) for r in rows[q]]),
        'learned small': lambda q: verdict(q, learned['learned small'][q]), 'learned full': lambda q: verdict(q, learned['learned full'][q])}
srcs = sorted({k[1] for k in keys})
print('%d readings, %d photos; right %%, then right-and-sure when 1%% / 0.5%% of receipts may be wrong and sure' % (len(keys), len({photo(k[0]) for k in keys})))
print('%-15s' % '' + ''.join('%19s' % ('%s (%d)' % (s, sum(k[1] == s for k in keys))) for s in srcs))
res = {n: {q: f(q) for q in keys} for n, f in ways.items()}
for n, r in res.items():
    def sure(allowed):
        wrong = kept = 0
        for ok, c in sorted(r.values(), key=lambda x: -x[1]):
            wrong += not ok
            if wrong > allowed:
                break
            kept += ok
        return kept
    diff = ''
    if n != 'rule':
        up = sum(r[q][0] and not res['rule'][q][0] for q in keys)
        down = sum(not r[q][0] and res['rule'][q][0] for q in keys)
        diff = '  against rule: +%d -%d' % (up, down)
    print('%-15s' % n + ''.join('%18.1f%%' % (100 * np.mean([r[q][0] for q in keys if q[1] == s])) for s in srcs) +
          '  all %d  sure %d / %d' % (sum(x[0] for x in r.values()), sure(len(keys) // 100), sure(len(keys) // 200)) + diff)
