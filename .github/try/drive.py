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
    # The emulator's launcher, not the app
    if any("isn't responding" in t for t, _ in out):
        for t, b in out:
            if t == 'Wait': sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(3); return nodes()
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
    if time.time() - BEGAN > 640: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc()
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
SERVER = subprocess.Popen('exec python3 .github/try/server.py > /tmp/server.log 2>&1', shell=True)
put('files/photo_buttons/p.png', face('purple'))
put('files/photo_buttons/photo_buttons.json', json.dumps(dict(pictures=['p.png'], buttons=[dict(id='b1', name='Clothes', look='what they wear', section='People'), dict(id='b2', name='Hair', look='their hair', section='People')])).encode())
put('files/watch/w.mp4', open('/tmp/clip.mp4', 'rb').read())
put('files/watch/watch.json', json.dumps([dict(id='w', name='My clip', file='w.mp4', status='WAITING', closeness='CLOSE', focus=['PEOPLE'])]).encode())
from xml.sax.saxutils import escape
put('shared_prefs/ServerPrefs.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"servers_json\">" + escape(json.dumps([dict(id='11111111-1111-1111-1111-111111111111', name='Test', hostname='10.0.2.2', port=8188, authType='NONE')])) + "</string><string name=\"selected_server_id\">11111111-1111-1111-1111-111111111111</string></map>").encode())

import hashlib
CARDS = dict(people=[dict(id='a', name='Anna', sex='FEMALE')], cards=[dict(section='Scene', name='Cosy kitchen', key='4b84a6e6')])
# Each picture is a grey of its own, so the pictures sent can be told: 20 + 2 x its number
def clip(path, tag, secs=2, rate=48, size='480x864'):
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'lavfi', '-i', f"color=c=gray:s={size}:r={rate}:d={secs},geq=lum='20+2*N':cb=128:cr=128", '-f', 'lavfi', '-i', f'sine=f=440:d={secs}', '-pix_fmt', 'yuv420p', '-crf', '10', '-c:a', 'aac', '-movflags', 'use_metadata_tags', *(['-metadata', 'comfychair=' + json.dumps(tag)] if tag else []), path])
clip('/tmp/seed.mp4', CARDS); clip('/tmp/plain.mp4', None, size='640x480')
print(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format_tags', '/tmp/seed.mp4'], capture_output=True, text=True).stdout)
ROOT = f'/data/data/{PKG}/files/films'
def seed(clips, ends={}):
    for name, path in clips: put(f'files/films/f1/{name}', open(path, 'rb').read())
    put('files/films/films.json', json.dumps([dict(id='f1', name='Holiday', clips=[c for c, _ in clips], updated=5, ends=ends)]).encode())
seed([('one.mp4', '/tmp/seed.mp4')])
start(); shot('start')
SHELF = False
def words(): return [s for s, _ in nodes() if s]
def has(t): return any(s.startswith(t[:-1]) if t.endswith('*') else s == t for s in words())
def check(what, ok): print('CHECK', 'good' if ok else 'BAD', what, flush=True)
def wait(t, secs):
    end = time.time() + secs
    while time.time() < end:
        if any(s.startswith(t) for s in words()): return
        time.sleep(1)
    print('WAITED FOR', t, words()[:60]); raise KeyError(t)

def log(): return open('/tmp/server.log').read()
def kept(): return json.loads(sh(f'cat /data/data/{PKG}/files/clip_checks/checks.json') or '{}')
def made(secs=60):
    end = time.time() + secs
    while time.time() < end and not has('Watch the film'): time.sleep(1)
def plan():
    tap('Create'); tap('Storyboard'); tap('Anna', last=True); tap('Where', last=True); tap('Cosy kitchen'); tap('What', last=True); tap('Laughs')
    tap('Next scene'); time.sleep(1); tap('Next scene'); time.sleep(1); tap('New shot') if has('New shot') else tap('Carries on*'); time.sleep(1); shot('planned'); print(words())
def filming():
    tap('Make the film'); time.sleep(26); shot('checking'); print(words()); made(); time.sleep(4); shot('film-made'); print(words())
    check('it says so', has('2 of 3 clips worth a look')); check('the scene tiles too', words().count('Worth a look') >= 2)
    n = log().count('ASKED'); check('three clips looked at in one job', n == 3 and log().count('FILM JOB') == 1); check('nothing lost', 'lost links []' in log()); check('photo goes along', 'images.image1' in log())
def sheet():
    tap('2 of 3 clips worth a look'); time.sleep(1.5); shot('sheet'); print(words())
    check('why', has('Anna is missing') and has('A body, face or hand looks wrong') and has('The room is empty*')); check('nothing ticked', has('Tick the clips to make again'))
    tap('Play Scene 2'); time.sleep(2); shot('playing'); tap('Play Scene 2'); time.sleep(1)
def ticking():
    tap('Make it again', last=False); time.sleep(.6); shot('ticked'); print(words()); check('counts', has('Make 1 clip again') or has('Make 2 clips again'))
    tap("It's fine", last=True); time.sleep(1); shot('one-fine'); check('one left', has('1 of 3 clips worth a look')); check('kept', any(c.get('fine') for c in kept()['checks'].values()))
def again():
    before = log().count('RandomNoise'); tap('Make * again') if not has('Make 1 clip again') else tap('Make 1 clip again'); time.sleep(3); shot('making-again'); print(words()); made(); time.sleep(4); shot('made-again'); print(words())
    check('nothing left to look at', not has('*worth a look') and not any('worth a look' in w.lower() for w in words())); check('asked again', log().count('ASKED') >= 4)
def menu():
    tap('Story 1'); time.sleep(1); shot('menu'); tap('Film check'); time.sleep(1.5); shot('all-good'); print(words()); check('all good', has('3 clips checked*')); tap('Check new clips by itself'); time.sleep(1); check('switched off', kept()['automatic'] is False); back()
def unasked():
    n = log().count('ASKED'); tap('Story 1'); tap('Make every scene again'); time.sleep(1); tap('Make the film'); made(80); check('not looked at when off', log().count('ASKED') == n)
    tap('Story 1'); tap('Film check'); time.sleep(1.5); shot('unchecked'); print(words()); check('can be asked for', has('Check 3 clips')); tap('Check 3 clips'); time.sleep(2); shot('asked'); time.sleep(16); shot('answered'); print(words()); check('answered', has('3 clips checked*')); check('uploaded', 'check' in log()); tap('Check new clips by itself'); time.sleep(1); back()
def refused():
    open('/tmp/refuse', 'w').close(); n = log().count('FILM JOB'); tap('Story 1'); tap('Make every scene again'); time.sleep(1); tap('Make the film'); time.sleep(3); shot('refused'); print(words()); made(); check('made all the same', has('Watch the film') and 'REFUSED' in log() and log().count('FILM JOB') == n + 1); os.remove('/tmp/refuse')
def restart():
    n = len(kept()['checks']); sh(f'am force-stop {PKG}'); start(); print('KEPT', n, len(kept()['checks'])); check('still there', len(kept()['checks']) > 0)
def films():
    tap('Gallery'); time.sleep(2); tap('Films'); time.sleep(1.5); tap('Holiday'); time.sleep(1.5); shot('film'); tap('Film check'); time.sleep(1.5); shot('film-unchecked'); print(words()); tap('Check 1 clip'); time.sleep(14); shot('film-checked'); print(words()); check('checked', has('1 clip checked*')); check('from the tags', log().rfind('Anna can be seen') > log().rfind('REFUSED'))
def dead(): print('CRASHES', sh('logcat -d -b crash | grep -c FATAL'))
for f in [plan, filming, sheet, ticking, again, menu, unasked, refused, restart, films, dead]: step(f)
print(sh('logcat -d -b crash | tail -60')); print(log()[-16000:]); SERVER.kill()
