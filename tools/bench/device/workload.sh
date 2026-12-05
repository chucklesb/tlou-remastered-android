#!/system/bin/sh
# Repeatable benchmark input: slow camera sweeps on the right stick (ABS_Z, code 2), no movement.
# Usage: workload.sh <event node> <seconds per half sweep> <idle seconds> <stopfile>
node=$1; half=$2; idle=$3; stop=$4
set_x() { sendevent "$node" 3 2 "$1"; sendevent "$node" 0 0 0; }
while [ ! -f "$stop" ]; do
    set_x 20000;  sleep "$half"   # about 60% right
    set_x -20000; sleep "$half"   # about 60% left
    set_x 0;      sleep "$idle"   # centered
done
set_x 0
