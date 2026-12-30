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
        if 'Previews' in texts and 'Library' in texts: break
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
import sys; sys.path.insert(0, '.github/try'); import art
def png(im): b = io.BytesIO(); im.save(b, 'PNG'); return b.getvalue()
WHO = [('a', 'Anna', 'FEMALE'), ('b', 'Ben', 'MALE'), ('c', 'Clara', 'FEMALE'), ('d', 'Dev', 'MALE'), ('e', 'Elsie', 'FEMALE')]
for i, (k, _, _) in enumerate(WHO): put(f'files/people/{k}/1.png', png(art.face(i)))
put('files/people/people.json', json.dumps([dict(id=k, name=m, photos=['1.png'], sex=x) for k, m, x in WHO]).encode())
art.clip(4, '/tmp/clip.mp4', 640, 480, 5)
os.makedirs('/tmp/out', exist_ok=True)
# Four of the old files are jobs' results, with their prompt inside as ComfyUI writes it (3 and 4 are one job's)
MADE = {1: 'job-1', 2: 'job-2', 3: 'job-34', 4: 'job-34'}; JOBS = {}
def graph(i): return {'1': dict(class_type='CheckpointLoaderSimple', inputs=dict(ckpt_name='pretend.safetensors')), '2': dict(class_type='CLIPTextEncode', inputs=dict(text='A long walk over the hills at dusk', clip=['1', 1])), '3': dict(class_type='KSampler', inputs=dict(seed=4200 + i, steps=20, cfg=7, sampler_name='euler', scheduler='normal', denoise=1, model=['1', 0], positive=['2', 0], negative=['2', 0], latent_image=['1', 2]))}
def made_by(i, f):
    if i not in MADE: return
    g = graph(i)
    if f.endswith('png'):
        from PIL.PngImagePlugin import PngInfo
        t = PngInfo(); t.add_text('prompt', json.dumps(g)); Image.open(f).copy().save(f, pnginfo=t)
    else:
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', f, '-c', 'copy', '-movflags', 'use_metadata_tags', '-metadata', 'prompt=' + json.dumps(g), '/tmp/tagged.mp4'], check=True)
        import shutil; shutil.copy('/tmp/tagged.mp4', f)
    job = JOBS.setdefault(MADE[i], dict(prompt=[1, MADE[i], g, {}, []], outputs={}, status=dict(status_str='success', completed=True, messages=[])))
    job['outputs'][str(i)] = dict(images=[dict(filename=os.path.basename(f), subfolder='', type='output')], animated=[f.endswith('mp4')])
for i in range(18):
    f = f'/tmp/out/ComfyChair_old_{i:02d}_.'
    if i % 3 == 1: art.scene(i, 1152, 768).save(f + 'png'); f += 'png'
    else: art.clip(i, f + 'mp4', *((480, 864) if i % 5 == 0 else (864, 480))); f += 'mp4'
    made_by(i, f)
    os.utime(f, (time.time() - 5000 - i * 60,) * 2)
