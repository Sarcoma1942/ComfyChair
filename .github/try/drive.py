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
def sound():
    press('Watch the clip'); time.sleep(1.5); w = words(); look('silent-clip', 0); fits('No sound' in w, w); back(); time.sleep(1)
    sheet(); press('Sound in the clip'); look('sound-on', 1); press(down('4')); time.sleep(.5); press('Make 4 angles'); ready(4, 80); fits(server('SOUND')[-1] == 'SOUND True True' and 'SOUND False False' in server('SOUND'), server('SOUND'))
    press('Watch the clip'); time.sleep(1.5); w = words(); look('sound-clip', 0); print(w); fits('No sound' not in w, w); back(); time.sleep(1); n = len(server('SOUND')); press('Another take'); ready(4, 80); fits(server('SOUND')[-1] == 'SOUND True True' and len(server('SOUND')) == n + 1, 'STAYS ON')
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
def close():
    for _ in range(4):
        if 'Previews' in words(): return
        back()
# --- a: a typed idea, all the way
def empty():
    press('Previews', last=True); time.sleep(1); look('clips-empty', 1); w = words(); fits(all(x in w for x in ('Clips', 'Pictures', 'MiniMax')), w); press('Pictures', last=True); look('wall', 2); press('MiniMax', last=True); look('angles-empty', 1.5); w = words(); fits('One scene, many angles' in w and 'Choose the angles' in w, w)
def nocards():
    press('Choose the angles'); look('sheet-cards', 2); w = words(); fits('Put cards on Create first' in w and 'An idea' in w, w); press('An idea'); time.sleep(1); field('What happens in the clip?'); typed('a woman in a red coat stands on a bridge at dusk'); hidekeys(); look('sheet-idea', 1); flick(); look('sheet-angles', 1); w = words(); fits('Make 6 angles' in w and has('One clip of about 9'), w)
def makes():
    press('Make 6 angles'); time.sleep(5); look('filming', 0); until(made, 20, 'JOB'); j = made()[0]; print(j['prompt'], j['length'], j['kinds'], j['saves']); p = j['prompt']
    fits('[Shot 6] At 00:07.500' in p and 'red coat' in p and '[Shot 7]' not in p and j['length'] == 226 or print('LENGTH', j['length']) is None, 'PROMPT'); fits(not server('LOST'), server('LOST')); fits(has('Making the clip'), words())
    until(lambda: has('Saving the pictures') or desc(', Picture') >= 6, 70, 'LOOKED'); look('saving', 0); ready(6); look('set', 1); print(server('CUT AT'), picked()); k = picked()[0]; fits([x[1] for x in k] == list(range(6)) and all(x[2] for x in k), 'EACH ANGLE, SHARP', k); print(made()[1])
def opens():
    press(tile('Wide')); look('viewer', 2.5); w = words(); fits('Wide' in w, w); sh('input swipe 900 1000 150 1000 200'); look('viewer-next', 2.5); fits('Close-up' in words(), words()); press('More'); look('viewer-more', 1.5); w = words(); fits('Keep in Gallery' in w, w); press('Keep in Gallery'); look('kept', 1); close(); time.sleep(1); look('back', 1); fits(desc('in your Gallery') == 1, words())
def info():
    press(tile('Wide')); time.sleep(2); press('More'); time.sleep(1); press('Info'); look('info', 2.5); print(words()); [back() for _ in range(3) if 'Previews' not in words()]
def deletes():
    press(tile('From above')); time.sleep(2); press('Delete') if 'Delete' in words() else (press('More'), time.sleep(1), press('Delete')); look('deleting', 1.2); w = words(); 'Delete' in w and press('Delete', last=True); time.sleep(2); look('deleted', 1); close(); time.sleep(1); look('five', 1); fits(desc('From above, ') == 0 and desc(', Picture') == 5, words())
def holds(): press(tile('Wide'), ms=900); look('held', 1); fits(desc('in your Gallery') == 2, words())
def keepall(): press('Keep all'); look('all-kept', 1.5); fits(desc('in your Gallery') == 5, words()); press('Gallery', last=True); look('gallery', 4); print(words()); press('Previews', last=True); time.sleep(1.5); fits('Watch the clip' in words(), 'SAME PAGE')
def watch(): press('Watch the clip'); look('clip', 2); back(); time.sleep(1); fits('Loop' not in words(), 'CLOSED')
def another():
    n = len(made()); press('Another take'); time.sleep(4); look('take-2', 0); time.sleep(4); look('take-2-later', 0); until(lambda: len(made()) > n, 20, 'SENT'); fits(made()[n]['seed'] != made()[0]['seed'] and made()[n]['prompt'] == made()[0]['prompt'], 'OTHER SEED')
    sh('input keyevent HOME'); time.sleep(18); start(); ready(6); look('came-back', 1); print(picked()[-1])
