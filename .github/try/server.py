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
LORAS = ['h3/film_grain.safetensors', 'h3/slow_walk.safetensors', 'h3/neon_night.safetensors', 'MiniMax_H3_zoom.safetensors', 'mystery.safetensors', 'myface.safetensors', 'SDXL/ink_lines.safetensors', 'SDXL/speed_4step.safetensors', 'SDXL/styles/oil_paint.safetensors', 'SDXL/styles/ink_wash.safetensors', 'pony/soft_light.safetensors', 'wan2.2_fast.safetensors']
info['LoraLoaderModelOnly']['input']['required']['lora_name'] = [LORAS, {}]
META = {'myface.safetensors': dict(ss_base_model_version='sdxl_base_v1-0')}
async def meta(r):
    f = r.query['filename']; print('META', f, flush=True)
    return web.json_response(META[f]) if f in META else web.Response(status=404)
info['CLIPLoader']['input']['required']['clip_name'][0].append('qwen3.5_9b_w4a8_gptq.safetensors')
info['LoadVideo'] = dict(input=dict(required=dict(file=[['one.mp4', 'two.mp4', 'three.mp4'], {}]), optional={}), output=['VIDEO'], name='LoadVideo')
info['TextGenerateV2'] = dict(input=dict(required=dict(clip=['CLIP'], prompt=['STRING', {}]), optional={"videos": ['COMFY_AUTOGROW_V3', {}]}), output=['STRING'], name='TextGenerateV2')
info['MiniMaxH3AddGuide'] = dict(input=dict(required=dict(positive=['CONDITIONING'], latent=['LATENT'], frame_idx=['INT', {}]), optional={}), output=['CONDITIONING'], name='MiniMaxH3AddGuide')
info['LatentUpscaleModelLoader'] = dict(input=dict(required=dict(model_name=[['ltx.safetensors', 'minimax_h3_latent_upscaler_3d.safetensors'], {}])), output=['X'], name='LatentUpscaleModelLoader')
info['MiniMaxH3LatentUpscaleWithModel'] = dict(input=dict(required=dict(model=['X'], samples=['LATENT'], width=['INT', {}], height=['INT', {}])), output=['LATENT'], name='MiniMaxH3LatentUpscaleWithModel')
CAST = """TITLE | The Red Kite
STYLE | Summer film | Bright warm colours and soft sunlight, in the present day.
PERSON | Anna | woman | Annie, the girl | freckles and long red hair | a yellow summer dress and white trainers
PERSON | Tom | boy | the boy | about nine, messy blond hair | a striped T-shirt and shorts
PERSON | Tommy | boy | - | blond | -
PERSON | Rex | dog | - | a big shaggy sheepdog | -
PLACE | Hill | A grassy green hill under a wide blue sky, with a village far below.
PLACE | Kitchen | A small farmhouse kitchen with a wooden table."""
ANSWERS = {}
def answer(q):
    """What the model would say: the cast, or a scene for every two sentences"""
    if os.path.exists('/tmp/badanswer'): os.remove('/tmp/badanswer'); return "I'm sorry, I can't do that."
    if 'WHAT THE WRITER WANTS CHANGED' in q: return 'WHERE | START\nPLAN | Cake.\nTITLE | The Funny Bank Job\n\nBen slid into the bank on a banana skin.\n\n"I sat on a cake," said Ben.'
    if 'to be made into a film of' in q: print('WRITE ASKED', q[:900], flush=True); return "THE BANK JOB\n\nPLAN | Gold | The door sticks | A cake\n\n" + ('Ben pushed the heavy door of the bank with his shoulder. "Nobody move!" he shouted. Tom dropped the lamp and it rolled over the floor to the feet of the clerk.\n\n' * 4) + '**The End**'
    if 'FILM THIS PART' not in q: return CAST
    part = q.split('FILM THIS PART OF THE STORY\n')[1].split('\n\nFilm every')[0].split('\n\nChoose only')[0].split('\n\nTell it')[0]
    want = re.search(r'in exactly (\d+) scene', q); count = int(want.group(1)) + 1 if want else 0
    said = re.findall(r'[^.!?]+[.!?]', part.replace('\n', ' ')); out = []
    place = 'Kitchen' if 'kitchen' in part else 'Hill'
    while count and len(said) < count * 2: said = said + said
    for i in range(0, count * 2 if count else min(len(said), 6), 2):
        a, b = said[i].strip(' "'), (said[i + 1:i + 2] or [''])[0].strip(' "')
        out.append(f"SCENE | {a[:40]}\nWHO | Anna, the boy, Rex\nPLACE | {place}\nACTION | Anna | looks at Tom and points at cloud {i}; the boy | runs around Anna {i + 2} times" + (f"\nSAYS | Tom | {b}" if b else '') + "\nCAMERA | Wide shot | The camera follows Anna slowly.\nLIGHT | Sun | Bright midday sun.\nSOUND | Wind | Wind in the grass and a barking dog.")
    return '\n\n'.join(out)
