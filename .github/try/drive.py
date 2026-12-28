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
    if time.time() - BEGAN > 640: print('SKIPPED', f.__name__); return
    try: f(); print('OK', f.__name__, int(time.time() - BEGAN), flush=True)
    except Exception: print('FAIL', f.__name__); traceback.print_exc()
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


PART = os.environ['PART']
def run(c): return subprocess.run(c, shell=True, capture_output=True, text=True)
CARDS = dict(people=[dict(id='a', name='Anna', sex='FEMALE')], cards=[dict(section='Scene', name='Cosy kitchen', key='4b84a6e6')])
def clip(path, tag, secs, hz):
    meta = " -movflags use_metadata_tags -metadata comfychair='" + json.dumps(tag) + "'" if tag else ''
    print(run(f"ffmpeg -y -loglevel error -f lavfi -i color=c=0xC8C8C8:s=480x864:r=24:d={secs} -f lavfi -i sine=f={hz}:d={secs}:r=44100 -pix_fmt yuv420p -c:a aac{meta} {path}").stderr)
# Clips sound at 1000 Hz, the music at 300 Hz
for i in range(4): clip(f'/tmp/c{i}.mp4', CARDS if i == 0 else None, 3, 1000)
run('ffmpeg -y -loglevel error -f lavfi -i sine=f=300:d=4:r=48000 -ac 1 /tmp/waltz.mp3'); adb('push', '/tmp/waltz.mp3', '/sdcard/Download/waltz.mp3')
open('/tmp/notes.mp3', 'w').write('not music at all'); adb('push', '/tmp/notes.mp3', '/sdcard/Download/broken.mp3')
if PART == 'a':
    for i in range(4): put(f'files/films/f1/c{i}.mp4', open(f'/tmp/c{i}.mp4', 'rb').read())
    put('files/films/films.json', json.dumps([dict(id='f1', name='Holiday', clips=[f'c{i}.mp4' for i in range(4)], updated=5, ends={'c2.mp4': 2000})]).encode())
open('/tmp/tale.txt', 'w').write('The Red Kite\n\nChapter 1: The Hill\n\nAnna ran up the hill with the red kite in her hands. Tom ran after her as fast as he could.\n\nChapter 2: Home\n\nThey came home to the kitchen, tired and hungry. Tommy put the kite on the table.\n'); adb('push', '/tmp/tale.txt', '/sdcard/Download/tale.txt')
start(); shot('start')
sh('content call --uri content://media --method scan_volume --arg external_primary')
print(sh('ls -la /sdcard/Download'), sh('content query --uri content://media/external/file --projection _display_name:mime_type')[-600:])
SHELF = False
def words(): return [__import__('html').unescape(s) for s, _ in nodes() if s]
def has(t): return any(s.startswith(t[:-1]) if t.endswith('*') else s == t for s in words())
def check(what, ok): print('CHECK', 'good' if ok else 'BAD', what, flush=True)
def wait(t, secs):
    end = time.time() + secs
    while time.time() < end:
        if any(s.startswith(t) for s in words()): return
        time.sleep(1)
    print('WAITED FOR', t, words()[:60]); raise KeyError(t)
import http.server, threading
SAID = []
class Bridge(http.server.BaseHTTPRequestHandler):
    def reply(self, kind, data): self.send_response(200); self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(data))); self.end_headers(); self.wfile.write(data)
    def do_GET(self): SAID.append(self.path); self.reply('application/json', json.dumps(dict(voices=[dict(voice_id='acted:rose', name='Rose (acted)'), dict(voice_id='bf_emma', name='Emma (UK female)')])).encode())
    def do_POST(self):
        d = json.loads(self.rfile.read(int(self.headers['Content-Length']))); SAID.append((self.path, d)); print('BRIDGE', self.path, d, flush=True)
        if self.path == '/v1/acted/prepare': return self.reply('application/json', b'{}')
        # The acted voice isn't ready the first time, so somebody else says it
        ready = d['voice_id'].startswith('acted') and any(x[0] == '/v1/acted/prepare' for x in SAID if isinstance(x, tuple))
        self.reply('audio/wav' if ready else 'audio/mpeg', open('/tmp/acted.wav' if ready else '/tmp/kokoro.mp3', 'rb').read())
    def log_message(self, *a): pass
