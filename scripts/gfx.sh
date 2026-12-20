#!/bin/sh
# Smoothness check (NFR-4): resets gfxinfo, waits while the slideshow crossfades, then dumps
# gfxinfo. Janky frames must be under 5 %.
# Before running: slideshow on screen, Transition Crossfade, Transition 2 s, a short interval
# (for example 10 s) so many crossfades happen.
# Usage: FRAME=<ip> scripts/gfx.sh   Optional: DURATION=<seconds> (default 600).
set -eu
. "$(dirname "$0")/frame.sh"
frame_connect

DURATION=${DURATION:-600}
OUT=gfxinfo-$(date '+%Y%m%d-%H%M%S').txt

fadb shell dumpsys gfxinfo "$PKG" reset >/dev/null
echo "gfxinfo reset; waiting $DURATION s for crossfades"
sleep "$DURATION"
fadb shell dumpsys gfxinfo "$PKG" | tr -d '\r' > "$OUT"
grep -E 'Total frames rendered|Janky frames' "$OUT" || true
janky=$(awk '/Janky frames:/ { gsub(/[(%)]/, "", $4); print $4; exit }' "$OUT")
echo "Full dump in $OUT"
if [ -z "$janky" ]; then
    echo "No 'Janky frames' line; is the slideshow on screen?" >&2
    exit 1
fi
if awk -v j="$janky" 'BEGIN { exit !(j < 5) }'; then
    echo "PASS: janky frames $janky % (< 5 %)"
else
    echo "FAIL: janky frames $janky % (limit 5 %)"
    exit 1
fi
