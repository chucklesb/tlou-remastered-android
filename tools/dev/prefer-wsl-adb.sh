# Sourced (bash) by the build shell and the host-side device scripts. On WSL with
# Google's Platform-Tools on Windows, puts this folder first on PATH, so `adb` is
# the wrapper beside this file and not a Linux adb (the Nix SDK ships one), whose
# server would compete with Windows' for the device. Everywhere else, including
# WSL without a Windows adb.exe (a Linux adb with USB passthrough), PATH is left
# alone.
if grep -qi microsoft /proc/sys/kernel/osrelease 2>/dev/null; then
    _wsl_adb_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
    # `version` fails when no Windows adb.exe can be found, and starts no server.
    if "$_wsl_adb_dir/adb" version >/dev/null 2>&1; then
        case $PATH in
            "$_wsl_adb_dir" | "$_wsl_adb_dir":*) ;;
            *) export PATH="$_wsl_adb_dir:$PATH" ;;
        esac
    fi
    unset _wsl_adb_dir
fi
