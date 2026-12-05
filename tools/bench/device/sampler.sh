#!/system/bin/sh
# Once-per-second device metrics while the game runs (root). Usage: sampler.sh <game pid> <out.csv> <stopfile>
# gpu_busy_percentage is read instead of gpubusy, which resets on every read (the game's HUD reads that one).
pid=$1; out=$2; stop=$3
G=/sys/class/kgsl/kgsl-3d0
P=/sys/class/kgsl/kgsl/proc/$pid
echo "uptime,gpu_busy_pct,gpuclk_hz,gpu_temp_mc,rss_kb,swap_kb,gpumem_mapped_b,gpumem_unmapped_b,memavail_kb,pswpin,pswpout" > "$out"
while [ ! -f "$stop" ] && kill -0 "$pid" 2>/dev/null; do
    up=$(cut -d' ' -f1 /proc/uptime)
    busy=$(tr -dc '0-9' < $G/gpu_busy_percentage)
    clk=$(cat $G/gpuclk)
    temp=$(cat $G/temp)
    rss=$(awk '/^VmRSS/ {print $2}' /proc/$pid/status 2>/dev/null)
    swp=$(awk '/^VmSwap/ {print $2}' /proc/$pid/status 2>/dev/null)
    gm=$(cat $P/gpumem_mapped 2>/dev/null)
    gu=$(cat $P/gpumem_unmapped 2>/dev/null)
    ma=$(awk '/^MemAvailable/ {print $2}' /proc/meminfo)
    sw=$(awk '/^pswpin/ {i=$2} /^pswpout/ {o=$2} END {print i "," o}' /proc/vmstat)
    echo "$up,$busy,$clk,$temp,$rss,$swp,$gm,$gu,$ma,$sw" >> "$out"
    sleep 1
done
chmod 644 "$out"
