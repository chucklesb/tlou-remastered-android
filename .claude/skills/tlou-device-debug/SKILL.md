---
name: tlou-device-debug
description: Debug, patch and benchmark The Last of Us Remastered Android port on the rooted AYN Odin 2 Portal (Snapdragon 8 Gen 2 / Adreno 740) over adb from WSL - logs and GPU-fault counting, renderer-only library swap (runtime changes need an APK rebuild), gpu-env.txt overrides, AOT-frontend push, controller driving and screenshots, and the arena benchmark. Use for any TLOU crash, performance or renderer work on the device.
---

# tlou-device-debug

Device work on the TLOU Remastered Android port. Run every command from the repo root in WSL.
Human-facing device setup is `docs/DEVELOPMENT.md`; bench details are in `tools/bench/README.md`.

## Installed packages and source

- **New package:** `io.github.chucklesb.tlouremastered` (release-signed). It runs the current
  `main` renderer: 2 MiB sparse blocks, cache 12/6, and the `gpu-env.txt` reader.
- **Old package:** `com.daedalus.tlou.remastered.aotnative2` is still installed as a fallback. It
  is debug-signed, so it cannot be updated with our release APK. Its renderer is the block2m
  build (2 MiB fix, cache 11/5).
- **Only `libgow3gpu.so` can be hot-swapped.** The launcher re-copies `tlou-probe` on every
  launch, and runtime or launcher changes need an APK rebuild and reinstall. The new package is
  release-signed, so a later build with the same key updates it in place; the old package cannot
  be updated.

## Machine settings and ground rules

- `tools/local.env` (git-ignored; template `tools/local.env.example`) holds `TLOU_SERIAL`,
  `TLOU_PACKAGE`, `TLOU_REF_LIB` (the swap interface reference) and optionally `TLOU_SHOTS` and
  `ADB` (the Windows `adb.exe`, if it is not found automatically). `CLAUDE.local.md` documents
  the machine.
- **One adb only:** on WSL, `tools/dev/adb` runs the Windows SDK's `adb.exe`, which owns the one
  server the device is attached to. The build shell and the bench scripts put it first on PATH
  (`tools/dev/prefer-wsl-adb.sh`), ahead of the Nix SDK's Linux `adb`. Never use scrcpy's adb:
  two versions restart each other's server and drop every connection, including a running
  benchmark.
- The wrapper gives `adb.exe` no stdin unless stdin is a terminal, the command is `exec-in`, or
  `ADB_STDIN=1` is set. Set `ADB_STDIN=1` only when piping into `adb shell`.
- Transfer files and binaries with `adb pull`/`adb push` and check sha256 on both ends;
  `adb exec-out` is fine for **text** streams (dmesg, logcat), never for binary data.
- Destructive commands must be named exactly, with no wildcards. Back up the user's saves
  (`ops.sh backup_to`) before any automated launch. Verify automation interactively — one press,
  one screenshot — before an unattended run.
- Known limitation: `bench.py` selects the device with a matrix `serial` or `ANDROID_SERIAL`, not
  `TLOU_SERIAL`; with one attached device it works. Do not claim `local.env` selects the bench
  device.
- Package `io.github.chucklesb.tlouremastered` (debug builds add `.debug`), activity
  `io.github.chucklesb.tlouremastered.GameActivity`; `ops.sh` hardcodes `ACT`.

## Logs, GPU faults and unplugged capture

- **Game log:** `/data/data/<package>/files/tlou/runtime.log`; each launch rotates it to
  `runtime-previous.log`, so copy it before relaunching. `launch.log` sits one folder up.
  AOT-misses logs are versioned: `aot-misses-111.log` (1.11) or `aot-misses-100.log` (1.00).
- **Unplugged play test:** push the script yourself (`bench.py` does not) and start it as root:
  ```sh
  adb push tools/bench/device/playlog.sh /data/local/tmp/tlou_bench/
  adb shell "su -c 'setsid nohup sh /data/local/tmp/tlou_bench/playlog.sh <dir> > /dev/null 2>&1 &'"
  touch <dir>/stop          # via adb; stops all recorders within ~15 s
  ```
  It records logcat (10 MiB × 5), `dmesg -w` (200 MiB cap), one runtime.log copy per game pid
  and the AOT-misses log. Check it is running with `ps -A -o PID,ARGS`; `pgrep -f playlog.sh`
  also matches the `su -c` command line.
