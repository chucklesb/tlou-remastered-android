# Credits

This project builds on the work of many people. The game itself, The Last of Us Remastered,
and all of its assets belong to Sony Interactive Entertainment and Naughty Dog; none of them
are included here.

## Lineage

- **Android port:** Erick Mendes / [Daedalus Emulator](https://github.com/erickmendes22/tlou-remastered-android),
  which this fork started from.
- **PC port:** [ravencaio/tlou-remastered-pc](https://github.com/ravencaio/tlou-remastered-pc),
  which the Android port built on.
- **Runtime:** BilalReloaded's PS4 port runtime ([GitHub](https://github.com/bc160201983)),
  which started from FelipePrado0's [SpartanPort](https://github.com/FelipePrado0/SpartanPort)
  (`gow3_pc`, whose internal names, such as the `GOW3_*` settings, it keeps).
- **Renderer:** the [shadPS4](https://github.com/shadps4-emu/shadPS4) video core.

## Contributed code

- The camera motion for temporal anti-aliasing (`CameraMotion::OnVelocityConstants` and the
  motion vector mode) comes from SuperMedo's PS4 port ([GitHub](https://github.com/Supermedo),
  GPL v2).
- Windows red-zone protection and the reader-preferring memory table lock come from HayatoG's
  [tlou_pc](https://github.com/HayatoG/tlou_pc) (GPL-2.0-or-later); the protection follows
  shadPS4's design.
- The 1 ms timer, the power throttling opt-out, the faster guest condition variables, the idle
  job worker patch's method and the package's Python copy come from BilalReloaded's
  [Uncharted: The Nathan Drake Collection port](https://github.com/bc160201983/Uncharted-The-Nathan-Drake-Collection-PC-port).
- **NVIDIA DLSS:** the DLSS bridge is adapted from
  [IFreemz/shadPS4-Bloodborne-DLSS-FSR](https://github.com/IFreemz/shadPS4-Bloodborne-DLSS-FSR)
  (MIT). NVIDIA, RTX and DLSS are trademarks of NVIDIA Corporation.
- **AMD FSR 4:** the v07 INT8 model as built by [Q2RTX](https://github.com/FireBurn/Q2RTX) from
  AMD's MIT-licensed FidelityFX SDK source.

## Third-party components

Each keeps its own license, shipped with its source:

- **CPU translation:** [FEX-Emu](https://github.com/FEX-Emu/FEX).
- **Vulkan drivers:** [Mesa / Turnip](https://gitlab.freedesktop.org/mesa/mesa) and
  [libadrenotools](https://github.com/bylaws/libadrenotools).
- **Renderer libraries:** AMD FSR ([FSR-Vulkan](https://github.com/FireBurn/FSR-Vulkan)), imgui,
  magic_enum, miniz, xbyak, sirit, half.
- **Runtime and installer:** SDL3, FFmpeg, CPython, LibAtrac9 and the PKG extraction tools.

## License

The project's own code is licensed under the GNU General Public License, version 2 or (at your
option) any later version; see [LICENSE](../LICENSE). This is an unofficial project, not
affiliated with Sony Interactive Entertainment or Naughty Dog.
