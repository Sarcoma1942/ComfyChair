import base64, glob, io
from PIL import Image
for f in sorted(glob.glob('/tmp/shots/*.png')):
    im = Image.open(f).convert('RGB'); crop = 'crop-' in f; crop or im.thumbnail((420, 940))
    b = io.BytesIO(); im.save(b, 'JPEG', quality=92 if crop else 60)
    d = base64.b64encode(b.getvalue()).decode()
    print('@@', f.split('/')[-1])
    for i in range(0, len(d), 4000): print('@=', d[i:i+4000])
    print('@.')