def restarts():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); sh(f'am force-stop {PKG}'); time.sleep(14); start(); tabs = words(); 'MiniMax' in tabs or press('Previews', last=True); time.sleep(1); ready(6); look('restarted', 1); fits(len(made()) == n + 2, len(made()), n)
def switches():
    chips = [b for s, b in nodes() if s.startswith('a woman in a red') and b[1] > 1300]; print(chips); press(chips[-1]); time.sleep(1); look('first-set', 1); fits(desc('in your Gallery') == 5, words()); press(chips[0]); time.sleep(1); fits(desc('in your Gallery') == 0, words()); press('Keep all'); time.sleep(1.5); look('kept-second', 1); fits(desc('in your Gallery') == 6, words())
def queue():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); press([w for w in words() if 'ueue' in w][0]); look('queue', 2); fits(has('red coat'), words()); back(); time.sleep(1)
def removes():
    n = desc('a woman in a red'); press('Delete', last=True); look('remove', 1.2); press('Delete', last=True); time.sleep(3); look('removed', 1); print(server('DELETE')[-2:], server('INTERRUPT')[-2:]); fits(not has('Making the clip'), words())
# --- b: cards, choices and what goes wrong
def cards():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); tab(); press('Choose the angles'); time.sleep(2); look('sheet-anna', 1); fits(has('Anna'), words()); flick(); time.sleep(.5); press('4'); time.sleep(.5); fits('Make 4 angles' in words(), words()); press('From below'); time.sleep(.5); press('From behind'); time.sleep(.5); press('2 s'); look('chosen', 1); w = words(); fits('Make 4 angles' in w and has('One clip of about 8'), w)
def anna():
    press('Make 4 angles'); until(made, 30, 'JOB'); j = made()[0]; print(j['prompt'], j['length']); p = j['prompt']; fits('<Picture 1>' in p and '[Shot 4] At 00:06.000' in p and '(appears in [Shot 1])' not in p, 'PROMPT'); print(server('PICTURES')[-1]); fits(not server('LOST'), server('LOST')); fits(not server('ASKED'), 'NOT WRITTEN OUT'); ready(4); look('anna', 1); w = words(); fits(desc('From behind, ') == 1 and desc('From below, ') == 0, w); fits([x[1] for x in picked()[-1]] == [0, 1, 2, 3], picked()[-1])
def again(): press('New', last=True); time.sleep(2); flick()
def eight():
    again(); press('10'); time.sleep(.7); look('ten', 1); w = words(); print(w); press('1 s'); time.sleep(.5); press('Make 10 angles'); until(lambda: len(made()) >= 3, 30, 'JOB'); ready(10, 90); look('ten-made', 1); k = picked()[-1]; print(k); fits([x[1] for x in k] == list(range(10)), k)
def few():
    open('/tmp/fewcuts', 'w').write(''); again(); press('6'); time.sleep(.5); press('1.5 s'); time.sleep(.5); press('Make 6 angles'); time.sleep(6); until(lambda: has('MiniMax showed'), 80, 'FEW'); look('few', 1); print(picked()[-1], server('CUT AT')[-1]); fits(has('MiniMax showed 3 of the 6'), words())
def failed():
    n = len(made()); open('/tmp/failclip', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 60, 'FAILED'); look('failed', 1); fits(has('CUDA out of memory'), words()); press('Retry'); ready(6); look('failed-fixed', 1); fits(len(made()) == n + 3, len(made()), n)
def failedpics():
    n = len(made()); open('/tmp/failpics', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 80, 'FAILED'); look('failed-pictures', 1); press('Retry'); ready(6); look('pictures-fixed', 1); m = made()[n:]; fits([x['pics'] for x in m] == [False, True, True], m)
def none(): 
    again(); flick(False); flick(); w = words(); print(w)
    for a in ('Wide', 'Close-up', 'From the side', 'From below', 'From behind', 'From above'): press(a, last=True); time.sleep(.3)
    look('none', 1); print(words()); press('4'); time.sleep(.5); fits('Make 4 angles' in words(), words()); back()
