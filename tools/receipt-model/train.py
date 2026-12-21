"""Trains one scorer (total or shop). Dev tool, never shipped (needs numpy + scikit-learn; the app only gets the exported trees).

    python3 -I train.py total|shop <features.csv> <out.rs>

Protocol (ADR 0010):
  * fit on split=train only;
  * pick the model and the confidence thresholds on split=dev only;
  * the test split is never read here; `run.sh --score` scores the app on it after the model is committed.
A receipt counts as right when the highest-scoring candidate has the true total's value.
"""
import collections, csv, math, sys
import numpy as np
from sklearn.ensemble import GradientBoostingClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.preprocessing import StandardScaler

TARGET, src, out_rs = sys.argv[1:4]

with open(src, newline='') as fh:
    reader = csv.reader(fh)
    header = next(reader)
    rows = [r for r in reader if r[1] != 'test']
names = header[6:]
ids = np.array([r[0] for r in rows])
split = np.array([r[1] for r in rows])
source = np.array([r[2] for r in rows])
value = np.array([r[3] for r in rows])
y = np.array([int(r[5]) for r in rows])
X = np.array([[float(v) for v in r[6:]] for r in rows], dtype=np.float32)
rules_pick = X[:, names.index('rules_pick')] > 0.5
rules_tier = np.where(X[:, names.index('rules_high')] > 0.5, 'High',
                      np.where(X[:, names.index('rules_medium')] > 0.5, 'Medium',
                               np.where(X[:, names.index('rules_low')] > 0.5, 'Low', '-')))

# Receipts with no candidates never reach this file; count them from the eval dump instead (see run.sh).
groups = collections.OrderedDict()
for i, rid in enumerate(ids):
    groups.setdefault(rid, []).append(i)


def picks(scores, which):
    """Per receipt in `which` split: (receipt id, source, picked value is right, p of the pick, margin).
    margin = p of the pick minus the best p among candidates with a *different* value."""
    res = []
    for rid, idx in groups.items():
        if split[idx[0]] != which:
            continue
        best = max(idx, key=lambda i: scores[i])
        other = max((scores[i] for i in idx if value[i] != value[best]), default=0.0)
        res.append((rid, source[idx[0]], bool(y[best]), float(scores[best]), float(scores[best] - other)))
    return res


def accuracy(res):
    return sum(r[2] for r in res) / max(len(res), 1)


def balanced(res):
    """Mean accuracy of the families, so easy generated receipts can't decide which model wins."""
    by = collections.defaultdict(list)
    for r in res:
        by[family(r[1])].append(r)
    return sum(map(accuracy, by.values())) / len(by)


tr = split == 'train'
# Each receipt weighs the same, however many numbers it prints. CORD and SROIE weigh 3 each, all generated layouts
# together 2: real receipts lead.
def family(src_):
    return src_.split('-')[0] if src_.startswith(('cord', 'sroie')) else 'generated'


sources_in = collections.Counter(family(s_) for s_ in set(source[tr]))
FAMILY = {'cord': 3000.0, 'sroie': 3000.0, 'generated': 2000.0}
w = np.zeros(len(y))
receipts_per_source = collections.Counter(source[idx[0]] for idx in groups.values() if split[idx[0]] == 'train')
for rid, idx in groups.items():
    if split[idx[0]] == 'train':
        for i in idx:
            w[i] = FAMILY[family(source[i])] / sources_in[family(source[i])] / len(idx) / receipts_per_source[source[i]]

candidates = []
scaler = StandardScaler().fit(X[tr])
for c in (0.1, 1.0, 10.0):
    m = LogisticRegression(C=c, max_iter=5000).fit(scaler.transform(X[tr]), y[tr], sample_weight=w[tr])
    s = m.predict_proba(scaler.transform(X))[:, 1]
    candidates.append(('logreg C=%g' % c, None, s))


def fit(shape):
    n, d, leaf = shape
    return GradientBoostingClassifier(n_estimators=n, max_depth=d, learning_rate=0.1, subsample=0.8, max_features=0.5,
                                      min_samples_leaf=leaf, random_state=0).fit(X[tr], y[tr], sample_weight=w[tr])