run('ffmpeg -y -loglevel error -f lavfi -i sine=f=600:d=2:r=24000 -ac 1 /tmp/acted.wav; ffmpeg -y -loglevel error -f lavfi -i sine=f=700:d=2:r=24000 -ac 1 /tmp/kokoro.mp3')
threading.Thread(target=http.server.ThreadingHTTPServer(('0.0.0.0', 8881), Bridge).serve_forever, daemon=True).start()
def narrator(voice):
    seen('Add a narrator'); tap('Add a narrator'); time.sleep(1.5); shot('narrator')
    if has('Find my voices'):
        tap('Voice Bridge address'); sh('input text nowhere.invalid'); back(); tap('Find my voices'); time.sleep(4); check('says when it does not answer', has("Voice Bridge doesn't answer*")); shot('no-answer')
        x, y = mid(find('nowhere.invalid')); sh(f'input tap {x} {y}'); sh('input keyevent KEYCODE_MOVE_END'); [sh('input keyevent ' + ' '.join(['67'] * 15)) for _ in range(2)]; sh('input text http://10.0.2.2:8881/'); back(); tap('Find my voices'); time.sleep(2)
    tap('Choose a voice'); shot('voices'); tap(voice); time.sleep(1); tap('Hear the voice'); time.sleep(4); shot('heard'); print(words()); check('the voice was heard', any(isinstance(x, tuple) and x[0] == '/v1/tts' for x in SAID))
def films(): tap('Gallery'); time.sleep(2); tap('Films'); time.sleep(1.5); tap('Holiday'); time.sleep(1.5); shot('film')
def pull(path, to='/tmp/film.mp4'): adb('pull', f'/data/data/{PKG}/{path}', to); return to
def length(f): return float(run(f'ffprobe -v error -show_entries format=duration -of csv=p=0 {f}').stdout or 0)
def light(f, at):
    run(f'rm -f /tmp/px.png; ffmpeg -y -loglevel error -ss {at} -i {f} -frames:v 1 /tmp/px.png')
    return round(sum(Image.open('/tmp/px.png').convert('L').resize((1, 1), Image.BOX).getpixel((0, 0)) for _ in [0]))
def loud(f, at, hz, secs=.4):
    r = run(f'ffmpeg -ss {at} -t {secs} -i {f} -af "bandpass=f={hz}:width_type=h:w=60,bandpass=f={hz}:width_type=h:w=60,volumedetect" -f null -').stderr; m = re.search(r'mean_volume: ([-\d.]+)', r); return float(m[1]) if m else -99
def strip(f, name):
    run(f'ffmpeg -y -loglevel error -i {f} -vf fps=2,scale=90:-1,tile=12x4 -frames:v 1 /tmp/strip.png'); Image.open('/tmp/strip.png').save(f'/tmp/shots/{n:02d}-zz-{name}.png')
def touches(): return json.loads(sh(f'cat /data/data/{PKG}/files/finishing/finishing.json') or '{}')
def write(label, *lines):
    tap(label)
    for i, l in enumerate(lines):
        if i: sh('input keyevent ENTER')
        sh('input text ' + l.replace(' ', '%s'))
    time.sleep(.5); back()
def seen(t):
    for _ in range(4):
        if has(t): return
        sh('input swipe 540 1700 540 1000 400'); time.sleep(.8)
def music(name):
    seen('Choose music'); tap('Choose music'); time.sleep(3); shot('picker'); print(words())
    if not has(name): tap('Show roots'); time.sleep(1); shot('roots'); print(words()); tap('Downloads', last=True); time.sleep(2); shot('downloads'); print(words())
    try: tap(name); time.sleep(3)
    except KeyError: back(); back(); raise
def joined():
    time.sleep(2)
    wait('Watch the film', 200); time.sleep(1)

def plain():
    films(); check('Finishing touches offered', has('Finishing touches')); tap('Join and save video'); joined(); f = pull('cache/films_export/film.mp4', '/tmp/plain.mp4'); print('LEN', length(f)); check('plain film as before', abs(length(f) - 11) < .3 and light(f, .1) > 150)
