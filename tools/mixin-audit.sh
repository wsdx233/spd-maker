#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
game=${SPD_GAME_JAR:-$root/build/vanilla/spd-4.0.2.jar}
./gradlew :loader-pc:installDist :example-mods:pc-demo:jar "-PspdGameJar=$game"
instance=$(mktemp -d)
trap 'rm -rf "$instance"' EXIT
mkdir "$instance/mods"
cp example-mods/pc-demo/build/libs/pc-demo.jar "$instance/mods/"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Djava.awt.headless=true -Dspd.audit=true \
    "-Dspd.gameJar=$game" "-Dspd.gamedir=$instance" \
    -cp "$root/loader-pc/build/install/spd-pc/lib/*" dev.spdmaker.launcher.PcBootstrap 2>&1 | tee "$instance/audit.log"
# Some Mixin audit failures only produce log records, not exceptions.
if grep -Ei '\[(WARN|ERROR)\] \[FabricLoader/Mixin|Could not force-load' "$instance/audit.log"; then
    exit 1
fi
grep -Fq 'SPD Mixin audit passed' "$instance/audit.log"
