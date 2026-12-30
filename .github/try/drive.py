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
    if time.time() - BEGAN > 620: print('SKIPPED', f.__name__); return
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
put('shared_prefs/LoraDetails.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>" + ''.join(f'<string name="{k}">' + escape(json.dumps(v)) + '</string>' for k, v in {'ink_lines.safetensors': dict(words='inkwords', strength=1.0), 'speed_4step.safetensors': dict(words='', strength=.8), 'oil_paint.safetensors': dict(tags='canvas, cat', strength=.6), 'film_grain.safetensors': dict(tags='cat'), 'neon_night.safetensors': dict(tags='dances, dancing, dance', strength=.7), 'slow_walk.safetensors': dict(tags='umbrella')}.items()) + '</map>').encode())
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
def sheets():
    sh('wm size 1080x1920'); time.sleep(3); start(); press('Anna', last=True); press('Previews'); look('short-previews', 2); fits('Make 6 tiny previews' in words(), 'IN REACH'); back(); press('Test', last=True); press('New test', last=True); press('One, by strength'); press('film grain', last=True); look('short-test', 2); fits('Make 6 tiny previews' in words(), 'IN REACH TOO'); sh('wm size reset')
def pick(*paths, one=False, name=None):
    press('Choose a LoRA' if one else 'Choose LoRAs'); time.sleep(1.5)
    for p in paths:
        press('LoRAs', last=True); *f, x = p.split('/')
        for d in f: press(d)
        press(x)
    if name: look(name, 1)
    press('OK*'); time.sleep(1)
def shots(): return [json.loads(l[6:]) for l in server('LORAS ') if 'comfychair_wall' in l]
def posted(n, secs=40):
    end = time.time() + secs
    while time.time() < end:
        if len(shots()) >= n: time.sleep(1); return shots()
        time.sleep(1)
    print(shots()); assert False, f'ONLY {len(shots())} OF {n}'
def arrived(n, secs=40):
    end = time.time() + secs
    while time.time() < end:
        if count('Picture') + count('Picture, in your Gallery') >= n: return
        time.sleep(1)
    print(words()); assert False, 'NOT ALL THERE'
def sdxl():
    chip = [s for s in words() if s.startswith('Workflow: ')]; print('CHIP', chip)
    if chip and chip[0] != 'Workflow: SDXL':
        press(chip[0]); time.sleep(1); print(words()); hit = [s for s in words() if s == 'SDXL' or s.endswith(' SDXL') and not s.startswith('Write')]; print(hit); press(hit[0] if hit else 'SDXL', last=True); time.sleep(1)
def chains(j): return [[[l[0].split('/')[-1].split('.saf')[0], round(l[1], 2)] for l in (x['chains'] or [[]])[0]] for x in j]
def opening():
    press('Test', last=True); look('clips-empty', 2); fits('Clips' in words() and 'Pictures' in words(), 'SWITCH'); press('Pictures'); look('pictures-empty', 2); fits('New test' in words(), 'NEW')
def speed():
    press('Previews', last=True); press('Pictures', last=True); time.sleep(2); sdxl(); look('wall', 1); press('LoRA', last=True); time.sleep(1.5); press('speed 4step'); look('speed-on', 1); back(); time.sleep(1); fits(any(w.startswith('speed 4step 0.80') for w in words()), words())
def different():
    press('Test', last=True); time.sleep(1); fits('New test' in words() and not any('tiny clips' in w for w in words()), 'STAYED ON PICTURES'); press('New test', last=True); look('sheet', 2.5); w = words(); fits(any(x.startswith('On in every picture: speed 4step 0.80') for x in w) and 'Choose LoRAs' in w, w)
    pick('SDXL/ink lines', 'pony/soft light', name='picker-two'); look('sheet-ticked', 1); press('Make 3 pictures'); j = posted(3); print(j)
    fits(chains(j) == [[['speed_4step', .8]], [['speed_4step', .8], ['ink_lines', 1]], [['speed_4step', .8], ['soft_light', 1]]], chains(j)); fits(len({str(x['seeds']) for x in j}) == 1, 'ONE SEED', [x['seeds'] for x in j]); time.sleep(1)
    arrived(3); look('three', 2); w = words(); fits(all(t in w for t in ('Without', 'ink lines', 'soft light', 'Make 3 more')), w)
    texts = [l for l in open('/tmp/server.log') if l.startswith('TEXTS ')]; print(texts[-3:]); fits(['inkwords' in t for t in texts[-3:]] == [False, True, False], 'WORDS')
def strength():
    n = len(shots()); press('New test'); time.sleep(2); press('One, by strength'); pick('SDXL/ink lines', one=True); look('sheet-strengths', 1.5); fits('Make 6 pictures' in words(), words()); press('Make 6 pictures'); j = posted(n + 6)[n:]
    fits(chains(j) == [[['speed_4step', .8]]] + [[['speed_4step', .8], ['ink_lines', s]] for s in (.4, .6, .8, 1, 1.2)] and len({str(x['seeds']) for x in j}) == 1, chains(j)); arrived(6); look('six', 2); w = [x for x in words() if re.fullmatch(r'Without|\d\.\d\d', x)]; fits(w[:6] == ['Without', '0.40', '0.60', '0.80', '1.00', '1.20'], 'IN ORDER', w)
def again():
    n = len(shots()); press('Make 6 more'); j = posted(n + 6); fits(j[-1]['seeds'] != j[n - 1]['seeds'] and len({str(x['seeds']) for x in j[n:]}) == 1, 'NEW SEED'); time.sleep(9); look('two-rounds', 1); press('3 across'); look('four-across', 1.5); press('4 across'); look('two-across', 1.5); press('2 across')
def viewer():
    b = [b for s, b in nodes() if s == '0.60'][0]; press([b[0], b[1] - 150, b[2], b[3] - 150]); look('viewer', 3); fits('ink lines 0.60' in words(), 'NAMED', words()); sh('input swipe 900 1100 150 1100 200'); look('viewer-next', 2); fits('ink lines 0.80' in words(), 'NEXT', words())
    press('More'); look('viewer-more', 1.5); print(words()); flick(); press('Keep in Gallery'); look('viewer-kept', 1); back(); time.sleep(1); look('after-viewer', 1); fits(count('Picture, in your Gallery') >= 1, words())
def use():
    hold('0.60', 'held'); w = words(); fits('ink lines 0.60' in w and 'Use it at 0.60 for my pictures' in w, w); press('Use it at 0.60*'); look('used', .5); press('Previews', last=True); look('on-wall', 2); fits('2 LoRAs' in words(), words()); press('2 LoRAs'); look('on-wall-list', 1.5); fits(any(w.startswith('0.60') for w in words()), words()); back()
    press('Test', last=True); time.sleep(1); press('New test'); look('sheet-two-on', 2); press('One, by strength'); pick('SDXL/ink lines', one=True); time.sleep(1); flick(); look('sheet-two-on-tested', 1); fits('On in every picture: speed 4step 0.80' in words(), 'NOT ITSELF', words()); back()
def gallery():
    press('Gallery', last=True); look('gallery', 4); press('Test', last=True); time.sleep(1.5)
def failing():
    open('/tmp/failwall', 'w').write(''); n = len(shots()); press('Make 6 more'); posted(n + 6); time.sleep(8); flick(); flick(); look('failed', 1); fits(any('CUDA' in w for w in words()), words()); b = [b for s, b in nodes() if 'CUDA' in s][0]; press(b); j = posted(n + 7); fits(j[-1]['chains'] == j[n]['chains'] and j[-1]['seeds'] == j[n]['seeds'], 'SAME AGAIN'); time.sleep(4); look('mended', 1); fits(not any('CUDA' in w for w in words()), 'MENDED')
def kept():
    sh(f'am force-stop {PKG}'); start(); press('Test', last=True); look('restarted', 3); fits('Pictures' in words() and '0.60' in words(), words())
def switching():
    w = [x for x in words() if x.startswith('ink lines, soft')]; print(w); press(w[0]); look('first-test', 2); fits('soft light' in words(), 'SWITCHED'); press('Delete', last=True); look('delete', 1.5); press('Delete', last=True); look('deleted', 1.5); fits('soft light' not in words() and '0.60' in words(), words())
def fromcards():
    press('Create', last=True); press('Anna', last=True); press('Previews'); time.sleep(2); press('Test LoRAs'); look('asked-clips', 3); fits('Choose LoRAs' in words(), words()); pick('h3/film grain', name='picker-h3'); press('Make 2 tiny*'); time.sleep(12); look('clips-test', 1); fits('Pictures' in words() and 'Without' in words(), 'CLIPS'); press('Pictures', last=True); look('back-to-pictures', 1.5); fits('0.60' in words(), 'BACK')
def quick(): press('Test', last=True); press('Pictures'); time.sleep(1.5); press('New test', last=True); time.sleep(2); sdxl(); look('quick-sheet', 1); press('One, by strength'); pick('SDXL/ink lines', one=True); press('Make 6 pictures'); posted(6); arrived(6); look('quick-six', 2)
def short(): sh('wm size 1080x1920'); time.sleep(3); look('short', 2); press('New test'); look('short-sheet', 2.5); press('One, by strength'); pick('SDXL/ink lines', one=True); look('short-sheet-strengths', 1); fits('Make 6 pictures' in words(), 'IN REACH'); press('Choose a LoRA'); look('short-picker', 1.5); press('Cancel'); back(); sh('wm size reset'); time.sleep(3)
def big(): sh('settings put system font_scale 1.3'); time.sleep(4); look('big', 2); press('New test'); look('big-sheet', 2); press('Choose LoRAs'); look('big-picker', 1.5); press('Cancel'); back(); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark(): night(True); look('dark', 2); press('New test'); look('dark-sheet', 2); press('Choose LoRAs'); look('dark-picker', 1.5); press('Cancel'); back(); night(False)
def deutsch(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); look('de', 1.5); press('Neuer Test'); look('de-sheet', 2); press('LoRAs auswählen'); look('de-picker', 1.5); press('Abbrechen'); back(); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
def always():
    press('Test', last=True); press('Pictures'); time.sleep(1.5); press('New test', last=True); time.sleep(2); sdxl(); look('sheet', 1.5); w = words(); fits('Always on' in w and 'Always add a LoRA' in w and any(x.startswith('Options ·') for x in w), w)
    press('Always add a LoRA'); time.sleep(1.5); press('LoRAs', last=True); press('SDXL'); press('speed 4step'); look('always-picker', 1); press('OK*'); time.sleep(1.5); look('always-on', 1); w = words(); fits('Remove speed 4step' in w and '0.80' in w, w)
def strong(): press('speed 4step'); look('always-sheet', 1.5); press('Decrease strength by 0.1'); press('Done'); look('always-weaker', 1.5); fits('0.70' in words(), words())
def setting():
    press([x for x in words() if x.startswith('Options ·')][0]); look('options', 2.5); press([x for x in words() if x.startswith('dpmpp_2m_sde, karras')][0]); time.sleep(1); flick(); look('options-scheduler', 1.5); w = words(); print(w); fits('Scheduler' in w and 'Sampler' in w, w)
    press('Scheduler'); look('schedulers', 1.5); w = words(); print(w); press([x for x in w if x in ('simple', 'normal', 'sgm_uniform', 'exponential')][-1]); time.sleep(1); look('chosen', 1)
    for _ in range(3):
        if 'Always on' in words() and 'Scheduler' not in words(): break
        back()
    look('back-on-sheet', 1.5); w = words(); fits('Always on' in w and any(x.startswith('Options ·') and 'karras' not in x for x in w), w)
def tested():
    pick('SDXL/ink lines'); look('ready', 1.5); fits('Make 2 pictures' in words(), words()); press('Make 2 pictures'); j = posted(2); fits(chains(j) == [[['speed_4step', .7]], [['speed_4step', .7], ['ink_lines', 1]]], chains(j)); arrived(2); look('two', 2); fits(any(w.startswith('On in every picture: speed 4step 0.70') for w in words()), words())
    l = [json.loads(x[8:])['scheduler'] for x in open('/tmp/server.log') if x.startswith('SAMPLER')][-2:]; fits(len(l) == 2 and 'karras' not in l, l)
def itself():
    press('New test'); time.sleep(2); fits('Remove speed 4step' in words(), 'STILL ON'); press('One, by strength'); pick('SDXL/speed 4step', one=True); flick(); look('itself', 1.5); fits(any(w.startswith('speed 4step is being tested') for w in words()), words()); back()
def stays(): sh(f'am force-stop {PKG}'); start(); press('Test', last=True); time.sleep(1.5); press('New test'); look('restarted-sheet', 2.5); fits('Remove speed 4step' in words() and '0.70' in words(), words()); press('Remove speed 4step'); look('taken-off', 1.5); fits('Remove speed 4step' not in words(), 'OFF'); back()
def folders():
    press('New test'); time.sleep(2); press('Choose LoRAs'); look('picker', 2); press('LoRAs', last=True); time.sleep(1); look('picker-top', 1); w = words(); fits(all(x in w for x in ('SDXL', 'h3', 'pony', 'mystery')) and 'ink lines' not in w, 'FOLDERS', w)
    press('SDXL'); look('in-sdxl', 1); w = words(); fits('styles' in w and 'ink lines' in w and 'film grain' not in w, w); press('styles'); time.sleep(.7); fits('oil paint' in words(), words()); press('Select all'); look('all-ticked', 1); fits('OK (2)' in words() and 'Select none' in words(), words())
    back(); time.sleep(.7); look('back-up', 1); fits('ink lines' in words(), 'UP A FOLDER'); press('Everything in styles'); time.sleep(.5); fits('OK' in words(), 'NONE'); press('Everything in styles'); press('ink lines'); fits('OK (3)' in words(), words())
    press('Find by name or note'); sh('input text ink'); time.sleep(1.5); look('found', 1); w = words(); fits('ink wash' in w and 'ink lines' in w and 'oil paint' not in w, w); back(); time.sleep(.6); press('Clear search'); press('OK (3)'); look('picked-three', 1.5); w = words(); fits('Make 4 pictures' in w and 'oil paint' in w, w)
    press('Choose LoRAs'); time.sleep(1.5); fits('OK (3)' in words() and 'ink lines' in words(), 'SAME FOLDER', words()); press('Select all'); press('Cancel'); time.sleep(1); fits('Make 4 pictures' in words(), 'CANCELLED', words()); press('Remove oil paint'); fits('Make 3 pictures' in words(), words()); back()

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
# --- a: pictures
def wallidea():
    press('Previews', last=True); press('Pictures', last=True); time.sleep(2); sdxl(); look('wall', 1)
    w = words(); fits('Write it for SDXL' in w, w)
    if 'Clear' in w: press('Clear'); time.sleep(.5)
    press('Describe*'); time.sleep(1.5); typed(ROUGH); look('editor', 1); fits(has('9 words'), words())
    [back() for _ in range(3) if 'Previews' not in words()]; look('wall-typed', 1); w = words(); fits('9 words' in w, w)
def writes():
    press('Write it for SDXL'); time.sleep(1.5); look('writing', 0); fits('Writing your prompt…' in words(), words()); written(1); look('written', 1); w = words()
    fits(any('photo of an old wizard' in x for x in w) and any('good length for SDXL' in x for x in w) and 'Write it again' in w and 'Back to my words' in w and any(x.startswith('Negative: extra people') for x in w), w)
    q = asked()[-1]; fits(ROUGH in q and 'SDXL' in q and 'NEGATIVE' in q, q); print('FRONT', server('POSTED')[-1])
def fro():
    press('Back to my words'); look('mine', 1); w = words(); fits(ROUGH in w and 'Use the new words' in w and '9 words' in w, w); press('Use the new words'); time.sleep(1); fits(has('photo of an old wizard'), words())
def filled():
    press('Fill the wall') if 'Fill the wall' in words() else press('Make these pictures*'); j = posted(1); t = texts()[-1]; print(t); fits(any(x and x.startswith('photo of an old wizard') for x in t) and any(x and x.startswith('extra people') for x in t), t); time.sleep(6); look('filled', 1)
def ponykind():
    n = len(asked()); press("What it's written for"); look('kinds', 1); w = words(); fits('Pony (tags)' in w and 'Flux, Qwen and others' in w, w); press('Pony (tags)'); time.sleep(1); press('Write it again'); written(n + 1); look('pony', 1); fits(has('score_9, score_8_up, score_7_up, 1boy'), words()); fits(ROUGH in asked()[-1] and 'Pony' in asked()[-1], 'MY WORDS AGAIN', asked()[-1][:400])
def refused():
    open('/tmp/badidea', 'w').write(''); n = len(asked()); press('Write it again'); written(n + 1); look('refused', 1); w = words(); fits("The details couldn't be written" in w and has('score_9'), w)
def stopped():
    press('Write it again'); time.sleep(1); press('Stop writing'); look('stopped', 1.5); w = words(); fits('Write it again' in w and has('score_9'), w); print(server('DELETE')[-2:], server('INTERRUPT')[-2:])
def sheet():
    press('Test', last=True); press('Pictures'); time.sleep(1.5); press('New test', last=True); time.sleep(2); look('test-sheet', 1); w = words(); fits('Write it again' in w and 'Negative prompt' in w and has('words · '), w)
    press('Back to my words'); time.sleep(1); look('test-mine', 1); fits(ROUGH in words(), words()); n = len(asked()); press("What it's written for"); press('SDXL', last=True); time.sleep(1); press('Write it for SDXL'); time.sleep(1); look('test-writing', 0); written(n + 1); look('test-written', 1); fits(has('photo of an old wizard') and has('extra people'), words())
    pick('SDXL/ink lines'); n = len(shots()); press('Make 2 pictures'); posted(n + 2); t = texts()[-2:]; print(t); fits(all(any(y and 'photo of an old wizard' in y for y in x) for x in t), t)
def again_(): sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); time.sleep(2); look('restarted', 1); w = words(); fits('Write it again' in w and 'Back to my words' in w, w)
def away():
    n = len(asked()); press('Write it again'); time.sleep(2); press('Gallery', last=True); time.sleep(14); press('Previews', last=True); time.sleep(3); look('came-in-meanwhile', 1); fits(len(asked()) == n + 1 and 'Write it again' in words(), words())
