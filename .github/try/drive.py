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
def board():
    press('Create'); look('empty', 2); press('Anna', last=True); press('LoRA', last=True); look('tray', 2)
    w = words(); tray('slow walk'); w += words(); sh('input swipe 950 1645 350 1645 400'); time.sleep(1); w += words(); look('tray-end'); tray('film grain'); fits('film grain' in w and 'mystery' in w and 'myface' not in w and 'ink lines' not in w and 'wan2.2 fast' not in w, 'TRAY', w)
def dragged():
    holding('film grain', to=(500, 900), last=True, name='dragging'); look('dropped'); fits('Remove film grain' in words(), 'ON BOARD', words())
def notes():
    b = tray('slow walk'); press(b, ms=900); look('sheet', 2); press('Notes'); sh('input text "Walks%svery%sslowly"'); time.sleep(1); look('typed'); back(); time.sleep(1)
    press('Add LoRA'); look('added', 2); fits('Remove slow walk' in words(), 'ADDED')
def wakes():
    press('film grain'); look('sheet-used', 2); press('Words it listens for'); sh('input text "8mm%sgrainfilm"'); back(); time.sleep(1); press('Decrease strength by 0.1'); press('Decrease strength by 0.1'); look('weaker', 1); press('Done'); look('weaker-board', 1.5)
    fits('0.8' in words(), 'STRENGTH', words())
def prompted(): press('Prompt'); look('prompt', 2); fits(any('8mm grainfilm' in w for w in words()), 'PROMPT'); back()
def makes():
    press('Generate'); j = job('ComfyChair_video')[-1]; fits(j['chains'] == [[['h3/film_grain.safetensors', .8], ['h3/slow_walk.safetensors', 1]]] and not j['bad'] and j['words'], j); look('made', 1)
    time.sleep(12); press('Cards') if count('Cards') else None; look('back-on-cards')
def binned():
    x, y = mid(find('slow walk')); sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9); sh(f'input motionevent MOVE {x} {y + 60}'); look('bin', .5); u, v = mid(find('Drop it here to throw it away'))
    for i in range(1, 6): sh(f'input motionevent MOVE {x + (u - x) * i // 5} {y + (v - y) * i // 5}')
    look('over-bin', .5); sh(f'input motionevent UP {u} {v}'); look('binned', 1.5); fits('Remove slow walk' not in words(), 'BINNED'); press('Undo'); fits('Remove slow walk' in words(), 'UNDONE'); press('Remove slow walk'); fits('Remove slow walk' not in words(), 'CROSSED')
def every():
    press('LoRA', last=True); press('All', last=True); look('picker', 2); press('All', last=True); time.sleep(.5); flick(); look('picker-all', 1); w = words(); print(w); press('Find by name or note'); sh('input text slowly'); look('found', 1.5); fits('slow walk' in words(), 'FOUND BY NOTE'); back(); time.sleep(.5); press('slow walk', last=True); look('ticked'); back(); time.sleep(1); look('picked', 1.5); fits('Remove slow walk' in words(), 'PICKED')
def own():
    press('Prompt'); press('Edit it myself*') if any(w.startswith('Edit it myself') for w in words()) else print(words()); look('own', 2)
def options():
    press('Options') if count('Options') else press('All options'); look('options', 2); print(words()); back()
def small(): sh('wm size 1080x1920'); time.sleep(3); look('short-phone', 2); sh('wm size reset; settings put system font_scale 1.3'); time.sleep(4); look('big-letters', 2); sh('settings put system font_scale 1.0'); time.sleep(3)
def german(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); look('german', 2); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4); look('english')
def restart(): sh(f'am force-stop {PKG}'); start(); press('Create'); look('restarted', 2); fits(any('film grain' == w for w in words()), 'KEPT')
def light(): night(False); look('light', 2); night(True); look('dark', 2); night(False)
# --- b
def compare():
    press('Create'); press('Anna', last=True); press('Previews'); look('start-sheet', 2); press('film grain'); press('slow walk') if count('slow walk') else print('NOT SEEN'); look('ticked-two'); press('Make 3 tiny*'); job('comfychair_previews'); time.sleep(5)
    j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; print(j); fits(len(j) == 3 and len({str(x['seeds']) for x in j}) == 1, 'SEEDS'); fits([x['chains'][0] for x in j] == [[], [['h3/film_grain.safetensors', 1]], [['h3/slow_walk.safetensors', 1]]], 'CHAINS')
    time.sleep(18); look('compared'); w = words(); fits('Without' in w and 'film grain' in w and 'slow walk' in w, w)