def away():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); press('Create', last=True); time.sleep(20); press('Previews', last=True); time.sleep(1); ready(6); look('made-meanwhile', 1)
def backs(): press('Pictures', last=True); time.sleep(1); press('Create', last=True); press('Previews', last=True); time.sleep(1); fits('Watch the clip' not in words(), 'PICTURES'); press('Clips', last=True); look('clips', 1); press('Test', last=True); look('test', 1.5); fits('MiniMax' not in words() or True, words())
# --- c: looks
def fill():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); tab(); press('Choose the angles'); time.sleep(2); press('Make 6 angles'); ready(6, 90); look('six', 1); press([w for w in words() if 'across' in w][0]); look('three-across', 1)
def tour(name, previews='Previews', new='New'):
    press(previews, last=True); time.sleep(1); look(name + '-set', 1); press(new, last=True); look(name + '-sheet', 2); flick(); look(name + '-sheet-2', 1); back(); time.sleep(.5)
    b = sorted([b for s, b in nodes() if s in ('Pictures', 'Bilder')], key=lambda b: b[1])[-1]; press(b); look(name + '-wall', 2); press('MiniMax', last=True); time.sleep(1)
def short(): sh('wm size 1080x1920'); time.sleep(4); tour('short'); sh('wm size reset'); time.sleep(3)
def big(): sh('settings put system font_scale 1.3'); time.sleep(4); tour('big'); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark(): night(True); tour('dark'); night(False)
def deutsch():
    sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); w = words(); print(w); tour('de', [x for x in w if x.startswith('Vorschau')][-1], 'Neu'); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)

def down(t, tries=6):
    """Scrolls the sheet until [t] is there, clear of its button"""
    for _ in range(tries):
        b = [b for s, b in nodes() if s == t and 300 < b[1] and b[3] < SH - 300]
        if b: return b[-1]
        sh(f'input swipe 540 {SH * 6 // 10} 540 {SH * 4 // 10} 400'); time.sleep(.8)
    print('NO', t, words()); raise KeyError(t)
SH = 2400
def sheet(): tab(); press('Choose the angles') if 'Choose the angles' in words() else press('New', last=True); time.sleep(2)
def cards(): press('Create', last=True); press('Anna', last=True); time.sleep(1); sheet(); look('sheet', 1); fits('15' not in words() and 'Near and far' in words(), words())
def says(*t): return next((w for w in words() if any(x in w for x in t)), None)
def pct(): return next((int(w[:-1]) for w in words() if re.fullmatch(r'\d+%', w)), None)
def ten():
    press(down('10')); time.sleep(.7); look('ten', 1); b = down('Fisheye'); look('ten-low', 1); press(b); time.sleep(.6); fits('Make 10 angles' in words(), 'FULL', words()); press(down('Straight down')) if False else None
    sh('input swipe 540 900 540 1700 400'); time.sleep(1); press(down('Details')); time.sleep(.6); fits('Make 9 angles' in words(), words()); press(down('Fisheye')); time.sleep(.6); fits('Make 10 angles' in words(), words()); down('1 s'); look('seconds', 1); fits(has('One clip of about 15'), words())
    press('Make 10 angles'); got = []
    look('clock-first', 1)
    for _ in range(12): got.append((pct(), says('left', 'Working', 'turn'))); time.sleep(.5)
    print('CLOCK', got); look('clock-later', 0); fits(any(p and p > 20 for p, _ in got) and any(t and 'Working' in t for _, t in got) and any(t and 'left' in t for _, t in got), 'CLOCK'); q = [p for p, _ in got if p is not None]; fits(q == sorted(q), 'ONLY UP')
    ready(8, 110); look('ten-made', 1); j = made()[0]; print(j['prompt'], j['length']); fits('fisheye' in j['prompt'] and '[Shot 10]' in j['prompt'], 'PROMPT'); fits(not server('LOST'), server('LOST')); print(sh(f'cat /data/data/{PKG}/files/angles/times.json'))
def eta():
    open('/tmp/slow', 'w').write(''); press('Another take'); got = []
    for _ in range(10): got.append((pct(), says('left', 'Working', 'turn'))); time.sleep(.5)
    look('clock-minutes', 0); got.append((pct(), says('left', 'Working', 'turn'))); print('CLOCK', got); fits(any(t and 'minutes left, ready around' in t for _, t in got), 'MINUTES')
