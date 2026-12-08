# Geo glyph pipeline (D14)

Offline MapLibre SDF glyphs for the basemap: the `Noto Sans Regular` and
`Noto Sans Bold` fontstacks, built from the Noto Sans variable font with a
pinned `fontnik`, and shipped as `.pbf` range files under
`app/src/main/assets/glyphs/`.

## What it is

MapLibre styles render text (road names, place labels) from glyph PBFs —
one file per 256-codepoint range per fontstack, addressed as
`{fontstack}/{range}.pbf` (e.g. `Noto Sans Regular/0-255.pbf`). The
pipeline produces exactly those files, for the D14 ranges only, from a
pinned font source. Nothing is vendored prebuilt: every byte is generated
by `tools/glyphs/build-glyphs.sh` from a hash-verified font download.

**Nothing references the fontstack yet.** No style on master sets a
`glyphs` key, and the map code draws vehicle glyphs programmatically, not
from font glyphs. This pipeline is the D14 deliverable — a local fontstack
a future offline style can point at. Wiring a style to it is separate
work, not this PR.

## D14 decisions

- **One fontstack, two weights:** Noto Sans Regular + Bold (OFL-licensed).
  No other family, no italic — D14 covers Latin text only.
- **Ranges pruned to D14's four:** `0-255.pbf`, `256-511.pbf`,
  `512-767.pbf`, `768-1023.pbf` per font (8 files total), not the tool's
  full 256-file 0–65535 output. Codepoints above U+03FF have no D14
  consumer; the script deletes the rest after generation.
- **Pin everything:** `fontnik` exact `0.7.7` (`tools/glyphs/package.json`
  + committed `package-lock.json`; never bare `npx`, never `^`); the Noto
  Sans variable font pinned by google/fonts commit + SHA-256; the static
  Regular/Bold instances pinned by SHA-256; `fonttools` pinned to exact
  `4.46.0`. Any hash mismatch fails the run closed.
- **Variable-font source:** the google/fonts repo ships no static Noto
  Sans TTFs (only `NotoSans[wdth,wght].ttf`), and
  `fonts.google.com/download` is a JS page, not a fetchable zip — so the
  script fetches the variable font at a pinned commit and instantiates
  static Regular (`wght=400`, `wdth=100`) and Bold (`wght=700`,
  `wdth=100`) with `fonttools`. Both axes must be pinned: pinning `wght`
  alone leaves a partial variable font with an `fvar` table, which the
  script's structural check rejects.
- **Fail closed:** the script aborts on any missing/zero-byte expected
  `.pbf`, on a directory holding only `.keep` stubs, on any hash
  mismatch, and on any `fonttools`/`fontnik` failure.

## Pins (recorded at build time, 8 Dec 2026)

| Artifact | Pin |
|---|---|
| fontnik | `0.7.7` exact — tarball `https://registry.npmjs.org/fontnik/-/fontnik-0.7.7.tgz`, sha512 `ksIBy3itR4h8Gr6r7qYjqw+XZANdB0Xr/pCOC53Gx0qe+WTiTjSqVJ54sEzdyCwFPP8E6GuXPaxg7X+taBYpbw==` |
| Noto Sans variable font | google/fonts commit `8b0a1d0f5983c89bc2b93f1b5fb55f9e252744b5`, `ofl/notosans/NotoSans[wdth,wght].ttf`, SHA-256 `bfb7bb691513f12e734dc346c03a03f784912432d7e3fa8e56efcf906fe86b3d` (2,049,096 bytes) |
| fonttools | `4.46.0` exact |
| `NotoSans-Regular.ttf` (instantiated, `wght=400`) | Verified structurally, **not** by SHA-256: instantiation is not byte-deterministic across runs — fonttools 4.46.0 with identical inputs produced two different SHA-256s for Regular on 8 Dec 2026 (`6b95d84e…` in the probe, `fa17889a…` in the script run). The script checks: valid TTF, no `fvar` table, `usWeightClass` 400, family name Noto Sans. |
| `NotoSans-Bold.ttf` (instantiated, `wght=700`) | Same structural check (`usWeightClass` 700); probe hash `a3a6f06b…`, script-run hash `57c8be97…` — same non-determinism, same reason for no byte pin. |

## How to run

```sh
bash tools/glyphs/build-glyphs.sh
```

Requires `node` + `npm` (fontnik is a native NAPI module; on linux-x64 it
ships a prebuilt binary, no C++ toolchain needed), `python3`
(`fonttools 4.46.0` — a matching system install is used, otherwise a
throwaway venv is created in the work dir), `curl`, and `sha256sum`.
Work files live in `build/glyphs-work/` (gitignored via `build/`).
Output lands in:

```text
app/src/main/assets/glyphs/Noto Sans Regular/0-255.pbf
app/src/main/assets/glyphs/Noto Sans Regular/256-511.pbf
app/src/main/assets/glyphs/Noto Sans Regular/512-767.pbf
app/src/main/assets/glyphs/Noto Sans Regular/768-1023.pbf
app/src/main/assets/glyphs/Noto Sans Bold/0-255.pbf
app/src/main/assets/glyphs/Noto Sans Bold/256-511.pbf
app/src/main/assets/glyphs/Noto Sans Bold/512-767.pbf
app/src/main/assets/glyphs/Noto Sans Bold/768-1023.pbf
```

Re-running is idempotent: the variable font is re-verified by hash, the
instances are re-generated and re-verified, and the `.pbf` files are
rebuilt and re-pruned.

## Style `glyphs` URL shape

A MapLibre style points at glyphs with a `glyphs` URL template of the
form `<base>/{fontstack}/{range}.pbf`. For this fontstack the fontstack
segment is `Noto Sans Regular` or `Noto Sans Bold` (the directory names
under `app/src/main/assets/glyphs/`). The offline validator
(`BasemapStyleValidator`) bans remote `http(s)://` URLs for the `glyphs`
key — an offline style must reference glyphs locally, never from the
network. No style does so today; when one does, it must use a local URL
shape the app's asset/loopback serving can resolve, and the style must
pass the validator's remote-resource ban.

## Generation on the VM (8 Dec 2026)

**Succeeded on this VM — the `.pbf` files ship in the PR.** `fontnik`
0.7.7 ships a prebuilt linux-x64 binary, so `npm ci` needed no C++
toolchain; `build-glyphs` ran once per font and the script's fail-closed
checks passed (8 files, all non-empty, pruned to the D14 ranges).

Two things the build run taught the script (both now baked in):

- **Instantiation is not byte-deterministic.** fonttools 4.46.0 with
  identical inputs produced two different SHA-256s for the Regular
  instance (`6b95d84e…` in the probe, `fa17889a…` in the script run), so
  the script verifies the instances structurally, not by hash.
- **Both variable axes must be pinned.** Pinning `wght` alone leaves a
  partial variable font (`fvar` still present); the script now pins
  `wght` + `wdth=100` and rejects any output that still carries `fvar`.

Generated files (SHA-256, recorded at build time):

| File | Bytes | SHA-256 |
|---|---|---|
| `Noto Sans Regular/0-255.pbf` | 76,021 | `2757734aeb8e3c64f333e373096c595084441dbd72c6b6cc8d2b4f8f80aeca90` |
| `Noto Sans Regular/256-511.pbf` | 127,731 | `5f0cc3b1747aa129c196a40f9129a83636709768550b1c4a0eccb1c41115f71e` |
| `Noto Sans Regular/512-767.pbf` | 94,733 | `b1de6b5eb76b16ad65d5fbbba517ed293fa66ed80a7fc99433a9f52093b3320e` |
| `Noto Sans Regular/768-1023.pbf` | 69,819 | `1b1ac206772c81c846409c82fbcfad18806e429ebe6671bddf2f18bee0c3cb1c` |
| `Noto Sans Bold/0-255.pbf` | 80,219 | `6689b6ad897ee5bfda524cce00ca3fa0be9d3a096a580db177fb6e91f495f903` |
| `Noto Sans Bold/256-511.pbf` | 134,220 | `3c89334d6802287beff627b47970daedf7932d7ee69432d6f78ea5ebbe24cdd6` |
| `Noto Sans Bold/512-767.pbf` | 100,243 | `07b10fbca9c01dfb640ad122aa9640f84bb0a7690300213bf31b90bd8d666d82` |
| `Noto Sans Bold/768-1023.pbf` | 74,389 | `c9dbfecd3517d0405a44a61a4b58c2eacf0986f056d68b524d8e0dc835b934c8` |

## CI-gate half — SPEC ONLY (laptop step, not this PR)

The CI gate is a workflow edit and the token cannot touch
`.github/workflows/*`, so the gate ships here as a spec, not as code.
The laptop applies this exact diff to `.github/workflows/ci.yml`,
inserting a step after "Validate QA receipts and emitter tests":

```diff
       - name: Validate QA receipts and emitter tests
         run: |
           python3 -m unittest discover -s scripts/qa -p "test_*.py"
           python3 scripts/qa/emit_qa_run.py --validate docs/qa/runs
+
+      - name: Gate glyph fontstack (Geo D14)
+        run: |
+          for font in "Noto Sans Regular" "Noto Sans Bold"; do
+            for range in 0-255 256-511 512-767 768-1023; do
+              f="app/src/main/assets/glyphs/$font/$range.pbf"
+              [ -s "$f" ] || { echo "missing or empty glyph file: $f" >&2; exit 1; }
+            done
+          done
+          echo "glyph fontstack OK: 8 .pbf files present and non-empty"
```

The check fails the run if `app/src/main/assets/glyphs/` contains only
`.keep` stubs (zero `.pbf` files) or is missing any of the 8 expected
`.pbf` files, or if any expected file is zero-byte. It is a Pack 9 §4
check: the gate, not the generator, is what stops a stub-only fontstack
from reaching master.
