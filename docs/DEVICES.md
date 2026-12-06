# Devices and drivers

## Requirements

- **Android 11 or later** (API 30).
- A **64-bit ARM** device. x86-64 devices are not supported.
- A **Vulkan-capable GPU** with a working Android ARM64 driver.
- **8 GB of RAM or more**; 12 GB or more is recommended.
- Enough storage for the extracted game, a temporary PKG extraction, and the compiled ARM64
  library (under 100 MB on the tested device).

The game must be **The Last of Us Remastered, update 1.11**. Version 1.00 is not supported for
play or compilation. See [USING](USING.md) for installation and [CONFIGURATION](CONFIGURATION.md)
for the renderer switches.

## Tested hardware

| Device | SoC | GPU | RAM | Android | Result |
| --- | --- | --- | --- | --- | --- |
| AYN Odin 2 Portal | Snapdragon 8 Gen 2 | Adreno 740 | 16 GB | 13 | Gameplay tested; 30-minute benchmark runs passed with no GPU faults |

The build is developed and tested on that device. Other devices are not claimed to work, even
when they use a similar SoC. If you test one, report the device, GPU, driver version and what
you saw; measured results are more useful than "it runs".

The 8 GB memory profile has been exercised with a memory-pressure simulation on the 16 GB
device, not on real 8 GB hardware. Treat 8 GB as supported by the policy but not yet verified
on a physical 8 GB device.

## Drivers

The current build stages two pinned Turnip drivers in the APK:

| GPU family | Default driver |
| --- | --- |
| Adreno 8xx | Turnip Gen8 V39 patched |
| Adreno 6xx / 7xx | Turnip 27.0.0 R2 |

The launcher selects the matching default on first run and keeps an explicit user choice on
later runs. The system driver and imported drivers appear in the same selector. A driver can
be imported as a ZIP with metadata or as a raw ARM64 `.so` from **Settings → Vulkan driver**.

Driver notes:

- **Adreno 740 with the Qualcomm system driver:** known rendering problems (rotation, flicker)
  and crashes. Use the bundled Turnip driver.
- **Adreno 6xx with Turnip:** the launcher uses a compatibility path with smaller arena pages,
  no residency chunks and compact readback handling, and keeps the Turnip UBWC compositor hint
  off. This avoids scanlines and crashes seen on that generation.
- **Adreno 750/840 with Turnip V39:** the launcher disables background pipeline warm-up (and,
  on 840, the sampler-push path) because that driver combination faulted when warm-up and
  submission overlapped. Expect first-use shader compilation pauses instead.
- **Oryon (Snapdragon 8 Elite and later):** the AOT engine may place its critical threads on
  the shared prime cores. Older cores keep the existing placement policy.
- **UBWC compositor hint:** enabled automatically only on Adreno 740. It can be forced or
  disabled in the driver settings for testing.

The bundled drivers are optional; the system driver remains selectable. See
[USING](USING.md#settings) for the driver screen.

## Unsupported hardware

- Android 10 or earlier.
- 32-bit ARM or x86-64 Android devices.
- Devices without a Vulkan driver.
- Game versions other than 1.11, including a 1.00 dump with no 1.11 update.

## Reporting a device result

Include:

- device model and Android version;
- SoC and GPU, or the renderer string from the app's driver screen;
- driver name and version;
- game version and the resolution/effect settings;
- whether the game reached gameplay, and any crash or graphics problem;
- the log ZIP from **About → Export log ZIP**.

Open the report at <https://github.com/chucklesb/tlou-remastered-android/issues>.
