#!/bin/sh
# Soak test (NFR-3, NFR-6): every 10 minutes appends the app's total PSS and pid to soak.csv.
# A changed pid means the app restarted; PSS must stay under 300 MB with no upward trend.
# Usage: FRAME=<ip> scripts/soak.sh          (runs until stopped with Ctrl+C)
# Optional: INTERVAL=<seconds> (default 600), COUNT=<samples> (default: no limit),
#           OUT=<file> (default soak.csv).
set -eu
. "$(dirname "$0")/frame.sh"
frame_connect

INTERVAL=${INTERVAL:-600}
COUNT=${COUNT:-0}
OUT=${OUT:-soak.csv}
LIMIT_KB=$((300 * 1024))

[ -f "$OUT" ] || echo "time,pss_kb,pid,restarted" > "$OUT"
last_pid=""
n=0
while :; do
    now=$(date '+%Y-%m-%dT%H:%M:%S')
    pid=$(fadb shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)
    # Android 10 prints a "TOTAL" row whose first number is the total PSS in kB; newer
    # builds print "TOTAL PSS:".
    pss=$(fadb shell dumpsys meminfo "$PKG" 2>/dev/null | tr -d '\r' | awk '
        /TOTAL PSS:/ { print $3; exit }
        /^ *TOTAL +[0-9]/ { print $2; exit }')
    restarted=no
    if [ -n "$last_pid" ] && [ "$pid" != "$last_pid" ]; then restarted=yes; fi
    [ -n "$pid" ] && last_pid=$pid
    echo "$now,${pss:-},${pid:-},$restarted" >> "$OUT"
    echo "$now PSS ${pss:-?} kB pid ${pid:-none} restarted $restarted"
    if [ -n "${pss:-}" ] && [ "$pss" -gt "$LIMIT_KB" ]; then
        echo "WARNING: PSS above 300 MB" >&2
    fi
    n=$((n + 1))
    if [ "$COUNT" -gt 0 ] && [ "$n" -ge "$COUNT" ]; then break; fi
    sleep "$INTERVAL"
done
