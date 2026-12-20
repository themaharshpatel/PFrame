#!/bin/sh
# Startup time (NFR-5): stops the app, starts it with am start -W, and waits for the
# slideshow's first "Showing" log line. Under 10 s with a warm cache; under 20 s right after
# pm clear and setup.
# Usage: FRAME=<ip> scripts/startup.sh   Optional: TIMEOUT=<seconds> (default 60).
set -eu
. "$(dirname "$0")/frame.sh"
frame_connect

TIMEOUT=${TIMEOUT:-60}
fadb shell am force-stop "$PKG"
fadb logcat -c
start=$(date +%s)
fadb shell am start -W -n "$PKG/.app.MainActivity" | tr -d '\r' | grep -E 'Status|TotalTime|WaitTime' || true
while :; do
    if fadb logcat -d -s Slideshow:D | grep -q 'Showing '; then
        echo "First photo after $(( $(date +%s) - start )) s (from am start, 1 s resolution)"
        exit 0
    fi
    if [ $(( $(date +%s) - start )) -ge "$TIMEOUT" ]; then
        echo "No photo within $TIMEOUT s" >&2
        exit 1
    fi
    sleep 1
done