NOTES = """PERSON | woman | Woman in red | with a red coat and long dark hair
PERSON | man | Man in hat | with a grey hat
PLACE | Train platform | A foggy train platform at night
ACTION | Woman in red | Runs along | runs along the platform
ACTION | Woman in red, Man in hat | They hug | hug each other
CAMERA | Slow push | The camera slowly pushes in
LIGHT | Lamps | Warm lamps through fog
STYLE | Old film | Grainy 1940s film
SOUND | Steam | Hissing steam and footsteps"""
DETAILS = '''SCENE | A tiled kitchen with a worn wooden table in the foreground. Copper pans hang on the wall behind it.
ACTION | <Subject 1> stands left of the table in a blue jumper and <Subject 2> stands right of it in a grey shirt. They step towards each other and hug, her chin resting on his shoulder.
CAMERA | A medium shot at eye level. The camera pushes in slowly.
LIGHT | Soft morning light falls from a window on the left. The shadows are pale.
STYLE | A realistic picture with muted warm colours.
SOUND | A kettle ticks as it cools. Clothes rustle softly.'''
history, pending, socks = (json.load(open('/tmp/jobs.json')) if os.path.exists('/tmp/jobs.json') else {}), [], []
import subprocess, art
made = 0
turn, graphs = asyncio.Lock(), {}
async def say(t, **d):
    for s in socks:
        try: await s.send_json(dict(type=t, data=d))
        except Exception: pass
async def work(pid, g, scene):
    """What a real server says while it makes a clip: ten steps of 1.2 s, and a bit before and after"""
    kinds = [next((n for n, v in g.items() if n.startswith(scene) and v['class_type'].startswith(k)), None) for k in ('RandomNoise', 'SamplerCustomAdvanced', 'VAEDecode')]
    print('WORK', scene, kinds, flush=True)
    for n in filter(None, kinds):
        if pid not in pending: return
        await say('executing', node=n, display_node=n, prompt_id=pid)
        if n == kinds[1]:
            for i in range(1, 11): await asyncio.sleep(1.2); await say('progress', value=i, max=10, prompt_id=pid, node=n)
        else: await asyncio.sleep(1)
async def film(pid, g):
    async with turn: await film_now(pid, g)
async def film_now(pid, g):
    """A storyboard's job: its clips turn up one after another, as on a real server"""
    global made
    saves = sorted((v['inputs']['filename_prefix'], n) for n, v in g.items() if v['class_type'] == 'SaveVideo')
    out = {}; order = sorted((p, n) for p, n in saves if 'scene_ends' not in p); order.sort(key=lambda x: x[1])
    fail = os.path.exists('/tmp/failnext')
    for i, (prefix, n) in enumerate(order):
        await work(pid, g, n.split('_')[0] + '_')
        if pid not in pending: return
        if fail and i == len(order) - 1:
            os.remove('/tmp/failnext'); pending.remove(pid)
            history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='error', completed=False, messages=[['execution_error', dict(exception_message='CUDA out of memory (pretend)')]])); return
        take = prefix.split('_')[-1]; made += 1
        for p, secs in ((prefix, 3), ('comfychair_scene_ends/' + take, 1)):
            f = f'/tmp/out/{p}_00001_.mp4'; os.makedirs(os.path.dirname(f), exist_ok=True)
            art.clip(made, f, 864, 480, secs, 48)
        out[n] = dict(images=[dict(filename=prefix + '_00001_.mp4', subfolder='', type='output')], animated=[True]); print('MADE', prefix, flush=True)
    pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='success', completed=True, messages=[]))
    await say('status', status=dict(exec_info=dict(queue_remaining=len(pending))))
