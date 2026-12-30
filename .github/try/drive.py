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
# --- a: Create and Previews
def create():
    tap('Create'); look('create-empty'); press('Anna', last=True); press('Ben', last=True); look('create-two')
def cards():
    for t in ('Clothing', 'What', 'Where', 'How'):
        hits = [s for s in words()]; print(t, t in hits)
        if t in hits: press(t, last=True); look('tray-' + t)
def surprise(): press('Surprise me'); look('surprise', 2); back()
def options(): press('All options'); look('options', 2); back()
def saved(): press('Saved'); look('saved', 1.5); back()
def generate():
    press('Generate'); look('generating', 2); time.sleep(14); press('Result') if count('Result') else press('Result*'); look('result', 2); press('What next?'); look('result-menu', 1.5); flick(); look('result-menu-2'); back()
def others():
    for t in ('Picture', 'Edit', 'Others', 'Video'): press(t); look('create-' + t.lower(), 2)
def queue(): press('No jobs in the queue'); look('queue', 2); back()
def previews():
    press('Previews', last=True); look('previews-empty', 2); press('Make some previews') ; look('previews-sheet', 2); press('Make * tiny' if False else next(w for w in words() if re.match(r'Make \d+ tiny', w))); wait('Tap one', 30); look('previews-making', 2); time.sleep(20); look('previews')
def dragging():
    press('Create'); press('Cards') if count('Cards') else None; press('Who', last=True); find('Clara'); holding('Clara', to=(300, 500), last=True, name='dragging'); look('dropped'); holding('Clara', name='held-on-board') if count('Clara') else None; look('after-hold'); back() if 'Create' not in words() else None
def darka(): night(True); start(); press('Create'); press('Cards') if count('Cards') else None; look('dark-create'); press('Previews', last=True); look('dark-previews', 3); night(False); start()
def small(): sh('wm size 1080x1920'); time.sleep(3); press('Create'); press('Cards') if count('Cards') else None; look('short-phone', 2); sh('wm size reset; settings put system font_scale 1.3'); time.sleep(4); look('big-letters', 2); sh('settings put system font_scale 1.0'); time.sleep(3)
# --- b: Gallery, viewer, Library, Settings
def gallery(): press('Gallery'); look('gallery', 6); flick(); look('gallery-scrolled'); flick(False)
def finding(): press('Find by cards'); look('find', 2); back()
def sorting(): press('Newest first'); look('sort'); back()
def selecting(): press('Select'); time.sleep(.5); sh('input tap 200 700'); sh('input tap 540 700'); look('selecting'); press('Cancel')
def video():
    sh('input swipe 200 600 202 602 60'); look('viewer', 4); sh('input swipe 540 900 542 902 900'); look('viewer-held', 1.5); flick(); look('viewer-held-2'); back(); look('viewer-again')
def upscale(): press('Upscale') if count('Upscale') else (sh('input swipe 540 900 542 902 60'), time.sleep(1), press('Upscale')); look('viewer-upscale', 2); back()
def picture():
    sh('input swipe 900 1000 150 1000 200'); look('viewer-next', 3); sh('input swipe 540 900 542 902 60'); look('viewer-next-tapped', 1.5); press('More'); look('viewer-next-menu', 1.5); back(); back(); look('back-in-gallery')
def library(): press('Library'); look('library', 2); press('Watch a video'); look('watch', 2); press('Cards'); time.sleep(1)
def settings(): press('Settings') if count('Settings') else tap('Settings'); look('settings', 2); press('Look'); look('look', 1.5)
def darkb(): press('Dark'); look('look-dark', 2); press('Gallery'); look('dark-gallery', 4); sh('input swipe 200 600 202 602 60'); look('dark-viewer', 4); back(); press('Library'); look('dark-library', 2)
def top(): press('Settings'); press('Look') if not count('Dark') else None; press('Tabs along the top'); look('tabs-top', 2); press('Create'); look('tabs-top-create', 2); press('Gallery'); look('tabs-top-gallery', 3); press('Settings'); press('Look') if not count('Dark') else None; press('Tabs along the top'); press('Same as my phone')
# --- c: Films
def films(): press('Films', last=True); look('films-empty', 2); press('Storyboard'); look('storyboard', 2); press('All films'); time.sleep(1); press('Tonight*'); look('tonight', 2); back()
def adventure(): press('Adventure'); look('adventure', 2); back(); press('All films'); time.sleep(1)
def story():
    press('Write a story'); look('story', 2); press('Paste or type your story*'); sh('input text "Anna%sand%sTom%sfly%sa%skite.%sRex%sbarks%sat%sthe%skite."'); look('typing'); back(); time.sleep(1); press('Read my story'); wait('Drag your people', 60); look('people', 1.5)