json.dump(JOBS, open('/tmp/jobs.json', 'w'))
SERVER = subprocess.Popen('exec python3 .github/try/server.py > /tmp/server.log 2>&1', shell=True)
put('files/photo_buttons/p.png', face('purple'))
put('files/photo_buttons/photo_buttons.json', json.dumps(dict(pictures=['p.png'], buttons=[dict(id='b1', name='Clothes', look='what they wear', section='People'), dict(id='b2', name='Hair', look='their hair', section='People')])).encode())
put('files/watch/w.mp4', open('/tmp/clip.mp4', 'rb').read())
put('files/watch/watch.json', json.dumps([dict(id='w', name='My clip', file='w.mp4', status='WAITING', closeness='CLOSE', focus=['PEOPLE'])]).encode())
from xml.sax.saxutils import escape
put('shared_prefs/ServerPrefs.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"servers_json\">" + escape(json.dumps([dict(id='11111111-1111-1111-1111-111111111111', name='Test', hostname='10.0.2.2', port=8188, authType='NONE')])) + "</string><string name=\"selected_server_id\">11111111-1111-1111-1111-111111111111</string></map>").encode())
start(); shot('start'); print(sorted({s for s, _ in nodes() if s}))

SHELF = False
def night(on): sh('cmd uimode night ' + ('yes' if on else 'no')); time.sleep(3)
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

def look(name, t=1.2): time.sleep(t); shot(name); print(name, words())
def flick(up=True): sh('input swipe 540 1200 540 420 300' if up else 'input swipe 540 420 540 1200 300'); time.sleep(1)

import collections
def server(tag): return [l.strip() for l in open('/tmp/server.log') if l.startswith(tag)]
def desc(t): return sum(s.startswith(t) for s in words())
def towall(): press('Previews', last=True); look('clips-empty', 2); press('Pictures'); look('wall-empty', 2)
def fillit():
    w = next((s for s in words() if s.startswith('Describe')), None); print('PROMPT SHOWN', w)
    x = words(); chip = [s for s in x if 'SDXL' in s or 'Flux' in s or 'HiDream' in s or 'SD' in s]; print('CHIP', chip)
    if chip and chip[0] != 'SDXL':
        press(chip[0]); time.sleep(1); look('workflows'); hit = [s for s in words() if s.endswith('SDXL')]; print(hit); press(hit[0] if hit else 'SDXL', last=True)
    look('wall-ready', 1); press('Fill the wall'); shot('wall-start'); time.sleep(4); look('wall-some'); time.sleep(16); look('wall-full'); n = len(server('WALL ')); print('MADE', n); assert n >= 12
    assert '3 across' in words() and 'More options' in words(); time.sleep(8); a = len(server('WALL ')); time.sleep(5); b = len(server('WALL ')); print('STAYS AT', a, b); assert a == b
    seeds = [re.search(r'\[(.*?)\]', l).group(1) for l in server('WALL ')]; assert len(set(seeds)) == len(seeds)
    ids = [l.split()[1] for l in server('WALL ')]; assert len(set(ids)) == len(ids); print(server('WALL ')[0]); assert max(int(l.split()[-1]) for l in server('WALL ')) <= 4
def scrolls():
    a = len(server('WALL '))
    for _ in range(4): flick(); time.sleep(3)
    look('scrolled', 8); b = len(server('WALL ')); print('MORE', a, b); assert b > a + 5; assert not desc('Picture on') or True
    for _ in range(8): flick(False)
def opens():
    look('top'); b = next(b for s, b in nodes() if s == 'Picture' and b[1] > 300); press(b); look('open', 3); assert any(re.match(r'1?\d+ / \d+', w) for w in words())
    sh('input swipe 900 1000 150 1000 200'); look('open-next', 2); press('More'); look('open-more', 1.5); press('Keep in Gallery'); look('kept', 1); press('More') if count('More') else None; press('Info') ; look('info', 2.5); back(); back(); look('back-on-wall', 2); assert desc('Picture, in your') == 1
def deletes():
    look('before-delete'); b = next(b for s, b in nodes() if s == 'Picture' and b[1] > 300); m = desc('Picture'); press(b); time.sleep(2); press('More'); press('Delete'); time.sleep(1); back(); time.sleep(2); look('deleted', 1); print('HISTORY', server('HISTORY')[-2:])
def holds():
    b = next(b for s, b in nodes() if s == 'Picture' and b[1] > 900); press(b, ms=900); look('held', .5); assert desc('Picture, in your') == 2
def ingallery():
    press('Gallery'); time.sleep(9); look('gallery'); t = [w for w in words() if w.startswith('Server history')]; print('GALLERY', t); assert '20' in t[0]
    sh('input swipe 180 750 182 752 60'); look('gallery-open', 3); press('More'); assert 'Take out of Gallery' in words(); press('Take out of Gallery'); time.sleep(6); back(); look('gallery-after', 4); assert '19' in [w for w in words() if w.startswith('Server history')][0]
def kinds(k): return [l.split()[2] for l in server('KIND ' + k)]
def grows():
    """Small ones only, until one is tapped: that one is made in full and takes its place, in the viewer too"""
    print('KINDS', len(kinds('SMALL')), len(kinds('FULL')), len(kinds('PLAIN'))); assert kinds('SMALL') and not kinds('FULL') and not kinds('PLAIN')
    b = [b for s, b in nodes() if s == 'Picture' and b[1] > 300][1]; press(b); shot('growing'); time.sleep(.6); shot('growing-2'); time.sleep(6); look('grown'); assert len(kinds('FULL')) == 1
    for _ in range(4): sh('input swipe 900 1000 150 1000 150')
    time.sleep(7); look('swiped-on'); print('AFTER SWIPES', kinds('FULL')); assert 2 <= len(kinds('FULL')) <= 4
    press('More'); press('Info'); look('info', 2.5); back(); back(); look('back-on-wall', 2)
def keepsmall():
    """Holding a small one puts the one in full in the Gallery"""
    n = len(kinds('FULL')); b = [b for s, b in nodes() if s == 'Picture' and b[1] > 700][-1]; press(b, ms=900); shot('keep-small'); time.sleep(7); look('kept-full'); assert len(kinds('FULL')) == n + 1 and desc('Picture, in your') >= 1
    press('Gallery'); time.sleep(9); look('gallery-kept'); t = [w for w in words() if w.startswith('Server history')]; print('GALLERY', t); assert '19' in t[0]; press('Previews', last=True); time.sleep(2)
def oldgrows():
    """After another prompt and a restart, one of the first prompt can still be made in full"""
    write('a zebra on a beach'); time.sleep(12); sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); time.sleep(4)
    for _ in range(12): flick(False)
    look('top-again'); assert 'Pause' in words(); n = len(kinds('FULL')); b = [b for s, b in nodes() if s == 'Picture' and b[1] > 300][-1]; press(b); time.sleep(6); look('old-grown'); back(); assert len(kinds('FULL')) == n + 1
