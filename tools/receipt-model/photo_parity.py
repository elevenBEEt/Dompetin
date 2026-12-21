"""Is the app's clean-up (native/photo) the one that was measured (cleanup.py)?  python3 -I photo_parity.py <clean-host> <image>..."""
import importlib.util, os, subprocess, sys
import cv2
import numpy as np
spec = importlib.util.spec_from_file_location('cleanup', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'cleanup.py'))
c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c)
worst = 0
for f in sys.argv[2:]:
    img = c.shrink(cv2.imread(f))
    h, w = img.shape[:2]
    raw = subprocess.run([sys.argv[1], str(w), str(h)], input=cv2.cvtColor(img, cv2.COLOR_BGR2RGBA).tobytes(), capture_output=True, check=True).stdout
    d = np.abs(np.frombuffer(raw, np.uint8).reshape(h, w).astype(int) - c.stretch(c.flatten(img)).astype(int))
    worst = max(worst, int(d.max()))
    print('%s biggest difference %d of 255, pixels off by more than 2: %.3f%%' % (os.path.basename(f), d.max(), 100 * (d > 2).mean()))
sys.exit(worst > 8)
