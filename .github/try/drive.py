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
    if time.time() - BEGAN > 620: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc(); shot('fail-' + f.__name__)
    p = sh(f'pidof {PKG}').strip()
    if not p:
        print('APP DEAD after', f.__name__); print(sh('logcat -d -b crash | tail -60')); start()
def put(path, data):
    open('/tmp/f', 'wb').write(data); adb('push', '/tmp/f', '/data/local/tmp/f')
    d = f'/data/data/{PKG}/' + path
    sh(f'mkdir -p {os.path.dirname(d)}; cp /data/local/tmp/f {d}; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/files /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}')
def start():
    sh(f'am start -W -n {PKG}/.MainActivity')
    for i in range(20):
        time.sleep(3); texts = [t for t, _ in nodes()]
        if 'Watch' in texts: break
        if 'Wait' in texts: tap('Wait'); sh(f'am start -W -n {PKG}/.MainActivity'); continue
        for t in ('Connect over HTTP', 'Connect'):
            if t in texts: tap(t); break
    else: print('NOT CONNECTED', texts)
    time.sleep(3)

adb('root'); time.sleep(3); adb('wait-for-device')
# The emulator's own hiccups aren't the app's
sh('settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed')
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
start(); shot('start'); print(sorted({s for s, _ in nodes() if s}))

SHELF = False
def words(): return [s for s, _ in nodes() if s]
def wait(t, secs):
    end = time.time() + secs
    while time.time() < end:
        if any(s.startswith(t) for s in words()): return
        time.sleep(1)
    print('WAITED FOR', t, words()[:60]); raise KeyError(t)

def press(t, last=False, ms=0):
    """As a real finger: it moves a little"""
    x, y = mid(t if isinstance(t, list) else find(t, last)); sh(f'input swipe {x} {y} {x + 3} {y + 2} {ms or 60}'); time.sleep(1.2)
def count(t): return sum(s == t for s in words())
def upto(t, n, secs=60):
    end = time.time() + secs
    while time.time() < end:
        if count(t) >= n: return
        time.sleep(1)
    print('ONLY', count(t), 'OF', t, words()); raise KeyError(t)
def board(): tap('Create'); time.sleep(1); shot('create'); print(words()); tap('Anna', last=True); time.sleep(1); shot('anna'); find('Tiny previews')
def sheet():
    tap('Tiny previews'); time.sleep(3); shot('sheet'); print(words()); find('Your PC has the H3 upscaler*'); tap('4'); find('Make 4 tiny previews'); tap('Make 4 tiny previews')
def page(): wait('Tap one to make', 30); time.sleep(1); shot('page'); print(words()); wait('Preview', 30); upto('Preview', 4); time.sleep(2); shot('all-ready'); time.sleep(1); shot('playing'); print(words())
def whole():
    press('Preview'); time.sleep(3); shot('making-full'); print(words()); wait('Full clip', 40); time.sleep(1); shot('full-ready'); print(words())
def watch(): press('Full clip'); time.sleep(3); shot('watching'); print(words()); back(); find('Tap one to make*')
def held():
    press('Preview', last=True, ms=900); time.sleep(2); shot('held'); print(words()); tap('More like this'); time.sleep(2); shot('more-like'); upto('Preview', 7 - 0 if False else 5, 60)
def quiet():
    end = time.time() + 60; time.sleep(2)
    while time.time() < end and count('Preview on its way'): time.sleep(1)
def pullup(): sh('input swipe 540 1700 540 700 ' + ('300' if os.environ.get('PART') == 'a' else '900'))
def many():
    for k in range(9):
        before = count('Preview'); pullup(); pullup(); time.sleep(1.5); full = count('Making full clip'); print('PULL', k, before, count('Preview on its way'), full, flush=True); assert not full; k in (1, 8) and shot('pull'); quiet()
def onward():
    find('Tap one to make*')
    for name in ('short', 'fuller', 'long'):
        [pullup() for _ in range(3 if name == 'long' else 1)]; time.sleep(1); name == 'long' and pullup(); time.sleep(1); shot('pulled-' + name); assert count('Preview on its way'), name; quiet()
        if name == 'fuller': [(tap('Make 4 more'), quiet()) for _ in range(4)]
    sh('input swipe 540 700 540 1700 300'); time.sleep(1.5); shot('scrolled-back'); assert not count('Preview on its way')
