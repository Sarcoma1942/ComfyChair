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
    # The emulator's launcher hangs now and then
    wait = [b for t, b in out if t == 'Wait'] if any(t.endswith("isn't responding") or t.endswith("isn&apos;t responding") for t, _ in out) else []
    if wait: x, y = mid(wait[0]); sh(f'input tap {x} {y}'); time.sleep(2); return nodes()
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
    if time.time() - BEGAN > 480: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc(); back(); sh(f'am start -n {PKG}/.MainContainerActivity'); time.sleep(2)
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
subprocess.run('ffmpeg -y -loglevel error -f lavfi -i sine=440:d=3 /tmp/voice.wav', shell=True); put('files/people/b/voice.wav', open('/tmp/voice.wav', 'rb').read())
put('files/people/people.json', json.dumps([dict(id='a', name='Anna', photos=['1.png', '2.png'], description='with red hair', sex='FEMALE'), dict(id='b', name='Ben', photos=['1.png'], sex='MALE', wardrobe=dict(voice='a deep, gravelly voice', recording='voice.wav'))]).encode())
subprocess.run('ffmpeg -y -loglevel error -f lavfi -i testsrc=s=320x240:r=24:d=5 -pix_fmt yuv420p /tmp/clip.mp4', shell=True)
SERVER = subprocess.Popen('exec python3 .github/try/server.py > /tmp/server.log 2>&1', shell=True)
put('files/photo_buttons/p.png', face('purple'))
put('files/photo_buttons/photo_buttons.json', json.dumps(dict(pictures=['p.png'], buttons=[dict(id='b1', name='Clothes', look='what they wear', section='People'), dict(id='b2', name='Hair', look='their hair', section='People')])).encode())
put('files/watch/w.mp4', open('/tmp/clip.mp4', 'rb').read())
put('files/watch/watch.json', json.dumps([dict(id='w', name='My clip', file='w.mp4', status='WAITING', closeness='CLOSE', focus=['PEOPLE'])]).encode())
from xml.sax.saxutils import escape
put('shared_prefs/ServerPrefs.xml', ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"servers_json\">" + escape(json.dumps([dict(id='11111111-1111-1111-1111-111111111111', name='Test', hostname='10.0.2.2', port=8188, authType='NONE')])) + "</string><string name=\"selected_server_id\">11111111-1111-1111-1111-111111111111</string></map>").encode())
start(); shot('start'); print(sorted({s for s, _ in nodes() if s}))

def create():
    tap('Create'); drag('Anna', 'Drag a face up from below', hold=False); shot('anna-slid-up')
    tap('Ben'); shot('ben-tapped')
    tap('What', last=True); shot('tray-what')
    drag('Laughs', 'Ben'); shot('laugh-on-ben')
    tap('Who', last=True)
def clothes():
    drag('Smart suit', 'Anna'); shot('suit-on-anna')
def where():
    tap('Where', last=True); tap('Cosy kitchen'); shot('kitchen')
def menu():
    holding('Ben', name='holding-ben'); shot('menu-ben'); tap('Remove Laughs'); shot('laugh-removed')
def undo(): tap('Undo'); shot('undone')
def trash():
    w = find('Undo'); holding('Laughs', to=(540, w[3] + 200), name='over-trash'); shot('thrown')
def prompt(): tap('What H3 will be told'); shot('prompt'); print([s for s, _ in nodes() if 'Subject' in s]); back()
def cardsheet(): tap('Cosy kitchen'); shot('card-sheet'); back()
def person(): tap('Anna'); shot('person-sheet'); back()
def edit(): tap('Edit'); shot('edit')
def makers():
    tap('Create'); tap('Images'); shot('sdxl'); tap('Other video'); shot('other-video'); tap('H3'); tap('Still'); shot('h3-still'); tap('Video')
def library(): tap('Library'); shot('library'); tap('Laughs'); shot('library-card'); back(); tap('Anna'); shot('library-person'); back()
def photos():
    tap('Library'); shot('photo-buttons')
    x, y = mid(find('Remove picture')); x -= 60; y += 80; u, v = mid(find('Clothes'))
    sh(f'input motionevent DOWN {x} {y}'); time.sleep(.9)
    for i in range(1, 6): sh(f'input motionevent MOVE {x+(u-x)*i//5} {y+(v-y)*i//5}')
    shot('photo-held'); sh(f'input motionevent UP {u} {v}'); time.sleep(1); shot('photo-reading')
    time.sleep(9); shot('photo-card'); tap('Red wool coat'); shot('photo-card-open'); back()
    tap('New button'); shot('new-button'); back()
    x, y = mid(find('Hair')); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1); shot('change-button'); back()
    tap('Create'); tap('Who', last=True); shot('photo-in-tray')
def generate(): tap('Create'); tap('Generate'); time.sleep(8); shot('generated')
def watch():
    tap('Watch'); shot('watch'); tap('Start them all'); time.sleep(14); shot('watched'); tap('My clip'); shot('notes'); back()
def smooth():
    tap('My clip'); x, y = 540, 1900
    for _ in range(3): sh(f'input swipe {x} {y} {x} 700 300')
    time.sleep(1); shot('notes-end'); tap('Smooth it into one video'); time.sleep(2); shot('smooth'); tap('What H3 will be told'); shot('smooth-prompt'); back(); tap('Generate'); time.sleep(7); shot('smoothed')
def gallery(): tap('Gallery'); shot('gallery')
def settings(): tap('Settings'); shot('settings')
def again():
    sh(f'am force-stop {PKG}'); start(); shot('restarted')
def myself():
    tap('Create'); tap('What H3 will be told'); tap('Write it myself instead'); shot('by-hand'); tap('Use cards'); shot('cards-back')
def offline():
    put('shared_prefs/AppSettings.xml', b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"offline_mode\" value=\"true\" /></map>")
    sh(f'am force-stop {PKG}; am start -W -n {PKG}/.MainContainerActivity'); time.sleep(6); shot('offline')
def scroll():
    for _ in range(3): sh('input swipe 540 1900 540 700 300')
    time.sleep(1)