def round2():
    press('Make * more') if any(re.match(r'Make \d+ more', w) for w in words()) and False else press(next(w for w in words() if re.match(r'Make \d+ more', w))); time.sleep(8); j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; fits(len(j) == 6 and len({str(x['seeds']) for x in j[3:]}) == 1 and j[0]['seeds'] != j[3]['seeds'], j[3:]); time.sleep(12); look('two-rounds')
def whole():
    b = [b for s, b in nodes() if s == 'film grain'][0]; press([b[0], b[1] - 120, b[2], b[3] - 120]); time.sleep(5); j = last(); fits(j['chains'] == [[['h3/film_grain.safetensors', 1]]], j); look('whole')
def fromtab(): press('New'); look('new-sheet', 2); fits('Compare LoRAs' in words(), 'HERE TOO'); back()
def wall():
    press('Pictures'); look('wall', 2)
    chip = [s for s in words() if 'SDXL' in s or 'Flux' in s or 'HiDream' in s or 'SD' in s]; print('CHIP', chip)
    if chip and chip[0] != 'SDXL':
        press(chip[0]); time.sleep(1); hit = [s for s in words() if s.endswith('SDXL')]; press(hit[0] if hit else 'SDXL', last=True)
    look('wall-ready', 1); press('LoRA', last=True); look('wall-picker', 2); w = words(); fits('ink lines' in w and 'myface' in w and 'film grain' not in w, 'FOR PICTURES', w); press('ink lines'); look('wall-picked'); back(); look('wall-with', 1.5)
    press('Fill the wall'); time.sleep(6); j = last(); fits(j['chains'][0][0][0] == 'SDXL/ink_lines.safetensors', j)
def library():
    press('Library'); time.sleep(2)
    for _ in range(9): flick()
    look('library'); press('Show them all', last=True); look('library-all', 2); press('mystery'); look('library-sheet', 1.5); press('Notes'); sh('input text "A%ssurprise"'); back(); time.sleep(.5); press('SDXL pictures'); press('Done'); look('library-listed', 1.5); back(); flick(); flick(); look('library-noted', 1.5); fits('A surprise' in words(), 'NOTED')
def nolonger():
    press('Create'); press('LoRA', last=True); tray('slow walk'); sh('input swipe 950 1645 350 1645 400'); look('without-mystery', 1.5); fits('slow walk' in words() and 'mystery' not in words(), 'MADE FOR PICTURES')
# --- c
def twoscenes():
    press('Films', last=True); press('Storyboard'); look('storyboard', 2); press('Anna', last=True); press('What', last=True); look('what', 1.5)
    acts = [(s, b) for s, b in nodes() if s and b[1] > 1700]; print(acts[:12]); press(next(s for s, b in acts if s in ('Dances', 'Hair in the wind', 'Laughs naturally', 'Waves hello', 'Sips a drink', 'Walks towards camera')), last=True); press('Next scene'); look('scene-2', 2); press('Dances' if count('Dances') else 'Waves hello', last=True) if count('Dances') or count('Waves hello') else None; look('scene-2-act', 1)
def ask():
    press('LoRA', last=True); look('film-tray', 1.5); press('film grain', last=True); look('asked', 1.5); fits('Whole film' in words(), 'ASKED'); press('Whole film'); time.sleep(1); press('Scene 1'); look('scene-1', 2); fits('Remove film grain' in words(), 'BOTH')
def onlyone():
    press('neon night', last=True); look('asked-again', 1.5); press('Only this scene'); time.sleep(1); press('Scene 2'); look('scene-2-again', 2); fits('Remove neon night' not in words() and 'Remove film grain' in words(), 'ONE')
def filmed():
    press('Make the film*'); j = job('ComfyChair_scene_', 90); print(j); print(jobs()); fits(any(sorted(map(len, x['chains'])) == [1, 2] for x in j), 'SCENES'); look('filming')
def story():
    press('Films', last=True); press('All films'); time.sleep(1); press('Write a story'); time.sleep(2); press('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks%sat%sthe%skite."'); back(); time.sleep(1); press('Read my story'); wait('Drag your people', 60)
    for _ in range(3): sh('input swipe 540 1300 540 600 300'); time.sleep(.6)
    look('story', 1.5); press('LoRA', last=True); look('story-picker', 1.5); press('film grain'); back(); look('story-with', 1.5); fits(any(w.startswith('film grain') for w in words()), 'STORY')
    press('Choose how long*'); time.sleep(1); press('Lay out the scenes'); wait('Make the film', 90); time.sleep(1); look('laid-out', 1); n = len(jobs()); press('Make the film*'); time.sleep(3); look('story-filming'); job('ComfyChair_scene_', 90); fits(any('film_grain' in str(x['chains']) for x in jobs()[n:]), 'IN SCENES')
