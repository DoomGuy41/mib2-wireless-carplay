#!/bin/sh
# @APP@ - ui.sh - starts and stops wireless CarPlay for the tick boxes on App-Connect > Settings.  No SD card, no menu needed.
# Started by lsd.sh next to the interface (never in update mode, never on a fallback start).  Runs on the multimedia processor.
#   /dev/shmem/wcar_ui.req   written by the interface: start | stop
#   /dev/shmem/wcar_ui.txt   read by the interface:    off | starting | on | stopping | error <reason>
#   /mnt/ota/wcar_auto       exists = start by itself after every start of the unit
#   /mnt/ota/wcar_display    the owner's choices for the CarPlay picture (written by the interface, read by wcard_v2)
# With the automatic start our Bluetooth module is put in place before the car starts its Bluetooth (early): nothing has to be
# restarted for it, which used to take more than a minute.
# The session itself runs from a RAM copy (/ramdisk/wcar).  Only the pairing is written to the unit (/mnt/ota/wcar_state).
export PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:/eso/bin:$PATH
unset LD_PRELOAD
R=${U_ROOT:-/mnt/app/wcarui}; RUN=${U_RUN:-/ramdisk/wcar}; S=${U_SHMEM:-/dev/shmem}; O=${U_OTA:-/mnt/ota}; CFG=${U_CFG:-/etc/mm/iap2.cfg}
UAP=${U_UAP:-/mnt/app/armle/sbin/uaputl}; SDS=${U_SDS:-/fs/sda0 /fs/sdb0}; TICK=${U_TICK:-2}; SLOW=${U_SLOW:-0.5}; EB=${U_ESOBIN:-/eso/bin}
W=$RUN/w2; REQ=$S/wcar_ui.req; ST=$S/wcar_ui.txt; PID=$S/wcar_ui.pid; P=$O/wcar_state
IPID=""; STARTS=0; T=0; T0=0; STATE=off; EARLY=0; NAME=""

size() { set -- $(wc -c < "$1" 2>/dev/null); echo "${1:-0}"; }
# T: seconds since this starter began
ulog() { T=$SECONDS; echo "$T $*" >> $RUN/ui.log 2>/dev/null; }
st()   { STATE="$*"; echo "$STATE" > $ST 2>/dev/null; ulog "state: $STATE"; }
asked() { [ -f $REQ ] && { r=""; read r < $REQ; rm -f $REQ; [ "$r" = "$1" ] && return 0; }; return 1; }
up()   { [ -s $W/wcard_v2.pid ] && read dp < $W/wcard_v2.pid && [ -n "$dp" ] && kill -0 "$dp" 2>/dev/null && return 0; pidin ar 2>/dev/null | grep '[w]card_v2 -p' >/dev/null; }          # not its short self-check (-t)
alive() { [ -n "$IPID" ] && kill -0 "$IPID" 2>/dev/null; }