def tell(g):
    lost = [(n, k, v) for n, d in g.items() for k, v in d['inputs'].items() if isinstance(v, list) and len(v) == 2 and isinstance(v[1], int) and str(v[0]) not in g]
    print('FILM JOB nodes', len(g), 'lost links', lost)
    for n, d in g.items():
        if d['class_type'] in ('MiniMaxH3ReferenceToVideo', 'MiniMaxH3AddGuide', 'ImageFromBatch', 'TrimAudioDuration', 'LoadVideo', 'GetVideoComponents', 'SaveVideo', 'UNETLoader', 'CLIPLoader', 'LoadImage', 'BasicGuider', 'CreateVideo', 'RandomNoise'): print('  ', n, d['class_type'], json.dumps(d['inputs']))
async def tiny(pid, g, prefix):
    global made
    whole = 'comfychair_previews' not in prefix
    ups = any(v['class_type'] == 'MiniMaxH3LatentUpscaleWithModel' for v in g.values())
    print('TINY' if not whole else 'WHOLE', prefix, 'upscaler' if ups else 'plain', sorted({v['class_type'] for v in g.values()}), [v['inputs'].get('noise_seed') for v in g.values() if v['class_type'] == 'RandomNoise'], flush=True)
    lost = [(n, k, v) for n, d in g.items() for k, v in d['inputs'].items() if isinstance(v, list) and len(v) == 2 and isinstance(v[1], int) and str(v[0]) not in g]
    if lost: print('LOST LINKS', lost, flush=True)
    async with turn:
        if pid not in pending: print('GONE', prefix, flush=True); return
        n = next(k for k, v in g.items() if v['class_type'] == 'SamplerCustomAdvanced')
        for i in range(1, 7):
            await asyncio.sleep(4 if whole else .5)
            if pid not in pending: print('STOPPED', prefix, flush=True); return
            await say('progress', value=i, max=6, prompt_id=pid, node=n)
        bad = (whole and ups and os.path.exists('/tmp/failups')) or (not whole and os.path.exists('/tmp/failtiny'))
        if bad:
            os.path.exists('/tmp/failtiny') and os.remove('/tmp/failtiny'); pending.remove(pid); print('FAILED', prefix, flush=True)
            history[pid] = dict(prompt=[1, pid, g, {}, []], outputs={}, status=dict(status_str='error', completed=False, messages=[['execution_error', dict(exception_message='Upscaler has the wrong shape (pretend)')]])); return
        made += 1; f = f'/tmp/out/{prefix}_00001_.mp4'; os.makedirs(os.path.dirname(f), exist_ok=True)
        size, rate = ('864x480', 48) if whole else ('576x320', 24)
        w, h = map(int, size.split('x')); art.clip(made, f, w, h, 4, rate)
        pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs={'save': dict(images=[dict(filename=os.path.basename(prefix) + '_00001_.mp4', subfolder='' if whole else 'comfychair_previews', type='output')], animated=[True])}, status=dict(status_str='success', completed=True, messages=[]))
        await say('status', status=dict(exec_info=dict(queue_remaining=len(pending))))
def fresh(g):
    global made
    made += 1; pic = not any(v['class_type'] == 'SaveVideo' for v in g.values()); n = f'ComfyChair_new_{made:05d}_.' + ('png' if pic else 'mp4')
    art.scene(made, 1152, 768).save('/tmp/out/' + n) if pic else art.clip(made, '/tmp/out/' + n)
    return n
