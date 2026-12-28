"""A stand-in ComfyUI: lists every node of the app's workflows, takes jobs and finishes them after a moment."""
import asyncio, glob, json, os, re, sys, time, uuid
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
info['MiniMaxH3AddGuide'] = dict(input=dict(required=dict(positive=['CONDITIONING'], latent=['LATENT'], frame_idx=['INT', {}]), optional={}), output=['CONDITIONING'], name='MiniMaxH3AddGuide')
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
import subprocess
made = 0
async def film(pid, g):
    """A storyboard's job: its clips turn up one after another, as on a real server"""
    global made
    saves = sorted((v['inputs']['filename_prefix'], n) for n, v in g.items() if v['class_type'] == 'SaveVideo')
    out = {}; order = sorted((p, n) for p, n in saves if 'scene_ends' not in p); order.sort(key=lambda x: x[1])
    fail = os.path.exists('/tmp/failnext')
    for i, (prefix, n) in enumerate(order):
        await asyncio.sleep(7)
        if pid not in pending: return
        if fail and i == len(order) - 1:
            os.remove('/tmp/failnext'); pending.remove(pid)
            history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='error', completed=False, messages=[['execution_error', dict(exception_message='CUDA out of memory (pretend)')]])); return
        take = prefix.split('_')[-1]; made += 1
        for p, secs in ((prefix, 3), ('comfychair_scene_ends/' + take, 1)):
            f = f'/tmp/out/{p}_00001_.mp4'; os.makedirs(os.path.dirname(f), exist_ok=True)
            subprocess.run(f"ffmpeg -y -loglevel error -f lavfi -i color=c={['teal','orange','purple','olive','maroon','navy'][made % 6]}:s=480x864:r=48:d={secs} -f lavfi -i sine=f={300 + made * 100}:d={secs} -pix_fmt yuv420p -c:a aac {f}", shell=True)
        out[n] = dict(images=[dict(filename=prefix + '_00001_.mp4', subfolder='', type='output')], animated=[True]); print('MADE', prefix, flush=True)
    looks(g, await asyncio.sleep(5))
    if pid not in pending: return
    pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='success', completed=True, messages=[]))
asked = 0
def looks(g, _=None):
    """Answers the checks: the second and third asked about have gone wrong, all later ones are fine"""
    global asked
    for n, v in g.items():
        if v['class_type'] != 'SaveText' or 'comfychair_checks' not in v['inputs']['filename_prefix']: continue
        q = g[v['inputs']['text'][0]]['inputs']; asked += 1; print('ASKED', asked, sorted(q), q['prompt'], flush=True)
        points = re.findall(r'^(\d+)\. (.*)$', q['prompt'], re.M); answer = []
        for i, p in points:
            bad = (asked == 2 and ('can be seen' in p or 'laugh' in p.lower() or 'wave' in p.lower())) or (asked == 3 and 'Every body' in p)
            answer.append(f"{i} | " + ('NO - The room is empty, only a table and a window can be seen.' if bad and asked == 2 else 'A third arm shows up by the table for a moment. | NO' if bad else 'It is there the whole time. | YES'))
        f = '/tmp/out/' + v['inputs']['filename_prefix'] + '_00001.txt'; os.makedirs(os.path.dirname(f), exist_ok=True); open(f, 'w').write('\n'.join(answer))
def tell(g):
    lost = [(n, k, v) for n, d in g.items() for k, v in d['inputs'].items() if isinstance(v, list) and len(v) == 2 and isinstance(v[1], int) and str(v[0]) not in g]
    print('FILM JOB nodes', len(g), 'lost links', lost)
    for n, d in g.items():
        if d['class_type'] in ('MiniMaxH3ReferenceToVideo', 'MiniMaxH3AddGuide', 'ImageFromBatch', 'TrimAudioDuration', 'LoadAudio', 'ImageBatch', 'LoadVideo', 'GetVideoComponents', 'SaveVideo', 'UNETLoader', 'CLIPLoader', 'LoadImage', 'BasicGuider', 'CreateVideo', 'RandomNoise'): print('  ', n, d['class_type'], json.dumps(d['inputs']))
