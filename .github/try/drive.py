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
    if time.time() - BEGAN > 900: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc(); back()
    p = sh(f'pidof {PKG}').strip()
    if not p and f.__name__ not in ('begins', 'goeson', 'note'):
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
def sheet():
    tap('Choose how long*'); time.sleep(1.5); shot('length'); print(words()); tap('Longer'); time.sleep(.6); shot('longer'); print([w for w in words() if 'clip' in w or ':' in w])
    for _ in range(4): tap('Shorter')
    shot('shortest'); print([w for w in words() if 'clip' in w or ':' in w]); tap('As long as it needs'); time.sleep(.6); shot('as-needed'); print(words()); tap('Pick a length'); tap('Longer'); time.sleep(.5); print([w for w in words() if 'clip' in w or ':' in w])
def lay(): tap('Lay out the scenes'); time.sleep(1.5); shot('laying-out'); wait('Make the film', 60); time.sleep(2); shot('scenes'); print(words())
def film(): tap('Make the film*'); time.sleep(3); shot('filming'); wait('Watch the film', 150); shot('filmed'); print(words()[:12]); tap('Watch the film'); time.sleep(3); shot('watching'); back()
def restart(): sh(f'am force-stop {PKG}'); start(); tap('Story'); time.sleep(1.5); shot('restarted'); print(words()[:20])
def change():
    tap('Change the length'); time.sleep(1.5); shot('change'); print(words()); tap('Shorter'); time.sleep(.5); tap('Lay out the scenes'); wait('Make the film', 60); time.sleep(1); shot('changed'); print(words())
def chapters():
    tap('Change the length'); time.sleep(1); tap('As long as it needs'); tap('Just the highlights'); time.sleep(.5); shot('highlights'); print(words()); tap('Every moment'); tap('Lay out the scenes'); time.sleep(3); wait('Make the film', 60); time.sleep(2); shot('by-chapter'); print(words())
def boards(): tap('Create'); time.sleep(1); tap('Storyboard'); time.sleep(2); shot('storyboard'); tap('Storyboard', last=True); time.sleep(1); shot('boards'); print(words()); back(); tap('Story'); time.sleep(1)
def longfile():
    tap('Your stories'); tap('New story'); time.sleep(1); tap('Open a .txt'); time.sleep(3); tap('long.txt'); time.sleep(3); shot('long-story'); print(words()[-8:]); tap('Read my story'); wait('Drag your people', 60); tap('Choose how long*'); time.sleep(1.5); shot('long-length'); print(words()); tap('5:00' if '5:00' in words() else '05:00'); tap('Lay out the scenes'); wait('Make the film', 200); time.sleep(1); shot('long-scenes'); print(words())

open('/tmp/boat.txt', 'w').write(TALE.replace('The Red Kite', 'The Blue Boat')); adb('push', '/tmp/boat.txt', '/sdcard/Download/boat.txt'); sh('content call --uri content://media --method scan_volume --arg external_primary')
def quiet(secs):
    end = time.time() + secs
    while time.time() < end:
        if not any('Qwen is' in s for s in words()): return
        time.sleep(2)
def lay(name):
    tap('Open a .txt'); time.sleep(3); tap(name); time.sleep(3); tap('Read my story'); wait('Drag your people', 60); time.sleep(1)
    tap('Choose how long*'); time.sleep(1.5); print(words())
    for _ in range(4): tap('Shorter')
    tap('Longer'); tap('Lay out the scenes'); wait('Make the film', 60); time.sleep(1); quiet(60)
def night(): return sh(f'cat /data/data/{PKG}/files/tonight/tonight.json')
def pid(): return sh(f'pidof {PKG}').strip()
def clips(): return sh(f'ls /data/data/{PKG}/files/storyboards | grep -c mp4').strip()
def log(): return open('/tmp/server.log').read()
def alarm(): return [l.strip()[:160] for l in sh('dumpsys alarm').splitlines() if 'NightReceiver' in l][:4]
def clock(t): sh('settings put global auto_time 0'); sh(f'date {t}'); print('CLOCK', sh('date').strip())
def until(f, secs, what):
    end = time.time() + secs
    while time.time() < end:
        if f(): return
        time.sleep(3)
    print('NEVER', what, night(), log()[-600:]); raise KeyError(what)
