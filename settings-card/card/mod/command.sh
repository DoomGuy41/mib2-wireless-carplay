#!/bin/ksh
# =====================================================================================
#  CarPlay settings in App-Connect: wireless CarPlay, CarPlay behind pop-ups, song on the cluster.
#  VW Discover Pro G13, train MHI2_ER_VWG13_K4525 only.  Installer for M.I.B.
#  Wireless part built from https://github.com/devkapa/mib2-wireless-carplay (GPL-3.0).
#
#  /mod/wcarui/mode.txt:
#   install  puts everything on the unit (backup, verified), then asks for a restart.  Replaces the earlier cards
#            (wireless trial, now playing, pop-ups).  Afterwards the menu and the card are not needed any more.
#   restore  puts the original start script back and removes everything this card and the earlier ones installed
#  Written to be SOURCED (never calls exit).  Log: /mod/wcarui/command.log
# =====================================================================================
export PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:/net/mmx/bin:/net/mmx/usr/bin:/net/mmx/mnt/app/armle/bin:/net/mmx/mnt/app/armle/usr/bin:$PATH

w_log()  { echo "$*"; [ -n "$w_LOGF" ] && echo "$*" >> $w_LOGF 2>/dev/null; }
w_ro()   { [ "$w_RW" = 1 ] && { sync 2>/dev/null; $w_MOUNT -ur $w_APP 2>/dev/null; w_RW=0; }; return 0; }
w_fail() { w_log "!!! STOPPED: $*"; w_ro; return 1; }
w_rw()   { $w_MOUNT -uw $w_APP 2>>$w_LOGF && w_RW=1; }
w_size() { set -- $(wc -c < "$1" 2>/dev/null); echo "${1:-0}"; }
w_same() { [ -f "$1" ] && [ -f "$2" ] && [ "$(w_size "$1")" != 0 ] && [ "$(w_size "$1")" = "$(w_size "$2")" ]; }
w_text() { [ "$(cat "$1" 2>/dev/null)" = "$(cat "$2" 2>/dev/null)" ] && w_same "$1" "$2"; }   # text files: full comparison
# copy next to the target, check, then swap in: w_put SRC DST
w_put()  {
	rm -f "${2:?}.new" 2>/dev/null
	cp "$1" "$2.new" 2>>$w_LOGF && w_same "$1" "$2.new" && chmod 777 "$2.new" && mv -f "$2.new" "$2" 2>>$w_LOGF && w_same "$1" "$2" && return 0
	rm -f "${2:?}.new" 2>/dev/null; return 1
}
w_card() {
	for w_d in $T_SD $VOLUME /fs/sda0 /fs/sdb0 /fs/usb0_0 /net/mmx/fs/sda0 /net/mmx/fs/sdb0 /net/mmx/fs/usb0_0; do
		[ -f "$w_d/mod/wcarui/ClusterText.jar" ] && { echo "$w_d"; return 0; }
	done
	return 1
}
w_mmx()  { if [ "$w_LOCAL" = 1 ]; then "$@"; else on -f mmx "$@"; fi; }          # run on the multimedia processor
w_run()  { w_mmx pidin ar 2>/dev/null | grep '[w]card_v2' >/dev/null; }
# a running session is asked to stop, like its tick box does
w_quit() {
	w_run || return 0
	w_log "stopping wireless CarPlay (up to a minute) ..."
	w_mmx sh -c "echo stop > ${T_SHMEM:-/dev/shmem}/wcar_ui.req"
	w_i=0; while [ $w_i -lt ${T_QUIT:-45} ]; do sleep 2; w_i=$((w_i+1)); w_run || { sleep ${T_CALM:-10}; return 0; }; done
	return 1
}
w_cnt()  { grep -c "$1" "$2" 2>/dev/null; }
w_MARK="clustertext.on wcarhmi.on wcarhmi.canvas wcarhmi.cptile wcarhmi.btfull"
w_OLDJARS="CarPlayNowPlaying.jar CarPlayBehindPopups.jar"
w_J='^\$J9 \$VMOPTIONS \$BOOTCLASSPATH -jxe \$HMI_JXE &'