def scenes(): press('Choose how long*'); look('length', 1.5); press('Lay out the scenes'); wait('Make the film', 90); look('scenes', 2)
def film(): press('Make the film*'); look('filming', 6); press('All films'); look('films-going', 2); press('Story'); wait('Watch the film', 200); look('filmed'); press('All films'); look('films', 3)
def darkc(): night(True); start(); press('Films', last=True); look('dark-films', 2); press('Story'); look('dark-story', 2); night(False)
# --- d: what the viewer's buttons lead to
def openat(x, y): press('Gallery'); time.sleep(3); sh(f'input swipe {x} {y} {x + 2} {y + 2} 60'); time.sleep(3)
def animates(): openat(540, 750); press('Animate'); look('animate', 3); assert 'Generate' in words() and any('Images 1' in w for w in words())
def edits(): openat(540, 750); press('Edit'); look('edit', 3); assert 'Same people' in words()
def newvideo(): openat(540, 750); press('More'); press('Use in a new video'); look('new-video', 3); assert 'Generate' in words()
def other(): openat(540, 750); press('More'); press('Edit this image'); look('other-edit', 3); assert 'Other video' in words()
def editclip(): openat(900, 750); press('Edit'); look('edit-clip', 3); assert 'Same people' in words()
def holdat(): sh('input swipe 540 1000 542 1002 900'); time.sleep(1.5); find('What would you like to do?')
def openclip():
    for _ in range(4):
        if 'Gallery' in words(): break
        back()
    openat(900, 750); holdat()
def tofilm():
    openclip(); press('Add to film'); look('film-menu', 2); back(); time.sleep(1)
    openclip(); back(); time.sleep(1); press('To film'); look('film-bar', 2)
    for t in ('New film', 'New film…'):
        if t in words(): press(t); break
    look('film-name', 1)
    for x in (494, 887): sh(f'input tap {x} 1715'); time.sleep(.5)
    look('film-typed', 1)
    for t in ('OK', 'Create', 'Save', 'Add'):
        if t in words(): press(t, last=True); break
    look('film-added', 3)
def infilms():
    for _ in range(4):
        if 'Gallery' in words(): break
        back()
    press('Films', last=True); look('films-with-clip', 3); assert any(w.lower() == 'to' for w in words()) and '1 clip' in words(); press(next(w for w in words() if w.lower() == 'to')); look('film-open', 2); back()
def tocards(): openclip(); press('Turn into cards'); look('to-cards', 4); w = words(); assert 'Add videos' in w or 'Watch videos for me' in w
def info():
    openclip(); press('Info'); look('info-clip', 2.5); assert any('hills at dusk' in w for w in words()); back(); time.sleep(1); look('after-info', .5); holdat(); press('File info'); look('file-info-clip', 2.5); back()
def infopic():
    [back() for _ in range(3) if 'Gallery' not in words()]; openat(540, 750); press('More'); press('Info'); look('info-picture', 2.5); assert any('hills at dusk' in w for w in words()); back(); time.sleep(1); press('More'); press('File info'); look('file-info-picture', 2.5); back()
def total(): return next((w for w in words() if w.startswith('Server history')), None)
def gallery():
    for _ in range(4):
        if 'Gallery' in words(): break
        back()
    press('Gallery'); time.sleep(3)
def told(): print('SERVER', [l.strip() for l in open('/tmp/server.log') if l.startswith('HISTORY')], flush=True)
def undo(): sh('input tap 917 1693'); time.sleep(1)
def deletetwo():
    """Two results of one job: it asks first; Cancel leaves them be"""
    gallery(); n = total(); print('BEFORE', n); openat(540, 1115); press('More'); press('Delete'); look('delete-asks', 1); press('Cancel'); look('delete-cancelled', 1)
    press('More'); press('Delete'); press('Delete', last=True); shot('deleted-two'); time.sleep(11); gallery(); m = total(); print('AFTER TWO', m); told(); assert n and m and '18' in n and '16' in m
def delete():
    gallery(); n = total(); print('BEFORE', n)
    openclip(); press('Delete'); shot('deleted-clip'); undo(); shot('undone'); time.sleep(8); gallery(); u = total(); print('UNDONE', u); assert u == n
    openclip(); press('Delete'); time.sleep(11); shot('deleted-again'); gallery(); m = total(); look('gallery-after'); print('AFTER CLIP', m); told(); assert m and '15' in m
def deletepic():
    gallery(); openat(540, 750); press('More'); press('Delete'); shot('deleted-picture'); time.sleep(11); gallery(); k = total(); print('AFTER PICTURE', k); told(); assert k and '14' in k
    sh(f'am force-stop {PKG}'); start(); press('Gallery'); time.sleep(6); look('gallery-restarted'); print('RESTARTED', total()); assert total() == k
    sh('input swipe 540 900 540 1900 400'); time.sleep(8); look('gallery-refreshed'); print('REFRESHED', total()); assert total() == k
def kept():
    press('Settings'); press('Look'); press('Dark'); sh(f'am force-stop {PKG}'); start(); press('Settings'); press('Look'); look('dark-kept'); im = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p').stdout)).convert('L'); assert im.getpixel((20, 1500)) < 60
P = os.environ.get('PART')
for f in dict(a=[create, surprise, generate, queue, dragging, previews, darka, small], b=[gallery, finding, sorting, selecting, video, upscale, picture, library, settings, darkb, top], c=[films, adventure, story, scenes, film, darkc], d=[tofilm, infilms, tocards, info, infopic, deletetwo, delete, deletepic, kept])[P]: step(f)
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-6000:])
SERVER.kill()
