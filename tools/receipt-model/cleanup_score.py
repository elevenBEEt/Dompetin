"""Scores cleanup.py: receipt-model totals < cleanup.tsv | python3 -I cleanup_score.py
readable = the true total is among the amounts read; right = the app picked it; hidden = wrong and not flagged.
"a & b" reads the photo both ways: same amount -> the surer reading; different -> the surer one, but always flagged;
only one found an amount -> that one, flagged."""
import collections, sys

RANK = {'-': 0, 'Low': 1, 'Medium': 2, 'High': 3}
by = collections.defaultdict(dict)
for l in sys.stdin:
    split, src, rid, t, v, tier, seen = l.rstrip('\n').split('\t')
    engine, kind, variant = src.split('|')
    by[engine, kind][rid, split, variant] = (v == t, RANK[tier], v, seen == '1')


def both(a, b):
    best = a if a[1] >= b[1] else b
    return (best[0], best[1] if a[2] == b[2] else min(best[1], 1), best[2], a[3] or b[3])


for (engine, kind), d in sorted(by.items()):
    vs = list(dict.fromkeys(k[2] for k in d))
    ids = [i for i in dict.fromkeys(k[:2] for k in d) if all((*i, v) in d for v in vs)]
    print('\n%s, %s photos (%d)%22s | readable | right | hidden | right, not flagged' % (engine, kind, len(ids), ''))
    rows = [(v, [d[(*i, v)] for i in ids]) for v in vs]
    rows += [('%s & %s' % (vs[0], v), [both(d[(*i, vs[0])], d[(*i, v)]) for i in ids]) for v in vs[1:]]
    for name, r in rows:
        n = len(r) or 1
        print('  %-34s %6.1f%%  %6.1f%%  %4d   %4d' % (name, 100 * sum(x[3] for x in r) / n, 100 * sum(x[0] for x in r) / n,
              sum(not x[0] and x[1] > 1 for x in r), sum(x[0] and x[1] > 1 for x in r)))
