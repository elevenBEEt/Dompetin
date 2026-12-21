"""Does the photo clean-up hurt screenshots? Draws generated e-receipts (dev layouts only) as phone screens and reads them twice.
    python3 -I screens.py <work> [per layout]   -> <work>/screens.tsv, scored like two readings (receipt-model eval2)"""
import importlib.util, multiprocessing as mp, os, sys
spec = importlib.util.spec_from_file_location('cleanup', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'cleanup.py'))
c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c)
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

FONT = '/home/user/Dompetin/android/core/designsystem/src/main/res/font/inter_variable.ttf'
THEMES = {'light': ((255, 255, 255), (28, 28, 30), (0, 110, 200)), 'dark': ((18, 18, 20), (236, 236, 240), (0, 110, 200)),
          'grey': ((242, 244, 247), (40, 44, 52), (16, 150, 80)), 'colour': ((0, 96, 175), (255, 255, 255), (0, 70, 140))}


def draw(lines, theme):
    bg, ink, band = THEMES[theme]
    right, bottom = max(l[3] for l in lines), max(l[4] for l in lines)
    k = 1080 / (right + 60)
    img = Image.new('RGB', (1080, int((bottom + 120) * k)), bg)
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, 1080, int(lines[0][4] * k + 14)), fill=band)
    for i, (t, l, tp, r, b) in enumerate(lines):
        size = max(20, int((b - tp) * k * 0.72))
        f = ImageFont.truetype(FONT, size)
        while size > 14 and d.textlength(t, font=f) > (r - l) * k * 1.05:
            size -= 1
            f = ImageFont.truetype(FONT, size)
        d.text((l * k, tp * k), t, font=f, fill=(255, 255, 255) if i == 0 else ink)
    return cv2.cvtColor(np.asarray(img), cv2.COLOR_RGB2BGR)


def job(a):
    head, lines, theme = a
    img = c.shrink(draw(lines, theme))
    out = ''
    for name, i in (('first', img), ('gentle', c.stretch(c.flatten(img)))):
        out += '### %s\t%s\t%s|%s\t%s\n' % (head[0], head[1], theme, name, '\t'.join(head[3:]))
        out += ''.join('%s\t%d\t%d\t%d\t%d\n' % (t.replace('\t', ' '), *b) for t, *b in c.rapid(i) if t.strip())
    return out


if __name__ == '__main__':
    W, n = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 20
    todo, cur, count = [], None, {}
    for l in open(W + '/synth.tsv'):
        if l.startswith('### '):
            h = l[4:].rstrip('\n').split('\t')
            count[h[2]] = count.get(h[2], 0) + 1
            cur = [] if h[1] == 'dev' and h[2].startswith('synth') and count[h[2]] <= n else None
            if cur is not None:
                todo.append((h, cur))
        elif cur is not None:
            p = l.rstrip('\n').split('\t')
            cur.append((p[0], *map(int, p[1:])))
    todo = [(h, ls, t) for h, ls in todo for t in THEMES]
    cv2.imwrite(W + '/screens.png', np.hstack([cv2.resize(x if x.ndim == 3 else cv2.cvtColor(x, cv2.COLOR_GRAY2BGR), (270, 480))
                                               for a in todo[:4] for i in [draw(a[1], a[2])] for x in (i, c.stretch(c.flatten(i)))]))
    with mp.Pool(3, c.start) as pool, open(W + '/screens.tsv', 'w') as o:
        o.writelines(pool.imap(job, todo))
