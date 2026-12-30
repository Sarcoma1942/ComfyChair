"""Pretty stand-in pictures and clips, so the screenshots look like the real thing"""
import os, subprocess, sys, numpy as np
from PIL import Image, ImageDraw, ImageFilter
PAL = [((24,30,72),(240,130,90),(40,34,60)), ((90,170,220),(250,235,200),(50,110,80)), ((60,20,60),(250,170,120),(30,16,40)), ((20,60,80),(170,220,210),(14,40,50)), ((250,180,90),(255,240,200),(150,80,50)), ((30,30,40),(110,120,150),(12,12,20)), ((130,90,160),(250,200,220),(60,40,90)), ((10,40,30),(180,210,120),(8,26,20))]
def scene(i, w, h):
    top, low, hill = PAL[i % len(PAL)]; r = np.random.RandomState(i); t = np.linspace(0, 1, h)[:, None, None]
    im = Image.fromarray(((1 - t) * np.array(top) + t * np.array(low)).repeat(w, 1).astype('uint8')); d = ImageDraw.Draw(im)
    s = int(min(w, h) * .13); x, y = int(w * r.uniform(.25, .75)), int(h * r.uniform(.25, .45)); d.ellipse((x - s, y - s, x + s, y + s), fill=(255, 244, 214))
    for k in range(4):
        b = h * (.55 + k * .1); c = tuple(int(a + (z - a) * (k + 1) / 4.5) for a, z in zip(low, hill)); f = r.uniform(1, 3); p = r.uniform(0, 6)
        d.polygon([(0, h)] + [(q, b + np.sin(q / w * f * 6 + p) * h * .05 + np.sin(q / w * 17 + p) * h * .012) for q in range(0, w + 8, 8)] + [(w, h)], fill=c)
    if i % 3 != 2: person(d, int(w * r.uniform(.35, .65)), int(h * .97), h * .5, PAL[(i + 3) % len(PAL)])
    return im
def person(d, x, y, h, p):
    r = h * .1; skin = [(236, 196, 166), (150, 104, 76), (205, 160, 126)][int(x) % 3]
    d.rounded_rectangle((x - r * 1.5, y - h * .68, x + r * 1.5, y - h * .1), r, fill=p[1]); d.rectangle((x - r * .95, y - h * .2, x - r * .1, y), fill=p[0]); d.rectangle((x + r * .1, y - h * .2, x + r * .95, y), fill=p[0])
    d.ellipse((x - r * 1.15, y - h * .97, x + r * 1.15, y - h * .7), fill=p[2]); d.ellipse((x - r * .85, y - h * .92, x + r * .85, y - h * .7), fill=skin)
def face(i):
    top, low, hill = PAL[i]; im = Image.new('RGB', (800, 1000), low); d = ImageDraw.Draw(im); person(d, 400, 1900, 1850, (top, PAL[(i + 2) % 8][1], hill)); return im
def clip(i, out, w=864, h=480, secs=4, rate=24, src='/tmp/art'):
    os.makedirs(os.path.dirname(out), exist_ok=True); p = f'{src}_{i % 8}_{w}.png'
    if not os.path.exists(p): scene(i, int(w * 1.25), int(h * 1.25)).save(p)
    subprocess.run(f"ffmpeg -y -loglevel error -loop 1 -i {p} -f lavfi -i sine=f={220 + i * 40}:d={secs} -vf \"crop={w}:{h}:'(iw-ow)*t/{secs}':'(ih-oh)/2'\" -t {secs} -r {rate} -pix_fmt yuv420p -c:v libx264 -preset ultrafast -c:a aac {out}", shell=True)
