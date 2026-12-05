#!/usr/bin/env bash
# Install a rebuilt libgow3gpu.so into the installed app (rooted device), after checking that its
# interface matches the original. Run from WSL:
#   bash tools/bench/swap_lib.sh [path/to/libgow3gpu.so]
# Machine settings (package, serial, reference lib) come from tools/local.env. On WSL, adb is
# the tools/dev/adb wrapper. Never mix adb versions (see docs/DEVELOPMENT.md).
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
. "$root/tools/dev/prefer-wsl-adb.sh"
envf=$root/tools/local.env
[[ -f $envf ]] && . "$envf"
lib=${1:-$root/out/android-bionic/lib/libgow3gpu.so}
orig=${TLOU_REF_LIB:-}
pkg=${TLOU_PACKAGE:-com.daedalus.tlou.remastered.aotnative2}
export ANDROID_SERIAL=${TLOU_SERIAL:-${ANDROID_SERIAL:-}}
# adb.exe writes \r\n; strip the \r from everything the script parses.
adb() { command adb "$@" | tr -d '\r'; }

[[ -f $lib ]] || { echo "no library at $lib" >&2; exit 1; }
[[ -f $orig ]] || { echo "set TLOU_REF_LIB in tools/local.env to the original libgow3gpu.so pulled from the device (missing: ${orig:-unset})" >&2; exit 1; }

echo "== interface check against the original"
(cd "$root" && nix develop --command bash -s "$orig" "$lib") <<'EOF' | grep -v '^TLOU build shell'
set -euo pipefail
B=$TLOU_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
old=$1; new=$2
diff <($B/llvm-readelf -d "$old" | grep -E 'NEEDED|SONAME') <($B/llvm-readelf -d "$new" | grep -E 'NEEDED|SONAME') \
    || { echo "FAIL: NEEDED/SONAME differ"; exit 1; }
$B/llvm-nm -D --defined-only "$old" | awk '{print $3}' | sort -u > /tmp/swap.old
$B/llvm-nm -D --defined-only "$new" | awk '{print $3}' | sort -u > /tmp/swap.new
removed=$(comm -23 /tmp/swap.old /tmp/swap.new | wc -l)
imports=$(comm -13 <($B/llvm-nm -D --undefined-only "$old" | awk '{print $2}' | sort -u) \
                   <($B/llvm-nm -D --undefined-only "$new" | awk '{print $2}' | sort -u) | wc -l)
echo "removed exports: $removed, added exports: $(comm -13 /tmp/swap.old /tmp/swap.new | wc -l), new imports: $imports"
[[ $removed -eq 0 && $imports -eq 0 ]] || { echo "FAIL: interface changed"; exit 1; }
EOF

echo "== install"
if [[ -n $(adb shell pidof tlou-probe || true) ]]; then echo "game is running; quit it first" >&2; exit 1; fi
dir=$(adb shell "su -c 'dirname \$(pm path $pkg | head -1 | cut -d: -f2)'")
target="$dir/lib/arm64/libgow3gpu.so"
adb push "$lib" /data/local/tmp/libgow3gpu.so | tail -1
adb shell "su -c 'cp /data/local/tmp/libgow3gpu.so \"$target\" && chown system:system \"$target\" && chmod 755 \"$target\" && chcon u:object_r:apk_data_file:s0 \"$target\" && rm /data/local/tmp/libgow3gpu.so'"
want=$(sha256sum "$lib" | cut -d' ' -f1)
got=$(adb shell "su -c 'sha256sum \"$target\"'" | cut -d' ' -f1)
[[ $want == "$got" ]] && echo "installed $want" || { echo "FAIL: sha256 mismatch ($got)" >&2; exit 1; }
