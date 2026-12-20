#!/bin/sh
# Builds the signed release APK and installs it over the current app, keeping its data
# (NFR-13). Signing comes from ~/.gradle/gradle.properties (F00 section 10).
# Usage: FRAME=<ip> scripts/install.sh
set -eu
. "$(dirname "$0")/frame.sh"
repo_root
frame_connect

./gradlew assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
if [ ! -f "$APK" ]; then
    echo "No signed $APK. Set pframe.keystore.path, pframe.keystore.password," >&2
    echo "pframe.key.alias and pframe.key.password in ~/.gradle/gradle.properties." >&2
    exit 1
fi
fadb install -r "$APK"
echo "Installed $APK on $SERIAL"
