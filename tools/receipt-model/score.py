"""Whole-app result from `receipt-model eval`: every receipt with a known total counts, unreadable ones as wrong.
    python3 -I score.py <eval.tsv> <split>"""
import collections, csv, sys
by = collections.OrderedDict()
for r in csv.reader(open(sys.argv[1], newline=''), delimiter='\t', quoting=csv.QUOTE_NONE):
    if r[1] == sys.argv[2]:
        by.setdefault(r[2], []).append(r)
print('%s: receipts | right: rules, model | wrong and NOT flagged: rules, model | right and not flagged: rules, model' % sys.argv[2])
total = collections.Counter()
for k, rs in list(by.items()) + [('ALL', [r for v in by.values() for r in v])]:
    row = []
    for v, t in ((4, 5), (6, 7)):
        sure = lambda r: r[t] in ('High', 'Medium')
        row.append((sum(r[v] == r[3] for r in rs), sum(r[v] != r[3] and sure(r) for r in rs), sum(r[v] == r[3] and sure(r) for r in rs)))
    a, b = row
    print('  %-23s %4d | %4d %4d (%.1f%% -> %.1f%%) | %3d %3d | %4d %4d' % (k, len(rs), a[0], b[0], 100*a[0]/len(rs), 100*b[0]/len(rs), a[1], b[1], a[2], b[2]))
