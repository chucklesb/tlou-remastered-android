#!/system/bin/sh
# Device-side helper for bench.py. Runs as root (bench.py calls: su -c 'sh ops.sh <cmd> ...').
# Keeps every root operation in one place so the host never builds complex quoted commands.
PKG="${TLOU_PKG:-io.github.chucklesb.tlouremastered}"
ACT="io.github.chucklesb.tlouremastered.GameActivity"
B=/data/local/tmp/tlou_bench
T=/data/data/$PKG/files/tlou
U=$T/user
SNAP=$B/user-snapshot.tar
MAN=$B/user-snapshot.sha256

ctx() { ls -dZ "$T" | cut -d' ' -f1; }
owner() { stat -c '%u:%g' "$T"; }
# One "sha256  ./path" line per save file (the lock file is recreated by the game).
manifest() { (cd "$1" && find . -type f ! -name '.savedata.lock' | sort | while read -r f; do sha256sum "$f"; done); }
pref() { grep -o "name=\"$1\">[^<]*" "/data/data/$PKG/shared_prefs/tlou.xml" | sed 's/.*>//'; }
game_pid() { pidof tlou-probe; }

cmd=$1
[ $# -gt 0 ] && shift
case "$cmd" in
info)
    echo "owner=$(owner)"
    echo "ctx=$(ctx)"
    echo "prepared_path=$(pref prepared_path)"
    echo "driver_name=$(pref driver_name)"
    echo "fps_limit=$(pref fps_limit)"
    ;;
snapshot)
    # Take the save snapshot once; "snapshot force" replaces it.
    if [ -s "$SNAP" ] && [ -s "$MAN" ] && [ "$1" != force ]; then echo "snapshot exists"; exit 0; fi
    if game_pid >/dev/null; then echo "game running; stop it first"; exit 1; fi
    (cd "$T" && tar -cf "$SNAP" user) || { echo "tar failed"; exit 1; }
    manifest "$U" > "$MAN"
    chmod 644 "$SNAP" "$MAN"
    echo "snapshot ok files=$(wc -l < "$MAN")"
    ;;
backup_to)
    # backup_to <name>: save the current save folder as $B/<name>.tar + .sha256 (e.g. the user's
    # own playthrough, so a benchmark batch - which restores the bench snapshot - can be undone).
    [ -n "$1" ] || { echo "usage: backup_to <name>"; exit 2; }
    if game_pid >/dev/null; then echo "game running; stop it first"; exit 1; fi
    (cd "$T" && tar -cf "$B/$1.tar" user) || { echo "tar failed"; exit 1; }
    manifest "$U" > "$B/$1.sha256"; chmod 644 "$B/$1.tar" "$B/$1.sha256"
    echo "backup ok files=$(wc -l < "$B/$1.sha256")"
    ;;
restore)
    # restore [name]: rebuild the save folder from the bench snapshot, or from $B/<name>.tar
    # made by backup_to; verify before swapping it in.
    if [ -n "$1" ]; then SNAP="$B/$1.tar"; MAN="$B/$1.sha256"; fi
    [ -s "$SNAP" ] && [ -s "$MAN" ] || { echo "no snapshot"; exit 1; }
    if game_pid >/dev/null; then echo "game running; stop it first"; exit 1; fi
    rm -rf "$T/user.new" "$T/user.unpack" "$T/user.old"
    mkdir "$T/user.unpack" && tar -xf "$SNAP" -C "$T/user.unpack" || { echo "untar failed"; exit 1; }
    mv "$T/user.unpack/user" "$T/user.new" && rmdir "$T/user.unpack"
    chown -R "$(owner)" "$T/user.new"
    chcon -R "$(ctx)" "$T/user.new"
    if ! manifest "$T/user.new" | cmp -s - "$MAN"; then
        echo "verify failed; live saves untouched"; rm -rf "$T/user.new"; exit 1
    fi
    if [ -d "$U" ]; then mv "$U" "$T/user.old" || exit 1; fi
    mv "$T/user.new" "$U" && rm -rf "$T/user.old"
    echo "restored"
    ;;
verify)
    if manifest "$U" | cmp -s - "$MAN"; then echo "match"; else echo "differs"; fi
    ;;
setenv)
    # Install a pushed override file as the game's gpu-env.txt.
    cp "$1" "$T/gpu-env.txt" && chown "$(owner)" "$T/gpu-env.txt" && chmod 600 "$T/gpu-env.txt" &&
        chcon "$(ctx)" "$T/gpu-env.txt" && echo "env set"
    ;;
saveenv)
    rm -f "$B/gpu-env.orig" "$B/gpu-env.none"
    if [ -f "$T/gpu-env.txt" ]; then cp "$T/gpu-env.txt" "$B/gpu-env.orig"; echo "saved"; else touch "$B/gpu-env.none"; echo "none"; fi
    ;;
restoreenv)
    if [ -f "$B/gpu-env.orig" ]; then sh "$0" setenv "$B/gpu-env.orig"; elif [ -f "$B/gpu-env.none" ]; then rm -f "$T/gpu-env.txt"; echo "removed"; else echo "nothing saved"; fi
    ;;
