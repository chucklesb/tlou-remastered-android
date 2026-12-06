# Using the app

This is the player's guide to the launcher and the in-game menu. It covers the current build
(0.2.1) and the settings that are exposed in the app. Advanced renderer switches are in
[CONFIGURATION](CONFIGURATION.md); rooted-device tools are in [DEVELOPMENT](DEVELOPMENT.md).

## What you need

- Android 11 or later on a 64-bit ARM device with a Vulkan-capable GPU.
- **The Last of Us Remastered**, updated to **1.11**. Version 1.00 cannot be played or
  compiled, but a valid 1.11 update already installed next to a 1.00 base can be migrated.
- Your own game files. No game data is included in the APK.
- Enough storage for the extracted game, a temporary PKG extraction, and the compiled ARM64
  library (under 100 MB on the tested device).
- 8 GB of RAM or more; 12 GB or more is recommended. See [DEVICES](DEVICES.md).

## Install and first run

1. Install the APK. To update a previous build, install it over the old one; this keeps the
   app's settings, game selection and saves.
2. Open the app and grant **all files access** when asked. The launcher needs it to read and
   write the game folder outside the app's private storage. If the prompt is dismissed, the
   **Grant file access** link at the bottom of the launcher opens the system
   setting again.
3. The first-run dialog offers **Install PKG**, **Select game folder** or **Not now**.
   You can do any of these later from the Home tab.

## Add the game

### From an extracted folder

Select **Choose game folder** and pick the folder that contains `eboot.bin` and `sce_sys`, or
a folder that the app has already prepared. The launcher verifies the files and prepares the
game automatically.

If the folder picker cannot reach the folder (for example, a path on a USB drive), use
**Enter folder path** and type the path.

### From a PKG

Choose **Install from PKG**, select the package, then choose where to create the `CUSA00552`
folder. The package is extracted directly into that destination and prepared. Keep enough free
space for both the package and the extracted files.

### Game updates

The game must be at **1.11**. Use **Install update PKG** or **Use extracted update folder** in the Home
tab. Updates replace the corresponding files in the selected game folder; the replaced
originals are not kept. **Back up the game folder before installing an update.**

A 1.00 base with a valid separate 1.11 update can be migrated into the game folder
automatically. The launcher keeps an existing ARM64 compilation usable when the migration
would not change the executable it was built from; otherwise the update stays separate so you
can keep playing. After a real update to the game files, recompile the CPU (the launcher will
tell you when the compiled library no longer matches).

## Compile the CPU

Version 0.2.1 requires a native ARM64 compilation of the game's x86-64 code. There is no
x86-64 fallback.

1. Open **Settings → CPU and performance**.
2. Check the status line. **Not yet compiled** means a compile is needed; **already compiled**
   means the current game version has a valid library.
3. Select **Compile ARM64 CPU**. The launcher keeps the screen on and shows progress.
   On the tested device this takes several minutes and produces a library of about 88 MB.
4. When it finishes, the status shows the number of valid and unsupported units. Start the
   game normally.

One compile covers every verified 1.11 resolution and effect patch. Changing the resolution or
an effect later does not require recompiling. Enabling a cheat can require one more compile if
that cheat was not part of the compiled catalog; the app asks before launching in that case.
A game update or a compiler update always requires a new compile.

If the game is updated and the launcher cannot verify the compiled library against the new
executable, it refuses to launch and offers to compile again. This is intentional: it prevents
running stale code.

## Launcher tabs

The header above the tabs shows the app name and version. The tabs are Home, Patches, Settings
and About.

### Home

- **PLAY**: checks the game, prepares it if necessary, verifies the ARM64 library and starts
  the game.
- **Choose game folder**, **Install from PKG**, **Enter folder path**: add or
  change the game.
- **Launch directly into game**: when enabled, opening the app goes straight to the game if a
  game is selected and its ARM64 library is ready. The launcher disables this after an AOT
  launch failure to avoid a crash loop.
- **Game update**: install a 1.11 update from a PKG or an extracted folder.
- **Exit application**.

### Patches

The toggles are phrased as **Disable ...**: switch one on to turn that effect off. A fresh
install starts at 720p with SSAO, motion blur, depth of field, bloom, sunlight shadows and
subsurface scattering disabled, and the 1.11-specific patches off.

| Setting | Values | Default | Notes |
| --- | --- | --- | --- |
| Internal resolution | Original (1080p), 1280 × 720, 960 × 540, 640 × 360 | 1280 × 720 on a fresh install | The game renders at this resolution and the final image is scaled to the display. |
| Disable SSAO | on/off | on | Screen-space ambient occlusion. |
| Disable motion blur | on/off | on | |
| Disable depth of field | on/off | on | |
| Disable bloom | on/off | on | |
| Disable sun shadows | on/off | on | |
| Disable subsurface scattering | on/off | on | |
| Disable omni light shadows (1.11) | on/off | off | |
| Disable spot light shadows (1.11) | on/off | off | |
| Reduce distant geometry LOD (1.11) | on/off | off | |
| Disable SSR (1.11) | on/off | off | Screen-space reflections. |