def looks():
    tap('Watch'); tap('My clip'); scroll(); shot('looks'); tap('Add your own'); shot('look-new')
    tap('Short name'); sh('input text Hands'); time.sleep(1)
    tap('What to look for'); sh('input text "their%shands%sand%swhat%sthey%spick%sup"'); time.sleep(1); shot('look-typed'); sh('input keyevent 111'); time.sleep(1)
    tap('Save'); shot('look-added')
    x, y = mid(find('Hands')); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1); shot('look-held'); find('Change this one'); back()
    x, y = mid(find('Clothes')); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1); tap('Remove'); shot('clothes-gone')
    print(sh(f'cat /data/data/{PKG}/files/watch/looks.json; cat /data/data/{PKG}/files/watch/watch.json'))
    tap('Watch it now'); time.sleep(12); shot('look-watched'); print(re.findall(r'Look hardest.*?belongs to', open('/tmp/server.log').read())); back()
def kept():
    sh(f'am force-stop {PKG}'); start(); tap('Watch'); tap('My clip'); scroll(); shot('looks-kept'); find('Hands')
def state(): return json.loads(sh(f'cat /data/data/{PKG}/files/watch/watch.json'))
def brief(): r = [(i['name'], i['status'], i['closeness'], i['focus']) for i in state()]; print('LIST', r, flush=True); return r
def ticked():
    tap('Watch'); tap('Add videos'); time.sleep(4); shot('sources'); tap('one.mp4'); tap('three.mp4'); shot('sources-ticked'); tap('Add 2'); time.sleep(4); shot('list')
    assert len(brief()) == 3
def gallery():
    sh('mkdir -p /sdcard/Pictures')
    subprocess.run('ffmpeg -y -loglevel error -i /tmp/clip.mp4 -vf fps=8,scale=160:-1 /tmp/moving.gif', shell=True)
    open('/tmp/still.png', 'wb').write(face('green'))
    for a, b in (('clip.mp4', 'phone1.mp4'), ('clip.mp4', 'phone2.mp4'), ('moving.gif', 'moving.gif'), ('still.png', 'still.png')):
        adb('push', '/tmp/' + a, '/sdcard/Pictures/' + b); sh(f'am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/{b}')
    time.sleep(3); print(sh('content query --uri content://media/external/file --projection _display_name:mime_type | grep -i pic; content query --uri content://media/external/file --projection _display_name:mime_type | tail -5'))
    tap('Watch'); tap('Add videos'); time.sleep(2); tap('From gallery'); time.sleep(5); shot('picker'); ns = nodes(); print('PICKER', ns)
    hits = [b for t, b in ns if re.match(r'(Photo|Video|GIF|Media|Motion)\b.*\d', t)]
    print('ITEMS', len(hits))
    for b in hits: x, y = mid(b); sh(f'input tap {x} {y}'); time.sleep(.8)
    shot('picker-ticked'); ns = nodes(); done = [b for t, b in ns if re.match(r'(Add|Done)', t)]; print([t for t, _ in ns if t]); x, y = mid(done[-1]); sh(f'input tap {x} {y}'); time.sleep(9); shot('list-more')
    assert {'Video 1', 'Video 2', 'GIF 1'} <= {i[0] for i in brief()}
def every():
    tap('Watch'); tap('Set how to watch them all'); shot('all'); tap('Every moment*'); tap('Clothes'); shot('all-set'); tap('Use for all 6'); time.sleep(1); shot('all-done')
    assert all(c == 'EVERY' and 'CLOTHES' in f for _, _, c, f in brief())
def run():
    tap('Start them all'); time.sleep(25); shot('all-watched'); assert all(s == 'READY' for _, s, _, _ in brief())
    tap('Set how to watch them all'); tap('Quick look*'); scroll(); shot('all-again'); tap('Use for all 6'); assert all(s == 'READY' and c == 'QUICK' for _, s, c, _ in brief())
    tap('Set how to watch them all'); scroll(); tap('Watch the finished ones again too'); shot('again-ticked'); tap('Use for all 6'); shot('waiting-again'); assert all(s == 'WAITING' for _, s, _, _ in brief())
def one():
    tap('one'); scroll(); tap('Close look*'); shot('one-changed'); back(); assert sorted(c for _, _, c, _ in brief()) == ['CLOSE'] + ['QUICK'] * 5
def told():
    tap('What H3 will be told'); t = [x for x, _ in nodes() if 'Subject' in x]; print('TOLD', t, flush=True); return ' '.join(t)
def together():
    tap('Create'); tap('Anna'); tap('Ben'); tap('What', last=True)
    drag('Laughs', 'Ben'); shot('one-laughs')
    drag('Laughs', 'Anna', last=True); shot('both-laugh')
    t = told(); shot('told-both'); back(); assert 'At the same moment, &lt;Subject 1&gt; and &lt;Subject 2&gt; laugh' in t, t
def moment():
    drag('Turns and smiles', 'Ben'); shot('then'); tap('then'); shot('same-time')
    t = told(); shot('told-moment'); back(); assert 'while at the same moment &lt;Subject 2&gt; turns his head' in t, t
def turns():
    holding('Laughs', name='hold-laughs'); shot('menu-laughs'); tap('Do it one after another'); t = told(); back(); assert t.count('laughs naturally') == 2, t
    holding('Laughs', name='hold-laughs2'); tap('Do it at the same time')
def edit_it():
    told(); tap('Edit this prompt'); time.sleep(1); shot('editor')
    x, y = mid(find('Your version of the prompt')); sh(f'input tap 540 {y + 300}'); time.sleep(1); sh('input keyevent KEYCODE_MOVE_END'); sh('input text "%sBANANA"'); time.sleep(1); shot('editor-typing'); sh('input keyevent 111'); time.sleep(1); shot('editor-typed')
def back_and_on():
    tap('Back to cards'); shot('cards-again'); t = told(); shot('told-again'); assert 'BANANA' not in t; tap('Go on with my edited version'); shot('editor-again')
    assert any('BANANA' in x for x, _ in nodes())
    chips = [x for x, _ in nodes() if 'Picture' in x and len(x) < 40]; print('CHIPS', chips)
def restart_send():
    sh(f'am force-stop {PKG}'); start(); tap('Create'); time.sleep(2); shot('editor-restarted'); assert any('BANANA' in x for x, _ in nodes())
    tap('Generate'); time.sleep(8); shot('sent'); jobs = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')]; print('SENT', jobs[-1][:200]); assert 'BANANA' in jobs[-1]; print('IMAGES', len(re.findall('LoadImage', jobs[-1])))
    m = re.search(r'subject_definitions.*?non_diegetic', jobs[-1]); print('FULL', m and m.group(0))
def typing_after():
    x, y = mid(find('Your version of the prompt')); sh(f'input tap 540 {y + 500}'); time.sleep(2); sh('input text "%sAGAIN"'); time.sleep(1); shot('typing-after'); assert any('AGAIN' in x for x, _ in nodes()); sh('input keyevent 111'); time.sleep(1); shot('typed-after')
