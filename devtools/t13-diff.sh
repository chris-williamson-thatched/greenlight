#!/bin/zsh
# T13 with the revision diff active: open diff-v2, DEBUG_DIFF (tints + ghosts on), warm up, record a Perfetto trace,
# then write the T13 summary (perf/frame_budget.sql + perf/frame_budget_summary.sql) next to the trace.
# usage: tools/t13-diff.sh <warmup_s> <seconds> <out.perfetto-trace> [summary.txt]   (pico-cli resolves a relative -o elsewhere, so pass it absolute)
# summary defaults to perf-diff.txt in the trace's folder; exit 2 if any frame is over 11.1 ms (D-FPS).
export PATH=$HOME/.pico/bin:$PATH
O=${3:A}; S=${4:-${O:h}/perf-diff.txt}; S=${S:A}; D=${0:A:h}
B=${D:h}; [[ -d $B/perf ]] || B=${B:h}   # the app/devtools copy runs from the app repo; perf/ and trace_processor live in build/
$D/m6-diff.sh || exit 1
sleep $1
LOAD=$(sysctl -n vm.loadavg | tr -d '{}' | xargs)
pico-cli perf trace record --device emulator-5554 --package ai.thatched.greenlight -t $2 -o $O >/dev/null 2>&1
echo "trace rc=$? $O"
$D/eadb logcat -d -s Greenlight | grep -c "DIFF_OFF" | sed 's/^/diff_off_during_trace=/'
TP=$B/tools/trace_processor
{ $TP -q $B/perf/frame_budget.sql $O 2>/dev/null; $TP -q $B/perf/frame_budget_summary.sql $O 2>/dev/null
  echo "# trace=${O:t} seconds=$2 warmup=$1 load_at_start=$LOAD written=$(date -u +%Y-%m-%dT%H:%M:%SZ)"; } > $S
OVER=$(sed -n 2p $S | cut -d, -f3)
echo "summary $S over_11_1=$OVER"
[[ $OVER == 0 ]] || exit 2
