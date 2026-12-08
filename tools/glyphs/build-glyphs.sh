#!/usr/bin/env bash
# Geo D14 offline glyph pipeline (VM half — see docs/geo-glyph-pipeline.md).
#
# Builds MapLibre SDF glyph PBFs for the "Noto Sans Regular" and
# "Noto Sans Bold" fontstacks from the Noto Sans variable font and places
# them under app/src/main/assets/glyphs/. No style references the fontstack
# yet; this pipeline is the D14 deliverable, wiring is future work.
#
# Pins (never bare npx, never ^ ranges, never unpinned downloads):
#   fontnik ......... 0.7.7 exact (tools/glyphs/package.json + lockfile)
#   Noto Sans ....... google/fonts commit
#                     8b0a1d0f5983c89bc2b93f1b5fb55f9e252744b5,
#                     variable font NotoSans[wdth,wght].ttf,
#                     SHA-256 bfb7bb691513f12e734dc346c03a03f784912432d7e3fa8e56efcf906fe86b3d
#                     (2,049,096 bytes). Static Regular/Bold instances are
#                     produced from it with fonttools (below) — the
#                     google/fonts repo ships no static Noto Sans TTFs,
#                     and fonts.google.com/download is a JS page, not a
#                     fetchable zip, so neither is a usable source.
#   fonttools ....... 4.46.0 exact (instantiates wght=400 Regular and
#                     wght=700 Bold, both with wdth=100 pinned — pinning
#                     wght alone leaves a partial variable font).
#                     STRUCTURALLY (valid TTF, no fvar table, correct
#                     usWeightClass and family name) — NOT by SHA-256:
#                     instantiation is not byte-deterministic across
#                     runs (fonttools 4.46.0, identical inputs, produced
#                     two different SHA-256s for Regular on 8 Dec 2026),
#                     so a byte pin would fail legitimate re-runs. The
#                     variable-font download hash above is the byte pin.
#
# D14 ranges only (4 files per font, not the tool's full 0-65535 output):
#   0-255.pbf, 256-511.pbf, 512-767.pbf, 768-1023.pbf
#
# Fails closed: any missing/zero-byte expected .pbf, any hash mismatch,
# any fonttools/fontnik failure aborts the run. Nothing is vendored
# prebuilt — no third-party PBFs are ever copied in.
#
# Usage: bash tools/glyphs/build-glyphs.sh
# Work dir: build/glyphs-work/ (gitignored via build/).
set -euo pipefail

TOOLS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(dirname "$(dirname "$TOOLS_DIR")")"
WORK_DIR="$REPO_ROOT/build/glyphs-work"
GLYPHS_DIR="$REPO_ROOT/app/src/main/assets/glyphs"

FONT_COMMIT="8b0a1d0f5983c89bc2b93f1b5fb55f9e252744b5"
FONT_URL="https://raw.githubusercontent.com/google/fonts/${FONT_COMMIT}/ofl/notosans/NotoSans%5Bwdth%2Cwght%5D.ttf"
FONT_SHA256="bfb7bb691513f12e734dc346c03a03f784912432d7e3fa8e56efcf906fe86b3d"
FONTTOOLS_VERSION="4.46.0"

# D14 ranges (keep only these).
KEEP_RANGES=("0-255" "256-511" "512-767" "768-1023")

for cmd in node npm python3 curl sha256sum; do
    command -v "$cmd" >/dev/null 2>&1 || { echo "error: $cmd is required but not on PATH" >&2; exit 1; }
done

mkdir -p "$WORK_DIR" "$GLYPHS_DIR/Noto Sans Regular" "$GLYPHS_DIR/Noto Sans Bold"

# 1. Pinned fontnik (npm ci honours the committed lockfile; never bare npx).
echo "==> npm ci (fontnik 0.7.7, pinned)"
(cd "$TOOLS_DIR" && npm ci --no-audit --no-fund)

# 2. Fetch the Noto Sans variable font at the pinned commit; verify the hash.
VARIABLE_TTF="$WORK_DIR/NotoSans[wdth,wght].ttf"
if [ ! -f "$VARIABLE_TTF" ]; then
    echo "==> fetching Noto Sans variable font (google/fonts@$FONT_COMMIT)"
    curl -fSL --connect-timeout 10 --max-time 120 -o "$VARIABLE_TTF" "$FONT_URL"
fi
echo "$FONT_SHA256  $VARIABLE_TTF" | sha256sum -c -

# 3. fonttools at the pinned version: prefer a matching system install,
# otherwise build a throwaway venv in the work dir.
if python3 -c "import fontTools; assert fontTools.version == '$FONTTOOLS_VERSION'" 2>/dev/null; then
    FONTTOOLS_PY=python3
    echo "==> using system fonttools $FONTTOOLS_VERSION"