wmade = [0]
async def wall(pid, g, prefix):
    """A picture a second, told as ComfyUI tells it"""
    async with turn:
        if pid not in pending: print('GONE', prefix, flush=True); return
        await say('execution_start', prompt_id=pid); await asyncio.sleep(.8)
        if pid not in pending: return
        if os.path.exists('/tmp/failwall'):
            os.remove('/tmp/failwall'); pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs={}, status=dict(status_str='error', completed=False, messages=[['execution_error', dict(exception_message='CUDA out of memory (pretend)')]]))
            print('WALL FAILED', flush=True); await say('execution_error', prompt_id=pid, node_id='1', node_type='KSampler', exception_message='CUDA out of memory (pretend)', exception_type='X', traceback=[]); return
        wmade[0] += 1; f = f'/tmp/out/{prefix}_00001_.png'; os.makedirs(os.path.dirname(f), exist_ok=True)
        from PIL.PngImagePlugin import PngInfo
        t = PngInfo(); t.add_text('prompt', json.dumps(g)); art.scene(wmade[0], 832, 1216).save(f, pnginfo=t)
        out = dict(images=[dict(filename=os.path.basename(f), subfolder=os.path.dirname(prefix), type='output')]); n = next(k for k, v in g.items() if v['class_type'] == 'SaveImage')
        pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs={n: out}, status=dict(status_str='success', completed=True, messages=[]))
        print('WALL', prefix, [v['inputs'].get('seed') for v in g.values() if 'seed' in v['inputs']], [v['inputs'] for v in g.values() if v['class_type'].startswith('EmptyLatent')], 'waiting', len(pending), flush=True)
        if not os.path.exists('/tmp/quiet'):
            await say('executed', node=n, output=out, prompt_id=pid); await say('execution_success', prompt_id=pid)
        await say('status', status=dict(exec_info=dict(queue_remaining=len(pending))))
import re as _re
from PIL import Image, ImageFilter
import numpy as np
def views(count, w, h):
    """One scene seen from several sides: parts of a big picture, some of them the other way round"""
    big = art.scene(4, w * 3, h * 3); person = big.copy(); out = []
    boxes = [(0, 0, 3, 3, 0), (1, .7, 1.1, 1.1, 0), (0, .5, 2, 2, 1), (.6, 1.8, 1.2, 1.2, 0), (1, 1, 2, 2, 1), (.5, 1.2, 1.4, 1.4, 0), (0, 1.5, 1.5, 1.5, 0), (0, 0, 2.2, 2.2, 1), (1.5, 0, 1.5, 1.5, 0), (1.3, 1.6, .8, .8, 1)]
    for k in range(count):
        x, y, a, b, flip = boxes[k % 10]; im = big.crop((int(x * w), int(y * h), int((x + a) * w), int((y + b) * h))).resize((w + 24, h + 24))
        if k % 3 == 1: im = Image.fromarray((np.asarray(im) * np.array([1.0, .8, .65])).astype('uint8'))
        if k % 3 == 2: im = Image.fromarray((np.asarray(im) * np.array([.6, .75, 1.0])).astype('uint8'))
        out.append(im.transpose(Image.FLIP_LEFT_RIGHT) if flip else im)
    return out