**CHEATS (1.11)** has infinite ammunition and infinite flashlight. Cheats are for the
campaign and can require one CPU recompile; restart the game after changing them.

**Reset patches and resolution** resets the resolution to Original (1080p) and turns every
effect patch off (so all effects are enabled). It does not touch the cheats.

Resolution and effect changes are saved immediately but take effect the next time the game
starts. Return to the launcher and select **PLAY**; no recompile is needed.

### Settings

#### Video and display

| Setting | Values | Default | Notes |
| --- | --- | --- | --- |
| Display | Fit screen (original aspect ratio), Fill screen (no bars) | Fit | Can also be changed in the in-game menu. |
| Screen orientation | Landscape, reverse landscape, automatic (sensor) | Landscape | Applies immediately. |
| FPS limit | 30, 60, 120 | 60 | 120 disables VSync and the virtual vblank; cinematics keep their original cadence. |
| VSync | on/off | on | Ignored when the limit is 120. |

#### Vulkan driver

The launcher shows the current resolution/FPS summary and the selected driver. The current
build stages pinned Turnip drivers and selects a default for the detected GPU:

- Adreno 8xx: Turnip Gen8 V39 patched.
- Adreno 6xx/7xx: Turnip 27.0.0 R2.
- Other GPUs: the system driver, unless you select or import another one.

- **Select Vulkan driver**: choose the system driver, a bundled driver or an imported one.
- **Import driver ZIP or SO**: import an Android ARM64 Vulkan driver. A ZIP must contain the
  driver metadata and its library; a raw `.so` is also accepted. The file is limited to 256 MB
  and its minimum Android version is checked.
- **Turnip UBWC fix (screen/DeX)**: compositor hint for Turnip. **Automatic** enables it
  only on Adreno 740; **Force for Turnip (test)** is for testing; **Disabled** turns it off.
- **Adreno Turbo (no root)**: asks the Adreno kernel driver for its performance power state
  while the game runs. It is restored when the game exits and does not override thermal
  limits. It has no effect on non-Adreno GPUs.

If the selected driver file disappears, launching fails with a clear message; choose another
driver in this screen.

#### CPU and performance

- **ADPF — dynamic performance adjustment**: registers the GPU command thread with Android's
  performance hint API so the scheduler can scale it with the frame workload.
- The status line reports whether the ARM64 library is compiled, not compiled, or needs an
  entry repair.
- **Compile ARM64 CPU** starts the compile described above.

#### Language and interface

**App language** selects the launcher and menu language: automatic (system language)
or one of Brazilian Portuguese, English, Spanish, French, German, Italian, Turkish, Polish,
Russian and Hindi. The game's own language is selected inside The Last of Us and is not
changed by this setting.

#### Controls and HUD

| Setting | Values | Default | Notes |
| --- | --- | --- | --- |
| Show FPS | on/off | on | Hides or shows the whole HUD. |
| HUD style | Complete (FPS / GPU / CPU), FPS + frame time, FPS only | Complete | |
| HUD position | Nine fixed positions plus **Custom (drag)** | Top left | In the custom position, drag the HUD to move it; the position is saved. |
| On-screen controls | Automatic (hide with a connected controller), Always show, Off | Automatic | Automatic hides the overlay when a physical gamepad is connected. |
| Control color | Olive, amber, white, red, blue | Olive | |
| Controller style | TLOU action, classic PlayStation | TLOU action | |
| Control size | 75–160% | 100% (action), 120% (classic) | Scales buttons, sticks and their touch targets; custom positions are preserved. |

Button positions are edited during play: open the in-game menu, go to **Controls and HUD**,
then **Edit button positions**. Drag the buttons, then select **Finish (CONCLUIR)**. **Reset
button positions** returns the layout to its defaults. The in-game menu also has HUD size and
opacity sliders and a touch-control opacity slider.

### Saves

- **Export save ZIP** writes the app's save data to a ZIP you choose.
- **Import save ZIP** replaces the current save data with the ZIP's contents and keeps the
  previous data as a backup.

Close the game before importing or exporting. Uninstalling the app or clearing its data
deletes the saves, so export them first.

### About

The About tab has three tappable cards; there is no separate Open button.

- **Development**: this fork's repository and the GitHub issue tracker.
- **Credits**: the original Android port (`erickmendes22/tlou-remastered-android`) and the PC
  port (`ravencaio/tlou-remastered-pc`).
- **Logs**: view the launcher and game logs on the device, or export a ZIP with the logs and
  device information.