else
    echo "==> system fonttools is not $FONTTOOLS_VERSION; creating venv"
    python3 -m venv "$WORK_DIR/venv"
    "$WORK_DIR/venv/bin/pip" install --quiet "fonttools==$FONTTOOLS_VERSION"
    FONTTOOLS_PY="$WORK_DIR/venv/bin/python"
fi

# 4. Instantiate static Regular (wght=400) and Bold (wght=700); verify
# each structurally (instantiation is not byte-deterministic — see the
# header comment — so no SHA-256 pin on these files). Both variable axes
# must be pinned (wght + wdth=100): pinning wght alone leaves a partial
# variable font with an fvar table, which the check below rejects.
# (fonttools prints OTLOffsetOverflowError fix-up notes while subsetting the
# GSUB/GPOS tables; those are non-fatal warnings, the exit code is what matters.)
REGULAR_TTF="$WORK_DIR/NotoSans-Regular.ttf"
BOLD_TTF="$WORK_DIR/NotoSans-Bold.ttf"
"$FONTTOOLS_PY" -m fontTools.varLib.instancer "$VARIABLE_TTF" wght=400 wdth=100 -o "$REGULAR_TTF"
"$FONTTOOLS_PY" -m fontTools.varLib.instancer "$VARIABLE_TTF" wght=700 wdth=100 -o "$BOLD_TTF"
"$FONTTOOLS_PY" - "$REGULAR_TTF" 400 <<'PYEOF'
import sys
from fontTools.ttLib import TTFont
path, want_weight = sys.argv[1], int(sys.argv[2])
font = TTFont(path)
assert "fvar" not in font, f"{path}: still a variable font (fvar present)"
assert font["OS/2"].usWeightClass == want_weight, (
    f"{path}: usWeightClass {font['OS/2'].usWeightClass} != {want_weight}")
name = font["name"].getDebugName(1)
assert name and "Noto Sans" in name, f"{path}: unexpected family name {name!r}"
print(f"verified {path}: static Noto Sans, usWeightClass={want_weight}")
PYEOF
"$FONTTOOLS_PY" - "$BOLD_TTF" 700 <<'PYEOF'
import sys
from fontTools.ttLib import TTFont
path, want_weight = sys.argv[1], int(sys.argv[2])
font = TTFont(path)
assert "fvar" not in font, f"{path}: still a variable font (fvar present)"
assert font["OS/2"].usWeightClass == want_weight, (
    f"{path}: usWeightClass {font['OS/2'].usWeightClass} != {want_weight}")
name = font["name"].getDebugName(1)
assert name and "Noto Sans" in name, f"{path}: unexpected family name {name!r}"
print(f"verified {path}: static Noto Sans, usWeightClass={want_weight}")
PYEOF

# 5. Run the pinned build-glyphs once per font.
BUILD_GLYPHS="$TOOLS_DIR/node_modules/.bin/build-glyphs"
echo "==> build-glyphs (Noto Sans Regular)"
"$BUILD_GLYPHS" "$REGULAR_TTF" "$GLYPHS_DIR/Noto Sans Regular"
echo "==> build-glyphs (Noto Sans Bold)"
"$BUILD_GLYPHS" "$BOLD_TTF" "$GLYPHS_DIR/Noto Sans Bold"

# 6. Prune to the D14 ranges only.
for font_dir in "$GLYPHS_DIR/Noto Sans Regular" "$GLYPHS_DIR/Noto Sans Bold"; do
    for pbf in "$font_dir"/*.pbf; do
        [ -e "$pbf" ] || continue
        range="${pbf##*/}"
        range="${range%.pbf}"
        keep=0
        for wanted in "${KEEP_RANGES[@]}"; do
            [ "$range" = "$wanted" ] && keep=1
        done
        [ "$keep" -eq 1 ] || rm -f "$pbf"
    done
done

# 7. Fail closed: every expected .pbf must exist and be non-empty, per font.
# A directory holding only .keep stubs (or nothing at all) fails here.
fail=0
for font_dir in "$GLYPHS_DIR/Noto Sans Regular" "$GLYPHS_DIR/Noto Sans Bold"; do
    pbf_count="$(find "$font_dir" -maxdepth 1 -name '*.pbf' | wc -l)"
    if [ "$pbf_count" -eq 0 ]; then
        echo "error: $font_dir contains no .pbf files at all (only .keep stubs or empty)" >&2
        fail=1
        continue
    fi
    for range in "${KEEP_RANGES[@]}"; do
        pbf="$font_dir/$range.pbf"
        if [ ! -s "$pbf" ]; then
            echo "error: expected glyph file missing or zero-byte: $pbf" >&2
            fail=1
        fi
    done
done
[ "$fail" -eq 0 ] || exit 1

echo "==> glyph pipeline OK: 8 .pbf files (4 per fontstack) under $GLYPHS_DIR"
find "$GLYPHS_DIR" -name '*.pbf' | sort
