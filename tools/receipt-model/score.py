"""Whole-app result from `receipt-model eval`. Every receipt whose truth is known counts; one left empty isn't right.
    python3 -I score.py <eval.tsv> <split>
date    = as printed, where 09/03 stays blank unless the receipt settles it
date-id = the same receipts with Indonesian words on them, so day-first is settled
shop    = right when at least 80% the same letters and digits (OCR typos allowed)"""
import collections, csv, sys
data = collections.OrderedDict()
for r in csv.reader(open(sys.argv[1], newline=''), delimiter='\t', quoting=csv.QUOTE_NONE):
    if r[1] == sys.argv[2]:
        data.setdefault(r[0], collections.OrderedDict()).setdefault(r[2], []).append(r)
sure = lambda t: t in ('High', 'Medium')
for field in ('total', 'date', 'date-id', 'shop'):
    by = data.get(field, {})
    if not by:
        continue
    groups = collections.OrderedDict((k, v) for k, v in by.items() if k.startswith(('cord', 'sroie', 'head')))
    for style in ('synth', 'hard'):
        rows = [r for k, v in by.items() if k.startswith(style) for r in v]
        if rows:
            groups['e-receipts ' + ('clean' if style == 'synth' else 'hard')] = rows
    groups['ALL'] = [r for v in by.values() for r in v]
    print('%s, %s: receipts | right: rules -> app | wrong and NOT flagged | right and not flagged' % (sys.argv[2], field))
    for k, rs in groups.items():
        c = lambda col, f: sum(1 for r in rs if f(r[col] == '1', r[col + 1]))
        ok = lambda o, t: o
        bad = lambda o, t: not o and sure(t)
        free = lambda o, t: o and sure(t)
        print('  %-17s %4d | %5.1f%% -> %5.1f%% | %3d -> %3d | %4d -> %4d' % (
            k, len(rs), 100 * c(4, ok) / len(rs), 100 * c(6, ok) / len(rs), c(4, bad), c(6, bad), c(4, free), c(6, free)))
