import glob, io, json, os, re, subprocess, time, traceback
from PIL import Image, ImageDraw
PKG = 'sh.hnet.comfychair'
os.makedirs('/tmp/shots', exist_ok=True)
BEGAN = time.time()
def adb(*a, **k):
    try: return subprocess.run(['adb', *a], capture_output=True, timeout=60, **k)
    except subprocess.TimeoutExpired as e: print('SLOW', a[:3], flush=True); return subprocess.CompletedProcess(a, 1, b'', b'')
def sh(c): return adb('shell', c).stdout.decode(errors='replace')
n = 0
def shot(name):
    global n; n += 1
    open(f'/tmp/shots/{n:02d}-{name}.png', 'wb').write(adb('exec-out', 'screencap', '-p').stdout)
def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/d.xml'); x = sh('cat /sdcard/d.xml')
        if '<node' in x: break
        time.sleep(1)
    out = []
    for m in re.finditer(r'<node [^>]*>', x):
        t = m.group(0); g = lambda k: (re.search(rf' {k}="([^"]*)"', t) or [0, ''])[1]
        b = list(map(int, re.findall(r'\d+', g('bounds'))))
        if len(b) == 4: out.append(((g('text') or g('content-desc')).removeprefix('✓ '), b))
    return out
SHELF = True
def find(t, last=False, wait=6):
    end = time.time() + wait
    while True:
        hits = [b for s, b in nodes() if not (s in ('Anna', 'Ben') and b[1] < 740 and SHELF) and (s == t or (t.endswith('*') and s.startswith(t[:-1])))]
        if hits: return hits[-1 if last else 0]
        if time.time() > end: print('NOT FOUND', t, sorted({s for s, _ in nodes() if s})[:80]); shot('missing'); raise KeyError(t)
def mid(b): return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def tap(t, last=False): x, y = mid(find(t, last)); sh(f'input tap {x} {y}'); time.sleep(1.2)
def drag(a, b, last=False, hold=True):
    x, y = mid(find(a, last)); u, v = mid(find(b)) if isinstance(b, str) else b
    if not hold: sh(f'input swipe {x} {y} {u} {v} 1500')
    else:
        sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9)
        for i in range(1, 6): sh(f'input motionevent MOVE {x+(u-x)*i//6} {y+(v-y)*i//6}')
        sh(f'input motionevent UP {u} {v}')
    time.sleep(1)
def holding(t, to=None, last=False, name='held'):
    x, y = mid(find(t, last)); sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9)
    if to:
        for i in range(1, 6): sh(f'input motionevent MOVE {x+(to[0]-x)*i//5} {y+(to[1]-y)*i//5}')
    shot(name)
    u, v = to or (x, y); sh(f'input motionevent UP {u} {v}'); time.sleep(1)
def back(): sh('input keyevent BACK'); time.sleep(1)
def step(f):
    if time.time() - BEGAN > 780: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc(); back()
    p = sh(f'pidof {PKG}').strip()
    if not p:
        print('APP DEAD after', f.__name__); print(sh('logcat -d -b crash | tail -60')); start()
def put(path, data):
    open('/tmp/f', 'wb').write(data); adb('push', '/tmp/f', '/data/local/tmp/f')
    d = f'/data/data/{PKG}/' + path
    sh(f'mkdir -p {os.path.dirname(d)}; cp /data/local/tmp/f {d}; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/files /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}')
def start():
    sh(f'am start -W -n {PKG}/.MainActivity')
    for i in range(12):
        time.sleep(3); texts = [t for t, _ in nodes()]
        if 'Watch' in texts: break
        for t in ('Connect over HTTP', 'Connect'):
            if t in texts: tap(t); break
    else: print('NOT CONNECTED', texts)
    time.sleep(3)

adb('root'); time.sleep(3); adb('wait-for-device')
# The emulator's own hiccups aren't the app's
sh('settings put global hide_error_dialogs 1')
print(adb('install', '-r', '-g', glob.glob('app/build/outputs/apk/debug/*.apk')[0]).stdout)
def face(c):
    im = Image.new('RGB', (400, 500), c); d = ImageDraw.Draw(im); d.ellipse((100, 80, 300, 330), fill=(240, 200, 170)); d.ellipse((150, 180, 170, 200), fill='black'); d.ellipse((230, 180, 250, 200), fill='black')
    b = io.BytesIO(); im.save(b, 'PNG'); return b.getvalue()
