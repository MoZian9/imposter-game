"""Auto-play runner for the test accounts v1/v2/v3 in one room.

While the owner tests, these accounts behave like people: they take their turn a
second or two after the clock starts, write one plausible Arabic sentence, and
vote. v1 and v3 vote for the imposter, v2 votes for a normal player, so the tally
is not unanimous. It also keeps the room alive between tests.

Usage: python3 bots.py <ROOM_UUID> [--max-minutes 60] [--idle-only]
Log:   /downloads/bots.log
"""
import json, random, sys, threading, time, urllib.request, urllib.error
from datetime import datetime, timezone

REF = 'zqixfmdohlllpxvxknjm'
MG = open('/home/sandbox/.vault/supabase-access-token-mozian9-182a80/password').read().strip()
BASE = f'https://{REF}.supabase.co'
PW = 'Test12345!'

_keys = json.loads(urllib.request.urlopen(urllib.request.Request(
    f'https://api.supabase.com/v1/projects/{REF}/api-keys?reveal=true',
    headers={'Authorization': f'Bearer {MG}'}), timeout=30).read())
ANON = [k['api_key'] for k in _keys if k['name'] == 'anon'][0]


def log(*a):
    print(datetime.now().strftime('%H:%M:%S'), *a, flush=True)


def http(method, url, body=None, headers=None, timeout=30):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            t = r.read().decode()
            return r.status, (json.loads(t) if t.strip() else None)
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()[:300]
    except Exception as e:  # noqa: BLE001
        return 0, str(e)[:200]


def hdr(tok=None):
    h = {'apikey': ANON, 'Content-Type': 'application/json'}
    if tok:
        h['Authorization'] = f'Bearer {tok}'
    return h


def sql(q):
    s, r = http('POST', f'https://api.supabase.com/v1/projects/{REF}/database/query',
                {'query': q}, {'Authorization': f'Bearer {MG}', 'Content-Type': 'application/json'}, 60)
    return r if s in (200, 201) else []


def signin(i):
    e = f'v{i}@phone.imposter.app'
    s, r = http('POST', f'{BASE}/auth/v1/token?grant_type=password', {'email': e, 'password': PW}, hdr())
    if s == 200 and isinstance(r, dict):
        return r.get('access_token')
    return None


def rpc(name, params, tok):
    return http('POST', f'{BASE}/rest/v1/rpc/{name}', params, hdr(tok))


CLUES = [
    'حاجة بنشوفها كل يوم تقريبا',
    'مش كل الناس بتحبها بصراحة',
    'بتفكرني بأيام زمان',
    'موجودة في كل بيت تقريبا',
    'ممكن تكون غالية أوي أو على قد الايد',
    'أنا شخصيا بحبها جدا',
    'صعب أوصفها من غير ما أقولها',
    'بتلاقيها في الشارع كتير',
    'ليها علاقة بالصيف',
    'كلنا جربناها مرة على الأقل',
    'بتتعب فيها شوية بس تستاهل',
    'مش بعرف أقول عنها حاجة غير إنها حلوة',
    'في منها أحجام وأشكال مختلفة',
    'الناس بتتكلم عنها كتير الفترة دي',
]


class Bot(threading.Thread):
    def __init__(self, idx, room, idle_only=False):
        super().__init__(daemon=True)
        self.idx, self.room, self.idle_only = idx, room, idle_only
        self.tok = None
        self.uid = None
        self.done = set()
        self.plan = {}
        self.round_seen = None
        self.errors = 0

    def refresh(self):
        self.tok = signin(self.idx)
        s, o = rpc('imp_sync', {'p_room': self.room}, self.tok)
        if s == 200:
            me = [p for p in o['players'] if p['is_me']][0]
            self.uid = me['user_id']
        return s == 200

    def act(self, o):
        r = o.get('round')
        if not r or self.idle_only:
            return
        rid, phase = r['id'], r['phase']
        key = f'{rid}:{phase}'
        if phase == 'result':
            if self.round_seen != rid:
                self.round_seen = rid
                log(f'v{self.idx}: round {r["number"]} ended -> {json.dumps(r.get("result"), ensure_ascii=False)[:200]}')
            return
        if phase == 'turns' and r.get('current_turn_user_id') == self.uid:
            tkey = f'{rid}:turn:{r["turn_index"]}'
            if tkey in self.done:
                return
            if tkey not in self.plan:
                self.plan[tkey] = time.time() + random.uniform(1.0, 2.6)
                return
            if time.time() >= self.plan[tkey]:
                text = random.choice(CLUES)
                s, res = rpc('imp_submit_answer', {'p_room': self.room, 'p_text': text}, self.tok)
                self.done.add(tkey)
                log(f'v{self.idx}: answer turn {r["turn_index"]} -> {s} {json.dumps(res, ensure_ascii=False)[:120] if s != 200 else ""}')
        elif phase == 'voting' and r.get('my_vote') is None:
            if key not in self.plan:
                self.plan[key] = time.time() + random.uniform(1.5, 3.5)
                return
            if time.time() >= self.plan[key]:
                target = self.pick_target(o, r)
                if target:
                    s, res = rpc('imp_cast_vote', {'p_room': self.room, 'p_target': target}, self.tok)
                    log(f'v{self.idx}: vote -> {s} {json.dumps(res, ensure_ascii=False)[:120] if s != 200 else ""}')

    def pick_target(self, o, r):
        rows = sql(f"select imposter_id::text as imp from public.imp_rounds where id = '{r['id']}'::uuid")
        imp = rows[0]['imp'] if rows else None
        active = [p['user_id'] for p in o['players'] if p.get('is_active')]
        others = [u for u in active if u != self.uid]
        if not others:
            return None
        normal = [u for u in others if u != imp]
        if imp and imp != self.uid and self.idx in (1, 3):
            return imp
        return random.choice(normal or others)

    def run(self):
        if not self.refresh():
            log(f'v{self.idx}: could not sign in')
            return
        log(f'v{self.idx}: in room as {self.uid}')
        while True:
            s, o = rpc('imp_sync', {'p_room': self.room}, self.tok)
            if s != 200:
                self.errors += 1
                log(f'v{self.idx}: sync {s} {str(o)[:160]}')
                if s in (401,):
                    self.refresh()
                time.sleep(2.0)
                continue
            try:
                self.act(o)
            except Exception as e:  # noqa: BLE001
                log(f'v{self.idx}: act error {e}')
            time.sleep(1.2)


if __name__ == '__main__':
    room = sys.argv[1]
    idle = '--idle-only' in sys.argv
    mins = 60
    for i, a in enumerate(sys.argv):
        if a == '--max-minutes':
            mins = int(sys.argv[i + 1])
    bots = [Bot(i, room, idle) for i in (1, 2, 3)]
    for b in bots:
        b.start()
    end = time.time() + mins * 60
    while time.time() < end:
        time.sleep(5)
    log('runner finished its window')