def scratch():
    sh(f'am force-stop {PKG}'); start(); tap('Create'); tap('Back to cards'); told(); tap('Write a new one from scratch'); shot('scratch'); tap('Use cards'); shot('cards-back')
def pill():
    tap('Create'); tap('Anna'); tap('Ben'); tap('Generate'); time.sleep(3); shot('running'); tap('Cards'); shot('cards-while-running')
    time.sleep(7); shot('cards-with-result'); tap('Result'); time.sleep(1); shot('result-again'); tap('Cards')
def pill_own():
    told(); tap('Edit this prompt'); time.sleep(1); shot('own-with-result'); tap('Result'); time.sleep(1); shot('result-from-own'); tap('Prompt'); tap('Back to cards'); told(); tap('Write a new one from scratch'); time.sleep(1); shot('scratch-with-result'); tap('Use cards')
def pill_edit():
    tap('Edit'); time.sleep(1); shot('edit-with-result'); tap('Still'); time.sleep(1); shot('edit-still'); tap('Video'); tap('Create')
def others():
    tap('Images'); time.sleep(1); shot('sdxl'); print('SDXL', [t for t, _ in nodes() if t][:40])
    for name in ('Image', 'From image', 'Image to Image'):
        if any(t == name for t, _ in nodes()): tap(name); time.sleep(1); shot('i2i'); break
    tap('Other video'); time.sleep(1); shot('other'); print('OTHER', [t for t, _ in nodes() if t][:40])
    for name in ('Image', 'From image', 'Image to Video'):
        if any(t == name for t, _ in nodes()): tap(name); time.sleep(1); shot('i2v'); break
def jobs(): return [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')]
def told_h3():
    for t in re.findall(r'subject_definitions:(?:[^"\\]|\\.)*', jobs()[-1]): print('SENT', t, flush=True)
def nudged():
    tap('Create'); tap('Anna'); tap('Ben'); shot('thin'); find('H3 likes more detail. Try: Place, Action')
    tap('H3 likes more detail. Try: Place, Action'); shot('thin-tapped'); tap('Cosy kitchen'); tap('What', last=True); tap('Big hug'); shot('thin-later'); print('LEFT', [t for t, _ in nodes() if 'H3 likes' in t])
def words(): tap('What H3 will be told'); time.sleep(1); shot('words'); print('WORDS', [t for t, _ in nodes() if 'About' in t]); back()
def sends():
    tap('Generate'); time.sleep(8); shot('made'); told_h3(); tap('Cards')
def names(): return [t for t, _ in nodes() if t]
def wait(t, secs):
    end = time.time() + secs
    while time.time() < end:
        if any(x.startswith(t) for x in names()): return
        time.sleep(1)
    print('WAITED FOR', t, names()[:60]); raise KeyError(t)
def story():
    tap('Create'); tap('Storyboard'); tap('Anna', last=True); tap('Where', last=True); tap('Cosy kitchen'); tap('What', last=True); tap('Laughs'); shot('scene-1')
    tap('Next scene'); time.sleep(1); tap('What', last=True); tap('Turns and smiles'); shot('scene-2'); tap('Make the film'); wait('Watch the film', 60); shot('film'); told_h3()
def text(): return ' '.join(names())
def fills():
    tap('Create'); tap('Anna'); tap('Ben'); tap('Where', last=True); tap('Cosy kitchen'); tap('What', last=True); tap('Big hug'); shot('before')
    tap('Fill in the details'); time.sleep(.5); shot('writing'); wait('Your version', 40); time.sleep(1); shot('filled'); assert 'Copper pans' in text(), text()
def sheet(): tap('Back to cards'); shot('cards-again'); tap('What H3 will be told'); time.sleep(1); shot('sheet'); tap('Go on*'); time.sleep(1); shot('gone-on')
def undone():
    tap('Fill in the details'); time.sleep(1); shot('writing-own'); wait('Undo the details', 40); shot('filled-twice'); tap('Undo the details'); time.sleep(1); shot('undone-details'); assert 'Copper pans' in text()
def sent(): tap('Generate'); time.sleep(8); told_h3(); shot('sent')
def stops():
    tap('Images'); tap('H3'); time.sleep(1); tap('Result') if 'Cards' not in names() and 'Prompt' in names() else None
def scenes():
    tap('Storyboard'); tap('Anna', last=True); tap('What', last=True); tap('Laughs'); shot('story-before'); tap('What H3 will be told'); time.sleep(1); tap('Fill in the details', last=True); time.sleep(1); tap('Next scene'); time.sleep(12); shot('story-next')
    tap('Scene 1*'); time.sleep(2); shot('story-filled'); assert 'Copper pans' in text(), text()
def cancels(): tap('Scene 2*'); time.sleep(1); tap('What H3 will be told'); time.sleep(1); tap('Fill in the details', last=True); shot('to-cancel'); tap('Stop writing'); time.sleep(1); shot('cancelled')
def mixes():
    tap('Create'); shot('empty'); tap('Surprise me'); time.sleep(1); shot('surprise'); n0 = len(jobs())
    tap('Anna', last=True); tap('Ben', last=True); tap('Tick all'); shot('who-ticked'); print('NAMES', names())
    tap('Where', last=True); tap('Cosy kitchen'); tap('City at night'); shot('places'); tap('What', last=True); tap('Laughs'); tap('Dances'); shot('mix-list')
    sh('input swipe 540 1900 540 700 300'); time.sleep(1); shot('mix-end'); print('MIXES', [t for t in names() if ' · ' in t])
    tap('Make 6 videos'); time.sleep(3); shot('queued'); time.sleep(20); new = jobs()[n0:]; print('JOBS', len(new)); assert len(new) == 6
    for j in new: print('MIXJOB', re.findall(r'(?:kitchen|busy city|laughs|laugh |dances|dance |wears[^.]*|wear [^.]*)', j)[:8], len(re.findall('LoadImage', j)))
def tries():
    tap('Cards') if 'Cards' in names() else None
    tap('Surprise me'); time.sleep(1); shot('kept'); tap('Where', last=True); sh('input swipe 540 1900 540 700 300'); time.sleep(1); shot('kept-list')
    one = [t for t in names() if ' · ' in t][0]; tap(one); time.sleep(1); shot('on-board'); print('BOARD', one, names()[:40])
def queue_on_story(): tap('Storyboard'); time.sleep(1); shot('story'); assert 'Surprise me' not in names()
def still_too(): tap('H3'); tap('Still'); time.sleep(1); shot('still'); tap('Surprise me'); time.sleep(1); shot('still-surprise'); back()
def opens():
    tap('Library'); tap('Anna'); time.sleep(1); shot('anna'); print('EDITOR', names())
def outfits():
    tap('Add an outfit'); time.sleep(1); shot('outfit-from'); tap('Rain jacket'); time.sleep(1)
    tap('Add an outfit'); time.sleep(1); tap('Write a new one'); time.sleep(1); shot('outfit-new'); print('NEW', names())
    tap('Name'); sh('input text "Red%scoat"'); e = [b for t, b in nodes() if t.startswith('What they wear') or t.startswith('Clothes')]; print(e)
    sh('input keyevent 61'); sh('input keyevent 61'); shot('outfit-typed'); back()
def writes():
    if 'Save' in names(): shot('sheet-still'); back()
def voice():
    tap('Say how they sound'); time.sleep(1); shot('voice'); tap('a bright, cheerful voice'); tap('Save'); time.sleep(1); shot('voice-set'); assert 'a bright, cheerful voice' in names()
def wears():
    back(); tap('Create'); tap('Anna', last=True); shot('anna-on-board'); tap('Ben', last=True); tap('Sounds', last=True); drag('Says hello', 'Ben*'); shot('ben-speaks'); t = told(); print('TELLS', text()[:3000]); back()
def picks():
    tap('Anna*'); time.sleep(1); shot('board-person'); tap('As in their photos'); tap('Save'); shot('as-photos')
def keeps():
    tap('Who', last=True); drag('Smart suit', 'Anna*'); shot('suit-on'); holding('Smart suit', name='hold-suit'); shot('menu-suit'); tap('Keep in Anna*'); time.sleep(1); shot('kept'); print('PEOPLE', sh(f'cat /data/data/{PKG}/files/people/people.json'))
def says(): tap('Generate'); time.sleep(8); told_h3(); print('UPLOADS', [l for l in open('/tmp/server.log').read().splitlines() if 'upload' in l.lower() or 'voice' in l.lower()][-6:]); shot('sent')
def dresses():
    tap('Cards') if 'Cards' in names() else None
    tap('Surprise me'); time.sleep(1); tap('Anna', last=True); time.sleep(1); shot('dress'); tap('Use their own wardrobes'); time.sleep(1); shot('dressed'); print('DRESS', [t for t in names() if ' · ' in t]); back()
def writes_new():
    tap('Library'); tap('Anna'); time.sleep(1); tap('Add an outfit'); time.sleep(1); tap('Write a new one'); time.sleep(1)
    tap('What they wear*'); sh('input text "a%slong%sred%swool%scoat"'); time.sleep(1); shot('typed'); sh('input keyevent 111'); time.sleep(1); tap('Save'); time.sleep(1); shot('coat-in'); print('PEOPLE', sh(f'cat /data/data/{PKG}/files/people/people.json')); back()
def speaks():
    tap('Create'); tap('Anna', last=True); tap('Ben', last=True); tap('Sounds', last=True); x, y = mid(find('Ocean waves')); 
    for _ in range(3): sh(f'input swipe 900 {y} 100 {y} 300')
    time.sleep(1); drag('Says hello', 'Ben'); shot('ben-speaks'); told(); print('TELLS', text()[:3000]); shot('told'); back()
def says():
    tap('Generate'); time.sleep(8); told_h3(); print([l for l in open('/tmp/server.log').read().splitlines() if l.startswith('AUDIO')][-1]); shot('sent')
def in_story():
    tap('Storyboard'); time.sleep(1); tap('Ben', last=True); tap('Sounds', last=True); x, y = mid(find('Ocean waves'))
    for _ in range(3): sh(f'input swipe 900 {y} 100 {y} 300')
    time.sleep(1); tap('Says hello'); shot('story-speaks'); tap('Make the film'); wait('Watch the film', 60); print('STORY', [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('AUDIO')][-1]); shot('film')
def cards(): return json.loads(sh(f'cat /data/data/{PKG}/files/cards/cards.json'))['cards']
def presses(): 
    tap('Library'); x, y = mid(find('Clothes')); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1); shot('button'); print('SHEET', names()); find('How much to write'); tap('Close-up'); shot('long'); tap('Save'); time.sleep(1)
    print('BUTTONS', sh(f'cat /data/data/{PKG}/files/photo_buttons/photo_buttons.json')[:900])