def cfgone():
    press([x for x in words() if x.startswith('CFG') or 'CFG' in x][0]); time.sleep(1.5); look('cfg', 1); print(words())
def longone():
    press('Clear'); time.sleep(.5); press('Describe*'); time.sleep(1.5); [typed('red blue ' * 7) for _ in range(5)]; time.sleep(8); look('long-editor', 1); fits(has('a bit long for SDXL'), words()); [typed('red blue ' * 5) for _ in range(4)]; time.sleep(6); look('too-long-editor', 1); fits(has('too long for SDXL'), words()); [back() for _ in range(3) if 'Previews' not in words()]; look('too-long-wall', 1)
# --- b: clips
def nocards():
    press('Previews', last=True); press('Clips', last=True) if 'Clips' in words() else None; time.sleep(1); press('Make some previews'); look('sheet-cards', 2); w = words(); fits('My cards' in w and 'An idea' in w and 'Put cards on Create first' in w, w)
    press('An idea'); look('sheet-idea', 1); field('What happens in the clip?'); typed('a woman opens her umbrella in the rain and says typical'); hidekeys(); look('idea-typed', 1); w = words(); fits(has('11 words · MiniMax H3 likes') and 'Write it for MiniMax H3' in w, w)
def h3():
    press('Write it for MiniMax H3'); time.sleep(1.5); look('idea-writing', 0); written(1); look('idea-written', 1); w = words(); fits(has('People: <Subject 1> is a woman') and 'Back to my words' in w and has('words · '), w); print(asked()[-1][:1500])
    press('Back to my words'); time.sleep(1); fits(has('a woman opens her umbrella'), words()); press('Use the new words'); time.sleep(1)