put('files/people/a/1.png', face('teal')); put('files/people/a/2.png', face('navy')); put('files/people/b/1.png', face('maroon'))
put('files/people/people.json', json.dumps([dict(id='a', name='Anna', photos=['1.png', '2.png'], description='with red hair', sex='FEMALE'), dict(id='b', name='Ben', photos=['1.png'], sex='MALE')]).encode())
subprocess.run('ffmpeg -y -loglevel error -f lavfi -i testsrc=s=320x240:r=24:d=5 -pix_fmt yuv420p /tmp/clip.mp4', shell=True)
open('/tmp/anna.png','wb').write(face('teal')); open('/tmp/ben.png','wb').write(face('maroon'))
SERVER = subprocess.Popen('exec python3 .github/try/server.py > /tmp/server.log 2>&1', shell=True)
put('files/photo_buttons/p.png', face('purple'))
put('files/photo_buttons/photo_buttons.json', json.dumps(dict(pictures=['p.png'], buttons=[dict(id='b1', name='Clothes', look='what they wear', section='People'), dict(id='b2', name='Hair', look='their hair', section='People')])).encode())
put('files/watch/w.mp4', open('/tmp/clip.mp4', 'rb').read())
put('files/watch/watch.json', json.dumps([dict(id='w', name='My clip', file='w.mp4', status='WAITING', closeness='CLOSE', focus=['PEOPLE'])]).encode())
from xml.sax.saxutils import escape
put('shared_prefs/ServerPrefs.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"servers_json\">" + escape(json.dumps([dict(id='11111111-1111-1111-1111-111111111111', name='Test', hostname='10.0.2.2', port=8188, authType='NONE')])) + "</string><string name=\"selected_server_id\">11111111-1111-1111-1111-111111111111</string></map>").encode())
start(); shot('start'); print(sorted({s for s, _ in nodes() if s}))


SHELF = False
def words(): return [s for s, _ in nodes() if s]
def check(what, ok): print('CHECK', 'good' if ok else 'BAD', what, flush=True)
def has(t): return any(w.startswith(t) for w in words())
def fresh(): sh(f'am force-stop {PKG}'); start()
IMG, VID = 'Generated image thumbnail', 'Generated video thumbnail'
def tiles(): w = words(); return w.count(IMG), w.count(VID)
def known(): tap('Gallery'); time.sleep(8); tap('Create')
def picture():
    tap('Add, Images 0/9'); time.sleep(2); shot('add-picture'); print(words()); a = tiles(); check(f'pictures only {a}', a[0] == 2 and a[1] == 0)
    tap('Find by cards'); time.sleep(1); shot('find'); tap('Ben*'); tap('Show *'); time.sleep(1); shot('found'); a = tiles(); check(f'narrowed {a}', a == (1, 0))
    tap(IMG); time.sleep(3); shot('added'); check('picture added', has('Images 1/9') or has('Add, Images 1/9'))
def clip():
    tap('Add, Videos 0/3'); time.sleep(2); shot('add-clip'); a = tiles(); check(f'clips, still narrowed to Ben {a}', a == (0, 1))
    tap('Show everything again'); time.sleep(1); shot('all-clips'); a = tiles(); check(f'all clips again {a}', a == (0, 3))
    tap('Find by cards'); tap('Where', last=True); tap('Cosy kitchen*'); tap('Show *'); a = tiles(); check(f'by place {a}', a == (0, 1)); tap(VID); time.sleep(3); shot('clip-added'); check('clip added', has('Videos 1/3') or has('Add, Videos 1/3'))
def uploads():
    tap('Add, Images 1/9'); time.sleep(1); tap('Uploads'); time.sleep(2); shot('uploads'); print(words()); check('no cards for uploads', not has('Find by cards') and not has('Cosy kitchen')); tap('Gallery', last=True); time.sleep(1); shot('picture-by-place'); back()
def make():
    tap('Generate'); time.sleep(12); log = open('/tmp/server.log').read(); use = [l for l in log.splitlines() if l.startswith('USES')]; print(use)
    check('sent by its place in the Gallery', bool(use) and 'ComfyChair-still_00001_.png [output]' in use[-1] and 'old_1.mp4 [output]' in use[-1]); check('nothing uploaded', 'UPLOAD' not in log)
def films():
    fresh(); tap('Gallery'); time.sleep(4); tap('Films'); tap('New film'); time.sleep(1); shot('new-film'); print(words())
    if has('Film name'): sh('input text Holiday'); time.sleep(1); tap('OK')
    time.sleep(1)
    if not has('Add clips'): tap('Holiday', last=True)
    tap('Add clips'); time.sleep(2); shot('film-clips'); print(words()); tap('Find by cards'); tap('Anna*'); tap('Show *'); time.sleep(1); shot('film-found'); print(tiles())
    tap(VID); tap('Add 1*'); time.sleep(5); shot('film-added'); print(words()); check('the clip is in the film', has('Clip 1') or has('Play clip 1')); print(sh(f'ls -R /data/data/{PKG}/files/films'))
def watch():
    fresh(); tap('Watch'); time.sleep(1); tap('Add videos'); time.sleep(2); shot('watch-add'); print(words()); a = tiles(); tap(VID); tap(VID, last=True); shot('watch-ticked'); tap('Add 2*'); time.sleep(4); shot('watch-added'); print(words())
def person():
    fresh(); tap('Library'); time.sleep(1); print(words()); tap('Anna'); time.sleep(1); tap('Add photos'); time.sleep(2); shot('person-add'); a = tiles(); check(f'pictures for a person {a}', a[0] >= 2 and a[1] == 0); tap(IMG); time.sleep(3); shot('person-added'); print(sh(f'ls /data/data/{PKG}/files/people/a'))
import urllib.request
def ask(u): urllib.request.urlopen('http://127.0.0.1:8188' + u).read()
def order(): return [(s, b) for s, b in nodes() if s in (IMG, VID)]
def kinds(): return ''.join('p' if s == IMG else 'v' for s, _ in sorted(order(), key=lambda x: (x[1][1], x[1][0])))
def sorting():
    fresh(); tap('Gallery'); time.sleep(5); shot('newest'); a = kinds(); print(a); tap('Sort by*'); shot('sort-menu'); tap('Oldest first'); time.sleep(2); shot('oldest'); b = kinds(); check(f'oldest first turns it round {a} {b}', b == a[::-1] and a != b)
    tap('Sort by*'); tap('Name, A to Z'); time.sleep(2); shot('by-name'); print(kinds()); tap('Sort by*'); tap('Oldest first')
    fresh(); tap('Gallery'); time.sleep(5); check('the order is kept', has('Sort by: Oldest first') and kinds() == b)
    x, y = mid(order()[0][1]); sh(f'input tap {x} {y}'); time.sleep(3); shot('oldest-opened'); back()
def pull(): sh('input swipe 540 1000 540 2000 300'); time.sleep(5)
def deleted():
    a = tiles(); m = [f for f in os.listdir('/tmp/out') if f.startswith('ComfyChair_video')]; print(m); ask('/kill?f=' + m[0]); ask('/kill?f=old_1.mp4'); pull(); pull(); b = tiles(); shot('two-gone'); check(f'a job and a file deleted on the PC are gone {a} {b}', b == (a[0], a[1] - 2))
    ask('/hide?on=1'); pull(); c = tiles(); check(f'an empty folder takes nothing away {c}', c == b); fresh(); tap('Gallery'); time.sleep(5); c = tiles(); check(f'nor bring back what was deleted, after a restart {c}', c == (1, 0) or c[1] <= b[1]); ask('/hide?on=0'); pull(); c = tiles(); check(f'all there again {c}', c == b)
def picker_order():
    tap('Create'); tap('Add, Videos*'); time.sleep(2); tap('Sort by*'); shot('picker-sort'); tap('Oldest first'); time.sleep(1); shot('picker-oldest'); check('picker order', has('Sort by: Oldest first')); back()
def edit():
    fresh(); tap('Edit'); time.sleep(2); shot('edit'); print(words())
for f in [known, picture, clip, uploads, make, films, sorting, deleted]: step(f)
print(sh('ls -la /data/data/' + PKG + '/files/gallery_index; cat /data/data/' + PKG + '/files/gallery_index/*.cards.json')[:3000])
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-20000:])
SERVER.kill()
