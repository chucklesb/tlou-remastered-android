# Building

Building needs a Linux x86-64 host, Android SDK/NDK, JDK 17 and Gradle. The Nix flake at the
repo root provides all of them, plus the conda environment with the native build libraries.
Game files are not needed to build; the APK ships the on-device preparation tools, and the
user's own game files are prepared on the device.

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

These are build steps, not instructions for players. Do not substitute another game's native
binaries.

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

A future CI release job supplies the same `TLOU_RELEASE_*` environment variables from secrets and
never commits the keystore.

## Tests

`tools/test.sh` runs the suites that do not need game files: the AOT unit tests
(`android/aot/test_*.py`), the Android pipeline tests (`android/tests/`), the runtime
contract harness (`android/bionic/test_runtime_contracts.sh`) and the launcher fps tests
(`android/bionic/test_fps.sh`). `tools/test.sh --gradle` also runs the launcher's Gradle
unit tests and lint. When the conda env from `env.sh` exists, the suites run on its python
and toolchain; install `unicorn==2.1.4` into it once
(`tools/build/.deps/env/bin/python3 -m pip install unicorn==2.1.4`). Run the suites inside
`nix develop` (`nix develop --command bash tools/test.sh`): the native and contract suites
compile C on the host, and the AOT probe-compile test skips when no C++ compiler is on
PATH, which the build shell guarantees.

Individual checks from the validation set:

```sh
python3 -m pip install unicorn==2.1.4
python3 -m unittest discover -s android/tests -v
bash android/bionic/test_runtime_contracts.sh
bash android/bionic/test_fps.sh
python3 gow3_pc/tests/test_android_save_choice.py
gradle -p android-launcher :app:testReleaseUnitTest :app:lintVitalRelease
python3 android/bionic/check_tools_apk.py out/release/TheLastOfUsRemastered-Android-v0.2.1-arm64.apk
```

The validated executable profile is SHA-256 checked and every patch requires matching
original instruction bytes. Unknown executables do not acquire known patches merely through
a matching title ID. Game files are neither test fixtures nor release artifacts.

## CI and releases

CI and release workflows are not set up yet; they arrive with the CI step of the cleanup.
Nothing here is published automatically.