def tiny6():
    n = len(clips()); press([w for w in words() if re.match(r'Make \d+ tiny', w)][0]); job('comfychair_previews'); time.sleep(8); c = clips()[n:]; print(json.dumps(c[-1])[:3000]); fits('curly brown hair' in str(c[-1]) and '<d>' in str(c[-1]) and 'Typical' in str(c[-1]), 'IN JOB'); fits(not server('LOST'), server('LOST')); time.sleep(12); look('idea-previews', 1)
    fits(not any('comfychair_details' in l for l in server('LORAS')), 'NOT WRITTEN TWICE')
def withanna():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); press('Previews', last=True); time.sleep(1); press('New', last=True); look('sheet-anna', 2); w = words(); fits(has('With Anna from Create') and has('The people on Create have changed'), w)
    b = [b for s, b in nodes() if re.match(r'Make \d+ tiny', s)]; print('BUTTON', b, 'STALE')
    n = len(asked()); press('Write it again'); written(n + 1); look('anna-written', 1); q = asked()[-1]; print(q[:2500]); fits('WHO IS IN IT' in q and 'a woman opens her umbrella' in q and '"Anna"' in q, 'ASKED WITH HER'); w = words(); fits(has('People: <Subject 1> is') and not has('have changed'), w)
    n = len(clips()); press([w for w in words() if re.match(r'Make \d+ tiny', w)][0]); time.sleep(12); c = clips()[n:]; print(json.dumps(c[-1])[:3000]); fits('<Picture 1>' in str(c[-1]) and 'umbrella' in str(c[-1]), 'HER PICTURE'); fits(server('UPLOAD'), 'UPLOADED'); time.sleep(8); look('anna-previews', 1)
