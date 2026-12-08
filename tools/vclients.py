"""Three independent clients against the live backend, recording what each one
sees at every phase change, when it saw it, and the remaining time it rendered."""
import json, threading, time, urllib.request, urllib.error, statistics
REF='zqixfmdohlllpxvxknjm'
MG=open('/home/sandbox/.vault/supabase-access-token-mozian9-182a80/password').read().strip()
BASE=f'https://{REF}.supabase.co'
keys=json.loads(urllib.request.urlopen(urllib.request.Request(
    f'https://api.supabase.com/v1/projects/{REF}/api-keys?reveal=true',
    headers={'Authorization':f'Bearer {MG}'}), timeout=30).read())
ANON=[k['api_key'] for k in keys if k['name']=='anon'][0]
def http(method, url, body=None, headers=None):
    data=json.dumps(body).encode() if body is not None else None
    req=urllib.request.Request(url, data=data, method=method, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            t=r.read().decode(); return r.status,(json.loads(t) if t.strip() else None)
    except urllib.error.HTTPError as e: return e.code, e.read().decode()[:200]
def hdr(tok=None):
    h={'apikey':ANON,'Content-Type':'application/json'}
    if tok: h['Authorization']=f'Bearer {tok}'
    return h
def auth(i):
    e=f'v{i}@phone.imposter.app'
    s,r=http('POST', f'{BASE}/auth/v1/signup', {'email':e,'password':'Test12345!'}, hdr())
    if s in (200,201) and r.get('access_token'): return r['access_token']
    s,r=http('POST', f'{BASE}/auth/v1/token?grant_type=password', {'email':e,'password':'Test12345!'}, hdr())
    return r.get('access_token')
def rpc(n,p,tok): return http('POST', f'{BASE}/rest/v1/rpc/{n}', p, hdr(tok))
def iso(s):
    from datetime import datetime
    s=s.replace('Z','+00:00')
    if '.' in s:
        head,rest=s.split('.',1); tail=rest[9:] if len(rest)>9 else ''
        s=head+tail
    return datetime.fromisoformat(s).timestamp()*1000
class Client(threading.Thread):
    def __init__(self, i, tok, room, label):
        super().__init__(daemon=True); self.i=i; self.tok=tok; self.room=room; self.label=label
        self.offset=0.0; self.last=None; self.events=[]; self.stop=False; self.answered=set()
    def run(self):
        while not self.stop:
            s,o=rpc('imp_sync', {'p_room':self.room}, self.tok)
            if s==200:
                now_local=time.time()*1000
                self.offset = float(o['server_now_ms']) - now_local
                r=o.get('round')
                if r:
                    phase=r['phase']
                    if phase!=self.last:
                        self.events.append({
                            'client': self.label, 'phase': phase, 'wall': now_local,
                            'remaining_ms': max(0, int(r['phase_ends_at_ms']-(now_local+self.offset))),
                            'turn_left_ms': int(r['turn_ends_at_ms']-(now_local+self.offset)) if r.get('turn_ends_at_ms') else None,
                        })
                        self.last=phase
                    if phase=='turns' and r.get('current_turn_user_id'):
                        me=[p for p in o['players'] if p['is_me']][0]['user_id']
                        if r['current_turn_user_id']==me and r['id'] not in self.answered:
                            rpc('imp_submit_answer', {'p_room':self.room,'p_text':f'جواب {self.label}'}, self.tok)
                            self.answered.add(r['id'])
                    if phase=='voting' and not r.get('my_vote'):
                        others=[p['user_id'] for p in o['players'] if p['user_id']!=me_id(o)]
                        if others: rpc('imp_cast_vote', {'p_room':self.room,'p_target':others[0]}, self.tok)
            time.sleep(1.0)
def me_id(o):
    return [p for p in o['players'] if p['is_me']][0]['user_id']

toks=[auth(i) for i in range(1,4)]
print('auth ok', [bool(t) for t in toks])
for i,t in enumerate(toks): rpc('imp_profile_upsert', {'p_name':f'جهاز {i+1}','p_gender':'male','p_avatar':'a1'}, t)
s,r=rpc('imp_create_room', {'p_name':'اختبار التزامن','p_mode':'remote','p_round_seconds':300,'p_password':None,'p_is_public':False}, toks[0])
room=r['room_id']; code=r['code']
for t in toks[1:]: rpc('imp_join_room', {'p_code':code}, t)
print('room', code)
clients=[Client(i,t,room,f'device{i+1}') for i,t in enumerate(toks)]
for c in clients: c.start()
time.sleep(2)
print('start', rpc('imp_start_round', {'p_room':room}, toks[0]))
# a fourth player joins in the middle of the round
time.sleep(8)
tok4=auth(4); rpc('imp_profile_upsert', {'p_name':'جهاز 4','p_gender':'female','p_avatar':'a2'}, tok4)
print('join mid-round', rpc('imp_join_room', {'p_code':code}, tok4))
s,o=rpc('imp_sync', {'p_room':room}, tok4)
if s==200 and o.get('round'):
    r=o['round']; now=time.time()*1000; off=float(o['server_now_ms'])-now
    print('LATE JOINER sees phase', r['phase'], '| remaining s', round((r['phase_ends_at_ms']-(now+off))/1000,1), '| turn remaining s', round((r.get('turn_ends_at_ms') or 0 -(now+off))/1000,1))
else: print('late join sync failed', s, o)
deadline=time.time()+55
while time.time()<deadline:
    time.sleep(2)
    s,o=rpc('imp_sync', {'p_room':room}, toks[0])
    if s==200 and o.get('round') and o['round']['phase']=='result': break
for c in clients: c.stop=True
time.sleep(1.5)
ev=[e for c in clients for e in c.events]
print('\n--- per phase, what each client saw ---')
for phase in ['card','turns','voting','result']:
    rows=[e for e in ev if e['phase']==phase]
    if not rows: continue
    t0=min(r['wall'] for r in rows)
    for r in sorted(rows, key=lambda x: x['wall']):
        print(f"{r['client']:8s} {phase:7s} +{r['wall']-t0:7.0f} ms since first | rendered remaining {r['remaining_ms']/1000:6.1f}s")
    if len(rows)>1:
        print(f"         spread: {max(r['wall'] for r in rows)-t0:.0f} ms | remaining spread {max(r['remaining_ms'] for r in rows)-min(r['remaining_ms'] for r in rows):.0f} ms\n")
