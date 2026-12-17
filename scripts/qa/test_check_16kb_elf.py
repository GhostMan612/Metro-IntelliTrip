# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""Unit tests for check_16kb_elf (Gradle G3). Stdlib only."""

import contextlib
import io
from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_16kb_elf as gate

PT_LOAD = 1
PT_NOTE = 4


def build_elf64(segments, endian="<"):
    ei_data = 1 if endian == "<" else 2
    e_ident = b"\x7fELF" + bytes([2, ei_data, 1]) + bytes(9)
    e_phoff = 64 if segments else 0
    ehdr = e_ident + struct.pack(
        f"{endian}HHIQQQIHHHHHH",
        3,
        183,
        1,
        0,
        e_phoff,
        0,
        0,
        64,
        56,
        len(segments),
        0,
        0,
        0,
    )
    phdrs = b"".join(
        struct.pack(f"{endian}IIQQQQQQ", p_type, 5, 0, 0, 0, 0, 0, p_align)
        for p_type, p_align in segments
    )
    return ehdr + phdrs


def build_elf32(segments, endian="<"):
    ei_data = 1 if endian == "<" else 2
    e_ident = b"\x7fELF" + bytes([1, ei_data, 1]) + bytes(9)
    e_phoff = 52 if segments else 0
    ehdr = e_ident + struct.pack(
        f"{endian}HHIIIIIHHHHHH",
        3,
        40,
        1,
        0,
        e_phoff,
        0,
        0,
        52,
        32,
        len(segments),
        0,
        0,
        0,
    )
    phdrs = b"".join(
        struct.pack(f"{endian}IIIIIIII", p_type, 0, 0, 0, 0, 0, 5, p_align)
        for p_type, p_align in segments
    )
    return ehdr + phdrs


def write_apk(directory, entries):
    apk_path = Path(directory) / "test.apk"
    with zipfile.ZipFile(apk_path, "w") as archive:
        for name, payload in entries.items():
            archive.writestr(name, payload)
    return apk_path


def run_cli(argv):
    stdout = io.StringIO()
    stderr = io.StringIO()
    with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
        code = gate.main(argv)
    return code, stdout.getvalue(), stderr.getvalue()