def adventure():
    press('Films', last=True); press('All films'); time.sleep(1); press('Adventure'); time.sleep(1.5); flick(); look('adventure', 1.5); fits('LoRAs' in words(), 'ADVENTURE'); press('LoRA', last=True); look('adventure-picker', 1.5); back(); back()
def sets(): return [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]
def hold(t, name): b = [b for s, b in nodes() if s == t][0]; press([b[0], b[1] - 100, b[2], b[3] - 100], ms=900); look(name, 2)
def tabs(): look('six-tabs', 1); w = words(); fits(all(t in w for t in ('Create', 'Previews', 'Test', 'Films', 'Gallery', 'Library')), w)
def empty(): press('Test', last=True); look('test-empty', 2); press('New test', last=True); look('no-cards', 2); fits('Put cards on Create first' in words(), 'CARDS FIRST'); press('Put cards on Create first'); fits('Generate' in words(), 'THERE')
def strengths():
    press('Anna', last=True); press('Previews'); look('previews-sheet', 2); press('Test LoRAs'); look('asked', 3); fits('Different LoRAs' in words(), 'OPENED')
    press('One, by strength'); look('by-strength', 1.5); press('film grain', last=True); look('strengths', 1.5); w = words(); fits('Make 6 tiny previews' in w and '0.40' in w, w)
    press('1.40'); fits('Make 7 tiny previews' in words(), 'SEVEN'); press('1.40'); press('Make 6 tiny*'); job('comfychair_previews'); time.sleep(8); j = sets(); print(j); fits(len(j) == 6 and len({str(x['seeds']) for x in j}) == 1, 'SEEDS')
    fits([[round(l[1], 2) for l in x['chains'][0]] for x in j] == [[], [.4], [.6], [.8], [1], [1.2]] and all('film_grain' in str(x['chains']) for x in j[1:]), 'CHAINS')
def tiles(): time.sleep(20); look('tiles'); w = words(); fits(all(t in w for t in ('Without', '0.40', '0.60', '0.80', '1.00', '1.20')) and 'Make 6 more' in w, w)
def use():
    hold('0.60', 'sheet-tile'); fits('film grain 0.60' in words(), 'TITLE'); press('Use it at 0.60*'); look('used', .5); press('Create'); time.sleep(1); press('LoRA', last=True); look('on-board', 1.5); fits('0.60' in words() and 'Remove film grain' in words(), 'ON BOARD')
def loras():
    press('Test', last=True); hold('Without', 'sheet-without'); fits(not any(w.startswith('Use it at') for w in words()), 'NO BUTTON'); back()
    press('New test'); time.sleep(1); press('neon night'); press('MiniMax H3 zoom'); look('two-loras', 1); n = len(sets()); press('Make 3 tiny*'); time.sleep(25); j = sets()[n:]; look('two-tests'); w = words(); fits(len(j) == 3 and 'neon night' in w and 'film grain' in w, j, w); press('film grain'); look('first-again', 1.5); fits('0.40' in words(), 'SWITCHED')
def apart():
    press('Previews', last=True); look('previews-empty', 2); fits('0.40' not in words(), 'APART'); press('Make some previews'); time.sleep(1.5); press('Make 6 tiny*'); time.sleep(25); look('previews-own'); press('Test', last=True); look('test-still', 2); fits('0.40' in words(), 'STAYED')
def kept(): sh(f'am force-stop {PKG}'); start(); press('Test', last=True); look('restarted', 2); fits('0.40' in words() or 'neon night' in words(), 'KEPT')
def narrow():
    sh('wm density 480'); time.sleep(5); start(); look('narrow', 2); y = [b for s, b in nodes() if s == 'Films'][-1]; sh(f'input swipe 900 {(y[1] + y[3]) // 2 - 40} 300 {(y[1] + y[3]) // 2 - 40} 300'); look('narrow-pushed', 1.5); press('Library', last=True); look('narrow-library', 2); press('Create', last=True); look('narrow-back', 2); sh('wm density reset'); time.sleep(4); start()