def rough():
    press('New', last=True); time.sleep(2); press('Back to my words'); time.sleep(1); look('rough', 1); n = len(clips()); m = len(server('ASKED')); press([w for w in words() if re.match(r'Make \d+ tiny', w)][0]); time.sleep(35); print(server('ASKED')[m:][:1]); c = clips()[n:]; print(json.dumps(c[-1:])[:3000]); fits(len(server('ASKED')) > m and c, 'WRITTEN BY ITSELF'); look('rough-previews', 1)
def without():
    press('New', last=True); time.sleep(2); press('With Anna from Create'); time.sleep(1); look('without-anna', 1); press('With Anna from Create'); time.sleep(.5); press('My cards'); look('back-to-cards', 1); fits(has('Anna') and 'What happens in the clip?' not in words(), words()); press('An idea'); time.sleep(.5); back()
def testclips():
    press('Test', last=True); time.sleep(1); press('Clips') if 'Clips' in words() else None; press('New test', last=True); time.sleep(2.5); look('clip-test', 1); w = words(); fits('An idea' in w and has('a woman opens her umbrella'), w); press('Use the new words'); time.sleep(1); look('clip-test-new', 1)
    for _ in range(3):
        if 'Choose LoRAs' in words(): break
        flick()
    pick('h3/film grain'); n = len(sets()); press('Make 2 tiny*'); time.sleep(12); j = sets()[n:]; print(j); fits(len(j) == 2 and [x['chains'][0] for x in j] == [[], [['h3/film_grain.safetensors', 1]]] and 'umbrella' in str(clips()[-1]), j); time.sleep(5); look('clip-tested', 1)
