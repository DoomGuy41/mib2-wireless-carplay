#!/bin/sh
# D-131: cablequiet against a pretend USB library: only while held, only after usblauncher's own choice, and everything given back
set -eu
here=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd); t=$(mktemp -d "${TMPDIR:-/tmp}/cq.XXXXXX"); pid=""
trap '[ -z "$pid" ] || { kill $pid; wait $pid || true; } 2>/dev/null; rm -r "$t"' EXIT
C="${CC:-clang} -std=gnu11 -O1 -g -Wall -Wextra -Werror"
$C -shared -fPIC -Wno-unused-parameter -o "$t/libfake.so" "$here/test/fake_usbdi.c" -lpthread
$C -DWCAR_HOST -DUSBDI="\"$t/libfake.so\"" -I"$here/src" -I"$here/crypto" -o "$t/cq" "$here/src/cablequiet.c" "$here/src/plat.c" -ldl
FAKE_DIR="$t" "$t/cq" -f "$t/hold" -l "$t/cq.log" & pid=$!
n=0; until grep -q ready "$t/cq.log" 2>/dev/null; do n=$((n+1)); [ $n -lt 150 ] || { echo "  FAIL the helper did not start"; exit 1; }; sleep 0.1; done   # macOS may hold a new program's first start
is() { got=$(tr '\n' ',' < "$t/usb.log" 2>/dev/null || true); : > "$t/usb.log"; if [ "$got" = "$2" ]; then echo "  ok   $1"; else echo "  FAIL $1: '$got', expected '$2'"; cat "$t/cq.log"; exit 1; fi; }
: > "$t/usb.log"; : > "$t/phone"; sleep 0.7; is "not held: the USB side is left alone" ""
rm "$t/phone"; : > "$t/hold"; sleep 0.8; is "held: watching" "connect 0,"
: > "$t/phone"; sleep 0.8; is "plugged in: usblauncher's choice, then charging only" "launcher 2,config 1,"
rm "$t/phone"; sleep 0.3; : > "$t/phone"; sleep 0.8; is "plugged in again" "launcher 2,config 1,"
rm "$t/hold"; sleep 0.4; is "released: its configuration back, connection closed" "config 2,disconnect 0,"
sleep 0.5; is "and nothing more" ""
kill -0 $pid; ! grep -q "WRONG" "$t/usb.log"; echo "check_cablequiet: PASS"