bt_up() { pidin ar 2>/dev/null | grep '[b]tstack' >/dev/null; }
# the overlay the car's Bluetooth launcher looks for, and the markers our module reads when it is loaded
early() {
	bt_up && { ulog "early: the car's Bluetooth is already running"; return 1; }
	[ -d $EB/PhoneCustomer ] && { ulog "early: $EB/PhoneCustomer exists already"; return 1; }
	mkdir -p $W/PhoneCustomer 2>/dev/null
	for f in PhoneCustomer/btstack PhoneCustomer/libbtiap.so pmlink; do
		cp $R/w2/$f $W/$f 2>/dev/null; n=$(sed -n "s#^$f ##p" $R/files.txt); [ "$(size $W/$f)" = "$n" ] || { ulog "early: $f not copied"; return 1; }
	done
	chmod 755 $W/pmlink $W/PhoneCustomer/* 2>/dev/null
	rm -f $S/wcar_btconnect.req; : > $S/btiap.log; for f in active discoverable connect; do echo 1 > $S/btiap.$f; done
	$W/pmlink add $W/PhoneCustomer $EB/PhoneCustomer >> $RUN/ui.log 2>&1
	if ! head -1 $EB/PhoneCustomer/btstack 2>/dev/null | grep '^#!' >/dev/null; then ulog "early: not visible"; early_off; return 1; fi
	# a Bluetooth that came up at this very moment may or may not have it: install.sh looks whether the module was really loaded
	bt_up && ulog "early: the car's Bluetooth started at the same time"
	echo dir > $S/btiap.early                 # install.sh: do not restart Bluetooth, the module is in it already
	EARLY=1; ulog "early: in place before the car's Bluetooth"; return 0
}
early_off() { $W/pmlink del $EB/PhoneCustomer > /dev/null 2>&1; for f in early active discoverable connect; do rm -f $S/btiap.$f; done; EARLY=0; }

payload() {
	mkdir -p $W/PhoneCustomer $P 2>/dev/null
	while read f n; do
		[ "$(size $W/$f)" = "$n" ] || cp $R/w2/$f $W/$f 2>/dev/null
		[ "$(size $W/$f)" = "$n" ] || { ulog "payload: $f damaged or no room"; return 1; }
	done < $R/files.txt
	chmod 755 $W/wcard_v2 $W/iap2btd $W/pmlink $W/*.sh $W/PhoneCustomer/* 2>/dev/null
	for f in wcar_v2.id wcar_phones.txt; do [ -s $P/$f ] && [ ! -f $W/$f ] && cp $P/$f $W/$f; done
	: > $RUN/saved
	return 0
}
# a newly paired iPhone is kept for the next starts
keep() {
	for f in wcar_v2.id wcar_phones.txt; do
		[ -s $W/$f ] || continue
		[ "$(cat $W/$f 2>/dev/null)" = "$(cat $P/$f 2>/dev/null)" ] && continue
		cp $W/$f $P/$f.new && [ "$(size $P/$f.new)" = "$(size $W/$f)" ] && mv -f $P/$f.new $P/$f && ulog "pairing saved: $f"
	done
}
# only while our card is in (folder mod/wcarui/logs): the logs without passwords or keys
logs() {
	for s in $SDS; do
		[ -f $s/mod/wcarui/ui.sh ] || continue          # our card is in
		mount -uw $s 2>/dev/null
		[ -d $s/mod/wcarui/logs ] || mkdir $s/mod/wcarui/logs 2>/dev/null
		for f in $RUN/ui.log $W/install.log $W/iap2btd.log $W/wcard_v2.log $S/btiap.log $S/wcarhmi.log; do [ -f $f ] && cp $f $s/mod/wcarui/logs/ 2>/dev/null; done
		return 0
	done
}
trim() { for f in $W/*.log $W/events.txt $W/diag.txt $RUN/ui.log $S/btiap.log; do [ -f $f ] && [ "$(size $f)" -gt 400000 ] && : > $f; done; }

# the car's own hotspot, read now: a changed name or password needs nothing from the owner
config() {
	ss=$($UAP -i uap0 sys_cfg_ssid 2>/dev/null | sed -n 's/^SSID = //p'); k=$($UAP -i uap0 sys_cfg_wpa_passphrase 2>/dev/null | sed -n 's/^WPA passphrase = //p')
	NAME="$ss"
	[ -n "$ss" ] && [ -n "$k" ] || return 1
	{ sed '/^\[WiFi\]/,$d' $CFG; echo ""; echo "[WiFi]"; echo "enable=yes"; echo "id=6"; echo "name=WiFi"; echo "carplay=yes"
	  echo "SSID=$ss"; echo "Passphrase=$k"; echo "SecurityType=WPA2"; echo "Channel=11"; } > $W/iap2.cfg
	grep '^Channel=11' $W/iap2.cfg >/dev/null
}

# right after the start the Wi-Fi chip still has its factory name until the unit has set it up: wait for the name of the last session,
# read twice; without one (or when the owner renamed it) until the unit has been up a while
ready() {
	grep '^\[transport\]' $CFG >/dev/null 2>&1 && config || return 1
	last=$(cat $P/ssid 2>/dev/null)
	T=$SECONDS; if [ "$NAME" != "$last" ]; then [ $T -ge ${U_SETTLE:-30} ] || return 1; fi
	was="$ss$k"; sleep 0.3; config && [ "$ss$k" = "$was" ]
}

launch() {
	STARTS=$((STARTS+1)); T0=$T
	for f in install iap2btd wcard_v2; do [ -f $W/$f.log ] && mv -f $W/$f.log $W/$f.last 2>/dev/null; done
	rm -f $W/wcard_v2.pid
	WCAR_T0=$SECONDS WCAR_RUN=u$RANDOM W2_FOREGROUND=1 /bin/sh $W/install.sh $W > $RUN/session.out 2>&1 < /dev/null &
	IPID=$!; ulog "start $STARTS, pid $IPID"
}
ses_on() {   # $1 = how long to wait for Bluetooth and the hotspot, seconds
	st starting; STARTS=0
	payload || { st error files; return 1; }
	w0=$SECONDS; while [ $((SECONDS-w0)) -lt $1 ]; do bt_up && ready && break; sleep $SLOW; asked stop && { st off; return 0; }; done
	grep '^\[transport\]' $CFG >/dev/null || { st error settings; return 1; }
	config || { st error hotspot; return 1; }
	up && /bin/sh $W/uninstall.sh $W > /dev/null 2>&1
	launch; w0=$SECONDS
	while [ $((SECONDS-w0)) -lt ${U_MAX:-180} ]; do
		sleep $SLOW
		asked stop && { ses_off; return 0; }
		up && { st on; [ -n "$NAME" ] && echo "$NAME" > $P/ssid 2>/dev/null; ulog "up after $((SECONDS-w0)) s"; return 0; }
		alive || break
	done
	ulog "no session: $(tail -1 $RUN/session.out 2>/dev/null)"; ses_off; st error start; logs; return 1
}
ses_off() {
	st stopping
	alive && kill -9 $IPID 2>/dev/null       # never SIGTERM a script here: this shell passes it on to the whole unit
	/bin/sh $W/uninstall.sh $W > /dev/null 2>&1
	IPID=""; EARLY=0; keep; logs; st off
}

mkdir -p $RUN 2>/dev/null
if [ -s $PID ]; then read p < $PID; [ "$p" != "$$" ] && kill -0 "$p" 2>/dev/null && exit 0; fi      # the interface restarted: one starter is enough
echo $$ > $PID; rm -f $REQ; : > $RUN/ui.log; ulog "@APP@"
st off
if [ -f $O/wcar_auto ]; then early; ses_on 150 || { [ "$EARLY" = 1 ] && early_off; }; fi
n=0; TRIES=0; ERRAT=0
while :; do
	sleep $TICK; T=$SECONDS; n=$((n+1))
	if [ -f $REQ ]; then
		r=""; read r < $REQ; rm -f $REQ
		case "$r" in
			start) [ "$STATE" = on ] || ses_on 40;;
			stop)  [ "$STATE" = off ] || ses_off;;
		esac
	fi
	# a start that failed is tried again by itself (it used to stay off until the next drive or a touch of the tick box)
	case "$STATE" in
		error*) [ -f $O/wcar_auto ] || continue
			[ $ERRAT = 0 ] && ERRAT=$T
			if [ $((T-ERRAT)) -ge ${U_AGAIN:-60} ] && [ $TRIES -lt 10 ]; then TRIES=$((TRIES+1)); ERRAT=0; ulog "trying again ($TRIES)"; ses_on 40; fi
			continue;;
		on) ERRAT=0;;
		*) ERRAT=0; continue;;
	esac
	if ! alive; then
		keep
		[ -f $S/btiap.active ] || EARLY=0         # its own clean-up put the car's Bluetooth back
		if [ $STARTS -lt 4 ]; then ulog "the session ended by itself"; config; launch
		else ulog "four sessions ended by themselves"; ses_off; st error stopped; fi
	elif [ $((n%${U_KEEP:-15})) = 0 ]; then
		# copying logs to the card every 20 s disturbed the music: every two minutes, and at the end
		keep; trim; [ $((n%${U_LOGS:-60})) = 0 ] && logs; [ $((T-T0)) -ge 600 ] && { STARTS=1; TRIES=0; }
	fi
done
