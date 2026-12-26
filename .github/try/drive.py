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
TALE = "The Red Kite\n\nChapter 1: The Hill\n\n" + "Anna ran up the hill with the red kite in her hands. Tom ran after her as fast as he could. \"Wait for me!\" he shouted. Rex barked and jumped at the string. The kite flew up over the trees. \"Look how high it goes!\" said Anna.\n\nChapter 2: Home\n\nThey came home to the kitchen, tired and hungry. Tommy put the kite on the table. \"Can we go again tomorrow?\" he asked. Rex was asleep already.\n"
open('/tmp/tale.txt', 'w').write(TALE); open('/tmp/long.txt', 'w').write('\n\n'.join(('Anna walked along the river and Tom threw stones. ' * 12).strip() for _ in range(40)))
for f in ('tale', 'long'): adb('push', f'/tmp/{f}.txt', f'/sdcard/Download/{f}.txt')
sh('content call --uri content://media --method scan_volume --arg external_primary')
def combo(*k): sh('input keycombination ' + ' '.join(k)); time.sleep(.6)
def opened(): tap('Story'); time.sleep(1); shot('story-tab')
def typed():
    tap('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks."'); time.sleep(1); combo('113', '29'); combo('113', '52'); back(); shot('cut'); tap('Paste'); time.sleep(1.5); shot('pasted'); print(words()); tap('Just the highlights'); time.sleep(1); shot('highlights'); tap('Every moment')
def picked(name): tap('Open a .txt'); time.sleep(3); shot('picker'); print(words()); tap(name); time.sleep(3)
def longfile(): tap('Clear'); time.sleep(1); picked('long.txt'); shot('long-story'); print(words()[-12:])
def file(): tap('Clear'); time.sleep(1); picked('tale.txt'); shot('from-file'); print(words())
def bad():
    open('/tmp/badanswer', 'w').write('x'); tap('Read my story'); time.sleep(1.5); shot('reading'); wait('Carry on', 40); shot('not-read'); tap('Carry on')
def read(): wait('Drag your people', 40); time.sleep(1); shot('people'); print(words())
def cast():
    holding('Ben', to=mid(find('Tom')), last=True, name='dragging'); time.sleep(1); shot('dropped'); print(words())
    tap('Tommy'); time.sleep(1); shot('character'); print(words()); tap('Tom', last=True); time.sleep(1.5); shot('merged'); print(words())
def lay(): tap('Lay out the scenes'); time.sleep(1.5); shot('laying-out'); wait('Film them all', 60); time.sleep(2); shot('scenes'); print(words())
def edit():
    tap('More for scene 1'); shot('scene-menu'); tap('Cut in two'); time.sleep(1); shot('cut-in-two'); print(words()); tap('More for scene 1'); tap('Join with the next scene'); time.sleep(1); shot('joined'); print(words()[:30])
def board(): tap('They came home*') if False else tap('Anna ran up*'); time.sleep(2); shot('in-storyboard'); tap('What H3 will be told'); time.sleep(1); shot('prompt'); print(words()); back(); tap('Story'); time.sleep(1.5); shot('back-in-story')
def recast():
    tap("Who's who"); time.sleep(1); shot('people-later'); tap('Ben', last=True); time.sleep(.5); shot('picked'); tap('Rex'); time.sleep(1); shot('recast'); tap('Scenes'); time.sleep(1.5); shot('recast-scenes'); tap("Who's who"); time.sleep(1); drag('Ben', 'Tom', last=True); tap('Scenes'); time.sleep(1)
def chapter(): tap('Film this chapter'); time.sleep(2); shot('filming'); wait('Watch the film', 80); shot('chapter-filmed')
def whole(): tap('Film them all'); time.sleep(2); shot('filming-all'); wait('Join the chapters', 80); time.sleep(6); shot('all-filmed'); tap('Join the chapters*'); wait('Watch the whole', 60); shot('whole'); tap('Watch the whole*'); time.sleep(3); shot('watching'); back()
def restart(): sh(f'am force-stop {PKG}'); start(); tap('Story'); time.sleep(1.5); shot('restarted'); print(words()[:20])
def again(): tap('More for this chapter'); tap('Lay out again'); time.sleep(1); shot('again'); tap('Lay out again', last=True); time.sleep(1.5); tap('Stop'); time.sleep(1); shot('stopped'); tap('Carry on'); wait('Film this chapter', 60); shot('laid-out-again')
def menus(): tap('Your stories'); shot('stories-menu'); tap('New story'); time.sleep(1); shot('new-story'); tap('Create'); tap('Storyboard'); time.sleep(1.5); shot('storyboard'); tap('Storyboard', last=True); shot('boards')
def single():
    if not os.path.exists('.github/try/short'): back()
    tap('Story'); time.sleep(1); tap('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks."'); time.sleep(1); back(); tap('Read my story'); wait('Drag your people', 40); shot('single-people'); tap('Lay out the scenes'); wait('Make the film', 60); time.sleep(1); shot('single-scenes'); tap('Make the film'); time.sleep(2); shot('single-filming'); wait('Watch the film', 80); shot('single-filmed'); tap('The story'); time.sleep(1); shot('single-text')
ALL = [opened, typed, longfile, file, bad, read, cast, lay, edit, board, recast, chapter, whole, restart, again, menus, single]
for f in ([opened, single] if os.path.exists('.github/try/short') else ALL): step(f)
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-30000:])
SERVER.kill()
