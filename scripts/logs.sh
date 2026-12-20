#!/bin/sh
# Pulls the app's rolling log files into ./frame-logs (F00 section 7; no root needed).
# Usage: FRAME=<ip> scripts/logs.sh
set -eu
. "$(dirname "$0")/frame.sh"
frame_connect

mkdir -p ./frame-logs
fadb pull "/sdcard/Android/data/$PKG/files/logs" ./frame-logs
echo "Logs in ./frame-logs"