FRAMES = {}
key_seen = []
async def angles(pid, g, prefix):
    lost = [(n, k, v) for n, d in g.items() for k, v in d['inputs'].items() if isinstance(v, list) and len(v) == 2 and isinstance(v[1], int) and str(v[0]) not in g]
    if lost: print('LOST LINKS', lost, flush=True)
    prompt = next(str(v) for d in g.values() for v in d['inputs'].values() if isinstance(v, str) and '[Shot 1]' in v)
    length = next(d['inputs']['length'] for d in g.values() if d['inputs'].get('prompt') == prompt)
    seed = [d['inputs'].get('noise_seed') for d in g.values() if d['class_type'] == 'RandomNoise']
    pics = prefix.endswith('_p'); key = prefix.split('/')[1].removesuffix('_p')
    print('ANGLES', json.dumps(dict(pics=pics, key=key, prompt=prompt, length=length, seed=seed, kinds=sorted({d['class_type'] for d in g.values()}), frames=[d['inputs']['batch_index'] for d in g.values() if d['class_type'] == 'ImageFromBatch'], saves=[d['inputs']['filename_prefix'] for d in g.values() if d['class_type'].startswith('Save')])), flush=True)
    os.makedirs('/tmp/out/comfychair_angles', exist_ok=True)
    async with turn:
        if pid not in pending: print('GONE', prefix, flush=True); return
        await say('execution_start', prompt_id=pid)
        n = next(k for k, v in g.items() if v['class_type'] == 'SamplerCustomAdvanced')
        slow = not pics and os.path.exists('/tmp/slow')
        if slow: os.remove('/tmp/slow')
        if not pics:
            load = next(k for k, v in g.items() if v['class_type'] == 'UNETLoader')
            if key_seen: await say('execution_cached', nodes=[load], prompt_id=pid)
            else: await say('executing', node=load, prompt_id=pid); await asyncio.sleep(6)
            key_seen.append(key); await say('executing', node=n, prompt_id=pid)
        for i in range(1, 4 if pics else 11):
            await asyncio.sleep(2 if slow else 1)
            if pid not in pending: print('STOPPED', prefix, flush=True); return
            if not pics: await say('progress', value=i, max=60 if slow else 10, prompt_id=pid, node=n)
        flag = '/tmp/failpics' if pics else '/tmp/failclip'
        if os.path.exists(flag):
            os.remove(flag); pending.remove(pid); print('ANGLES FAILED', prefix, flush=True)
            history[pid] = dict(prompt=[1, pid, g, {}, []], outputs={}, status=dict(status_str='error', completed=False, messages=[['execution_error', dict(exception_message='CUDA out of memory (pretend)')]]))
            return await say('execution_error', prompt_id=pid, node_id='1', node_type='X', exception_message='CUDA out of memory (pretend)', exception_type='X', traceback=[])
        if pics:
            from PIL.PngImagePlugin import PngInfo
            t = PngInfo(); t.add_text('prompt', json.dumps(g)); images = []
            order = []; at = next(d['inputs']['images'][0] for d in g.values() if d['class_type'] == 'SaveImage')
            for k in sorted((k for k in g if _re.fullmatch(r'angle_\d+', k)), key=lambda k: int(k[6:])): order.append(g[k]['inputs']['batch_index'])
            for i, f in enumerate(order):
                shot, sharp, im = FRAMES[key][f]; name = f'{key}_p_{i + 1:05d}_.png'; im.resize((im.width * 2, im.height * 2)).save('/tmp/out/comfychair_angles/' + name, pnginfo=t); images.append(dict(filename=name, subfolder='comfychair_angles', type='output'))
            print('PICKED', json.dumps([[f, FRAMES[key][f][0], bool(FRAMES[key][f][1])] for f in order]), flush=True)
            out = {'angle_save': dict(images=images)}
        else:
            cuts = [0] + [round((int(m) * 60 + float(s)) * 24) for m, s in _re.findall(r'\[Shot \d+\] At (\d+):([\d.]+)', prompt)]
            late = [0, 3, -2, 4, 0, -3, 2, 0, 1, -1]; cuts = [c + late[i % 10] for i, c in enumerate(cuts)]
            if os.path.exists('/tmp/fewcuts'): os.remove('/tmp/fewcuts'); cuts = cuts[::2]
            w, h = 576, 320; v = views(len(cuts), w, h); fs = []; r = np.random.RandomState(1)
            for f in range(length):
                s = max(i for i, c in enumerate(cuts) if c <= f); d = min(24, (f - cuts[s]) // 3); im = v[s].crop((d, d, d + w, d + h)); sharp = (f - cuts[s]) % 12 == 7
                fs.append((s, sharp, im if sharp else im.filter(ImageFilter.GaussianBlur(1.6))))
            FRAMES[key] = fs; out_f = f'/tmp/out/comfychair_angles/{key}_00001_.mp4'
            aud = any(v['class_type'] == 'CreateVideo' and 'audio' in v['inputs'] for v in g.values()); print('SOUND', aud, any(v['class_type'].startswith('VAEDecodeAudio') for v in g.values()), flush=True); tone = f'-f lavfi -i sine=f=330:d={length / 24} -shortest' if aud else ''
            def make(): subprocess.run(f'ffmpeg -y -loglevel error -f rawvideo -pix_fmt rgb24 -s {w}x{h} -r 24 -i - {tone} -pix_fmt yuv420p -c:v libx264 -preset veryfast -crf 16 {out_f}', shell=True, input=b''.join(x[2].tobytes() for x in fs))
            await say('executing', node=next(k for k, v in g.items() if v['class_type'].startswith('VAEDecode')), prompt_id=pid); await asyncio.to_thread(make); await asyncio.sleep(2); print('CUT AT', cuts, 'of', length, flush=True)
            n = next(k for k, v in g.items() if v['class_type'] == 'SaveVideo'); out = {n: dict(images=[dict(filename=key + '_00001_.mp4', subfolder='comfychair_angles', type='output')], animated=[True])}
        pending.remove(pid); history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='success', completed=True, messages=[]))
        await say('execution_success', prompt_id=pid); await say('status', status=dict(exec_info=dict(queue_remaining=len(pending))))
