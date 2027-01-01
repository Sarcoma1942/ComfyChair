import glob, html, io, json, os, re, subprocess, time, traceback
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
        if len(b) == 4: out.append((html.unescape(g('text') or g('content-desc')), b))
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
    if time.time() - BEGAN > 760: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception:
        print('FAIL', f.__name__); traceback.print_exc(); shot('fail-' + f.__name__)
        if 'Drag handle' in words(): back()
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
put('shared_prefs/LoraDetails.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>" + ''.join(f'<string name="{k}">' + escape(json.dumps(v)) + '</string>' for k, v in {'ink_lines.safetensors': dict(words='inkwords', strength=1.0), 'speed_4step.safetensors': dict(words='', strength=.8)}.items()) + '</map>').encode())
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
def flick(up=True): sh('input swipe 540 1500 540 700 300' if up else 'input swipe 540 700 540 1500 300'); time.sleep(1)

import collections
def server(tag): return [l.strip() for l in open('/tmp/server.log') if l.startswith(tag)]

def jobs(): return [json.loads(l[6:]) for l in server('LORAS ')]
def last(): return jobs()[-1]
def fits(ok, *say): print(*say); assert ok, say
def tray(t, y=1645):
    for go in ('950 {0} 350 {0} 400', '350 {0} 950 {0} 400'):
        for _ in range(4):
            if any(s == t and b[1] > 1500 and b[2] < 1060 for s, b in nodes()): return find(t, last=True)
            sh('input swipe ' + go.format(y)); time.sleep(1)
    return find(t, last=True)
def job(kind, secs=60):
    end = time.time() + secs
    while time.time() < end:
        j = [x for x in jobs() if kind in str(x['saves'])]
        if j: time.sleep(2); return [x for x in jobs() if kind in str(x['saves'])]
        time.sleep(1)
    print(jobs()); assert False, 'NO JOB ' + kind
def typed(text):
    """A few words at a time: the pretend phone drops letters of a long line"""
    w = text.split(' ')
    for i in range(0, len(w), 3): sh('input text "' + '%s'.join(w[i:i + 3]) + ('%s' if i + 3 < len(w) else '') + '"'); time.sleep(.4)
    time.sleep(1.5)
def hidekeys():
    if 'mInputShown=true' in sh('dumpsys input_method | grep mInputShown'): back()
def has(t): return any(t in w for w in words())
def asked(): return [json.loads(l[11:]) for l in server('IDEA ASKED')]
def texts(): return [json.loads(l[6:]) for l in server('TEXTS')]
def clips(): return [json.loads(l[4:]) for l in server('JOB') if 'subject_definitions' in l]
def written(n, secs=45):
    end = time.time() + secs
    while time.time() < end:
        if len(asked()) >= n and 'Writing your prompt…' not in words(): time.sleep(1); return
        time.sleep(1)
    print(words()); assert False, 'NOT WRITTEN'
def field(label, last=False): b = find(label, last); press([b[0], b[1] + 40, b[2], b[3] + 60] if b[3] - b[1] < 60 else b)
ROUGH = 'close up of an old wizerd blowing smoke rings'

def made(): return [json.loads(l[7:]) for l in server('ANGLES {')]
def picked(): return [json.loads(l[7:]) for l in server('PICKED')]
def until(ok, secs=60, what=''):
    end = time.time() + secs
    while time.time() < end:
        if ok(): return
        time.sleep(1)
    print('WAITED', what, words()); shot('waited'); assert False, what
def desc(t): return sum(t in w for w in words())
def tile(name): return [b for s, b in nodes() if s.startswith(name + ', ')][0]
def ready(n, secs=70): until(lambda: desc(', Picture') >= n and not has('…'), secs, f'{n} READY')
def tab(): press('Previews', last=True); press('MiniMax', last=True); time.sleep(1.5)
def cards():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); tab(); press('Choose the angles'); time.sleep(2); look('sheet-anna', 1); fits(has('Anna'), words()); flick(); time.sleep(.5); press('4'); time.sleep(.5); fits('Make 4 angles' in words(), words()); press('From below'); time.sleep(.5); press('From behind'); time.sleep(.5); press('2 s'); look('chosen', 1); w = words(); fits('Make 4 angles' in w and has('One clip of about 8'), w)
def anna():
    press('Make 4 angles'); until(made, 30, 'JOB'); j = made()[0]; print(j['prompt'], j['length']); p = j['prompt']; fits('<Picture 1>' in p and '[Shot 4] At 00:06.000' in p and '(appears in [Shot 1])' not in p, 'PROMPT'); print(server('PICTURES')[-1]); fits(not server('LOST'), server('LOST')); fits(not server('ASKED'), 'NOT WRITTEN OUT'); ready(4); look('anna', 1); w = words(); fits(desc('From behind, ') == 1 and desc('From below, ') == 0, w); fits([x[1] for x in picked()[-1]] == [0, 1, 2, 3], picked()[-1])
