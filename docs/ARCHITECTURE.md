# Architecture

This page describes how the pieces of the port fit together. It is an overview, not a build
guide; see [BUILDING](BUILDING.md) for the build, [AOT](AOT.md) for the compiler pipeline and
[CONFIGURATION](CONFIGURATION.md) for the renderer switches.

## Components

| Component | Location | Responsibility |
| --- | --- | --- |
| Android launcher | `android-launcher/` | Onboarding, file access, game preparation, update installation, ARM64 compile orchestration, game launch, in-game menu, HUD, touch controls, save UI, driver selection |
| Preparation tools | `android/bionic/`, `android/aot/` | PKG extraction, game-image preparation, patch generation, AOT frontend, compiler packaging |
| AOT compiler | bb-recomp, pinned and patched in `android/aot/` | Translates the game's x86-64 guest code to ARM64 at build time on the device |
| AOT CPU engine | `libgow3cpu.so`, built from FEX's guest CPU sources | Provides the ARM64 CPU ABI, guest memory and dispatcher used by the compiled code |
| Native runtime | `gow3_pc/src/` | PS4 system-library reimplementation: memory, threads, semaphores, files, audio, video decoding, savedata, kernel services, game hooks |
| Vulkan renderer | `gow3_pc/gpu/` | PS4 GPU command processing, resource and pipeline management, sparse buffer arenas, readback, presentation handoff |
| Presenter | `Gow3Present.java` + `libgow3present.so` | Receives `AHardwareBuffer` frames over a Unix socket and displays them on an Android `SurfaceView` |
| Build and tools | `tools/build/`, `tools/bench/`, `tools/dev/` | Reproducible build shell, benchmark kit, adb wrapper, test runner |

## Startup and setup

1. The launcher asks for all-files access. The game folder lives outside the app's private
   storage, so the preparation tools need a path the app can read and write.
2. `MainActivity` accepts either an extracted game folder (with `eboot.bin` and `sce_sys`) or a
   PKG. A PKG is extracted into a user-chosen `CUSA00552` folder; an extracted folder is used
   in place.
3. `InstallTools` runs the packaged preparation tools. They verify the game's executable,
   apply the known 1.11 patches, and produce the prepared image: `boot-linked.bin`,
   `content.bin`, the `tlou-view` app directory and the patch metadata.
4. If the base is 1.00 and a valid 1.11 update is present, the launcher can migrate it into the
   game folder. `UpdateInPlace` performs the copy as a transaction and rolls back on failure.
   An existing ARM64 library is kept only when the executable it was built from is unchanged.
5. `GameInstallState` records the effective game version and executable hashes in a marker
   file next to the prepared image. The launcher and the AOT validator use it to reject a
   mismatched game or a stale library.

## ARM64 compilation

The shipping build has one CPU backend: ahead-of-time translation to ARM64. There is no x86-64
fallback.

- `android/aot/aot_local.py` takes the prepared image, the game executable, the pinned
  bb-recomp compiler bundle, the selected patch options and the previous miss log.
- It verifies the executable's SHA-256 and the original instruction bytes for every patch,
  recovers switch targets and indirect entries, and drives bb-recomp to produce
  `libtlouaot.so` plus metadata.
- All verified resolutions and effect patches are compiled as function variants in one
  library. `patches.bin` selects them at launch, so changing a resolution or effect does not
  require a new compile. Cheats can require an additional compile if their variants were not
  built.
- `aot-report.json` records the status, coverage, variant counts and input hashes.
  `RuntimeAot.java` validates that report and the library against the current game before the
  launcher will start it.
- The runtime loads `libtlouaot.so` as `BB_AOT`, with `libgow3cpu.so` as the AOT engine and a
  stack-size preload. Missing guest entries are written to `aot-misses-*.log` for the next
  incremental compile.

The full pipeline, command-line options and report fields are in [AOT](AOT.md).

## Runtime

The launcher starts the native `tlou-probe` executable inside the app's private storage. The
process receives:

- the prepared boot image and content profile;
- the `tlou-view` app directory and the per-user save directory;
- the selected ARM64 library and its engine path;
- the renderer driver path and the Android input/audio/presenter endpoints;
- the launch environment built by `PortSettings`.

