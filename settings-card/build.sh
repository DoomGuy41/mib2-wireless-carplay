#!/bin/bash
# Card from freshly built parts (developers). Everybody else: builder/README.md, which needs nothing but the firmware folder.
#   LSD_JAR=lsd.jar JDK=/path/to/jdk8 ASM=asm-9.7.jar:asm-tree-9.7.jar settings-card/build.sh
#     LSD_JAR  the interface classes of YOUR unit. Never publish it, nor the jar this makes.
#     JARONLY=1  stop after the jar and its tests       ALLOW_FAIL=1  go on in spite of a failed test
# Before the card: receiver/build.sh, iap2-engine/build.sh, btstack-inject/build.sh, pmlink/build.sh, wired-cluster-nav/build.sh
set -eu
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
exec python3 "$here/../builder/mib2wcp.py" --lsd-jar "${LSD_JAR:?}" --jdk "${JDK:?}" --asm "${ASM:?}" --native build --tests \
  --out "$here/out" $([ "${JARONLY:-0}" = 1 ] && echo --jar-only)