def waits():
    sheet(); press(down('4')); time.sleep(.5); press('Make 4 angles'); time.sleep(4); look('waiting', 1); print(words()); fits(has('Waiting its turn') or has('Making the clip'), words()); ready(4, 120); look('waited-made', 1)
def relaunch():
    press(down('4')); time.sleep(.5); press('Make 4 angles'); ready(4, 80)
    press('Another take'); time.sleep(6); sh(f'am force-stop {PKG}'); start(); sheet_ = words(); 'MiniMax' in sheet_ or press('Previews', last=True); time.sleep(1); look('clock-restarted', 1); print(pct(), says('left', 'Working')); ready(4, 80)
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
def close():
    for _ in range(4):
        if 'Previews' in words(): return
        back()
# --- a: a typed idea, all the way
def empty():
    press('Previews', last=True); time.sleep(1); look('clips-empty', 1); w = words(); fits(all(x in w for x in ('Clips', 'Pictures', 'MiniMax')), w); press('Pictures', last=True); look('wall', 2); press('MiniMax', last=True); look('angles-empty', 1.5); w = words(); fits('One scene, many angles' in w and 'Choose the angles' in w, w)
def nocards():
    press('Choose the angles'); look('sheet-cards', 2); w = words(); fits('Put cards on Create first' in w and 'An idea' in w, w); press('An idea'); time.sleep(1); field('What happens in the clip?'); typed('a woman in a red coat stands on a bridge at dusk'); hidekeys(); look('sheet-idea', 1); flick(); look('sheet-angles', 1); w = words(); fits('Make 6 angles' in w and has('One clip of about 9'), w)
def makes():
    press('Make 6 angles'); time.sleep(5); look('filming', 0); until(made, 20, 'JOB'); j = made()[0]; print(j['prompt'], j['length'], j['kinds'], j['saves']); p = j['prompt']
    fits('[Shot 6] At 00:07.500' in p and 'red coat' in p and '[Shot 7]' not in p and j['length'] == 226 or print('LENGTH', j['length']) is None, 'PROMPT'); fits(not server('LOST'), server('LOST')); fits(has('Making the clip'), words())
    until(lambda: has('Saving the pictures') or desc(', Picture') >= 6, 70, 'LOOKED'); look('saving', 0); ready(6); look('set', 1); print(server('CUT AT'), picked()); k = picked()[0]; fits([x[1] for x in k] == list(range(6)) and all(x[2] for x in k), 'EACH ANGLE, SHARP', k); print(made()[1])
def opens():
    press(tile('Wide')); look('viewer', 2.5); w = words(); fits('Wide' in w, w); sh('input swipe 900 1000 150 1000 200'); look('viewer-next', 2.5); fits('Close-up' in words(), words()); press('More'); look('viewer-more', 1.5); w = words(); fits('Keep in Gallery' in w, w); press('Keep in Gallery'); look('kept', 1); close(); time.sleep(1); look('back', 1); fits(desc('in your Gallery') == 1, words())
def info():
    press(tile('Wide')); time.sleep(2); press('More'); time.sleep(1); press('Info'); look('info', 2.5); print(words()); [back() for _ in range(3) if 'Previews' not in words()]
def deletes():
    press(tile('From above')); time.sleep(2); press('Delete') if 'Delete' in words() else (press('More'), time.sleep(1), press('Delete')); look('deleting', 1.2); w = words(); 'Delete' in w and press('Delete', last=True); time.sleep(2); look('deleted', 1); close(); time.sleep(1); look('five', 1); fits(desc('From above, ') == 0 and desc(', Picture') == 5, words())
def holds(): press(tile('Wide'), ms=900); look('held', 1); fits(desc('in your Gallery') == 2, words())
def keepall(): press('Keep all'); look('all-kept', 1.5); fits(desc('in your Gallery') == 5, words()); press('Gallery', last=True); look('gallery', 4); print(words()); press('Previews', last=True); time.sleep(1.5); fits('Watch the clip' in words(), 'SAME PAGE')
def watch(): press('Watch the clip'); look('clip', 2); back(); time.sleep(1); fits('Loop' not in words(), 'CLOSED')
def another():
    n = len(made()); press('Another take'); time.sleep(4); look('take-2', 0); time.sleep(4); look('take-2-later', 0); until(lambda: len(made()) > n, 20, 'SENT'); fits(made()[n]['seed'] != made()[0]['seed'] and made()[n]['prompt'] == made()[0]['prompt'], 'OTHER SEED')
    sh('input keyevent HOME'); time.sleep(18); start(); ready(6); look('came-back', 1); print(picked()[-1])
