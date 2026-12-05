#!/bin/bash
# visual.sh <label> <driver sha dir>: launch TLOU on the given driver from the bench save, screenshot gameplay, stop.
set -u
here=$(cd -- "$(dirname -- "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
. "$root/tools/dev/prefer-wsl-adb.sh"
envf=$root/tools/local.env
[[ -f $envf ]] && . "$envf"
export ANDROID_SERIAL=${TLOU_SERIAL:-${ANDROID_SERIAL:-}}
label=$1; drv=$2
B=/data/local/tmp/tlou_bench
pkg=${TLOU_PACKAGE:-com.daedalus.tlou.remastered.aotnative2}
P=/data/user/0/$pkg/files/drivers
ops() { adb shell "su -c 'sh $B/ops.sh $*'" | tr -d '\r'; }
OUT=${TLOU_SHOTS:-$here/shots}
mkdir -p "$OUT"
printf 'GOW3_DENSE_ARENAS=1\nGOW3_VULKAN_DRIVER=%s/%s/libvulkan_freedreno.so\n' "$P" "$drv" > /tmp/visual-env.txt
adb push /tmp/visual-env.txt $B/visual-env.txt > /dev/null
ops stop; ops restore; ops verify; ops setenv $B/visual-env.txt
ops launch | tail -1
for i in $(seq 1 60); do [ -n "$(ops pid)" ] && [ "$(ops count 'Present: connected')" != 0 ] && break; sleep 4; done
sleep 25
node=$(ops controller)
for k in 1 2 3; do ops safe_press $node 304; sleep 6; done
for i in $(seq 1 6); do [ "$(ops count 'Switching world: from core to')" != 0 ] && break; ops safe_press $node 304; sleep 8; done
for i in $(seq 1 75); do [ -z "$(ops pid)" ] && { echo "game died"; break; }; [ "$(ops count 'Physics result readbacks \(5 s\): [1-9]')" != 0 ] && break; sleep 4; done
sleep 12
adb shell "screencap -p $B/$label.png"
adb pull $B/$label.png "$OUT/$label.png" > /dev/null
ops count 'Vulkan: direct driver'; adb shell "su -c 'grep -m1 \"direct driver\" /data/data/$pkg/files/tlou/runtime.log'"
ops stop