def asleep():
    sh('input keyevent HOME'); time.sleep(3); sh('input keyevent SLEEP'); time.sleep(2); sh(f'am kill {PKG}'); time.sleep(2); print('PID AFTER KILL', repr(pid()), 'IDLE', sh('dumpsys deviceidle force-idle').strip())
def one(): tap('Story'); time.sleep(1); lay('tale.txt'); shot('one')
def two(): tap('Your stories'); tap('New story'); time.sleep(1); lay('boat.txt'); shot('two')
def lineup():
    tap('Make it tonight'); time.sleep(1.5); shot('sheet'); print('SHEET', words()); tap('The Red Kite'); time.sleep(1); shot('lined'); print('LINED', words())
    tap('Make it earlier', last=True); time.sleep(1); print('MOVED', words()); assert [w for w in words() if w.startswith('The ')][:2] == ['The Red Kite', 'The Blue Boat']
def times():
    t = next(w for w in words() if re.fullmatch(r'\d?\d:\d\d.*', w)); tap(t); time.sleep(1.5); shot('picker'); print('PICKER', words()); tap('OK')
def planned():
    tap('Make them at*'); time.sleep(1.5); shot('set'); print('SET', words(), night(), alarm()); assert '"SET"' in night(); back(); time.sleep(1); shot('chip'); print('CHIP', [w for w in words() if 'onight' in w])
def begins():
    open('/tmp/failnext', 'w').write('x'); asleep()
    d = sh('date +%m%d').strip(); now = int(sh('date +%H%M').strip()); assert log().count('SENT film') == 0
    if now >= 59: d = sh("date -d '@'$(( $(date +%s) + 86400 )) +%m%d").strip()
    y = sh('date +%Y').strip(); clock(d + '0059' + y + '.50')
    until(lambda: 'SENT film' in log(), 200, 'sent'); print('PID', pid(), night()); until(lambda: '"MAKING"' in night(), 60, 'making'); time.sleep(5); print('SERVICE', 'NightService' in sh(f'dumpsys activity services {PKG}'), alarm())
def goeson():
    # The app is gone while the server works
    sh(f'am kill {PKG}'); time.sleep(1); print('PID AFTER KILL', repr(pid())); time.sleep(95); print('CLIPS BEFORE', clips())
    for i in range(5):
        c = sh("date -d '@'$(( $(date +%s) + 905 )) +%m%d%H%M%Y.%S").strip(); clock(c); time.sleep(50); print('LOOKED', i, 'pid', repr(pid()), 'clips', clips(), night())
        if '"OVER"' in night(): break
    assert '"OVER"' in night()
def note(): print('NOTE', [l.strip() for l in sh('dumpsys notification --noredact').splitlines() if 'films are ready' in l or 'film is ready' in l][:3]); print(sh(f'ls -la /data/data/{PKG}/files/storyboards'))
def morning():
    sh('dumpsys deviceidle unforce'); sh('input keyevent WAKEUP'); time.sleep(1); sh('wm dismiss-keyguard'); sh('input swipe 500 1800 500 400 200'); time.sleep(1); shot('phone'); start(); tap('Story'); time.sleep(2); shot('morning'); print('MORNING', words()[-10:]); tap("Tonight's films"  if "Tonight's films" in words() else 'Tonight*'); time.sleep(1.5); shot('summary'); print('SUMMARY', words())
    tap('Plan another night'); time.sleep(1); shot('planned-again'); print('AGAIN', words(), night())
def crashes(): print('WARN', sh("logcat -d | grep -E 'ForegroundService|NightService|Tonight|SecurityException' | tail -20"))
ALL = [one, two, lineup, times, planned, begins, goeson, note, morning, crashes]
def lay1(): pass
for f in ALL: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(log()[-30000:])
SERVER.kill()
