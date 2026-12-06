# Ahead-of-time compilation

The Android build has one CPU backend: the game's x86-64 guest code is translated to ARM64
**ahead of time** on the device with bb-recomp, then loaded as `libtlouaot.so`. The ARM64 CPU
engine that hosts the compiled code is built from FEX's guest CPU sources. There is no x86-64
fallback. The launcher prepares the game, runs the compiler, validates the result and starts
the runtime with the compiled library.

Game files, prepared images and compiled libraries are never committed to the repository or
included in an APK.

## Flow

1. **Prepare the game.** `InstallTools` extracts a PKG or uses an extracted folder, verifies the
   game's executable and writes the prepared image: `boot-linked.bin`, `content.bin`, the
   `tlou-view` app directory and the 1.11 patch metadata. `patches.bin` selects the verified
   patch variants at launch.
2. **Start the compiler.** `RuntimeAot` runs `android/aot/aot_local.py` from the APK's staged
   tools, with the prepared boot image, the game folder, the pinned bb-recomp compiler and its
   bundle, the selected patch options and the previous miss log.
3. **Verify the input.** The script checks the executable's SHA-256 against the known 1.11
   images, checks the SELF modules, verifies the boot image and refuses an unknown executable.
4. **Build the native image.** It writes `native-boot-linked.bin` with the mandatory animation
   guard and other verified 1.11 fixes, and creates the variant catalog for the selectable
   resolutions and effects.
5. **Seed entry points.** It adds the verified switch targets, the targets reported in an
   earlier miss log, the generic rel32 switch scan, worker/indirect-branch hotspots and the
   patch entries to the compiler's entry set.
6. **Compile.** bb-recomp translates the image with `--target aarch64`, the locked guest memory
   model, the fiber ABI flags and LLVM optimisation. `--shards` splits the work; `--resume`
   reuses compatible shards from an interrupted run.
7. **Validate.** The script checks that the output is AArch64, ABI 2, has the expected hashes,
   has no excessive unsupported-op traps, and that every patch variant was built. It writes
   `aot-report.json` and `aot/libtlouaot.json`.
8. **Validate again at launch.** `RuntimeAot.prepare()` re-reads the report and the library,
   checks them against the current prepared game, and only then lets `GameActivity` start the
   runtime.

A full compile of the verified 1.11 image takes several minutes on the tested device and
produces a library of about 88 MB. The launcher keeps the screen on while it runs.

## Inputs

| Input | Meaning |
| --- | --- |
| `--game` | The prepared game folder (contains `eboot.bin`, `sce_module/` and `sce_sys/`). For a game with an update, the script resolves the effective merged image. |
| `--boot` | The prepared G3PROBE5 `boot-linked.bin` from the launcher. If omitted, the script prepares it itself. |
| `--compiler` | The pinned on-device bb-recomp executable. |
| `--bundle-dir` | The compiler's bundle directory. |
| `--options` | JSON with the selected resolution, effect patches and cheats. The launcher writes it as `native-options.json`. |
| `--misses` | Miss log from an earlier run. Its call/jump targets are added to the entry set. |
| `--out` | Private writable work directory. The launcher uses `files/tlou-aot-work-off` for 1.11. |
| `--jobs` | Requested compile workers, 1–16, default 3. The script lowers it when available memory is low. |
| `--shards` | Compile shards, 1–4096, default 64. |
| `--tso-profile` | Only `off` is accepted. The shipping Android build compiles the relaxed, no-TSO memory model. |
| `--dry-run` | Verify the input and write the staged report without compiling. |

The launcher runs the script in this shape:

```sh
python3 android/aot/aot_local.py \
  --game <prepared>/tlou-view \
  --boot <prepared>/boot-linked.bin \
  --out <work> \
  --compiler <bb-recomp> \
  --tso-profile off \
  --bundle-dir <bundle> \
  --options <native-options.json> \
  --jobs 3 --shards 64 \
  --misses <misses.txt>
```

## Verified executables

The script accepts only these executable hashes:

| SHA-256 | Version |
| --- | --- |
| `e5f0aa322f60bd90637cc10d83de08c77885b1921084021c630e04ed3d6febf7` | 1.00 |
| `3cfa475f88ca68485b6b9230e62b84e195cdbe19e6f7295c110b8dcf8f20884e` | 1.11 |
| `31f3b0d120803878d10a7184d139c545de334394dd7dd6ca6058a7c995e484a7` | 1.11 regional |

The shipping app accepts **1.11 only**. A 1.00 image is rejected by `TsoProfile` before the
launcher starts a compile or a game. The script retains older 1.00 validation paths for
compatibility with earlier packages, but they are not reachable through the current app.

Every patch also checks the original instruction bytes before writing, so a title ID or a
similar file is not enough to receive a patch: the executable must match the verified image.

## Entry recovery