def own_words():
    x, y = mid(find('Hair')); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1); tap('What to look for*') if any(t.startswith('What to look for') for t in names()) else tap('their hair'); sh('input keyevent KEYCODE_MOVE_END'); sh('input text "%sin%s2-3%sparagraphs"'); time.sleep(1); sh('input keyevent 111'); time.sleep(1); shot('own-length'); assert any(t.startswith('Your own words say') for t in names()), names(); tap('Save')
def reads():
    n0 = len(cards()); tap('Clothes'); time.sleep(3); shot('reading'); time.sleep(26); shot('read'); c = cards()[0]; print('CARD', len(cards()) - n0, c); assert len(cards()) == n0 + 1 and 'ankle boots' in c['text']
def reads_own(): tap('Hair'); time.sleep(3); q = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('ASKED')]; print('ASKS', len(q)); [print('ASK', x[:2600]) for x in q]
def watches():
    tap('Watch'); tap('My clip'); time.sleep(1); 
    for _ in range(2): sh('input swipe 540 1900 540 900 300')
    time.sleep(1); shot('watch-how'); tap('Very detailed'); time.sleep(1); shot('watch-long'); scroll(); tap('Watch it now'); time.sleep(14); shot('watched'); q = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('ASKED')]; print('ASK', q[-1][:3500]); back(); shot('watch-list'); assert state()[0]['telling'] == 'LONG' and state()[0]['notes']
def at_once():
    tap('Create'); tap('Anna'); tap('What', last=True); x, y = mid(find('Walks closer', last=True)); tap('Walks closer'); time.sleep(1); print('TRAY', x, y)
    for _ in range(4):
        if 'Waves hello' in names(): break
        y = mid(find('Turns and smiles', last=True) if 'Turns and smiles' in names() else find('Laughs', last=True))[1]; sh(f'input swipe 900 {y} 450 {y} 500'); time.sleep(1)
    tap('Waves hello'); time.sleep(1); shot('two-actions'); find('at the same time')
    t = told(); shot('told-two'); back(); assert 'while at the same moment' in t, t
