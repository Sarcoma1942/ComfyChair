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
print(adb('install', '-r', '-g', glob.glob('app/build/outputs/apk/debug/*.apk')[0]).stdout)

WORDS = 'People: ' + ' '.join(f'word{i}' for i in range(1, 451)) + ' THEEND'
raw = open('app/src/main/res/raw/r2v_minimax_h3.json').read()
for k, v in dict(steps=20, width=16, height=9, megapixels=0.9, length=121, seed=123456, scale_by=1.0, frame_rate=24).items(): raw = raw.replace('"{{%s}}"' % k, str(v))
for k, v in dict(scheduler='simple', sampler_name='euler', unet_name='minimax_h3.safetensors', vae_name='h3_vae.safetensors', audio_vae_name='h3_audio.safetensors', positive_prompt=WORDS).items(): raw = raw.replace('{{%s}}' % k, v)
GRAPH = json.loads(raw); GRAPH = GRAPH.get('nodes', GRAPH)
print(subprocess.run(['ffmpeg','-y','-loglevel','error','-f','lavfi','-i','testsrc=s=360x640:r=24:d=10','-f','lavfi','-i','sine=d=10','-pix_fmt','yuv420p','-c:a','aac','-movflags','use_metadata_tags','-metadata','prompt='+json.dumps(GRAPH),'/tmp/clip.mp4']))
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
PICTURE = (200, 900, 880, 1500); BAND = (100, 1700, 980, 1900)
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
FRAMES = ('Previous frame', 'Previous frame', 'Next frame')
def slide():
    b = W['Position']; x, y = mid(b); a = grab(); sh(f'input swipe {b[0]+60} {y} {x} {y} 700'); time.sleep(1); shot('slid'); check('slider moves the picture', differs(a, grab(), PICTURE))
    time.sleep(1); check('still paused after the slider', not moving())
def slip():
    x, y = mid(W['Play video']); a = grab(); sh(f'input swipe {x} {y} {x} {y+150} 200'); time.sleep(1.5); check('a slip down from the controls leaves the viewer open', any(s == 'Play video' for s, _ in nodes())); shot('slipped')
def turn():
    sh('input swipe 900 1200 150 1200 250'); time.sleep(13); shot('next-video')
    print([(s, b) for s, b in nodes() if s])
def hold():
    def has(t): return any(x == t for x, _ in nodes())
    check('no action bar at first', not has('Delete'))
    sh('input motionevent DOWN 500 1000; input motionevent MOVE 504 1003'); time.sleep(.9); sh('input motionevent UP 504 1003'); time.sleep(1)
    shot('held'); check('holding the video brings the actions', has('Delete') and has('Share')); tap('File info'); time.sleep(1); shot('file-info'); back()
    sh('input tap 540 1200'); time.sleep(1.2); check('a tap puts them away, controls stay', not has('Delete') and has('Play video'))
    finger(find('More options')); time.sleep(.6); check('the button brings them too', has('Delete')); tap('Use as source'); shot('source-menu'); back(); finger(find('More options')); time.sleep(.6); check('and puts them away', not has('Delete'))
    sh('input tap 540 1200'); time.sleep(1.2); check('a tap hides everything', not has('Play video')); sh('input swipe 540 1000 540 1000 900'); time.sleep(1); check('holding works while hidden', has('Delete')); sh('input tap 540 1200'); time.sleep(1.2)
def hide(): sh('input tap 540 1200'); time.sleep(1); shot('hidden'); sh('input tap 540 1200'); time.sleep(1)
def close():
    for i in range(3):
        sh('input swipe 540 900 540 1900 600'); time.sleep(2.5); gone = not any(s in ('Play video', 'Pause video') for s, _ in nodes()); check(f'close {i}', gone); shot(f'close{i}')
        if gone: tap('Gallery'); sh('input tap 200 1000'); time.sleep(14)
def land():
    sh('settings put secure immersive_mode_confirmations confirmed'); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(14); shot('sideways'); sh('settings put system user_rotation 0'); time.sleep(3); back()
def preview():
    tap('Create'); tap('What H3 will be told'); shot('eye'); tap('Write a new one from scratch'); time.sleep(1); shot('typed'); tap('Generate'); time.sleep(9); tap('Result'); time.sleep(3); shot('preview')
    def runs():
        a = grab(); time.sleep(1.3); return differs(a, grab(), (100, 750, 980, 1500), 4)
    check('preview plays', runs()); finger((770, 580, 830, 620)); check('preview finger tap pauses', not runs()); shot('preview-paused')
    print([(s, b) for s, b in nodes() if s])
    b = find('Sound'); a = grab(); finger(b); check('preview finger tap turns the sound on', differs(a, grab(), b)); shot('preview-sound')
def info():
    tap('Gallery'); time.sleep(4); sh('input tap 200 1000'); time.sleep(14); shot('viewer')
    all_ = [(s, b) for s, b in nodes() if s]; print(all_)
    if not any(s == 'Show metadata' for s, _ in all_): finger(find('More options')); time.sleep(1); shot('actions'); print([(s, b) for s, b in nodes() if s])
    tap(LABEL); time.sleep(3); shot('info-top')
    now = nodes(); print([(s[:60], b) for s, b in now if s])
    check('whole prompt is in the text', any('word1 ' in s and s.endswith('THEEND') for s, _ in now))
    for t in ('minimax_h3.safetensors', 'h3_vae.safetensors', '123456', '20', 'simple', '1280×736 (360×640)', 'euler'): check('shown at once: ' + t, any(s == t for s, _ in now))
    for i in range(14): sh('input swipe 500 1900 500 500 300'); time.sleep(1); i < 2 and shot(f'info-down{i}')
    shot('info-end'); now = nodes(); print([(s[:60], b) for s, b in now if s])
    back(); tap('File info'); time.sleep(3); shot('file-info'); check('file info is read', any('360 × 640' in s for s, _ in nodes()))
import re as _re
LABEL = _re.search(r'name="button_show_metadata">([^<]*)<', open('app/src/main/res/values/strings.xml').read()).group(1)
PARTS = dict(info=[info])
for f in PARTS[os.environ['PART']]: step(f)
print(sh('logcat -d -b crash | tail -60')); SERVER.kill()