shapes = [(150, 3, 5), (150, 4, 5), (300, 3, 5), (300, 4, 5), (300, 4, 20), (300, 5, 20)]
from concurrent.futures import ThreadPoolExecutor
with ThreadPoolExecutor(4) as ex:
    for shape, m in zip(shapes, ex.map(fit, shapes)):
        candidates.append(('trees n=%d depth=%d leaf=%d' % shape, m, m.predict_proba(X)[:, 1]))

print('dev accuracy, mean of cord / sroie / generated, then per source')
for name, m, s in candidates:
    dev = picks(s, 'dev')
    by = collections.defaultdict(list)
    for r in dev:
        by[r[1]].append(r)
    print('  %-28s %.3f   ' % (name, balanced(dev)) + '  '.join('%s %.3f' % (k, accuracy(v)) for k, v in sorted(by.items())))
# Only tree models are exported (pure lookups in Rust); the linear ones are a baseline. Rule fixed in advance:
# the smallest tree model within 0.5 points of the best dev accuracy.
trees = [c for c in candidates if c[1] is not None]
best_acc = max(balanced(picks(c[2], 'dev')) for c in trees)
name, model, scores = min((c for c in trees if balanced(picks(c[2], 'dev')) >= best_acc - 0.005),
                          key=lambda c: sum(e.tree_.node_count for e in c[1].estimators_[:, 0]))
print('chosen on dev:', name)

# Confidence tiers from dev. High: right >= 99% of the time on dev. Medium: the lowest cut-off at which the model hides
# no more wrong totals (wrong and not flagged) on dev than the hand-written rules do on the same receipts. Below
# Medium: Low ("Check this"). Two measures are tried (p of the pick, margin to the next different value); the one
# leaving more right answers unflagged on dev is kept.
dev = picks(scores, 'dev')


def rules_results(which):
    out = []
    for rid, idx in groups.items():
        if split[idx[0]] != which:
            continue
        chosen = [i for i in idx if rules_pick[i]]
        ok = bool(chosen) and bool(y[chosen[0]])
        out.append((source[idx[0]], ok, rules_tier[chosen[0]] if chosen else '-'))
    return out


rules_dev = rules_results('dev')
rules_wrong = sum(1 for _, ok, t in rules_dev if not ok and t in ('High', 'Medium'))
# A wrong amount must never slip through more often than with the rules. Shop rules call nearly everything sure, so
# there the bar is absolute: right at least 95% of the time when not flagged.
budget = rules_wrong
print('rules on dev: right and not flagged %d, wrong and not flagged %d'
      % (sum(1 for _, ok, t in rules_dev if ok and t in ('High', 'Medium')), rules_wrong))


def high_cut(res, k):
    ordered = sorted(res, key=lambda r: -r[k])
    best, right = float('inf'), 0
    for n, r in enumerate(ordered, 1):
        right += r[2]
        if right / n >= 0.99:
            best = r[k]
    return best


def medium_cut(res, k):
    ordered = sorted(res, key=lambda r: -r[k])
    best, wrong = float('inf'), 0
    if TARGET == 'shop':
        right = 0
        for n, r in enumerate(ordered, 1):
            right += r[2]
            if right / n >= 0.95:
                best = r[k]
        return best
    for r in ordered:
        wrong += not r[2]
        if wrong > budget:
            break
        best = r[k]
    return best


choices = []
for k, label in ((3, 'p'), (4, 'margin')):
    hi, med = high_cut(dev, k), medium_cut(dev, k)
    hi = max(hi, med)
    kept = sum(1 for r in dev if r[2] and r[k] >= med)
    wrong = sum(1 for r in dev if not r[2] and r[k] >= med)
    print('  measure %-6s High >= %.4f Medium >= %.4f: right and not flagged %d, wrong and not flagged %d'
          % (label, hi, med, kept, wrong))
    choices.append((kept, -wrong, k, label, hi, med))
_, _, measure, measure_name, t_high, t_med = max(choices)
print('confidence measure:', measure_name)


def tier(r):
    return 'High' if r[measure] >= t_high else 'Medium' if r[measure] >= t_med else 'Low'