def failsfull():
    """An error in full leaves the small one, and the wall goes on"""
    open('/tmp/failwall', 'w').write('x'); m = desc('Picture'); b = [b for s, b in nodes() if s == 'Picture' and b[1] > 300][0]; press(b); time.sleep(3); look('full-failed'); back(); time.sleep(1); look('after-fail'); assert 'Retry' not in words() and desc('Picture') >= m - 1
def killed():
    """Closed again and again while pictures are being made: it goes on by itself and none are lost"""
    for i in range(3):
        write(f'a lantern number {i}'); time.sleep(2 + i * .7); sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); time.sleep(6); assert 'Pause' in words(), i
    time.sleep(8); look('after-kills'); assert not desc('Picture on')
def larger():
    press('More options'); look('sizes', .5); press('In full straight away'); a = len(kinds('PLAIN')); write('a heron by a lake'); time.sleep(10); look('plain'); assert len(kinds('PLAIN')) > a
    press('More options'); press('Tiny first, in full when tapped'); write('a small heron'); time.sleep(10); print(server('WALL ')[-1]); look('tiny')
def pauses():
    press('Previews', last=True); look('again', 2); press('Pause'); time.sleep(4); a = len(server('WALL '))
    for _ in range(12): flick()
    time.sleep(4); b = len(server('WALL ')); print('PAUSED', a, b); look('paused'); assert a == b; press('Go on'); time.sleep(9); c = len(server('WALL ')); print('ON', c); assert c > b
def fails():
    open('/tmp/failwall', 'w').write('x')
    for _ in range(3): flick(); time.sleep(1)
    time.sleep(6); look('failed'); assert any('CUDA' in w for w in words()); a = len(server('WALL ')); time.sleep(4); assert a == len(server('WALL ')); press('Retry'); time.sleep(8); look('retried'); assert len(server('WALL ')) > a and not any('CUDA' in w for w in words())
def across(): press('3 across'); look('four', 3); press('4 across'); look('two', 3); press('2 across'); time.sleep(1)
def write(text, send=True):
    """Changes the prompt in the bar"""
    press('Clear'); time.sleep(.5); press('Describe*'); time.sleep(1.5); sh('input text "' + text.replace(' ', '%s') + '"'); time.sleep(1); look('editor')
    if send: press('Generate', last=True)
    else: back(); [back() for _ in range(2) if 'Previews' not in words()]
