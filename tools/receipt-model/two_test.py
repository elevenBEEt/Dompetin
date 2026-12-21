"""Pairs the test photos' two readings (ocr_second.py --test --quick) for `receipt-model eval2`. Run once, after freezing.
    python3 -I two_test.py <work>   -> <work>/two_test.tsv"""
import os, sys
W, cur, buf, n = sys.argv[1], None, {}, 0
for l in open(W + '/receipts.tsv'):
    if l.startswith('### '):
        p, cur = l[4:].rstrip('\n').split('\t'), None
        if p[1] == 'test' and p[2].endswith('-rapid'):
            cur = p[0]
            buf[cur] = (p, [])
    elif cur:
        buf[cur][1].append(l)
with open(W + '/two_test.tsv', 'w') as o:
    for k, (p, ls) in buf.items():
        for name, x in (('first', ls), ('gentle', open(W + '/second/rapid-gentle/%s.tsv' % k.rsplit('-', 1)[0]).readlines())):
            o.write('### %s\t%s\t%s|%s\t%s\n' % (p[0], p[1], p[2], name, '\t'.join(p[3:])))
            o.writelines(x)
        n += 1
print('photos', n)