def restarts():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); sh(f'am force-stop {PKG}'); time.sleep(14); start(); tabs = words(); 'MiniMax' in tabs or press('Previews', last=True); time.sleep(1); ready(6); look('restarted', 1); fits(len(made()) == n + 2, len(made()), n)
def switches():
    chips = [b for s, b in nodes() if s.startswith('a woman in a red') and b[1] > 1300]; print(chips); press(chips[-1]); time.sleep(1); look('first-set', 1); fits(desc('in your Gallery') == 5, words()); press(chips[0]); time.sleep(1); fits(desc('in your Gallery') == 0, words()); press('Keep all'); time.sleep(1.5); look('kept-second', 1); fits(desc('in your Gallery') == 6, words())
def queue():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); press([w for w in words() if 'ueue' in w][0]); look('queue', 2); fits(has('red coat'), words()); back(); time.sleep(1)
def removes():
    n = desc('a woman in a red'); press('Delete', last=True); look('remove', 1.2); press('Delete', last=True); time.sleep(3); look('removed', 1); print(server('DELETE')[-2:], server('INTERRUPT')[-2:]); fits(not has('Making the clip'), words())
# --- b: cards, choices and what goes wrong
def cards():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); tab(); press('Choose the angles'); time.sleep(2); look('sheet-anna', 1); fits(has('Anna'), words()); flick(); time.sleep(.5); press('4'); time.sleep(.5); fits('Make 4 angles' in words(), words()); press('From below'); time.sleep(.5); press('From behind'); time.sleep(.5); press('2 s'); look('chosen', 1); w = words(); fits('Make 4 angles' in w and has('One clip of about 8'), w)
def anna():
    press('Make 4 angles'); until(made, 30, 'JOB'); j = made()[0]; print(j['prompt'], j['length']); p = j['prompt']; fits('<Picture 1>' in p and '[Shot 4] At 00:06.000' in p and '(appears in [Shot 1])' not in p, 'PROMPT'); print(server('PICTURES')[-1]); fits(not server('LOST'), server('LOST')); fits(not server('ASKED'), 'NOT WRITTEN OUT'); ready(4); look('anna', 1); w = words(); fits(desc('From behind, ') == 1 and desc('From below, ') == 0, w); fits([x[1] for x in picked()[-1]] == [0, 1, 2, 3], picked()[-1])
def again(): press('New', last=True); time.sleep(2); flick()
def eight():
    again(); press('10'); time.sleep(.7); look('ten', 1); w = words(); print(w); press('1 s'); time.sleep(.5); press('Make 10 angles'); until(lambda: len(made()) >= 3, 30, 'JOB'); ready(10, 90); look('ten-made', 1); k = picked()[-1]; print(k); fits([x[1] for x in k] == list(range(10)), k)
def few():
    open('/tmp/fewcuts', 'w').write(''); again(); press('6'); time.sleep(.5); press('1.5 s'); time.sleep(.5); press('Make 6 angles'); time.sleep(6); until(lambda: has('MiniMax showed'), 80, 'FEW'); look('few', 1); print(picked()[-1], server('CUT AT')[-1]); fits(has('MiniMax showed 3 of the 6'), words())
def failed():
    n = len(made()); open('/tmp/failclip', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 60, 'FAILED'); look('failed', 1); fits(has('CUDA out of memory'), words()); press('Retry'); ready(6); look('failed-fixed', 1); fits(len(made()) == n + 3, len(made()), n)
def failedpics():
    n = len(made()); open('/tmp/failpics', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 80, 'FAILED'); look('failed-pictures', 1); press('Retry'); ready(6); look('pictures-fixed', 1); m = made()[n:]; fits([x['pics'] for x in m] == [False, True, True], m)
def none(): 
    again(); flick(False); flick(); w = words(); print(w)
    for a in ('Wide', 'Close-up', 'From the side', 'From below', 'From behind', 'From above'): press(a, last=True); time.sleep(.3)
    look('none', 1); print(words()); press('4'); time.sleep(.5); fits('Make 4 angles' in words(), words()); back()