def stopped():
    sh('input swipe 540 600 540 1900 200'); sh('input swipe 540 600 540 1900 200'); time.sleep(2)
    press('Preview'); time.sleep(.5); press('Making full clip', ms=900); time.sleep(1); shot('stop-sheet'); print(words()); tap('Stop the full clip'); time.sleep(1); back() if 'More like this' in words() else None; time.sleep(1); shot('stopped'); assert count('Making full clip') == 0
def fallback():
    open('/tmp/failups', 'w').close(); press('Preview'); wait('Making full clip', 10); n = count('Full clip')
    upto('Full clip', n + 1, 70); shot('fallback'); os.remove('/tmp/failups')
def failing():
    open('/tmp/failtiny', 'w').close(); tap('Make 4 more'); time.sleep(1)
    for _ in range(4): sh('input swipe 540 1700 540 400 200')
    wait('Preview went wrong*'.rstrip('*'), 60); shot('failed'); press('Preview went wrong*'); time.sleep(8); shot('again'); assert not count('Preview went wrong, tap to try again')
def queued():
    tap('Make 4 more'); time.sleep(1); back(); time.sleep(1); shot('back-on-create'); tap('Queue: *'); time.sleep(3); shot('queue'); t = words(); print(t); assert any(w.startswith('Previews: ') for w in t); back()
def gallery(): press('Gallery'); time.sleep(4); shot('gallery'); print(words())
def restart(): sh(f'am force-stop {PKG}'); start(); tap('Create'); time.sleep(1); tap('Tiny previews'); time.sleep(2); shot('start-again'); tap('Show the ones I have'); time.sleep(3); shot('restarted'); print(words()); assert count('Preview') or count('Full clip')
def surprise():
    back(); time.sleep(1); tap('Surprise me'); time.sleep(1.5); tap('Clothing', last=True); tap('Casual', last=True); tap('Smart suit', last=True); shot('surprise'); print(words())
    t = next(w for w in words() if re.match(r'Make \d+ tiny', w)); tap(t); wait('Tap one to make', 30); time.sleep(8); shot('mixes'); print(words())
def removed(): tap('Delete these previews'); time.sleep(1); shot('remove-asks'); tap('Delete'); time.sleep(1.5); shot('removed'); print(words())
def still(): back(); time.sleep(1); tap('Image') if 'Image' in words() else tap('Still'); time.sleep(1.5); shot('still'); print(words()); assert 'Tiny previews' not in words()
def empty():
    tap('Previews'); time.sleep(2); shot('tab-empty'); print(words()); tap('Tiny previews'); time.sleep(2); shot('nothing-on-create'); print(words()); tap('Put cards on Create first'); time.sleep(2); shot('on-create'); find('Generate')
def fromtab():
    tap('Anna', last=True); time.sleep(1); tap('Edit'); time.sleep(1); tap('Previews'); time.sleep(1); tap('Tiny previews'); time.sleep(2); shot('new-sheet'); print(words()); find('From your cards on Create: Anna'); tap('4'); tap('Make 4 tiny previews'); wait('Tap one to make', 30); time.sleep(1); shot('tab-making'); quiet()
def tabs():
    press('Preview'); time.sleep(.5); shot('tab-full'); tap('Story'); time.sleep(1); shot('story'); tap('Previews'); time.sleep(1); shot('back-on-tab'); find('Tap one to make*'); tap('Create'); time.sleep(1); find('Generate'); find('Anna'); shot('create-again'); tap('Previews')
def new():
    tap('New'); time.sleep(2); shot('new-again'); tap('Make 4 tiny previews'); time.sleep(6); shot('two-sets'); print(words()); assert count('Anna') >= 2
def sizes():
    tap('Preview settings'); time.sleep(2); shot('settings'); print(words()); find('How many across'); find('Smallest'); tap('Smallest'); tap('4'); shot('settings-4'); back(); time.sleep(3); shot('four-across'); print(count('Preview'))
    tap('Make 6 more') if 'Make 6 more' in words() else tap('Make 4 more'); time.sleep(1); quiet(); time.sleep(2); shot('four-more')
    press('Preview'); time.sleep(4); shot('four-full'); wait('Full clip', 150); time.sleep(1); shot('four-full-ready')
    tap('Preview settings'); time.sleep(2); tap('2'); back(); time.sleep(3); shot('two-across')
for f in [board, sheet, page, many, whole] if os.environ.get('PART') == 'a' else [board, sheet, page, many]: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(sh(f'ls -la /data/data/{PKG}/files/previews'))
print(open('/tmp/server.log').read()[-30000:])
SERVER.kill()
