#!/usr/bin/env bash
# Build :loader-pc:installServerDist before running this probe.
# Covers fixed-seed floor generation, combat scaling and isolated n=3 reward rolls.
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
    -cp "$game:$server/lib/*:$server/builtin/*" -d "$classes" "$root/mod-multiplayer/PartyBalanceProbe.java"
cat > "$classes/fabric.mod.json" <<'JSON'
{"schemaVersion":1,"id":"spd_party_balance_probe","version":"1.0.0","environment":"client","entrypoints":{"main":["dev.spdmaker.mp.server.PartyBalanceProbe"]},"depends":{"spd_multiplayer":"=1.0.0"}}
JSON
"${JAVA_HOME:+$JAVA_HOME/bin/}jar" --create --file "$work/instance/mods/probe.jar" -C "$classes" .
"$server/bin/spd-server" --game "$game" --instance "$work/instance"