async def finish(pid, g):
    a = next((p for p in (str(v['inputs'].get('filename_prefix')) for v in g.values() if v['class_type'] in ('SaveImage', 'SaveVideo')) if p.startswith('comfychair_angles/')), None)
    if a:
        try: return await angles(pid, g, a)
        except Exception: import traceback; print('BROKE', traceback.format_exc(), flush=True); raise
    w = next((str(v['inputs'].get('filename_prefix')) for v in g.values() if v['class_type'] == 'SaveImage' and 'comfychair_wall' in str(v['inputs'].get('filename_prefix'))), None)
    if w: return await wall(pid, g, w)
    saved = next((str(v['inputs'].get('filename_prefix')) for v in g.values() if v['class_type'] == 'SaveVideo'), '')
    if saved.startswith('comfychair_previews/') or any(v['class_type'] == 'LoadLatent' for v in g.values()): return await tiny(pid, g, saved)
    if any('ComfyChair_scene_' in str(v['inputs'].get('filename_prefix')) for v in g.values()): tell(g); return await film(pid, g)
    await asyncio.sleep(9)
    if pid not in pending: return
    pending.remove(pid)
    out = {n: dict(images=[dict(filename=fresh(g), subfolder='', type='output')], animated=[True]) for n, v in g.items() if v['class_type'] in ('SaveVideo', 'SaveImage')}
    history[pid] = dict(prompt=[1, pid, g, {}, []], outputs=out, status=dict(status_str='success', completed=True, messages=[]))
    for s in socks:
        for t, d in (('executing', dict(node=None, prompt_id=pid)), ('execution_success', dict(prompt_id=pid)), ('status', dict(status=dict(exec_info=dict(queue_remaining=0))))):
            try: await s.send_json(dict(type=t, data=d))
            except Exception: pass