def fill():
    tap('Finishing touches'); time.sleep(1.5); shot('touches'); print(words()); check('its name offered', has('Holiday')); check('cast offered', has("Put in who's in it"))
    write('Title at the start', 'Our Holiday', 'A film by us'); shot('titled')
    seen("Put in who's in it"); tap("Put in who's in it"); shot('cast'); print(words()); check('the cast is in', any('Starring' in w and 'Anna' in w for w in words()))
    seen('Fades between scenes'); tap('Fades between scenes', last=True); shot('fades')
    music('broken.mp3'); check('a broken file is refused', has('Choose music')); music('waltz.mp3'); check('music is in', has('waltz')); seen('Done'); shot('music'); tap('Done'); time.sleep(1); shot('after'); t = touches(); print(t)
    check('kept', t['f1']['title'] == 'Our Holiday\nA film by us' and t['f1']['fades'] and t['f1']['musicName'] == 'waltz'); print(sh(f'ls -la /data/data/{PKG}/files/finishing')); check('only the music used is kept', sh(f'ls /data/data/{PKG}/files/finishing').count('.audio') == 1)
def narrated():
    tap('Finishing touches'); time.sleep(1.5); narrator('Rose*'); check('prepared first', any(isinstance(x, tuple) and x[0] == '/v1/acted/prepare' for x in SAID)); check('nothing else is wrong', not has("That voice isn't*"))
    fields = [b for s, b in nodes() if s == 'Says nothing here']; print(fields); x, y = mid(fields[0]); sh(f'input tap {x} {y}'); time.sleep(.6); sh('input text It%sbegan%swith%srain.'); back(); time.sleep(.5); shot('line'); check('counted', has('Time for about*'))
    seen('Done'); tap('Done', last=True); time.sleep(1); shot('chosen'); check('shown on the page', has('Rose (acted), 1 line')); seen('Done'); tap('Done', last=True); time.sleep(2); t = touches()['f1']; print(t); check('kept with the film', t['voice'] == 'acted:rose' and t['lines'].get('c0.mp4') == 'It began with rain.')
def finished():
    check('to be joined again', not has('Watch the film')); tap('Join and save video'); time.sleep(3); shot('joining'); joined(); shot('joined'); f = pull('cache/films_export/film.mp4'); strip(f, 'film')
    print('LEN', length(f)); check('as long as it should be', abs(length(f) - 17.9) < .4); print([x for x in SAID])
    v = {t: loud(f, t, 600) for t in (1, 3.4, 4.2, 5.4, 6.4, 9)}; c = {t: loud(f, t, 1000) for t in (4.5, 8)}; m = {t: loud(f, t, 300) for t in (2.5, 4.5, 8)}; print('VOICE', v, 'CLIPS', c, 'MUSIC', m)
    check('the narrator talks over the first clip only', v[4.2] > -30 and v[5.4] > -30 and v[1] < -50 and v[6.4] < -45 and v[9] < -45); check('the clip goes quieter', 6 < c[8] - c[4.5] < 12); check('the music too', 2 < m[8] - m[4.5] < 7)
def nowhere():
    tap('Finishing touches'); time.sleep(1); seen('Rose (acted)*'); tap('Rose (acted)*'); time.sleep(2); x, y = mid(find('It began with rain.')); sh(f'input tap {x} {y}'); sh('input keyevent KEYCODE_MOVE_END'); sh('input text %sAgain.'); back(); 
    global SAID; put('shared_prefs/NarratorPrefs.xml', b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"address\">http://10.0.2.2:9/v1</string></map>")
    seen('Done'); tap('Done', last=True); time.sleep(1); seen('Done'); tap('Done', last=True); time.sleep(1); sh(f'am force-stop {PKG}'); start(); films(); tap('Join and save video'); time.sleep(3); shot('laptop-off'); time.sleep(6); check('no film without its narrator', not has('Watch the film') and has('Join and save video'))
def off(): tap('Finishing touches'); time.sleep(1); seen('Take the music out'); shot('louder'); tap('Take the music out'); check('taken out', has('Choose music')); seen('Done'); tap('Done'); time.sleep(1); print(touches()); check('its file is gone', '.audio' not in sh(f'ls /data/data/{PKG}/files/finishing'))
def gone(): tap('Delete'); time.sleep(1); tap('Delete', last=True); time.sleep(2); print(touches()); check('touches go with the film', 'f1' not in touches())

