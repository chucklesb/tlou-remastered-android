#!/system/bin/sh
# On-device log capture for unplugged play testing (run as root, detached):
#   setsid nohup sh playlog.sh <out dir> > /dev/null 2>&1 &
# Stop: touch <out dir>/stop  (all three recorders exit within ~15 s).
# Bounded size: logcat rotates at 10 MiB x 5 files, the kernel log is capped at 200 MiB, and the
# game log copy is one file per game process (the game rotates its own log on every launch).
out=$1
pkg=${TLOU_PKG:-com.daedalus.tlou.remastered.aotnative2}
T=/data/data/$pkg/files/tlou
mkdir -p "$out" || exit 1
rm -f "$out/stop"
echo "start $(date '+%F %T') kclock $(awk '/^now at/ {print $3 / 1e9; exit}' /proc/timer_list)" > "$out/info.txt"

logcat -b main,system,crash,events -v threadtime -f "$out/logcat.txt" -r 10240 -n 5 &
lc=$!
# Kernel log: dmesg runs directly (its own pid, so stopping it never needs a pattern match: a
# "pkill -f 'dmesg -w'" also killed the adb shell that sent the stop). The loop below stops it
# at 200 MiB.
dmesg -w > "$out/dmesg.txt" &
dm=$!

while [ ! -f "$out/stop" ]; do
    pid=$(pidof tlou-probe)
    if [ -n "$pid" ]; then
        cp "$T/runtime.log" "$out/runtime-$pid.log" 2>/dev/null
        [ -f "$T/aot-misses-111.log" ] && cp "$T/aot-misses-111.log" "$out/aot-misses-111.log"
    fi
    if [ "$(stat -c %s "$out/dmesg.txt" 2>/dev/null || echo 0)" -gt 209715200 ]; then
        kill "$dm" 2>/dev/null
    fi
    sleep 15
done

kill "$lc" "$dm" 2>/dev/null
echo "stop $(date '+%F %T')" >> "$out/info.txt"
chmod -R a+rX "$out"