def switched():
    tap('at the same time'); shot('then'); t = told(); back(); assert 'while at the same moment' not in t and 'wave' in t, t
def two_then():
    told(); tap('Fill in the details'); wait('Your version', 40); time.sleep(1); shot('filled-then'); t = text(); print('FILLED', t[:2500]); assert 'arms loose' in t and 'friendly wave' in t, t
def two_at_once():
    tap('Back to cards'); tap('then'); time.sleep(1); shot('switched-back'); told(); shot('sheet'); tap('Fill in the details'); time.sleep(14); shot('after'); [tap(b) for b in ('Go on with my edited version',) if b in names()]; shot('filled-at-once'); print('NOW', names()); t = text(); print('FILLED', t[:2500]); assert 'At the same moment, &lt;Subject 1&gt; raises a hand' in t, t
    q = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('ASKED')]; [print('ASK', x[:3800]) for x in q]
def clothes_row():
    tap('Create'); time.sleep(1); shot('who'); assert find('Smart suit')[1] > find('Ben', last=True)[3] - 60, 'not under'
    tap('Anna', last=True); drag('Rain jacket', 'Anna'); shot('dressed'); t = told(); back(); assert 'jacket' in t, t
def crowd():
    P = json.loads(sh(f'cat /data/data/{PKG}/files/people/people.json')); base = P if isinstance(P, list) else P['people']
    more = [dict(id=f'x{i}', name=n, photos=['1.png'], sex='FEMALE' if i % 2 else 'MALE') for i, n in enumerate('Carl Dora Ed Fay Gus Hope Ian Jill Ken Lena Max Nora Otto Pia Ray Sue'.split())]
    for m in more: put(f"files/people/{m['id']}/1.png", face(['teal', 'maroon', 'navy', 'olive'][len(m['name']) % 4]))
    base += more; put('files/people/people.json', json.dumps(P).encode()); sh(f'am force-stop {PKG}'); start(); tap('Create'); time.sleep(1); tap('Who', last=True); shot('crowd')
    a = find('Smart suit'); x, y = mid(find('Ben', last=True)); sh(f'input swipe 900 {y} 200 {y} 400'); time.sleep(1); shot('people-scrolled'); assert find('Smart suit') == a, 'clothes moved'
    y = mid(a)[1]; sh(f'input swipe 900 {y} 500 {y} 400'); time.sleep(1); shot('clothes-scrolled')
def find_one():
    tap('Show them all'); time.sleep(1); shot('all-people'); tap('Find by name'); sh('input text "nor"'); time.sleep(2); shot('found'); tap('Nora'); time.sleep(1); shot('nora-on'); find('Remove Nora')
def row(y0): return [t for t, b in sorted(nodes(), key=lambda n: n[1][0]) if t and abs(mid(b)[1] - y0) < 40]
def order():
    tap('Create'); time.sleep(1); y = mid(find('Casual'))[1]; r = row(y); print('CLOTHES', r); shot('clothes'); assert r[:3] == ['Casual', 'Rain jacket', 'Smart suit'], r
    tap('What', last=True); shot('actions'); y = mid(find('Big hug'))[1]; r = row(y); print('ACTIONS', r); assert r.index('Big hug') < r.index('Dances') < r.index('Laughs'), r
    tap('Where', last=True); shot('places'); tap('How', last=True); shot('how')
def made():
    tap('What', last=True); y = mid(find('Big hug'))[1]
    for _ in range(4):
        if 'New card' in names(): break
        sh(f'input swipe 900 {y} 300 {y} 300'); time.sleep(1)
    tap('New card'); time.sleep(1); shot('new'); f = [t for t in names()]; print('SHEET', f); tap('Name'); sh('input text "Jumps"'); time.sleep(1); x = [t for t in names() if t.startswith('What') and t not in ('What', 'What H3 will be told')]; print(x); sh('input keyevent 61'); sh('input text "jumps%sup"'); time.sleep(1); sh('input keyevent 111'); time.sleep(1); shot('typed'); tap('Save'); time.sleep(2); shot('saved'); print('AFTER', row(y))
def lib(): tap('Library'); time.sleep(1); shot('library')
def sent(): return [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('LENGTH')][-1]
def chips(): y = mid(find('×1'))[1]; sh(f'input swipe 900 {y} 250 {y} 500'); time.sleep(1)
def seconds():
    tap('Create'); time.sleep(1); shot('start'); chips(); shot('chip'); tap('5 seconds'); time.sleep(1); shot('length'); print('POPUP', names())
    for _ in range(5): tap('Increase value'); time.sleep(0.5)
    time.sleep(1); shot('ten'); print('TEN', names()); assert '10 seconds' in names() or '10' in names(), names(); back(); time.sleep(1); shot('chip-ten'); find('10 seconds')
def typed():
    tap('10 seconds'); time.sleep(1); tap('10'); sh('input keyevent KEYCODE_MOVE_END'); [sh('input keyevent 67') for _ in range(2)]; time.sleep(1); shot('empty'); sh('input text "7.5"'); time.sleep(1); shot('seven-half'); print('TYPED', names())
    [sh('input keyevent 67') for _ in range(3)]; sh('input text "10"'); time.sleep(1); shot('typed-ten'); sh('input keyevent 111'); back() if '10 seconds' not in names() else None; time.sleep(1); shot('closed'); find('10 seconds')
def sends():
    tap('Who', last=True)
    tap('Anna', last=True); tap('What', last=True); tap('Big hug'); tap('Generate'); time.sleep(8); shot('sent'); l = sent(); print('SENT', l[:1500]); assert '[243]' in l, l
def options():
    tap('All options'); time.sleep(2); shot('options'); print('SHEET', names())
def polishes():
    tap('Create'); tap('Clear all'); print('CLEAR', names()); [tap(b, last=True) for b in ('Clear all',) if 'Cancel' in names()]; time.sleep(1); tap('What', last=True); y = mid(find('Dances'))[1]
    for _ in range(5):
        if 'New card' in names(): break
        sh(f'input swipe 900 {y} 300 {y} 300'); time.sleep(1)
    tap('New card'); time.sleep(1); shot('new'); tap('What they do*'); sh('input text "danses%slike%scrazy"'); time.sleep(1); sh('input keyevent 111'); time.sleep(1); shot('rough')
    tap('Polish my description'); time.sleep(1.5); shot('writing'); wait('Back to my words', 40); time.sleep(1); shot('polished'); n = names(); print('POLISHED', n); assert any(t.startswith('dance') and 'both arms flung wide' in t for t in n) and 'Wild dancing' in n, n
    tap('Back to my words'); shot('mine'); assert 'danses like crazy' in names(), names(); tap('Use the new words'); shot('new-again'); find('Write it again'); tap('Write it again'); time.sleep(14); shot('again'); find('Back to my words'); tap('Save'); time.sleep(2); shot('saved'); c = [c for c in cards() if c['name'] == 'Wild dancing']; print('CARD', c); assert c
    q = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('ASKED')]; [print('ASK', x[:2600]) for x in q]; assert len(q) == 2 and all('danses like crazy' in x for x in q)