def idea(q):
    """What the model would say to a rough idea: for a picture, or for a clip"""
    print('IDEA ASKED', json.dumps(q), flush=True)
    if os.path.exists('/tmp/badidea'): os.remove('/tmp/badidea'); return "I'm sorry, I can't do that."
    if 'MiniMax H3' in q.split('.')[0]:
        there = 'WHO IS IN IT' in q; a = '<Subject 1>'
        return ('' if there else f'PERSON {a} | woman | in her thirties, curly brown hair, a green raincoat and black boots\n') + f"""SCENE | A narrow cobbled street at night. Wet stones shine in the foreground and shop windows glow behind.
START | {a} stands under a street lamp with a closed umbrella in the right hand.
ACTION | {a} lifts the umbrella and pushes the slider up with the left thumb. The black cloth snaps open and drops fly off its edge. {a} tips the head back and looks up at the rain.
SAY {a} | soft and amused | Typical.
CAMERA | A medium shot at eye level. The camera pushes in slowly.
LIGHT | Warm yellow light falls from the lamp on the left. The shadows are long and blue.
STYLE | A realistic film picture with deep blues and a fine grain.
SOUND | Rain patters on the umbrella. Water runs in the gutter."""
    if 'Pony' in q.split('.')[0]: return 'PROMPT | 1boy, old man, long white beard, blue robe, smoking pipe, smoke ring, stone tower, candlelight, close-up\nNEGATIVE | extra fingers, blurry, text'
    return 'PROMPT | photo of an old wizard blowing a smoke ring from a long clay pipe, long white beard, deep wrinkles, dark blue wool robe with silver trim, stone tower room, shelves of old books, warm candlelight from the left, soft shadows, close-up of his face\nNEGATIVE | extra people, extra fingers, two pipes, blurry, text, watermark'
async def prompt(r):
    b = await r.json(); print('POSTED front', b.get('front'), flush=True); [print('ASKED', json.dumps(d['inputs'])[:6000], flush=True) for d in b['prompt'].values() if d['class_type'] == 'TextGenerateV2']; pid = str(uuid.uuid4()); g = b['prompt']; pending.append(pid); graphs[pid] = g; print('GRAPH', json.dumps(g), flush=True)
    for d in g.values():
        p = str(d['inputs'].get('filename_prefix', ''))
        if 'comfychair_ideas/' in p: ANSWERS[p.split('/')[1]] = idea(next(x['inputs']['prompt'] for x in g.values() if x['class_type'] == 'TextGenerateV2'))
        if 'comfychair_stories/' in p: ANSWERS[p.split('/')[1]] = answer(next(x['inputs']['prompt'] for x in g.values() if x['class_type'] == 'TextGenerateV2'))
    [print('SAMPLER', json.dumps(d['inputs']), flush=True) for d in g.values() if d['class_type'] == 'KSampler']
    print('TEXTS', json.dumps([d['inputs'].get('text') for d in g.values() if d['class_type'].startswith('CLIPTextEncode')]), flush=True)
    await say('status', status=dict(exec_info=dict(queue_remaining=len(pending))))
    print('PICTURES', json.dumps([d['inputs'].get('image') for d in g.values() if d['class_type'] == 'LoadImage']), flush=True)
    print('JOB', json.dumps([v for d in g.values() for v in d['inputs'].values() if isinstance(v, str) and 'subject_definitions' in v]), flush=True)
    sv = [d['inputs'].get('filename_prefix') for d in g.values() if d['class_type'].startswith('Save')]
    seeds = [d['inputs'].get('noise_seed', d['inputs'].get('seed')) for d in g.values() if d['class_type'] in ('RandomNoise', 'KSampler')]
    def chain(n):
        out = []; m = g[n]['inputs'].get('model')
        while isinstance(m, list) and g[m[0]]['class_type'] == 'LoraLoaderModelOnly': out.insert(0, [g[m[0]]['inputs']['lora_name'], round(g[m[0]]['inputs']['strength_model'], 2)]); m = g[m[0]]['inputs']['model']
        return out
    bad = [d['inputs']['lora_name'] for d in g.values() if d['class_type'] == 'LoraLoaderModelOnly' and d['inputs']['lora_name'] not in LORAS]
    print('LORAS', json.dumps(dict(saves=sv[:2], seeds=seeds, chains=[chain(n) for n, d in sorted(g.items()) if d['class_type'] in ('BasicGuider', 'KSampler')], bad=bad, words=sum('8mm grainfilm' in str(v) for d in g.values() for v in d['inputs'].values()))), flush=True)
    asyncio.create_task(finish(pid, g))
    return web.json_response(dict(prompt_id=pid, number=1, node_errors={}))
