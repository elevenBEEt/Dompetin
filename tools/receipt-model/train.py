"""Trains one receipt model (total or shop). Dev tool, never shipped: the app only gets the exported trees.

    python3 -I train.py total|shop <features.csv> <out.rs>

Protocol (ADR 0010):
  * fit on split=train only; confidence measure and cut-offs come from split=dev only;
  * the test split is dropped on reading; `run.sh --score` scores the app on it after the model is committed.
Two small LightGBM forests: a ranker (lambdarank) that makes a receipt's candidates compete, and a checker (binary) that
says how likely the winner is to be right. compare.py is where these settings were chosen.
"""
import collections, csv, sys
import numpy as np
import lightgbm as lgb

TARGET, src, out_rs = sys.argv[1:4]
LEAVES = {'total': 16, 'shop': 8}[TARGET]
fam = lambda s: s.split('-')[0] if s.startswith(('cord', 'sroie', 'head')) else 'generated'
with open(src, newline='') as fh:
    rd = csv.reader(fh)
    names = next(rd)[6:]
    # Generated receipts name their shop after a label ("Penerima"), which the app reads without the model.
    rows = [r for r in rd if r[1] != 'test' and not (TARGET == 'shop' and fam(r[2]) == 'generated')]
by = collections.OrderedDict()
for i, r in enumerate(rows):
    by.setdefault((r[1], r[0], r[2]), []).append(i)
groups, order = [], []
for (split, rid, source), idx in by.items():
    groups.append((split, rid, source, np.arange(len(order), len(order) + len(idx))))
    order += idx
rows = [rows[i] for i in order]
X = np.array([[float(v) for v in r[6:]] for r in rows], dtype=np.float32)
y = np.array([int(r[5]) for r in rows])
value = np.array([r[3] for r in rows])
TR = [g for g in groups if g[0] == 'train']
DEV = [g for g in groups if g[0] == 'dev']

# Each receipt weighs the same however many numbers it prints; CORD and SROIE 3 each, all generated layouts together 2.
per = collections.Counter(g[2] for g in TR)
fams = collections.Counter(fam(s) for s in per)
FAMILY = {'cord': 3.0, 'sroie': 3.0, 'generated': 2.0, 'head': 3.0}
weight = lambda g: FAMILY[fam(g[2])] / fams[fam(g[2])] / per[g[2]]


def fit(objective, gs, per_row):
    idx = np.concatenate([g[3] for g in gs])
    w = np.concatenate([np.full(len(g[3]), weight(g) / (len(g[3]) if per_row else 1)) for g in gs])
    params = dict(objective=objective, num_leaves=LEAVES, learning_rate=0.05, min_data_in_leaf=20, feature_fraction=0.5,
                  bagging_fraction=0.8, bagging_freq=1, lambda_l2=1.0, num_threads=4, verbose=-1, seed=0,
                  deterministic=True, force_row_wise=True)
    group = None if per_row else [len(g[3]) for g in gs]
    return lgb.train(params, lgb.Dataset(X[idx], y[idx], weight=w / w.mean(), group=group), 300)


ranker = fit('lambdarank', [g for g in TR if y[g[3]].any()], False)
checker = fit('binary', TR, True)
score = ranker.predict(X, raw_score=True)
check = checker.predict(X)

# Per dev receipt: right?, softmax share of the picked value, lead over the next value, checker's probability.
res = []
for g in DEV:
    i = g[3]
    best = i[int(np.argmax(score[i]))]
    share = np.exp(score[i] - score[i].max())
    same = value[i] == value[best]
    other = score[i][~same]
    res.append((g[2], bool(y[best]), share[same].sum() / share.sum(),
                score[best] - (other.max() if len(other) else -20.0), check[best]))
col = {n: names.index('rules_' + n) for n in ('pick', 'high', 'medium')}
rules = []
for g in DEV:
    hit = [i for i in g[3] if X[i, col['pick']] > 0.5]
    rules.append((g[2], bool(hit) and bool(y[hit[0]]), bool(hit) and (X[hit[0], col['high']] + X[hit[0], col['medium']]) > 0.5))