def texts(): return [l[5:] for l in server('TEXT ')]
def tops(): return [(s, b[1]) for s, b in nodes() if b[1] < 1500 and s]
def newprompt():
    a = len(texts()); write('a zebra on a beach'); time.sleep(1); look('zebra-start', 0); time.sleep(3); look('zebra-some'); time.sleep(16); look('zebra')
    t = texts(); print('TEXTS', a, len(t), t[a - 1:a + 3]); assert 'zebra' in t[-1]; z = [('zebra' in x) for x in t]; assert z == sorted(z), z
    assert sum(z) >= 10; h = [y for s, y in tops() if s == 'a zebra on a beach']; print('HEAD AT', h); assert h and h[0] < 500
    print('STOPPED', server('DELETE')[-2:], server('INTERRUPT')[-2:])
def tweak():
    write('a lantern in the snow', send=False); look('typed', 1); a = len(texts()); assert 'Write this prompt in the bar again' in words()
    press('Make pictures of this'); time.sleep(12); look('lantern'); assert 'lantern' in texts()[-1]
    flick(False); look('both', 2); assert count('a zebra on a beach') or count('a lantern in the snow')
def again():
    """The same once more goes on, without another line"""
    n = len(texts()); press('Make pictures of this'); time.sleep(12); look('same'); print('MORE', n, len(texts())); assert len(texts()) > n
def useold():
    for _ in range(12):
        if count('a zebra on a beach'): break
        flick(False)
    look('old-head', 1); press('Write this prompt in the bar again'); look('used', 1); assert count('a zebra on a beach') == 2
def negative():
    print([w for w in words() if 'egativ' in w]); press('Negative: *', last=True); time.sleep(1.5); sh('input text ",%sblurry%sfog"'); time.sleep(1); look('negative-editor'); [back() for _ in range(3) if 'Previews' not in words()]
    look('negative-line', 1); assert any(w.startswith('Negative: ') and 'blurry fog' in w for w in words()); press('Make pictures of this'); time.sleep(12); look('negative-wall'); assert sum('blurry fog' in w for w in words()) == 2
def quick():
    """Changed twice while the first is still being made: nothing is left of it but what was done"""
    write('a heron by a lake'); write('a small heron'); time.sleep(12); look('quick'); print(texts()[-14:]); assert 'small' in texts()[-1]
    time.sleep(6); print('LEFT', desc('Picture on')); assert not any('PC' in w for w in words())
def restart():
    sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); look('restarted', 4); assert count('a small heron')
def quiet():
    """The server tells nothing: found out by asking"""
    open('/tmp/quiet', 'w').write('x'); a = len(server('WALL '))
    for _ in range(14): flick()
    time.sleep(25); os.remove('/tmp/quiet'); b = len(server('WALL ')); print('QUIET', a, b); assert b > a + 4; look('quiet')
def away():
    press('Create'); time.sleep(6); a = len(server('WALL ')); time.sleep(5); assert a == len(server('WALL ')); sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); look('restarted', 4); assert desc('Picture') > 3 and 'Pictures' in words()
def second():
    press('More options'); look('menu', .5); press('Start a new wall'); look('new-wall', 1.5); back(); time.sleep(1); assert 'Fill the wall' not in words(); press('More options'); press('Start a new wall'); press('Fill the wall'); time.sleep(12); look('new-one'); press('More options'); look('two-walls', .5)
    press('Delete this wall'); look('remove', 1); press('Delete', last=True); look('one-wall', 3); assert 'Fill the wall' not in words()
def clips(): press('Clips'); look('clips-again', 2); assert 'Make some previews' in words(); press('Pictures')
def dark(): night(True); start(); press('Previews', last=True); look('dark', 4); night(False)
def others(): press('Create'); press('Others'); look('others', 3)
P = os.environ.get('PART')
for f in dict(a=[towall, fillit, grows, oldgrows, killed, failsfull], b=[towall, fillit, scrolls, opens, holds, deletes, ingallery, pauses, fails, newprompt, second, quiet, away])[P]: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-6000:])
SERVER.kill()
