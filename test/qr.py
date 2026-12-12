import sys, glob, os
try:
    import cv2
except ImportError:
    print("OpenCV not installed: QR read-back skipped"); sys.exit(0)
bad = []
files = glob.glob(os.path.join(sys.argv[1], '*.pbm'))
for f in files:
    img = cv2.imread(f, cv2.IMREAD_GRAYSCALE)
    text, _, _ = cv2.QRCodeDetector().detectAndDecode(img)
    if text != open(f[:-4] + '.txt').read():
        bad.append(os.path.basename(f))
print("QR read back:", len(files) - len(bad), "of", len(files), "failed:", bad)
sys.exit(1 if bad else 0)
