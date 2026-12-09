#!/bin/zsh
# T13 with the revision diff active: open diff-v2, DEBUG_DIFF (tints + ghosts on), warm up, record a Perfetto trace.
# usage: tools/t13-diff.sh <warmup_s> <seconds> <out.perfetto-trace>   (pico-cli resolves a relative -o elsewhere, so pass it absolute)
export PATH=$HOME/.pico/bin:$PATH
O=${3:A}; cd "${0:A:h}/.."
tools/m6-diff.sh || exit 1
sleep $1
pico-cli perf trace record --device emulator-5554 --package ai.thatched.greenlight -t $2 -o $O >/dev/null 2>&1
echo "trace rc=$? $O"
tools/eadb logcat -d -s Greenlight | grep -c "DIFF_OFF" | sed 's/^/diff_off_during_trace=/'