def person():
    tap('Library'); tap('Anna'); time.sleep(1); shot('anna'); d = [t for t in names() if 'hair' in t or 'description' in t]; print('DESC', d); tap(d[0]); time.sleep(1); shot('describe'); print('DIALOG', names())
    if 'with red hair' not in names(): pass
    tap('Polish my description'); wait('Back to my words', 40); time.sleep(1); shot('person-polished'); print('PERSON', names()); tap('OK'); time.sleep(1); shot('person-saved'); assert any('copper red' in t for t in names()); q = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('ASKED')]; print('ASK', q[-1][:2600])
def styles():
    tap('Create'); time.sleep(1); tap('How', last=True); time.sleep(1); shot('how'); n = names(); print('TRAY', n); find('80s VHS')
    y = mid(find('80s VHS'))[1]; sh(f'input swipe 900 {y} 300 {y} 400'); time.sleep(1); shot('styles-scrolled')
def older():
    j = json.loads(sh(f'cat /data/data/{PKG}/files/cards/cards.json')); print('READY', j.get('ready'), len(j['cards'])); new = ('Claymation', 'Comic book', 'Watercolour', 'Film noir', 'Puppets')
    j.pop('ready', None); j['cards'] = [dict(id='mine', section='Style', name='My gloomy look', text='Gloomy.')] + [c for c in j['cards'] if c['name'] not in new]
    put('files/cards/cards.json', json.dumps(j).encode()); sh(f'am force-stop {PKG}'); start(); tap('Create'); time.sleep(2); k = json.loads(sh(f'cat /data/data/{PKG}/files/cards/cards.json')); print('AFTER', k.get('ready'), [c['name'] for c in k['cards'] if c['section'] == 'Style']); assert k['ready'] == 1 and k['cards'][0]['id'] == 'mine' and all(any(c['name'] == x for c in k['cards']) for x in new)
def sheet():
    tap('How', last=True); time.sleep(1); tools = [b for t, b in nodes() if t == 'Show them all']; print('TOOLS', tools); x, y = mid(tools[-1]); sh(f'input tap {x} {y}'); time.sleep(1.5); shot('all-styles'); tap('Claymation'); time.sleep(1); shot('clay-on'); tap('Who', last=True); tap('Anna', last=True); time.sleep(1); shot('board'); t = told(); shot('told'); print('TOLD', t[:2500]); back(); assert 'claymation' in t and 'redrawn in the style' in t, t
def sends():
    tap('Generate'); time.sleep(8); l = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')][-1]; print('SENT', l[:2500]); assert 'recognisable by the same face' in l and 'fully_preserved' not in l
def makes():
    tap('How', last=True); time.sleep(1); y = mid([b for t, b in nodes() if t == 'Show them all'][-1])[1]
    for _ in range(12):
        if 'New style' in names(): break
        sh(f'input swipe 950 {y} 150 {y} 250'); time.sleep(.6)
    tap('New style'); time.sleep(1); shot('new-style'); back()
def shelf():
    tap('Library'); time.sleep(1)
    for _ in range(6):
        if 'Styles' in names() and 'Watercolour' in names(): break
        sh('input swipe 540 1900 540 900 300'); time.sleep(1)
    shot('library'); find('Styles')
def lib_json(): return json.loads(sh(f'cat /data/data/{PKG}/files/cards/cards.json'))
def later():
    tap('Create'); time.sleep(1); j = lib_json(); print('READY', j.get('ready'), len(j['cards'])); assert j['ready'] == 2 and any(c['name'] == 'Pat on the back' and c.get('aimed') for c in j['cards'])
    j['ready'] = 1; j['cards'] = [c for c in j['cards'] if not c.get('aimed')]; put('files/cards/cards.json', json.dumps(j).encode()); sh(f'am force-stop {PKG}'); start(); tap('Create'); time.sleep(2); k = lib_json(); print('AFTER', k['ready'], len(k['cards'])); assert k['ready'] == 2 and len(k['cards']) == len(j['cards']) + 7
def pat():
    tap('Who', last=True); tap('Anna', last=True); tap('Ben', last=True); tap('What', last=True); time.sleep(1); tools = [b for t, b in nodes() if t == 'Show them all']; x, y = mid(tools[-1]); sh(f'input tap {x} {y}'); time.sleep(1.5); shot('all-actions'); tap('Pat on the back'); time.sleep(1); shot('pat-on')
    t = told(); shot('told'); print('TOLD', t[:1800]); back(); assert 'Subject 1&gt; gives &lt;Subject 2&gt; a friendly pat' in t or 'Subject 1> gives <Subject 2> a friendly pat' in t, t
def swaps():
    tap('Pat on the back*'); time.sleep(1); shot('pat-sheet'); print('SHEET', names()); b = [b for t, b in nodes() if t.startswith('Ben')]; a = [b for t, b in nodes() if t.startswith('Anna')]; print(a, b)
    y0 = find('Who does it')[1]; y1 = find('Who to?')[1]; does = lambda L: [q for q in L if y0 < mid(q)[1] < y1][0]; to = lambda L: [q for q in L if mid(q)[1] > y1][0]
    x, y = mid(does(b)); sh(f'input tap {x} {y}'); time.sleep(1); x, y = mid(does([b for t, b in nodes() if t.startswith('Anna')])); sh(f'input tap {x} {y}'); time.sleep(1); shot('swapped'); tap('Save'); time.sleep(1); shot('ben-pats'); t = told(); back(); print('TOLD', t[:1800]); assert 'Subject 2&gt; gives &lt;Subject 1&gt;' in t or 'Subject 2> gives <Subject 1>' in t, t
