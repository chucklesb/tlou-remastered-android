# Arena benchmark kit (sparse vs dense)

Repeatable A/B runs of TLOU Android with different buffer-arena modes on a **rooted** device. Each
mode is set through `files/tlou/gpu-env.txt`, which the patched `libgow3gpu.so` reads at startup.
Built and tested on an AYN Odin 2 Portal (Snapdragon 8 Gen 2, Adreno 740, Turnip 27.0.0-R2).

## What a run does
1. Stops the game and waits until the GPU has cooled down (`cooldown_temp_c`, default 38 °C).
2. Restores the save snapshot, so every run starts from the same point in the game.
3. Writes the run's `gpu-env.txt` (arena mode and frame-rate setting).
4. Launches the game, then presses A with the controller (title, The Last of Us, Continue) and
   waits until the game log shows `Switching world: from core to ...`.
5. Runs the workload: slow camera sweeps on the right stick, with no movement. It warms up for
   60 s, then measures for 5 min.
6. Collects the game log, the kernel log, a 1-per-second device sampler CSV and the system log.

## What it changes on the device, and how it is put back
- **Saves (`files/tlou/user`):** a snapshot is taken once with `prepare`, and a copy goes to
  `tools/bench/snapshots/`. Every run restores it. The end of the benchmark restores it again and
  checks every file by hash. `run` refuses to start if your saves have changed since the snapshot.
- **`gpu-env.txt`:** saved before the benchmark and restored, or removed if there wasn't one.
- **Screen stay-awake setting:** set to "always" during runs, then put back to its previous value.
- **`memhog` (8 GB simulation only):** held only during a run and stopped afterwards.

Keep the controller on, the device on USB, and the same fan/performance mode for the whole
benchmark. Don't touch the device during runs.

## One adb only
On WSL the kit uses the `tools/dev/adb` wrapper by itself, which runs Windows' `adb.exe` (see
[DEVELOPMENT.md](../../docs/DEVELOPMENT.md#adb)); elsewhere it uses the `adb` on PATH. scrcpy
bundles a different adb build. Two adb versions restart each other's server, which drops every
connection, including a running benchmark. Don't use scrcpy, or another adb, while a benchmark
runs.

## Steps (from WSL, in the repo root)
```sh
nix develop --command bash tools/build/build.sh --only gpu   # renderer with the pacing/memory log lines
bash tools/bench/swap_lib.sh              # interface check + install into the app
python3 tools/bench/bench.py build-memhog # only for the 8 GB simulation
python3 tools/bench/bench.py prepare      # quit the game first; snapshots the saves
python3 tools/bench/bench.py run --reps 1 --measure-s 120 --warmup-s 30 --warmup-launch   # dry run
python3 tools/bench/bench.py run --warmup-launch   # full matrix (about 3-4 hours)
python3 tools/bench/bench.py analyze tools/bench/results/<run folder>
python3 tools/bench/bench.py calibrate    # 8 GB: check MemAvailable / memhog size
python3 tools/bench/bench.py run --matrix tools/bench/matrix-8gb.toml --warmup-launch
```
`--only dense64 sparse:cap30` limits a run to some modes, or `mode:fps` pairs. Device settings
(adb, serial, package, screenshot folder) come from `tools/local.env`, not the matrices.

## Metrics (`runs.csv`, `summary.md`)
- **fps_mean:** frames per second. Most useful uncapped, since at the 30 FPS cap every mode reads about 30.
- **p50/p95/p99_ms, low1_fps:** frame-time percentiles per 5-second window, median across
  windows. low1 is the average frame rate of the slowest 1% of frames.
- **hitch50/100_per_min:** frames longer than 50 ms or 100 ms, per minute. This is the "feels
  choppy" number.
- **gpu_busy_pct, gpuclk_mhz, gpu_temp_max_c:** GPU load, clock and temperature. At the same
  FPS, lower busy % or temperature means more headroom.
- **cpu_command_pct:** CPU time of the game's GPU command thread.
- **rss_max_mib, arenas_max_mib, gpumem_max_mib, memavail_min_mib, swapout_pages:** memory cost.
- **gpu_faults_per_min, fault_threshold_kills, lmk_kills:** GPU faults, fatal fault clusters, and
  apps killed by Android's low-memory killer.

`summary.md` shows the median and range across repetitions. Cells marked `**` don't overlap the
dense64 range, so the difference is larger than the run-to-run noise.

## Caveats
- One device and one driver. Other chipsets need their own runs. The kit works on any rooted
  device with the same app, after adjusting `tools/local.env` (adb, serial, package) and the
  matrix's controller name.
- The 8 GB simulation only lowers available RAM. Swap size and kernel memory thresholds still
  come from the 16 GB device, so confirm on a real 8 GB device before relying on it.
- Sparse runs are expected to hit GPU faults and sometimes crash. A crashed run is kept, and its
  metrics are normalized by the time it ran.