- **Manual capture:** `adb logcat -b all -v threadtime -T 1` and
  `adb exec-out "su -c 'dmesg -w'"` as background text streams, with `adb wait-for-device`
  reconnect loops.
- **Counting GPU faults:** kernel lines `tlou-probe[<pid>]: ctx` and `gpu fault threshold
  exceeded`, for the game's pid only. De-duplicate with `sort -u` because reconnects re-dump the
  buffer. Time them by the kernel clock (`/proc/timer_list` "now at"; `ops.sh kclock`), not
  uptime. AHB bus errors are background noise on Turnip.
- For measured claims use the logs `bench.py` collects, not ad-hoc captures.

## Renderer swap

```sh
nix develop --command bash tools/build/build.sh --only gpu   # ~30 s; source is the repo
bash tools/bench/swap_lib.sh [path/to/libgow3gpu.so]        # game must be closed
```

`swap_lib.sh` checks the interface against `TLOU_REF_LIB`, refuses while the game runs, root-copies
the library with the right owner/mode/SELinux label and verifies the hash.

`TLOU_REF_LIB` is the new package's installed renderer
(`~/dev/kalama/backups/installed-libgow3gpu-newapp.so`). A bare `swap_lib.sh` installs
`out/android-bionic/lib/libgow3gpu.so` into the new package, and the interface matches. Do not
swap a `main` build into the old package: its reference expects the old `libvulkan.so` entry and
the check refuses. The old package keeps its block2m renderer for fallback. The build log is
`tools/build/logs/gpu.log`.

## `gpu-env.txt` overrides

Path `files/tlou/gpu-env.txt` (owner = app uid, mode 600, SELinux context copied from
`files/tlou`). Install with `ops.sh setenv <pushed file>`; `saveenv`/`restoreenv` save and put
back the old one (the bench kit does this per run). It accepts `GOW3_*`, `TU_*`, `FD_*` and
`MESA_*` keys, and each applied line is logged as `GPU: gpu-env.txt override key=value`.

- **The new package and `main` read the file**; the old block2m renderer reads it too.
- **Arena:** 2 MiB sparse blocks are built in (the fault fix). `GOW3_SPARSE_BLOCK_KB=2048` is the
  same, `16` restores the faulting behavior. `GOW3_DENSE_ARENAS=1` is a manual escape hatch, not
  the fix; `GOW3_DENSE_ARENA_PAGE_MB=16|32|64` and `GOW3_ARENA_PAGE_MB` set page sizes.
- **Sparse diagnostics (experiments only):** `GOW3_SPARSE_BIND_LOG`, `GOW3_SPARSE_VALIDATE`,
  `GOW3_SPARSE_BIND_SYNC` (sync amplifies faults).
- **Shader workarounds:** `GOW3_UNIFORM_BARRIERS`, `GOW3_LDS_BARRIERS`, `GOW3_RTZ` remain on the
  backup WIP, not `main`; the upstream LDS switches `GOW3_LDS_BARRIERS_MULTIWAVE`,
  `GOW3_LDS_BARRIER_REGIONS`, `GOW3_WAVE_BUFFER_BARRIERS`, `GOW3_LOG_LDS`,
  `GOW3_LDS_BARRIER_SITES` are separate.
- **Frame rate:** `GOW3_FPS_LIMIT`, `GOW3_VBLANK_HZ`, `GOW3_VSYNC`; uncapped is `120 / 0 / 0`.
  The launcher sets `GOW3_VSYNC=1` by default.

## Push the AOT frontend (no APK needed)

- **What the app runs:** `files/install-tools-2/source/android/aot/aot_local.py`, through the
  app's own Python, when the CPU (ARM64) recompile is triggered from the launcher.
- **Why a pushed copy sticks:** the tools folder is re-extracted only when the APK's
  `lastUpdateTime` changes (its `.ready` file), and nothing checks the file's hash. A pushed copy
  (owner = app uid, SELinux context copied from its folder) is used until the next app update.
- **Diff against `HEAD`:** `main` has the generic switch recovery; the new app's tools.zip and
  a pushed copy should match `git show HEAD:android/aot/aot_local.py`. sha256 both before pushing.
- **Cost:** a change to the entry set means a full recompile (the unit table changes).
- **Tests:** `test_aot_local.py` and `test_generic_switches.py` are both on `main`. Run the
  suites through `nix develop --command bash tools/test.sh` (see below).

## Clean-slate reset (game state only)

