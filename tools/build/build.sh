#!/usr/bin/env bash
# Runs the CI's native build steps in order (see .github/workflows/tlou-native-apk.yml),
# stopping at the first failure. Each step logs to logs/<step>.log.
#
#   ./build.sh                 all steps
#   ./build.sh --from gpu      start at a step (after a code change in the renderer:
#                              --from gpu rebuilds GPU + runtime link + APK)
#   ./build.sh --only package  one step
#
# Steps: deps fex gpu-configure gpu runtime python pkg verify package
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
src=${TLOU_SRC:-"$(cd "$here/../.." && pwd)"}
prefix=$here/.deps/env
logs=$here/logs
steps=(deps fex gpu-configure gpu runtime python pkg verify package)

[[ -n ${TLOU_NDK:-} ]] || { echo "Run inside 'nix develop' first." >&2; exit 1; }
[[ -f $prefix/.tlou-setup-deps-done ]] || { echo "Run ./env.sh first." >&2; exit 1; }

from=${steps[0]} only=""
case ${1:-} in
  --from) from=$2 ;;
  --only) only=$2 ;;
  -h|--help) sed -n 2,11p "$0"; exit 0 ;;
  "") ;;
  *) echo "Unknown option: $1" >&2; exit 2 ;;
esac

. "$here/activate.sh"
tlou_activate "$prefix"
export TLOU_BIONIC_HEADERS=$prefix
ccache --set-config=max_size=3G >/dev/null
mkdir -p "$logs"
cd "$src"

run_step() {
  case $1 in
    deps)          bash android/bionic/build_deps.sh ;;
    fex)           bash android/bionic/build_fex.sh ;;
    gpu-configure) bash android/bionic/build_gpu.sh --configure-only ;;
    gpu)           bash android/bionic/build_gpu.sh ;;
    runtime)       bash android/bionic/build_runtime.sh --link-only ;;
    python)        bash android/bionic/build_python.sh ;;
    pkg)           bash android/bionic/build_pkg.sh ;;
    verify)        python3 android/bionic/verify_bionic.py --ndk "$TLOU_NDK" --root out/android-bionic ;;
    package)       bash android/bionic/package_apk.sh ;;
  esac
}

started=""
for s in "${steps[@]}"; do
  if [[ -n $only ]]; then [[ $s == "$only" ]] || continue
  else [[ -n $started || $s == "$from" ]] || continue; started=1; fi
  echo "== $(date +%T) step $s (log: logs/$s.log)"
  if ! run_step "$s" >"$logs/$s.log" 2>&1; then
    echo "!! step $s FAILED; last lines of logs/$s.log:" >&2
    tail -25 "$logs/$s.log" >&2
    exit 1
  fi
done
echo "== $(date +%T) done"
ls -la "$src/out/release/" 2>/dev/null || true