def new_one():
    y = mid([b for t, b in nodes() if t == 'Show them all'][-1])[1]
    for _ in range(12):
        if 'New card' in names(): break
        sh(f'input swipe 950 {y} 200 {y} 250'); time.sleep(.6)
    tap('New card'); time.sleep(1); shot('new'); print('SHEET', names()); tap('What they do*'); sh('input text "tickles%ssomeone"'); time.sleep(1); sh('input keyevent 111'); time.sleep(1); shot('typed'); tap('Someone else'); time.sleep(1); shot('someone')
    y1 = find('Who to?')[1]; x, y = mid([b for t, b in nodes() if t.startswith('Anna') and mid(b)[1] > y1][0]); sh(f'input tap {x} {y}'); time.sleep(1); shot('to-anna'); tap('Save'); time.sleep(2); shot('new-on-board')
    c = [c for c in lib_json()['cards'] if 'tickles' in c['text']]; print('CARD', c); assert c and c[0]['aimed'] and 'to' not in c[0]; t = told(); back(); print('TOLD', t[:1800]); assert 'Subject 2&gt; tickles &lt;Subject 1&gt;' in t or 'Subject 2> tickles <Subject 1>' in t, t
def speaks_to():
    tap('Sounds', last=True); time.sleep(1); tools = [b for t, b in nodes() if t == 'Show them all']; x, y = mid(tools[-1]); sh(f'input tap {x} {y}'); time.sleep(1.5); tap('Says hello'); time.sleep(1); tap('Says hello*'); time.sleep(1); shot('says-sheet'); y1 = find('Who to?')[1]; x, y = mid([b for t, b in nodes() if t.startswith('Ben') and mid(b)[1] > y1][0]); sh(f'input tap {x} {y}'); time.sleep(1); tap('Save'); time.sleep(1); shot('says-to'); tap('Generate'); time.sleep(8); l = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')][-1]; print('SENT', l[:3500]); assert '(S1) says to <Subject 2>' in l and '<Subject 2> tickles <Subject 1>' in l, l
def all_of(i=-1): x, y = mid([b for t, b in nodes() if t == 'Show them all'][i]); sh(f'input tap {x} {y}'); time.sleep(1.5)
def periods():
    tap('Create'); time.sleep(1); tap('Who', last=True); tap('Anna', last=True); tap('Where', last=True); time.sleep(1); shot('where'); print('TRAY', names()); all_of(); shot('all-periods'); tap('1920s'); time.sleep(1); shot('1920s-on')
    t = told(); shot('told'); print('TOLD', t[:1800]); back(); assert 'The time period is the 1920s.' in t, t
def year():
    y = mid([b for t, b in nodes() if t == 'Show them all'][-1])[1]
    for _ in range(14):
        if 'New period' in names(): break
        sh(f'input swipe 950 {y} 200 {y} 250'); time.sleep(.6)
    tap('New period'); time.sleep(1); shot('new-period'); print('SHEET', names()); tap('The year or time*'); sh('input text "1923"'); time.sleep(1); sh('input keyevent 111'); time.sleep(1); shot('typed'); tap('Save'); time.sleep(2); shot('saved'); print('CARD', [c for c in lib_json()['cards'] if c['text'] == '1923'])
    all_of(); tap('1923'); time.sleep(1); shot('1923-on'); assert 'Remove 1920s' not in names(), names()
    all = names(); tap('How', last=True); time.sleep(1); all_of(); tap('Claymation'); time.sleep(1); shot('with-style')
    tap('Generate'); time.sleep(8); l = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')][-1]; print('SENT', l[:3000]); assert "The time period is 1923. Everyone's clothes" in l and 'claymation' in l, l
def boards(): return json.loads(sh(f'cat /data/data/{PKG}/files/storyboards/storyboards.json 2>/dev/null || find /data/data/{PKG}/files -name "*board*"'))
def film():
    tap('Create'); tap('Storyboard'); time.sleep(1); tap('Anna', last=True); tap('What', last=True); tap('Dances'); time.sleep(1); tap('Next scene'); time.sleep(2); shot('two-scenes'); tap('Where', last=True); time.sleep(1); all_of(); tap('1920s'); time.sleep(2); shot('film-1920s'); print('NAMES', names())
    tap('Scene 1*'); time.sleep(2); shot('scene-1'); print('SCENE1', names()); assert '1920s' in names() and 'Remove 1920s' in names(), names()
def flashback():
    all_of(); tap('Victorian London'); time.sleep(2); shot('asked'); find('Whole film'); tap('Only this scene'); time.sleep(1); shot('only-here'); assert 'Remove Victorian London' in names()
    tap('Scene 2*'); time.sleep(2); shot('scene-2'); print('SCENE2', names()); assert 'Remove 1920s' in names(), names()
def shelf():
    tap('Library'); time.sleep(1)
    for _ in range(6):
        if 'Time periods' in names() and '1950s' in names(): break
        sh('input swipe 540 1900 540 1200 300'); time.sleep(1)
    shot('library'); find('Time periods')
def story():
    c = lambda i, n, s, w: dict(id=i, name=n, sex=s, look='tall', clothes=w, read=w, aliases=[])
    s = dict(id='s1', title='The Lost Dog', text='Tom runs across the yard. Rosie waves.', seconds=0, reading=[dict(text='x', answer='y', clips=0)], cast=[c('c1', 'Tom', 'MALE', 'a wool coat'), c('c2', 'Rosie', 'FEMALE', '')], places=[dict(id='p1', section='Scene', name='Yard', text='A yard.')], style=dict(id='st', section='Style', name='Grey', text='Grey light.'), chapters=[dict(id='ch', title='', text='Tom runs.', parts=[])])
    old = sh(f'cat /data/data/{PKG}/files/stories/stories.json'); print('OLD', old[:300])
    put('files/stories/stories.json', json.dumps(dict(open='s1', stories=[s])).encode()); sh(f'am force-stop {PKG}'); start(); tap('Story'); time.sleep(2); shot('story'); print('STORY', names())
    [tap(b) for b in ('People', 'Who plays whom') if b in names()]
    for _ in range(4):
        if 'Choose a time period' in names(): break
        sh('input swipe 540 1300 540 700 300'); time.sleep(1)
    tap('Choose a time period'); time.sleep(1); shot('story-times'); tap('Victorian London'); time.sleep(2); sh('input swipe 540 1300 540 700 300'); time.sleep(1); shot('story-timed'); print('NOW', sh(f'cat /data/data/{PKG}/files/stories/stories.json')[:1500]); find('Another one')