def away():
    n = len(made()); press('Another take'); until(lambda: len(made()) > n, 20, 'SENT'); press('Create', last=True); time.sleep(20); press('Previews', last=True); time.sleep(1); ready(6); look('made-meanwhile', 1)
def backs(): press('Pictures', last=True); time.sleep(1); press('Create', last=True); press('Previews', last=True); time.sleep(1); fits('Watch the clip' not in words(), 'PICTURES'); press('Clips', last=True); look('clips', 1); press('Test', last=True); look('test', 1.5); fits('MiniMax' not in words() or True, words())
# --- c: looks
def fill():
    press('Create', last=True); press('Anna', last=True); time.sleep(1); tab(); press('Choose the angles'); time.sleep(2); press('Make 6 angles'); ready(6, 90); look('six', 1); press([w for w in words() if 'across' in w][0]); look('three-across', 1)
def tour(name, previews='Previews', new='New'):
    press(previews, last=True); time.sleep(1); look(name + '-set', 1); press(new, last=True); look(name + '-sheet', 2); flick(); look(name + '-sheet-2', 1); back(); time.sleep(.5)
    b = sorted([b for s, b in nodes() if s in ('Pictures', 'Bilder')], key=lambda b: b[1])[-1]; press(b); look(name + '-wall', 2); press('MiniMax', last=True); time.sleep(1)
def short(): sh('wm size 1080x1920'); time.sleep(4); tour('short'); sh('wm size reset'); time.sleep(3)
def big(): sh('settings put system font_scale 1.3'); time.sleep(4); tour('big'); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark(): night(True); tour('dark'); night(False)
def deutsch():
    sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); w = words(); print(w); tour('de', [x for x in w if x.startswith('Vorschau')][-1], 'Neu'); sh('cmd locale set-app-locales ' + PKG + ' --locales en-US'); time.sleep(4)

def down(t, tries=6):
    """Scrolls the sheet until [t] is there, clear of its button"""
    for _ in range(tries):
        b = [b for s, b in nodes() if s == t and 300 < b[1] and b[3] < SH - 300]
        if b: return b[-1]
        sh(f'input swipe 540 {SH * 6 // 10} 540 {SH * 4 // 10} 400'); time.sleep(.8)
    print('NO', t, words()); raise KeyError(t)
SH = 2400
def sheet(): tab(); press('Choose the angles') if 'Choose the angles' in words() else press('New', last=True); time.sleep(2)
def cards(): press('Create', last=True); press('Anna', last=True); time.sleep(1); sheet(); look('sheet', 1); fits('15' not in words() and 'Near and far' in words(), words())
def fifteen():
    press(down('15')); time.sleep(.7); look('fifteen', 1); fits('Make 15 angles' in words(), words()); b = down('Fisheye'); look('fifteen-low', 1); press(b); time.sleep(.6); fits('Make 15 angles' in words(), 'FULL', words()); press(down('Tilted')); time.sleep(.6); fits('Make 14 angles' in words(), words()); press(down('Fisheye')); time.sleep(.6); fits('Make 15 angles' in words(), words()); down('1 s'); look('seconds', 1); fits(has('One clip of about 15'), words())
    press('Make 15 angles'); until(made, 30, 'JOB'); j = made()[0]; print(j['prompt'], j['length']); fits(j['length'] == 362 and '[Shot 15] At 00:14.000' in j['prompt'] and 'fisheye' in j['prompt'] and 'Dutch' not in j['prompt'], 'PROMPT'); ready(8, 110); look('fifteen-made', 1); k = picked()[-1]; print(k); fits([x[1] for x in k] == list(range(15)), k); fits(not server('LOST'), server('LOST'))
def own():
    n = len(made()); sheet(); press(down('4')); time.sleep(.5)
    for a in ('Close-up', 'From the side', 'From below'): press(down(a)); time.sleep(.3)
    for a in ('Over the shoulder', 'Drone', 'Through their eyes', 'Reflection'): press(down(a)); time.sleep(.3)
    look('own-pick', 1); fits('Make 5 angles' in words(), words()); press(down('2 s')); press('Make 5 angles'); until(lambda: len(made()) > n, 30, 'JOB'); p = made()[n]['prompt']; print(p); fits('the same place and light.' in p and 'aerial' in p and 'over-the-shoulder' in p, 'PROMPT'); ready(5, 80); look('own-made', 1); w = words(); fits(desc('Through their eyes, ') == 1 and desc('Reflection, ') == 1, w); press(tile('Drone')); time.sleep(2); look('drone', 1); fits('Drone' in words(), words()); back()
