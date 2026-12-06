# Development on a rooted device

Everything in this document needs a **rooted** device with the app installed. The device
setup below was built and tested on an AYN Odin 2 Portal.

## Machine settings

`tools/local.env` (git-ignored; template in `tools/local.env.example`) holds the
machine-specific values: the device serial, the installed package, the screenshot folder, the
swap interface reference and, if needed, the Windows adb.exe path. The bench and swap scripts
read it.

## adb

On WSL the USB device is attached to Windows, so adb goes through the `tools/dev/adb`
wrapper: it runs Windows' `adb.exe`, which owns the one adb server, and converts WSL paths
for push/pull/install. It needs Google's Platform-Tools installed on Windows, and finds
`adb.exe` on PATH or in the default SDK folder (otherwise set `ADB` in `tools/local.env`).

The build shell and the bench and swap scripts put the wrapper first on PATH themselves
(`tools/dev/prefer-wsl-adb.sh`). To use it from any other shell, link it as `adb`:

```sh
ln -s "$PWD/tools/dev/adb" ~/.local/bin/adb
```

On native Linux, and on WSL without a Windows `adb.exe`, the `adb` on PATH is used.

**One adb only** — scrcpy bundles a different adb build, and two versions restart each
other's server, dropping every connection including a running benchmark.

## Swapping the renderer

The launcher re-copies `tlou-probe` out of the APK on every launch, so only the renderer
library in the installed app can be replaced without reinstalling (re-signing would need an
uninstall, which deletes the saves). To install a rebuilt renderer:

```sh
nix develop --command bash tools/build/build.sh --only gpu
bash tools/bench/swap_lib.sh            # or: swap_lib.sh path/to/libgow3gpu.so
```

`swap_lib.sh` checks the new library's interface against the original (the `TLOU_REF_LIB`
file in `tools/local.env`), refuses if the game is running, then root-copies it into
`/data/app/.../lib/arm64/libgow3gpu.so` with the right owner, mode and SELinux label and
verifies the hash. Reinstalling the APK restores the original.

The runtime cannot be hot-swapped: a runtime change needs an APK reinstall.

## Renderer settings (`gpu-env.txt`)

The renderer reads `files/tlou/gpu-env.txt` (owner = app uid, mode 600) before the driver
loads. Known keys: `GOW3_*` (e.g. `GOW3_DENSE_ARENAS`, `GOW3_DENSE_ARENA_PAGE_MB`,
`GOW3_FPS_LIMIT`, `GOW3_VBLANK_HZ`, `GOW3_VSYNC`, `GOW3_SPARSE_BLOCK_KB`,
`GOW3_SPARSE_BIND_LOG`, `GOW3_SPARSE_VALIDATE`, `GOW3_SPARSE_BIND_SYNC`), `TU_*`, `FD_*`
and `MESA_*`. Every switch is documented in `docs/CONFIGURATION.md`.

Game log: `/data/data/<package>/files/tlou/runtime.log` (rotated to `runtime-previous.log`
on every launch); `launch.log` sits one folder up.

## Benchmark kit (`tools/bench/`)

Repeatable A/B runs on the rooted device, driven by `bench.py` with a matrix
(`matrix*.toml`): per-mode `gpu-env.txt` overrides, controller navigation into gameplay,
camera-sweep workload, warmup + measurement, and log/sampler collection. Read
`tools/bench/README.md` for the full picture. In short:

```sh
python3 tools/bench/bench.py prepare   # quit the game first; snapshots the saves (device + PC copy)
python3 tools/bench/bench.py run --matrix tools/bench/matrix-r2-validate.toml --reps 1
python3 tools/bench/bench.py analyze tools/bench/results/<run folder>
python3 tools/bench/bench.py build-memhog   # 8 GB simulation only (needs nix develop)
```

Every run restores the save snapshot (the live saves are checked against it first), and the
kit puts back `gpu-env.txt` and the stay-awake setting at the end. Back up the user's
current saves before `prepare`. Results, logs and snapshots stay out of git.

`tools/bench/interactive.sh` drives the device step by step (screenshot, press, stick) to
check navigation by eye.

## Runtime boundaries

- Readback 1 is retained. The observed 01.00 physics output has its selective EOP readback
  path; do not restore global Readback 2.
- App language selection is independent of the game's own language menu.
- Save metadata and thumbnail handling must retain the selected native slot.
- The static-ray-hit bounds guard skips only invalid results and keeps the original path for
  valid hits; its source audit is retained in the Android tree.
- Automated tests and successful builds do not replace device regression tests.

The general device checklist expected for a contribution is in
[CONTRIBUTING](../CONTRIBUTING.md#device-test-checklist).

CPU translation uses bb-recomp, and the ARM64 CPU engine builds on FEX; the TLOU runtime,
renderer, Android presenter and installer retain their respective source and third-party
licensing obligations.
