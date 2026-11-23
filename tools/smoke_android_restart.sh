#!/usr/bin/env bash
# On an Android emulator with a debug kernel installed, open Mods > Instances.
# Use a separate test instance without Tier 3 recompilation and note the three buttons' screen coordinates.
set -euo pipefail
if [[ $# != 7 ]]; then
    echo 'Usage: bash tools/smoke_android_restart.sh TARGET_ID SWITCH_X SWITCH_Y CONFIRM_X CONFIRM_Y RESTART_X RESTART_Y' >&2
    exit 2
fi

package=dev.spdmaker.kernel.debug
component=$package/dev.spdmaker.android.GameActivity
launchers=$(adb shell cmd package query-activities --brief -a android.intent.action.MAIN \
    -c android.intent.category.LAUNCHER -p "$package" | tr -d '\r')
[[ $(awk -v prefix="$package/" 'index($1, prefix) == 1 {print $1}' <<<"$launchers") == "$component" ]] || {
    printf 'Unexpected launcher entries:\n%s\n' "$launchers" >&2
    exit 1
}

game_pid() { adb shell pidof "$package:game" | tr -d '\r'; }
instance() { adb shell run-as "$package" cat files/.spd-session.lock | tr -d '\r'; }
foreground() {
    adb shell dumpsys activity activities | grep -E '(^|[[:space:]])(topResumedActivity|mResumedActivity)=' | grep -F "$component" >/dev/null
}
press() { adb shell input swipe "$1" "$2" "$1" "$2" 120; }

before=$(game_pid)
active=$(instance)
if [[ -z $before || $active == "$1" || -z $active ]] || ! foreground; then
    echo "Start from the foreground Instances tab in a different instance (current: $active)." >&2
    exit 1
fi
press "$2" "$3"
sleep 1
press "$4" "$5"
sleep 2
press "$6" "$7"

for ((i=0; i<24; i++)); do
    after=$(game_pid || true)
    if [[ -n $after && $after != "$before" && $(instance) == "$1" ]] && foreground; then
        echo "PASS Android launcher and foreground instance restart: $active ($before) → $1 ($after)"
        exit 0
    fi
    sleep 1
done
echo "The game did not relaunch in $1 (PID: $before → $after; last instance: $(instance))." >&2
exit 1