def large(): sh('settings put system font_scale 1.3'); time.sleep(4); look('large', 2); press('Test', last=True); look('large-test', 2); sh('settings put system font_scale 1.0'); time.sleep(3)
def german(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); press('Testen', last=True); look('german', 1.5); press('Neuer Test'); time.sleep(1.5); press('Eins, nach*'); press('film grain', last=True); look('german-sheet', 2); back(); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
def ontop(): night(True); press('Settings'); time.sleep(1); press('Look*'); look('look', 2); print(words()); t = [w for w in words() if 'tabs' in w.lower() or 'top' in w.lower()]; print(t); press(t[0]); look('tabs-top', 2); press('Test', last=True); look('top-test', 2); night(False)
P = os.environ.get('PART')
for f in dict(a=[tabs, empty, strengths, tiles, use, loras, apart, kept], b=[tabs, narrow, large, german, ontop])[P]: step(f)
print(sh('logcat -d -b crash | tail -60')); start()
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
def board():
    press('Create'); look('empty', 2); press('Anna', last=True); press('LoRA', last=True); look('tray', 2)
    w = words(); tray('slow walk'); w += words(); sh('input swipe 950 1645 350 1645 400'); time.sleep(1); w += words(); look('tray-end'); tray('film grain'); fits('film grain' in w and 'mystery' in w and 'myface' not in w and 'ink lines' not in w and 'wan2.2 fast' not in w, 'TRAY', w)
def dragged():
    holding('film grain', to=(500, 900), last=True, name='dragging'); look('dropped'); fits('Remove film grain' in words(), 'ON BOARD', words())
def notes():
    b = tray('slow walk'); press(b, ms=900); look('sheet', 2); press('Notes'); sh('input text "Walks%svery%sslowly"'); time.sleep(1); look('typed'); back(); time.sleep(1)
    press('Add LoRA'); look('added', 2); fits('Remove slow walk' in words(), 'ADDED')
def wakes():
    press('film grain'); look('sheet-used', 2); press('Words it listens for'); sh('input text "8mm%sgrainfilm"'); back(); time.sleep(1); press('Decrease strength by 0.1'); press('Decrease strength by 0.1'); look('weaker', 1); press('Done'); look('weaker-board', 1.5)
    fits('0.8' in words(), 'STRENGTH', words())
def prompted(): press('Prompt'); look('prompt', 2); fits(any('8mm grainfilm' in w for w in words()), 'PROMPT'); back()
def makes():
    press('Generate'); j = job('ComfyChair_video')[-1]; fits(j['chains'] == [[['h3/film_grain.safetensors', .8], ['h3/slow_walk.safetensors', 1]]] and not j['bad'] and j['words'], j); look('made', 1)
    time.sleep(12); press('Cards') if count('Cards') else None; look('back-on-cards')
def binned():
    x, y = mid(find('slow walk')); sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9); sh(f'input motionevent MOVE {x} {y + 60}'); look('bin', .5); u, v = mid(find('Drop it here to throw it away'))
    for i in range(1, 6): sh(f'input motionevent MOVE {x + (u - x) * i // 5} {y + (v - y) * i // 5}')
    look('over-bin', .5); sh(f'input motionevent UP {u} {v}'); look('binned', 1.5); fits('Remove slow walk' not in words(), 'BINNED'); press('Undo'); fits('Remove slow walk' in words(), 'UNDONE'); press('Remove slow walk'); fits('Remove slow walk' not in words(), 'CROSSED')
def every():
    press('LoRA', last=True); press('All', last=True); look('picker', 2); press('All', last=True); time.sleep(.5); flick(); look('picker-all', 1); w = words(); print(w); press('Find by name or note'); sh('input text slowly'); look('found', 1.5); fits('slow walk' in words(), 'FOUND BY NOTE'); back(); time.sleep(.5); press('slow walk', last=True); look('ticked'); back(); time.sleep(1); look('picked', 1.5); fits('Remove slow walk' in words(), 'PICKED')
def own():
    press('Prompt'); press('Edit it myself*') if any(w.startswith('Edit it myself') for w in words()) else print(words()); look('own', 2)
def options():
    press('Options') if count('Options') else press('All options'); look('options', 2); print(words()); back()
def small(): sh('wm size 1080x1920'); time.sleep(3); look('short-phone', 2); sh('wm size reset; settings put system font_scale 1.3'); time.sleep(4); look('big-letters', 2); sh('settings put system font_scale 1.0'); time.sleep(3)
def german(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); look('german', 2); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4); look('english')
def restart(): sh(f'am force-stop {PKG}'); start(); press('Create'); look('restarted', 2); fits(any('film grain' == w for w in words()), 'KEPT')
def light(): night(False); look('light', 2); night(True); look('dark', 2); night(False)
# --- b
def compare():
    press('Create'); press('Anna', last=True); press('Previews'); look('start-sheet', 2); press('film grain'); press('slow walk') if count('slow walk') else print('NOT SEEN'); look('ticked-two'); press('Make 3 tiny*'); job('comfychair_previews'); time.sleep(5)
    j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; print(j); fits(len(j) == 3 and len({str(x['seeds']) for x in j}) == 1, 'SEEDS'); fits([x['chains'][0] for x in j] == [[], [['h3/film_grain.safetensors', 1]], [['h3/slow_walk.safetensors', 1]]], 'CHAINS')
    time.sleep(18); look('compared'); w = words(); fits('Without' in w and 'film grain' in w and 'slow walk' in w, w)
