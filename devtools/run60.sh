#!/bin/zsh
# One T13 run: push asset + perf scenario, start the app, warm up, record a Perfetto trace.
# usage: tools/run60.sh <asset> <warmup_s> <seconds> <out.perfetto-trace>
export PATH=$HOME/.pico/bin:$PATH
cd "${0:A:h}/.."
E=tools/eadb; F=/sdcard/Android/data/ai.thatched.greenlight/files
J=$(mktemp -d); printf 'perf' > $J/scenario.txt
$E push app/core/testing/fixtures/$1.glb $F/model.glb >/dev/null
$E push $J/scenario.txt $F/scenario.txt >/dev/null
rm $J/scenario.txt; rmdir $J
$E shell am force-stop ai.thatched.greenlight; $E logcat -c
$E shell monkey -p ai.thatched.greenlight -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep $2
# PIN=1: one kept note pinned on the model before the trace (T13 runs with a note pin in view).
if [[ -n $PIN ]]; then $E shell am broadcast -a ai.thatched.greenlight.DEBUG_NOTE --es text perf-pin >/dev/null; sleep 2
  echo "pin: $($E logcat -d -s Greenlight | grep -c NOTE_PINNED) NOTE_PINNED"; fi
# INSPECT=1: inspect view on (model near and tilted, section at 0.50) during the trace.
if [[ -n $INSPECT ]]; then $E shell am broadcast -a ai.thatched.greenlight.DEBUG_INSPECT --ez section true --ef frac 0.5 >/dev/null; sleep 2
  echo "inspect: $($E logcat -d -s Greenlight | grep -c 'INSPECT_DONE ok=true')"; fi
# AI=1: AI review cards open (3 findings from the stub) during the trace.
if [[ -n $AI ]]; then $E shell am broadcast -a ai.thatched.greenlight.DEBUG_AI_REVIEW --es file model.glb >/dev/null; sleep 3
  echo "ai: $($E logcat -d -s Greenlight | grep -o 'AI_REVIEW_DONE.*count=[0-9]*' | tail -1)"; fi
pico-cli perf trace record --device emulator-5554 --package ai.thatched.greenlight -t $3 -o $4 >/dev/null 2>&1
rc=$?; $E shell rm -f $F/scenario.txt
echo "trace rc=$rc $4"
