# Building

Building needs a Linux x86-64 host (WSL2 is supported), Android SDK/NDK, JDK 17 and Gradle.
The Nix flake at the repo root provides all of them, plus the conda environment with the
native build libraries. Game files are not needed to build; the APK ships the on-device
preparation tools, and the user's own game files are prepared on the device.

## Nix build

```sh
nix develop                      # enters the build shell (SDK 35, NDK 29.0.14206865, JDK 17)
./tools/build/env.sh             # once: conda env into tools/build/.deps/ + a Rust toolchain
./tools/build/build.sh           # all steps, logging to tools/build/logs/<step>.log
```

`build.sh` runs the CI's native build steps in order:
`deps fex gpu-configure gpu runtime python pkg verify package`. Useful flags:

- `./tools/build/build.sh --only gpu` — renderer only (about 30 s after the first full build)
- `./tools/build/build.sh --from gpu` — GPU, runtime link and the APK after a renderer change
- `./tools/build/build.sh --to verify` — stop before packaging and signing; CI uses this
- `./tools/build/build.sh --help`

Outputs land in `out/android-bionic/`; the APK comes from `android/bionic/package_apk.sh`
and ends up in `out/release/`. The package step builds and signs the release APK with
Gradle. Supply the release signing credentials described in [Release
signing](#release-signing); without them the APK is unsigned and the package step stops
instead of writing `out/release/`.

The source tree defaults to the repo root (`TLOU_SRC` overrides it), so the same scripts work
against a checked-out worktree for A/B builds.

## Manual build (no Nix)

With the dependencies set up yourself (see the Nix flake and
`tools/build/deps/environment.yml` for exact versions):

```sh
export TLOU_NDK=/path/to/android-ndk-r29
bash android/bionic/build_deps.sh
bash android/bionic/build_fex.sh
bash android/bionic/build_gpu.sh
bash android/bionic/build_runtime.sh --link-only
bash android/bionic/build_python.sh
bash android/bionic/build_pkg.sh
python3 android/bionic/stage_tools.py
bash android/bionic/package_apk.sh
```

## Release signing

The release APK is signed by Gradle with the project's permanent release key. The key and its
passwords are never committed: keep the keystore outside the repository and put the passwords in
`~/.gradle/gradle.properties` (mode 600) or pass them through the environment. `.gitignore`
already covers keystores, keys and `.env` files.

Create the keystore once. `keytool` prompts for the passwords, so they never appear on a command
line; use the same password for the store and the key (PKCS12 has one password):

```sh
mkdir -p "$HOME/keys" && chmod 700 "$HOME/keys"
keytool -genkeypair -v -keystore "$HOME/keys/tlou-release.keystore" \
  -storetype PKCS12 -alias tlou-release -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=TLOU Remastered Android, OU=Independent fork"
chmod 600 "$HOME/keys/tlou-release.keystore"
```

Back up the keystore and its password somewhere safe and offline. Every future release must use
the same identity; a different key cannot update an installed app.

Gradle reads the four values from the environment first, then from Gradle properties:

| Environment variable | Gradle property |
| --- | --- |
| `TLOU_RELEASE_STORE_FILE` | `tlouReleaseStoreFile` |
| `TLOU_RELEASE_STORE_PASSWORD` | `tlouReleaseStorePassword` |
| `TLOU_RELEASE_KEY_ALIAS` | `tlouReleaseKeyAlias` |
| `TLOU_RELEASE_KEY_PASSWORD` | `tlouReleaseKeyPassword` |

The store file path must be absolute or start with `~/`. Example `~/.gradle/gradle.properties`:

```properties
tlouReleaseStoreFile=~/keys/tlou-release.keystore
tlouReleaseStorePassword=...
tlouReleaseKeyAlias=tlou-release
tlouReleaseKeyPassword=...
```

```sh
chmod 600 ~/.gradle/gradle.properties
```

All four values are required. With them, `:app:assembleRelease` produces a signed
`app-release.apk`, and `package_apk.sh` verifies it before copying it to `out/release/`.
Without them, the release build stays unsigned (`app-release-unsigned.apk`), release unit tests
and lint still work, and the package step stops with an error naming the variables. Debug builds
are unaffected and keep using the local debug keystore. AGP aligns and signs the APK, so there is
no separate `zipalign`/`apksigner` step.

The CI release job supplies the same `TLOU_RELEASE_*` variables from repository secrets and
never commits the keystore; see [CI and releases](#ci-and-releases).

## Tests

`tools/test.sh` runs the suites that do not need game files: the AOT unit tests
(`android/aot/test_*.py`), the Android pipeline tests (`android/tests/`), the host unit
tests (`gow3_pc/tests/`), the runtime contract harness
(`android/bionic/test_runtime_contracts.sh`) and the launcher fps tests
(`android/bionic/test_fps.sh`). `tools/test.sh --gradle` also runs the launcher's Gradle
unit tests and lint. When the conda env from `env.sh` exists, the suites run on its python
and toolchain; `env.sh` installs `unicorn==2.1.4` into it. The Nix shell also provides a
python with unicorn, so a bare `nix develop` runs the host suites without the conda env.
Run the suites inside `nix develop` (`nix develop --command bash tools/test.sh`): the
native and contract suites compile C on the host, and the AOT probe-compile test skips
when no C++ compiler is on PATH.

Individual checks from the validation set:

```sh
python3 -m unittest discover -s android/tests -v
bash android/bionic/test_runtime_contracts.sh
bash android/bionic/test_fps.sh
python3 gow3_pc/tests/test_android_save_choice.py
gradle -p android-launcher :app:testReleaseUnitTest :app:lintVitalRelease
python3 android/bionic/check_tools_apk.py out/release/TheLastOfUsRemastered-Android-v0.2.1-arm64.apk
```

Outside the Nix shell, install `unicorn==2.1.4` for the tests that emulate guest code.

The validated executable profile is SHA-256 checked and every patch requires matching
original instruction bytes. Unknown executables do not acquire known patches merely through
a matching title ID. Game files are neither test fixtures nor release artifacts.

## CI and releases

GitHub Actions runs on pull requests, `v*` tags and manual dispatches; ordinary branch
pushes are not gated. A pull request that only changes documentation does not start the
workflow.

| Job | Runs on | What it does |
| --- | --- | --- |
| Host tests | every trigger | `tools/test.sh --gradle` in the Nix shell |
| Native build | every trigger | `tools/build/env.sh`, then `build.sh --to verify` |
| Draft release | `v*` tags | signed APK and checksum as assets of a draft release |

A manual run can also build and sign the APK without tagging: Actions → CI → Run
workflow → *Build and sign the release APK*. Tagging is the only way to create the draft
release. The tag must match `versionName` in `android-launcher/app/build.gradle`; the
native job stops if they differ, so an APK cannot be published under the wrong version.
The draft release is never published automatically.

Release signing in CI uses the repository secrets `TLOU_RELEASE_STORE_BASE64` (the
keystore, base64-encoded), `TLOU_RELEASE_STORE_PASSWORD`, `TLOU_RELEASE_KEY_ALIAS` and
`TLOU_RELEASE_KEY_PASSWORD`. Keep the keystore outside the repository and back it up; a
different key cannot update an installed app. Enable Actions in the repository settings,
then add the secrets (the password prompts do not echo the value):

```sh
base64 -w0 "$HOME/keys/tlou-release.keystore" | gh secret set TLOU_RELEASE_STORE_BASE64
gh secret set TLOU_RELEASE_STORE_PASSWORD
gh secret set TLOU_RELEASE_KEY_ALIAS
gh secret set TLOU_RELEASE_KEY_PASSWORD
```

The native job caches the conda environment, Android target dependencies, Gradle and the
AOT compiler archive, so the first run is much slower than later ones. Tests that need a
Vulkan device, extra host libraries (boost, fmt, xxhash) or ARM64 hardware are not part
of the pull-request suite; they remain local checks. See [CONTRIBUTING](../CONTRIBUTING.md)
for the checks expected before a change is merged.
