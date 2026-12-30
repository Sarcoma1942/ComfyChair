"""Fills SillyTavern's data folder (argv[1]) with a few characters, their chats and a group."""
import base64, io, json, os, struct, sys, time, zlib
root = sys.argv[1] + '/default-user'
def png(name, color):
    def chunk(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    card = {'name': name, 'description': '', 'personality': '', 'scenario': '', 'first_mes': 'Hi', 'mes_example': '', 'spec': 'chara_card_v2', 'spec_version': '2.0', 'chat': name + ' - 1',
            'data': {'name': name, 'description': '', 'personality': '', 'scenario': '', 'first_mes': 'Hi', 'mes_example': '', 'extensions': {}}}
    raw = b''.join(b'\0' + bytes(color) * 200 for _ in range(300))
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 200, 300, 8, 2, 0, 0, 0)) + chunk(b'tEXt', b'chara\0' + base64.b64encode(json.dumps(card).encode())) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b'')
def chat(path, header, said, age):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    lines = [header] + [dict(name=n, is_user=n == 'Jon', is_system=False, send_date='2026-12-20T18:%02d:00.000Z' % (i % 60), mes=m, extra={}) for i, (n, m) in enumerate(said)]
    open(path, 'w').write('\n'.join(json.dumps(x) for x in lines)); os.utime(path, (time.time() - age,) * 2)
head = dict(user_name='Jon', character_name='Maya', create_date='2026-12-20', chat_metadata={})
for n, c in (('Maya', (200, 80, 120)), ('Orc', (70, 130, 60))):
    os.makedirs(root + '/characters', exist_ok=True); open(f'{root}/characters/{n}.png', 'wb').write(png(n, c))
TAVERN = [
 ('Maya', '*The tavern is loud and smoky. Maya leans on the bar in her green cloak and waves at you.* "Over here! I saved you a seat."'),
 ('Jon', '*I push through the crowd and sit down next to her* "You look worried. What happened?"'),
 ('Maya', '<think>I should tell him about the map.</think>*She pulls a torn map out of her sleeve and spreads it on the bar.* "Somebody slipped this under my door last night. Look at the red cross."'),
 ('Jon', '*I hold the candle closer to the map* "That\'s the old mill. Nobody has been there for years."'),
 ('Maya', '*Her eyes go wide. She grabs your sleeve and nods at the door.* "Don\'t turn around. The man in the grey hat has been watching us."'),
 ('Jon', '((sorry, phone)) *I slowly put my hand on my knife* "Back door. Now."'),
 ('Maya', '*She blows out the candle and runs to the kitchen, knocking over a chair behind her.* "Run, Jon!"')]
chat(root + '/chats/Maya/The torn map.jsonl', head, TAVERN, 60)
chat(root + '/chats/Maya/Maya - 2026-12-19@10h00m00s.jsonl', head, [('Maya', 'Hey you! *grins* Tea?'), ('Jon', 'Always.')] * 60, 90000)
chat(root + '/chats/Orc/Orc - 1.jsonl', {**head, 'character_name': 'Orc'}, [('Orc', '*grunts* Food?'), ('Jon', 'Here, have my sandwich.')], 5000)
os.makedirs(root + '/groups', exist_ok=True); json.dump(dict(id='1700', name='Orc and Maya', members=['Orc.png', 'Maya.png'], chat_id='g1', chats=['g1']), open(root + '/groups/1700.json', 'w'))
chat(root + '/group chats/g1.jsonl', {**head}, [('Maya', '*hands the orc a flower* For you.'), ('Orc', '*sniffs it* Orc like.'), ('Jon', 'That is adorable.')], 100)
