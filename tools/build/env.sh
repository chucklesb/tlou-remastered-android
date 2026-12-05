#!/usr/bin/env bash
# One-time setup, run inside `nix develop`: the CI's conda environment
# (tools/build/deps/environment.yml), the extra libraries tools/build/deps/setup-deps.sh
# builds into it, and a Rust toolchain for build_pkg.sh.
# Safe to re-run: finished steps are skipped.
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
src=${TLOU_SRC:-"$(cd "$here/../.." && pwd)"}
prefix=$here/.deps/env

[[ -n ${TLOU_NDK:-} ]] || { echo "Run inside 'nix develop' first." >&2; exit 1; }
[[ -f $here/deps/environment.yml ]] || { echo "Source tree not found: $here/deps" >&2; exit 1; }

if [[ ! -d $prefix/conda-meta ]]; then
  echo "== Creating conda env from $here/deps/environment.yml"
  micromamba create -y -p "$prefix" -c conda-forge --override-channels -f "$here/deps/environment.yml"
fi

if [[ ! -f $prefix/.tlou-setup-deps-done ]]; then
  echo "== tools/build/deps/setup-deps.sh (robin-map, Zydis/Zycore, Vulkan-Headers v1.4.363)"
  . "$here/activate.sh"
  tlou_activate "$prefix"
  bash "$here/deps/setup-deps.sh" "$prefix"
  touch "$prefix/.tlou-setup-deps-done"
fi

if ! rustup toolchain list 2>/dev/null | grep -q '^stable'; then
  echo "== Rust stable toolchain"
  rustup toolchain install stable --profile minimal
  rustup default stable
fi

echo "Environment ready: conda prefix $prefix"