The header above the tabs shows the app version.

## In-game menu and controls

During play, open the menu by swiping right from the left edge of the screen or by pressing
Back. The menu's sections are:

- **Video and display**: display mode, orientation, resolution, FPS limit and VSync.
- **Patches**: the effect toggles and the reset action. Changes apply after restarting the
  game.
- **Language and interface**: app language.
- **Controls and HUD**: HUD, touch-control settings and button-position editing.
- **About**: version, links and logs.
- **Return to launcher**: stops the game and returns to the launcher.
- **Exit application**: closes the app.

Display mode, HUD and control changes apply immediately. Resolution and effect changes apply
on the next launch. The **Normal screen (original aspect ratio)** and **Fullscreen (fill
display)** rows are one-tap display-mode switches.

### Touch controls

The overlay has the face buttons, D-pad, both sticks, L1/L2/L3, R1/R2/R3, OPTIONS, TOUCH and a
separate **SHAKE (AGITAR)** button. The sticks are analog; the triggers are pressure-sensitive on the
touch overlay.

### Gamepad

A physical gamepad is mapped to the PS4 pad by position: the bottom face button is Cross, the
right is Circle, the left is Square and the top is Triangle. Start is OPTIONS and Select is
the touchpad. Pressing both stick clicks (L3+R3) performs the shake action, which is the
flashlight gesture; the stick clicks are suppressed for that press so the flashlight does not
toggle accidentally.

Keyboard and mouse input are not supported in this build.

## HUD

The HUD is a single-line overlay. The **Complete** style shows FPS, GPU and CPU; **FPS + frame
time** shows the frame rate and frame time; **FPS only** shows just the frame rate. You can
place it in one of nine fixed positions or drag it anywhere; the in-game menu also has size
and background-opacity sliders.

## Saves in the game

When the game asks to load, save or delete a save, the launcher replaces the game's own list
with a save selector showing the chapter, description, slot, date and the game's thumbnail
when it provides one. Long-press a card for details. Use the D-pad or the touch list to move,
Cross/A or **Load/Save/Delete** to confirm, and Circle/B or **Cancel** to go back.

## Drivers

The current build includes pinned Turnip drivers. Device drivers are treated as part of the
device: if a driver has a problem, try the system driver or another bundled driver, and report
the result with the driver name. The Qualcomm system driver on Adreno 740 has known rendering
and stability problems; use the bundled Turnip driver there.

See [DEVICES](DEVICES.md) for the tested hardware and driver notes.

## Logs and bug reports

The launcher keeps these logs (paths are relative to the app's private storage):

- `files/tlou/runtime.log` — the current game run; the previous run is kept as
  `files/tlou/runtime-previous.log`;
- `files/launch.log` — the launcher's own log; the previous run is `files/launch-previous.log`;
- `files/installation.log` — installation and preparation messages.

**About → Export logs** collects these logs and useful system information.

For a bug report, include the device model, Android version, GPU and driver, game version, the
settings you changed, the scene and steps, and whether the problem happened in the current or
the previous run. Attach the log ZIP from **About → Export logs**. Open issues at
<https://github.com/chucklesb/tlou-remastered-android/issues>.

## Troubleshooting

**"ARM64 CPU unavailable" / not compiled** — compile the CPU in
**Settings → CPU and performance**. The game cannot start without the ARM64 library.

**"Version 1.00 is not supported"** — install the 1.11 update. A 1.00 folder cannot be played
or compiled in this version.

**Permission errors when choosing or preparing a folder** — grant all files access in Android
settings. The launcher shows the link when access is missing.

**"ARM64 library is out of date"** — the game files or compiler changed after the last
compile. Compile the CPU again.

**The game crashes or closes during play (CPU/AOT crash)** — recompile the ARM64 CPU in
**Settings → CPU and performance**. The compiler reads the miss log from the failed run and
adds any call or jump targets it had not seen, which can repair a crash caused by an
untranslated entry. If the same crash returns after recompiling, export the logs and report it.

**The game exits when backgrounded** — known issue in this build: the game's watchdog fires
after a pause and exits. Keep the game in the foreground.

**Stutter when entering a new area** — shader compilation can pause the game on first use.
Revisiting the area is usually smooth.

**Black screen, crash or driver error** — export the logs and try the other bundled driver or
the system driver. On Adreno 740, the Qualcomm system driver is not recommended.

**The app reports a missing driver** — select another driver in **Settings → Vulkan driver**.

## Known limitations

- A complete playthrough and universal compatibility are not claimed.
- Shader compilation can cause pauses.
- Backgrounding the game exits it.
- Keyboard and mouse input are not supported.
- Scene-specific graphics, collision or stability issues may remain.
- The app language and the game language are independent; the game language is chosen inside
  The Last of Us.
