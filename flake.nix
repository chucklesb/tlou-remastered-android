{
  # Build shell for local test builds of TLOU Android 0.2.1, mirroring the developer's CI
  # (.github/workflows/ci.yml). Nix provides the toolchain; tools/build/env.sh creates the
  # CI's own conda environment (tools/build/deps/environment.yml) for the native build
  # libraries.
  #
  # Usage:  cd <repo root> && nix develop
  #         ./tools/build/env.sh     # once: conda env + tools/build/deps/setup-deps.sh + rust
  #         ./tools/build/build.sh   # full native build + APK (see build.sh --help)
  description = "TLOU Android 0.2.1 local build environment";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        # The Android SDK is unfree; building with it accepts Google's SDK license terms.
        config = { allowUnfree = true; android_sdk.accept_license = true; };
      };
      ndkVersion = "29.0.14206865"; # CI: ndk;29.0.14206865
      android = pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "35" ];       # CI: platforms;android-35
        buildToolsVersions = [ "35.0.0" ]; # CI: build-tools;35.0.0
        includeNDK = true;
        ndkVersions = [ ndkVersion ];
        includeEmulator = false;
        includeSystemImages = false;
        includeSources = false;
      };
      sdk = "${android.androidsdk}/libexec/android-sdk";
    in {
      # NoCC: keep Nix's own C compiler and its NIX_CFLAGS/NIX_LDFLAGS out of the environment,
      # so CMake uses the conda toolchain (host) and the NDK (Android), as in CI.
      devShells.${system}.default = pkgs.mkShellNoCC {
        packages = with pkgs; [
          android.androidsdk
          jdk17
          gradle # AGP 8.10.1 needs >= 8.11.1
          rustup
          micromamba
          # unicorn lets the host unit tests run the emitted ARM64 code without the conda env.
          (python312.withPackages (ps: [ ps.unicorn ]))
          ccache cmake ninja
          git curl xz zstd unzip zip which file
        ];
        shellHook = ''
          export ANDROID_HOME=${sdk}
          export ANDROID_SDK_ROOT=${sdk}
          export TLOU_NDK=${sdk}/ndk/${ndkVersion}
          export ANDROID_NDK_HOME=$TLOU_NDK
          export JAVA_HOME=${pkgs.jdk17.home}
          export TLOU_JOBS=''${TLOU_JOBS:-14}
          # The repo path at runtime (the flake source is a store copy; ./$PWD are the real tree).
          # Keep conda and Rust state inside tools/build/.deps/, not in ~/ or the repo root.
          export TLOU_REPO=$(git rev-parse --show-toplevel 2>/dev/null || echo "''${PWD}")
          export MAMBA_ROOT_PREFIX=$TLOU_REPO/tools/build/.deps/mamba
          export RUSTUP_HOME=$TLOU_REPO/tools/build/.deps/rustup
          export CARGO_HOME=$TLOU_REPO/tools/build/.deps/cargo
          export PATH=$CARGO_HOME/bin:$PATH
          # On WSL, keep the Android SDK's Linux adb from shadowing the Windows wrapper.
          if [ -f "$TLOU_REPO/tools/dev/prefer-wsl-adb.sh" ]; then
            . "$TLOU_REPO/tools/dev/prefer-wsl-adb.sh"
          fi
          echo "TLOU build shell: NDK $TLOU_NDK, JDK 17, jobs $TLOU_JOBS"
        '';
      };
    };
}
