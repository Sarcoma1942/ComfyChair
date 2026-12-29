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
    if time.time() - BEGAN > 600: print('SKIPPED', f.__name__); return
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

KIND = os.environ.get('KIND', 'look'); LONG = 10 if KIND == 'look' else 4
subprocess.run(f'ffmpeg -y -loglevel error -loop 1 -t {LONG} -r 24 -i .github/try/face.png -f lavfi -i testsrc=s=360x280:r=24:d={LONG} -f lavfi -i sine=d={LONG} -filter_complex "[0:v]fps=24[a];[a][1:v]vstack" -t {LONG} -pix_fmt yuv420p -crf 12 -c:a aac /tmp/clip.mp4', shell=True, check=True)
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
    W.setdefault('Play video', W.get('Pause video'))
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
def values(): return [s for s, _ in nodes() if re.fullmatch(r'0|[+][0-9]+', s)]
def mean(c, box): return c.crop(box).resize((1, 1), Image.BOX).getpixel((0, 0))
def colourful(c, box): return c.crop(box).convert('HSV').resize((1, 1), Image.BOX).getpixel((0, 0))[1]
def same(a, b, box): return max(abs(x - y) for x, y in zip(mean(a, box), mean(b, box))) <= 2
C = {}
def basis():
    paused(); shot('on-by-default'); check('on by default, +3', has('Sharpen +3') and has('Side by side')); C['3'] = crop('3')
    tap('Sharpen +3'); time.sleep(1.5); check('no controls while off', not has('Adjust the look') and has('Sharpen')); C['off'] = crop('off'); tap('Sharpen'); time.sleep(1.5)
    tap('Adjust the look'); time.sleep(1); shot('controls'); print(sorted({s for s, _ in nodes() if s})); check('controls', values() == ['0', '0', '+3'])
    e = [halves(C[k]) for k in ('off', '3')]; print(e); check('sharper', e[1][0] > e[0][0] * 1.1)
def looks():
    for i in range(3): tap('Colour pop: more')
    time.sleep(1.5); shot('colour'); C['colour'] = crop('colour'); a, b = (colourful(C[k], LEFT) for k in ('3', 'colour')); print(a, b); check('more colour', b > a + 2)
    for i in range(3): tap('Colour pop: less')
    for i in range(5): tap('Film grain: more')
    time.sleep(1.5); shot('grain'); C['grain'] = crop('grain'); a, b = (halves(C[k])[0] for k in ('3', 'grain')); print(a, b); check('grain', b > a * 1.1 and same(C['3'], C['grain'], LEFT))
    for i in range(5): tap('Film grain: less')
    tap('Clean up', last=True); time.sleep(2); shot('clean'); C['clean'] = crop('clean'); a, b = (halves(C[k])[0] for k in ('3', 'clean')); print(a, b); check('clean up changes it', a != b)
    check('back as they were', values() == ['0', '0', '+3'])
def line():
    tap('Side by side'); time.sleep(1.5); shot('compare'); c = crop('compare'); b = find('Line between before and after'); print('line', b)
    check('left as it was', abs(halves(c)[0] - halves(C['off'])[0]) < .3); check('line in the middle', abs(mid(b)[0] - 540) < 12)
    y = 700; sh('input motionevent DOWN 540 %d' % y)
    for x in range(560, 881, 40): sh('input motionevent MOVE %d %d' % (x, y))
    sh('input motionevent UP 880 %d' % y); time.sleep(1.5); shot('line-right'); b = find('Line between before and after'); print('line', b)
    check('line follows the finger', abs(mid(b)[0] - 880) < 25); check('still this video', has('Side by side')); c = crop('line-right')
    gap = (600, 100, 820, 900); print(edges(c, gap), edges(C['off'], gap), edges(C['3'], gap)); check('as it was up to the line', abs(edges(c, gap) - edges(C['off'], gap)) < .3)
    W['Play video'] = find('Play video'); shot('before-play'); finger(W['Play video']); time.sleep(1); a = grab(); time.sleep(6); shot('playing-split'); check('plays', differs(a, grab(), (0, 1700, 40, 1900), 20) or differs(a, grab(), PICTURE)); print([s for s, _ in nodes() if 'video' in s])
def remembered():
    for i in range(2): tap('Colour pop: more')
    tap('Film grain: more'); tap('Sharpen: more'); v = values(); print(v); shot('before-restart')
    sh(f'am force-stop {PKG}'); start(); tap('Gallery'); time.sleep(4); sh('input tap 200 1000'); time.sleep(16); shot('after-restart'); check('amount kept', has('Sharpen +4'))
    tap('Adjust the look'); check('look kept', values() == v == ['+1', '+2', '+4'])
def settings():
    back(); back(); tap('Settings'); tap('Generation'); time.sleep(1); sh('input swipe 500 1900 500 900 500'); time.sleep(1); shot('settings'); check('settings show them', values() == ['+4', '+2', '+1'])
    tap('Colour pop: more'); check('+3', values() == ['+4', '+3', '+1'])
def eases():
    tap('Adjust the look'); time.sleep(1); shot('controls')
    for i in range(8):
        finger(next(b for s, b in nodes() if s in ('Play video', 'Pause video'))); time.sleep(12); t = [s for s, _ in nodes() if 'ms a picture' in s or 'how fast' in s]; print(t, flush=True)
        if any('lighter' in s for s in t): break
    shot('eased'); check('eases off', any('lighter' in s for s in t)); check('still there', has('Side by side'))
def copy():
    tap('Colour pop: more'); tap('Save sharpened copy'); time.sleep(2); shot('copying'); print([s for s, _ in nodes() if '%' in s])
    f = []
    for i in range(50):
        f = [x for x in sh('ls /sdcard/Movies/ComfyChair/ 2>/dev/null').split() if x.startswith('ComfyChair-sharp')]
        if f: break
        time.sleep(5)
    print(f, int(time.time() - BEGAN)); shot('copied'); time.sleep(3); adb('pull', '/sdcard/Movies/ComfyChair/' + f[0], '/tmp/copy.mp4')
    p = subprocess.run('ffprobe -v error -show_entries stream=codec_type,codec_name,width,height,nb_frames,bit_rate,duration -of csv /tmp/copy.mp4; ffmpeg -y -loglevel error -ss 1 -i /tmp/copy.mp4 -frames:v 1 /tmp/shots/98-copy.png; ffmpeg -y -loglevel error -ss 1 -i /tmp/clip.mp4 -frames:v 1 /tmp/shots/99-original.png', shell=True, capture_output=True, text=True); print(p.stdout, p.stderr)
    check('copy is twice as large', '720,1280' in p.stdout); check('with its sound', 'audio' in p.stdout); check('the button is back', bool(find('Save sharpened copy')))
for f in (opened, basis, looks, line, remembered, settings) if KIND == 'look' else (opened, eases, copy): step(f)
print(sh('logcat -d | grep -E "SharpVideo|SharpCopy|Playback error|FATAL" | tail -40')); print(sh('logcat -d -b crash | tail -60'))
SERVER.kill()
