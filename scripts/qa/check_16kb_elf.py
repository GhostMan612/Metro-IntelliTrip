# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""Gradle G3 gate: verify 16 KB ELF PT_LOAD page-size alignment inside an APK.

Inspects every ``lib/<abi>/*.so`` entry in an APK zip archive using only the
Python standard library:
  - Validates ELF magic, EI_CLASS, EI_DATA, and program header bounds on every
    native library (fail closed on corrupt ELF or missing/unreadable APK).
  - Enforces that every 64-bit library (arm64-v8a, x86_64) has at least one
    PT_LOAD segment and that every PT_LOAD segment has a power-of-two p_align
    greater than or equal to --min-align (default 16384).
  - Requires at least one 64-bit native library so empty-ABI APKs fail closed.
  - Validates ELF32 headers and PT_LOAD segments for 32-bit ABIs
    (armeabi-v7a, x86) and logs them as EXEMPT (32-bit ABI).
"""

import argparse
from dataclasses import dataclass
from pathlib import Path
import struct
import sys
import zipfile

ELF_MAGIC = b"\x7fELF"
ELFCLASS32 = 1
ELFCLASS64 = 2
ELFDATA2LSB = 1
ELFDATA2MSB = 2
PT_LOAD = 1
PN_XNUM = 0xFFFF

EHDR32_SIZE = 52
EHDR64_SIZE = 64
PHDR32_SIZE = 32
PHDR64_SIZE = 56

DEFAULT_MIN_ALIGN = 16384
ABIS_64BIT = frozenset({"arm64-v8a", "x86_64"})
ABIS_32BIT = frozenset({"armeabi-v7a", "x86"})


@dataclass(frozen=True)
class ElfCheckResult:
    entry: str
    abi: str
    status: str
    pt_load_aligns: tuple[int, ...] = ()
    reason: str = ""


@dataclass(frozen=True)
class ApkGateReport:
    apk_path: Path
    min_align: int
    results: tuple[ElfCheckResult, ...]
    verified_64bit_count: int
    failures: tuple[str, ...]

    @property
    def ok(self) -> bool:
        return len(self.failures) == 0


def is_power_of_two(value: int) -> bool:
    return value > 0 and (value & (value - 1)) == 0


def validate_elf_ident(data: bytes) -> tuple[int, str]:
    if len(data) < 16:
        raise ValueError(f"truncated ELF identification header ({len(data)} bytes)")
    if data[:4] != ELF_MAGIC:
        raise ValueError(f"invalid ELF magic {data[:4]!r}")
    ei_class = data[4]
    if ei_class not in (ELFCLASS32, ELFCLASS64):
        raise ValueError(f"unsupported EI_CLASS ({ei_class})")
    ei_data = data[5]
    if ei_data == ELFDATA2LSB:
        endian = "<"
    elif ei_data == ELFDATA2MSB:
        endian = ">"
    else:
        raise ValueError(f"unsupported EI_DATA ({ei_data})")
    return ei_class, endian


def parse_elf_pt_load_aligns(data: bytes, expected_class: int) -> tuple[int, ...]:
    ei_class, endian = validate_elf_ident(data)
    if ei_class != expected_class:
        raise ValueError(
            f"EI_CLASS {ei_class} does not match expected class {expected_class}"
        )

    if ei_class == ELFCLASS64:
        ehdr_size = EHDR64_SIZE
        phdr_min_size = PHDR64_SIZE
        if len(data) < ehdr_size:
            raise ValueError(f"truncated ELF64 header ({len(data)} bytes)")
        (e_phoff,) = struct.unpack_from(f"{endian}Q", data, 32)
        e_phentsize, e_phnum = struct.unpack_from(f"{endian}HH", data, 54)
        phdr_fmt = f"{endian}IIQQQQQQ"
    else:
        ehdr_size = EHDR32_SIZE
        phdr_min_size = PHDR32_SIZE
        if len(data) < ehdr_size:
            raise ValueError(f"truncated ELF32 header ({len(data)} bytes)")
        (e_phoff,) = struct.unpack_from(f"{endian}I", data, 28)
        e_phentsize, e_phnum = struct.unpack_from(f"{endian}HH", data, 42)
        phdr_fmt = f"{endian}IIIIIIII"

    if e_phnum == PN_XNUM:
        raise ValueError("extended program header count (PN_XNUM) is unsupported")
    if e_phnum == 0:
        raise ValueError("ELF contains zero program headers")
    if e_phoff < ehdr_size:
        raise ValueError(f"invalid e_phoff ({e_phoff}) inside ELF header")
    if e_phentsize < phdr_min_size:
        raise ValueError(
            f"e_phentsize ({e_phentsize}) smaller than minimum {phdr_min_size}"
        )

    phdr_table_end = e_phoff + (e_phnum * e_phentsize)
    if phdr_table_end > len(data):
        raise ValueError(
            f"program header table extends past EOF ({phdr_table_end} > {len(data)})"
        )

    pt_load_aligns: list[int] = []
    for index in range(e_phnum):
        offset = e_phoff + (index * e_phentsize)
        fields = struct.unpack_from(phdr_fmt, data, offset)
        p_type = fields[0]
        p_align = fields[7]
        if p_type == PT_LOAD:
            pt_load_aligns.append(p_align)

    if not pt_load_aligns:
        raise ValueError("no PT_LOAD program headers found")

    return tuple(pt_load_aligns)


def check_so_bytes(
    entry: str, abi: str, data: bytes, min_align: int = DEFAULT_MIN_ALIGN
) -> ElfCheckResult:
    if abi in ABIS_64BIT:
        try:
            aligns = parse_elf_pt_load_aligns(data, ELFCLASS64)
        except ValueError as exc:
            return ElfCheckResult(entry=entry, abi=abi, status="FAIL", reason=str(exc))

        for index, p_align in enumerate(aligns):
            if not is_power_of_two(p_align):
                return ElfCheckResult(
                    entry=entry,
                    abi=abi,
                    status="FAIL",
                    pt_load_aligns=aligns,
                    reason=f"PT_LOAD[{index}] p_align={p_align} is not a power of two",
                )
            if p_align < min_align:
                return ElfCheckResult(
                    entry=entry,
                    abi=abi,
                    status="FAIL",
                    pt_load_aligns=aligns,
                    reason=f"PT_LOAD[{index}] p_align={p_align} < required {min_align}",
                )
        return ElfCheckResult(
            entry=entry,
            abi=abi,
            status="PASS",
            pt_load_aligns=aligns,
        )

    if abi in ABIS_32BIT:
        try:
            aligns = parse_elf_pt_load_aligns(data, ELFCLASS32)
        except ValueError as exc:
            return ElfCheckResult(entry=entry, abi=abi, status="FAIL", reason=str(exc))
        return ElfCheckResult(
            entry=entry,
            abi=abi,
            status="EXEMPT",
            pt_load_aligns=aligns,
            reason="32-bit ABI",
        )

    try:
        validate_elf_ident(data)
    except ValueError as exc:
        return ElfCheckResult(
            entry=entry,
            abi=abi,
            status="FAIL",
            reason=f"unsupported ABI '{abi}'; {exc}",
        )
    return ElfCheckResult(
        entry=entry,
        abi=abi,
        status="FAIL",
        reason=f"unsupported ABI '{abi}'",
    )


def inspect_apk(apk_path: Path, min_align: int = DEFAULT_MIN_ALIGN) -> ApkGateReport:
    if not is_power_of_two(min_align):
        raise ValueError(f"--min-align must be a positive power of two, got {min_align}")

    results: list[ElfCheckResult] = []
    failures: list[str] = []
    count_64bit = 0

    with zipfile.ZipFile(apk_path, "r") as archive:
        so_infos = sorted(
            (
                info
                for info in archive.infolist()
                if not info.is_dir()
                and info.filename.startswith("lib/")
                and info.filename.endswith(".so")
            ),
            key=lambda info: info.filename,
        )
        for info in so_infos:
            parts = info.filename.split("/")
            if len(parts) != 3 or not parts[1]:
                result = ElfCheckResult(
                    entry=info.filename,
                    abi="",
                    status="FAIL",
                    reason="unexpected native library path layout (expected lib/<abi>/*.so)",
                )
            else:
                abi = parts[1]
                data = archive.read(info)
                result = check_so_bytes(info.filename, abi, data, min_align=min_align)
                if abi in ABIS_64BIT:
                    count_64bit += 1

            results.append(result)
            if result.status == "FAIL":
                failures.append(f"{result.entry}: {result.reason}")

    if count_64bit == 0:
        failures.append(
            "APK contains zero 64-bit .so libraries (expected arm64-v8a or x86_64)"
        )

    return ApkGateReport(
        apk_path=apk_path,
        min_align=min_align,
        results=tuple(results),
        verified_64bit_count=count_64bit,
        failures=tuple(failures),
    )


def format_result_line(result: ElfCheckResult) -> str:
    if result.status == "PASS":
        return f"PASS   {result.entry} (PT_LOAD p_align={list(result.pt_load_aligns)})"
    if result.status == "EXEMPT":
        return (
            f"EXEMPT ({result.reason}) {result.entry} "
            f"(PT_LOAD p_align={list(result.pt_load_aligns)})"
        )
    if result.pt_load_aligns:
        return (
            f"FAIL   {result.entry} ({result.reason}; "
            f"PT_LOAD p_align={list(result.pt_load_aligns)})"
        )
    return f"FAIL   {result.entry} ({result.reason})"


def format_alignment_label(min_align: int) -> str:
    if min_align % 1024 == 0:
        return f"{min_align // 1024} KB"
    return f"{min_align} B"


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(
        description="Verify 16 KB ELF PT_LOAD page-size alignment for APK native libraries."
    )
    parser.add_argument("--apk", required=True, help="Path to the APK archive to inspect.")
    parser.add_argument(
        "--min-align",
        type=int,
        default=DEFAULT_MIN_ALIGN,
        help=f"Minimum required 64-bit PT_LOAD p_align in bytes (default: {DEFAULT_MIN_ALIGN}).",
    )
    args = parser.parse_args(argv)

    apk_path = Path(args.apk)
    try:
        report = inspect_apk(apk_path, min_align=args.min_align)
    except (OSError, zipfile.BadZipFile, ValueError) as exc:
        print(f"FAIL   {apk_path}: {exc}", file=sys.stderr)
        return 1

    for result in report.results:
        print(format_result_line(result))

    label = format_alignment_label(report.min_align)
    if not report.ok:
        if report.verified_64bit_count == 0:
            print(
                f"FAIL   {apk_path}: APK contains zero 64-bit .so libraries "
                "(expected arm64-v8a or x86_64)",
                file=sys.stderr,
            )
        print(
            f"{label} ELF gate FAILED: {len(report.failures)} violation(s) in {apk_path}",
            file=sys.stderr,
        )
        return 1

    print(
        f"{label} ELF gate OK: {report.verified_64bit_count} 64-bit .so libraries verified"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
