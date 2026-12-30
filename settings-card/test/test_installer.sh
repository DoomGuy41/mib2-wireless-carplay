#!/bin/bash
# test_installer.sh [SHELL] : card/mod/command.sh against a fake unit. Needs the finished card (build.sh) and your unit's own
# start script in unit-files/mnt/app/eso/hmi/lsd/lsd.sh. SHELL = mksh, ksh ... (the unit has pdksh)
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SH=${1:-mksh}; b=$(mktemp -d); M=${CARD:-$here/../out}/mod; F=$here/../../unit-files/mnt/app/eso/hmi/lsd/lsd.sh; STOCK=$b/lsd.sh; bad=0
grep -q "^trial.env " "$M/wcarui/files.txt" || { echo "FAIL trial.env is not in files.txt"; exit 1; }
[ -f "$F" ] && [ -f "$M/wcarui/ClusterText.jar" ] || { echo "missing: $F or the finished card"; exit 1; }
sed '/Xbootclasspath\/p:.*ClusterText.jar/d' "$F" > "$STOCK"      # the card starts from the original script, without the line of the permanent install
printf '#!/bin/sh\necho "ARM_SELFTEST ALL PASS"\n' > $b/self; chmod +x $b/self; mkdir -p $b/bin; printf '#!/bin/sh\nshift 2; exec "$@"\n' > $b/bin/on; printf '#!/bin/sh\n[ -f %s/running ] && echo wcard_v2\nexit 0\n' $b > $b/bin/pidin; chmod +x $b/bin/*
new() { u=$b/u$RANDOM$RANDOM; mkdir -p $u/app/eso/hmi/lsd/jars $u/per/var $u/ota $u/etc $u/shm $u/sd; cp $STOCK $u/app/eso/hmi/lsd/lsd.sh; cp -r $M $u/sd/; sed -i "s#^export PATH=#export PATH=$b/bin:#" $u/sd/mod/command.sh; L=$u/app/eso/hmi/lsd/lsd.sh; J=$u/app/eso/hmi/lsd/jars; }
run() { env T_SD=$1 T_APP=$u/app T_PER=$u/per T_OTA=$u/ota T_ETC=$u/etc T_SHMEM=$u/shm T_SELF=${SELF:-$b/self} T_MOUNT=true $SH -c '. '$1'/mod/command.sh; echo launcher-continues' > $u/out 2>&1; }
go() { [ -n "$1" ] && echo $1 > $u/sd/mod/wcarui/mode.txt; run $u/sd; }
ck() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; tail -5 $u/out; bad=1; fi; }
full='grep -q INSTALLED $u/out && [ "$(grep -c "WCAR-BEGIN v3" $L)" = 1 ] && ! grep -q "CPNP-\|CPOP-" $L && $SH -n $L && cmp -s $J/ClusterText.jar $M/wcarui/ClusterText.jar && cmp -s $u/app/wcarui/ui.sh $M/wcarui/ui.sh && cmp -s $u/app/wcarui/w2/wcard_v2 $M/wcarui/w2/wcard_v2 && cmp -s $L.wcar_orig $STOCK && [ ! -f $J/CarPlayNowPlaying.jar ] && [ ! -f $J/CarPlayBehindPopups.jar ]'
gone='grep -q "original interface restored" $u/out && cmp -s $L $STOCK && [ -z "$(ls $J)" ] && [ ! -d $u/app/wcarui ] && [ ! -f $L.wcar_orig ] && [ -z "$(ls $u/ota)" ]'
new; go; ck "install on the original unit" "$full && grep -q launcher-continues \$u/out"; go; ck "again" "$full"; mkdir -p $u/ota/wcar_state; : > $u/ota/wcar_auto; : > $u/ota/wcar_state/wcar_v2.id; go restore; ck "restore" "$gone"; go restore; ck "restore again" "$gone"
new; sed -i 's/H29.319.75-HIGH2GP_EU/H29.111.11/' $L; cp $L $u/k; go; ck "other firmware refused" 'grep -q "other firmware" $u/out && cmp -s $L $u/k'
new; sed -i '3i #-Xbootclasspath/p:x.jar' $L; cp $L $u/k; go; ck "unknown patch refused" 'grep -q "another patch" $u/out && cmp -s $L $u/k'
new; go; sed -i '/^#WCAR-END/d' $L; cp $L $u/k; go; ck "half a block refused" 'grep -q "another patch" $u/out && cmp -s $L $u/k'
new; echo x >> $u/sd/mod/wcarui/w2/iap2btd; go; ck "damaged card refused" 'grep -q damaged $u/out && cmp -s $L $STOCK && [ ! -d $u/app/wcarui ]'
new; SELF=false; go; ck "failed self-test refused" 'grep -q "self-test did not pass" $u/out && cmp -s $L $STOCK && [ ! -d $u/app/wcarui ]'; SELF=
new; : > $b/running; go; ck "running session refused" 'grep -q "is running" $u/out && cmp -s $L $STOCK'; mv $b/running $b/r_
h=$b/hook.sh; mkdir -p $b/ui; printf 'echo started > %s/ui.on\n' $b > $b/ui/ui.sh; : > $b/j.jar
sed "s#/mnt/app/eso/hmi/lsd/jars/ClusterText.jar#$b/j.jar#; s#/mnt/persist/var/wcar.try#$b/try#; s#sleep 90#sleep 1#; s#/mnt/app/wcarui#$b/ui#g" $M/wcarui/hook.txt > $h
r() { $SH -c "$1; BOOTCLASSPATH=base; . $h"'; echo "$BOOTCLASSPATH"' 2>/dev/null | tail -1; }
a=$(r :); sleep 2; ck "start: patch and starter" '[ "$a" != base ] && [ -f $b/ui.on ] && [ ! -f $b/try ]'; mv $b/ui.on $b/ui.was
: > $b/try; a=$(r :); sleep 1; ck "after a failed start: neither" '[ "$a" = base ] && [ ! -f $b/ui.on ]'; a=$(r RUN_MODE=swdl); sleep 1; ck "update mode: neither" '[ "$a" = base ] && [ ! -f $b/ui.on ]'
echo "$SH: $([ $bad = 0 ] && echo ALL OK || echo PROBLEMS)"
exit $bad