def round2():
    press('Make * more') if any(re.match(r'Make \d+ more', w) for w in words()) and False else press(next(w for w in words() if re.match(r'Make \d+ more', w))); time.sleep(8); j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; fits(len(j) == 6 and len({str(x['seeds']) for x in j[3:]}) == 1 and j[0]['seeds'] != j[3]['seeds'], j[3:]); time.sleep(12); look('two-rounds')
def whole():
    b = [b for s, b in nodes() if s == 'film grain'][0]; press([b[0], b[1] - 120, b[2], b[3] - 120]); time.sleep(5); j = last(); fits(j['chains'] == [[['h3/film_grain.safetensors', 1]]], j); look('whole')
def fromtab(): press('New'); look('new-sheet', 2); fits('Compare LoRAs' in words(), 'HERE TOO'); back()
def wall():
    press('Pictures'); look('wall', 2)
    chip = [s for s in words() if 'SDXL' in s or 'Flux' in s or 'HiDream' in s or 'SD' in s]; print('CHIP', chip)
    if chip and chip[0] != 'SDXL':
        press(chip[0]); time.sleep(1); hit = [s for s in words() if s.endswith('SDXL')]; press(hit[0] if hit else 'SDXL', last=True)
    look('wall-ready', 1); press('LoRA', last=True); look('wall-picker', 2); w = words(); fits('ink lines' in w and 'myface' in w and 'film grain' not in w, 'FOR PICTURES', w); press('ink lines'); look('wall-picked'); back(); look('wall-with', 1.5)
    press('Fill the wall'); time.sleep(6); j = last(); fits(j['chains'][0][0][0] == 'SDXL/ink_lines.safetensors', j)
def library():
    press('Library'); time.sleep(2)
    for _ in range(9): flick()
    look('library'); press('Show them all', last=True); look('library-all', 2); press('mystery'); look('library-sheet', 1.5); press('Notes'); sh('input text "A%ssurprise"'); back(); time.sleep(.5); press('SDXL pictures'); press('Done'); look('library-listed', 1.5); back(); flick(); flick(); look('library-noted', 1.5); fits('A surprise' in words(), 'NOTED')
def nolonger():
    press('Create'); press('LoRA', last=True); tray('slow walk'); sh('input swipe 950 1645 350 1645 400'); look('without-mystery', 1.5); fits('slow walk' in words() and 'mystery' not in words(), 'MADE FOR PICTURES')
# --- c
def twoscenes():
    press('Films', last=True); press('Storyboard'); look('storyboard', 2); press('Anna', last=True); press('What', last=True); look('what', 1.5)
    acts = [(s, b) for s, b in nodes() if s and b[1] > 1700]; print(acts[:12]); press(next(s for s, b in acts if s in ('Dances', 'Hair in the wind', 'Laughs naturally', 'Waves hello', 'Sips a drink', 'Walks towards camera')), last=True); press('Next scene'); look('scene-2', 2); press('Dances' if count('Dances') else 'Waves hello', last=True) if count('Dances') or count('Waves hello') else None; look('scene-2-act', 1)
def ask():
    press('LoRA', last=True); look('film-tray', 1.5); press('film grain', last=True); look('asked', 1.5); fits('Whole film' in words(), 'ASKED'); press('Whole film'); time.sleep(1); press('Scene 1'); look('scene-1', 2); fits('Remove film grain' in words(), 'BOTH')
def onlyone():
    press('neon night', last=True); look('asked-again', 1.5); press('Only this scene'); time.sleep(1); press('Scene 2'); look('scene-2-again', 2); fits('Remove neon night' not in words() and 'Remove film grain' in words(), 'ONE')
def filmed():
    press('Make the film*'); j = job('ComfyChair_scene_', 90); print(j); print(jobs()); fits(any(sorted(map(len, x['chains'])) == [1, 2] for x in j), 'SCENES'); look('filming')