class Check16KbElfTest(unittest.TestCase):
    def test_pass_16kb_64bit_with_4kb_32bit_exempt(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libdemo.so": build_elf64(
                        [(PT_LOAD, 16384), (PT_LOAD, 16384), (PT_NOTE, 4)]
                    ),
                    "lib/x86_64/libdemo.so": build_elf64([(PT_LOAD, 16384)]),
                    "lib/armeabi-v7a/libdemo.so": build_elf32([(PT_LOAD, 4096)]),
                    "lib/x86/libdemo.so": build_elf32([(PT_LOAD, 4096)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 0)
        self.assertEqual(err, "")
        self.assertIn("PASS   lib/arm64-v8a/libdemo.so", out)
        self.assertIn("PASS   lib/x86_64/libdemo.so", out)
        self.assertIn("EXEMPT (32-bit ABI) lib/armeabi-v7a/libdemo.so", out)
        self.assertIn("EXEMPT (32-bit ABI) lib/x86/libdemo.so", out)
        self.assertIn("16 KB ELF gate OK: 2 64-bit .so libraries verified", out)

    def test_fail_4kb_arm64_pt_load(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libbad4k.so": build_elf64([(PT_LOAD, 4096)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("FAIL   lib/arm64-v8a/libbad4k.so", out)
        self.assertIn("4096 < required 16384", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_8kb_x86_64_pt_load(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/x86_64/libbad8k.so": build_elf64([(PT_LOAD, 8192)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("FAIL   lib/x86_64/libbad8k.so", out)
        self.assertIn("8192 < required 16384", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_non_power_of_two_p_align_64bit(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libnonpow2.so": build_elf64([(PT_LOAD, 24576)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("FAIL   lib/arm64-v8a/libnonpow2.so", out)
        self.assertIn("not a power of two", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_zero_p_align_64bit(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libzero.so": build_elf64([(PT_LOAD, 0)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("not a power of two", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_corrupt_elf_magic(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libcorrupt.so": b"NOT_AN_ELF_BINARY_AT_ALL" * 4,
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("FAIL   lib/arm64-v8a/libcorrupt.so", out)
        self.assertIn("invalid ELF magic", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_apk_with_zero_64bit_so_entries(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk_empty = write_apk(tmp, {"AndroidManifest.xml": b"manifest"})
            code_empty, _out_empty, err_empty = run_cli(["--apk", str(apk_empty)])

            apk_32_only = write_apk(
                tmp,
                {
                    "lib/armeabi-v7a/libonly32.so": build_elf32([(PT_LOAD, 4096)]),
                },
            )
            code_32, out_32, err_32 = run_cli(["--apk", str(apk_32_only)])

        self.assertEqual(code_empty, 1)
        self.assertIn("zero 64-bit .so libraries", err_empty)
        self.assertEqual(code_32, 1)
        self.assertIn("EXEMPT (32-bit ABI) lib/armeabi-v7a/libonly32.so", out_32)
        self.assertIn("zero 64-bit .so libraries", err_32)

    def test_fail_zero_pt_load_segments(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libnoload.so": build_elf64([(PT_NOTE, 4)]),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("no PT_LOAD program headers found", out)
        self.assertIn("16 KB ELF gate FAILED", err)

    def test_fail_mixed_pt_load_segments(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libmixed.so": build_elf64(
                        [(PT_LOAD, 16384), (PT_LOAD, 4096)]
                    ),
                },
            )
            code, out, _err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("PT_LOAD[1] p_align=4096 < required 16384", out)

    def test_fail_class_mismatch_and_corrupt_32bit(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/libwrongclass.so": build_elf32([(PT_LOAD, 16384)]),
                    "lib/armeabi-v7a/libcorrupt32.so": b"BAD!" + bytes(60),
                },
            )
            code, out, _err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 1)
        self.assertIn("EI_CLASS 1 does not match expected class 2", out)
        self.assertIn("invalid ELF magic", out)

    def test_pass_64kb_and_big_endian_elf64(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/lib64k.so": build_elf64([(PT_LOAD, 65536)], endian="<"),
                    "lib/x86_64/libbe.so": build_elf64([(PT_LOAD, 16384)], endian=">"),
                },
            )
            code, out, err = run_cli(["--apk", str(apk)])

        self.assertEqual(code, 0)
        self.assertEqual(err, "")
        self.assertIn("16 KB ELF gate OK: 2 64-bit .so libraries verified", out)

    def test_custom_min_align_and_missing_apk(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = write_apk(
                tmp,
                {
                    "lib/arm64-v8a/lib16k.so": build_elf64([(PT_LOAD, 16384)]),
                },
            )
            code_fail, out_fail, _err_fail = run_cli(
                ["--apk", str(apk), "--min-align", "65536"]
            )
            code_bad_align, _out_bad, err_bad = run_cli(
                ["--apk", str(apk), "--min-align", "12288"]
            )
            code_missing, _out_miss, err_miss = run_cli(
                ["--apk", str(Path(tmp) / "missing.apk")]
            )

            not_a_zip = Path(tmp) / "not_a_zip.apk"
            not_a_zip.write_bytes(b"definitely not a zip file")
            code_bad_zip, _out_zip, err_zip = run_cli(["--apk", str(not_a_zip)])

        self.assertEqual(code_fail, 1)
        self.assertIn("16384 < required 65536", out_fail)
        self.assertEqual(code_bad_align, 1)
        self.assertIn("positive power of two", err_bad)
        self.assertEqual(code_missing, 1)
        self.assertIn("FAIL", err_miss)
        self.assertEqual(code_bad_zip, 1)
        self.assertIn("FAIL", err_zip)


if __name__ == "__main__":
    unittest.main()