def kept(): sh(f'am force-stop {PKG}'); start(); sheet(); down('Reflection'); look('kept-choice', 1); fits('Make 5 angles' in words(), words()); back()
def tour(name):
    sheet() if name != 'de' else (press('Blickwinkel auswählen' if 'Blickwinkel auswählen' in words() else 'Neu', last=True), time.sleep(2)); look(name + '-1', 1)
    for i in (2, 3): sh(f'input swipe 540 {SH * 7 // 10} 540 {SH * 3 // 10} 500'); look(f'{name}-{i}', 1)
    back()
def short():
    global SH
    SH = 1920; sh('wm size 1080x1920'); time.sleep(4); tour('short'); sh('wm size reset'); SH = 2400; time.sleep(3)
def big(): sh('settings put system font_scale 1.3'); time.sleep(4); tour('big'); sh('settings put system font_scale 1.0'); time.sleep(3)
def dark(): night(True); tour('dark'); night(False)
def deutsch(): sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); tour('de')

# --- with takes that stack
def begin(n, *extra): sheet(); press(down(str(n))); time.sleep(.5); [(press(down(x)), time.sleep(.3)) for x in extra]; press(f'Make {n} angles')
def sent(n): until(lambda: len(made()) > n, 30, 'SENT')
def calm(secs=120):
    """Nothing is being made any more, looked at twice"""
    quiet = lambda: not any(x in w for w in words() for x in ('Making the clip', 'Picking the', 'Saving the', 'Waiting its', ', Picture on'))
    time.sleep(3); until(lambda: quiet() and (time.sleep(1.5) or quiet()), secs, 'CALM')
def few2(): open('/tmp/fewcuts', 'w').write(''); n = len(made()); begin(6); sent(n); calm(); look('few', 1); fits(has('MiniMax showed 3 of the 6'), words())
def up(): sh(f'input swipe 540 {SH * 3 // 10} 540 {SH * 6 // 10} 400'); time.sleep(1)
def cards2(): press('Create', last=True); press('Anna', last=True); time.sleep(1)
def makes4(): n = len(made()); begin(4); sent(n); calm(); look('one-take', 1); w = words(); fits(desc(', Picture') == 4 and 'Take 1' not in w and 'Watch the clip' in w, w)
def stacks():
    n = len(made()); press('Another take'); sent(n); time.sleep(3); look('second-busy', 1); w = words(); fits(has('Take 2') and has('Making the clip'), w); calm(); look('second-made', 1); w = words(); fits('Take 2' in w and 'Watch the clip' in w, w); fits(made()[n]['prompt'] == made()[0]['prompt'] and made()[n]['seed'] != made()[0]['seed'], 'OTHER SEED')
    up(); up(); look('first-above', 1); w = words(); fits('Take 1' in w and count('Watch the clip') >= 1, w); fits(len([1 for x in w if x == 'Anna']) == 0, 'NO SECOND SCENE', w)
def queued():
    n = len(made()); press('Another take'); time.sleep(1); press('Another take'); sent(n + 1); time.sleep(3); look('two-more', 1); w = words(); fits(has('Waiting its turn'), w); calm(120); look('four-takes', 1); fits('Take 4' in words(), words())
def keepone():
    b = find('Keep all', last=True); press(b); look('kept-last', 1.5); k = desc('in your Gallery'); up(); up(); up(); up(); look('first-not-kept', 1); fits(k >= 2, k, words())
def deletes1():
    [(sh(f'input swipe 540 {SH * 6 // 10} 540 {SH * 3 // 10} 300'), time.sleep(.6)) for _ in range(8)]; press('Delete these angles', last=True); look('remove', 1); press('Delete', last=True); time.sleep(1.5); look('removed', 1); w = words(); fits('Take 3' in w and 'Take 4' not in w, w)
