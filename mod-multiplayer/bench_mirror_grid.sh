#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
game=${1:-"$root/build/vanilla/spd-4.0.3.jar"}
[[ -r "$game" ]] || { echo "Expected the existing vanilla desktop jar: $game" >&2; exit 2; }
codec="$root/mp-protocol/src/main/java/dev/spdmaker/mp/protocol/MirrorGrid.java"
bench="$root/mod-multiplayer/MirrorGridBench.java"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
# JDK 17/21's source launcher takes one compilation unit. Put the actual codec
# in it, not a stale protocol jar or an independent implementation of its layout.
{
    grep '^package ' "$codec"
    sed -n '/^import /p' "$codec"
    sed '/^package /d' "$bench"
    sed '/^package /d; /^import /d' "$codec"
} > "$work/MirrorGridBench.java"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xms64m -Xmx128m -XX:ActiveProcessorCount=2 \
    -cp "$game" "$work/MirrorGridBench.java"
