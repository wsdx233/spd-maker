#!/usr/bin/env bash
# Build :loader-pc:installServerDist first; this compiles only the probe, not the room.
set -euo pipefail
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
game=${1:-"$root/build/vanilla/spd-4.0.2.jar"}
server=${2:-"$root/loader-pc/build/install/spd-server"}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

if [[ ! -f "$game" || ! -f "$server/builtin/mod-multiplayer.jar" || ! -x "$server/bin/spd-server" ]]; then
    echo 'Expected a vanilla desktop JAR and installed server distribution (:loader-pc:installServerDist).' >&2
    exit 2
fi

classes="$work/classes"
mkdir -p "$classes" "$work/instance/mods"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" --release 11 -proc:none \
    -cp "$game:$server/lib/*:$server/builtin/*" -d "$classes" \
    "$root/mod-multiplayer/RoomVisualProbe.java" "$root/mod-multiplayer/LateFloorProbe.java" \
    "$root/mod-multiplayer/RoomMotionProbe.java" "$root/mod-multiplayer/NativeMotionProbe.java" \
    "$root/mod-multiplayer/HostClickProbe.java" "$root/mod-multiplayer/HostFrameProbe.java" \
    "$root/mod-multiplayer/DeathVisualProbe.java" \
    "$root/mod-multiplayer/HeroBuffVisualProbe.java" "$root/mod-multiplayer/RoomItemArtProbe.java" \
    "$root/mod-multiplayer/RoomSentryProbe.java" "$root/mod-multiplayer/NativeSentryProbe.java"
cat > "$classes/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"spd_late_floor_probe","version":"1.0.0","environment":"client","entrypoints":{"main":["dev.spdmaker.mp.server.LateFloorProbe"]},"depends":{"spd_multiplayer":"=1.0.0"}}
JSON
"${JAVA_HOME:+$JAVA_HOME/bin/}jar" --create --file "$work/instance/mods/probe.jar" -C "$classes" .
# Same Fabric Knot/builtin mods as the native room; the probe exits before opening a listener.
"$server/bin/spd-server" --game "$game" --instance "$work/instance"