def keptidea(): sh(f'am force-stop {PKG}'); start(); press('Previews', last=True); time.sleep(1); press('New', last=True); time.sleep(2); look('idea-restarted', 1); fits(has('People: <Subject 1>'), words()); back()
def h3bad(): open('/tmp/badidea', 'w').write(''); press('New', last=True); time.sleep(2); n = len(asked()); press('Write it again'); written(n + 1); look('h3-refused', 1); fits("The details couldn't be written" in words() and has('People: <Subject 1>'), words()); back()
# --- c: looks
def fill():
    press('Previews', last=True); press('Pictures', last=True); time.sleep(2); sdxl(); 'Clear' in words() and press('Clear'); press('Describe*'); time.sleep(1.5); typed(ROUGH); [back() for _ in range(3) if 'Previews' not in words()]; press('Write it for SDXL'); written(1); look('wall-ready', 1)
    press('Create', last=True); press('Anna', last=True); press('Previews', last=True); press('Clips', last=True); time.sleep(1); press('Make some previews'); time.sleep(2); press('An idea'); time.sleep(.5); field('What happens in the clip?'); typed('she opens her umbrella'); hidekeys(); press('Write it for MiniMax H3'); written(2); look('sheet-ready', 1); back()
def tour(name, previews='Previews', make='Make some previews', pics='Pictures', clip='Clips', test='Test', new='New test'):
    press(previews, last=True); time.sleep(1); press(make); look(name + '-clip-sheet', 2); back(); press(pics, last=True); look(name + '-wall', 2); press(test, last=True); press(pics, last=True); time.sleep(1); press(new, last=True); look(name + '-picture-test', 2.5); back(); press(clip, last=True); time.sleep(1); press(new, last=True); look(name + '-clip-test', 2.5); back(); press(previews, last=True); press(clip, last=True)
