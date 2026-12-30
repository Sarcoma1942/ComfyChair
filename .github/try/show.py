import base64, glob, io
from PIL import Image
for f in sorted(glob.glob('/tmp/shots/*.png')):
    im = Image.open(f).convert('RGB'); im.thumbnail((480, 1070))
    b = io.BytesIO(); im.save(b, 'JPEG', quality=60)
    d = base64.b64encode(b.getvalue()).decode()
    print('@@', f.split('/')[-1])
    for i in range(0, len(d), 4000): print('@=', d[i:i+4000])
    print('@.')
