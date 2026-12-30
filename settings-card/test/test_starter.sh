#!/bin/bash
# test_starter.sh [SHELL] : the starter (card/mod/wcarui/ui.sh) against a fake unit. SHELL = mksh, ksh ... (the unit has pdksh)
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SH=${1:-mksh}; b=$(mktemp -d); mkdir -p $b/r/w2/PhoneCustomer $b/shm $b/ota $b/bin $b/sd/mod/wcarui $b/run; : > $b/sd/mod/wcarui/ui.sh; C=$here/../card/mod/wcarui; bad=0
ck() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; cat $b/run/ui.log; cat $b/shm/wcar_ui.txt; bad=1; fi; }
wt() { i=0; while [ $i -lt ${2:-60} ]; do [ "$(cat $b/shm/wcar_ui.txt 2>/dev/null)" = "$1" ] && return 0; sleep 0.25; i=$((i+1)); done; return 1; }
for f in wcard_v2 iap2btd pmlink; do echo "x$f" > $b/r/w2/$f; done; echo "wrapper" > $b/r/w2/PhoneCustomer/btstack
cat > $b/r/w2/install.sh <<I
#!/bin/sh
[ -f $b/fail ] && { echo "ABORT: test"; exit 1; }
grep -q "^SSID=My Car" \$1/iap2.cfg || exit 1
echo run >> $b/runs; : > $b/daemon; echo id1 > \$1/wcar_v2.id; echo "log" > \$1/install.log
trap 'exit 0' TERM; while [ ! -f $b/die ]; do sleep 0.2; done; mv $b/die $b/died; exit 0
I
printf '#!/bin/sh\n[ -f %s/daemon ] && mv %s/daemon %s/gone\necho un >> %s/runs\n' $b $b $b $b > $b/r/w2/uninstall.sh
(cd $b/r/w2; find . -type f | sed 's#^\./##' | while read f; do echo "$f $(stat -c %s $f)"; done) > $b/r/files.txt
printf '#!/bin/sh\necho "1 /eso/bin/apps/btstack"\n[ -f %s/daemon ] && echo "2 wcard_v2 -p 5100"\nexit 0\n' $b > $b/bin/pidin
printf '#!/bin/sh\n[ -f %s/nohot ] && exit 0\ncase "$3" in *ssid) echo "SSID = My Car";; *) echo "WPA passphrase = secret12";; esac\n' $b > $b/bin/uap
printf '#!/bin/sh\nexit 0\n' > $b/bin/mount; chmod +x $b/bin/*
printf '[transport]\na=1\n\n[nowplaying]\nenable=yes\n' > $b/cfg
sed "s#^export PATH=#export PATH=$b/bin:#" $C/ui.sh > $b/ui.sh
go() { U_ROOT=$b/r U_RUN=$b/run U_SHMEM=$b/shm U_OTA=$b/ota U_CFG=$b/cfg U_UAP=$b/bin/uap U_SDS=$b/sd U_TICK=0.2 U_SLOW=0.3 U_SETTLE=1 U_MAX=6 U_AGAIN=2 $SH $b/ui.sh > $b/out 2>&1 < /dev/null & UP=$!; }
go; ck "idle after start" 'wt off'
echo start > $b/shm/wcar_ui.req; ck "start" 'wt on && [ -f $b/daemon ]'; ck "hotspot name read from the unit, stock settings kept" 'grep -q "^SSID=My Car" $b/run/w2/iap2.cfg && grep -q "^\[nowplaying\]" $b/run/w2/iap2.cfg'
echo stop > $b/shm/wcar_ui.req; ck "stop" 'wt off && [ ! -f $b/daemon ]'; ck "pairing kept on the unit" '[ "$(cat $b/ota/wcar_state/wcar_v2.id)" = id1 ]'; ck "logs on the card, no password" '[ -f $b/sd/mod/wcarui/logs/install.log ] && ! grep -rq secret12 $b/sd'
echo start > $b/shm/wcar_ui.req; wt on; n=$(grep -c run $b/runs); : > $b/die; sleep 2; ck "a session that ends is started again" '[ $(grep -c run $b/runs) -gt $n ] && wt on'
for k in 1 2 3 4; do : > $b/die; sleep 1.5; done; ck "gives up after four" 'wt "error stopped"'
echo start > $b/shm/wcar_ui.req; ck "start again by hand" "wt on"
go2() { U_ROOT=$b/r U_RUN=$b/run U_SHMEM=$b/shm U_OTA=$b/ota U_TICK=0.2 $SH $b/ui.sh; }; go2; ck "second copy leaves at once" 'kill -0 $UP && [ "$(cat $b/shm/wcar_ui.txt)" = on ]'
echo stop > $b/shm/wcar_ui.req; wt off; : > $b/nohot; echo start > $b/shm/wcar_ui.req; ck "hotspot off is named" 'wt "error hotspot" 260'; mv $b/nohot $b/nohot_; : > $b/fail; echo start > $b/shm/wcar_ui.req; ck "failed start is named" 'wt starting; wt "error start" 100'; mv $b/fail $b/fail_
echo start > $b/shm/wcar_ui.req; ck "works after errors" 'wt starting; wt on 100'; echo stop > $b/shm/wcar_ui.req; wt off
echo x >> $b/r/w2/pmlink; echo x >> $b/run/w2/pmlink; echo start > $b/shm/wcar_ui.req; ck "damaged file refused" 'wt "error files"'; kill $UP; sleep 2; echo xpmlink > $b/r/w2/pmlink
: > $b/ota/wcar_auto; : > $b/fail; go; ck "automatic start that fails" 'wt "error start" 100'; mv $b/fail $b/fail_; ck "is tried again by itself" 'wt on 100'; kill $UP; : > $b/die
echo "$SH: $([ $bad = 0 ] && echo ALL OK || echo PROBLEMS)"
exit $bad