def cleared(): return not any(n.startswith('Remove ') for n in names())
def clears():
    tap('Create'); time.sleep(1); tap('Who', last=True); tap('Anna', last=True); tap('What', last=True); tap('Dances'); time.sleep(1); shot('full'); assert 'Remove Dances' in names(), names()
    tap('Clear'); time.sleep(1); shot('cleared'); print('AFTER', names()); assert cleared(), names()
    tap('Undo'); time.sleep(1); shot('back-again'); assert 'Remove Dances' in names(), names()
def asks():
    sh(f'am force-stop {PKG}'); time.sleep(1)
    d = f'/data/data/{PKG}/shared_prefs/ReferenceToVideoFragmentPrefs.xml'; x = sh('cat ' + d); print('PREFS', x[:600])
    refs = '<string name="references">' + escape(json.dumps([dict(id='r1', file='r1.png', kind='IMAGE', name='Pic')])) + '</string>'
    import re
    x = re.sub(r'<string name="references">.*?</string>', '', x, flags=re.S)
    put('files/r2v_references/r1.png', face('orange')); put('shared_prefs/ReferenceToVideoFragmentPrefs.xml', x.replace('</map>', refs + '</map>').encode())
    start(); tap('Create'); time.sleep(1); shot('with-picture'); tap('Clear'); time.sleep(1); shot('asked'); find('Clear all?'); tap('Clear all'); time.sleep(1); shot('all-gone'); print('GONE', names()); assert cleared() and not any('Images 1/9' in n for n in names()), names()
def edits(): tap('Edit'); time.sleep(1); shot('edit')
def scene():
    film(); tap('Clear'); time.sleep(2); shot('scene-cleared'); assert 'Whole film' not in names() and cleared(), names()
    tap('Scene 2*'); time.sleep(2); assert 'Remove 1920s' in names(), names()
def lasts():
    tap('Create'); time.sleep(1); tap('Who', last=True); tap('Anna', last=True); tap('Where', last=True); time.sleep(1); y = mid(find('City at night'))[1]
    for _ in range(5):
        if 'Living room' in names(): break
        sh(f'input swipe 900 {y} 400 {y} 400'); time.sleep(1)
    tap('Living room'); time.sleep(1); all_of(); tap('Victorian London'); time.sleep(1); tap('What', last=True); tap('Dances'); time.sleep(1); shot('victorian')
    t = told(); shot('told'); print('TOLD', t[:3500]); back()
    tap('Generate'); time.sleep(8); l = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')][-1]; print('SENT', l[:4000]); assert 'is a period living room' in l and 'All of this happens in Victorian London' in l and 'modern' not in l, l
def job(): tap('Generate'); time.sleep(8); l = [l for l in open('/tmp/server.log').read().splitlines() if l.startswith('JOB')][-1]; print('SENT', l[:3000]); return l
def quiet():
    tap('Create'); time.sleep(1); tap('Who', last=True); tap('Anna', last=True); tap('What', last=True); tap('Dances'); time.sleep(1); l = job(); assert 'with relaxed, closed lips. <Subject 1> dances' in l and 'rustle of clothes' in l, l
def speaks_after():
    tap('Sounds', last=True); time.sleep(1); print('SOUNDS', names()); tap('Says hello'); time.sleep(1); shot('says'); l = job(); assert 'until the first spoken line. <Subject 1> dances' in l, l
def both(): [step(f) for f in (quiet, speaks_after)]
def log(): return open('/tmp/server.log').read().splitlines()
def h3(): return [l for l in log() if l.startswith('JOB') and 'subject_definitions' in l]
def asked(): return [l for l in log() if l.startswith('ASKED')]
def until(f, secs):
    end = time.time() + secs
    while time.time() < end and not f(): time.sleep(1)
    assert f(), 'not in time'
def full():
    tap('Create'); time.sleep(1); tap('Who', last=True); tap('Anna', last=True); tap('What', last=True); tap('Dances'); time.sleep(1); n = len(h3())
    tap('Generate'); shot('writing'); print('WRITING', names()); print('SERVICE', sh(f'dumpsys activity services {PKG} | grep -i foreground')[:600]); sh('input keyevent HOME'); time.sleep(1); sh('input keyevent SLEEP')
    until(lambda: len(h3()) > n, 40); l = h3()[-1]; print('SENT', l[:4000]); assert 'Copper pans' in l and 'which hand takes which object' in asked()[-1], asked()[-1]
    sh('input keyevent WAKEUP'); sh('wm dismiss-keyguard'); sh(f'am start -n {PKG}/.MainContainerActivity'); time.sleep(3); shot('back'); print('BACK', names()); print('SERVICE AFTER', sh(f'dumpsys activity services {PKG} | grep -i foreground')[:300])
def shown():
    [tap(b) for b in ('Source',) if b in names()]
    tap('What H3 will be told'); time.sleep(1); shot('told-full'); print('TOLD', names()); assert any('Copper pans' in x for x in names()); sh('input swipe 540 1900 540 700 300'); time.sleep(1); shot('told-more'); print('MORE', names()); find('Write it out again'); find('Write scenes out in full first')
def switched_off():
    a, n = len(asked()), len(h3()); tap('Write scenes out in full first'); time.sleep(1); shot('off'); back(); tap('Generate'); until(lambda: len(h3()) > n, 15); assert 'Copper pans' not in h3()[-1] and len(asked()) == a, h3()[-1]
    time.sleep(12); [tap(b) for b in ('Source',) if b in names()]; tap('What H3 will be told'); sh('input swipe 540 1900 540 700 300'); time.sleep(1); tap('Write scenes out in full first'); back(); n = len(h3()); tap('Generate'); until(lambda: len(h3()) > n, 15); assert 'Copper pans' in h3()[-1] and len(asked()) == a, h3()[-1]
def film_first():
    time.sleep(10); a = len(log()); film(); tap('Make the film'); time.sleep(1); shot('film-writing'); print('FILM', names()); until(lambda: any('FILM JOB' in l for l in log()[a:]), 60)
    time.sleep(3); kinds = [('ask' if l.startswith('ASKED') else 'h3') for l in log()[a:] if l.startswith('ASKED') or l.startswith('FILM JOB')]; print('ORDER', kinds); shot('film-made'); assert kinds[:2] == ['ask', 'ask'] and 'h3' == kinds[-1], kinds
    l = [l for l in log()[a:] if l.startswith('ASKED')]; print(l[-1][:3500]); assert any('carries straight on' in x for x in l) and 'Copper pans' in h3()[-1]
[step(f) for f in (full, shown, switched_off, film_first)]
print(sh('logcat -d -b crash | tail -80'))
print(open('/tmp/server.log').read()[-24000:])
SERVER.kill()
