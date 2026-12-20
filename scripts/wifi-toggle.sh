#!/bin/sh
# Network stability (NFR-7): toggles Wi-Fi off and on 20 times at random intervals over about
# an hour, then checks the app still runs with the same pid. Needs root on the frame
# (svc wifi). Losing Wi-Fi also drops adb over Wi-Fi, so each "on" is sent from the frame
# itself with a delay: the command turns Wi-Fi off, sleeps, and turns it back on.
# Usage: FRAME=<ip> scripts/wifi-toggle.sh   Optional: ROUNDS=<n> (default 20).
set -eu
. "$(dirname "$0")/frame.sh"
frame_connect

ROUNDS=${ROUNDS:-20}
pid0=$(fadb shell pidof "$PKG" | tr -d '\r')
echo "Start pid ${pid0:-none}"
i=1
while [ "$i" -le "$ROUNDS" ]; do
    off=$(awk -v s="$i$$" 'BEGIN { srand(s); print int(20 + rand() * 100) }')
    gap=$(awk -v s="$$$i" 'BEGIN { srand(s); print int(30 + rand() * 90) }')
    echo "Round $i: Wi-Fi off for $off s, then on for $gap s"
    fadb shell "su -c 'nohup sh -c \"svc wifi disable; sleep $off; svc wifi enable\" >/dev/null 2>&1 &'" || true
    sleep $((off + gap))
    adb connect "$SERIAL" >/dev/null 2>&1 || true
    i=$((i + 1))
done
pid1=$(fadb shell pidof "$PKG" | tr -d '\r')
echo "End pid ${pid1:-none}"
if [ -n "$pid0" ] && [ "$pid0" = "$pid1" ]; then
    echo "PASS: same process; now check the slideshow shows live photos again"
else
    echo "FAIL: the app restarted or is not running; pull logs with scripts/logs.sh"
    exit 1
fi
