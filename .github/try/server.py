"""A stand-in ComfyUI: lists every node of the app's workflows, takes jobs and finishes them after a moment."""
import asyncio, glob, json, os, sys, time, uuid
from aiohttp import web, WSMsgType
NODES = {}
def seen(o):
    if isinstance(o, dict):
        if 'class_type' in o:
            n = NODES.setdefault(o['class_type'], {})
            for k, v in (o.get('inputs') or {}).items():
                if isinstance(v, str): n.setdefault(k, set()).add('model.safetensors' if '{{' in v else v)
        for v in o.values(): seen(v)
    elif isinstance(o, list):
        for v in o: seen(v)
for f in glob.glob('app/src/main/res/raw/*.json'):
    try: seen(json.load(open(f)))
    except Exception as e: print('raw', f, e)
info = {c: dict(input=dict(required={k: [sorted(v), {}] for k, v in i.items()}, optional={}), output=[], output_name=[], name=c, display_name=c, category='') for c, i in NODES.items()}
for c, k in (('CLIPLoader', 'clip_name'), ('VAELoader', 'vae_name'), ('UNETLoader', 'unet_name'), ('CheckpointLoaderSimple', 'ckpt_name'), ('LoraLoaderModelOnly', 'lora_name')):
    info.setdefault(c, dict(input=dict(required={}, optional={}), output=[], name=c))['input']['required'].setdefault(k, [['model.safetensors'], {}])
info['CLIPLoader']['input']['required']['clip_name'][0].append('qwen3.5_9b_w4a8_gptq.safetensors')
info['LoadVideo'] = dict(input=dict(required=dict(file=[['one.mp4', 'two.mp4', 'three.mp4'], {}]), optional={}), output=['VIDEO'], name='LoadVideo')
info['TextGenerateV2'] = dict(input=dict(required=dict(clip=['CLIP'], prompt=['STRING', {}]), optional={"videos": ['COMFY_AUTOGROW_V3', {}]}), output=['STRING'], name='TextGenerateV2')
NOTES = """PERSON | woman | Woman in red | with a red coat and long dark hair
PERSON | man | Man in hat | with a grey hat
PLACE | Train platform | A foggy train platform at night
ACTION | Woman in red | Runs along | runs along the platform
ACTION | Woman in red, Man in hat | They hug | hug each other
CAMERA | Slow push | The camera slowly pushes in
LIGHT | Lamps | Warm lamps through fog
STYLE | Old film | Grainy 1940s film
SOUND | Steam | Hissing steam and footsteps"""
history, pending, socks = {}, [], []
def save(name, g, extra):
    import subprocess
    t = dict(extra or {}); t['prompt'] = g
    if name.endswith('.png'):
        from PIL import Image, PngImagePlugin
        i = PngImagePlugin.PngInfo(); [i.add_text(k, json.dumps(v)) for k, v in t.items()]
        Image.new('RGB', (320, 240), 'olive').save('/tmp/out/' + name, pnginfo=i)
    else:
        a = ['ffmpeg', '-y', '-loglevel', 'error', '-i', '/tmp/clip.mp4', '-c', 'copy', '-movflags', 'use_metadata_tags' + ('' if 'late' in name else '+faststart')]
        for k, v in t.items(): a += ['-metadata', k + '=' + json.dumps(v)]
        subprocess.run(a + ['/tmp/out/' + name])
os.makedirs('/tmp/out', exist_ok=True)
import hashlib
def ref(p): return 'r2v_ref_' + hashlib.sha256(open(p, 'rb').read()).digest()[:16].hex() + '.png'
def old(name, pics, text):
    g = {'1': dict(class_type='MiniMaxH3ReferenceToVideo', inputs=dict(prompt=text))}
    for i, p in enumerate(pics): g[str(10 + i)] = dict(class_type='LoadImage', inputs=dict(image=p))
    save(name, g, None)
