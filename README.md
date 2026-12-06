# The Last of Us Remastered for Android

A recompilation of **The Last of Us Remastered** (PS4, CUSA00552, update 1.11) for Android.
The game's x86-64 code is recompiled ahead of time to ARM64 on the device. A native runtime
provides the PS4 system libraries, while rendering is handled by a Vulkan renderer derived
from shadPS4.

> **No game files are provided. DO NOT ASK** The current tree and the APKs contain no game
> files. You need **your own copy** of The Last of Us Remastered **and its 1.11 update**.
> The game and all of its assets belong to Sony Interactive Entertainment and Naughty Dog.

> **This is an unofficial project.** It is not affiliated with, endorsed by or supported by
> Sony Interactive Entertainment or Naughty Dog. Use it only with game files you own.

## What it is

- An Android launcher that prepares a PKG or an extracted game folder, installs the 1.11
  update, and compiles the game's CPU code to ARM64 on the device.
- A native ARM64 runtime for the PS4 system libraries, with no x86-64 fallback in this
  version.
- A Vulkan renderer from the excellent shadPS4, a frame-rate limiter, and a compact FPS/
  GPU/CPU overlay.
- Touch controls and physical gamepad support.

## What's changed in this fork

- **GPU crashes on Adreno 740 fixed.** The renderer now binds its sparse memory arenas in 2 MiB
  blocks instead of 16 KiB. This stops the intermittent GPU command-processor faults that
  killed the game: stress runs went from 75–152 faults per run to zero at the same frame rate.
- **CPU crashes from missed switch cases fixed.** Some switch cases were never translated, so
  the game crashed when it reached them. The compiler now finds those tables and compiles the
  cases ahead of time; on the verified 1.11 image this covers 505 switches and 3,533 cases.

## Requirements

- **Android 11 or later** on a 64-bit ARM device.
- A Vulkan-capable GPU and driver. The current build stages pinned Turnip drivers for Adreno
  GPUs; see [DEVICES](docs/DEVICES.md).
- **8 GB of RAM or more.** 12 GB or more is recommended. 8 GB devices use a tighter memory
  profile that has been simulation-tested but not yet verified on real 8 GB hardware; see
  [DEVICES](docs/DEVICES.md).
- Your own **The Last of Us Remastered** game dump, and its **1.11** update. Version 1.00
  cannot be played or compiled.
- Enough storage for the extracted game, the PKG during installation, and the compiled ARM64
  library (under 100 MB on the tested device).

See [USING](docs/USING.md) for the full setup and settings guide.

## Quick start

Release APKs will be published on the
[Releases](https://github.com/chucklesb/tlou-remastered-android/releases) page. No build has
been published yet; until the first release, build the APK from source with
[BUILDING](docs/BUILDING.md).

1. Install the APK and grant the requested file access.
2. Choose your extracted game folder or install your PKG from the launcher.
3. If the game is 1.00, install its 1.11 update first. The launcher can migrate an existing
   valid 1.11 update into the game folder; back up the folder first.
4. Compile the CPU for ARM64 in **Settings → CPU and performance**. This happens once per game
   version and takes several minutes on the tested device.
5. Select **PLAY**.

During play, swipe right from the left edge of the screen or press Back to open the in-game
menu. The launcher's manual, including every setting and its default, is in
[USING](docs/USING.md).

## Status

Very much work-in-progress. Current limitations:

- Crashes can occur. These issues are given the highest priority.
- Adreno 740 (and likely other) devices should use a Turnip driver. The Qualcomm system
  driver has known rendering and stability problems.
- Even with an appropriate driver, graphical and performance issues are known to exist.
- The game exits when it is backgrounded (app switch, sleep, notification shade); keep it in
  the foreground during play.
- Incomplete language translations.
- Keyboard and mouse input are not supported yet; use touch controls or a gamepad.
- So many issues...

Report bugs with the device, GPU, driver, game version and settings, and attach the log ZIP
exported from **About → Export logs**. See [USING](docs/USING.md#troubleshooting) for details. Issues filed without these details will be promptly closed without explanation.

## Documentation

| Document | Contents |
| --- | --- |
| [USING](docs/USING.md) | Installing, preparing the game, every launcher and in-game setting, controls, saves, troubleshooting |
| [DEVICES](docs/DEVICES.md) | Requirements, tested hardware, drivers, memory and GPU policies |
| [CONFIGURATION](docs/CONFIGURATION.md) | Renderer and runtime environment switches, including diagnostics |
| [BUILDING](docs/BUILDING.md) | Nix build, manual build, release signing, tests |
| [DEVELOPMENT](docs/DEVELOPMENT.md) | Rooted-device workflow, renderer swap, benchmark kit |
| [AOT](docs/AOT.md) | The on-device ARM64 compilation pipeline |
| [ARCHITECTURE](docs/ARCHITECTURE.md) | How the launcher, compiler, runtime and renderer fit together |
| [CREDITS](docs/CREDITS.md) | Lineage, contributed code and third-party components |

## Contributing

Contributions are welcome. Read [CONTRIBUTING](CONTRIBUTING.md) for the branch and commit
style, tests and the device checklist, and [CODE_OF_CONDUCT](docs/CODE_OF_CONDUCT.md) for the
project's conduct expectations. Contributions are accepted under the project's license
(GPL-2.0-or-later); no CLA or DCO is required.

## Credits and license

The game belongs to Sony Interactive Entertainment and Naughty Dog. This fork builds on
[erickmendes22/tlou-remastered-android](https://github.com/erickmendes22/tlou-remastered-android), which in turn builds on [ravencaio/tlou-remastered-pc](https://github.com/ravencaio/tlou-remastered-pc).
The runtime builds on BilalReloaded's PS4 port runtime and the shadPS4 video core. CPU
translation uses bb-recomp and the ARM64 AOT engine builds on FEX; graphics use Mesa/Turnip
and libadrenotools. Full attribution is in [CREDITS](docs/CREDITS.md).

Project code is licensed under **GPL-2.0-or-later**; see [LICENSE](LICENSE). Third-party
components keep their own licenses.