`gow3_pc/src/` provides the PS4 environment: guest memory and page protection, threads and
fibers, synchronization, file and content access, savedata, RTC, video decoding, audio output,
the game's own settings, and the platform hooks that keep the game running on the port. The
shipping build has no x86-64 FEX fallback; `libgow3cpu.so` is the ARM64 AOT engine built from
FEX's guest CPU sources.

The runtime writes its log next to the launcher's state. `RunLog` rotates the previous run to
`runtime-previous.log` on each start.

## Renderer and presentation

`gow3_pc/gpu/` is the Vulkan renderer derived from the shadPS4 video core, adapted to the
TLOU command stream. Its main jobs are:

- translate PS4 draw, dispatch and copy commands into Vulkan;
- track guest memory and synchronize GPU writes back to the guest (readback 1, with selective
  end-of-pipe/physics readbacks);
- manage images, buffers, descriptors and pipelines, including a pipeline cache;
- back guest buffer ranges with sparse Vulkan arenas when the driver supports sparse
  residency, or dense arenas otherwise;
- present completed frames to the Android side.

The arena implementation binds sparse memory in 2 MiB blocks; this avoids the GPU
command-processor faults seen with smaller binds on Turnip and Adreno 7xx. `GOW3_DENSE_ARENAS`
is the manual escape hatch when sparse residency is unavailable or a driver rejects it. The
details and diagnostics are in [CONFIGURATION](CONFIGURATION.md).

Presentation is split across the process boundary. The game writes frames as
`AHardwareBuffer`s to a Unix socket. `libgow3present.so` owns the socket, attaches the buffers
to an Android `SurfaceControl`, and keeps listening while the `SurfaceView` comes and goes;
frames are dropped when no surface is attached. This lets the game survive an app switch or a
display change without losing its connection.

## Input and audio

Input is file-based. `PadBridge` writes the current pad state atomically to
`files/tlou/controller.state`; the runtime samples it. The same bridge merges physical gamepad
events and the touch overlay's virtual input. Keyboard and mouse input are not wired to the
pad in this version.

Audio goes through a FIFO. The runtime's audio path writes 16-bit stereo 48 kHz PCM into
`files/tlou/audio.fifo`; `AudioBridge` plays it with a low-latency `AudioTrack` and keeps the
FIFO open so a restarted game can reconnect. If the bridge does not become ready, the launcher
starts the game without sound rather than failing the launch.

## Saves and settings

Save data lives in `files/tlou/user`, guarded by `SaveArchive.lock` so the game and the
launcher cannot write it at the same time. `GameChoiceBridge` handles the game's save/load
requests; the launcher can replace the game's list with its own selector and returns the chosen
slot. Export and import use ZIP archives; import preserves the previous data as a backup.

Settings are stored in the `tlou` `SharedPreferences` file. `PortSettings` turns them into the
launch environment and `patch-options.json`; the prepare step turns the patch options into
`patches.bin`. The in-game menu writes the same preferences, and `GameActivity` applies the
live settings (display mode, HUD, controls, language). Renderer settings can also be supplied
through `files/tlou/gpu-env.txt` on a rooted device; see [CONFIGURATION](CONFIGURATION.md).

## Build and test

The Nix flake at the repository root provides the Android SDK/NDK, JDK and native build
libraries. `tools/build/build.sh` runs the native and Java build steps and packages the APK;
`android/bionic/package_apk.sh` stages the runtime, AOT compiler and pinned drivers, then lets
Gradle sign the release APK.

`tools/test.sh` runs the AOT unit tests, Android pipeline tests, runtime contract tests and
launcher fps tests. `--gradle` adds the launcher's unit tests and lint. Device work is
described in [DEVELOPMENT](DEVELOPMENT.md).

## Boundaries

- No game files, prepared images or compiled game code are part of the repository or a release.
- The supported game version is 1.11. A 1.00 image is rejected for play and compilation.
- The ARM64 library is tied to the executable and compiler version that produced it; a game or
  compiler change requires a new compile.
- Renderer and runtime fixes target the project's code. Device or driver workarounds are
  documented and kept behind settings or clearly identified code paths.
