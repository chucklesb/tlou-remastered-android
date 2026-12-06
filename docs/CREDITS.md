# Credits

This project builds on the work of many people. The game itself, The Last of Us Remastered,
and all of its assets belong to Sony Interactive Entertainment and Naughty Dog; none of them
are included here.

## Lineage

- **Android port:** [erickmendes22/tlou-remastered-android](https://github.com/erickmendes22/tlou-remastered-android), which this fork started from.
- **PC port:** [ravencaio/tlou-remastered-pc](https://github.com/ravencaio/tlou-remastered-pc),
  which the Android port built on.
- **Runtime:** BilalReloaded's PS4 port runtime ([GitHub](https://github.com/bc160201983)),
  which started from FelipePrado0's [SpartanPort](https://github.com/FelipePrado0/SpartanPort)
  (`gow3_pc`, whose internal names, such as the `GOW3_*` settings, it keeps).
- **Renderer:** the [shadPS4](https://github.com/shadps4-emu/shadPS4) video core.

## Contributed code

- The faster guest condition variables and the idle job worker patch's method come from
  BilalReloaded's
  [Uncharted: The Nathan Drake Collection port](https://github.com/bc160201983/Uncharted-The-Nathan-Drake-Collection-PC-port).

## Third-party components

Each keeps its own license, shipped with its source:

- **AOT translation:** [bb-recomp](https://github.com/ducvd89/Bloodborne-android-rebuild-tool),
  pinned and patched for this port.
- **AOT CPU engine:** [FEX-Emu](https://github.com/FEX-Emu/FEX), built as `libgow3cpu.so`.
- **Vulkan drivers:** [Mesa / Turnip](https://gitlab.freedesktop.org/mesa/mesa) and
  [libadrenotools](https://github.com/bylaws/libadrenotools).
- **Bundled Turnip drivers:** the pinned
  [Adreno-Tools-Drivers](https://github.com/StevenMXZ/Adreno-Tools-Drivers) builds; their
  URLs and SHA-256 digests are in `android/bionic/package_apk.sh`.
- **Renderer libraries:** imgui, magic_enum, miniz, xbyak, sirit, half.
- **Runtime and installer:** SDL3, FFmpeg, CPython, LibAtrac9 and the PKG extraction tools.

## License

The project's own code is licensed under the GNU General Public License, version 2 or (at your
option) any later version; see [LICENSE](../LICENSE). This is an unofficial project, not
affiliated with Sony Interactive Entertainment or Naughty Dog.