def board():
    tap('Create'); tap('Storyboard'); tap('Anna', last=True); tap('Where', last=True); tap('Cosy kitchen'); tap('What', last=True); tap('Dances'); tap('Next scene'); time.sleep(1); tap('What', last=True)
    for _ in range(2): sh('input swipe 900 1960 300 1960 500'); time.sleep(.6)
    tap('Waves hello'); shot('two-scenes')
def board_touches():
    tap('Finishing touches'); time.sleep(1.5); shot('touches'); write('Title at the start', 'Kitchen'); seen("Put in who's in it"); tap("Put in who's in it"); seen('Fades between scenes'); tap('Fades between scenes', last=True); music('waltz.mp3'); seen('Done'); shot('filled'); tap('Done'); time.sleep(1); print(touches()); shot('row')
def board_film():
    tap('Make the film'); wait('Watch the film', 150); shot('made'); print(sh(f'ls -la /data/data/{PKG}/files/storyboards')); name = sh(f'ls /data/data/{PKG}/files/storyboards | grep film_').split()[0]; f = pull('files/storyboards/' + name); strip(f, 'board'); d = length(f); print('LEN', d); check('title and credits are in', d > 3.5 + 3.4 + 8); check('music under it', loud(f, 1, 300) > -45); print('LIGHT', [light(f, t / 2) for t in range(1, int(d * 2))])
def board_again():
    tap('Finishing touches'); time.sleep(1); seen('Take the music out'); tap('Take the music out'); seen('Done'); tap('Done'); time.sleep(1); shot('again'); check('to be put together again', has('Put the film together')); tap('Put the film together'); wait('Watch the film', 150); name = sh(f'ls /data/data/{PKG}/files/storyboards | grep film_').split()[0]; f = pull('files/storyboards/' + name); check('music is gone', loud(f, 1, 300) < -60)
def story():
    tap('Story'); time.sleep(1); tap('Open a .txt'); time.sleep(3); tap('tale.txt'); time.sleep(3); tap('Read my story'); wait('Drag your people', 40); time.sleep(1); tap('Choose how long*'); time.sleep(1.5); tap('As long as it needs'); time.sleep(.6); tap('Lay out the scenes'); wait('Make the film', 60); time.sleep(3); shot('scenes'); print(words())
def story_film():
    tap('Finishing touches'); time.sleep(1.5); shot('story-touches'); print(words()); tap('The Red Kite', last=True); seen('Fades between scenes'); tap('Fades between scenes', last=True); narrator('Emma*'); seen('Write it for me'); tap('Write it for me'); time.sleep(2); shot('writing'); check('writing', has('Writing what*')); end = time.time() + 60
    while time.time() < end and not has('It was line 1*'): time.sleep(2)
    shot('written'); print(words()); check('written', has('It was line 1*')); print([l[:3500] for l in open('/tmp/server.log') if 'ASKED' in l and 'narrator' in l]); seen('Done'); tap('Done', last=True); time.sleep(1); seen('Done'); shot('page'); tap('Done', last=True); time.sleep(1); print(touches())
    tap('Make the film*'); wait('Join the chapters', 200); shot('to-join'); print(words()); tap('Join the chapters*'); wait('Watch the whole', 150); shot('whole'); name = sh(f'ls /data/data/{PKG}/files/stories | grep film_').split()[0]; f = pull('files/stories/' + name); strip(f, 'story'); print('LEN', length(f)); check('title on black', 2 < light(f, 1.7) < 60); print('VOICE', {t / 2: loud(f, t / 2, 700) for t in range(1, 19)})
    check('the narrator talks over both', sum(loud(f, t, 700) > -30 for t in (4.4, 7.4)) == 2)
def fr():
    sh(f'cmd locale set-app-locales {PKG} --locales de'); time.sleep(3); shot('de')
ALL = dict(a=[plain, fill, narrated, finished, nowhere, off, gone], b=[board, board_touches, board_film, board_again], c=[story, story_film])
for f in ALL[PART]: step(f)
print(sh('logcat -d -b crash | tail -80')); print(sh('logcat -d | grep -E "FilmJoiner|FinishStorage|ExportException|Transformer" | tail -40'))
SERVER.kill()
