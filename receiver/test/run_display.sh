#!/bin/sh
# the owner's CarPlay settings (-z): what /info says for each choice, and a change during a session
set -eu
here=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd); tmp=$(mktemp -d); port=5231
printf 'w=1264\nh=640\nx=8\ny=0\nmmw=205\nmmh=104\nsrc=t\n' > "$tmp/geo"
"$here/out-host/wcard_v2_host" -p $port -s "$tmp" -c 3939 -l "$tmp/d.log" -S "$tmp/st" -K "$tmp/k" -Q "" -U "$tmp/in" -J $((port+11)) -M "$tmp/geo" -g "$tmp/night" -z "$tmp/disp" -V 30 -W 1264 -H 640 -G 1264,640,8,0 & pid=$!
trap 'kill $pid; sleep 1; cp "$tmp/d.log" /tmp/disp_d.log' EXIT; sleep 2
DISP="$tmp/disp" NIGHT="$tmp/night" STAT="$tmp/st" python3 - $port 3939 "$here/test/loopback_client.py" <<'P'
import sys, os, time, plistlib
src = open(sys.argv[3]).read(); exec(src[:src.index('\nc1 = Conn()')])
c1 = Conn(); acc_id, acc_pk = pair_setup(c1); c1.s.close()
disp, night = os.environ['DISP'], os.environ['NIGHT']
def info():
    c = Conn(); pair_verify(c, acc_id, acc_pk); h, b = c.get('/info'); c.s.close(); return plistlib.loads(b)
def put(**k): open(disp, 'w').write(''.join('%s=%d\n' % x for x in k.items()))
def look(i): d = i['displays'][0]; v = d['viewAreas'][0]; return (i['rightHandDrive'], v.get('viewAreaStatusBarEdge'), d['widthPixels'], d['heightPixels'], v['safeArea']['widthPixels'], d['widthPhysical'], d['heightPhysical'], d['maxFPS'], d['uiAppearanceMode'])
def eq(a, b, t): assert a == b, (t, a, b); print('ok ', t, a)
eq(look(info()), (False, 2, 1264, 640, 1264, 205, 104, 30, 0), 'no file: bar on the left, everything else as before')
for k, w in (({'bar': 2}, (True, 2, 1264, 640, 1264, 205, 104, 30, 0)), ({'bar': 3}, (False, 1, 1264, 640, 1264, 205, 104, 30, 0)), ({'bar': 0}, (False, None, 1264, 640, 1264, 205, 104, 30, 0)),
             ({'bar': 1, 'res': 1, 'fps': 60}, (False, 2, 944, 480, 944, 205, 104, 60, 0)), ({'bar': 1, 'res': 2, 'size': 1, 'look': 2}, (False, 2, 1584, 800, 1584, 144, 73, 30, 1)),
             ({'bar': 9, 'res': 7, 'size': -3, 'fps': 45, 'look': 5}, (False, 2, 1264, 640, 1264, 205, 104, 30, 0))):
    put(**k); time.sleep(6.5); eq(look(info()), w, k)
i = info(); desc = i['hidDevices'][0]['hidDescriptor']
c = Conn(); pair_verify(c, acc_id, acc_pk)
h, b = c.rtsp('SETUP', 'rtsp://127.0.0.1/1', plistlib.dumps({'deviceID': 'AA:BB:CC:DD:EE:FF', 'name': 'T', 'model': 'iPhone15,2', 'timingPort': TIMING_PORT}, fmt=plistlib.FMT_BINARY)); assert b' 200' in h
put(bar=1, look=2); time.sleep(6.5); c.get('/info'); print('ok  light/dark alone keeps the session')
put(bar=2, look=2); t = time.time(); c.s.settimeout(12)
assert c.s.recv(100) == b''; print('ok  a new bar side ends the session after %.1f s' % (time.time() - t)); time.sleep(1)
s = open(os.environ['STAT']).read(); assert 'err=\n' in s and 'hmi=AVAILABLE' in s, s; print('ok  ended cleanly (no error for the screen)')
P
grep "display settings" "$tmp/d.log" | tail -3
