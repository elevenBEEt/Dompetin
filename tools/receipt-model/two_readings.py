"""Which way of using several readings of one photo is best? Trains on train, reports dev; never reads the test split.
    python3 -I two_readings.py build <work>     -> <work>/two.tsv (prepare.py format; sources <set>-<engine>|<reading>)
    python3 -I two_readings.py compare <work>   needs <work>/two.csv (features) and <work>/two_tot.tsv (totals)
Readings: first = photo as it is, gentle = cleaned copy, zoom = cleaned copy with the strip around "Total" read enlarged.
"""
import collections, csv, os, sys
import numpy as np

W = sys.argv[2]
SETS = ('cord', 'sroie')


def lines(path):
    out = []
    for l in open(path):
        p = l.rstrip('\n').split('\t')
        if len(p) == 5:
            out.append((p[0], *map(int, p[1:])))
    return out


def build():
    head, first, cur = {}, collections.defaultdict(list), None
    for l in open(W + '/receipts.tsv'):
        if l.startswith('### '):
            p = l[4:].rstrip('\n').split('\t')
            cur = None
            if p[1] != 'test' and p[2].split('-')[1] in ('rapid', 'tess'):
                cur = (p[0].rsplit('-', 1)[0], p[2])
                head[cur] = p
        elif cur:
            first[cur].append(l)
    n = 0
    with open(W + '/two.tsv', 'w') as o:
        for (rid, src), p in head.items():
            e = src.split('-')[1]
            g, z = ('%s/second/%s-%s/%s.tsv' % (W, e, k, rid) for k in ('gentle', 'zoom'))
            if not (os.path.exists(g) and os.path.exists(z)):
                continue
            n += 1
            g, z = lines(g), lines(z)
            if z:  # the strip's lines replace the page's lines that lie in it
                top, bottom = min(l[2] for l in z), max(l[4] for l in z)
                patched = [l for l in g if not top <= (l[2] + l[4]) / 2 <= bottom] + z
            else:
                patched = g
            for name, ls in (('first', first[rid, src]), ('gentle', g), ('zoom', patched)):
                o.write('### %s\t%s\t%s|%s\t%s\n' % (rid, p[1], src, name, '\t'.join(p[3:])))
                o.writelines(l if isinstance(l, str) else '\t'.join(map(str, l)) + '\n' for l in ls)
    print('photos x engines', n)


def compare():
    import lightgbm as lgb
    RANK = {'-': 0, 'Low': 1, 'Medium': 2, 'High': 3}
    tot = collections.defaultdict(dict)
    for l in open(W + '/two_tot.tsv'):
        split, src, rid, t, v, tier, seen = l.rstrip('\n').split('\t')
        s, r = src.split('|')
        tot[split, s, rid][r] = (v, RANK[tier], t)
    cand = collections.defaultdict(lambda: collections.defaultdict(dict))
    with open(W + '/two.csv', newline='') as fh:
        rd = csv.reader(fh)
        names = next(rd)[6:]
        Y = names.index('row_y') if 'row_y' in names else 11
        for r in rd:
            s, reading = r[2].split('|')
            f = np.array(r[6:], dtype=np.float32)
            d = cand[r[1], s, r[0]][reading]
            v = int(r[3])
            d.setdefault(v, []).append((f, int(r[5])))
    keys = [k for k in tot if len(tot[k]) == 3]

    def simple(k, a, b):
        x, y = tot[k][a], tot[k][b]
        best = x if x[1] >= y[1] else y
        return best[0] == best[2], (best[1] if x[0] == y[0] else min(best[1], 1)) > 1

    def rows(k, readings):
        """One row per amount, however many readings show it: best features of the first reading that has it + cross clues."""
        c, out = cand[k], []
        for v in {v for r in readings for v in c.get(r, {})}:
            have = [r for r in readings if v in c.get(r, {})]
            f, y = c[have[0]][v][-1]
            clue = []
            for r in readings:
                mine = c.get(r, {}).get(v)
                # what this reading says at the same height on the page, if not the same amount
                other = any(abs(g[0][Y] - f[Y]) < 0.015 for u, gs in c.get(r, {}).items() if u != v for g in gs)
                pick = tot[k][r]
                clue += [float(mine is not None), float(other and mine is None), float(pick[0] == str(v)), float(pick[1] if pick[0] == str(v) else 0),
                         float(len(mine) if mine else 0)]
            g = c[have[-1]][v][-1][0]
            out.append((np.concatenate([f, g, np.float32([len(have), *clue])]), y))
        return out

    def learned(readings, train_engine=None):
        tr = [k for k in keys if k[0] == 'train' and (not train_engine or k[1].endswith(train_engine))]
        data = {k: rows(k, readings) for k in keys}
        # the first stage has seen the train photos, so its picks look better there than they are: leave its own pick
        # clues out of the learned chooser's advantage by fitting on halves is not needed on dev, which it never saw
        g = [data[k] for k in tr if any(y for _, y in data[k])]
        X = np.stack([f for r in g for f, _ in r])
        y = np.array([y for r in g for _, y in r])
        w = np.concatenate([np.full(len(r), 1.0) for r in g])
        m = lgb.train(dict(objective='lambdarank', num_leaves=16, learning_rate=0.05, min_data_in_leaf=20, feature_fraction=0.5, bagging_fraction=0.8,
                           bagging_freq=1, lambda_l2=1.0, num_threads=4, verbose=-1, seed=0, deterministic=True, force_row_wise=True),
                      lgb.Dataset(X, y, weight=w, group=[len(r) for r in g]), 200)
        res = {}
        for k in keys:
            if k[0] == 'dev':
                r = data[k]
                res[k] = bool(r) and bool(r[int(np.argmax(m.predict(np.stack([f for f, _ in r]))))][1])
        return res

    dev = [k for k in keys if k[0] == 'dev']
    srcs = sorted({k[1] for k in dev})
    print('%-34s' % 'dev, amount right' + ''.join('%15s' % ('%s (%d)' % (s, sum(k[1] == s for k in dev))) for s in srcs) + '   not flagged: right / wrong')

    def show(name, ok, sure=None):
        print('%-34s' % name + ''.join('%14.1f%%' % (100 * np.mean([ok[k] for k in dev if k[1] == s])) for s in srcs) +
              ('   %d / %d' % (sum(ok[k] and sure[k] for k in dev), sum(not ok[k] and sure[k] for k in dev)) if sure else ''))
    for r in ('first', 'gentle', 'zoom'):
        show(r + ' only', {k: tot[k][r][0] == tot[k][r][2] for k in dev}, {k: tot[k][r][1] > 1 for k in dev})
    for r in ('gentle', 'zoom'):
        s = {k: simple(k, 'first', r) for k in dev}
        show('simple rule: first + ' + r, {k: v[0] for k, v in s.items()}, {k: v[1] for k, v in s.items()})
    show('learned, first only', learned(['first']))
    for rs in (['first', 'gentle'], ['first', 'zoom'], ['first', 'gentle', 'zoom']):
        show('learned: ' + ' + '.join(rs), learned(rs))
    show('learned f+g, trained on rapid only', learned(['first', 'gentle'], 'rapid'))
    show('learned f+g, trained on tess only', learned(['first', 'gentle'], 'tess'))
    best = {k: any(tot[k][r][0] == tot[k][r][2] for r in ('first', 'gentle')) for k in dev}
    show('ceiling: either pick right', best)


{'build': build, 'compare': compare}[sys.argv[1]]()
