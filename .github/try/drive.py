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
        t = m.group(0); g = lambda k: (lambda m: (m[1] or m[2] or '') if m else '')(re.search(rf""" {k}=(?:"([^"]*)"|'([^']*)')""", t))
        b = list(map(int, re.findall(r'\d+', g('bounds'))))
        if len(b) == 4: out.append((g('text') or g('content-desc'), b))
    return out
SHELF = False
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
def recover():
    now = [s for s, _ in nodes()]
    for _ in range(3):
        if 'Films' in now: break
        back(); now = [s for s, _ in nodes()]
    if 'Films' not in now: start()
    story()
def step(f):
    if time.time() - BEGAN > 900: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc(); recover()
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
        if 'Previews' in texts and 'Library' in texts: break
        for t in ('Connect over HTTP', 'Connect'):
            if t in texts: tap(t); break
    else: print('NOT CONNECTED', texts)
    time.sleep(3)

adb('root'); time.sleep(3); adb('wait-for-device')
# The emulator's own hiccups aren't the app's
sh('settings put global hide_error_dialogs 1')
sh('settings put secure immersive_mode_confirmations confirmed')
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

def texts(): t = words(); print(t, flush=True); return t
def option(start): return next(w for w in words() if w.startswith(start))
def story(): tap('Films', last=True); time.sleep(1); tap('Story'); time.sleep(1.5)
CHECK = 'Nothing is filmed yet*'
def page_text(): return next((w for w in words() if 'Anna' in w and len(w) > 60), '')
def sheet():
    story(); shot('story'); tap('Choose your own adventure'); time.sleep(1.5); shot('sheet'); t = texts(); assert any('read every page' in w for w in t)
    tap("What's it about?"); sh('input text "Anna%shas%sone%snight%sto%sget%sout%sof%sa%shaunted%smansion"'); time.sleep(1); back(); time.sleep(1)
    tap('Anna', last=True); tap('Ben', last=True); tap('5'); time.sleep(.5); shot('chosen'); tap('Begin')
def held():
    wait('Nothing is filmed yet', 60); time.sleep(6); shot('held'); t = texts()
    assert 'Film this page' in t and 'Have a part rewritten' in t and 'Write this page again' in t and not any(w.startswith('Climb') for w in t)
def part():
    tap('Have a part rewritten'); time.sleep(1.5); shot('part'); t = texts(); assert 'Rewrite the whole page' in t
    tap('A door slams*', last=True); time.sleep(.5); assert 'Rewrite this part' in words()
    tap('What should change?'); sh('input text "Make%sthis%smore%sscary"'); time.sleep(1); shot('part-wish'); texts()
    
    tap('Rewrite this part'); time.sleep(1); shot('part-busy'); wait('The door bursts', 40); time.sleep(1); shot('part-done'); t = texts(); assert '"Shit!" Anna screams.' in t and 'Undo' in t and not any(w == 'A door slams behind her.' for w in t)
    tap('Undo'); time.sleep(1); t = texts(); assert 'A door slams behind her.' in t and 'Undo' not in t
    tap('A door slams*', last=True); tap('Rewrite this part'); wait('The door bursts', 40); time.sleep(1); back(); time.sleep(1.5); shot('part-in-page'); t = texts(); assert 'The door bursts' in page_text() and 'Something heavy' in page_text()
def edit():
    x, y = mid(find('Anna runs*')); sh(f'input tap {x} {y}'); time.sleep(1); sh('input keyevent KEYCODE_MOVE_END'); sh('input text "%sRun"'); time.sleep(1); shot('typing'); back(); time.sleep(1); assert 'Run' in page_text(), page_text()
    tap('Gallery', last=True); time.sleep(2); story(); time.sleep(1); shot('kept'); assert 'Run' in page_text() and 'bursts' in page_text()
    sh(f'am force-stop {PKG}'); start(); story(); time.sleep(2); shot('kept-restart'); assert 'Run' in page_text() and 'bursts' in page_text()
def ends():
    tap('The story ends with*'); time.sleep(.5); shot('ends'); tap('The story ends with*')
def filmit():
    tap('Film this page'); time.sleep(.6); shot('choices-asked'); texts(); wait('Filming this page', 120); shot('filming'); wait('Full screen', 120); wait('What do you do?', 40); time.sleep(1); shot('watched'); t = texts(); assert any(w.startswith('Kick') for w in t) and not any(w.startswith('Climb') for w in t)
    tap('Read it'); time.sleep(1); shot('read'); assert any('bursts' in w for w in texts()); tap('Hide the words')
def own():
    tap('Something else…'); time.sleep(1); shot('own-empty'); tap('Throw the lamp*'); sh('input text "Jump%son%sthe%schandelier"'); time.sleep(1); shot('own'); tap('Do it'); wait('Nothing is filmed yet', 60); time.sleep(1); shot('own-held'); t = texts(); assert 'You chose: Jump on the chandelier' in t and 'Change my idea' in t
def turnback():
    tap('Page 1'); time.sleep(2); shot('back-on-1'); t = texts(); assert 'Page 2' in t; tap('Page 2'); time.sleep(1.5); shot('on-2-again'); t = texts(); assert 'Film this page' in t
def rethink():
    tap('Change my idea'); time.sleep(1); shot('rethink'); sh('input keyevent KEYCODE_MOVE_END'); sh('input text "%snow"'); time.sleep(.5); tap('Do it'); time.sleep(1); wait('Nothing is filmed yet', 60); time.sleep(1); shot('rethought'); t = texts(); assert any(w.startswith('You chose: Jump') and 'now' in w for w in t), t
def film2():
    tap('Film this page'); wait('Full screen', 200); wait('What do you do?', 40); time.sleep(1); shot('second'); t = texts(); assert any(w.startswith('Climb') for w in t); tap('Read it'); time.sleep(1); shot('second-read'); assert any(w.startswith('You chose: Jump') for w in texts()); tap('Hide the words')
def off():
    tap('The Long Night'); time.sleep(1); shot('menu'); texts(); tap('Let me read every page*'); time.sleep(1); tap('Climb*'); time.sleep(1); wait('Filming this page', 90); shot('straight'); assert not any('Nothing is filmed' in w for w in words()); tap('Page 1'); time.sleep(1.5); assert 'Page 3' in texts(); shot('three-pages')
def night():
    sh('cmd uimode night yes'); time.sleep(2); tap('Page 3'); time.sleep(1); shot('dark')
ALL = [sheet, held, part, edit, ends, filmit, own, turnback, rethink, film2, off, night]
for f in ALL: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-30000:])
SERVER.kill()