def story():
    press('Films', last=True); press('All films'); time.sleep(1); press('Write a story'); time.sleep(2); press('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks%sat%sthe%skite."'); back(); time.sleep(1); press('Read my story'); wait('Drag your people', 60)
    for _ in range(3): sh('input swipe 540 1300 540 600 300'); time.sleep(.6)
    look('story', 1.5); press('LoRA', last=True); look('story-picker', 1.5); press('film grain'); back(); look('story-with', 1.5); fits(any(w.startswith('film grain') for w in words()), 'STORY')
    press('Choose how long*'); time.sleep(1); press('Lay out the scenes'); wait('Make the film', 90); time.sleep(1); look('laid-out', 1); n = len(jobs()); press('Make the film*'); time.sleep(3); look('story-filming'); job('ComfyChair_scene_', 90); fits(any('film_grain' in str(x['chains']) for x in jobs()[n:]), 'IN SCENES')
def adventure():
    press('Films', last=True); press('All films'); time.sleep(1); press('Adventure'); time.sleep(1.5); flick(); look('adventure', 1.5); fits('LoRAs' in words(), 'ADVENTURE'); press('LoRA', last=True); look('adventure-picker', 1.5); back(); back()
def strengths():
    press('Create'); press('Anna', last=True); press('Previews'); look('start-sheet', 2); press('film grain'); look('one-ticked', 1.5); w = words(); fits('At which strengths' in w and 'Make 6 tiny previews' in w, w)
    press('1.40'); look('and-1.4'); fits('Make 7 tiny previews' in words(), 'SEVEN'); press('1.40'); press('slow walk') if count('slow walk') else press('neon night'); look('two-ticked'); w = words(); fits('At which strengths' not in w and 'Make 3 tiny previews' in w, 'TWO', w)
    press('slow walk') if count('slow walk') else press('neon night'); press('Make 6 tiny*'); job('comfychair_previews'); time.sleep(8)
    j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; print(j); fits(len(j) == 6 and len({str(x['seeds']) for x in j}) == 1, 'SEEDS')
    fits([[round(l[1], 2) for l in x['chains'][0]] for x in j] == [[], [.4], [.6], [.8], [1], [1.2]] and all('film_grain' in str(x['chains']) for x in j[1:]), 'CHAINS')
def tiles(): time.sleep(20); look('tiles'); w = words(); fits(all(t in w for t in ('Without', '0.40', '0.60', '0.80', '1.00', '1.20')) and 'Make 6 more' in w, w)
def use():
    b = [b for s, b in nodes() if s == '0.60'][0]; press([b[0], b[1] - 100, b[2], b[3] - 100], ms=900); look('sheet-tile', 2); fits('film grain 0.60' in words(), 'TITLE'); press('Use it at 0.60*'); look('used', .5); press('Create'); time.sleep(1); press('LoRA', last=True); look('on-board', 1.5); fits('0.60' in words() and 'Remove film grain' in words(), 'ON BOARD')
def without():
    press('Previews', last=True); time.sleep(1); b = [b for s, b in nodes() if s == 'Without'][0]; press([b[0], b[1] - 100, b[2], b[3] - 100], ms=900); look('sheet-without', 2); fits(not any(w.startswith('Use it at') for w in words()), 'NO BUTTON'); back()
def kept(): sh(f'am force-stop {PKG}'); start(); press('Create'); press('LoRA', last=True); look('restarted', 2); fits('0.60' in words(), 'KEPT'); press('Previews', last=True); look('previews-kept', 2); fits('0.40' in words(), 'SET KEPT')
def german(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); press('Neu'); time.sleep(1.5); press('film grain', last=True); look('german', 2); back(); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
P = os.environ.get('PART')
for f in dict(a=[strengths, tiles, use, without, kept, german])[P]: step(f)
print(sh('logcat -d -b crash | tail -60')); start()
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
def board():
    press('Create'); look('empty', 2); press('Anna', last=True); press('LoRA', last=True); look('tray', 2)
    w = words(); tray('slow walk'); w += words(); sh('input swipe 950 1645 350 1645 400'); time.sleep(1); w += words(); look('tray-end'); tray('film grain'); fits('film grain' in w and 'mystery' in w and 'myface' not in w and 'ink lines' not in w and 'wan2.2 fast' not in w, 'TRAY', w)
def dragged():
    holding('film grain', to=(500, 900), last=True, name='dragging'); look('dropped'); fits('Remove film grain' in words(), 'ON BOARD', words())
def notes():
    b = tray('slow walk'); press(b, ms=900); look('sheet', 2); press('Notes'); sh('input text "Walks%svery%sslowly"'); time.sleep(1); look('typed'); back(); time.sleep(1)
    press('Add LoRA'); look('added', 2); fits('Remove slow walk' in words(), 'ADDED')
