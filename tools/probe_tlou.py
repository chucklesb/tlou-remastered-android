"""The Last of Us Remastered (CUSA00552): changes to the game's executable.

The Android preparation (android/tlou_bionic.py and android/tlou_patches.py) loads this file for
its patch tables and image_patches(); the APK ships it as source/tools/probe_tlou.py.
"""

# Changes to the game's executable before it starts: per change, image offsets (eboot vaddr), the
# bytes that must be there, and the bytes written instead (None: only checked).
# Cheats from the GoldHEN cheat repository, by Celogamez: json/CUSA00552_01.11.json
# (https://github.com/GoldHEN/GoldHEN_Cheat_Repository).
CHEATS = {
    # "Flashlight Does Not Turn Off": the flashlight's battery store (vmovss [r13+0x7d4], xmm2)
    # writes xmm1, the level before the drain, so the flashlight never flickers and needs no shake
    # of a DualShock 4's motion sensors. The cheat jumps to a code cave holding that instruction;
    # it is the same length, so it is written in place.
    "flashlight": [(0x697B98, "C4C17A1195D4070000", "C4C17A118DD4070000")],
}
# Idle job workers sleep (TLOU_JOB_SLEEP=0 keeps them spinning). The engine's 6 NdJobWorkerThreads spin on their job
# queues with `pause` unless the job manager's sleep flag (byte +0x59) is on; with it on, an idle
# worker waits on the manager's condition variable after 1000 spins (10 ms timeout) and every job
# submission wakes them. On a PS4 each worker owns a core; here they took about half of their time
# spinning (pause at 0xC87D65). The flag is treated as on in the worker loop, its re-check before
# waiting and the submit path, as in the Uncharted ports of the same engine.
JOB_SLEEP = [(0xC87D63, "7304", "EB04"), (0xC87D96, "741B", "9090"), (0xC873E1, "742D", "9090")]
# Fixes, on in every run.
FIXES = {
    # 23 Oct 2026 (the house, after the autosave before the basement): the renderer's frame
    # watchdog (ndgi-orbis-device.cpp WaitOnContextDone) halted the game when a frame took over 2 s
    # on the GPU. There the GPU command thread created ~150 new pipelines inside one frame (stack: a
    # DRAW_INDEX_OFFSET_2 opening a pipeline cache file on a hard disk). The compare (vucomiss
    # xmm0, [2.0f]) and its message (vmovsd xmm0, [2.0]) read a 20.0 of the read-only image
    # instead: a compile burst is a pause, a real GPU hang still stops the game.
    "frame-timeout": [(0xB3D887, "C5F82E05819F6300", "C5F82E05194D5C00"),
                      (0xB3D92F, "C5FB1005F19E6300", "C5FB1005A13D5900"),
                      (0x11025A8, "0000A041", None), (0x10D16D8, "0000000000003440", None)],
}


def image_patches(elf_path, out_path, patches):
    """Writes the chosen changes ({name: changes}, from CHEATS and FIXES) as a G3PATCH2 file for
    the runtime's --patches (src/probe.c apply_patches) and returns its path, or None. A change
    whose original bytes are not in this executable (another version) is left out with a message."""
    import struct
    elf = elf_path.read_bytes()
    phoff, = struct.unpack_from("<Q", elf, 0x20)
    phentsize, phnum = struct.unpack_from("<HH", elf, 0x36)
    segments = []
    for i in range(phnum):
        kind, _, offset, vaddr, _, filesz, _, _ = struct.unpack_from("<IIQQQQQQ", elf, phoff + i * phentsize)
        if kind == 1:
            segments.append((vaddr, offset, filesz))

    def read(vaddr, size):
        for start, offset, filesz in segments:
            if start <= vaddr and vaddr + size <= start + filesz:
                return elf[offset + vaddr - start:offset + vaddr - start + size]
        return b""

    entries = []
    for name, changes in patches.items():
        differ = [at for at, original, _ in changes if read(at, len(original) // 2) != bytes.fromhex(original)]
        if differ:
            print(f"Patches: '{name}' left out: this executable is not version 01.11's at {differ[0]:#x}")
            continue
        entries += [(at, bytes.fromhex(replacement)) for at, _, replacement in changes if replacement]
        print(f"Patches: {name} on")
    if not entries:
        return None
    data = b"G3PATCH2" + struct.pack("<QQ", 0, len(entries))
    for at, replacement in entries:
        data += struct.pack("<QQ", at, len(replacement)) + replacement
    out_path.write_bytes(data)
    return out_path