def short(): sh('wm size 1080x1920'); time.sleep(4); tour('short'); sh('wm size reset'); time.sleep(3)
def big(): sh('settings put system font_scale 1.3'); time.sleep(4); tour('big'); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark(): night(True); tour('dark'); night(False)
def deutsch():
    sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); w = words(); print(w); tour('de', [x for x in w if x.startswith('Vorschau')][-1], 'Vorschauen machen', 'Bilder', 'Clips', 'Testen', 'Neuer Test'); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
def leave(t='Previews'):
    for _ in range(4):
        time.sleep(1.2)
        if t in words(): return
        back()
def wallon(): press('Previews', last=True); press('Pictures', last=True); time.sleep(2); sdxl()
def fresh(text):
    if 'Clear' in words(): press('Clear'); time.sleep(.5)
    press('Describe what you want*'); time.sleep(1.5); typed(text)
def tagit():
    wallon(); press('LoRA', last=True); time.sleep(1.5); b = [x for x in words() if x.lower().startswith('note') and 'ink lines' in x]; print(b, words()); press(b[0]); time.sleep(1.5); look('sheet', 1); fits('Tags' in words(), words()); press('Tags'); time.sleep(.7); typed('sketch, ink drawing'); hidekeys(); look('sheet-tagged', 1); back(); time.sleep(1.2)
    press('Find by name*'); time.sleep(.5); typed('sketch'); look('found-by-tag', 1); fits('ink lines' in words() and 'soft light' not in words(), words()); leave()