The game uses rel32 jump tables in read-only data after the jumping function. bb-recomp's
normal scan stops at the end of the function, so cases reached only through such a table would
never be compiled and would stop the game the first time they run. The script builds the entry
set from several sources:

- **Verified switch tables.** The known 1.11 switches are located by an instruction signature
  and their case targets are added. The current policy expects 14 verified targets across the
  two known switches.
- **Miss log.** Every call or jump target reported in `aot-misses-*.log` from a previous run is
  added.
- **Generic rel32 scan.** The script finds every rel32 switch in the linked image by encoding
  (the on-device Python has no disassembler), reads function ranges from `.eh_frame_hdr`, and
  accepts a table only when every case lands inside the function that jumps through it. On the
  verified 1.11 image this recovers 505 switches and 3533 entries.
- **Worker and indirect-branch hotspots.** The animation/job-worker and indirect-call families
  seen in device logs are turned into granular function selections, so a miss just outside a
  previously reported target is still covered.
- **Patch entries.** The animation guard entry is added when the native image carries that
  patch.

`TLOU_AOT_GENERIC_SWITCHES=0` disables only the generic scan. It is an emergency switch, not a
supported configuration; the report records the policy. The report's
`generic_switch_recovery`, `verified_switch_targets`, `extra_entry_count` and
`granular_risk_hint_count` fields record what was selected.

## Native patch variants

One library contains every verified 1.11 resolution and effect patch as a **function variant**,
not as one statically selected profile. The catalog groups are:

- `resolution_720`, `resolution_540`, `resolution_360`;
- one group for each effect: `effect_ssao`, `effect_motion_blur`, `effect_depth_of_field`,
  `effect_bloom`, `effect_sunlight_shadows`, `effect_subsurface`,
  `effect_omni_light_shadows`, `effect_spot_light_shadows`,
  `effect_distant_geometry_lod`, `effect_ssr`;
- the two cheats when their instruction guards match the executable.

The worker `job_sleep` patch, the animation guard, the frame timeout and the idle-worker
backoff are baseline native patches in the compiled image, not selectable catalog groups.

`patches.bin` selects the variants at launch. Changing the resolution or an effect therefore
does not require a new compile; the launcher writes the new `patch-options.json`, the
preparation step regenerates `patches.bin`, and the next launch selects the matching variants.
Enabling a cheat can still require one compile if that cheat's variant was not in the catalog;
the launcher reports it as a pending patch and refuses to launch without it.

The catalog profile is `tlou-111-variants-v5` (older `v6` libraries with the retired
`sun_shadow_quality` group are accepted as a superset). The report's `variant_build` must show
every group with code, every planned variant built and none skipped.

## Output

| Artifact | Contents |
| --- | --- |
| `aot/libtlouaot.so` | The ARM64 CPU library loaded as `BB_AOT`. |
| `aot/libtlouaot.json` | Compiler metadata: ABI version, compiler version, library hash, unit count, catalog hash. |
| `aot/compile.txt` | Compiler statistics, including unsupported-op coverage and variant counts. |
| `native-boot-linked.bin` | The patched boot image the runtime uses. |
| `aot/tlou-111-all-variants.txt` | Variant catalog. |
| `aot/verified-extra-entries.txt` | Extra entry points seeded for the compile. |
| `aot/granular-risk-functions.txt` | Granular function selections for the worker/indirect hotspots. |
| `aot-report.json` | The validation contract consumed by the launcher. |
| `files/tlou/aot-misses-111.log` | Guest entries the runtime could not dispatch; input for the next compile. |

## Report fields

`aot-report.json` is a contract between the compiler frontend and the launcher. Do not edit it
by hand. The most important fields are:

| Field | Meaning |
| --- | --- |
| `version` | `1.11` for the shipping path. |
| `status` | `staged`, `compiler_failed`, `validation_failed` or `aarch64_generated_native_ready`. |
| `eboot_sha256`, `input_boot_sha256`, `staged_boot_sha256`, `native_boot_sha256` | Identity of the executable and images the library was built from. |
| `native_patch_profile`, `variant_catalog`, `native_patches`, `native_patch_options` | The patch/variant contract. The catalog carries `profile`, `sha256`, `groups` and `catalog`. |
| `native_codegen_profile`, `native_codegen_flags` | The compiler profile and optimisation flags. |
| `runtime_code_immutable`, `runtime_patch_contract` | How the runtime is expected to apply the variants. |
| `runtime_integrated` | Set to true only after the library and metadata pass validation. |
| `translation_command` | The exact compiler command, for reproduction. |
| `verified_111_entry_policy`, `verified_switch_targets`, `entry_check_completed` | Entry recovery policy and proof. |
| `generic_switch_recovery`, `extra_entry_count`, `granular_risk_hint_count`, `granular_policy` | What the entry scan selected. |
| `coverage` | `unsupported_units`, `unsupported_percent`, `estimated_usable_units`. More than 0.25% unsupported units is refused. |
| `variant_build` | `groups`, `groups_with_code`, `variants_planned`, `variants_built`, `variants_skipped`. |
| `unit_count` | Number of translated units. |
| `resume_enabled`, `reuse_shards`, `rebuilt_shards`, `full_rebuild_100` | Whether the compile resumed and how many shards were reused. |
| `repair_status` | Legacy 1.00 repair marker; not used by the shipping 1.11 path. |
| `verified_100_entry_policy`, `verified_100_midcall_entries` | Legacy 1.00 entry proof; not used by the shipping 1.11 path. |
| `compile_workers_requested`, `compile_workers_effective`, `compile_memory_available_mib` | Worker count after the memory limit was applied. |
| `tso_profile`, `guest_memory_model`, `fiber_resume_entries`, `callee_saved_policy` | Guest code-generation contract. |
| `failure_reason`, `exit_code` | Set on a failed compile. |