def wakes():
    press('film grain'); look('sheet-used', 2); press('Words it listens for'); sh('input text "8mm%sgrainfilm"'); back(); time.sleep(1); press('Decrease strength by 0.1'); press('Decrease strength by 0.1'); look('weaker', 1); press('Done'); look('weaker-board', 1.5)
    fits('0.8' in words(), 'STRENGTH', words())
def prompted(): press('Prompt'); look('prompt', 2); fits(any('8mm grainfilm' in w for w in words()), 'PROMPT'); back()
def makes():
    press('Generate'); j = job('ComfyChair_video')[-1]; fits(j['chains'] == [[['h3/film_grain.safetensors', .8], ['h3/slow_walk.safetensors', 1]]] and not j['bad'] and j['words'], j); look('made', 1)
    time.sleep(12); press('Cards') if count('Cards') else None; look('back-on-cards')
def binned():
    x, y = mid(find('slow walk')); sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9); sh(f'input motionevent MOVE {x} {y + 60}'); look('bin', .5); u, v = mid(find('Drop it here to throw it away'))
    for i in range(1, 6): sh(f'input motionevent MOVE {x + (u - x) * i // 5} {y + (v - y) * i // 5}')
    look('over-bin', .5); sh(f'input motionevent UP {u} {v}'); look('binned', 1.5); fits('Remove slow walk' not in words(), 'BINNED'); press('Undo'); fits('Remove slow walk' in words(), 'UNDONE'); press('Remove slow walk'); fits('Remove slow walk' not in words(), 'CROSSED')
def every():
    press('LoRA', last=True); press('All', last=True); look('picker', 2); press('All', last=True); time.sleep(.5); flick(); look('picker-all', 1); w = words(); print(w); press('Find by name or note'); sh('input text slowly'); look('found', 1.5); fits('slow walk' in words(), 'FOUND BY NOTE'); back(); time.sleep(.5); press('slow walk', last=True); look('ticked'); back(); time.sleep(1); look('picked', 1.5); fits('Remove slow walk' in words(), 'PICKED')
def own():
    press('Prompt'); press('Edit it myself*') if any(w.startswith('Edit it myself') for w in words()) else print(words()); look('own', 2)
def options():
    press('Options') if count('Options') else press('All options'); look('options', 2); print(words()); back()
def small(): sh('wm size 1080x1920'); time.sleep(3); look('short-phone', 2); sh('wm size reset; settings put system font_scale 1.3'); time.sleep(4); look('big-letters', 2); sh('settings put system font_scale 1.0'); time.sleep(3)
def german(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); look('german', 2); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4); look('english')
def restart(): sh(f'am force-stop {PKG}'); start(); press('Create'); look('restarted', 2); fits(any('film grain' == w for w in words()), 'KEPT')
def light(): night(False); look('light', 2); night(True); look('dark', 2); night(False)
# --- b
def compare():
    press('Create'); press('Anna', last=True); press('Previews'); look('start-sheet', 2); press('film grain'); press('slow walk') if count('slow walk') else print('NOT SEEN'); look('ticked-two'); press('Make 3 tiny*'); job('comfychair_previews'); time.sleep(5)
    j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; print(j); fits(len(j) == 3 and len({str(x['seeds']) for x in j}) == 1, 'SEEDS'); fits([x['chains'][0] for x in j] == [[], [['h3/film_grain.safetensors', 1]], [['h3/slow_walk.safetensors', 1]]], 'CHAINS')
    time.sleep(18); look('compared'); w = words(); fits('Without' in w and 'film grain' in w and 'slow walk' in w, w)
def round2():
    press('Make * more') if any(re.match(r'Make \d+ more', w) for w in words()) and False else press(next(w for w in words() if re.match(r'Make \d+ more', w))); time.sleep(8); j = [x for x in jobs() if 'comfychair_previews' in str(x['saves'])]; fits(len(j) == 6 and len({str(x['seeds']) for x in j[3:]}) == 1 and j[0]['seeds'] != j[3]['seeds'], j[3:]); time.sleep(12); look('two-rounds')
def whole():
    b = [b for s, b in nodes() if s == 'film grain'][0]; press([b[0], b[1] - 120, b[2], b[3] - 120]); time.sleep(5); j = last(); fits(j['chains'] == [[['h3/film_grain.safetensors', 1]]], j); look('whole')
