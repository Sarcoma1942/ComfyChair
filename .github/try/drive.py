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
        if len(b) == 4: out.append((g('text') or g('content-desc'), b))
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
    if time.time() - BEGAN > 480: print('SKIPPED', f.__name__); return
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
print(adb('install', '-r', '-g', glob.glob('app/build/outputs/apk/release/*.apk')[0]).stdout)

subprocess.run('ffmpeg -y -loglevel error -loop 1 -t 10 -r 24 -i .github/try/face.png -f lavfi -i testsrc=s=360x280:r=24:d=10 -f lavfi -i sine=d=10 -filter_complex "[0:v]fps=24[a];[a][1:v]vstack" -t 10 -pix_fmt yuv420p -crf 12 -c:a aac /tmp/clip.mp4', shell=True, check=True)
SERVER = subprocess.Popen('exec python3 .github/try/server.py > /tmp/server.log 2>&1', shell=True)
sh('settings put secure accessibility_interactive_ui_timeout_ms 120000')
# Plays once, so the screen comes to rest and can be read
put('shared_prefs/AppSettings.xml', b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"viewer_loop\" value=\"false\" /></map>")
from xml.sax.saxutils import escape
put('shared_prefs/ServerPrefs.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"servers_json\">" + escape(json.dumps([dict(id='11111111-1111-1111-1111-111111111111', name='Test', hostname='10.0.2.2', port=8188, authType='NONE')])) + "</string><string name=\"selected_server_id\">11111111-1111-1111-1111-111111111111</string></map>").encode())
start(); shot('start'); print(sorted({s for s, _ in nodes() if s}))


from PIL import ImageChops
def grab(): return Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p').stdout)).convert('RGB')
def differs(a, b, box, by=40): return sum(ImageChops.difference(a.crop(box), b.crop(box)).convert('L').histogram()[by:]) > 30
PICTURE = (820, 1650, 940, 1820); FACE = (0, 260, 1080, 1300); BAND = (100, 1700, 980, 1900)
def moving():
    a = grab(); time.sleep(1.3); return differs(a, grab(), PICTURE)
def finger(b):
    """A tap as a finger makes it: it shifts a little while it's down."""
    x, y = mid(b)
    sh(f'input motionevent DOWN {x} {y}; input motionevent MOVE {x+3} {y+2}; input motionevent MOVE {x+5} {y+3}; input motionevent UP {x+5} {y+3}'); time.sleep(.6)
def check(what, ok): print('CHECK', 'good' if ok else 'BAD', what, flush=True)
W = {}
def opened():
    tap('Gallery'); time.sleep(4); shot('gallery'); print([(s, b) for s, b in nodes() if s])
    sh('input tap 200 1000'); time.sleep(3); shot('playing'); time.sleep(11); shot('ended')
    for s, b in nodes(): W.setdefault(s, b)
    print(W)
def play():
    finger(W['Play video']); shot('play'); check('finger tap plays', moving())
    finger(W['Play video']); shot('pause'); check('finger tap pauses', not moving())
def clean():
    x, y = mid(W['Play video']); a = moving(); sh(f'input tap {x} {y}'); time.sleep(.6); check('perfectly still tap toggles', moving() != a)
    if moving(): sh(f'input tap {x} {y}'); time.sleep(.6)
def mute():
    b = W['Sound']; a = grab(); finger(b); c = grab(); shot('muted'); check('finger tap mutes', differs(a, c, b)); finger(b); check('and unmutes', differs(c, grab(), b))
def loop():
    b = W['Loop']; a = grab(); finger(b); c = grab(); check('finger tap loops', differs(a, c, b)); finger(b)
def frames():
    if moving(): finger(W['Play video'])
    for k in FRAMES:
        a = grab(); finger(W[k]); time.sleep(.6); c = grab(); check(k, differs(a, c, BAND, 4)); check('  and stays there', not differs(c, grab(), BAND, 4))
    shot('stepped')
def ending():
    if not moving(): finger(W['Play video'])
    time.sleep(12); shot('ended-again'); frames()

def crop(name): c = grab().crop(FACE); c.save(f'/tmp/shots/crop-{name}.png'); return c
def edges(im, box=None):
    from PIL import ImageFilter
    g = (im.crop(box) if box else im).convert('L').filter(ImageFilter.FIND_EDGES); h = g.histogram(); return round(sum(i * v for i, v in enumerate(h)) / sum(h), 2)
LEFT, RIGHT = (100, 100, 500, 900), (580, 100, 980, 900)
def halves(c): return edges(c, LEFT), edges(c, RIGHT)
def has(t): return any(s == t for s, _ in nodes())
def paused():
    if moving(): finger(W['Play video']); time.sleep(.6)
def sharpen():
    global OFF
    check('no compare while off', not has('Side by side')); OFF = crop('off'); print('off', halves(OFF))
    tap('Sharpen'); time.sleep(3); shot('sharpen-on'); check('plays on', moving()); paused(); shot('sharpen-paused')
    c = crop('on'); print('on', halves(c)); check('both halves sharper', halves(c)[0] > halves(OFF)[0] * 1.1 and halves(c)[1] > halves(OFF)[1] * 1.1)
def compare():
    tap('Side by side'); time.sleep(1.5); shot('compare'); c = crop('compare'); print('compare', halves(c)); o, n = halves(OFF), halves(c)
    check('left as it was, right sharper, redrawn while paused', abs(n[0] - o[0]) < o[0] * .06 and n[1] > o[1] * 1.1)
def steps():
    for k in ('Previous frame', 'Previous frame', 'Next frame'):
        a = grab(); finger(W[k]); time.sleep(.8); check(k, differs(a, grab(), (0, 1955, 110, 2050), 4))
    b = W['Position']; y = mid(b)[1]; a = grab(); sh(f'input swipe {b[0]+60} {y} {mid(b)[0]} {y} 700'); time.sleep(1.5); check('slider moves the picture', differs(a, grab(), PICTURE)); shot('slid')
def off():
    a = grab(); tap('Sharpen'); time.sleep(1.5); c = crop('off-again'); print('off again', halves(c)); check('off again while paused', abs(halves(c)[1] - halves(OFF)[1]) < halves(OFF)[1] * .06)
    check('the frame stays', not differs(a, grab(), PICTURE, 60)); check('compare went away', not has('Side by side'))
def through():
    finger(W['Play video']); time.sleep(1); check('plays with it off', moving()); time.sleep(11); shot('ended-while-off'); print([s for s, _ in nodes() if '0:1' in s])
def again():
    tap('Sharpen'); time.sleep(1.5); finger(W['Play video']); time.sleep(1); check('plays', moving()); time.sleep(12); shot('ended'); c = crop('ended'); print('ended', halves(c)); check('sharp at the end', halves(c)[0] > halves(OFF)[0] * 1.1)
    tap('Side by side'); time.sleep(1.5); print(halves(crop('ended-compare'))); check('still at the end', not moving())
def turn():
    sh('input swipe 900 1000 150 1000 250'); time.sleep(4); check('next video plays', moving()); time.sleep(10); shot('next-video')
def remembered():
    sh(f'am force-stop {PKG}'); start(); tap('Gallery'); time.sleep(4); sh('input tap 200 1000'); time.sleep(4); check('plays from the start with it on', moving()); time.sleep(11); shot('after-restart'); c = crop('restart'); print(halves(c)); check('on after a restart', halves(c)[0] > halves(OFF)[0] * 1.1)
def shut():
    sh('input swipe 540 900 540 1900 600'); time.sleep(2.5); check('closes', not has('Play video')); shot('closed')
    sh('input tap 200 1000'); time.sleep(4); check('opens again', moving()); shot('reopened')
def last():
    clock = lambda: [s for s, _ in nodes() if ' / 0:1' in s]
    print('before', clock())
    for k in ('Previous frame',) * 3:
        a = grab(); finger(W[k]); r = []
        for i in range(4): time.sleep(.7); b = grab(); r.append(sum(ImageChops.difference(a.crop((0, 1955, 110, 2050)), b.crop((0, 1955, 110, 2050))).convert('L').histogram()[4:]))
        print('STEP', k, r, clock())
for f in (opened, sharpen, compare, last): step(f)
print(sh('logcat -d | grep -E "SharpVideo|Playback error|ExoPlayerImplInternal|FATAL|GLES|glGetError" | tail -40')); print(sh('logcat -d -b crash | tail -60')); SERVER.kill()
