"""Prove the five-second hand-over phase against the live server: one throwaway
room, three bot accounts, a full round, and the phase timeline each client saw."""
import json, threading, time, urllib.request, urllib.error
REF = 'zqixfmdohlllpxvxknjm'
MG = open('/home/sandbox/.vault/supabase-access-token-mozian9-182a80/password').read().strip()
BASE = f'https://{REF}.supabase.co'
PW = 'Test12345!'
ANON = [k['api_key'] for k in json.loads(urllib.request.urlopen(urllib.request.Request(
    f'https://api.supabase.com/v1/projects/{REF}/api-keys?reveal=true',
    headers={'Authorization': f'Bearer {MG}'}), timeout=30).read()) if k['name'] == 'anon'][0]


def http(m, u, b=None, h=None):
    d = json.dumps(b).encode() if b is not None else None
    r = urllib.request.Request(u, data=d, method=m, headers=h or {})
    try:
        with urllib.request.urlopen(r, timeout=30) as x:
            t = x.read().decode()
            return x.status, (json.loads(t) if t.strip() else None)
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()[:200]


def hdr(tok=None):
    h = {'apikey': ANON, 'Content-Type': 'application/json'}
    if tok:
        h['Authorization'] = f'Bearer {tok}'
    return h


def signin(i):
    return http('POST', f'{BASE}/auth/v1/token?grant_type=password',
                {'email': f'v{i}@phone.imposter.app', 'password': PW}, hdr())[1]['access_token']


def rpc(n, p, tok):
    return http('POST', f'{BASE}/rest/v1/rpc/{n}', p, hdr(tok))


toks = {i: signin(i) for i in (1, 2, 3)}
s, room = rpc('imp_create_room', {'p_name': 'غرفة اختبار الفاصل', 'p_mode': 'remote',
                                  'p_round_seconds': 600, 'p_is_public': False}, toks[1])
assert s == 200, (s, room)
rid = room['room_id'] if isinstance(room, dict) else room
code = None
for k in ('code', 'room_code'):
    if isinstance(room, dict) and room.get(k):
        code = room[k]
print('room', rid, 'code', code, 'raw', json.dumps(room, ensure_ascii=False)[:200], flush=True)
if code:
    for i in (2, 3):
        print('join', i, rpc('imp_join_room', {'p_code': code}, toks[i])[0], flush=True)
else:
    raise SystemExit('no code returned')

uid = {}
for i in (1, 2, 3):
    s, o = rpc('imp_sync', {'p_room': rid}, toks[i])
    uid[i] = [p for p in o['players'] if p['is_me']][0]['user_id']

timeline = []
lock = threading.Lock()
stop = threading.Event()


def client(i):
    last = None
    tried_gap = False
    while not stop.is_set():
        s, o = rpc('imp_sync', {'p_room': rid}, toks[i])
        if s != 200:
            time.sleep(0.7)
            continue
        r = o.get('round')
        if not r:
            time.sleep(0.7)
            continue
        now = o['server_now_ms']
        if r['phase'] != last:
            with lock:
                timeline.append({'who': f'v{i}', 'phase': r['phase'], 'server_now_ms': now,
                                 'phase_left_ms': int(r['phase_ends_at_ms'] - now),
                                 'turn_left_ms': (int(r['turn_ends_at_ms'] - now) if r.get('turn_ends_at_ms') else None),
                                 'current': r.get('current_turn_user_id'), 'next': r.get('next_turn_user_id'),
                                 'gap_seconds': r.get('gap_seconds')})
            last = r['phase']
        if r['phase'] == 'gap' and r.get('next_turn_user_id') == uid[i] and not tried_gap:
            tried_gap = True
            st, res = rpc('imp_submit_answer', {'p_room': rid, 'p_text': 'جملة في وقت الفاصل'}, toks[i])
            with lock:
                timeline.append({'who': f'v{i}', 'phase': 'ANSWER DURING GAP', 'status': st, 'body': str(res)[:80]})
        if r['phase'] == 'turns' and r.get('current_turn_user_id') == uid[i]:
            rpc('imp_submit_answer', {'p_room': rid, 'p_text': f'جملة من v{i}'}, toks[i])
        if r['phase'] == 'voting' and r.get('my_vote') is None:
            others = [p['user_id'] for p in o['players'] if p.get('is_active') and p['user_id'] != uid[i]]
            if others:
                rpc('imp_cast_vote', {'p_room': rid, 'p_target': others[0]}, toks[i])
        if r['phase'] == 'result':
            stop.set()
        time.sleep(0.6)


for i in (1, 2, 3):
    threading.Thread(target=client, args=(i,), daemon=True).start()

time.sleep(1)
print('start', rpc('imp_start_round', {'p_room': rid}, toks[1]), flush=True)
deadline = time.time() + 75
while time.time() < deadline and not stop.is_set():
    time.sleep(1)
stop.set()
time.sleep(0.5)
for row in sorted(timeline, key=lambda r: (r.get('server_now_ms', 0), r['who'])):
    print(json.dumps(row, ensure_ascii=False), flush=True)
s, o = rpc('imp_sync', {'p_room': rid}, toks[1])
print('final', json.dumps(o['round'].get('result'), ensure_ascii=False)[:400] if o.get('round') else None, flush=True)
print('ROOM', rid)