def fromtab(): press('New'); look('new-sheet', 2); fits('Compare LoRAs' in words(), 'HERE TOO'); back()
def wall():
    press('Pictures'); look('wall', 2)
    chip = [s for s in words() if 'SDXL' in s or 'Flux' in s or 'HiDream' in s or 'SD' in s]; print('CHIP', chip)
    if chip and chip[0] != 'SDXL':
        press(chip[0]); time.sleep(1); hit = [s for s in words() if s.endswith('SDXL')]; press(hit[0] if hit else 'SDXL', last=True)
    look('wall-ready', 1); press('LoRA', last=True); look('wall-picker', 2); w = words(); fits('ink lines' in w and 'myface' in w and 'film grain' not in w, 'FOR PICTURES', w); press('ink lines'); look('wall-picked'); back(); look('wall-with', 1.5)
    press('Fill the wall'); time.sleep(6); j = last(); fits(j['chains'][0][0][0] == 'SDXL/ink_lines.safetensors', j)
def library():
    press('Library'); time.sleep(2)
    for _ in range(9): flick()
    look('library'); press('Show them all', last=True); look('library-all', 2); press('mystery'); look('library-sheet', 1.5); press('Notes'); sh('input text "A%ssurprise"'); back(); time.sleep(.5); press('SDXL pictures'); press('Done'); look('library-listed', 1.5); back(); flick(); flick(); look('library-noted', 1.5); fits('A surprise' in words(), 'NOTED')
def nolonger():
    press('Create'); press('LoRA', last=True); tray('slow walk'); sh('input swipe 950 1645 350 1645 400'); look('without-mystery', 1.5); fits('slow walk' in words() and 'mystery' not in words(), 'MADE FOR PICTURES')
# --- c
def twoscenes():
    press('Films', last=True); press('Storyboard'); look('storyboard', 2); press('Anna', last=True); press('What', last=True); look('what', 1.5)
    acts = [(s, b) for s, b in nodes() if s and b[1] > 1700]; print(acts[:12]); press(next(s for s, b in acts if s in ('Dances', 'Hair in the wind', 'Laughs naturally', 'Waves hello', 'Sips a drink', 'Walks towards camera')), last=True); press('Next scene'); look('scene-2', 2); press('Dances' if count('Dances') else 'Waves hello', last=True) if count('Dances') or count('Waves hello') else None; look('scene-2-act', 1)
def ask():
    press('LoRA', last=True); look('film-tray', 1.5); press('film grain', last=True); look('asked', 1.5); fits('Whole film' in words(), 'ASKED'); press('Whole film'); time.sleep(1); press('Scene 1'); look('scene-1', 2); fits('Remove film grain' in words(), 'BOTH')
def onlyone():
    press('neon night', last=True); look('asked-again', 1.5); press('Only this scene'); time.sleep(1); press('Scene 2'); look('scene-2-again', 2); fits('Remove neon night' not in words() and 'Remove film grain' in words(), 'ONE')
def filmed():
    press('Make the film*'); j = job('ComfyChair_scene_', 90); print(j); print(jobs()); fits(any(sorted(map(len, x['chains'])) == [1, 2] for x in j), 'SCENES'); look('filming')
def story():
    press('Films', last=True); press('All films'); time.sleep(1); press('Write a story'); time.sleep(2); press('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks%sat%sthe%skite."'); back(); time.sleep(1); press('Read my story'); wait('Drag your people', 60)
    for _ in range(3): sh('input swipe 540 1300 540 600 300'); time.sleep(.6)
    look('story', 1.5); press('LoRA', last=True); look('story-picker', 1.5); press('film grain'); back(); look('story-with', 1.5); fits(any(w.startswith('film grain') for w in words()), 'STORY')
    press('Choose how long*'); time.sleep(1); press('Lay out the scenes'); wait('Make the film', 90); time.sleep(1); look('laid-out', 1); n = len(jobs()); press('Make the film*'); time.sleep(3); look('story-filming'); job('ComfyChair_scene_', 90); fits(any('film_grain' in str(x['chains']) for x in jobs()[n:]), 'IN SCENES')
def adventure():
    press('Films', last=True); press('All films'); time.sleep(1); press('Adventure'); time.sleep(1.5); flick(); look('adventure', 1.5); fits('LoRAs' in words(), 'ADVENTURE'); press('LoRA', last=True); look('adventure-picker', 1.5); back(); back()
P = os.environ.get('PART')
for f in dict(a=[board, dragged, notes, wakes, makes, binned, every], b=[compare, library, nolonger], c=[story])[P]: step(f)
print(sh('logcat -d -b crash | tail -80'))
print('\n'.join(server('LORAS ') + server('META '))[-6000:]); print(open('/tmp/server.log').read()[-3000:])
SERVER.kill()
