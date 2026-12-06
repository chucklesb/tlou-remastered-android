#!/usr/bin/env bash
# Runs the repo's test suites from the repo root (see docs/BUILDING.md).
#   nix develop --command bash tools/test.sh            the documented way
#   tools/test.sh --gradle   also the launcher's Gradle unit tests and lint (gradle on PATH)
# Run inside `nix develop`: the native and contract suites compile C on the host, and the
# AOT probe-compile test skips when no C++ compiler is on PATH.
set -u
cd "$(dirname "$0")/.." || exit 1

# Prefer the conda env (tools/build/.deps/env, made by tools/build/env.sh): it carries the
# pinned host toolchain. A bare `nix develop` shell also works: its python includes unicorn
# and the system compiler is used.
if [[ -x tools/build/.deps/env/bin/python3 ]]; then
    . tools/build/activate.sh
    tlou_activate tools/build/.deps/env
fi
py=python3

fail=0
run() {
    echo "== $1"
    shift
    if ! "$@"; then
        echo "!! FAILED: $*" >&2
        fail=1
    fi
}

run "AOT unit tests" "$py" -m unittest discover -s android/aot
run "Android pipeline tests" "$py" -m unittest discover -s android/tests
run "Host unit tests" "$py" -m unittest discover -s gow3_pc/tests
run "Runtime contract tests" bash android/bionic/test_runtime_contracts.sh
run "Launcher fps tests" bash android/bionic/test_fps.sh

if [[ ${1:-} == --gradle ]]; then
    if command -v gradle >/dev/null 2>&1; then
        run "Launcher Gradle unit tests and lint" \
            gradle -p android-launcher :app:testReleaseUnitTest :app:lintVitalRelease
    else
        echo "gradle not on PATH; skipping the launcher Gradle tests" >&2
    fi
fi

if [[ $fail == 1 ]]; then
    echo "Some suites FAILED" >&2
    exit 1
fi
echo "All suites passed"