Never use `pm clear` or Android's "Clear storage": it also wipes the game-folder setting and
imported drivers, and the tools folder is re-extracted from the APK, which puts back the
unpatched `aot_local.py`.

With the game stopped, under `files/`:
- empty the directories `tlou/{user,cache,shader,previous-shader-captures,captures,temp,tmp,log,screenshots}`,
  keeping the directories themselves for their owner and label;
- delete exactly `tlou/runtime.log`, `tlou/runtime-previous.log`, `tlou/runtime.pid`,
  `tlou/aot-misses-111.log` (or `-100.log`), `tlou/gpu-env.txt` and `tlou/sparse-binds.log`;
- remove `tlou-aot-work-off/` (and `-100/` for 1.00).

Use `find <dir> -mindepth 1 -delete | wc -l`, not wildcards; toybox prints every deleted path.
Keep `tlou-prepared/`, `drivers/`, `install-tools-2/` and `/data/local/tmp/tlou_bench/` (bench
snapshot and the user-play backup). Then the user runs the launcher's compile-and-play action
(~6 minutes).

## Drive the game and look at it

```sh
bash tools/bench/interactive.sh shot <name>       # screenshot into tools/bench/shots/
bash tools/bench/interactive.sh press 304         # A, held 200 ms; 305 B, 307 X, 308 Y; 544-547 dpad
bash tools/bench/interactive.sh stick 20000 3     # right stick horizontal for 3 s, then centers
```

- `stick` writes only `ABS_Z` (right-stick horizontal); there is no vertical or left-stick
  control. The old desktop pad's two-stick assumption does not apply.
- `press` does not check the foreground. Before automation use `ops.sh safe_press` (it prints
  `not-foreground: <pkg>` and exits 3) or check `ops.sh top`; `bench.py` uses `safe_press` and
  ends the run with `not-foreground` instead of pressing blind.
- Navigation from launch: title → A → "The Last of Us" → A → "Continue" → A. Presses during a
  menu animation are ignored, so retry until the log shows the load started
  (`Switching world: from core to`). Gameplay starts about 40 s later; the marker is
  `Physics result readbacks (5 s): [1-9]`.
- Never use `input keyevent`: presses are too short for the game's ~30 Hz polling.
- `ops.sh launch` starts GameActivity with the prepared path; `ops.sh stop` force-stops it.

## Bench kit and save semantics

```sh
python3 tools/bench/bench.py prepare        # quit the game first; snapshots the saves (device + PC)
python3 tools/bench/bench.py run            # the matrix, unattended
python3 tools/bench/bench.py analyze tools/bench/results/<run folder>
python3 tools/bench/bench.py build-memhog   # 8 GB simulation only (needs nix develop)
python3 tools/bench/bench.py calibrate      # then: run --matrix tools/bench/matrix-8gb.toml
```

- `run` refuses unless `ops.sh verify` prints `match`. `verify` compares the live saves **only
  against the bench snapshot** and takes no name. `prepare --force` re-snapshots the current
  saves.
- If the live saves are the user's playthrough, back them up first
  (`ops.sh backup_to user-play-<date>`) and restore afterwards (`ops.sh restore user-play-<date>`).
  `verify` then legitimately prints `differs`; `restore <name>` hash-checks its own tarball before
  swapping.
- `gpu-env.txt` and the stay-awake setting are saved and restored by the kit. An interrupted run
  cannot clean up: `stop`, `restore`, `verify` (expect `match`), `restoreenv`, then
  `stayon_set <value captured with stayon_get before the run>`. If the value is unknown, ask the
  user (the device's usual value is 15).
- One adb only; don't touch the device during runs. Results, shots and snapshots are git-ignored.

## Host tests and pointers

`nix develop --command bash tools/test.sh` from the repo root runs the AOT, Android pipeline,
runtime contract and launcher fps suites; `--gradle` adds the launcher unit tests and lint. Run
it inside `nix develop`: the contract suites compile C/C++ on the host, and the AOT probe test
needs the toolchain. Host tests do not replace device regression tests.

See `docs/DEVELOPMENT.md` (device setup), `tools/bench/README.md` (bench details),
`docs/BUILDING.md` (build and tests), `docs/AOT.md` (switch recovery) and
`docs/CONFIGURATION.md` (renderer settings).

## Keeping this current

- Update this file when the installed package, its renderer or the device state changes; keep
  `tools/local.env`, `CLAUDE.local.md` and `tools/local.env.example` in step.