def offered():
    fresh('a sketch of two cats in a train'); look('editor-hints', 1); w = words(); fits('Add ink lines' in w and '“sketch” is in your prompt' in w and 'Add oil paint' in w and 'Add film grain' not in w, w)
    leave(); look('wall-hints', 1); fits('Add ink lines' in words(), words()); press('Add ink lines'); look('added', .3); w = words(); fits('Add ink lines' not in w and 'ink lines 1.00' in w and 'Add oil paint' in w, w)
def waved():
    press('Not now: oil paint'); look('waved', 1); fits('Add oil paint' not in words(), words()); press('Clear'); time.sleep(.5); fresh('a dog'); leave(); fits('Add oil paint' not in words(), 'NO CAT'); fresh('a cat'); leave(); look('back-anew', 1); fits('Add oil paint' in words(), words())
def inwall(): press('Fill the wall') if 'Fill the wall' in words() else press('Make these pictures*'); j = posted(1); fits(chains(j[-1:]) == [[['ink_lines', 1]]], chains(j)); time.sleep(5); look('wall-made', 1)
def intest():
    press('Test', last=True); press('Pictures'); time.sleep(1.5); press('New test', last=True); time.sleep(2.5); look('test-hint', 1); fits('Add oil paint' in words(), words()); press('Add oil paint'); time.sleep(1); look('test-added', 1); fits('Remove oil paint' in words() and '0.60' in words(), words()); back()
def others():
    press('Create', last=True); press('Others'); time.sleep(2); look('others', 1); print(words()); fits('Add ink lines' not in words(), 'ON ALREADY'); press('Clear'); time.sleep(.5)
def keptags(): sh(f'am force-stop {PKG}'); start(); wallon(); press([x for x in words() if x == '2 LoRAs'][0]); time.sleep(1.5); [press('Remove ' + x) for x in ('ink lines', 'oil paint')]; back(); time.sleep(.7); fresh('ink-drawing of a cat'); leave(); look('kept-tags', 1); fits('Add ink lines' in words() and 'Add oil paint' in words(), words())
def onboard():
    press('Create', last=True); time.sleep(1); press('Anna', last=True); press('What', last=True); time.sleep(1); fits('Add neon night' not in words(), 'NOT YET'); press('Dances', last=True); look('board-hint', 1.5); w = words(); fits('Add neon night' in w and 'Add oil paint' not in w, w); press('Add neon night'); look('board-added', 1); fits('Remove neon night' in words() and 'Add neon night' not in words(), words())
def ownwords():
    press('Prompt'); time.sleep(1); press([w for w in words() if w.startswith('Edit it myself') or w.startswith('Edit')][0]); time.sleep(1.5); look('own', 1); b = [b for s, b in nodes() if 'People' in s or 'dances' in s.lower()][-1]; press(b); time.sleep(1); typed(' She has an umbrella. '); look('own-hint', 1); fits('Add slow walk' in words(), words()); press('Add slow walk'); time.sleep(1); hidekeys(); look('own-added', 1); fits('Remove slow walk' in words(), words())
def ideas():
    press('Previews', last=True); press('Clips', last=True) if 'Clips' in words() else None; time.sleep(1); press('Make some previews'); time.sleep(2); press('An idea'); time.sleep(.7); field('What happens in the clip?'); typed('a cat with an umbrella'); hidekeys(); look('idea-hint', 1); w = words(); fits('Add film grain' in w and 'Add slow walk' not in w, w); press('Add film grain'); time.sleep(1); fits('Add film grain' not in words(), words()); back()
