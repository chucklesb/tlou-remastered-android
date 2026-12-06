# Ahead-of-time compilation

The launcher compiles the prepared game's x86-64 code to ARM64 on the device with bb-recomp,
driven by `android/aot/aot_local.py`. The result is `libtlouaot.so` plus its metadata, which the
launcher uses to start the game. Game files and compiled output are never committed.

## Inputs and checks

The script takes the prepared linked image (`boot-linked.bin`), the on-device compiler and its
bundle, the launcher's verified patch options, and the miss list from an earlier run. It checks
the executable's SHA-256 against the known 1.11 images, verifies the original instruction bytes
before every patch, and refuses unknown executables.

## Switch tables

bb-recomp reads a rel32 jump table only up to the end of the jumping function. TLOU 1.11 keeps
most of its `cmp/ja/lea/movsxd/add/jmp` tables in read-only data after the code, so the resolver
reads no entries and leaves the switch unresolved; a case reached only through the table is
never compiled ahead of time and stops the game the first time it runs.

The script adds those cases to the AOT entry set, so the dispatcher can enter them while the
inline switch stays off. It combines three sources:

- the verified 1.11 switch tables, checked by instruction signature;
- targets the compiler reported as misses in an earlier run;
- every rel32 switch found by the generic scan.

The generic scan matches the instruction pattern by its encoding (the on-device Python has no
disassembler), reads function ranges from `.eh_frame_hdr`, and accepts a table only when every
case lands inside the function that jumps through it. On the verified 1.11 image it recovers
505 switches and 3533 entries. Set `TLOU_AOT_GENERIC_SWITCHES=0` to turn the pass off; the
`generic_switch_recovery` field in `aot-report.json` records the policy, sites, rejected tables
and entry count.

## Resume

`--resume` reuses completed shards. Adding an entry changes the unit table and invalidates the
affected shards, which the report records. A full rebuild is used when the executable no longer
matches the image the report was made for.

## Command shape

The launcher runs the script in this shape:

```sh
python3 android/aot/aot_local.py \
  --game <prepared>/tlou-view --boot <prepared>/boot-linked.bin \
  --out <work> --compiler <bb-recomp> --bundle-dir <bundle> \
  --options <native-options.json> --jobs 3 --shards 64 --misses <misses.txt>
```
