"""Reads every photo with RapidOCR (Apache-2.0, offline models in the wheel): a closer stand-in for ML Kit than Tesseract.
Writes <work>/rapid/<id>.tsv (text, left, top, right, bottom). Resumable. Usage: python3 -I ocr_rapid.py <work> [workers]"""
import glob, multiprocessing as mp, os, sys

W = sys.argv[1]
engine = None


def start():
    global engine
    from rapidocr_onnxruntime import RapidOCR
    engine = RapidOCR(intra_op_num_threads=1, inter_op_num_threads=1)


def read(png):
    out = os.path.join(W, 'rapid', os.path.basename(png)[:-4] + '.tsv')
    if os.path.exists(out):
        return
    from PIL import Image
    import numpy as np
    img = Image.open(png).convert('RGB')
    img.thumbnail((1600, 1600))
    res, _ = engine(np.asarray(img)[:, :, ::-1])
    with open(out + '.part', 'w') as fh:
        for box, text, _conf in res or []:
            xs, ys = [p[0] for p in box], [p[1] for p in box]
            text = text.replace('\t', ' ').replace('\n', ' ').strip()
            if text:
                fh.write('%s\t%d\t%d\t%d\t%d\n' % (text, min(xs), min(ys), max(xs), max(ys)))
    os.rename(out + '.part', out)


if __name__ == '__main__':
    os.makedirs(os.path.join(W, 'rapid'), exist_ok=True)
    files = sorted(glob.glob(os.path.join(W, 'img', '*.png')))
    with mp.Pool(int(sys.argv[2]) if len(sys.argv) > 2 else 4, start) as pool:
        for i, _ in enumerate(pool.imap_unordered(read, files), 1):
            if i % 100 == 0:
                print(i, flush=True)