def questing():
    press('Films', last=True); press('All films'); time.sleep(1); press('Adventure'); time.sleep(1.5); press("What's it about*") if has("What's it about") else press([w for w in words() if 'about' in w.lower()][0]); time.sleep(.5); typed('a cat goes dancing'); hidekeys(); look('adventure-hint', 1); fits('Add film grain' in words() and 'Add neon night' in words(), words()); press('Add film grain'); time.sleep(1); flick(); look('adventure-added', 1); fits(has('film grain'), words()); back(); back() if 'Films' not in words() else None
def telling():
    press('Films', last=True); press('All films'); time.sleep(1); press('Write a story'); time.sleep(2); press('Paste or type your story*'); typed('Anna and Tom chase a cat.'); hidekeys(); look('story-hint', 1); fits('Add film grain' in words(), words()); press('Add film grain'); time.sleep(1); fits('Add film grain' not in words(), words())
def dressed():
    press('Create', last=True); time.sleep(1); press('Anna', last=True); press('What', last=True); time.sleep(1); press('Dances', last=True); time.sleep(1); wallon(); fresh('a cat on canvas'); leave(); look('wall-dressed', 1)
def looks(name):
    press('Create', last=True); look(name + '-board', 1.5); press('Previews', last=True); press('Pictures', last=True); look(name + '-wall', 2); fits('Add oil paint' in words(), words())
def short2(): sh('wm size 1080x1920'); time.sleep(4); looks('short'); sh('wm size reset'); time.sleep(3)
def big2(): sh('settings put system font_scale 1.3'); time.sleep(4); looks('big'); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark2(): night(True); looks('dark'); night(False)
def deutsch2(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); press('Vorschau', last=True); press('Bilder', last=True); look('de-wall', 2); [w for w in words() if 'dazunehmen' in w] or fits(False, words()); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
def shelfpage():
    press('Library', last=True); time.sleep(2)
    for _ in range(14): flick()
    look('library', 1); w = words(); fits(all(t in w for t in ('MiniMax H3', 'SDXL', 'Pony', 'Wan', 'Not sure', 'mystery')) and 'Find by name, note or tag' in w and 'soft light' in w, w)
def sorted_(): press('mystery'); time.sleep(1.5); press('SDXL pictures'); time.sleep(.5); press('Close sheet') if False else back(); time.sleep(1); look('mystery-sdxl', 1); b = {s: b for s, b in nodes()}; fits(b['mystery'][1] > b['SDXL'][1] and b['mystery'][1] < b['Pony'][1], b['mystery'], b['SDXL'], b['Pony'])
def tagging():
    press('soft light'); time.sleep(1.5); look('library-sheet', 1); fits('Tags' in words() and has('canvas'), words()); press('Tags'); time.sleep(.7); typed('hazy'); hidekeys(); time.sleep(.5); b = [s for s, b in nodes() if 'canvas' in s][0]; print(b); press(b); time.sleep(.7); look('library-sheet-tags', 1); fits(has('hazy, canvas'), words()); back(); time.sleep(1.2); look('library-tagged', 1); fits(has('hazy, canvas'), words())
def sought(): press('Find by name*'); time.sleep(.7); typed('canvas'); look('library-found', 1); w = words(); fits('oil paint' in w and 'soft light' in w and 'ink lines' not in w and 'Wan' not in w, w); hidekeys()
def libdark(): night(True); press('Library', last=True); time.sleep(1); [flick() for _ in range(14)]; look('library-dark', 1); night(False)
def libbig(): sh('settings put system font_scale 1.3'); time.sleep(4); press('Library', last=True); [flick() for _ in range(16)]; look('library-big', 1); sh('settings put system font_scale 1.0'); time.sleep(3)
def libde(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); press('Bibliothek', last=True); [flick() for _ in range(14)]; look('library-de', 1); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)
P = os.environ.get('PART')
for f in dict(a=[tagit, offered, waved, inwall, intest, others, keptags], b=[shelfpage, sorted_, tagging, sought, libdark, libbig, libde], c=[dressed, short2, big2, dark2, deutsch2])[P]: step(f)
print(sh('logcat -d -b crash | tail -80'))
print('\n'.join(server('LORAS '))[-4000:]); print(open('/tmp/server.log').read()[-4000:])
SERVER.kill()