async def finish(pid, g):
    if any('ComfyChair_scene_' in str(v['inputs'].get('filename_prefix')) for v in g.values()): tell(g); return await film(pid, g)
    await asyncio.sleep(4); looks(g); pending.remove(pid)
    out = {n: dict(images=[dict(filename='clip.mp4', subfolder='', type='output')], animated=[True]) for n, v in g.items() if v['class_type'] in ('SaveVideo', 'SaveImage')}
    history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='success', completed=True, messages=[]))
    for s in socks:
        for t, d in (('executing', dict(node=None, prompt_id=pid)), ('execution_success', dict(prompt_id=pid)), ('status', dict(status=dict(exec_info=dict(queue_remaining=0))))):
            try: await s.send_json(dict(type=t, data=d))
            except Exception: pass
async def prompt(r):
    b = await r.json(); pid = str(uuid.uuid4()); g = b['prompt']
    if os.path.exists('/tmp/refuse') and any(v['class_type'] == 'TextGenerateV2' for v in g.values()):
        print('REFUSED', flush=True); return web.json_response(dict(error=dict(message='Prompt outputs failed validation'), node_errors={}), status=400)
    pending.append(pid)
    asyncio.create_task(finish(pid, g))
    return web.json_response(dict(prompt_id=pid, number=1, node_errors={}))
async def ws(r):
    w = web.WebSocketResponse(); await w.prepare(r); socks.append(w)
    await w.send_json(dict(type='status', data=dict(status=dict(exec_info=dict(queue_remaining=0)), sid='x')))
    async for m in w: pass
    socks.remove(w); return w
async def upload(r):
    d = await r.post(); f = d.get('image'); os.makedirs('/tmp/up', exist_ok=True); open('/tmp/up/' + f.filename, 'wb').write(f.file.read()); print('UPLOAD', f.filename, flush=True)
    return web.json_response(dict(name=f.filename, subfolder='', type='input'))
async def view(r):
    q = r.query; print('VIEW', dict(q), flush=True)
    if q.get('subfolder') == 'comfychair_photo': return web.Response(text='Red wool coat | wears a long red wool coat with black buttons.')
    if q.get('subfolder') == 'comfychair_checks':
        f = '/tmp/out/comfychair_checks/' + q['filename']; return web.FileResponse(f) if os.path.exists(f) else web.Response(status=404)
    if q['filename'].endswith('.txt'): return web.Response(text=NOTES)
    f = '/tmp/out/' + (q.get('subfolder', '') + '/' if q.get('subfolder') else '') + q['filename']
    if 'scene' in f: return web.FileResponse(f) if os.path.exists(f) else web.Response(status=404)
    return web.FileResponse('/tmp/clip.mp4')
J = web.json_response
async def stop(r): print('INTERRUPT', await r.text(), flush=True); pending.clear(); return J({})
app = web.Application(client_max_size=10**9)
async def one(r): c = r.match_info['c']; return J({c: info[c]} if c in info else {})
app.add_routes([web.get('/ws', ws), web.post('/prompt', prompt), web.post('/upload/image', upload), web.get('/view', view), web.head('/view', view) if False else web.get('/view2', view),
    web.get('/object_info', lambda r: _j(info)), web.get('/object_info/{c}', one), web.get('/history', lambda r: _j(history)),
    web.get('/history/{p}', lambda r: _j({k: v for k, v in history.items() if k == r.match_info['p']})),
    web.get('/queue', lambda r: _j(dict(queue_running=[[1, p, {}, {}, []] for p in pending], queue_pending=[]))), web.post('/queue', lambda r: _j({})), web.post('/interrupt', stop), web.post('/history', lambda r: _j({})), web.post('/free', lambda r: _j({})),
    web.get('/prompt', lambda r: _j(dict(exec_info=dict(queue_remaining=len(pending))))),
    web.get('/system_stats', lambda r: _j(dict(system=dict(os='posix', comfyui_version='0.9', python_version='3.13', ram_total=1, ram_free=1), devices=[dict(name='x', type='cuda', index=0, vram_total=24, vram_free=20, torch_vram_total=1, torch_vram_free=1)])))])
async def _j(d): return J(d)
web.run_app(app, port=8188, print=None)