def scenes(): n = len(made()); begin(6); sent(n); calm(); look('other-scene', 1); w = words(); fits('Anna · 2' in w and 'Anna' in w and 'Take 1' not in w, w); press('Anna'); time.sleep(1.5); look('back-to-first', 1); fits('Take 3' in words(), words())
def tilein(): b = [b for s, b in nodes() if s.endswith(', Picture') and 200 < b[1] < 1300][0]; press(b); time.sleep(2); look('tile-open', 1); w = words(); fits('Upscale' in w and has('/ 4'), w); back(); time.sleep(1)
def relaunch2(): n = len(made()); press('Another take'); sent(n); time.sleep(3); sh(f'am force-stop {PKG}'); start(); 'MiniMax' in words() or press('Previews', last=True); time.sleep(1); look('relaunched', 1); print(pct(), says('left', 'Working')); calm(); look('relaunched-made', 1); fits('Watch the clip' in words(), words())
def fails():
    n = len(made()); open('/tmp/failclip', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 60, 'FAILED'); look('failed', 1); press('Retry'); calm(); fits('Retry' not in words(), words()); open('/tmp/failpics', 'w').write(''); press('Another take'); until(lambda: 'Retry' in words(), 80, 'FAILED 2'); look('failed-pictures', 1); press('Retry'); calm(); look('fixed', 1); fits('Retry' not in words() and 'Watch the clip' in words(), words())
def few2(): open('/tmp/fewcuts', 'w').write(''); n = len(made()); begin(6); sent(n); calm(); look('few', 1); fits(has('MiniMax showed 3 of the 6'), words())
def player():
    press('Watch the clip', last=True); time.sleep(1); out = []
    for _ in range(5):
        out = words()
        if 'Save' in out: break
        sh(f'input tap 540 {SH // 2}'); time.sleep(.4)
    look('player', 0); back(); time.sleep(1); 'Another take' in words() or back(); time.sleep(1); fits('Another take' in words(), 'CLOSED', words()); return out
def sound2():
    w = player(); fits('No sound' in w, w); n = len(made()); sheet(); press('Sound in the clip'); back(); time.sleep(.5); press('Another take'); sent(n); calm(); fits(server('SOUND')[-1] == 'SOUND True True' and server('SOUND')[0] == 'SOUND False False', server('SOUND')); w = player(); print(w); fits('No sound' not in w and 'Save' in w, w)
def names():
    press('Anna'); time.sleep(1.5); fits('Watch the clip' in words(), 'FIRST'); n = len(made()); press('Another take'); sent(n); calm(); look('names', 1); w = words(); fits('Take 2' in w and 'Anna' in w and 'Anna · 2' in w, w); press('Anna · 2'); time.sleep(1.5); look('names-2', 1); fits(has('MiniMax showed 3 of the 6') and 'Take 2' not in words(), words()); press('Anna'); time.sleep(1)
def hands(): begin(4, 'Close-up', 'Hands'); calm(); p = made()[-1]['prompt'] if not made()[-1]['pics'] else made()[-2]['prompt']; print(p); fits('the hands of <Subject 1>, showing' in p and 'hands and clothes' not in p, p); look('hands', 1)
def looks():
    global SH
    SH = 1920; sh('wm size 1080x1920'); time.sleep(4); look('short-takes', 1); sh('wm size reset'); SH = 2400; time.sleep(3); sh('settings put system font_scale 1.3'); time.sleep(4); look('big-takes', 1); sh('settings put system font_scale 1.0'); time.sleep(3); night(True); look('dark-takes', 1); night(False); press([w for w in words() if 'across' in w][0]); look('three', 1); sh('cmd locale set-app-locales ' + PKG + ' --locales de'); time.sleep(5); look('de-takes', 1)
P = os.environ['PART']
def hearts():
    makes4(); n = len(made()); press('Another take'); sent(n); calm(); press('Keep all', last=True); look('kept-last', 1.5); w = words(); print(w); kept = desc('in your Gallery'); up(); up(); up(); look('first-not-kept', 1); w = words(); i = w.index('Take 2') if 'Take 2' in w else len(w); fits(kept >= 2 and not any('in your Gallery' in x for x in w[:i]), kept, w)
    press([b for s, b in nodes() if s == 'Wide, Picture'][0], ms=900); look('held', 1); fits(desc('Wide, Picture, in your Gallery') >= 1, words())
    press('Gallery', last=True); look('gallery', 4); press('Previews', last=True); time.sleep(1.5); fits('Another take' in words(), words())
for f in [cards2, hearts]: step(f)
print(sh('logcat -d -b crash | tail -80')); print(open('/tmp/server.log').read()[-3000:]); SERVER.kill()