# the start script without the blocks of this card and the earlier ones: w_clean SRC DST
w_clean() {
	for w_b in WCAR CPNP CPOP; do [ "$(w_cnt "^#$w_b-BEGIN" $1)" = "$(w_cnt "^#$w_b-END" $1)" ] || return 1; done
	sed -e '/^#WCAR-BEGIN/,/^#WCAR-END/d' -e '/^#CPNP-BEGIN/,/^#CPNP-END/d' -e '/^#CPOP-BEGIN/,/^#CPOP-END/d' $1 > $2 2>>$w_LOGF
	[ "$(w_cnt "$w_J" $2)" = 1 ] && ! grep "Xbootclasspath/p:" $2 >/dev/null && sh -n $2 2>>$w_LOGF
}

w_install() {
	w_log "--- install"
	w_quit || { w_fail "wireless CarPlay is running. Switch it off (or restart the unit), then run this again."; return 1; }
	grep "H29.319.75-HIGH2GP_EU" $w_LSD/lsd.sh >/dev/null || { w_fail "other firmware: this card is only for MHI2_ER_VWG13_K4525. Nothing changed."; return 1; }
	read w_n < $w_P/jar_size.txt; [ "$(w_size $w_P/ClusterText.jar)" = "$w_n" ] || { w_fail "a file on the card is damaged: copy the card again. Nothing changed."; return 1; }
	while read w_f w_n; do [ "$(w_size $w_P/w2/$w_f)" = "$w_n" ] || { w_fail "$w_f on the card is damaged: copy the card again. Nothing changed."; return 1; }; done < $w_P/files.txt
	w_clean $w_LSD/lsd.sh $w_P/lsd.base || { w_fail "the start script holds another patch or is not the expected one. Nothing changed."; return 1; }
	w_N=$(grep -n "$w_J" $w_P/lsd.base); w_N=${w_N%%:*}; w_N=$((w_N-2))          # above the library preload that belongs to Java only
	sed -n "${w_N}p" $w_P/lsd.base | grep '^export LD_PRELOAD=' >/dev/null || { w_fail "the start script is not the expected one. Nothing changed."; return 1; }
	{ sed -n "1,$((w_N-1))p" $w_P/lsd.base; cat $w_P/hook.txt; sed -n "$w_N,\$p" $w_P/lsd.base; } > $w_P/lsd.sh.new 2>>$w_LOGF
	[ "$(w_size $w_P/lsd.sh.new)" = $(( $(w_size $w_P/lsd.base) + $(w_size $w_P/hook.txt) )) ] && [ "$(w_cnt 'WCAR-' $w_P/lsd.sh.new)" = 2 ] && [ "$(w_cnt "$w_J" $w_P/lsd.sh.new)" = 1 ] && sh -n $w_P/lsd.sh.new 2>>$w_LOGF \
		|| { w_fail "the new start script did not pass its check. Nothing changed."; return 1; }
	w_log "checking the encryption on this unit (about a minute) ..."
	w_mmx ${T_SELF:-$w_M/wcar_selftest} > $w_P/selftest.out 2>&1
	grep 'ARM_SELFTEST ALL PASS' $w_P/selftest.out >/dev/null || { w_fail "the self-test did not pass (selftest.out). Nothing changed."; return 1; }
	mkdir -p $w_P/backup 2>/dev/null
	if [ -f $w_P/backup/lsd.sh ] && ! w_text $w_P/backup/lsd.sh $w_P/lsd.base; then mv $w_P/backup/lsd.sh $w_P/backup/lsd.sh.older; fi
	cp $w_P/lsd.base $w_P/backup/lsd.sh 2>>$w_LOGF && w_text $w_P/lsd.base $w_P/backup/lsd.sh || { w_fail "backup on the card failed. Nothing changed."; return 1; }
	w_log "backup on the card: OK"
	w_rw || { w_fail "cannot make /mnt/app writable. Nothing changed."; return 1; }
	# the files of the wireless part first: nothing uses them before the start script changes
	mkdir -p $w_UI/w2/PhoneCustomer
	while read w_f w_n; do w_put $w_P/w2/$w_f $w_UI/w2/$w_f || { w_fail "copy of $w_f failed (storage full?). The unit starts as before."; return 1; }; done < $w_P/files.txt
	for w_f in files.txt ui.sh; do w_put $w_P/$w_f $w_UI/$w_f || { w_fail "copy of $w_f failed. The unit starts as before."; return 1; }; done
	w_log "wireless part: OK"
	w_put $w_P/backup/lsd.sh $w_ORIG || { w_fail "backup on the unit failed. The unit starts as before."; return 1; }
	w_put $w_P/ClusterText.jar $w_LSD/jars/ClusterText.jar || { w_fail "copy of the interface file failed (storage full?). Run this again, or restore."; return 1; }
	for w_f in $w_MARK; do : > $w_LSD/jars/$w_f; done
	if ! w_put $w_P/lsd.sh.new $w_LSD/lsd.sh; then
		w_put $w_ORIG $w_LSD/lsd.sh; w_fail "the start script could not be written; the original was put back"; return 1
	fi
	for w_f in $w_OLDJARS; do rm -f "${w_LSD:?}/jars/${w_f:?}"; done
	rm -f "${w_LSD:?}/lsd.sh.cpnp_orig" "${w_LSD:?}/lsd.sh.cpop_orig" "${w_P:?}/lsd.sh.new" "${w_P:?}/lsd.base"; w_ro
	w_log "INSTALLED. Restart the unit (hold the power button ~10 s)."
	w_log "Then: App-Connect > Settings. Your earlier choices and the paired iPhone are kept."
	return 0
}

w_restore() {
	w_log "--- restore"
	w_quit || { w_fail "wireless CarPlay is running. Switch it off (or restart the unit), then run this again."; return 1; }
	if ! w_clean $w_LSD/lsd.sh $w_P/lsd.base; then
		w_S=$w_ORIG; [ -f $w_S ] || w_S=$w_P/backup/lsd.sh
		[ -f $w_S ] && w_clean $w_S $w_P/lsd.base || { w_fail "no original start script on the unit or on this card"; return 1; }
	fi
	w_rw || { w_fail "cannot make /mnt/app writable"; return 1; }
	if ! w_text $w_P/lsd.base $w_LSD/lsd.sh; then w_put $w_P/lsd.base $w_LSD/lsd.sh || { w_fail "copy of the start script failed"; return 1; }; fi
	for w_f in $w_MARK ClusterText.jar $w_OLDJARS; do rm -f "${w_LSD:?}/jars/${w_f:?}"; done
	rm -f "${w_ORIG:?}" "${w_LSD:?}/lsd.sh.cpnp_orig" "${w_LSD:?}/lsd.sh.cpop_orig"
	for w_f in wcar.try cpnp.try cpop.try; do rm -f "${w_PER:?}/var/${w_f:?}"; done
	while read w_f w_n; do rm -f "${w_UI:?}/w2/${w_f:?}"; done < $w_P/files.txt
	rm -f "${w_UI:?}/files.txt" "${w_UI:?}/SIZES" "${w_UI:?}/ui.sh"; rmdir $w_UI/w2/PhoneCustomer $w_UI/w2 $w_UI 2>/dev/null
	for w_f in wcar_auto wcar_popstock wcar_nonotice wcar_display wcar_display.tmp wcar_state/ssid wcar_state/wcar_v2.id wcar_state/wcar_phones.txt; do rm -f "${w_OTA:?}/${w_f:?}"; done
	rmdir $w_OTA/wcar_state 2>/dev/null
	rm -f "${w_P:?}/lsd.base"; w_ro
	w_log "OK: original interface restored. Restart the unit."
	return 0
}

w_main() {
	w_LOGF=""; w_RW=0; w_MOUNT=${T_MOUNT:-mount}; w_LOCAL=0
	[ -d /mnt/app/eso/hmi/lsd ] && w_LOCAL=1
	if [ $w_LOCAL = 1 ]; then w_X=; else w_X=/net/mmx; fi
	w_APP=${T_APP:-$w_X/mnt/app}; w_PER=${T_PER:-$w_X/mnt/persist}; w_OTA=${T_OTA:-$w_X/mnt/ota}
	w_LSD=$w_APP/eso/hmi/lsd; w_ORIG=$w_LSD/lsd.sh.wcar_orig; w_UI=$w_APP/wcarui
	w_V=$(w_card) || { w_log "!!! STOPPED: folder mod/wcarui not found on SD1, SD2 or USB"; return 1; }
	w_P=$w_V/mod/wcarui; w_M=${w_P#/net/mmx}                      # w_M = the same folder as the multimedia processor sees it
	$w_MOUNT -uw $w_V 2>/dev/null
	touch $w_P/.w 2>/dev/null && rm -f "${w_P:?}/.w" || { w_log "!!! STOPPED: the card ($w_V) is read-only: check its lock switch"; return 1; }
	w_LOGF=$w_P/command.log
	w_MODE=install; [ -f $w_P/mode.txt ] && read w_MODE < $w_P/mode.txt
	echo "" >> $w_LOGF; w_log "=== CarPlay settings - $(date 2>/dev/null) - card $w_V - mode $w_MODE"
	[ -f $w_LSD/lsd.sh ] || { w_fail "$w_LSD/lsd.sh not found: not a MIB2 High VW"; return 1; }
	case "$w_MODE" in
		restore*) w_restore;;
		install*) w_install;;
		*) w_fail "mode.txt must contain install or restore";;
	esac
}

w_main
