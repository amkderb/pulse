import json, os, time, threading, urllib.request
import websocket

URL = os.environ['SUPA_URL']; ANON = os.environ['SUPA_ANON']
TA = os.environ['TA']; TB = os.environ['TB']; CHAT = os.environ['CHAT']; UB = os.environ['UB']
ws_url = URL.replace('https://', 'wss://') + '/realtime/v1/websocket?apikey=' + ANON + '&vsn=1.0.0'
ws = websocket.create_connection(ws_url, timeout=20)
uid = json.loads(urllib.request.urlopen(urllib.request.Request(URL + '/auth/v1/user', headers={'apikey': ANON, 'Authorization': 'Bearer ' + TA})).read())['id']
print('joined as', uid)
join = {'topic': 'realtime:pulse-live', 'event': 'phx_join', 'ref': '1', 'payload': {
    'config': {
        'broadcast': {'self': False, 'ack': False},
        'presence': {'key': uid},
        'postgres_changes': [{'event': '*', 'schema': 'public', 'table': 'pulse_messages'}]
    },
    'access_token': TA}}
ws.send(json.dumps(join))
ok = False
start = time.time()
while time.time() - start < 15:
    msg = json.loads(ws.recv())
    print('recv', msg.get('event'), msg.get('topic'))
    if msg.get('event') == 'phx_reply' and msg.get('payload', {}).get('status') == 'ok':
        ok = True; break
print('join ok' if ok else 'join not confirmed')

def trigger():
    time.sleep(1.5)
    body = json.dumps({'chat_id': CHAT, 'sender_id': json.loads(urllib.request.urlopen(urllib.request.Request(URL + '/rest/v1/rpc/pulse_search_users', data=json.dumps({'q': UB}).encode(), headers={'apikey': ANON, 'Authorization': 'Bearer ' + TB, 'Content-Type': 'application/json'})).read())[0]['id'], 'kind': 'text', 'body': 'live-realtime-msg'}).encode()
    req = urllib.request.Request(URL + '/rest/v1/pulse_messages', data=body, headers={'apikey': ANON, 'Authorization': 'Bearer ' + TB, 'Content-Type': 'application/json'})
    r = urllib.request.urlopen(req)
    print('trigger posted', r.status)
threading.Thread(target=trigger).start()
found = False
ws.settimeout(20)
try:
    while True:
        msg = json.loads(ws.recv())
        ev = msg.get('event')
        if ev == 'postgres_changes':
            rec = msg['payload']['data']['record']
            print('db event', msg['payload']['data'].get('type'), rec.get('body'))
            if rec.get('body') == 'live-realtime-msg':
                found = True; break
except Exception as e:
    print('recv error', e)
print('REALTIME FOUND' if found else 'REALTIME NOT FOUND')
raise SystemExit(0 if found else 1)
