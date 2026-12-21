"""Dev-split comparison of trainers and objectives on the same features. Never reads the test split.
    python3 -I compare.py <features.csv>
Reports mean dev accuracy of cord / sroie / generated receipts, with SROIE also split into shops seen and not seen in
training (SROIE repeats shop layouts between its splits, which flatters any model), and the fitting time."""
import collections, csv, sys, time
import numpy as np
import lightgbm as lgb
from sklearn.ensemble import GradientBoostingClassifier

with open(sys.argv[1], newline='') as fh:
    rd = csv.reader(fh)
    names = next(rd)[6:]
    rows = [r for r in rd if r[1] != 'test']
shops = {}
if len(sys.argv) > 2:  # all.tsv: true shop per receipt
    for l in open(sys.argv[2]):
        if l.startswith('### '):
            h = l[4:].rstrip('\n').split('\t')
            shops[h[0]] = (h[1], h[5].lower())
seen = {s for split, s in shops.values() if split == 'train'}
by = collections.OrderedDict()
for i, r in enumerate(rows):
    by.setdefault((r[1], r[0], r[2]), []).append(i)
order = [i for k in sorted(by, key=lambda k: k[0]) for i in by[k]]
rows = [rows[i] for i in order]
X = np.array([[float(v) for v in r[6:]] for r in rows], dtype=np.float32)
y = np.array([int(r[5]) for r in rows])
fam = lambda s: s.split('-')[0] if s.startswith(('cord', 'sroie')) else 'generated'
groups, at = [], 0
for k in sorted(by, key=lambda k: k[0]):
    groups.append((k[0], k[1], k[2], at, at + len(by[k])))
    at += len(by[k])
per = collections.Counter(g[2] for g in groups if g[0] == 'train')
fams = collections.Counter(fam(s) for s in per)
W = {'cord': 3000., 'sroie': 3000., 'generated': 2000.}
gw = lambda g: W[fam(g[2])] / fams[fam(g[2])] / per[g[2]]
TR = [g for g in groups if g[0] == 'train']
DV = [g for g in groups if g[0] == 'dev']
idx = np.concatenate([np.arange(g[3], g[4]) for g in TR])
bin_w = np.concatenate([np.full(g[4] - g[3], gw(g) / (g[4] - g[3])) for g in TR])
bin_w = bin_w / bin_w.mean()
# Ranking can only learn from receipts that contain the right answer.
RK = [g for g in TR if y[g[3]:g[4]].any()]
ridx = np.concatenate([np.arange(g[3], g[4]) for g in RK])
rk_w = np.concatenate([np.full(g[4] - g[3], gw(g)) for g in RK])
rk_w = rk_w / rk_w.mean()


def show(name, s, secs):
    res = collections.defaultdict(list)
    for g in DV:
        ok = bool(y[g[3] + int(np.argmax(s[g[3]:g[4]]))])
        res[fam(g[2])].append(ok)
        if fam(g[2]) == 'sroie' and shops:
            res['sroie-seen' if shops[g[1]][1] in seen else 'sroie-new'].append(ok)
    main = np.mean([np.mean(res[f]) for f in ('cord', 'sroie', 'generated') if f in res])
    print('%-34s %.4f  %6.1fs  ' % (name, main, secs) + '  '.join('%s %.3f (%d)' % (k, np.mean(v), len(v)) for k, v in sorted(res.items())), flush=True)


def job(cfg):
    kind, size, n = cfg
    t = time.time()
    if kind == 'sklearn':
        m = GradientBoostingClassifier(n_estimators=n, max_depth=size, subsample=0.8, max_features=0.5, min_samples_leaf=5,
                                       random_state=0).fit(X[idx], y[idx], sample_weight=bin_w)
        return '%s depth=%d n=%d' % cfg, m.decision_function(X), time.time() - t
    p = dict(objective=kind, num_leaves=size, learning_rate=0.05, min_data_in_leaf=20, feature_fraction=0.5,
             bagging_fraction=0.8, bagging_freq=1, lambda_l2=1.0, num_threads=1, verbose=-1, seed=0)
    d = (lgb.Dataset(X[idx], y[idx], weight=bin_w) if kind == 'binary' else
         lgb.Dataset(X[ridx], y[ridx], weight=rk_w, group=[g[4] - g[3] for g in RK]))
    m = lgb.train(p, d, n)
    return 'lightgbm %s leaves=%d n=%d' % cfg, m.predict(X, raw_score=True, num_threads=1), time.time() - t


if __name__ == '__main__':
    import multiprocessing as mp
    jobs = [('sklearn', 4, 300)] + [(o, l, n) for o in ('binary', 'lambdarank', 'rank_xendcg')
                                    for l, n in ((8, 300), (16, 300), (31, 300))]
    with mp.get_context('fork').Pool(4) as pool:
        for r in pool.imap(job, jobs):
            show(*r)
