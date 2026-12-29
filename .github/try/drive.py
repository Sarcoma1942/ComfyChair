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
def recover():
    now = [s for s, _ in nodes()]
    if 'Story' not in now: back(); now = [s for s, _ in nodes()]
    if 'Story' not in now: start()
    tap('Story')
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
        if 'Watch' in texts: break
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
def sheet():
    tap('Story'); time.sleep(1); shot('story'); tap('Choose your own adventure'); time.sleep(1.5); shot('sheet'); texts()
    tap("What's it about?" if "What's it about?" in words() else 'What&#39;s it about?'); sh('input text "Anna%shas%sone%snight%sto%sget%sout%sof%sa%shaunted%smansion"'); time.sleep(1); back(); time.sleep(1)
    tap('Anna', last=True); tap('Ben', last=True); tap('5'); time.sleep(.5); shot('chosen'); assert 'Hero' in texts(); tap('Begin')
def first():
    time.sleep(1); shot('writing'); texts(); wait('Read it while you wait', 60); time.sleep(1); shot('casting'); tap('Read it while you wait'); time.sleep(1); shot('reading'); t = texts(); assert any('hall 1' in w for w in t) and any(w.startswith('Climb') for w in t)
    tap('Hide the words'); wait('Filming this page', 90); time.sleep(4); shot('filming'); texts(); wait('Full screen', 90); time.sleep(1); shot('playing'); t = texts(); assert ('Show the choices' in t) != any(w.startswith('Climb') for w in t)
    wait('What do you do?', 30); time.sleep(1); shot('choices'); t = texts(); assert 'Something else…' in t and 'Play it again' in t
def lit(name):
    im = Image.open(sorted(glob.glob(f'/tmp/shots/*-{name}.png'))[-1]).convert('RGB'); w, h = im.size
    c = im.getpixel((w // 2, h // 5 * 2)); print(name, c); assert sum(c) > 60
def fullscreen():
    tap('Full screen'); time.sleep(2); shot('full'); lit('full'); tap('Close full screen'); time.sleep(1.5); shot('small-again'); lit('small-again')
    tap('Play it again'); time.sleep(1); shot('replayed'); wait('Play it again', 40); tap('Full screen'); time.sleep(1.5); texts(); tap('Climb*'); time.sleep(1.5); shot('second'); t = texts(); assert any('You chose: Climb' in w for w in t)
def watch(): wait('Full screen', 120); wait('What do you do?', 30); time.sleep(1)
def second(): watch(); shot('second-choices'); t = texts(); assert 'Page 2' in t
def fatal(): tap('Open door*'); wait('Full screen', 120); wait('That was the wrong', 30); time.sleep(1); shot('dead'); t = texts(); assert 'Make it one film' in t and not any(w.startswith('Climb') for w in t)
def again(): tap('Go back and choose again'); wait('What do you do?', 10); time.sleep(1); shot('tried'); t = texts(); assert any('been this way' in w for w in t); tap('Open door*'); wait('That was the wrong', 5); shot('dead-at-once'); tap('Page 2'); wait('What do you do?', 10)
def own(): tap('Something else…'); time.sleep(1); tap('Throw the lamp*'); sh('input text "Jump%son%sthe%schandelier"'); time.sleep(1); shot('own'); tap('Do it'); time.sleep(2); shot('own-written'); t = texts(); assert any('Jump on the chandelier' in w for w in t)
def restart(): sh(f'am force-stop {PKG}'); start(); tap('Story'); time.sleep(3); shot('restarted'); t = texts(); assert 'Page 3' in t; ('Carry on' in t and tap('Carry on')); ('Film this page' in t and tap('Film this page')); watch(); shot('third'); texts()
def dead2(): tap('Open door*'); wait('Full screen', 120); wait('That was the wrong', 30); time.sleep(1); tap('Make it one film'); time.sleep(9); shot('whole-film'); texts(); back(); time.sleep(1); shot('joined'); assert 'Watch the film' in texts()
def menu(): tap('The Long Night'); time.sleep(1); shot('menu'); texts(); tap('Your stories'); time.sleep(1); shot('stories'); texts(); tap('Your stories'); time.sleep(1); shot('stories-menu'); assert 'The Long Night' in texts(); tap('The Long Night'); time.sleep(1); assert 'Page 4' in words()
def films(): tap('Gallery'); time.sleep(2); tap('Films'); time.sleep(2); shot('films'); assert 'The Long Night' in texts(); back()
def boards(): tap('Create'); time.sleep(1); tap('Storyboard'); time.sleep(2); tap('Storyboard', last=True); time.sleep(1); shot('boards'); t = texts(); assert not any(': page' in w for w in t); back()
def rewrite(): tap('Story'); time.sleep(1); tap('Page 2'); time.sleep(1); tap('The Long Night'); time.sleep(1); tap('Write this page again'); time.sleep(1); shot('rewrite'); tap('Write this page again', last=True); time.sleep(2); shot('rewritten'); texts(); tap('Stop'); time.sleep(1.5); shot('stopped'); texts()
def delete(): tap('The Long Night'); time.sleep(1); tap('Delete adventure'); time.sleep(1); tap('Delete'); time.sleep(1.5); shot('deleted'); t = texts(); assert 'Choose your own adventure' in t
ALL = [sheet, first, fullscreen, second, fatal, again, own, restart, dead2, menu, films, boards, rewrite, delete]
for f in ALL: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-30000:])
SERVER.kill()