async def ws(r):
    w = web.WebSocketResponse(); await w.prepare(r); socks.append(w)
    await w.send_json(dict(type='status', data=dict(status=dict(exec_info=dict(queue_remaining=len(pending))), sid='x')))
    async for m in w: pass
    socks.remove(w); return w
async def upload(r):
    d = await r.post(); f = d.get('image'); print('UPLOAD', f.filename, flush=True)
    return web.json_response(dict(name=f.filename, subfolder='', type='input'))
async def view(r):
    q = r.query; print('VIEW', dict(q), flush=True)
    if q.get('subfolder') == 'comfychair_photo': return web.Response(text='Red wool coat | wears a long red wool coat with black buttons.')
    if q.get('subfolder') in ('comfychair_stories', 'comfychair_ideas'): return web.Response(text=ANSWERS[next(k for k in ANSWERS if k in q['filename'])])
    if q.get('subfolder') == 'comfychair_details': return web.Response(text=DETAILS)
    if q['filename'].endswith('.txt'): return web.Response(text=NOTES)
    f = '/tmp/out/' + (q.get('subfolder', '') + '/' if q.get('subfolder') else '') + q['filename']
    if os.path.isfile(f): return web.FileResponse(f)
    if 'comfychair_angles' in f or 'comfychair_previews' in f or 'ComfyChair_video_' in f or 'scene' in f: return web.FileResponse(f) if os.path.exists(f) else web.Response(status=404)
    return web.FileResponse('/tmp/clip.mp4')
J = web.json_response
async def drop(r):
    b = await r.json(); print('DELETE', b, flush=True)
    for p in b.get('delete', []): p in pending and pending.remove(p)
    return J({})
async def forget(r):
    b = await r.json(); print('HISTORY', b, flush=True)
    for p in b.get('delete', []): history.pop(p, None)
    if b.get('clear'): history.clear()
    return J({})
async def stop(r): print('INTERRUPT', await r.text(), flush=True); pending[:1] = []; return J({})
app = web.Application(client_max_size=10**9)
info['Sleep'] = dict(input=dict(required=dict(input=['*', {}], minutes=['INT', {}], seconds=['FLOAT', {}])), output=['*'], name='Sleep')
async def one(r):
    c = r.match_info['c']
    if c == 'Sleep' and os.path.exists('/tmp/nosleep'): return J({})
    return J({c: info[c]} if c in info else {})
app.add_routes([web.get('/ws', ws), web.get('/internal/files/output', lambda r: _j([f + ' [output]' for f in sorted((f for f in os.listdir('/tmp/out') if os.path.isfile('/tmp/out/' + f)), key=lambda f: -os.path.getmtime('/tmp/out/' + f))])), web.post('/prompt', prompt), web.post('/upload/image', upload), web.get('/view', view), web.head('/view', view) if False else web.get('/view2', view),
    web.get('/view_metadata/loras', meta), web.get('/object_info', lambda r: _j(info)), web.get('/object_info/{c}', one), web.get('/history', lambda r: _j(history)),
    web.get('/history/{p}', lambda r: _j({k: v for k, v in history.items() if k == r.match_info['p']})),
    web.get('/queue', lambda r: _j(dict(queue_running=[[1, p, graphs[p], {}, []] for p in pending[:1]], queue_pending=[[1, p, graphs[p], {}, []] for p in pending[1:]]))), web.post('/queue', drop), web.post('/interrupt', stop), web.post('/history', forget), web.post('/free', lambda r: _j({})),
    web.get('/prompt', lambda r: _j(dict(exec_info=dict(queue_remaining=len(pending))))),
    web.get('/system_stats', lambda r: _j(dict(system=dict(os='posix', comfyui_version='0.9', python_version='3.13', ram_total=1, ram_free=1), devices=[dict(name='x', type='cuda', index=0, vram_total=24, vram_free=20, torch_vram_total=1, torch_vram_free=1)])))])
async def _j(d): return J(d)
web.run_app(app, port=8188, print=None)
