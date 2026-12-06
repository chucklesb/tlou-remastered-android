# TLOU Remastered for Android

An Android port of The Last of Us Remastered (PS4, CUSA00552, update 1.11). The game's x86-64
code is compiled ahead of time to ARM64 on the device (bb-recomp, driven by
`android/aot/aot_local.py`), PS4 system libraries are reimplemented in a native runtime
(`gow3_pc/src`), and rendering uses a Vulkan renderer derived from shadPS4 (`gow3_pc/gpu`). The
Android launcher (`android-launcher/`) prepares the user's own game files, compiles the CPU
code and starts the game. No game files are included or ever committed.

Independent project. It started from erickmendes22/tlou-remastered-android, which built on
ravencaio/tlou-remastered-pc. We don't send changes back. Upstream fixes are ported only when
the user approves them; the commit names the upstream release it came from.

## Layout

- `android/` — Android integration: the AOT pipeline (`aot/`, driven by `aot_local.py`) and
  its unit tests
- `android-launcher/` — the launcher app: prepares the game files, compiles the CPU code,
  starts the game
- `gow3_pc/` — the port: native runtime (`src/`), Vulkan renderer (`gpu/`), third-party
  submodules
- `tools/` — build kit (`build/`), benchmark kit (`bench/`), adb wrapper (`dev/adb`), test
  runner (`test.sh`), patch-table and validation modules
- `docs/` — documentation

## Build and test

Build with the Nix flake: `nix develop`, then `tools/build/env.sh` (once) and
`tools/build/build.sh` — see `docs/BUILDING.md`. Rooted-device work (renderer swap,
benchmark kit) is in `docs/DEVELOPMENT.md`. Tests: `tools/test.sh` runs the AOT, Android
pipeline, host unit, runtime contract and launcher fps suites. CI runs the same suites on
pull requests and builds a signed APK for a draft release on `v*` tags; see
`docs/BUILDING.md`.

## Rules

- **Docs follow the code.** A change updates the docs it affects in the same commit:

  | Code area | Doc |
  |---|---|
  | Renderer settings (`GOW3_*` environment switches) | `docs/CONFIGURATION.md` |
  | Launcher behaviour and screens | `docs/USING.md` |
  | Build system, toolchain, CI | `docs/BUILDING.md` |
  | AOT compile pipeline | `docs/AOT.md` |
  | Supported devices and drivers | `docs/DEVICES.md` |
  | Behaviour not covered above | `docs/`, with a page for it |

  When a change touches an area with no doc yet, or it's unclear, list the stale docs and ask.
  A pre-commit check will enforce what a script can see (broken links, undocumented `GOW3_*`
  switches, UI text outside string resources).
- **English everywhere.** Docs, comments, commit messages and log output are in English.
  Every user-facing string in the launcher lives in Android string resources
  (`res/values/strings.xml`, English); translations go in `values-<locale>/` and come from
  contributors. No UI text in code.
- **Never commit** game files or anything derived from them (eboot, linked images, compiled
  AOT libraries, shader caches), saves, signing keys or keystores, or logs that contain
  personal paths.
- **Fix the port, not the device.** The target devices and their drivers are treated as
  stable; fixes go in our code. A workaround (a guess, a fallback, a device-specific path)
  ships switched off behind a setting, and the workaround is recorded with what would
  replace it. Prefer one behaviour for every device over per-device exceptions.
- **Drivers ship with the app until the downloader replaces them.** The goal is no bundled
  GPU drivers: the app works with the device's own driver, and recommended drivers are
  documented and downloaded by the user. The current build still stages pinned Turnip
  drivers; see `docs/DEVICES.md`.
- **Measure before claiming.** Performance or stability claims come from the benchmark kit
  (several interleaved runs, the same scene); a fix for an intermittent bug needs a control
  run that still shows the bug.

## Device work

- Device commands are fail-safe and described exactly; back up before overwriting anything on
  the device (saves, the game's settings file).
- Verify automation interactively (one input, then a screenshot) before running it unattended.
- The benchmark kit restores its own save snapshot: back up the user's current saves first and
  put them back afterwards.
