# Shared helpers for the PFrame scripts (F13 section 2). Sourced, not run.
# The frame's address comes only from the FRAME environment variable, for example
#   FRAME=<frame-ip> scripts/logs.sh
# FRAME may be a host (port 5555 is added) or host:port.

PKG=dev.maharshpatel.pframe

frame_connect() {
    if [ -z "${FRAME:-}" ]; then
        echo "Set FRAME to the frame's address, for example: FRAME=<ip> $0" >&2
        exit 2
    fi
    case "$FRAME" in
        *:*) SERIAL=$FRAME ;;
        *) SERIAL=$FRAME:5555 ;;
    esac
    adb connect "$SERIAL" >/dev/null || {
        echo "adb connect $SERIAL failed" >&2
        exit 1
    }
    export ANDROID_SERIAL="$SERIAL"
}

# Runs adb against the connected frame.
fadb() {
    adb -s "$SERIAL" "$@"
}

# Moves to the repository root (the folder that holds gradlew).
repo_root() {
    cd "$(dirname "$0")/.." || exit 1
}
