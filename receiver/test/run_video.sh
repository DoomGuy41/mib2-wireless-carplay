#!/bin/sh
# video over real sockets with a stand-in decoder: a burst after a stall, a large key frame, a decoder that refuses frames,
# one that never takes a frame, a damaged frame; and music that pauses by itself. Needs out-host/wcard_v2_host.
set -eu
here=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd); tmp=$(mktemp -d); port=5241
printf 'proto=1\nseq=1\nlive=1\nstatus=play\n' > "$tmp/np"
WCAR_HOST_NP="$tmp/np" WCAR_HOST_FAKE_AUDIO=1 WCAR_HOST_FAKE_VIDEO="$tmp/frames" WCAR_HOST_FAKE_STUCK=700 "$here/out-host/wcard_v2_host" -p $port -s "$tmp" -c 3939 -X \
  -l "$tmp/d.log" -S "$tmp/st" -K "$tmp/k" -Q "" -U "$tmp/in" -E "" -J $((port+11)) -W 1264 -H 640 -G 1264,640,8,0 & pid=$!
trap 'kill $pid 2>/dev/null; sleep 1; rm -rf "$tmp"' EXIT; sleep 2
T="$tmp" python3 - $port 3939 50257 "$here/test/loopback_media.py" <<'P'
import sys, os
src = open(sys.argv[4]).read(); T = os.environ['T']
exec(src[:src.index('for i, n in enumerate([')].replace("__file__", "sys.argv[4]"))
ctr = [0]
def frame(n, size, key=False, bad=False):
    nal = bytes([0x65 if key else 0x41]) + b'\xa5' * (size - 5) + struct.pack('>I', n)
    pt = struct.pack('>I', len(nal)) + nal; hd = scr_header(len(pt) + 16, 0)
    ct = ChaCha20Poly1305(skey).encrypt(nonce64(ctr[0]), pt, hd); ctr[0] += 1
    return hd + (ct[:20] + bytes([ct[20] ^ 1]) + ct[21:] if bad else ct)
got = lambda: [int(x) for x in open(T + '/frames').read().split()]
log = lambda: open(T + '/d.log', errors='replace').read()
def ok(c, t): print('ok  ' if c else 'FAIL', t); assert c, (t, got()[-20:], log()[-1500:])
scr.sendall(frame(0, 60000, True)); time.sleep(.3)
scr.sendall(b''.join(frame(i, 300 + i % 900) for i in range(1, 501))); time.sleep(2)
ok(got() == list(range(501)), 'burst of 500 frames after a stall, with a decoder that refuses now and then: all there, in order')
scr.sendall(frame(501, 400000, True)); time.sleep(.6); ok(got()[-1] == 501, 'key frame of 400 KB (left out before)')
scr.sendall(frame(502, 900, bad=True) + b''.join(frame(i, 500) for i in range(503, 510))); time.sleep(.4)
ok(got()[-1] == 501 and 'forceKeyFrame requested (a frame was lost)' in log(), 'damaged frame: key frame asked, the good picture stays')
scr.sendall(frame(510, 30000, True) + frame(511, 500)); time.sleep(.3); ok(got()[-2:] == [510, 511] and 'picture whole again' in log(), 'key frame: goes on')
scr.sendall(b''.join(frame(i, 500) for i in range(690, 706))); time.sleep(1.5)
ok(got()[-1] == 699 and 'frame lost (decoder busy' in log(), 'a frame the decoder never takes: given up after half a second'); time.sleep(.8)
scr.sendall(frame(706, 500)); time.sleep(.4); ok(got()[-1] == 706, 'no key frame comes: picture goes on after 1.5 s')
scr.sendall(frame(707, 20000, True) + frame(708, 400)); time.sleep(.3); ok(got()[-2:] == [707, 708], 'whole again')
# music that pauses by itself
import re
vec = open(os.path.join(os.path.dirname(sys.argv[4]), 'aac_vectors.h')).read()
lens = [int(x) for x in re.search(r'AAC_VEC_LEN\[\] = \{([^}]*)\}', vec).group(1).split(',')]
blob = bytes(int(x, 16) for x in re.findall(r'0x([0-9a-f]{2})', vec.split('AAC_VEC_DATA[] = {', 1)[1]))
head, body = c.rtsp('SETUP', 'rtsp://127.0.0.1/1', plistlib.dumps({'streams': [{'type': 102, 'audioType': 'media', 'audioFormat': 0x800000, 'streamConnectionID': 81}]}, fmt=plistlib.FMT_BINARY))
p102 = {d['type']: d for d in plistlib.loads(body)['streams']}[102]['dataPort']; mkey = ds_key(81); u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); off = 0
for s, l in enumerate(lens[:12]):
    r = bytes([0x80, 0x66]) + struct.pack('>HII', 3000 + s + (5 if s > 6 else 0), 1024 * s, 1)
    u.sendto(r + ChaCha20Poly1305(mkey).encrypt(nonce64(s), blob[off:off + l], r[4:]) + struct.pack('<Q', s), ('127.0.0.1', p102)); off += l; time.sleep(.3 if s == 5 else .08)
open(T + '/np', 'w').write('proto=1\nseq=2\nlive=1\nstatus=pause\n'); 
for _ in range(12): time.sleep(.25); scr.sendall(frame(709 + _, 200))
ok('the music paused by itself' in log(), 'music paused a second after its start: play sent')
time.sleep(8); scr.sendall(frame(730, 200)); time.sleep(.5); m = re.findall(r'link: .*', log()); ok(m and ' 5 sound packet(s) lost' in ''.join(m), 'report: ' + (m[0] if m else '-'))
P
