# Local changes to gpu/third_party/fsr-vulkan

The submodule points at upstream FireBurn/FSR-Vulkan (`c64f093`). The Android build
(`android/bionic/build_gpu.sh`) applies the patches here to its working tree when they are not
applied yet:

- `0002-...`: `#include <mutex>` in the FFX Vulkan backend; libc++ (the NDK's C++ library) does
  not include it transitively.
- `0003-...`: the rest of the standard includes the FFX 1.1.4 SDK relies on being pulled in
  transitively by libstdc++ but not by libc++: `<cstdlib>` for `_countof`, `<wchar.h>`
  for `swprintf_s`, `<cmath>` for `log2` and `<new>` for placement new.
