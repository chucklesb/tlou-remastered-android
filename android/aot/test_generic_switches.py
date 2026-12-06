#!/usr/bin/env python3
"""No game files: synthetic images for the generic rel32 switch recovery in aot_local.py."""
import importlib.util
import os
import struct
import unittest
from pathlib import Path
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("tlou_aot_local", Path(__file__).with_name("aot_local.py"))
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

FUNC, FUNC_END = 0x1000, 0x1100          # the function that owns the switch
TABLE = 0x3000                           # its jump table, in "rodata" outside the function
HDR, FDES = 0x4000, 0x8000               # .eh_frame_hdr and the FDEs it indexes
DUMMY = 0x10000                          # filler functions (the index needs >= 1000 entries)
SIZE = 0x20000
CASES = (0x1040, 0x1050, 0x1060, 0x1070)


def switch_bytes(at: int, table: int, bound: int, ja32: bool = False) -> bytes:
    """cmp ecx,bound ; ja ; lea rdx,[rip+table] ; movsxd rax,[rdx+rcx*4] ; add rax,rdx ; jmp rax"""
    code = bytearray(b"\x83\xf9" + bytes([bound]))
    code += b"\x0f\x87\x00\x01\x00\x00" if ja32 else b"\x77\x40"
    lea = at + len(code)
    code += b"\x48\x8d\x15" + struct.pack("<i", table - (lea + 7))
    code += b"\x48\x63\x04\x8a" + b"\x48\x01\xd0" + b"\xff\xe0"
    return bytes(code)


def image(cases=CASES, bound=None, ja32=False, functions=1000):
    img = bytearray(b"\xcc" * SIZE)
    code = switch_bytes(FUNC + 0x10, TABLE, len(cases) - 1 if bound is None else bound, ja32)
    img[FUNC + 0x10:FUNC + 0x10 + len(code)] = code
    for i, target in enumerate(cases):
        struct.pack_into("<i", img, TABLE + 4 * i, target - TABLE)
    starts = [(FUNC, FUNC_END - FUNC)] + [(DUMMY + 16 * i, 16) for i in range(functions - 1)]
    img[HDR:HDR + 4] = b"\x01\x1b\x03\x3b"
    struct.pack_into("<I", img, HDR + 8, len(starts))
    for i, (start, length) in enumerate(starts):
        fde = FDES + 16 * i
        struct.pack_into("<ii", img, HDR + 12 + 8 * i, start - HDR, fde - HDR)
        struct.pack_into("<IIiI", img, fde, 12, 0, start - (fde + 8), length)
    return bytes(img)


def scan(img):
    index = mod._eh_frame_index(img)
    assert index is not None
    return mod._scan_switches(img, index)


class TestGenericSwitches(unittest.TestCase):

    def test_out_of_function_table_is_recovered(self):
        targets, stats = scan(image())
        self.assertEqual(targets, list(CASES))
        self.assertEqual((stats["sites"], stats["rejected"]), (1, 0))

    def test_ja_rel32_form(self):
        self.assertEqual(scan(image(ja32=True))[0], list(CASES))

    def test_case_outside_function_rejects_whole_table(self):
        targets, stats = scan(image(cases=CASES[:3] + (FUNC_END + 0x10,)))
        self.assertEqual(targets, [])
        self.assertEqual((stats["sites"], stats["rejected"]), (0, 1))

    def test_bound_over_limit_is_ignored(self):
        img = bytearray(image())
        # cmp ecx, imm32 = 2000 (81 f9 id) in place of the 3-byte form: too many cases.
        at = FUNC + 0x10
        img[at - 3:at + 3] = b"\x81\xf9" + struct.pack("<i", 2000)
        self.assertEqual(scan(bytes(img))[1]["sites"], 0)

    def test_index_needs_sorted_plausible_header(self):
        self.assertIsNone(mod._eh_frame_index(image(functions=10)))

    def test_fde_range_lookup(self):
        img = image()
        index = mod._eh_frame_index(img)
        self.assertEqual(mod._fde_range(img, index, FUNC + 0x20), (FUNC, FUNC_END))
        self.assertIsNone(mod._fde_range(img, index, FUNC_END + 0x10))

    def test_disabled_by_environment(self):
        with patch.dict(os.environ, {"TLOU_AOT_GENERIC_SWITCHES": "0"}):
            targets, stats = mod.generic_switch_entries(Path("/nonexistent"))
        self.assertEqual(targets, [])
        self.assertIn("off", stats["policy"])


if __name__ == "__main__":
    unittest.main()
