# Contributing

Contributions are welcome: bug reports, fixes, documentation and device results. This page
covers the workflow and the checks expected before a change is merged.

## Issues and pull requests

- Search the existing [issues](https://github.com/chucklesb/tlou-remastered-android/issues)
  before opening a new one.
- Open an issue before a large change or refactor, so the approach can be agreed first.
- Pull requests target `main`. Keep each pull request focused on one change.
- Describe what changed and why, and say how it was tested. Performance or stability claims
  need measurements, not impressions; see the benchmark kit in
  [DEVELOPMENT](docs/DEVELOPMENT.md).
- Everything in the repository is written in English: code, comments, documentation, commit
  messages and log output.

## Licensing

Contributions are accepted under the project's license, **GPL-2.0-or-later** (inbound =
outbound). No CLA and no DCO is required: by submitting a pull request you confirm that you
have the right to contribute the code under that license.

## Code of conduct

Participation is covered by [CODE_OF_CONDUCT.md](docs/CODE_OF_CONDUCT.md).

## Development setup

Building needs Linux x86-64 (WSL2 is supported). The Nix flake at the repository root provides
the Android SDK/NDK, JDK and the native build environment:

```sh
nix develop
./tools/build/env.sh      # once, into tools/build/.deps/
./tools/build/build.sh    # all build steps; the APK lands in out/release/
```

Game files are not needed to build. The APK ships the on-device preparation tools and uses the
user's own game files on the device. Details and the manual build steps are in
[BUILDING](docs/BUILDING.md).

Run the test suites inside the build shell:

```sh
nix develop --command bash tools/test.sh
nix develop --command bash tools/test.sh --gradle   # also the launcher's unit tests and lint
```

The AOT, Android pipeline, host unit, runtime contract and launcher fps suites must stay
green. If you change Java code, run the Gradle suite as well. GitHub Actions runs the same
suites on pull requests; tag pushes build the signed APK for a draft release. See
[BUILDING](docs/BUILDING.md#ci-and-releases).

## What not to commit

Never commit:

- game files, extracted game folders, prepared images or anything derived from them;
- compiled AOT libraries or shader caches;
- saves, save snapshots or benchmark results;
- signing keys, keystores, passwords or `.env` files;
- logs or screenshots that contain personal paths, account names or other private data.

`.gitignore` covers the usual build output and local settings. Check `git status` before
committing.

## Branches and commits

- Name branches `feature/...`, `fix/...`, `perf/...`, `docs/...` or `chore/...`.
- Keep commits small and self-contained. One topic per commit.
- Use a short title in the form `area: summary` (under about 60 characters), then a body in
  plain sentences: what changed, why, and how it was verified. For example:

  ```
  gpu: bind sparse arenas in 2 MiB blocks

  Turnip on Adreno 7xx faulted when sparse binds used smaller blocks.
  Bind granule is now 2 MiB; GOW3_SPARSE_BLOCK_KB remains as a testing
  override.

  Verified on the Odin 2 Portal: 0 GPU fault thresholds in three 30-minute
  runs, and no change in mean FPS.
  ```

- Rebase onto the current `main` before merging. Do not merge a branch with unresolved test
  failures or an unverified device change.

## Documentation

A change updates the documentation for the area it affects:

| Code area | Document |
| --- | --- |
| Renderer environment switches | [CONFIGURATION](docs/CONFIGURATION.md) |
| Launcher screens and behaviour | [USING](docs/USING.md) |
| Build system, toolchain, CI | [BUILDING](docs/BUILDING.md) |
| AOT compilation pipeline | [AOT](docs/AOT.md) |
| Supported devices and drivers | [DEVICES](docs/DEVICES.md) |
| Component responsibilities and data flow | [ARCHITECTURE](docs/ARCHITECTURE.md) |

If it is unclear which document applies, say so in the pull request rather than leaving the
documentation stale.

## Device test checklist

A build that passes the host tests is not a device test. Before asking for a device change to
be merged, check the parts your change touches on a real device:

- Install the APK over the previous build and confirm the app keeps its settings and saves.
- Grant file access, select the game folder, and confirm preparation succeeds.
- For a 1.00 base with a separate 1.11 update, confirm the update is detected and the
  migration keeps the game playable.
- Compile the ARM64 CPU once and launch to the title screen and into gameplay.
- Change resolution and an effect patch, then relaunch without recompiling; the image and HUD
  must match the selected options.
- Save, quit, relaunch and load the save. Export saves as ZIP, re-import them, and confirm the
  game still sees the slots.
- With touch controls, check every button and both sticks. With a gamepad, check the face
  buttons, sticks, triggers, D-pad, Start/Select and the L3+R3 shake shortcut.
- Put the game in the background once to confirm the known behaviour has not changed
  unexpectedly.
- Read the exported logs: no new GPU faults, AOT misses, driver errors or save-lock failures.

For a renderer change, use the benchmark kit rather than a single subjective run: several
interleaved runs of the same scene, with the save snapshot restored. Back up the user's saves
before the kit's first `prepare` and put them back afterwards. For a driver change, record the
driver name and version.

Device work needs a rooted device only for the renderer swap, benchmark kit and similar
development tools. Normal gameplay does not need root.