The compiler also writes `aot/libtlouaot.json`, which the launcher treats as part of the
contract:

| Metadata field | Meaning |
| --- | --- |
| `abi_version`, `abi_flags` | AOT ABI version and feature flags. The launcher requires ABI 2 and the dirty-entry/variant flags. |
| `compiler_version` | The pinned compiler version. |
| `so_sha256`, `so_size` | Hash and size of `libtlouaot.so`. |
| `unit_count` | Number of translated units. |
| `catalog_hash` | Hash of the variant catalog, compared with the catalog file. |

## Runtime validation

Before launching, `RuntimeAot.prepare()` requires:

- the library, its metadata, the report and the current boot image;
- `status == aarch64_generated_native_ready`;
- `abi_version == 2` and the pinned compiler version;
- a report version that matches the prepared game (1.11);
- the native patch profile and a complete variant catalog;
- `callee_saved_policy == reload_after_calls_for_fibers`, `tso_profile == off` and
  `guest_memory_model == relaxed_ARM64_no_TSO_UNSAFE`;
- unsupported units at or below 0.25%;
- `input_boot_sha256` equal to the current `boot-linked.bin`;
- a valid `native_boot_sha256` and the mandatory animation/timeout/worker patches;
- a catalog hash that matches the catalog file and the compiler's `catalog_hash`;
- a library hash that matches `aot/libtlouaot.json`.

A failure is reported in the launcher with a short reason; the detailed report and logs are in
the diagnostic ZIP. A stale or mismatched library is never launched.

## Resume and invalidation

- `--resume` reuses shards whose inputs, unit set and codegen options still match. Adding an
  entry, changing the executable or changing the compiler invalidates the affected shards.
- A different executable hash or a different prepared image invalidates the whole library; the
  launcher forces a new compile.
- `TLOU_AOT_GENERIC_SWITCHES=0` changes the entry set and therefore invalidates the shards that
  depend on it.
- The AOT library is tied to the game executable and compiler version. It is not portable
  between game versions and must not be distributed.

## Failure handling

- Exit code `0` means the compiler and the validation gates succeeded.
- A non-zero compiler exit is recorded as `compiler_failed` with the compiler's code.
- A failed input check, coverage gate, variant gate or hash check is recorded as
  `validation_failed` with `failure_reason`.
- A failed compile never leaves a previously valid library marked ready for the new game. The
  launcher re-runs `prepare()` and refuses to launch until a matching library exists.
- If the launcher cannot run the compiler at all (missing bundle, no storage), it reports the
  error and leaves the game unplayable rather than starting an x86-64 fallback.

## Tests

`tools/test.sh` runs the AOT unit tests in `android/aot/`:

- `test_aot_local.py` covers input validation, the report and the patch policy;
- `test_generic_switches.py` covers the rel32 switch scan;
- `test_patch_variants.py` covers the variant catalog;
- `test_aot_quality.py`, `test_aot_fault_probe.py` and `test_aot_host_stack.py` cover the
  quality gates and the generated code contract;
- `test_tso_aligned_ar.py`, `test_tso_one_fence.py` and `test_tso_outlined.py` cover the
  compiler patches.

`--dry-run` is the quick way to verify a new image and print the exact compiler command without
spending the compile time. A real compile also needs a device run: reach gameplay, then check
`files/tlou/aot-misses-111.log` and the GPU fault count. The full device workflow is in
[DEVELOPMENT](DEVELOPMENT.md).

## Limits

- Only 1.11 is supported by the shipping app.
- The compiler is pinned and patched; a different bb-recomp version changes the ABI and
  invalidates existing libraries.
- Compilation is CPU- and memory-intensive. The script lowers the worker count when
  `MemAvailable` is below 4 GiB or 6 GiB; a device that cannot complete the compile cannot run
  the game in this version.
- The compiled library and the prepared images are user-specific and are never uploaded.