def report(which):
    res = picks(scores, which)
    by = collections.defaultdict(list)
    for r in res:
        by[r[1]].append(r)
    rules_by = collections.defaultdict(list)
    for src_, ok, t in rules_results(which):
        rules_by[src_].append((ok, t))
    print('%s split (receipts with at least one number): source, receipts, rules right / wrong-not-flagged, '
          'model right / wrong-not-flagged / flagged; then right-and-not-flagged rules vs model' % which)
    for k in sorted(by):
        m = by[k]
        rr = rules_by[k]
        print('  %-24s %4d   rules %5.1f%% / %3d   model %5.1f%% / %3d / %3d' % (
            k, len(m), 100 * sum(o for o, _ in rr) / len(rr), sum(1 for o, t in rr if not o and t in ('High', 'Medium')),
            100 * accuracy(m), sum(1 for r in m if not r[2] and tier(r) != 'Low'),
            sum(1 for r in m if tier(r) == 'Low')) + '   auto %3d vs %3d' % (
            sum(1 for o, t in rr if o and t in ('High', 'Medium')), sum(1 for r in m if r[2] and tier(r) != 'Low')))


report('dev')

importances = sorted(zip(model.feature_importances_, names), reverse=True)[:12]
print('top features:', ', '.join('%s %.3f' % (n, v) for v, n in importances))

# Export: every tree as flat arrays. Leaf values already carry the learning rate; init is the prior log-odds.
feat, thr, left, right = [], [], [], []
starts = []
for est in model.estimators_[:, 0]:
    t = est.tree_
    starts.append(len(feat))
    base = len(feat)
    for node in range(t.node_count):
        is_leaf = t.children_left[node] == -1
        feat.append(0 if is_leaf else int(t.feature[node]))
        # A leaf (LEFT = -1) keeps its value, learning rate included, in THRESHOLD.
        thr.append(float(t.value[node][0][0]) * model.learning_rate if is_leaf else float(t.threshold[node]))
        left.append(-1 if is_leaf else base + int(t.children_left[node]))
        right.append(-1 if is_leaf else base + int(t.children_right[node]))
init = float(model._raw_predict_init(X[:1])[0][0])

# Parity fixtures: feature vectors from dev with sklearn's own probability, checked by a Rust test.
rng = np.random.default_rng(0)
dev_idx = np.flatnonzero(split == 'dev')
fix = rng.choice(dev_idx, size=min(40, len(dev_idx)), replace=False)
fix_p = model.predict_proba(X[fix])[:, 1]


def f64(x):
    r = repr(float(x))
    return r if ('.' in r or 'e' in r or 'inf' in r) else r + '.0'


with open(out_rs, 'w') as o:
    o.write('// @generated by tools/receipt-model/train.py from public receipt sets; do not edit by hand.\n')
    o.write('// Model: %s, %d features, trained on the train split, thresholds from the dev split.\n' % (name, len(names)))
    o.write('#![allow(clippy::unreadable_literal, clippy::excessive_precision)]\n\nuse crate::scorer::Forest;\n\n')
    o.write('#[cfg(test)]\npub const FEATURE_NAMES: [&str; %d] = [%s];\n' % (len(names), ', '.join('"%s"' % n for n in names)))
    arr = lambda label, kind, vals: o.write('static %s: [%s; %d] = [%s];\n' % (label, kind, len(vals), ', '.join(vals)))
    arr('TREES', 'u32', list(map(str, starts)))
    arr('FEATURE', 'u8', list(map(str, feat)))
    arr('THRESHOLD', 'f64', list(map(f64, thr)))
    arr('LEFT', 'i16', list(map(str, left)))
    arr('RIGHT', 'i16', list(map(str, right)))
    o.write('/// Confidence measure: %s.\npub static MODEL: Forest = Forest { init: %s, margin: %s, high: %s, medium: %s, '
            'trees: &TREES, feature: &FEATURE, threshold: &THRESHOLD, left: &LEFT, right: &RIGHT };\n'
            % (measure_name, f64(init), 'true' if measure == 4 else 'false', f64(t_high), f64(t_med)))
    o.write('\n#[cfg(test)]\npub static PARITY: [([f32; %d], f64); %d] = [\n' % (len(names), len(fix)))
    for i, p in zip(fix, fix_p):
        o.write('    ([%s], %s),\n' % (', '.join(f64(v) for v in X[i]), f64(p)))
    o.write('];\n')
assert len(feat) < 32767
print('wrote', out_rs, '(%d trees, %d nodes)' % (len(starts), len(feat)))