launch)
    am start -n "$PKG/$ACT" --es prepared_path "$(pref prepared_path)"
    ;;
stop)
    am force-stop "$PKG"
    i=0
    while game_pid >/dev/null && [ $i -lt 20 ]; do sleep 1; i=$((i + 1)); done
    if game_pid >/dev/null; then kill -9 $(game_pid); sleep 1; fi
    if game_pid >/dev/null; then echo "still running"; exit 1; fi
    echo "stopped"
    ;;
pid) game_pid ;;
lines) wc -l < "$T/runtime.log" ;;
count) grep -c -E "$1" "$T/runtime.log" ;;
kclock) awk '/^now at/ {printf "%.3f\n", $3 / 1e9; exit}' /proc/timer_list ;;
uptime) cut -d' ' -f1 /proc/uptime ;;
temp) cat /sys/class/kgsl/kgsl-3d0/temp ;;
memavail) awk '/^MemAvailable/ {print int($2 / 1024)}' /proc/meminfo ;;
controller)
    # The /dev/input node of the named controller (default: Xbox Wireless Controller).
    name="${1:-Xbox Wireless Controller}"
    getevent -pl 2>/dev/null | awk -v n="$name" '/^add device/ {d=$4} /name:/ {if (index($0, "\"" n "\"")) {print d; exit}}'
    ;;
press)
    # press <node> <key code>: held 200 ms so the game's ~30 Hz input polling sees it.
    sendevent "$1" 1 "$2" 1; sendevent "$1" 0 0 0
    sleep 0.2
    sendevent "$1" 1 "$2" 0; sendevent "$1" 0 0 0
    ;;
top)
    # Package of the activity on screen (topResumedActivity).
    dumpsys activity activities 2>/dev/null | awk '/topResumedActivity=/ {for (i = 1; i <= NF; i++) if ($i ~ /\//) {split($i, a, "/"); print a[1]; exit}}'
    ;;
safe_press)
    # Like press, but only when the game is the app on screen. Seen 2026-12-03: an A press
    # sent after the game failed to come up reached the frontend and launched Dolphin.
    t=$(sh "$0" top)
    if [ "$t" != "$PKG" ]; then echo "not-foreground: ${t:-none}"; exit 3; fi
    sh "$0" press "$1" "$2"
    echo "pressed"
    ;;
workload_start)
    rm -f "$B/workload.stop"
    setsid nohup sh "$B/workload.sh" "$1" "$2" "$3" "$B/workload.stop" > /dev/null 2>&1 &
    echo "workload started"
    ;;
workload_stop)
    touch "$B/workload.stop"; sleep 1
    # Center the stick in case the loop was mid-sweep.
    [ -n "$1" ] && sendevent "$1" 3 2 0 && sendevent "$1" 0 0 0
    echo "workload stopped"
    ;;
sampler_start)
    rm -f "$B/sampler.stop"
    setsid nohup sh "$B/sampler.sh" "$1" "$2" "$B/sampler.stop" > /dev/null 2>&1 &
    echo "sampler started"
    ;;
sampler_stop)
    touch "$B/sampler.stop"; sleep 2; echo "sampler stopped"
    ;;
hog_start)
    # Hold <MiB> of locked memory (8 GB-device simulation); protect the hog from the low-memory killer.
    rm -f "$B/memhog.log"
    setsid nohup "$B/memhog" "$1" > "$B/memhog.log" 2>&1 &
    pid=$!
    echo "$pid" > "$B/memhog.pid"
    i=0
    while ! grep -q '^held' "$B/memhog.log" 2>/dev/null && [ $i -lt 120 ]; do sleep 1; i=$((i + 1)); done
    echo -1000 > "/proc/$pid/oom_score_adj" 2>/dev/null
    tail -1 "$B/memhog.log"
    ;;
hog_stop)
    [ -f "$B/memhog.pid" ] && kill "$(cat "$B/memhog.pid")" 2>/dev/null
    rm -f "$B/memhog.pid"; echo "hog stopped"
    ;;
stayon_get) settings get global stay_on_while_plugged_in ;;
stayon_set) settings put global stay_on_while_plugged_in "$1" && echo "stayon=$1" ;;
collect)
    # Copy this run's game log and kernel log where adb (non-root) can pull them.
    d="$B/out/$1"
    rm -rf "$d"; mkdir -p "$d"
    cp "$T/runtime.log" "$d/runtime.log" 2>/dev/null
    cp "$T/aot-misses-111.log" "$d/aot-misses-111.log" 2>/dev/null
    # Sparse bind log (renderer GOW3_SPARSE_BIND_LOG=1): copy, then remove it so the next run
    # starts empty; the renderer recreates it at startup.
    if [ -f "$T/sparse-binds.log" ]; then
        cp "$T/sparse-binds.log" "$d/sparse-binds.log" && rm -f "$T/sparse-binds.log"
    fi
    dmesg > "$d/dmesg.txt"
    chmod -R a+rX "$d"
    ls "$d"
    ;;
*)
    echo "unknown command: $cmd"; exit 2 ;;
esac