n = len(res)
print('%s: %d dev receipts, right %d (%.1f%%); rules right %d' % (TARGET, n, sum(r[1] for r in res), 100 * sum(r[1] for r in res) / n, sum(r[1] for r in rules)))
rules_hidden = sum(1 for _, ok, sure in rules if not ok and sure)
print('rules: right and not flagged %d, wrong and not flagged %d' % (sum(1 for _, ok, s in rules if ok and s), rules_hidden))
# Not flagged and wrong: for amounts at most 1% of receipts and never more than the rules; for shops at most 5%.
# Shops: in each family on its own, so easy receipts of one kind can't pay for mistakes on the other.
kinds = [res] if TARGET == 'total' else [[r for r in res if fam(r[0]) == f] for f in sorted({fam(r[0]) for r in res})]
budget = lambda rs: min(rules_hidden, n // 100) if TARGET == 'total' else len(rs) // 20


def cut(k, part):
    return max(cut_in(rs, k, budget(rs) // part) for rs in kinds)


def cut_in(rs, k, allowed):
    best, wrong = float('inf'), 0
    for r in sorted(rs, key=lambda r: -r[k]):
        wrong += not r[1]
        if wrong > allowed:
            break
        best = r[k]
    return float(best)


options = []
for k, label in ((2, 'Share'), (3, 'Lead'), (4, 'Checker')):
    med, high = cut(k, 1), cut(k, 3)
    kept = sum(1 for r in res if r[1] and r[k] >= med)
    print('  %-8s right and not flagged %4d, wrong and not flagged %3d' % (label, kept, sum(1 for r in res if not r[1] and r[k] >= med)))
    options.append((kept, label, k, high, med))
kept, label, k, high, med = max(options)
print('confidence:', label, 'high %.4f medium %.4f' % (high, med))
for s in sorted(set(r[0] for r in res)):
    rs = [r for r in res if r[0] == s]
    print('  %-26s %4d right %5.1f%%  hidden wrong %2d  not flagged %4d' % (s, len(rs), 100 * np.mean([r[1] for r in rs]), sum(1 for r in rs if not r[1] and r[k] >= med), sum(1 for r in rs if r[k] >= med)))


def f64(x):
    r = repr(float(x))
    return r if ('.' in r or 'e' in r or 'inf' in r) else r + '.0'


def export(o, name, booster):
    """Flat arrays; a leaf has LEFT = -1 and its value (learning rate included) in THRESHOLD. Numeric splits go left on <=."""
    feat, thr, left, right, starts = [], [], [], [], []

    def add(node):
        at = len(feat)
        feat.append(0), thr.append(0.0), left.append(-1), right.append(-1)
        if 'leaf_value' in node:
            thr[at] = node['leaf_value']
            return at
        assert node['decision_type'] == '<='
        feat[at], thr[at] = node['split_feature'], node['threshold']
        left[at] = add(node['left_child'])
        right[at] = add(node['right_child'])
        return at
    for t in booster.dump_model()['tree_info']:
        starts.append(len(feat))
        add(t['tree_structure'])
    assert len(feat) < 32767
    arr = lambda part, kind, vals: o.write('static %s_%s: [%s; %d] = [%s];\n' % (name, part, kind, len(vals), ', '.join(vals)))
    arr('TREES', 'u32', list(map(str, starts)))
    arr('FEATURE', 'u8', list(map(str, feat)))
    arr('THRESHOLD', 'f64', list(map(f64, thr)))
    arr('LEFT', 'i16', list(map(str, left)))
    arr('RIGHT', 'i16', list(map(str, right)))
    print(name, len(starts), 'trees', len(feat), 'nodes, about %d KB' % (len(feat) * 13 // 1024))
    return 'Forest { trees: &%s_TREES, feature: &%s_FEATURE, threshold: &%s_THRESHOLD, left: &%s_LEFT, right: &%s_RIGHT }' % ((name,) * 5)


with open(out_rs, 'w') as o:
    o.write('// @generated by tools/receipt-model/train.py from public receipt sets; do not edit by hand.\n')
    o.write('#![allow(clippy::unreadable_literal, clippy::excessive_precision)]\n\nuse crate::scorer::{Confidence, Forest, Model};\n\n')
    o.write('#[cfg(test)]\npub const FEATURE_NAMES: [&str; %d] = [%s];\n' % (len(names), ', '.join('"%s"' % s for s in names)))
    r = export(o, 'RANK', ranker)
    c = 'Some(%s)' % export(o, 'CHECK', checker) if label == 'Checker' else 'None'
    o.write('pub static MODEL: Model = Model { ranker: %s, checker: %s, confidence: Confidence::%s, high: %s, medium: %s };\n' % (r, c, label, f64(high), f64(med)))
    # Parity fixture: both forests' raw sums on dev rows, half of them winners.
    raw = checker.predict(X, raw_score=True)
    wins = [g[3][int(np.argmax(score[g[3]]))] for g in DEV]
    rng = np.random.default_rng(0)
    pick = list(rng.choice(wins, 20, replace=False)) + list(rng.choice(np.concatenate([g[3] for g in DEV]), 20, replace=False))
    o.write('\n#[cfg(test)]\npub static PARITY: [([f32; %d], f64, f64); %d] = [\n' % (len(names), len(pick)))
    for i in pick:
        o.write('    ([%s], %s, %s),\n' % (', '.join(f64(v) for v in X[i]), f64(score[i]), f64(raw[i])))
    o.write('];\n')
