#!/usr/bin/env bash
# Step-by-step device control for checking the benchmark's navigation by eye (same adb wrapper
# as bench.py).
#   bash tools/bench/interactive.sh shot <name>     screenshot -> $TLOU_SHOTS/<name>.png
#   bash tools/bench/interactive.sh press <code>    hold a gamepad key 200 ms (304 A, 305 B, 307 X, 308 Y,
#                                                    544/545/546/547 dpad up/down/left/right)
#   bash tools/bench/interactive.sh stick <x> <sec> hold the right stick at x (-32767..32767) for sec, then center
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
. "$root/tools/dev/prefer-wsl-adb.sh"
envf=$root/tools/local.env
[[ -f $envf ]] && . "$envf"
export ANDROID_SERIAL=${TLOU_SERIAL:-${ANDROID_SERIAL:-}}
SHOTS=${TLOU_SHOTS:-$here/shots}
OPS="sh /data/local/tmp/tlou_bench/ops.sh"
# adb.exe writes \r\n; strip the \r from everything the script parses.
adb() { command adb "$@" | tr -d '\r'; }
node() { adb shell "su -c '$OPS controller'"; }
case ${1:-} in
shot)
    mkdir -p "$SHOTS"
    adb shell "screencap -p /data/local/tmp/tlou_shot.png"
    adb pull /data/local/tmp/tlou_shot.png "$SHOTS/$2.png" > /dev/null
    adb shell "rm /data/local/tmp/tlou_shot.png"
    echo "$SHOTS/$2.png"
    ;;
press)
    adb shell "su -c '$OPS press $(node) $2'"
    echo "pressed $2"
    ;;
stick)
    n=$(node)
    adb shell "su -c 'sendevent $n 3 2 $2; sendevent $n 0 0 0; sleep $3; sendevent $n 3 2 0; sendevent $n 0 0 0'"
    echo "stick $2 for $3 s"
    ;;
*)
    sed -n 2,8p "$0"; exit 2 ;;
esac