A, B = ref('/tmp/anna.png'), ref('/tmp/ben.png')
KITCHEN = 'The setting is a cosy kitchen in the morning, with wooden worktops, plants on the windowsill and steam rising from a kettle.'
old('old_1.mp4', [A], '<Subject 1> is the woman shown in <Picture 1>. ' + KITCHEN)
old('old_late_2.mp4', [B], '<Subject 1> is the man shown in <Picture 1>. The setting is an empty sandy beach at sunset, gentle waves rolling in under an orange and pink sky.')
old('ComfyChair-still_00001_.png', [A, B], '<Subject 1> is the woman shown in <Picture 1>. <Subject 2> is the man shown in <Picture 2>. <Subject 1> and <Subject 2> step towards each other and share a long, warm hug.')
old('stranger.mp4', ['x.png'], 'A woman walks along a pier')
from PIL import Image as _I
_I.new('RGB', (300, 300), 'gray').save('/tmp/out/plain.png')
made = [0]
for i, n in enumerate(['plain.png', 'stranger.mp4', 'ComfyChair-still_00001_.png', 'old_late_2.mp4', 'old_1.mp4']): os.utime('/tmp/out/' + n, (time.time() - 86400 * (i + 1),) * 2)
async def finish(pid, g, extra):
    await asyncio.sleep(4); pending.remove(pid); made[0] += 1
    name = f'ComfyChair_video_{made[0]:05d}_.mp4'; save(name, g, extra.get('extra_pnginfo'))
    out = {n: dict(images=[dict(filename=name, subfolder='', type='output')], animated=[True]) for n, v in g.items() if v['class_type'] in ('SaveVideo', 'SaveImage')}
    history[pid] = dict(prompt=[1, pid, g, extra, []], outputs=out, status=dict(status_str='success', completed=True, messages=[['execution_success', dict(timestamp=int(time.time()*1000))]]))
    for s in socks:
        for t, d in (('executing', dict(node=None, prompt_id=pid)), ('execution_success', dict(prompt_id=pid)), ('status', dict(status=dict(exec_info=dict(queue_remaining=0))))):
            try: await s.send_json(dict(type=t, data=d))
            except Exception: pass
async def prompt(r):
    b = await r.json(); pid = str(uuid.uuid4()); g = b['prompt']; pending.append(pid)
    print('USES', [v['inputs'].get('image') or v['inputs'].get('file') for v in g.values() if v['class_type'] in ('LoadImage', 'LoadVideo')], flush=True); print('EXTRA', json.dumps(b.get('extra_data')), sorted({v['class_type'] for v in g.values()}), flush=True); asyncio.create_task(finish(pid, g, b.get('extra_data') or {}))
    return web.json_response(dict(prompt_id=pid, number=1, node_errors={}))
HIDE = [0]
async def kill(r): os.remove('/tmp/out/' + r.query['f']); return web.Response(text='ok')
async def hide(r): HIDE[0] = int(r.query['on']); return web.Response(text='ok')
async def ws(r):
    w = web.WebSocketResponse(); await w.prepare(r); socks.append(w)
    await w.send_json(dict(type='status', data=dict(status=dict(exec_info=dict(queue_remaining=0)), sid='x')))
    async for m in w: pass
    socks.remove(w); return w
async def upload(r):
    d = await r.post(); f = d.get('image'); print('UPLOAD', f.filename, flush=True)
    return web.json_response(dict(name=f.filename, subfolder='', type='input'))
async def view(r):
    q = r.query; print('VIEW', q.get('filename'), q.get('type'), r.headers.get('Range'), flush=True)
    if q.get('subfolder') == 'comfychair_photo': return web.Response(text='Red wool coat | wears a long red wool coat with black buttons.')
    if q['filename'].endswith('.txt'): return web.Response(text=NOTES)
    p = '/tmp/out/' + q['filename']; return web.FileResponse(p if os.path.exists(p) else '/tmp/clip.mp4')
J = web.json_response
app = web.Application(client_max_size=10**9)
async def one(r): c = r.match_info['c']; return J({c: info[c]} if c in info else {})
app.add_routes([web.get('/ws', ws), web.get('/internal/files/output', lambda r: _j([] if HIDE[0] else [f + ' [output]' for f in sorted(os.listdir('/tmp/out'), key=lambda f: -os.path.getmtime('/tmp/out/' + f))])), web.post('/prompt', prompt), web.post('/upload/image', upload), web.get('/view', view), web.head('/view', view) if False else web.get('/view2', view),
    web.get('/object_info', lambda r: _j(info)), web.get('/object_info/{c}', one), web.get('/history', lambda r: _j(history)),
    web.get('/history/{p}', lambda r: _j({k: v for k, v in history.items() if k == r.match_info['p']})),
    web.get('/queue', lambda r: _j(dict(queue_running=[[1, p, {}, {}, []] for p in pending], queue_pending=[]))), web.post('/queue', lambda r: _j({})), web.post('/interrupt', lambda r: _j({})), web.post('/history', lambda r: _j({})), web.post('/free', lambda r: _j({})),
    web.get('/kill', kill), web.get('/hide', hide), web.get('/prompt', lambda r: _j(dict(exec_info=dict(queue_remaining=len(pending))))),
    web.get('/system_stats', lambda r: _j(dict(system=dict(os='posix', comfyui_version='0.9', python_version='3.13', ram_total=1, ram_free=1), devices=[dict(name='x', type='cuda', index=0, vram_total=24, vram_free=20, torch_vram_total=1, torch_vram_free=1)])))])
async def _j(d): return J(d)
web.run_app(app, port=8188, print=None)
