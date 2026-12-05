#!/usr/bin/env bash
# Runs the repo's test suites from the repo root (see docs/BUILDING.md).
#   tools/test.sh          python + contract + launcher fps suites
#   tools/test.sh --gradle also the launcher's Gradle unit tests and lint (gradle on PATH)
# The native and contract suites compile C on the host and need a C compiler in PATH:
# run inside `nix develop` (after tools/build/env.sh) or with a system toolchain.
set -u
cd "$(dirname "$0")/.." || exit 1

fail=0
run() {
    echo "== $1"
    shift
    if ! "$@"; then
        echo "!! FAILED: $*" >&2
        fail=1
    fi
}

run "AOT unit tests" python3 -m unittest discover -s android/aot
run "Android pipeline tests" python3 -m unittest discover -s android/tests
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
