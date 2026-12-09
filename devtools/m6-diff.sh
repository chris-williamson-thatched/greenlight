#!/bin/sh
# M6 device test: open diff-v2 (Filter bottle rev 2), DEBUG_DIFF -> expect DIFF_DONE added=3 changed=2 removed=1,
# then select the removed ghost by its Part label. Usage: tools/m6-diff.sh [shot.png]   (emulator only, debug build)
set -e
D=$(cd "$(dirname "$0")" && pwd); A="$D/eadb"; P=ai.thatched.greenlight
wait_for() { i=0; while [ $i -lt 60 ]; do "$A" logcat -d -s Greenlight | grep -q "$1" && return 0; sleep 0.5; i=$((i+1)); done; echo "no $1 in 30 s"; exit 1; }
"$A" shell am force-stop $P; "$A" logcat -c
"$A" shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 15
"$A" logcat -c; "$A" shell am broadcast -a $P.DEBUG_RESET >/dev/null; wait_for RESET_DONE
"$A" logcat -c; "$A" shell am broadcast -a $P.DEBUG_OPEN --es name diff-v2 >/dev/null; wait_for OPEN_DONE; wait_for HIGHLIGHT; sleep 2
"$A" logcat -d -s Greenlight | grep "OPEN_DONE\|HIGHLIGHT parts" | tail -2
"$A" logcat -c; "$A" shell am broadcast -a $P.DEBUG_DIFF >/dev/null; wait_for DIFF_DONE; sleep 2
"$A" logcat -d -s Greenlight | grep "DIFF_DONE\|SLIDER_BOUNDS name=compare" | tail -2
[ -n "$1" ] && "$A" exec-out screencap -p > "$1"
"$A" logcat -d -s Greenlight | grep -q "DIFF_DONE added=3 changed=2 removed=1" && echo "M6_DIFF PASS" || { echo "M6_DIFF FAIL"; exit 1; }