def again(): press('New', last=True); time.sleep(2); flick()

def graphs(): return [json.loads(l[6:]) for l in server('GRAPH ')]
def rests(g): return [(k, v['inputs']) for k, v in g.items() if v['class_type'] == 'Sleep']
def h3(): return [g for g in graphs() if any(v['class_type'].startswith('MiniMaxH3') for v in g.values()) and any(v['class_type'] == 'SaveVideo' for v in g.values())]
def secs(g): r = rests(g); return r[0][1]['seconds'] if len(r) == 1 else None
def angles(): g = h3()[0]; print(rests(g)); fits(10 <= secs(g) < 11 and next(v for v in g.values() if v['class_type'] == 'SamplerCustomAdvanced')['inputs']['guider'] == [rests(g)[0][0], 0], 'ANGLES REST')
def second():
    n = len(h3()); press('Another take'); until(lambda: len(h3()) > n, 20, 'SENT'); press('Another take'); until(lambda: len(h3()) > n + 1, 20, 'SENT')
    t = [secs(g) for g in h3()]; print(t); fits(all(t) and len(set(t)) == len(t), 'EACH ITS OWN'); fits(all(not rests(g) for g in graphs() if not any(v['class_type'] == 'SaveVideo' for v in g.values())), 'PICTURES STRAIGHT ON')
def create():
    n = len(h3()); press('Create', last=True); time.sleep(1); press('Generate'); until(lambda: len(h3()) > n, 30, 'SENT'); fits(10 <= secs(h3()[-1]) < 11, 'CREATE RESTS')
def tiny():
    n = len(graphs()); press('Previews', last=True); press('Clips', last=True); time.sleep(1); print(words()); press('Make some previews'); time.sleep(1.5); press('Make 6 tiny*'); until(lambda: len(graphs()) >= n + 6, 60, 'PREVIEWS'); g = [x for x in graphs()[n:] if any('comfychair_previews' in str(v['inputs'].get('filename_prefix')) for v in x.values())]; fits(len(g) >= 6 and not any(rests(x) for x in g), 'PREVIEWS STRAIGHT ON', len(g))
def setting():
    press('Settings', last=True); press('Generation'); look('settings', 3); fits('10 s' in words(), words()); press('Rest before big clips: more'); time.sleep(.5); fits('15 s' in words(), words()); look('settings-15', 0); back(); back()
    n = len(h3()); press('Create', last=True); time.sleep(1); press('Generate'); until(lambda: len(h3()) > n, 30, 'SENT'); fits(15 <= secs(h3()[-1]) < 16, '15 IN THE JOB')
def off():
    press('Settings', last=True); press('Generation'); time.sleep(2)
    for _ in range(3): press('Rest before big clips: less')
    look('settings-off', 1); fits('Off' in words(), words()); back(); back(); n = len(h3()); press('Create', last=True); time.sleep(1); press('Generate'); until(lambda: len(h3()) > n, 30, 'SENT'); fits(secs(h3()[-1]) is None, 'OFF')
    press('Settings', last=True); press('Generation'); time.sleep(2); press('Rest before big clips: more'); press('Rest before big clips: more'); fits('10 s' in words(), words()); back(); back()
def missing():
    open('/tmp/nosleep', 'w').close(); n = len(h3()); press('Create', last=True); time.sleep(1); press('Generate'); shot('toast'); until(lambda: len(h3()) > n, 30, 'SENT'); fits(secs(h3()[-1]) is None, 'MADE ALL THE SAME')
    press('Settings', last=True); press('Generation'); look('settings-missing', 3); fits(has('needs the KJNodes'), words())
for f in [cards, anna, angles, second, create, setting]: step(f)
print(sh('logcat -d -b crash | tail -60')); SERVER.kill()
