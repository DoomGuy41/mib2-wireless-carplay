#!/bin/bash
# Settings-page card: makes ClusterText.jar from the unit's OWN classes and puts the whole SD card together.
#   LSD_JAR=lsd.jar JDK=/path/to/jdk8 ASM=asm-9.7.jar:asm-tree-9.7.jar settings-card/build.sh
#     LSD_JAR  the interface classes of YOUR unit (lsd.jxe of MHI2_ER_VWG13_K4525, converted with jxe2jar). Never publish it,
#              nor the jar this script makes: six of its classes are the unit's own with a few calls added.
#     JARONLY=1  stop after the jar and its tests (needs nothing of the ARM builds)
# Before the card: receiver/build.sh, iap2-engine/build.sh, btstack-inject/build.sh, pmlink/build.sh, wired-cluster-nav/build.sh
set -euo pipefail
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd); root=$(CDPATH= cd -- "$here/.." && pwd); out=$here/out
fail() { echo "BUILD REFUSED: $*" >&2; exit 1; }
[ -f "${LSD_JAR:-}" ] || fail "LSD_JAR = the jar made from your unit's lsd.jxe"
[ -x "${JDK:-}/bin/javac" ] || fail "JDK = a Java 8 JDK (javac -target 1.3 is needed)"
[ -n "${ASM:-}" ] || fail "ASM = asm and asm-tree 9.x jars, separated by a colon"
LSD_JAR=$(readlink -f "$LSD_JAR")
rm -rf "$out"; mkdir -p "$out/classes" "$out/tool" "$out/unit" "$out/test"
P=de/vw/mib/asl/internal/carplay/common/PopupHandler.class

echo "== the unit's six classes, hooks added"
(cd "$out/unit" && unzip -q -o "$LSD_JAR" "$P" de/vw/mib/asl/framework/internal/diagnosis/config/AccessImpl.class \
  de/vw/mib/widgets/controller/DefaultCanvasController.class de/vw/mib/bap/mqbab2/telephone/functions/carplay/TelephoneBindingFactoryCarPlay.class \
  de/vw/mib/bap/mqbab2/audiosd/functions/PreferredList.class de/vw/mib/bap/mqbab2/audiosd/functions/CurrentStationInfo.class) || fail "a class is missing in $LSD_JAR"
"$JDK/bin/javac" -nowarn -cp "$ASM" -d "$out/tool" "$here"/patch/*.java
"$JDK/bin/java" -cp "$out/tool:$ASM" PatchShadows "$out/unit" "$out/classes"
"$JDK/bin/java" -cp "$out/tool:$ASM" Behind "$out/classes/$P" "$out/behind.class" && mv "$out/behind.class" "$out/classes/$P"

echo "== our classes"
"$JDK/bin/javac" -source 1.3 -target 1.3 -nowarn -encoding UTF-8 -bootclasspath "$out/classes:$LSD_JAR" -classpath "$out/none" -d "$out/classes" \
  $(find "$root/hmi/src" "$here/src" -name '*.java' | sort) 2>&1 | grep -v 'options\]' || true
python3 - "$out/classes" <<'PY'
import os, sys
n = 0
for d, _, fs in os.walk(sys.argv[1]):
    for f in fs:
        b = open(os.path.join(d, f), "rb").read(8); n += 1
        if b[:4] != b"\xca\xfe\xba\xbe" or (b[6] << 8 | b[7]) > 47: sys.exit("newer than the unit's Java: " + f)
if n < 100: sys.exit("only %d classes: the compiler stopped" % n)
print("   %d classes, none newer than the unit's Java" % n)
PY

echo "== tests"
"$JDK/bin/javac" -nowarn -encoding UTF-8 -cp "$out/classes:$LSD_JAR" -d "$out/test" $(find "$root/hmi/test" "$here/test" -name '*.java') 2>&1 | grep -v '^Note' || true
bad=0
for t in de.vw.mib.asl.internal.carplay.metalog.RowsTest $(cd "$root/hmi/test" && find . -name '*Test.java' | sed 's#^\./##; s#/#.#g; s#\.java$##' | sort); do
  if (cd "$root/hmi" && timeout 300 "$JDK/bin/java" -cp "$out/test:$out/classes:$LSD_JAR" "$t" "$out/test/tmp_${t##*.}" "$LSD_JAR") > "$out/test/$t.log" 2>&1; then echo "   ok    ${t##*.}"
  else echo "   FAIL  ${t##*.} (out/test/$t.log)"; bad=1; fi
done
[ $bad = 0 ] || [ "${ALLOW_FAIL:-0}" = 1 ] || fail "tests (ALLOW_FAIL=1 goes on)"
(cd "$out/classes" && find . -name '*.class' | sed 's#^\./##' | sort | zip -q -X -D "$out/ClusterText.jar" -@)
echo "   $out/ClusterText.jar"; [ "${JARONLY:-0}" = 1 ] && exit 0

echo "== card"
card=$out/card; cp -r "$here/card" "$card"; c=$card/mod/wcarui; mkdir -p "$c/w2/PhoneCustomer"
cp "$out/ClusterText.jar" "$root/receiver/bin/wcar_selftest" "$root/LICENSE-EXCEPTION.md" "$c/"; cp "$root/LICENSE" "$c/LICENSE.txt"
cp "$root/receiver/bin/wcard_v2" "$root/receiver/install.sh" "$root/receiver/uninstall.sh" "$root/iap2-engine/bin/iap2btd" \
   "$root/pmlink/out/pmlink" "$root/wired-cluster-nav/bin/libwirednav.so" "$root/wired-cluster-nav/mm-ipod.sh" "$c/w2/"
cp "$root/btstack-inject/btstack_wrapper.sh" "$c/w2/PhoneCustomer/btstack"; cp "$root/btstack-inject/bin/libbtiap.so" "$c/w2/PhoneCustomer/"
chmod 755 "$c/w2"/* "$c/w2/PhoneCustomer"/* "$c/wcar_selftest"
size() { wc -c < "$1" | tr -d ' '; }
size "$c/ClusterText.jar" > "$c/jar_size.txt"
(cd "$c/w2" && find . -type f | sed 's#^\./##' | LC_ALL=C sort | while read -r f; do echo "$f $(size "$f")"; done) > "$c/files.txt"
# the card and Windows do not tell upper from lower case
[ -z "$(cd "$card" && find . | tr 'A-Z' 'a-z' | sort | uniq -d)" ] || fail "two names on the card differ only in case"
echo "   copy $card/mod to the root of the M.I.B. SD card"
