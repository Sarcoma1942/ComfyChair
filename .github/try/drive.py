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
def has(t): return any(s == t for s, _ in nodes())
def jobs(): return [json.loads(l[4:]) for l in open('/tmp/server.log') if l.startswith('JOB ')]
def switch(): 
    sh('uiautomator dump /sdcard/d.xml'); x = sh('cat /sdcard/d.xml'); return [m == 'true' for m in re.findall(r'checkable="true" checked="(true|false)"', x)]
def make(name):
    n = len(jobs()); tap('Create'); tap('Generate'); time.sleep(9); shot(name); now = jobs(); check(f'{name}: one job sent', len(now) == n + 1); return now[-1]
def smooth_nodes(g): return [k for k, v in g.items() if v['class_type'] == 'FrameInterpolate' and k.endswith('_smooth')]
def before():
    tap('Create'); tap('What H3 will be told'); tap('Write a new one from scratch'); time.sleep(1); g = make('plain'); check('off at first', not smooth_nodes(g))
def setting():
    tap('Settings'); tap('Generation'); time.sleep(1); shot('settings'); print('SWITCHES', switch()); tap('Smooth every new clip'); shot('settings-on'); print('SWITCHES', switch()); back(); back()
def after():
    g = make('smooth'); s = smooth_nodes(g); check('the clip is smoothed', len(s) == 1); c = next(v for v in g.values() if v['class_type'] == 'CreateVideo')['inputs']
    check('and saved that way', c['images'] == [s[0], 0] and g[c['fps'][0]]['inputs']['expression'] == 'a * 2'); check('model is the server\'s', g['smooth_model']['inputs']['model_name'] == 'model.safetensors')
def dialog():
    tap('Gallery'); time.sleep(4); sh('input tap 200 1000'); time.sleep(14)
    if not has('Use as source'): finger(find('More options')); time.sleep(1)
    tap('Use as source'); tap('Upscale / smooth'); time.sleep(1); shot('dialog'); print([(s, b) for s, b in nodes() if s]); check('switch is on here too', True in switch())
    n = len(jobs()); tap('Smooth motion (twice the frames)'); tap('Start'); time.sleep(7); now = jobs(); check('smoothing by hand is not doubled again', len(now) == n + 1 and not smooth_nodes(now[-1]) and sum(v['class_type'] == 'FrameInterpolate' for v in now[-1].values()) == 1)
def dialog_off():
    if not has('More options') and not has('Use as source'): tap('Gallery'); time.sleep(3); sh('input tap 200 1000'); time.sleep(14)
    if not has('Use as source'): finger(find('More options')); time.sleep(1)
    tap('Use as source'); tap('Upscale / smooth'); time.sleep(1); tap('Smooth every new clip'); shot('dialog-off'); tap('Cancel'); back(); time.sleep(1); g = make('off-again'); check('off again', not smooth_nodes(g))
for f in [before, setting, after, dialog, dialog_off]: step(f)
print(sh('logcat -d -b crash | tail -60')); print(open('/tmp/server.log').read()[-3000:]); SERVER.kill()
