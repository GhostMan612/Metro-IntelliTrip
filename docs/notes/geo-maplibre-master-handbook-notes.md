> Provenance: working notes for the Geo/MapLibre/MBTiles masterbook v1.2 (placed as docs/handbooks/geospatial_maplibre_mbtiles_complete_10pack_masterbook_v1.2.pdf, PR #56); written on the VM, placed in-repo 7 Dec 2026 (closeout); content below this line unchanged.

# Geospatial, MapLibre & MBTiles Master Handbook — Cheat-Sheet Notes (all 10 packs)

**Source:** `~/workspace/user/files/geo_maplibre_complete_masterbook_1_tgua.pdf`
(21 pages, A4, 1,689,429 bytes, Producer pypdf, **no Title/Author/date/version
metadata at all**). Physical page order in the file is **Pack 10 first (pp. 1–3),
then Pack 1 (pp. 4–5), Pack 2 (pp. 6–7), Pack 3 (pp. 8–9), Pack 4 (pp. 10–11),
Pack 5 (pp. 12–13), Pack 6 (pp. 14–15), Pack 7 (pp. 16–17), Pack 8 (pp. 18–19),
Pack 9 (pp. 20–21)** — the notes below follow logical pack order, not file order.
**Absorbed:** 2026-12-05. Geospatial / MapLibre / offline-tiles reference, 10 packs.
**v1.1 absorbed:** 2026-12-05. Source
`~/workspace/user/files/geo_maplibre_mbtiles_complete_masterbook_v1_1.pdf`
(21 pages, A4, 1,697,179 bytes, Producer pypdf, SHA-256 `cc05fbbba6d2e654…`).
Real Title/Author metadata this time: Title "Geospatial, MapLibre & MBTiles —
Complete 10-Pack Masterbook (v1.1 Patched: Heading-Up Throttle & PBF Glyphs)",
Author "Sovereign Engineering Masterbook Series". Still no date, still no
dependency versions pinned. See "Changelog — v1 → v1.1" below: same 21 pages,
same structure, exactly two content change sites.
**v1.2 absorbed:** 2026-12-06. Source
`~/workspace/user/files/geo_maplibre_complete_masterbook_v1_2_17_ktwb.pdf`
(21 pages, A4, 1,698,184 bytes, Producer pypdf). Real Title/Author metadata:
Title "Geospatial, MapLibre & MBTiles — Complete 10-Pack Masterbook (v1.2
Patched: Heading-Up & PBF Glyph CLI)", Author "Sovereign Engineering
Masterbook Series". Still no date, still no dependency versions pinned. See
"Changelog — v1.1 → v1.2" below: same 21 pages, same structure, exactly ONE
content change site (Pack 8 §2).
**Date/version:** **none printed** anywhere in the set. No MapLibre version, no
tippecanoe/GDAL/PMTiles version, no Android API level, no dependency coordinates.
Era anchors from content only: none — the material is version-agnostic by design
(EPSG codes, RFC 7946, TMS, MBTiles spec), which is also why nothing in it is
obviously stale. Cite it as "undated, version-agnostic".
**How to use:** handbook content first, then a `→ Glenn` line where it touches his
actual code. "Call it by name" = the exact term/call to use in code and in prompts
to coding agents.
**Layout note:** `pdftotext -layout` extraction is mostly clean. Minor scrambling
only: Pack 10's decoder splits across pp. 1–2, Pack 3 §2's style-JSON example
wraps mid-token across lines, Pack 1 §1's three-column diagram interleaves. Nothing
was unrecoverable from text alone, so no visual re-read was needed. Code blocks
below are the reconstructed forms.

---

## Changelog — 4-pack → 10-pack (this rewrite)

- **Before:** `~/workspace/research_notes/geo-maplibre-master-handbook-notes.md`,
  **750 lines**, covering the 4-pack (set #16, source
  `geo_maplibre_master_handbook_3_qzxe.pdf`, 9 pp). **After:** this file, **2,029
  lines**.
- **Packs 1–3 REPRODUCED VERBATIM.** The 10-pack reprints the 4-pack's Packs 1–3
  word-for-word — same tables, same code blocks, same Saint Paul example, same
  "no spaces after commas" KML rule. The footers still read "Pack n of 4". The
  Pack 1–3 sections below are carried over from the 4-pack notes unchanged,
  except for added cross-references to the new packs. Every correction recorded
  against the 4-pack still holds; none was fixed by the reprint.
- **Packs 4–9 NEW** (each 2 pp): Pack 4 Android & Compose Lifecycle; Pack 5
  Offline Packs, Tile Storage & Local Tile Servers; Pack 6 Terrain-RGB,
  Contours & 3D; Pack 7 R*Tree, Geofencing & Math; Pack 8 Clusters, Sprites &
  Providers (OSM, CARTO, Esri); Pack 9 Field GPS, Compass, Provider ETL & GIS
  CI Gates.
- **Pack 10 REVISED gallery** (3 pp, was Pack 4's 2 pp): 4 production
  architectures (was 4 wireframe cards), a **24-row strict-superset decoder**
  (all 13 original rows preserved + 11 new — verified row-by-row, unlike the
  Graphics book's decoder regression), 3 prompt templates (Templates 1
  unchanged, 2 and 3 rewritten), and a **revised Top 8 Golden Rules** — rules
  1–5 retained (3 and 5 slightly extended), rules 6–8 REPLACED (Overzoom,
  Haversine, Airplane Mode drop out of the Top 8; new: never lossy-compress
  DEMs, respect provider licenses, gate offline URLs in CI). The dropped rules
  survive elsewhere in the book (decoder row 2, Pack 5 §4, Blueprint A) — this
  is a re-prioritization, not a deletion. The 4-pack's Top 8 is retained in
  §10.6 for reference.
- **New project in scope: HuntingDog.** The 4-pack notes covered Atlas,
  IndiOSINT, and Pathfinder only. HuntingDog (`~/workspace/repos/HuntingDog`,
  main `631fa79`) is the second MapLibre app in the family — and its
  `NativeMapCanvas.kt` is the in-house reference implementation of the book's
  Pack 4. It is now a first-class consumer in the per-project table.
- **Pathfinder correction, restated:** NO MapLibre integration exists in
  Pathfinder God — re-verified 5 Dec 2026 (zero `maplibre` hits, zero
  `mbtiles`/`GeoJson` hits repo-wide). The GM map is a non-georeferenced
  fantasy grid. The 4-pack notes' Pathfinder rows are aspirational only; do not
  file geo findings against Pathfinder.

---

## Changelog — v1 → v1.1 (5 Dec 2026, Wave 4 revision #9)

**Source:** `~/workspace/user/files/geo_maplibre_mbtiles_complete_masterbook_v1_1.pdf`
(1,697,179 bytes, SHA-256 `cc05fbbba6d2e654…`, 21 pages A4, Producer pypdf).
Title metadata: "Geospatial, MapLibre & MBTiles — Complete 10-Pack Masterbook
(v1.1 Patched: Heading-Up Throttle & PBF Glyphs)", Author "Sovereign
Engineering Masterbook Series". No date printed; no dependency versions pinned.

**Page-count verdict — NOT an expanded edition, NOT a patch appendix.** The
Drive viewer shows 21 pages, which looks like growth against the other
10-packs' 12 pages — but v1 was ALREADY 21 pages (1,689,429 bytes). v1.1 is
the same 21 pages, same physical order (Pack 10 first, 3 pp; Packs 1–9, 2 pp
each), same 24-row decoder, same Top 8 Golden Rules, same templates. The file
grew by only 7,750 bytes (+0.46%). This is a **full revised book with two
patches applied in place**, exactly as the subtitle names them. The two matrix
gaps from batch C that this revision closes are both MEDIUM: (6) Atlas C15
heading-up throttle and (7) the PBF glyph pipeline.

### The two change sites — and only the two

Verified by full-text read of the v1.1 extraction against the v1 notes,
pack by pack, plus token counts (`deadband` 1, `Low-pass` 1, `fontnik` 1,
`Meshtastic` 0, `V5` 0, `addLayerBelow` 0). Packs 1–3 are still reproduced
verbatim with "Pack n of 4" footers. Packs 5, 6, 7, 9, 10 are unchanged in
substance. No new decoder rows, no Golden Rule changes, no template changes.

| # | Site | What changed | Verdict |
|---|---|---|---|
| 1 | Pack 4 §4.4, "Camera Control & Recomposition Anti-Patterns" table — NEW row | "Heading-up camera — Low-pass smooth + ≥3° deadband; throttle easeCamera() ≤5 Hz (200 ms)" vs anti-pattern "Calling easeCamera() on every 60 Hz compass tick (janks GPU)" | **FIXED (v1 correction 26)** — the book now prescribes a deadband/throttle rule, with caveats below |
| 2 | Pack 8 §2, "SDF Sprites, Heatmaps & Expression Mastery" intro — extended sentence | "…and pre-build offline font glyphs (glyphs/{fontstack}/{range}.pbf 256-codepoint blocks) via fontnik / build-glyphs from TTF/OTF bundled in assets/ so labels never vanish offline." | **FIXED (v1 correction 29)** — the glyph pipeline is now named, with caveats below |

### Site 1 detail — heading-up throttle (closes v1 correction 26, closes matrix gap #6)

- **What v1 said:** nothing. Correction 26 recorded "No deadband/throttle rule
  for heading-up rotation anywhere in the book. Atlas C15 (unthrottled rotation
  at sensor rate, `SENSOR_DELAY_UI`, every event → `rotateMap` → `moveCamera`)
  is unaddressed by Packs 4 and 9 alike."
- **What v1.1 prescribes:** low-pass smoothing + **≥3° deadband** + throttle
  `easeCamera()` to **≤5 Hz (200 ms)**.
- **Re-verified against current Atlas code 5 Dec 2026** (local clone, head
  `41f8f10`; `git diff ec1b005..HEAD -- apps/.../java/` is empty, so the
  heading code is identical to main `ec1b005`): `AndroidHeadingSource.kt:86`
  still registers `SENSOR_DELAY_UI` with zero filtering, and
  `AtlasMap.kt:1042–1052` still calls `rotateMap(map, -degrees)` on every
  heading event; grep for `deadband|throttle|lastBearing|lastHeading` across
  `AtlasMap.kt` and `AndroidHeadingSource.kt` returns nothing. C15 is still
  live in code — the book now gives the fix shape, the code still needs it.
- **Three caveats on the book's numbers:**
  1. **The numbers differ from the audit's suggested fix.** The Atlas audit's
     C15 suggestion was ~0.5–1° deadband, ~10 Hz throttle. The book prescribes
     ≥3° and ≤5 Hz — more aggressive on both axes. A 3° deadband means the map
     will not rotate for heading changes under 3° (visible stepping on slow
     turns); 5 Hz is fine for smoothness. Which pair to implement is a Glenn
     decision (D11).
  2. **"60 Hz compass tick" is imprecise.** `SENSOR_DELAY_UI` delivers at
     roughly UI rate (~16 Hz max, typically slower), not 60 Hz. The anti-pattern
     itself is real (a camera call on every sensor event), but the rate is
     overstated for the delay Atlas actually uses; 60 Hz would describe
     `SENSOR_DELAY_FASTEST`/`GAME`, not `SENSOR_DELAY_UI`.
  3. **The book names `easeCamera()`; Atlas calls `moveCamera()`.**
     `rotateMap` (`MapStyleSync.kt:125`) uses `map.moveCamera(
     CameraUpdateFactory.bearingTo(...))` — instant, no animation. The
     deadband/throttle rule applies identically to either call, but do not paste
     the book's `easeCamera` form as the Atlas fix without noting the call-site
     difference. The book gives a table row, not a code snippet — the low-pass
     itself is still yours to write (Pack 9 §2's circular-smoothing row —
     wrap angles on the unit circle, `atan2(sin, cos)` before EMA — is the
     smoothing half; Pack 4 v1.1 is the deadband/throttle half).
- **Pack 9 §2 is unchanged** — the throttle lives in Pack 4 §4.4 only, not in
  the compass section. The notes' §9.2 and "Pack 9 gaps" text below have been
  corrected to say so.

### Site 2 detail — PBF glyph pipeline (closes v1 correction 29, closes matrix gap #7)

- **What v1 said:** nothing. Correction 29 recorded "The glyph half of B6/C2
  still has no pipeline in any book. Pack 8's `spreet --sdf` closes the sprite
  half. SDF PBF glyph generation (font-maker / SDF font tools) is named only by
  the ecosystem, not by this book."
- **What v1.1 names:** `fontnik` / `build-glyphs`, `glyphs/{fontstack}/
  {range}.pbf`, 256-codepoint blocks, TTF/OTF input bundled in `assets/`.
- **Verified real (web, 5 Dec 2026):** mapbox/node-fontnik — `build-glyphs
  <fontstack path> <output dir>` CLI, processes the font stack in 256-character
  chunks (Unicode 0–65535) and writes `{start}-{end}.pbf` files
  (`0-255.pbf`, `256-511.pbf`, …). The book's "256-codepoint blocks" and
  `glyphs/{fontstack}/{range}.pbf` path shape match the real tool exactly.
  node-fontnik is a native Node module (C++ via NAPI) — this is a **build-time
  PC job**, not on-device work. No version is pinned in the book (node-fontnik
  0.7.7 is current per its docs).
- **Four caveats:**
  1. The book names the tools but prints **no command line** — no
     `build-glyphs` invocation, no fontstack naming, no which-ranges guidance.
     A minimal offline build generates only the ranges the style needs (e.g.
     `0-255` Latin), not all 256 files; the book doesn't say that.
  2. The CI gate (Pack 9 §4) **still does not assert that `asset://` glyph
     paths resolve to real files** — correction 23 stands. Naming the pipeline
     does not close the gate gap; the gate still needs the three extensions.
  3. **The glyph directories are still empty in code** — re-verified 5 Dec
     2026: `apps/atlas-android/app/src/main/assets/glyphs/` and `sprites/`
     contain only `.keep` files. The book now tells you how to fill the glyph
     one; nothing has filled it yet.
  4. `spreet --sdf` (sprite half) is unchanged and still verified real
     (flother/spreet 0.14.0).
- **The "font-maker" name from v1 correction 29 is superseded** — the book
  names fontnik, which is the correct tool; do not go looking for a tool
  called font-maker.

### What v1.1 did NOT fix (re-verified by grep on the v1.1 text)

- **Meshtastic — STILL WRONG (correction 2).** Zero `meshtastic` hits in the
  whole v1.1 text. Atlas issue #16 remains the real distribution blocker and
  is still unmentioned. Golden Rule 7 / Pack 8 provider licensing is still the
  closest the book gets. (Note: the Mesh v1.1 book IS the first in the program
  to name Meshtastic's GPLv3 — but that is a different book; this one still
  doesn't.)
- **Double `onDestroy()` — STILL PRINTED (correction 19).** Pack 4 §1 still
  calls `mapView.onDestroy()` in the ON_DESTROY branch AND in `onDispose`.
  Copy HuntingDog's `NativeMapCanvas.kt`, not the book's snippet.
- **Unverified `padding(0.0, 0.0, 0.0, …)` — STILL PRINTED (correction 18).**
  Pack 4 §3 still prints the four-double form; the SDK exposes
  `padding(double[])`. Confirm against 13.3.1 first.
- **KML "no spaces after commas" — STILL PRINTED (correction 3).** Pack 1 is
  verbatim; the shipped parser stays more lenient, correctly. No V5 file is
  mentioned anywhere (0 hits) — the V5 filename error is NOT reintroduced.
- **"Stale tag" — no such item exists in the Geo set.** Grep of the v1 notes
  finds no "stale tag" correction; that lesson belongs to another book. Nothing
  to check here.
- **No date / no versions — PARTIALLY ADDRESSED (correction 1).** v1.1 now
  carries real Title/Author metadata naming the patch, but still no date and
  still no MapLibre/tippecanoe/GDAL/PMTiles versions pinned anywhere.
- **Everything else in corrections 1–31 stands as written** — G2's third
  directory, the MIME inconsistency, the Terrarium co-equal presentation, the
  sketch-not-drop-in helpers, the insufficient CI gate, the unsourced "40%
  battery" and budget numbers, the R*Tree/Room assumption, the clustering tap
  contract, the acceptFix/geofence coupling. None of those sections changed.

### Decisions added (D11–D13)

- **D11 (Atlas C15 throttle numbers):** book's ≥3° deadband + ≤5 Hz vs the
  audit's ~0.5–1° + ~10 Hz. Which pair? The book's is more aggressive; the
  audit's preserves smoother slow-turn tracking at the cost of more camera
  calls. Glenn's call; device-verified on the Moto G either way. Note also
  `moveCamera` (Atlas's actual call) vs the book's `easeCamera`.
- **D12 (glyph pipeline adoption):** adopt `fontnik`/`build-glyphs` as the
  build-time glyph job? Which fontstack (which font, which weights), which
  ranges (Latin-only `0-255` or wider), where the job lives (PC script/CI),
  and extend the Pack 9 §4 CI gate to assert every `asset://` glyph/sprite
  path in `offline_style.json` resolves (correction 23's first extension —
  now the highest-value gate addition, since the pipeline to fill the
  directories finally exists).
- **D13 (audit lens):** **recommend a DELTA track, not a full re-audit.**
  The book changed in exactly two sites, both already mapped to live audit
  findings (C15, B6/C2-glyph-half). A full deep-audit restart would re-read
  19 unchanged pages and re-file the 31 standing corrections. The delta track
  is: (a) verify the throttle prescription against the heading path and file
  the C15 fix plan with D11's numbers; (b) verify the glyph pipeline
  end-to-end (build-glyphs run → `assets/glyphs/` → style reference → CI
  assertion) and file the B6/C2-glyph-half fix plan with D12's choices; (c)
  re-confirm the still-wrong items (Meshtastic 0 hits, double-onDestroy,
  padding form) are unchanged so the next full audit inherits them correctly.

### Placements (for the placement step)

- **Update in place:** Atlas **PR #18** (Geo/MapLibre 10-pack), HuntingDog
  **PR #7** (Geo/MapLibre 10-pack, head `3e57167` at placement), IndiOSINT
  **PR #53** (Geo/MapLibre 10-pack, head `a9a2503` at placement) — swap the
  PDF, append a "v1.1 (5 Dec 2026) — Patched" README section, retitle
  "… (v1.1 Patched)". All still open drafts; Glenn sole merge authority.
- **No Pathfinder placement** — Pathfinder got a short load only for v1 (no
  MapLibre integration, no Geo PR) and v1.1 changes nothing there.
- **Council overlay:** local copy under `docs/handbooks/` with a README entry,
  per the established pattern.

---

## Changelog — v1.1 → v1.2 (6 Dec 2026, Wave 5 Part 1 revision)

**Source:** `~/workspace/user/files/geo_maplibre_complete_masterbook_v1_2_17_ktwb.pdf`
(1,698,184 bytes, SHA-256 `6f2849c67cee2fc56751ffc32c257c2f86ab6991ac64f35066a00ab453f5beed`,
21 pages A4, Producer pypdf). Title metadata: "Geospatial, MapLibre & MBTiles — Complete 10-Pack Masterbook (v1.2 Patched: Heading-Up & PBF Glyph CLI)", Author "Sovereign Engineering Masterbook Series". No date
printed; no dependency versions pinned.

**Page-count verdict — NOT an expanded edition, NOT a patch appendix.** Same
21 pages, same physical order (Pack 10 first, 3 pp; Packs 1–9, 2 pp each),
same 24-row decoder, same Top 8 Golden Rules, same templates. The file grew
by only 1,005 bytes (+0.06%). This is a **full revised book with one patch
applied in place**, exactly as the subtitle names it: the PBF glyph paragraph
now prints the CLI.

### The one change site — and only the one

Verified by mechanical diff of the `pdftotext -layout` extractions of v1.1
(`geo_maplibre_mbtiles_v11_raw.txt`, 867 lines) and v1.2
(`geo-maplibre-v1.2-raw.txt`, 867 lines): a single hunk, lines 737–739, Pack 8
§2. Every other line is byte-identical. (The two v1.1 files in
`~/workspace/user/files/` — `geo_maplibre_complete_masterbook_v1_1_11_1ybt.pdf`
and `geo_maplibre_mbtiles_complete_masterbook_v1_1.pdf` — are byte-identical,
same MD5 `2687266aea6524c9666a2bac565c141d`, so the v1.1 extraction is a valid
baseline.) Packs 1–7, 9, 10 are unchanged in substance. No new decoder rows,
no Golden Rule changes, no template changes.

| # | Site | What changed | Verdict |
|---|---|---|---|
| 1 | Pack 8 §2, "SDF Sprites, Heatmaps & Expression Mastery" intro — rewritten paragraph | v1.1: "Compile SVG icons into SDF sprites with `spreet --sdf` (recolorable via `icon-color`) and pre-build offline font glyphs (`glyphs/{fontstack}/{range}.pbf` 256-codepoint blocks) via `fontnik` / `build-glyphs` from TTF/OTF bundled in `assets/` so labels never vanish offline." → v1.2: "Compile SDF sprites with `spreet --sdf` and build offline glyphs via `npx build-glyphs Font.ttf assets/glyphs/Font/` (emitting `0-255.pbf` … `65280-65535.pbf`). Assert in CI that `style.json` glyphs resolves to real `.pbf` files (not empty `.keep` stubs)." | **Closes two of the four v1.1 Site-2 caveats** (command line printed; CI assertion prescribed) — details below |

### Site 1 detail — the glyph CLI (advances v1 correction 29 / matrix gap #7)

- **What v1.2 adds over v1.1, piece by piece:**
  1. **The command line (v1.1 caveat 1 — FIXED).** `npx build-glyphs Font.ttf
     assets/glyphs/Font/` — input font, output directory, both concrete.
     `Font.ttf` is the input arg; `assets/glyphs/Font/` is the output dir, with
     `Font` as the fontstack directory. This replaces v1.1's template form
     (`glyphs/{fontstack}/{range}.pbf`, "TTF/OTF bundled in `assets/`").
  2. **The concrete output (same caveat — FIXED).** `0-255.pbf` …
     `65280-65535.pbf` — 256 files of 256 codepoints covering Unicode 0–65535.
     The v1.1 phrase "256-codepoint blocks" is gone, but the structure it
     described is now expressed as the actual filenames. Matches the real
     tool (mapbox/node-fontnik `build-glyphs`, verified 5 Dec 2026).
  3. **The CI assertion (v1.1 caveat 2 — PARTIALLY FIXED).** "Assert in CI
     that `style.json` glyphs resolves to real `.pbf` files (not empty `.keep`
     stubs)." The book now *prescribes* the assertion — but the Pack 9 §4
     gate code itself is **unchanged**: it still only asserts no `http` leaks
     in `style.json` sprite/glyphs, metadata keys, and tile count. Correction
     23's first extension still needs to be *written into the gate*; the book
     gives the rule, not the code. The ".keep stubs" wording is a direct nod
     to the Atlas repo state (`assets/glyphs/.keep`, `assets/sprites/.keep`) —
     the book now names the exact stub the assertion must reject.
  4. **The tool name drops out (new minor, C33).** The word `fontnik`
     appears **zero times** in v1.2 (1 hit in v1.1). The tool is now invoked
     only by its CLI name, `build-glyphs` — which *is* fontnik's CLI
     (mapbox/node-fontnik), so the pipeline identity is unchanged, but a
     reader searching the book for the tool by name will not find it.
- **Still open from the v1.1 caveats:**
  - **No version pinned (v1.1 caveat, still open — new correction C32).**
    `npx build-glyphs` with no `@version` resolves latest at run time, so the
    build is not reproducible and a future fontnik major could change CLI
    behavior. Pin it (lockfile or an explicit version specifier) before the
    glyph job lands in CI. node-fontnik 0.7.7 is current per its docs.
  - **The glyph directories are still empty in code** — re-verified 6 Dec
    2026 against Atlas main `ec1b005` (local clone): `apps/atlas-android/app/
    src/main/assets/glyphs/` and `sprites/` contain only `.keep` files. The
    book now prints the command and the assertion; nothing has run either
    yet.
  - **Which ranges to ship (D12, still open).** The printed command emits
    *all* 256 ranges; the v1.1 caveat noted a minimal offline build generates
    only the ranges the style needs (e.g. `0-255` Latin). The book now
    implicitly answers "all of them" — the maximal choice, not the minimal
    one. D12's ranges question stands.
- **Repo side re-verified 6 Dec 2026 (Atlas main `ec1b005`):** C15 still live
  in code — `AndroidHeadingSource.kt` still registers `SENSOR_DELAY_UI`
  with zero filtering, and `AtlasMap.kt:1042–1052` still calls `rotateMap(map,
  -degrees)` on every heading event (no deadband, no throttle, no low-pass).
  v1.2 changes nothing on the heading side.

### What v1.2 did NOT fix (re-verified by grep on the v1.2 text)

- **Meshtastic — STILL WRONG (correction 2).** Zero `meshtastic` hits in the
  whole v1.2 text. Atlas issue #16 remains the real distribution blocker and
  is still unmentioned. (The Mesh v1.1 book is still the only book in the
  program that names Meshtastic's GPLv3.)
- **Double `onDestroy()` — STILL PRINTED (correction 19).** Pack 4 §1 still
  calls `mapView.onDestroy()` in the ON_DESTROY branch AND in `onDispose`.
  Copy HuntingDog's `NativeMapCanvas.kt`, not the book's snippet.
- **Unverified `padding(0.0, 0.0, 0.0, …)` — STILL PRINTED (correction 18).**
  Pack 4 §3 still prints the four-double form; the SDK exposes
  `padding(double[])`. Confirm against 13.3.1 first.
- **KML "no spaces after commas" — STILL PRINTED (correction 3).** Pack 1 is
  verbatim; the shipped parser stays more lenient, correctly. No V5 file is
  mentioned anywhere (0 hits) — the V5 filename error is NOT reintroduced.
- **"60 Hz compass tick" — STILL PRINTED.** Pack 4 §4.4's anti-pattern still
  says "Calling `easeCamera()` on every 60 Hz compass tick"; the rate is
  still overstated for `SENSOR_DELAY_UI` (~16 Hz max). D11's numbers question
  (book's ≥3° / ≤5 Hz vs the audit's ~0.5–1° / ~10 Hz) is unchanged, as is
  the `easeCamera()` vs Atlas's actual `moveCamera()` call-site difference.
- **No date / no versions — STILL UNADDRESSED (correction 1).** v1.2 carries
  real Title/Author metadata naming the patch, but still no date and still no
  MapLibre/tippecanoe/GDAL/PMTiles versions pinned anywhere — and the one new
  command it prints (`npx build-glyphs`) is itself unpinned (C32).
- **Everything else in corrections 1–31 stands as written** — same as v1.1;
  none of those sections changed.

### New corrections (v1.2)

- **C32 (minor, NEW): `npx build-glyphs` with no version pin.** Bare `npx`
  resolves the latest published version at run time. The glyph build is not
  reproducible as printed, and a future fontnik major could change CLI
  behavior or output layout. Pin the version (lockfile or explicit specifier)
  when the job lands in CI; do not copy the bare `npx` form into a CI script.
- **C33 (minor, NEW): the tool name `fontnik` no longer appears.** v1.1
  named it once; v1.2 invokes only `build-glyphs`. The command is correct
  (it is fontnik's CLI), but the book no longer gives a reader the
  project name to search for docs, issues, or the version to pin (see C32).
  Keep "fontnik (mapbox/node-fontnik)" as the tool name in the notes and in
  any work order.

### Decisions added (D14–D15)

- **D14 (glyph CLI adoption — extends D12):** adopt the printed `npx
  build-glyphs Font.ttf assets/glyphs/Font/` command as the build-time glyph
  job? Pin the version first (C32)? Which ranges to ship — all 256 as the
  printed command emits, or Latin-only `0-255`? Which fontstack (which font,
  which weights)? Where the job lives (PC script/CI)? And now the concrete
  follow-on the book prescribes: **write the Pack 9 §4 gate extension**
  (assert `style.json` glyphs resolves to real `.pbf` files, rejecting
  `.keep` stubs) — the book gives the rule, the gate code still needs
  writing. D12's fontstack/ranges/job-location questions are unchanged.
- **D15 (audit lens):** **recommend a DELTA track, not a full re-audit.**
  The book changed in exactly one site — a 3-line paragraph in Pack 8 §2 —
  and it closes two v1.1 caveats (command line printed; CI assertion
  prescribed) while the Pack 9 §4 gate code still needs the assertion
  written. A full deep-audit restart would re-read 20 unchanged pages and
  re-file the 31 standing corrections. The delta track is: (a) run the
  `npx build-glyphs` command end-to-end (`Font.ttf` →
  `assets/glyphs/Font/` → style reference → CI assertion) and file the
  B6/C2-glyph-half fix plan with D14's choices (version pin, ranges,
  fontstack, gate extension); (b) re-confirm the still-wrong items
  (Meshtastic 0 hits, double-onDestroy, padding form, KML rule, "60 Hz
  tick") are unchanged so the next full audit inherits them correctly.

### Placements (for the placement step)

- **Update in place:** Atlas **PR #18** (Geo/MapLibre 10-pack), HuntingDog
  **PR #7** (Geo/MapLibre 10-pack), IndiOSINT **PR #53** (Geo/MapLibre
  10-pack) — swap the PDF, append a "v1.2 (6 Dec 2026) — Patched" README
  section, retitle "… (v1.2 Patched)". All still open drafts; Glenn sole
  merge authority.
- **No Pathfinder placement** — Pathfinder got a short load only for v1 (no
  MapLibre integration, no Geo PR) and v1.2 changes nothing there.
- **Council overlay:** local copy under `docs/handbooks/` with a README entry,
  per the established pattern (Geo v1.1 is already in the overlay).

The whole set runs on one split, and it is exactly Glenn's atlas split:

| Layer | Format | Role in this handbook | Glenn's atlas |
|---|---|---|---|
| **Basemap** | **`.mbtiles` / `.pmtiles`** (vector MVT or raster) | Pre-tiled once on PC, shipped as one file, rendered by MapLibre from SQLite / Range requests. Static, zoom-pyramid, TMS-flipped. | The `.mbtiles` side of the atlas: the offline basemap |
| **Overlay** | **`.kml` / `.kmz` / `.gpx`** (exchange) → **`GeoJSON`** (runtime) | KML/GPX are the import/export formats (drone, recon, handheld GPS). On load they become GeoJSON, which is the live in-memory overlay state MapLibre mutates. | The `.kml` side of the atlas: the overlay layer — and the active KML-parser-fix goal |
| **Runtime state** | **`GeoJSON`** (`FeatureCollection`) | What `GeoJSONSource` holds and `setGeoJson()` mutates in place. Never rebuild layers per GPS tick. | Parsed KML placemarks rendered as a GeoJSON overlay on top of the MBTiles basemap |

**Do not blur the two layers.** Tiles are built once, offline, on a PC
(`ogr2ogr` → `tippecanoe` → `.mbtiles`); overlays are parsed at runtime on the
phone (KML → GeoJSON → `GeoJSONSource`). Every section below keeps that split
exact. Anything in these notes that seems to contradict the atlas setup is flagged
in §"Corrections, gaps & caveats" — the biggest one is still §8: the handbook never
mentions Meshtastic licensing, which is the actual blocker before any Atlas
SDK/APK distribution. Pack 5 now adds a second licensing-adjacent rule (provider
attribution, Golden Rule 7) — it does not touch Meshtastic either.

**Cross-references (do not repeat here):** Kotlin/Android language, lifecycle,
Room, Hilt, WorkManager, Gradle/NDK/R8/ADB → the
[Kotlin & Android notes](kotlin-android-master-handbook-notes.md). Python ETL,
CLI wrapping, SQLite practice → the Python API and SQL/SQLite notes. Sensors,
GNSS, CameraX, field math → the
[Android Sensors / GNSS / CameraX notes](android-sensors-gnss-camerax-master-handbook-notes.md)
(Pack 9's GPS/compass material overlaps it — see §"Relation to the other
handbooks"). This file adds only what is new here: MapLibre, KML/GPX/GeoJSON
parsing, MBTiles/vector tiles, projections, offline maps, terrain, spatial
indexing, clustering, providers. Where this handbook touches Room/SQLite it is
the MBTiles schema and the R*Tree virtual table only — the SQL/SQLite notes still
govern SQLite practice (WAL, migrations, `VACUUM INTO`, etc.), none of which
this set mentions.

---

## Pack map

| Pack | Title | What's inside |
|---|---|---|
| 1 | Coordinates, Projections, GeoJSON, KML & GPX | WGS84 vs Web Mercator, slippy Z/X/Y pyramid, the [lon, lat] vs (lat, lon) bug, GeoJSON vs KML/KMZ vs GPX vs GeoPackage, Haversine, 5-decimal precision |
| 2 | Offline Tiles: MBTiles, PMTiles, Vector (MVT) & GDAL | PC ETL pipeline (ogr2ogr → tippecanoe → archive), MBTiles SQLite schema + TMS Y-flip SQL, gzipped-PBF gotcha, MBTiles vs PMTiles vs MVT vs Terrain-RGB, CLI commands |
| 3 | MapLibre GL (Android & Web): Style JSON, Layers & Offline | Sources → Layers → GPU model, data-driven style expressions, layer-type table, `setGeoJson()` live-GPS rule, bundled offline glyphs/sprites, MapView lifecycle, `queryRenderedFeatures` |
| 4 | **NEW** Android & Compose Lifecycle | `AndroidView` + `LifecycleEventObserver`, `textureMode(true)` vs SurfaceView, camera padding, 48 dp touch box, `easeCamera` follow rules, style-readiness guard, `onLowMemory()` |
| 5 | **NEW** Offline Packs, Tile Storage & Local Tile Servers | 127.0.0.1 loopback tile server (TMS flip + gzip magic bytes + HTTP 204), storage comparison (MBTiles vs PMTiles vs OfflineManager), atomic pack install into `noBackupFilesDir`, disk budgets |
| 6 | **NEW** Terrain-RGB, Contours & 3D | Mapbox vs Terrarium RGB decode formulas, lossless-PNG rule, `gdal_contour` + tippecanoe contour pipeline, layer-stack order, `fill-extrusion`, line-of-sight / track profiles |
| 7 | **NEW** R*Tree, Geofencing & Math | SQLite `rtree` viewport/radius queries, ray-casting point-in-polygon, hysteresis geofence state machine, Douglas-Peucker, forward azimuth, destination point, antimeridian split |
| 8 | **NEW** Clusters, Sprites & Providers (OSM, CARTO, Esri) | Supercluster `withCluster(true)` + rollup properties, `spreet --sdf` SDF sprites, heatmap crossfade, `setFeatureState()`, provider table + license rules |
| 9 | **NEW** Field GPS, Compass, Provider ETL & GIS CI Gates | Canopy spike filter (accuracy ≤ 25 m, speed ≤ 55 m/s), `elapsedRealtimeNanos`, true-north fusion, battery tiers, OSM/Esri/CARTO ingestion commands, zero-device Python CI gate |
| 10 | **REVISED** Gallery, Superset Decoder & Index (capstone) | 4 production architectures, 24-row strict-superset decoder (13 original + 11 new), 3 prompt templates (1 unchanged, 2–3 rewritten), revised Top 8 Golden Rules, 10-pack master index |

---

## Pack 1 — Coordinates, Projections, GeoJSON, KML & GPX

*(Reproduced verbatim in the 10-pack — footer still reads "Pack 1 of 4". Carried
over from the 4-pack notes unchanged except for added cross-references to the
new packs.)*

### 1.1 Projections & the slippy tile pyramid (Z/X/Y)

GPS chips store spherical degrees in **WGS84 (EPSG:4326)**; interactive web/mobile
maps flatten the Earth onto square tiles in **Web Mercator (EPSG:3857)**.

| System | What it is | Numbers that matter |
|---|---|---|
| **WGS84 — EPSG:4326** | GPS degrees `(lon, lat)` | Store all raw data here. GeoJSON, KML, GPX, SQLite |
| **Web Mercator — EPSG:3857** | Projected meters `(X, Y)` | Render tiles here. MapLibre, OSM, Google Tiles. Latitude clamps at **±85.05°** |
| **Slippy tiles — Z/X/Y** | Zoom pyramid | **Z0 = 1 tile, Z1 = 4 tiles**, Z = 0..22. **Z14 ≈ 10 m/px** (trails) |

**Figure 1 rule (verbatim intent):** store raw data in EPSG:4326; render tiled maps
in EPSG:3857. MBTiles uses the TMS Y-flip: `y_tms = 2^z - 1 - y_xyz`
(equivalently `(1 << z) - 1 - y`).

→ **Glenn — Atlas first:** this is the atlas's coordinate contract in one table.
KML import arrives in 4326 degrees; the MBTiles basemap renders in 3857; the TMS
flip is the lookup rule in §2.2. HuntingDog second: tactical pins and breadcrumb
tracks are 4326 data rendered on the same pyramid (its default camera is
`LatLng(46.0, -94.5)` zoom 6.0 — central Minnesota). IndiOSINT third: CadNSDI
polygons and allotment geometry are 4326 data until tiled. Pathfinder: no
MapLibre integration exists — the GM's map is a non-georeferenced fantasy grid,
so this contract does not land anywhere in that repo; do not file it there.

### 1.2 Bug #1 — `[Longitude, Latitude]` vs `(Latitude, Longitude)`

The handbook's #1 geospatial bug, and the one that puts Saint Paul, MN in
Antarctica when you get it wrong:

| Order | Who uses it |
|---|---|
| **`[lon, lat]` (X, Y)** | GeoJSON, KML, MapLibre GL JS, PostGIS |
| **`(lat, lon)`** | Android `Location`, MapLibre Android `LatLng`, GPX, Google Maps |

The handbook's worked example is Glenn's own backyard: Saint Paul is
`[-93.09, 44.95]` in `[lon, lat]` — swap the pair and it plots in the ocean /
Antarctica.

→ **Glenn — Atlas, directly:** the atlas KML parser already gets this right —
`KmlStreamingParser.kt:632–639` splits each coordinate token on `,`, reads
`parts[0]` as `lon` and `parts[1]` as `lat`, and range-checks
`lon in -180..180, lat in -90..90` into `LngLat(lon, lat)`. The danger zone is
the *boundary* where parsed KML meets Android APIs: any handoff from a parsed
`LngLat(lon, lat)` into a MapLibre Android `LatLng` or Android `Location` must
swap to `(lat, lon)` at that exact call site, and nowhere else. The Atlas audit
verified: no axis-order bug anywhere in the repo (parser, sink, WKB/Shapefile
paths, GPX export all correct). HuntingDog: its `point(lat, lon)` helper builds
`[lon, lat]` GeoJSON from `(lat, lon)` args (`NativeMapCanvas.kt`, bottom of
file) — the swap lives in exactly one helper, which is the right shape. One
audit-found trap to keep in mind: the Atlas test helper `MapLibreFeatureSinkIdTest`
swaps coordinates itself (`Point.fromLngLat(44.9, -93.1)` passes latitude as
longitude) — a test-only instance of this exact bug. IndiOSINT: same swap at
the CadNSDI-polygon → MapLibre boundary.

### 1.3 Vector file formats: GeoJSON vs KML/KMZ vs GPX vs GeoPackage

| Format | Coord order | Best use & gotcha |
|---|---|---|
| **GeoJSON** | `[lon, lat, alt?]` | Web/MapLibre runtime overlays, APIs. Human-readable JSON; **heavy above ~20 MB** |
| **KML / KMZ** | `lon,lat,alt` | Google Earth, drone/hunting waypoints, field recon exports. `.kmz` is a zipped `doc.kml` + icons |
| **GPX** | `lat="..." lon="..."` (attributes) | Handheld GPS & trail watches: `<wpt>` waypoints, `<trk>` tracks with timestamps/elevation |
| **GeoPackage (.gpkg)** | Binary SQLite | Huge multi-layer offline vector + raster tables with **R-tree spatial indexes** |

→ **Glenn — Atlas first:** this table *is* the atlas's format policy. KML/KMZ is
the import format (the parser-fix goal), GeoJSON is the runtime overlay, MBTiles
(§2) is the basemap. GeoPackage is the format the handbook names that the atlas
does **not** currently accept — a candidate if a future overlay layer ever needs
multi-layer offline vectors with spatial indexing, not a current requirement.
Pack 7's R*Tree is the SQLite-side half of that same idea, applied to pins
rather than to a GeoPackage file. HuntingDog: pins/tracks are GeoJSON at runtime
(`vault-pins`, `vault-tracks` sources); its offline packs are MBTiles. IndiOSINT:
CadNSDI parcels arrive as GIS data (§2 pipeline), not as KML — don't force them
through the KML parser.

### 1.4 GeoJSON & KML Placemark side-by-side (copy-ready templates)

```json
// GeoJSON FeatureCollection (RFC 7946 — always WGS84 [lon, lat],
// counter-clockwise polygons)
{ "type": "FeatureCollection", "features": [{
    "type": "Feature",
    "geometry": { "type": "Point", "coordinates": [-93.0900, 44.9537] },
    "properties": { "name": "Base Camp", "elevation_m": 214 }
}]}
```

```xml
<!-- KML Placemark (notice lon,lat,alt with NO spaces after commas!) -->
<Placemark>
  <name>Base Camp</name>
  <Point><coordinates>-93.0900,44.9537,214</coordinates></Point>
</Placemark>
```

Note the handbook's worked coordinate `[-93.0900, 44.9537]` — Saint Paul again,
and the KML form carries altitude as the third value (`214`).

→ **Glenn — Atlas:** the KML template is the exact shape the streaming parser
must accept; the GeoJSON template is the exact shape parsed placemarks should be
converted into for the overlay source. **Contradiction flag (minor):** the
handbook insists on "NO spaces after commas" in KML coordinates, but the atlas
parser is *more lenient* than the handbook — `KmlStreamingParser.kt:632–639`
splits the raw text on whitespace first, then on `,`, then `trim()`s each part,
so `"-93.09, 44.95, 214"` parses fine. The handbook's strict rule is a
producer-side convention, not a parser requirement; do not "fix" the parser to
reject spaced coordinates. The Atlas audit re-verified this (correction 1) and
filed A18: the lenient behavior has no test pinning it — add one asserting
spaced coordinates parse. **Altitude caveat (audit A1):** the KML template
carries altitude as the third value and the GeoJSON template carries
`"elevation_m": 214`, but the shipped parser DISCARDS altitude
(`KmlStreamingParser.kt:629–652` reads only `parts[0]`/`parts[1]`;
`LngLat` has no altitude field) — elevation is destroyed on import. Pack 6's
Terrain-RGB decode is the other half of the elevation story (DEM-side), not a
fix for the parser half. IndiOSINT: the same GeoJSON template is the shape for
a single allotment pin (e.g. allotment 1331 — see §"Per-project application").

### 1.5 Haversine vs flat math · 5-decimal precision

- **Never use Euclidean `sqrt(dx² + dy²)` on lat/lon degrees.** Use **Haversine**
  (great-circle distance + initial bearing on a sphere) or Android
  `Location.distanceBetween(...)` for accurate meter distances and bearings.
- **5 decimal places ≈ 1.1 m.** Rounding coordinates to **5–6 decimals**
  (`44.95371`) gives sub-meter GPS accuracy while cutting GeoJSON/KML file sizes
  by **30%+**.

→ **Glenn — Atlas + IndiOSINT:** round exported KML/GeoJSON coordinates to 5–6
decimals (Template 1 in Pack 10 says the same). IndiOSINT: allotment-boundary
distances and bearings must use Haversine / `distanceBetween`, never flat degree
math — a 640-acre patent boundary measured in raw degrees is wrong by construction.
HuntingDog: breadcrumb tracks are 1 Hz GPS fixes; distance/pace stats must come
from the raw fixes (Pack 7 says the same: keep raw and simplified tracks
separate).

### 1.6 Call it by name — geospatial core vocab

| Term | Meaning |
|---|---|
| **EPSG:4326 (WGS84)** | Global GPS lat/lon degree standard |
| **EPSG:3857 (Web Mercator)** | Projected meter grid powering slippy web/mobile tiles |
| **TMS Y-Flip** | MBTiles flips Y origin to south: `(1 << z) - 1 - y` |
| **Bounding Box (BBOX)** | `[minLon, minLat, maxLon, maxLat]` spatial filter rectangle |
| **KMZ Archive** | Standard ZIP holding `doc.kml` plus embedded PNG markers |
| **Haversine Formula** | Great-circle distance & initial compass bearing on a sphere |

→ **Glenn:** BBOX `[minLon, minLat, maxLon, maxLat]` is the filter shape for
"show me allotments / placemarks in this viewport" in all three geo projects —
note it is lon-first, like GeoJSON, not lat-first. Pack 7's R*Tree query is the
indexed form of this same BBOX.

**Pack 1 gaps:** no `LineString`/`Polygon`/`MultiGeometry` parsing guidance beyond
the format table (the atlas parser's MultiGeometry handling is its own work —
see GOAL.md); no CRS other than 4326/3857 (no UTM, no state-plane — relevant if
CadNSDI ever arrives projected); no mention of GeoJSON `FeatureCollection`
winding order beyond "counter-clockwise polygons" in the code comment, with no
fix-up guidance if input violates it. The Atlas audit adds A8: polygon ring
validity is not enforced anywhere (no minimum ring size, no RFC 7946 winding
normalization — `KmlStreamingParser.kt:596–627`, `GeoJsonParser.kt:163–189`).

---

## Pack 2 — Offline Tiles: MBTiles, PMTiles, Vector (MVT) & GDAL

*(Reproduced verbatim in the 10-pack — footer still reads "Pack 2 of 4". Carried
over from the 4-pack notes, with audit cross-references added.)*

### 2.1 Offline tile build pipeline (Raw GIS → MapLibre)

Build vector tiles with Tippecanoe or raster/DEM tiles with GDAL **once on your
PC**, then ship a single archive to phones or static storage:

```
Raw GIS (GeoJSON, SHP, KML, GeoTIFF / DEM)
  → Tile Builder (tippecanoe for MVT · gdal_translate for raster/DEM)
  → Single Archive (.mbtiles SQLite · .pmtiles Range-request)
  → MapLibre (Android / Web — 100% offline ready)
```

→ **Glenn — Atlas first:** this pipeline is *build-time*, not on-device. The
atlas app consumes the `.mbtiles` output; it does not run tippecanoe. Any
"build a basemap" work belongs in a PC script/CI job, not in the APK. Pack 9 §3
now names the concrete builders for the OSM half (`tilemaker` / `planetiler`
from `.osm.pbf`) and the Esri half (`ogr2ogr` from `.gdb` / FeatureServer REST)
— Pack 2's pipeline diagram is the shape, Pack 9's commands are the invocations.
IndiOSINT second: CadNSDI parcel polygons go through exactly this pipeline to
become an offline allotment layer. HuntingDog third: its MN regional packs are
built the same way (its `OfflineMapPackManager` installs pre-built packs; it
does not build them on-device).

### 2.2 Inside an `.mbtiles` file (it's just SQLite!)

Every `.mbtiles` file is a standard SQLite 3 database with two tables:
**`metadata`** (`format`, `bounds`, `minzoom`/`maxzoom`, `json` layers) and
**`tiles`** (indexed by Z, X, and TMS-flipped Y). Copy-ready lookup — the exact
SQL for a slippy XYZ tile `(z, x, y_xyz)` inside any `.mbtiles` file:

```sql
-- Exact SQL lookup for Slippy XYZ tile (z, x, y_xyz) inside any .mbtiles file
SELECT tile_data FROM tiles
WHERE zoom_level = :z
  AND tile_column = :x
  AND tile_row    = ((1 << :z) - 1 - :y_xyz);   -- Mandatory TMS Y-flip!
```

**Vector MBTiles gotcha — PBF tiles are gzipped!** When serving `format = "pbf"`
tiles from MBTiles via a local HTTP/Android server, the BLOB in `tile_data` is
**already gzip-compressed**. Always return `Content-Type: application/x-protobuf`
and `Content-Encoding: gzip` — **do not double-gzip**.

→ **Glenn — Atlas, highest-value section in the set:** this SQL is the basemap
lookup. The TMS flip is mandatory on *every* SQLite lookup — forgetting it
renders the map upside-down (southern hemisphere mirrored), which looks like
corrupt data but is a one-line bug. The gzip gotcha is the #1 "blank/corrupt local
vector tiles" cause (Pack 10 decoder row 6 says the same): the Atlas audit
verified it live — `PackTileServer.kt:560–565` (`writeTile`) emits only
`Content-Type`/`Content-Length`/`Connection`, zero `Content-Encoding` hits
anywhere in the file, so every vector tile via the loopback server is
corrupt/blank (audit B1/C7). Pack 5 §1 now prints the corrected server snippet
(see §5.1) — it is the fix shape for B1. **MIME-type inconsistency, new in the
10-pack:** Pack 2 says `application/x-protobuf`; Pack 5's snippet says
`application/vnd.mapbox-vector-tile`; Atlas's `MbtilesCache` returns
`application/x-protobuf` (audit B8). Both are accepted by MapLibre in practice —
pick one and pin it; the P4 fix should use the MIME the cache already emits.
**Cross-ref:** MBTiles *is* SQLite — but this set says nothing about
WAL, migrations, `VACUUM INTO`, or Room integration beyond the decision table's
"easy SQL queries & Room integration" phrase. The SQL/SQLite notes still govern
all SQLite practice; do not treat this pack as a SQLite reference. And "Room
integration" is the handbook's claim, not a verified fact about the atlas — the
audit verified there is no Room in the tile path (raw `SQLiteDatabase` only).
**Metadata validation (audit B3/B13):** the handbook's Template 2 says "verify
`metadata` (`bounds`, `minzoom`, `maxzoom`, `format=pbf`) before it ships" —
Atlas validates none of it: `validateMbtiles` accepts only `format == "pbf"` or
DEM name + png/webp and silently rejects legitimate raster `format=png`/`jpg`
(`AndroidOfflineMapRepository.kt:70–102`); the scanner lists broken packs
(`MbtilesScanner.kt:74`). Pack 9 §4's CI gate is the build-time half of this
check (see §9.4).

### 2.3 Archive & tile format decision table

| Format | Backing tech | When to pick it |
|---|---|---|
| **MBTiles (`.mbtiles`)** | SQLite 3 file | Offline-first Android/iOS apps, local tile servers, easy SQL queries & Room integration |
| **PMTiles (`.pmtiles`)** | Hilbert-sorted blob | Host a 10 GB map on static S3/R2/Cloudflare with HTTP Range requests — zero backend server |
| **Vector Tiles (MVT)** | `.pbf` Protobuf | Roads, parcels, trails, labels: **10× smaller than raster**, crisp at any zoom, restyled dynamically |
| **Raster / Terrain-RGB** | `.webp` / `.png` | Satellite imagery (WebP) and 3D hillshade/elevation DEMs (RGB-encoded meter height) |

→ **Glenn — Atlas:** MBTiles is the pick — it is literally what the atlas
accepts. PMTiles is the *web-hosting* alternative (zero-server static hosting);
it is not an offline-Android format and buys the atlas nothing unless a map ever
needs sharing over static hosting. MVT (`.pbf`) is the *tile payload* inside a
vector `.mbtiles`, not a competing archive — don't confuse the two columns.
HuntingDog uses both archive forms at the URL level: its resource transform
passes through `mbtiles:///` and `pmtiles://file://` URLs
(`NativeMapCanvas.kt:68`) — PMTiles as a local file, not as a hosted archive.
IndiOSINT: allotment/parcel polygons are the textbook MVT case (10× smaller than
raster, restyled dynamically — e.g. recolour a tract by ownership status without
re-tiling). Pack 8's `setFeatureState()` is the runtime half of that recolouring.

### 2.4 Everyday GDAL, Tippecanoe & PMTiles commands (copy-ready)

```bash
# 1. Convert Shapefile or KML into clean WGS84 GeoJSON
ogr2ogr -f GeoJSON -t_srs EPSG:4326 trails.geojson public_lands.shp

# 2. Build compact vector MBTiles with automatic zoom-level simplification
tippecanoe -zg -o trails.mbtiles -l trails --drop-densest-as-needed trails.geojson

# 3. Convert MBTiles into a cloud-native PMTiles archive
pmtiles convert trails.mbtiles trails.pmtiles
```

Flags to know by name: `-f GeoJSON` (output format), `-t_srs EPSG:4326`
(reproject to WGS84), `-zg` (auto zoom levels), `-l <name>` (layer name),
`--drop-densest-as-needed` (thin dense areas first when simplifying).

→ **Glenn — Atlas + IndiOSINT:** command 1 is the normalizer for any KML/SHP
that enters the tile pipeline — reproject to 4326 *before* tiling, never after.
Command 2 is the basemap/parcel build; `-zg` + `--drop-densest-as-needed` is
what keeps a dense CadNSDI parcel layer tappable at low zoom instead of a
solid blob. Command 3 is optional and web-only. **Cross-ref:** these are shell
CLIs, not Python — the Python API notes cover wrapping CLIs, but the commands
themselves live here. No Python equivalent is given and none is needed; run the
binaries. Pack 6 §3 adds the contour-build pair (`gdal_contour` + `tippecanoe
-Z10 -z14`); Pack 9 §3 adds the OSM pair (`tilemaker`/`planetiler`) and the
Esri pair (`ogr2ogr` from `.gdb`, `curl ?f=geojson` from FeatureServer).

### 2.5 Call it by name — offline tiles & GIS pipeline vocab

| Term | Meaning |
|---|---|
| **MVT (Mapbox Vector Tile)** | Gzipped Protobuf (`.pbf`) vector tile rendered by GPU |
| **TileJSON / metadata** | Table declaring `bounds`, `minzoom`, `maxzoom`, layer IDs |
| **Terrain-RGB / Terrarium** | Encodes elevation meters into PNG RGB channels for 3D hillshade |
| **Tippecanoe** | Industry-standard CLI turning huge GeoJSONs into zoom-simplified MVT tiles |
| **Overzooming** | MapLibre scales Z14 vector tiles smoothly up to Z20 with zero extra disk space |
| **PMTiles Protocol** | Browser/MapLibre plugin fetching tiles directly via `HTTP Range:` headers |

→ **Glenn — Atlas:** **overzooming is a build-size decision, not a rendering
trick**: stop building vector tiles at **Z14** and let MapLibre overzoom cleanly
to Z20 (4-pack Golden Rule 6 — dropped from the 10-pack's Top 8 but retained in
Pack 5 §4's budget table). That single choice caps basemap file size while
keeping pinch-zoom usable — directly relevant to shipping a compact offline
atlas. Verify the `metadata` table (`bounds`, `minzoom`, `maxzoom`,
`format=pbf`) on every built archive (Pack 10 Template 2 says the same) before
it ships. **Atlas audit B4:** the client never enforces the pack's declared
range — `AtlasMap.kt:551–552` hardcodes `minZoom = 0, maxZoom = 16`, and
`PackTileServer.kt:624` hardcodes `0..28`. Overzoom is a build decision AND a
client decision; Atlas currently does neither half from metadata.

**Pack 2 gaps:** no `gdal_translate` command line is actually printed (named in
the pipeline diagram only — Pack 6 still doesn't print one either; raster/DEM
builds need GDAL's own docs); no `mbtiles://` URL scheme definition (Pack 3
Template 3 uses it without defining it — HuntingDog's code now defines it by
usage: `mbtiles:///` + `pmtiles://file://` passed through a `FileSource`
resource transform, `NativeMapCanvas.kt:68`); no tile-size / disk-budget
guidance (Pack 5 §4 now supplies the first budget table — see §5.4);
no mention of vector-tile *schema* design (which properties survive
simplification — e.g. whether a parcel's allotment number survives `-zg`
thinning is exactly what `--drop-densest-as-needed` threatens, and the handbook
never says how to protect a key property).

---

## Pack 3 — MapLibre GL (Android & Web): Style JSON, Layers & Offline

*(Reproduced verbatim in the 10-pack — footer still reads "Pack 3 of 4". Carried
over from the 4-pack notes, with audit cross-references added.)*

### 3.1 MapLibre rendering model (Sources → Layers → GPU)

Sources hold the raw data; Layers declare how to paint it in strict
**bottom-to-top Z-order** on the GPU.

| Sources (data) | Style layers (bottom → top) | Canvas |
|---|---|---|
| `vector` (MBTiles/PMTiles) | `fill` → `hillshade` → `line` → `circle` → `symbol` (icons + text) | WebGL (Web) / OpenGL + Vulkan (Android), 60 fps pan, pitch, rotate & query |
| `geojson` (live GPS / pins) | + local sprites & PBF glyphs | |
| `raster-dem` (hillshade) | | |

**Figure 1 rule:** multiple layers can style the same source (e.g. casing + core
trail line); update live markers by mutating the `GeoJSONSource` in place.

→ **Glenn — Atlas:** this is the atlas render stack in one diagram. The
`.mbtiles` basemap is a `vector` source; the parsed-KML overlay is a `geojson`
source; the two meet only in layer Z-order (basemap `fill`/`line` below,
overlay `circle`/`symbol` above). **Atlas audit Z-order findings:** C11 —
historical blueprint rasters are added at the very top of the stack
(`MapStyleSync.kt:399`, plain `addLayer`, no anchor), painting over waypoints,
markers, and labels, contradicting the installer's own rule; A19 — layers are
appended per dataset (fill, then line, then circle per dataset), so a
later-imported dataset's fill paints above an earlier dataset's circle markers.
HuntingDog: four `GeoJsonSource`s (`vault-pins`, `public-lands`, `vault-tracks`,
`scent-cone`) with layers added in one fixed order (scent fill → breadcrumb
lines → public-lands circles → tactical-pins circles) — the grouped-by-type
order A19 asks Atlas to adopt. IndiOSINT: CadNSDI parcels = `vector` source
+ `fill` layer; allotment pins = `geojson` source + `circle`/`symbol`.
**Version note (verified live 5 Dec 2026):** since MapLibre Android 13.0.0 the
default `org.maplibre.gl:android-sdk` artifact renders with **Vulkan**; OpenGL ES
moved to `org.maplibre.gl:android-sdk-opengl`. Atlas pins 13.3.1 (Vulkan);
HuntingDog pins 11.8.0 (OpenGL ES); latest stable is 13.8.0. The book's
"OpenGL + Vulkan (Android)" is version-dependent, not a runtime choice — and
Pack 4's `textureMode` advice was written against the OpenGL-era SDK, so verify
TextureView + Vulkan on Atlas before adopting it there.

### 3.2 Data-driven Style JSON & expressions (copy-ready)

```json
{
  "id": "trail-lines", "type": "line", "source": "trails",
  "source-layer": "trails",
  "paint": {
    "line-width": ["interpolate", ["linear"], ["zoom"], 10, 1.5, 16, 4.5],
    "line-color": ["match", ["get", "surface"],
      "paved", "#d97706",
      "dirt",  "#14532d",
      "#64748b"]
  },
  "filter": ["==", ["get", "open"], true]
}
```

Expression vocabulary: `["interpolate", ["linear"], ["zoom"], z0, w0, z1, w1]`
scales a paint property smoothly with zoom (here line width 1.5 at Z10 → 4.5 at
Z16); `["match", ["get", "prop"], value, colour, …, default]` branches on a
feature property on the GPU; `["get", "prop"]` reads a feature property;
`["filter"]` with `["==", ["get", "open"], true]` hides features that fail the
test. `source-layer` names the layer *inside* the vector tile — it must match
the tippecanoe `-l` name (§2.4) or the layer renders nothing.

→ **Glenn — Atlas + IndiOSINT:** the `match` expression is how an overlay
recolours itself from data without re-tiling — e.g. IndiOSINT tract fills by
status (`"match", ["get", "status"], …`), atlas trail lines by surface exactly
as printed. The `interpolate … ["zoom"]` form is the zoom-smooth trail width
(Pack 10 decoder row 10). **Trap:** `source-layer` mismatch is a silent
blank-layer bug — if a layer renders nothing, check the `-l` name first. The
Atlas audit verified this trap live (B5): `offline_style.json:21–22, 28–29`
hardcodes `source-layer: water` / `roads` with no check against the pack's
`vector_layers` metadata — any pack whose layers aren't literally named `water`
and `roads` renders an empty dark background. `readVectorLayerIds`
(`AndroidOfflineMapRepository.kt:105`) already parses `vector_layers`; nothing
ever compares it to the style's layers. HuntingDog: its tactical-pins circle
uses `circleColor(Expression.get("color"))` — a data-driven expression reading
the per-pin `color` property set at `setGeoJson()` time.

### 3.3 Essential MapLibre layer types

| Layer type | Key paint / layout props | Best map use case |
|---|---|---|
| `fill` | `fill-color`, `fill-opacity` | Public land boundaries, water bodies, parcel zones, geofences |
| `line` | `line-width`, `line-dasharray` | Roads, hiking trails, live GPS bread-crumb tracks, contour lines |
| `circle` | `circle-radius`, `circle-stroke` | Fast GPU dots, clustered waypoints, live telemetry pings (**10k+ points**) |
| `symbol` | `icon-image`, `text-field` | Custom PNG/SVG markers from sprite sheets + collision-managed labels |
| `hillshade` | `hillshade-exaggeration` | Instant shaded-relief topo terrain rendered from `raster-dem` tiles |

→ **Glenn — Atlas:** `circle` (not `symbol`) is the right layer for 10k+
waypoints — GPU dots, no icon atlas, no label collision cost. `symbol` is for
the few named markers that need icons + text. **IndiOSINT — `fill` is the
allotment layer:** CadNSDI polygons render as `fill` (boundary + opacity);
never render a 640-acre patent and its 160-acre split tract with the same
`fill-color` and no label distinction — see §"Per-project application".
Pack 6 adds `fill-extrusion` to this table's vocabulary (3D buildings/towers/
no-fly zones from `["get", "height_m"]`) and the layer-stack order
(landcover fill → hillshade → contours → fill-extrusion → trails/symbol).
HuntingDog: scent-cone `FillLayer`, breadcrumb `LineLayer`, public-lands and
tactical-pins `CircleLayer` — fill/line/circle only, no `symbol`, no
`hillshade`, no `fill-extrusion` yet.

### 3.4 Offline Android & live GPS rules (avoid common crashes)

- **Mutate `GeoJSONSource`, don't rebuild layers.** On every GPS update or
  marker tap, call `source.setGeoJson(featureCollection)`. Removing and
  re-adding layers every second causes visible flicker and memory churn.
- **Bundle offline glyphs & sprites!** If `style.json` points glyphs or sprite
  to an online URL, all text labels and icons vanish in Airplane Mode. Point
  them to local `asset://` or `file://` paths.
- **MapView Android lifecycle:** forward `onStart`, `onResume`, `onPause`,
  `onStop`, `onLowMemory`, and `onDestroy` cleanly — or wrap inside a Compose
  `AndroidView` + `DisposableEffect`.
- **`queryRenderedFeatures` (tap inspection):** use
  `queryRenderedFeatures(screenPoint, "layer-id")` on map tap to read
  GeoJSON/MVT properties directly from the GPU, without separate spatial search
  code.

→ **Glenn — Atlas, all four rules are ship-blockers for an offline map:**
`setGeoJson()` in place is the live-GPS-dot rule (Pack 10 decoder row 11, Golden
Rule 5); local `asset://` SDF glyphs + sprite sheets are the Airplane Mode rule
(decoder row 12, Golden Rule 4) — **test in Airplane Mode and grep `style.json`
for remote URLs** (4-pack Golden Rule 8; now the executable Pack 9 §4 CI gate);
the MapView lifecycle list is the Compose embedding contract — and the Atlas
audit verified the gap: `AtlasMap.kt:956–975` forwards five of the six (C12:
`onLowMemory` is never forwarded, zero hits repo-wide). Pack 4 is now the
full spec for this contract. `queryRenderedFeatures` is the tap path for
"user taps a pin/allotment, show its metadata" — it replaces a hand-rolled
point-in-polygon search for rendered features. (Pack 7's ray-casting is for
OFF-screen / unrendered geometry, not a replacement for the tap path.)
**Atlas glyphs (audit B6/C2):** `offline_style.json:4–5` references
`"glyphs": "asset://glyphs/{fontstack}/{range}.pbf"` and `"sprite":
"asset://sprites/sprite"`, but `git ls-files app/src/main/assets/` returns
only `glyphs/.keep`, `sprites/.keep`, `offline_style.json` — both directories
empty, no build-time generation found. Labels and icons can never render.
Pack 8's `spreet --sdf` is the sprite half of the fix; the glyph half still has
no pipeline in any book. **IndiOSINT:** tap-an-allotment →
`queryRenderedFeatures(pt, "<fill-layer-id>")` returns the tract's properties
(allotment number, acreage) straight off the GPU. **HuntingDog:** already
follows the `setGeoJson()` rule (four sources updated in place) and the
`queryRenderedFeatures` tap rule (`NativeMapCanvas.kt:105`) — but with a bare
screen point, no 48 dp touch box (Pack 4 §3 is the upgrade).

### 3.5 Call it by name — MapLibre GL styling & runtime vocab

| Term | Meaning |
|---|---|
| **Style Specification** | Single JSON file defining `sources`, `layers`, `glyphs`, `sprite` |
| **Sprite Sheet** | Packed PNG + JSON atlas holding all custom map marker icons |
| **GeoJSON Clustering** | `cluster: true` auto-merges dense pins into count bubbles |
| **SDF PBF Glyphs** | Signed-distance-field font tiles enabling crisp rotated labels offline |
| **Data-Driven Expression** | `["match", ["get", "prop"], …]` styles features on the GPU |
| **`queryRenderedFeatures`** | Instant tap hit-testing against rendered vector/GeoJSON layers |

→ **Glenn — Atlas:** `cluster: true` is the answer if a KML overlay ever has
hundreds of placemarks in one viewport — count bubbles instead of a dot storm,
with zero extra code beyond the source option. The audit verified Atlas has
zero `cluster: true` hits anywhere (C17) — Pack 8 §1 is now the full clustering
spec (rollups, expansion zoom, crossfade). SDF glyphs are *why* labels stay
crisp when rotated offline; a bitmap font atlas would not.

**Pack 3 gaps:** **no MapLibre Native Android dependency is ever named** — no
Gradle artifact (`org.maplibre.gl:android-sdk` or similar), no version, no
`MapView` import, no `mbtiles://` scheme definition, no style-JSON `sources`
block example (only a layer example). The set teaches the *style* layer, not the
*integration* layer — the Gradle coordinates and the `AndroidView` wiring beyond
the one-line mention must come from MapLibre's own docs. Pack 4 now supplies
the `AndroidView` wiring (but still no dependency coordinates — verified live:
Atlas pins `org.maplibre.gl:android-sdk:13.3.1` at `app/build.gradle:154`,
HuntingDog pins `11.8.0` at `app/build.gradle.kts:84`, latest stable 13.8.0).
No `LatLngBounds` / camera APIs (Pack 4 §3–§4 now covers camera control),
no offline-pack/download-manager API (`OfflineManager` is never mentioned in
Pack 3 — Pack 5 §2 now covers it, including the verified 6,000-tile default
limit), no location-component / GPS-permission guidance (Kotlin notes §3.2 covers
permissions generally; Pack 9 §1–§2 now covers GPS filtering and compass).
WebGL vs OpenGL+Vulkan is stated, not elaborated — see the version note in §3.1.

---

## Pack 4 — Android & Compose Lifecycle (NEW)

*Wire MapView safely into Jetpack Compose without memory leaks, SurfaceView
Z-order glitches, or stale style callbacks when rotating or switching screens.*

### 4.1 Safe Compose embedding & lifecycle forwarding

MapLibre Native renders via an OpenGL ES / Vulkan surface tied to Android
lifecycle hooks. Missing `onStart()` or `onDestroy()` causes blank maps after
backgrounding or native GPU leaks.

```kotlin
// Compose AndroidView + LifecycleEventObserver for MapLibre Native
@Composable
fun OfflineMapView(styleUri: String, onMapReady: (MapLibreMap) -> Unit) {
    val ctx = LocalContext.current; val lifecycle =
        LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(ctx)
        MapView(ctx,
            MapLibreMapOptions.createFromAttributes(ctx).textureMode(true))
    }
    DisposableEffect(lifecycle, mapView) {
        val obs = LifecycleEventObserver { _, ev -> when (ev) {
            Lifecycle.Event.ON_START -> mapView.onStart();
            Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP
            -> mapView.onStop()
            Lifecycle.Event.ON_DESTROY -> mapView.onDestroy(); else -> Unit
        } }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); mapView.onDestroy() }
    }
    AndroidView(factory = { mapView.apply { getMapAsync { m ->
        m.setStyle(Style.Builder().fromUri(styleUri)) { onMapReady(m) }
    } } })
}
```

→ **Glenn — HuntingDog already implements this pack, Atlas does not.**
HuntingDog's `NativeMapCanvas.kt:71` is the in-house reference — and it improves
on the book's snippet in three places: (1) it tracks `started`/`resumed` flags
in a `sync()` function instead of forwarding events blindly, so `onDestroy()` is
called exactly once in `onDispose` — the book's snippet calls `onDestroy()` in
the ON_DESTROY branch AND in `onDispose`, a double-destroy hazard; (2) it
forwards `onLowMemory()` via a `ComponentCallbacks` registered on the
application context (and unregistered in `onDispose`) — the book's §4 names the
same hook; (3) it registers `addOnDidFailLoadingMapListener` and surfaces a
failure string — the book never mentions the failure listener, but it is the
Atlas C1/C6 fix shape (Atlas has zero failure listeners; a failed style load =
infinite splash). Copy HuntingDog's version, not the book's, when porting this
to Atlas. **API check:** the one-arg `MapLibreMapOptions.createFromAttributes(ctx)`
form is confirmed real by HuntingDog's usage on 11.8.0. **Version check:**
Atlas is on 13.3.1 (Vulkan default); HuntingDog's pattern is proven on 11.8.0
(OpenGL ES) — verify TextureView + Vulkan on Atlas before adopting
`textureMode(true)` there. Atlas today uses a plain `MapView(context)`
(`AtlasMap.kt:628`, no `textureMode` — zero hits repo-wide), i.e. the default
SurfaceView mode.

### 4.2 SurfaceView vs TextureView & state sync

| Rendering mode | Best use case | Gotcha to watch |
|---|---|---|
| `textureMode(false)` (SurfaceView) | Full-screen dedicated map tab with max FPS & lowest GPU overhead | Clips/punches through animated Compose bottom sheets & NavHost transitions |
| `textureMode(true)` (TextureView) | Maps inside Compose sheets, split-panes, or animated screen transitions | Slightly higher frame latency; always verify smoothness on 4 GB phones |

Also: `MapLibre.getInstance` — initialize once before instantiating any
`MapView`; calling after inflating `MapView` throws
`MapLibreNotInitializedException`.

→ **Glenn — Atlas, directly:** Atlas has Compose bottom sheets
(`GisLayersSheet`, `AtlasMapDialogsHost`) over the map — the exact
SurfaceView punch-through shape the book warns about. `textureMode(true)` is
the fix, at the cost of frame latency on the 4 GB Moto G — verify smoothness on
device, don't assume. HuntingDog already runs `textureMode(true)` in
production. Note the book's table contradicts nothing in Atlas, but Atlas's own
`addLayerBelow` history (audit C5) is the sharper Z-order trap — Pack 4 does
not mention it.

### 4.3 Camera padding, touch hit-testing & gesture guards

Always use a **48 dp touch slop box (±24 px or density-scaled)** around taps
when calling `queryRenderedFeatures()` so users wearing gloves or tapping moving
pins in the field never miss small icons.

```kotlin
// 48 dp touch-box hit-testing + smooth camera fly-to with bottom-sheet padding
map.addOnMapClickListener { point ->
    val px = map.projection.toScreenLocation(point)
    val box = RectF(px.x - 24f, px.y - 24f, px.x + 24f, px.y + 24f)
    val top = map.queryRenderedFeatures(box, "waypoints-circle", "waypoints-label")
        .firstOrNull()
        ?: return@addOnMapClickListener false
    map.easeCamera(CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder().target(point).zoom(maxOf(map.cameraPosition.zoom, 15.0))
            .padding(0.0, 0.0, 0.0, sheetHeightPx.toDouble()).build()
    ), 450)
    onSelectPin(top.getStringProperty("id")); true
}
```

→ **Glenn — two flags on this snippet.** First, the 48 dp box is new for both
apps: HuntingDog taps with a bare screen point (`NativeMapCanvas.kt:105`),
Atlas runs an unfiltered `queryRenderedFeatures(RectF)` probe on every tap
(audit C16 — gate it behind a debug flag; the filtered query is the production
path). Second, **the `.padding(0.0, 0.0, 0.0, sheetHeightPx.toDouble())` call
is unverified as printed**: no `CameraPosition.Builder().padding(...)` usage
exists in either repo (all `.padding(` hits are Compose `Modifier.padding`),
and the MapLibre SDK's `CameraPosition.Builder` exposes `padding(double[])` —
an array, not four doubles. Do not paste this line verbatim; confirm the
overload against 13.3.1 first (or pass `doubleArrayOf(0.0, 0.0, 0.0,
sheetHeightPx.toDouble())`). The rest of the snippet checks out
(`addOnMapClickListener`, `projection.toScreenLocation`,
`queryRenderedFeatures(RectF, vararg layerIds)`,
`CameraUpdateFactory.newCameraPosition`, `easeCamera(update, durationMs)`).
**Atlas audit C14:** `applyCameraIntent` silently drops pitch/tilt
(`MapStyleSync.kt:113–124`) — Pack 4's camera section never mentions pitch;
the pitch half still needs the audit's fix, not this pack's.

### 4.4 Camera control & recomposition anti-patterns

| Task | Right MapLibre API | Anti-pattern to avoid |
|---|---|---|
| Follow live GPS user | `easeCamera()` only while `isFollowing == true` | Locking camera on every GPS tick so user cannot pan away |
| Detect manual pan | `addOnMoveListener` → disable follow on `onMoveBegin` | Fighting user gestures with competing `animateCamera` calls |
| Center above sheet | Set bottom `CameraPosition.padding` in pixels | Manually offsetting latitude degrees (breaks at every zoom) |
| Switch basemap theme | Call `setStyle()` and re-attach runtime sources in callback | Mutating old `Style` references after a style swap |

**Always guard style readiness:** check `style.isFullyLoaded` before calling
`style.getSourceAs()`. Collect GeoJSON updates inside
`LaunchedEffect(styleLoaded)`. **Forward `onLowMemory()` too:** hook
`ComponentCallbacks2.onLowMemory()` to `mapView.onLowMemory()` so MapLibre
evicts off-screen tile textures before LMK kills the app.

→ **Glenn — Atlas:** the follow/pan rules are the GPS-puck behavior spec.
**v1.1 UPDATE:** Pack 4 now DOES cover Atlas C15 — the v1.1 book adds a
"Heading-up camera" row to this table (low-pass smooth + ≥3° deadband;
throttle `easeCamera()` ≤5 Hz / 200 ms). See "Changelog — v1 → v1.1", Site 1:
the book's numbers (3°/5 Hz) differ from the audit's suggested ~0.5–1°/10 Hz
(D11), "60 Hz compass tick" is imprecise for `SENSOR_DELAY_UI`, and Atlas
calls `moveCamera()`, not `easeCamera()`. The
"re-attach runtime sources after `setStyle()`" row is the Atlas C4 footgun in
general form (switching base provider/pack silently deletes the active vector
MBTiles base — `removeBaseLayer` sweeps `historical-fill-*` /
`historical-line-*` layers). The style-readiness guard is the shape for the
Atlas C22 stale-snapshot bug (`onStyleLoaded` captured by `getMapAsync` holds
the first composition's lambda). `onLowMemory()` forwarding is audit C12 —
HuntingDog implements it; Atlas has zero hits. **HuntingDog:** its
`LaunchedEffect(map, styleJson)` re-runs `setStyle` on every style change and
re-adds all four sources + layers inside the callback — the book's re-attach
rule, followed exactly.

**Pack 4 gaps:** no mention of the style-load failure listener
(`addOnDidFailLoadingMapListener` — the Atlas C1/C6 fix, present in HuntingDog);
no mention of `addLayerBelow` vs `addLayer` (the Atlas C5 trap — the sharper
Z-order issue in Glenn's code); the `padding(...)` call is unverified as
printed (see §4.3); no `MapLibreMapOptions` beyond `textureMode` (no
`compassEnabled`, `logoEnabled` — HuntingDog disables attribution/logo via
`uiSettings`, which the book never mentions).

---

## Pack 5 — Offline Packs, Tile Storage & Local Tile Servers (NEW)

*Deliver gigabyte-scale regional maps cleanly on Android and desktop using
atomic side-loaded MBTiles, loopback HTTP servers, and strict disk-quota budgets.*

### 5.1 Localhost loopback tile server vs OfflineManager

MapLibre's built-in `OfflineManager` is great for caching remote tiles by
bounding box, but for 100% offline field apps, pre-built `.mbtiles` or `.pmtiles`
files served over `127.0.0.1` give predictable sizes, instant swaps, and zero
server dependencies.

```
MapLibre Style → Loopback Server → SQLite .mbtiles → Gzipped PBF
127.0.0.1:8791/z/x/y · yTms = (1<<z)-1-y · noBackupFilesDir/tiles · 204 on empty tile
```

Bind the local tile server strictly to `127.0.0.1`, flip Y to TMS, detect gzip
magic bytes (`0x1f 0x8b`), and return HTTP 204 for ocean/empty tiles.

```kotlin
// Minimal loopback MBTiles HTTP server (127.0.0.1 only, TMS Y-flip + gzip)
fun serveTile(db: SQLiteDatabase, z: Int, x: Int, yXyz: Int): TileResponse {
    val yTms = (1 shl z) - 1 - yXyz
    db.rawQuery(
        "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?",
        arrayOf(z.toString(), x.toString(), yTms.toString())
    ).use { c ->
        if (!c.moveToFirst()) return TileResponse(204, emptyMap(), ByteArray(0))
        val bytes = c.getBlob(0)
        val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        val headers = buildMap {
             put("Content-Type", "application/vnd.mapbox-vector-tile")
             if (isGzip) put("Content-Encoding", "gzip")
             put("Cache-Control", "public, max-age=86400")
        }
        return TileResponse(200, headers, bytes)
    }
}
```

→ **Glenn — Atlas, this is the fix shape for three audit findings at once.**
Atlas already HAS a loopback server (`PackTileServer.kt`, binds `127.0.0.1` on
an ephemeral port — `tileUrl()` at :202, DEM at :208), and the book's snippet is
its corrected version: (a) **B1/C7** — `writeTile` (:560–565) emits only
`Content-Type`/`Content-Length`/`Connection`; the snippet adds
`Content-Encoding: gzip` (detected by magic bytes, which is more robust than the
audit's mime-based fix since it doesn't trust metadata) and `Cache-Control`;
(b) **B9** — quota exhaustion currently returns 404, indistinguishable from a
missing tile; the snippet returns **204 for missing tiles** so MapLibre
overzooms parent tiles instead of logging decode errors — but the quota path
must then return something distinct from 204 (or at least log), or the two
failure modes stay indistinguishable; (c) the TMS flip is the same SQL as §2.2.
**Two flags:** the snippet's `Content-Type` is
`application/vnd.mapbox-vector-tile` while Pack 2 §2.2 and Atlas's `MbtilesCache`
use `application/x-protobuf` — pick one and pin it (see §2.2). And the snippet
is a sketch, not a drop-in: `TileResponse` is the book's invented type, and
`installTilePack` below uses undefined helpers (`downloadWithRangeResume`,
`sha256Hex`). **HuntingDog does NOT use a loopback server** — it serves packs
via MapLibre's native `mbtiles:///` scheme through a `FileSource` resource
transform. The two apps have legitimately different tile-serving shapes; do not
"unify" them without a reason. **OfflineManager 6,000-tile default — VERIFIED
live** (MapLibre docs, `setOfflineMapboxTileCountLimit`: "By default, the limit
is set to 6,000").

### 5.2 Storage strategy comparison

| Approach | Strengths | Limits & rule of thumb |
|---|---|---|
| Pre-built MBTiles | 1 portable SQLite file; instant copy to SD/internal storage; zero API key | Open read-only (`OPEN_READONLY`) to avoid WAL lock files on read-only media |
| PMTiles Archive | Single-file cloud hosting via HTTP Range; also readable locally via mmap | Needs PMTiles protocol handler or local Range-capable server |
| OfflineManager | Built-in MapLibre tile downloader with progress callbacks & ambient cache | Default 6,000-tile limit unless raised; harder to share across devices |

→ **Glenn — Atlas:** the `OPEN_READONLY` rule is the audit's B14 half (Atlas
opens SQLite read-only already, but with no busy timeout and swallowed
failures). The OfflineManager row is the alternative Atlas never took — its
pack model is pre-built MBTiles + loopback, which is the right call for a
100%-offline field app; OfflineManager's ambient cache + 6,000-tile cap is a
caching story, not a pack story. **HuntingDog:** pre-built MBTiles, installed
into `noBackupFilesDir/map_packs` — the book's recommended location, already
followed.

### 5.3 Crash-safe pack downloads & storage hygiene

Never store multi-hundred-MB map packs in `filesDir` (Android Auto Backup will
choke) or `cacheDir` (the OS silently wipes it when storage gets low). Store
verified packs in `context.noBackupFilesDir` using atomic `.part` renames.

```kotlin
// Atomic side-load of a regional .mbtiles pack into noBackupFilesDir
suspend fun installTilePack(srcUrl: String, expectedSha256: String, destName: String): File {
    val dir = File(context.noBackupFilesDir, "tiles").apply { mkdirs() }
    val part = File(dir, "$destName.part")
    val finalFile = File(dir, destName)
    downloadWithRangeResume(srcUrl, part)
    val actual = sha256Hex(part)
    check(actual.equals(expectedSha256, ignoreCase = true)) {
        part.delete(); "SHA-256 mismatch: expected $expectedSha256, got $actual"
    }
    check(part.renameTo(finalFile)) { "Atomic rename failed" }
    return finalFile
}
```

→ **Glenn — Atlas, this pack adds a THIRD directory to the G2 decision, and
new evidence for which one should win.** Atlas today has TWO pack directories
(audit B2, still live): the tile cache reads `filesDir/offline_packs`
(`AppServices.kt:91`, `PACK_JOURNAL_DIR = "offline_packs"`,
`OfflinePacks.kt:16`) while the map repository lists
`getExternalFilesDir("mbtiles")` (`AndroidOfflineMapRepository.kt:40`). Pack 5
prescribes a third: `noBackupFilesDir/tiles`. HuntingDog already uses the
book's location (`noBackupFilesDir/map_packs`, `FieldViewModel.kt:75`). And the
backup half is now verified in code: Atlas's `backup_rules.xml` and
`data_extraction_rules.xml` exclude ONLY `atlas_chat_outbox.xml` (sharedpref) —
`filesDir/offline_packs` is NOT excluded, so Auto Backup (25 MB per-app quota)
will choke on multi-hundred-MB packs exactly as the book warns.
`getExternalFilesDir` is excluded from Auto Backup by default;
`noBackupFilesDir` is never backed up. So on backup behavior alone the ranking
is `noBackupFilesDir` > `getExternalFilesDir` > `filesDir` — new evidence for
G2, and it points the same way HuntingDog already went. **The atomic-install
shape is also the fix for audit B7** (non-atomic `writeBytes`, no hashes in
`manifest.json`, one bad tile fails the whole pack, no size cap on
`readBytes()`): `.part` + SHA-256 verify + atomic rename + per-tile retry are
all in this snippet's shape, but `downloadWithRangeResume` and `sha256Hex` are
undefined helpers — sketch, not copy-ready. **B10:** `PACK_STORE_CAPACITY = 64`
is defined and never enforced, and no disk-space check exists anywhere
(`OfflinePacks.kt:10`) — Pack 5's budget table (§5.4) tells you what a pack
costs, not how to enforce the cap.

### 5.4 Offline tile disk budget (typical 100 km × 100 km region)

| Layer type | Zoom range | Typical size | Field recommendation |
|---|---|---|---|
| Vector Topo (MVT) | Z0–Z14 | 25–85 MB | Default offline basemap; overzoom to Z20 |
| Contour Lines (MVT) | Z10–Z14 | 15–45 MB | Separate toggleable MBTiles pack |
| Terrain-RGB DEM | Z0–Z12 | 35–90 MB | Z12 (~30 m/px) is plenty for smooth hillshade |
| Satellite Raster (WebP) | Z0–Z15 | 350–900 MB | Offer per-county/parcel opt-in downloads only |

**Return HTTP 204 for missing tiles.** When a tile falls outside your regional
MBTiles bounds, return 204 No Content instead of 500 or empty 200 so MapLibre
cleanly overzooms parent tiles instead of logging decode errors. **Bind
strictly to 127.0.0.1.** Never bind an embedded Android tile server to 0.0.0.0.
Binding to 127.0.0.1 on an ephemeral port (0) keeps local maps unreachable from
public Wi-Fi peers.

→ **Glenn:** the budget table is the first sizing guidance in any Geo set — and
the numbers are unsourced ranges, so treat them as planning numbers, not
measurements. (Sanity check on the one verifiable cell: Z12 ≈ 30 m/px is right
for Minnesota latitudes — 38 m/px at the equator, ~27 m/px at 45°N.) The
satellite row is the reason B10's unenforced 64-pack cap matters: one Z0–Z15
raster pack can be ~1 GB. Atlas's `PackTileServer` already binds 127.0.0.1 on an
ephemeral port (the book's security rule, already followed); what it lacks is
the 204 (it 404s everything, including quota exhaustion — B9).

**Pack 5 gaps:** the loopback snippet's `TileResponse` type and the
`downloadWithRangeResume` / `sha256Hex` helpers are undefined — sketch, not
copy-ready; no guidance on which directory wins when an app already has two
(G2 is the audit's decision, not the book's); the budget numbers are unsourced;
no mention of `OPEN_READONLY` + busy-timeout pairing (B14's second half).

---

## Pack 6 — Terrain-RGB, Contours & 3D (NEW)

*Turn flat offline maps into shaded-relief topo views, exact elevation profiles,
and 3D terrain meshes without a single network elevation API call.*

### 6.1 Terrain-RGB elevation encoding (Mapbox vs Terrarium)

Terrain-RGB stores real-world elevation in meters inside standard 24-bit
PNG/WebP RGB channels. You get both GPU hillshading in MapLibre and exact
point-elevation queries in Kotlin or Python from the same offline MBTiles file.

```
GeoTIFF DEM → RGB Tile Pack → GPU Hillshade → CPU Elevation
USGS 3DEP / SRTM · Lossless PNG/WebP · raster-dem layer · Track Profile / LOS
```

Never compress Terrain-RGB tiles with lossy JPEG/WebP — compression artifacts
turn flat valleys into jagged 50-meter spikes.

```kotlin
// Decode exact elevation (meters) from a Terrain-RGB pixel offline
fun decodeMapboxRgbMeters(r: Int, g: Int, b: Int): Double =
    -10000.0 + ((r * 65536 + g * 256 + b) * 0.1)

fun decodeTerrariumMeters(r: Int, g: Int, b: Int): Double =
    (r * 256.0 + g + b / 256.0) - 32768.0

// MapLibre Style JSON: offline raster-dem + crisp hillshade layer
// "sources": { "dem": { "type": "raster-dem", "encoding": "mapbox",
//   "tiles": ["http://127.0.0.1:8791/dem/{z}/{x}/{y}.png"], "tileSize": 256 } }
// "layers": [{ "id": "topo-hillshade", "type": "hillshade", "source": "dem",
//   "paint": { "hillshade-exaggeration": 0.55, "hillshade-shadow-color": "#052e16" } }]
```

→ **Glenn — Atlas, the Mapbox half is already built; the Terrarium half is
explicitly unsupported.** `DemEngine.kt:92` and `MapboxDemDecoder.kt:14`
implement exactly the Mapbox formula (`-10000.0 + ((red * 256 * 256 + green *
256 + blue) * 0.1)`), with tests (`DemEngineTest.kt:36`,
`MapboxDemDecoderTest.kt:23`). And `AndroidOfflineMapRepository.kt:74–75`
logs "Terrarium encoding unsupported; Mapbox Terrain-RGB required." So Pack 6
§1's Mapbox formula is verify-don't-re-add; the Terrarium formula is dead code
for Atlas — do not wire a Terrarium decoder. The "1-bit Red-channel error =
6,553 m" claim checks out (65536 × 0.1 = 6,553.6 m per unit of R). **What Pack 6
newly gives Atlas:** the `raster-dem` source declaration the blank style is
missing — audit C1: `BLANK_STYLE_TERRAIN` declares `"terrain": { "source":
"atlas-dem", "exaggeration": 1.0 }` with `"sources": {}` and no `atlas-dem`
source anywhere in the JSON. The commented style JSON above is the shape of
the fix (declare the source inline). Also the hillshade exaggeration guidance
(0.45–0.6, §6.4): Atlas stacks TWO hillshades at 1.0 + 0.8 (audit C3, double
DEM install) — both above the book's range. **HuntingDog:** no Terrain-RGB,
no hillshade, no raster-dem anywhere — Pack 6 is entirely new ground there.

### 6.2 Encoding formulas & precision

| Encoding | Elevation formula (meters) | Vertical resolution |
|---|---|---|
| mapbox | -10000 + ((R × 65536 + G × 256 + B) × 0.1) | 0.1 m steps; widest MapLibre support |
| terrarium | (R × 256 + G + B / 256) - 32768 | 0.004 m steps; used by AWS Open DEM |

### 6.3 Offline vector contours & 3D extrusions

Pair subtle hillshading with crisp vector contour lines generated once on
desktop via `gdal_contour` + `tippecanoe`. Highlight every 5th index contour
(e.g. `elev_m % 50 == 0`) with a thicker stroke and elevation label.

```bash
# Offline contour vector tiles from a GeoTIFF DEM (10 m interval)
gdal_contour -a elev_m -i 10.0 region_dem.tif contours.geojson
tippecanoe -o region_contours.mbtiles -Z10 -z14 -l contours --simplification=4 \
  --drop-densest-as-needed contours.geojson
# Verify metadata before bundling
sqlite3 region_contours.mbtiles "SELECT name, value FROM metadata;"
```

### 6.4 Elevation layer stack order (bottom to top)

| Order | Layer type | Styling tip |
|---|---|---|
| 1 | Landcover fill | Muted earth/forest greens so overlays and tracks pop clearly |
| 2 | `hillshade` | Keep `hillshade-exaggeration` at 0.45–0.6 to preserve text legibility |
| 3 | Contours `line` | Show minor lines at Z13+, bold index contours with `symbol-placement: line` |
| 4 | `fill-extrusion` | Use `["get", "height_m"]` for 3D buildings, towers, or no-fly zones |
| 5 | Trails & `symbol` | Always render GPS tracks, pins, and road labels above hillshade & contours |

**Offline line-of-sight & track profiles:** sample 64–128 evenly spaced points
along a route, map each (lat, lon) to its Z12 Terrain-RGB tile pixel, and decode
meters locally for instant elevation gain charts with zero internet.
**Always use lossless PNG for DEMs:** a single 1-bit rounding error in the Red
channel of a Mapbox Terrain-RGB pixel shifts elevation by 6,553 meters. Enforce
lossless PNG or lossless WebP in your DEM ETL script.

→ **Glenn — Atlas:** the LoS/track-profile recipe is the offline form of
`TerrainProfile.kt` (which today reports "No terrain data — activate a relief
(.mbtiles DEM) map, then retry" when no DEM is active). The contour pipeline
(`gdal_contour` + `tippecanoe -Z10 -z14`) is new — Atlas has no contours today.
`fill-extrusion` is new vocabulary (no hits in either repo) — the no-fly-zone
use case is the one that matters for a field atlas. **Note the layer-stack
order vs the Atlas audit:** C11's blueprint rasters sit at the very top of the
stack (over waypoints/labels); Pack 6's order puts trails/symbol at the top and
raster-derived layers at the bottom — the same fix direction, stated generally.

**Pack 6 gaps:** Terrarium is presented as a co-equal option, but Atlas
explicitly rejects it (see §6.1) — the book never says when to pick which
beyond "widest MapLibre support" vs "0.004 m steps"; no `gdal_translate` DEM
build command (the raster half of the Pack 2 pipeline is still undocumented);
the LoS recipe names Z12 tiles but never gives the pixel-lookup math
(lat/lon → tile → pixel offset); no mention of the DEM-double-install trap
(audit C3) — the book assumes one DEM source per style.

---

## Pack 7 — R*Tree, Geofencing & Math (NEW)

*Query 100,000+ offline waypoints in under a millisecond, simplify noisy GPX
tracks without losing turns, and run jitter-free geofences in pure SQLite +
Kotlin.*

### 7.1 SQLite R*Tree viewport & radius queries

Scanning every row with Haversine math works for 200 pins, but stalls at 50,000.
Use SQLite's built-in `rtree` virtual table as a fast bounding-box pre-filter,
then run exact Haversine distance only on the handful of surviving rows.

```
100k Offline Pins → SQLite R*Tree → Exact Geodesy → Rendered Pins
Room / SQLite DB · O(log N) BBox Filter · Haversine / Ray-Cast · <1 ms Frame Impact
```

Two-stage spatial filtering: let SQLite R*Tree eliminate 99.5% of distant rows
before running trigonometric math.

```sql
-- SQLite R*Tree spatial index for instant offline viewport & radius queries
CREATE VIRTUAL TABLE waypoints_rtree USING rtree(
    id, min_lon, max_lon, min_lat, max_lat
);
-- Populate alongside your Room / SQLite metadata table
INSERT INTO waypoints_rtree (id, min_lon, max_lon, min_lat, max_lat)
VALUES (42, -93.0900, -93.0900, 44.9537, 44.9537);

-- Viewport bounding-box query (sub-millisecond on 100k+ pins)
SELECT w.id, w.title, w.lat, w.lon
FROM waypoints w
JOIN waypoints_rtree r ON w.id = r.id
WHERE r.max_lon >= :west AND r.min_lon <= :east
  AND r.max_lat >= :south AND r.min_lat <= :north;
```

→ **Glenn — new everywhere; zero `rtree` hits in Atlas or HuntingDog.**
The book's claim is correct: SQLite `rtree` stores coordinates as 32-bit floats
(~1–2 m precision), so it is a candidate filter only — final distances come
from the 64-bit DOUBLE columns, exactly as the snippet does. **Adoption shape
matters:** Atlas's overlay features live in `GeoJSONSource`s, not in a
Room/SQLite table, so adopting R*Tree means adding a spatial index table
alongside the overlay store — it is not a drop-in on the current architecture.
The candidates are the 100k-vertex KML path (audit A5/A7) and the waypoint
overlay. For IndiOSINT, CadNSDI parcels are the textbook case (viewport query
over thousands of tracts). For HuntingDog, tactical pins + breadcrumb tracks.
**Do not confuse this with the tap path:** `queryRenderedFeatures` already
hit-tests rendered features (Pack 3); R*Tree + ray-cast is for OFF-screen /
unrendered geometry (e.g. "which tracts intersect this viewport" before
rendering, "is this point inside an unrendered allotment polygon").

### 7.2 Point-in-polygon & hysteresis geofencing

GPS drift near a boundary will fire dozens of false enter/exit alerts unless you
add hysteresis (a wider exit buffer than entry radius) plus a short dwell timer
(e.g. 2 consecutive fixes inside).

```kotlin
// Ray-casting point-in-polygon + hysteresis geofence state machine
fun pointInRing(lon: Double, lat: Double, ring: List<Pair<Double, Double>>): Boolean {
    var inside = false
    var j = ring.lastIndex
    for (i in ring.indices) {
        val (xi, yi) = ring[i]; val (xj, yj) = ring[j]
        val crosses = ((yi > lat) != (yj > lat)) &&
            (lon < (xj - xi) * (lat - yi) / (yj - yi) + xi)
        if (crosses) inside = !inside
        j = i
    }
    return inside
}
// Hysteresis: enter when dist <= radiusM, exit only when dist >= radiusM + 25.0
```

→ **Glenn — Atlas + IndiOSINT:** `pointInRing` is the exact algorithm for
"tap a tract → is the point inside this allotment polygon" when the polygon is
not rendered (and the audit's A8 ring-validity gap applies here too — the
ray-cast assumes a valid closed ring; feed it a 1–2 point ring and it returns
garbage). The hysteresis rule (exit buffer = entry radius + 25 m, plus a dwell
timer) is the geofence shape for HuntingDog's stand/blind alerts and for any
future Atlas geofence. Note the book gives the hysteresis *rule* but no state
machine code — the enter/exit/dwell transitions are still yours to write.

### 7.3 Essential offline spatial algorithms

| Algorithm | When to use it | Key parameter / gotcha |
|---|---|---|
| Douglas-Peucker | Compress a 12,000-point GPX hike to 400 crisp vertices for MapLibre | Tolerance 3–5 m keeps trail bends while cutting RAM 95% |
| Forward Azimuth | Draw compass bearing arrow from user to selected waypoint | Convert degrees to radians; normalize result with `(deg + 360) % 360` |
| Destination Point | Project a range ring or waypoint 500 m at bearing 045° | Use spherical great-circle formula, not flat lat/lon addition |
| Antimeridian Split | Bounding boxes crossing ±180° longitude | Split into two queries: `[west, 180]` and `[-180, east]` |

**SQLite R*Tree uses 32-bit floats.** Standard SQLite rtree stores coordinates
as 32-bit floats (~1–2 m precision). Always treat R*Tree as a fast candidate
filter and compute final distances from your 64-bit DOUBLE columns.
**Keep raw & simplified tracks separate.** Store raw 1 Hz GPS fixes in SQLite
for accurate distance/pace stats, and feed a Douglas-Peucker simplified
GeoJSON LineString to MapLibre so pan/zoom stays locked at 60 fps.

→ **Glenn — HuntingDog:** the raw-vs-simplified split is the breadcrumb-track
rule (its `vault-tracks` source renders the full track today; a 12,000-point
hike at 1 Hz is exactly the RAM case Douglas-Peucker at 3–5 m tolerance
addresses). **Atlas:** the 100k-vertex cap (audit A5) is the import-side guard;
Douglas-Peucker is the render-side complement — simplify for display, keep raw
for stats. **IndiOSINT:** the antimeridian row does not apply (Minnesota
allotments), but the forward-azimuth + destination-point rows are the
range-ring math for any "500 m at bearing 045°" display.

**Pack 7 gaps:** no state-machine code for the hysteresis geofence (rule only);
no `rtree` + Room integration shown (the snippet is raw SQLite — Room would
need a `@RawQuery` or a manual `SupportSQLiteDatabase` path); the ray-cast
assumes valid rings (audit A8); no mention of MapLibre's own
`queryRenderedFeatures` as the competing tap path — the book never says when
to use ray-cast vs. the GPU query (answer: ray-cast for unrendered geometry,
GPU query for rendered features).

---

## Pack 8 — Clusters, Sprites & Providers (OSM, CARTO, Esri) (NEW)

*Keep dense maps readable with native clustering, SDF sprites, and
feature-state — and pair MapLibre cleanly with OpenStreetMap, CARTO, and
Esri / ArcGIS data sources.*

### 8.1 Native GeoJSON clustering & rollup properties

Plotting 5,000 overlapping pins turns a map into an unreadable blob. Enable
MapLibre's built-in Supercluster engine directly on `GeoJsonSource` and roll up
counts or alert flags per cluster.

```
Z4–Z11: Heatmap / Clusters · Z12–Z14: Crossfade · Z15+: SDF Icons + Labels
Density overview, zero clutter · Cluster badges split into pins · Full metadata & tap hit-testing
```

Progressive disclosure across zoom levels keeps 60 fps performance and instant
visual clarity on small phone screens.

```kotlin
// MapLibre GeoJSON clustering with sum rollup + tap-to-zoom expansion
val source = GeoJsonSource("pins-src", FeatureCollection.fromFeatures(features),
    GeoJsonOptions().withCluster(true).withClusterRadius(48).withClusterMaxZoom(13)
        .withClusterProperty("alerts", Expression.sum(Expression.accumulated()),
            Expression.case(Expression.eq(Expression.get("priority"),
                Expression.literal("high")),
                Expression.literal(1), Expression.literal(0)))
)
val zoom = source.getClusterExpansionZoom(clusterFeature).toDouble()
map.easeCamera(CameraUpdateFactory.newLatLngZoom(clusterLatLng, zoom + 0.5), 350)
```

→ **Glenn — Atlas, this closes audit C17 (zero `cluster: true` hits
repo-wide).** The `withClusterProperty("alerts", …)` rollup shape is new — a
cluster can carry a summed alert count, not just a point count. The
`getClusterExpansionZoom` tap-to-zoom expansion is the interaction half.
**HuntingDog:** no clustering either — tactical pins are rendered as individual
`CircleLayer` dots; a dense stand/blind area is the dot-storm case. **Caveat:**
clustering changes the tap contract — a tap on a cluster returns a cluster
feature (with `point_count`), not a pin; the tap handler must branch on
`["has", "point_count"]` (see §8.2) before calling `getStringProperty("id")`.
Atlas's tap-id contract (audit C9/C23) must be settled first or the cluster tap
path inherits the same dual-channel id confusion.

### 8.2 SDF sprites, heatmaps & expression mastery

Compile SVG pin icons into a Signed Distance Field (SDF) sprite sheet with
`spreet --sdf` so one monochrome icon can be dynamically recolored via
`icon-color` and outlined via `icon-halo-color`.

```bash
# Build an offline SDF sprite sheet from SVG icons (recolorable via icon-color)
spreet --sdf --retina ./icons_svg ./assets/sprites/field-icons@2x
spreet --sdf ./icons_svg ./assets/sprites/field-icons
# Style JSON: crossfade heatmap -> individual pins cleanly from Z12 to Z15
# "heatmap-opacity": ["interpolate", ["linear"], ["zoom"], 12, 0.85, 15, 0.0]
```

| Expression | What it solves | Win |
|---|---|---|
| `["has", "point_count"]` | Filter layer to clusters (or `["!", …]` for single pins) | 1 source drives 3 layers |
| `["step", ["get", "point_count"], …]` | Scale cluster circle radius & color at 10 / 50 / 200 | Zero Kotlin branching |
| `["feature-state", "selected"]` | Highlight tapped pin/parcel with numeric Feature id | Instant 0 ms select |

→ **Glenn — `spreet` is real (verified live 5 Dec 2026):** flother/spreet,
`spreet [OPTIONS] <INPUT> <OUTPUT>`, `--sdf`, `--retina` (= `--ratio=2`),
`--unique`, `--recursive`, latest 0.14.0. The book's commands check out. **This
is the sprite half of the Atlas B6/C2 fix** (glyphs + sprite referenced but not
shipped — `offline_style.json:4–5` points at `asset://glyphs/…` and
`asset://sprites/sprite` while both asset directories contain only `.keep`
files). **v1.1 UPDATE — the glyph half now HAS a pipeline:** Pack 8 §2's intro
now names `fontnik` / `build-glyphs` for pre-building offline font glyphs
(`glyphs/{fontstack}/{range}.pbf`, 256-codepoint blocks, TTF/OTF input in
`assets/`). Verified real 5 Dec 2026 (mapbox/node-fontnik; `build-glyphs
<fontstack> <output dir>`, 256-char chunks, `{start}-{end}.pbf` files) — see
"Changelog — v1 → v1.1", Site 2. Caveats: no command line printed, no version
pinned, the CI gate still doesn't assert the glyph paths exist, and the
`assets/glyphs/` directory is still empty in code. **v1.2 UPDATE — the command
line is now printed and the CI assertion is prescribed:** Pack 8 §2 now reads
"`npx build-glyphs Font.ttf assets/glyphs/Font/` (emitting `0-255.pbf` …
`65280-65535.pbf`). Assert in CI that `style.json` glyphs resolves to real
`.pbf` files (not empty `.keep` stubs)." That closes the "no command line"
caveat and half-closes the gate caveat — but the Pack 9 §4 gate code itself is
unchanged (it still doesn't assert glyph paths), no version is pinned
(`npx` bare — new correction C32), and the word `fontnik` no longer appears
by name (C33). The glyph directories are still only `.keep` files (re-verified
6 Dec 2026, Atlas main `ec1b005`). See "Changelog — v1.1 → v1.2", D14/D15. **The `setFeatureState()` row is the fix shape for audit A13:**
the style slider re-pushes the entire dataset's GeoJSON on every drag tick
(`GisLayersSheet.kt` → `updateDatasetStyle` → full `setGeoJson`
re-serialization). Feature-state changes paint without rebuilding GeoJSON — but
it requires numeric feature IDs, so it rides on the same id contract as C9/C23.
**Collision rules (book, §8.3 sidebar):** set `icon-allow-overlap: true` on
critical pins, but keep `text-allow-overlap: false` and `text-optional: true`
so pins stay visible while colliding labels hide cleanly.

### 8.3 Major map providers: OpenStreetMap, CARTO & Esri / ArcGIS

| Provider / platform | How it plugs into MapLibre & offline pipelines | License & production rule |
|---|---|---|
| OpenStreetMap (OSM) | Download regional `.osm.pbf` (Geofabrik) → `tilemaker` / `planetiler` → OpenMapTiles `.mbtiles`; query live POIs via Overpass QL | ODbL: always display © OpenStreetMap contributors; never hammer public `tile.openstreetmap.org` for bulk offline downloads |
| CARTO | Drop-in MapLibre GL styles (Positron, Dark Matter, Voyager) for clean muted basemaps under heatmaps/telemetry; pairs with deck.gl & CARTO Maps API | Free basemaps require © CARTO © OpenStreetMap attribution; use CARTO enterprise/cloud key for high-volume commercial apps |
| Esri / ArcGIS | Ingest government ArcGIS REST FeatureServer / MapServer via `?f=geojson`; convert Esri `.shp` & File Geodatabase (`.gdb`) with `ogr2ogr`; ArcGIS World Imagery/Topo XYZ tiles | Public government FeatureServers are open data; Esri hosted basemaps require an ArcGIS Location Platform API key & forbid unauthorized bulk offline scraping |

**Choose the right basemap for the job:** use OSM + Planetiler/Tilemaker for
100% offline MBTiles, CARTO Dark Matter/Positron for clean web/dashboard
overlays, and ArcGIS REST / `.gdb` for authoritative county parcels &
public-land boundaries.

→ **Glenn — IndiOSINT, this is the parcel-source table the 4-pack never had.**
The Esri row names where county parcels actually come from (government
ArcGIS REST FeatureServer `?f=geojson`, or a `.gdb` via `ogr2ogr`) — Pack 9 §3
prints the commands. Two cautions: "public government FeatureServers are open
data" is generally true but varies by server — check the specific server's terms
before bulk ingest; and the ArcGIS `maxRecordCount` pagination rule (Pack 9 §4)
applies to every FeatureServer pull (often 1,000–2,000 features per page).
**Atlas:** the OSM row is the basemap-build source (Geofabrik regional
`.osm.pbf` → `tilemaker`/`planetiler` → OpenMapTiles `.mbtiles`) — the
concrete pipeline behind Pack 2's abstract "Raw GIS → tippecanoe" diagram.
**CARTO carve-out:** Positron/Dark Matter/Voyager are REMOTE style URLs
(`basemaps.cartocdn.com/gl/…-gl-style/style.json`). Golden Rule 8's CI gate
flags any `http(s)` URL in the offline `style.json` — CARTO styles belong in a
separate online style file, never in the offline one. Template 3 acknowledges
this with "(or CARTO Positron/Dark Matter when online)". **Meshtastic, again:**
the provider table covers OSM/CARTO/Esri licensing in detail and still never
mentions Meshtastic (Atlas #16) — the real distribution blocker remains
unmentioned in the Geo set.

**Pack 8 gaps:** no glyph-generation pipeline (the B6/C2 glyph half); the
`withClusterProperty` snippet's `Expression.sum(Expression.accumulated())`
shape is correct but the book never shows the matching cluster-layer filter
(`["has", "point_count"]` is in the table, not in a worked layer); "public
government FeatureServers are open data" is stated without the per-server
caveat; no mention of the `mapboxTileCountLimitExceeded` observer for the
OfflineManager path (Pack 5 §2 names the 6,000 limit but not the callback).

---

## Pack 9 — Field GPS, Compass, Provider ETL & GIS CI Gates (NEW)

*Tame multipath forest-canopy GPS spikes, align magnetic compass headings to
true north, ingest OSM/ArcGIS/CARTO cleanly, and catch broken offline maps in CI.*

### 9.1 Field GPS sanity & canopy spike filtering

Under dense tree cover or beside metal structures, Android GPS can emit a single
300-meter multipath jump that ruins track distance and triggers false geofences.
Always run a deterministic filter before persisting or plotting fixes.

```
Raw GNSS Fix → Accuracy + Speed → True North Fusion → Clean Track + UI
Fused / LocationMgr · acc ≤ 25m, v ≤ 55m/s · ROTATION_VECTOR + Decl. · Smooth Bearing Cone
```

Use `elapsedRealtimeNanos` (monotonic) rather than wall-clock
`System.currentTimeMillis()` when computing GPS speed deltas.

```kotlin
// Field GPS sanity filter: reject canopy spikes & stale fixes before plotting
data class GpsFilterState(var lastFix: Location? = null)
fun acceptFix(state: GpsFilterState, fix: Location, maxAccM: Float = 25f): Boolean {
    if (fix.accuracy <= 0f || fix.accuracy > maxAccM) return false
    val prev = state.lastFix ?: run { state.lastFix = fix; return true }
    val dtSec = (fix.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9
    if (dtSec <= 0.2 || prev.distanceTo(fix) / dtSec > 55.0) return false
    state.lastFix = fix; return true
}
```

→ **Glenn — IndiOSINT, this is the fix shape for the accuracy half of C1 —
but the audit's "every 2s" doesn't match current code.** Measured 5 Dec 2026:
`SpatialLoggingEngine.kt` requests updates at `MIN_TIME_MS = 10_000L` (10 s)
and `MIN_DELTA_METERS = 50f` (:101, :104), with a 50 m re-check in the callback
(:67) — no accuracy rejection, no lifecycle gate visible in this read. The Dec 4
Kotlin audit's C1 said "GPS every 2s with no lifecycle gate" — the 2 s figure
doesn't match the current 10 s constant; either the file changed since the audit
or C1 read a different call site. Re-check before re-filing C1 as written. What
Pack 9 newly supplies, regardless: accuracy ≤ 25 m reject, speed ≤ 55 m/s
reject, `elapsedRealtimeNanos` deltas. **HuntingDog already uses the monotonic
clock:** `FieldSensorRepository.kt` computes fix age from
`SystemClock.elapsedRealtimeNanos()` (:61, :89, :94) and records
`accuracyMeters` per fix — the house pattern Pack 9 prescribes. **Atlas:**
`AndroidLocationSource.kt` / `AndroidLocationEngine.kt` use `GPS_PROVIDER`
directly; no accuracy/canopy filter was found in this read — Pack 9 §1 is the
filter to add before fixes reach the track recorder or the geofence.

### 9.2 Compass heading, magnetic declination & battery tiers

| Field requirement | Android implementation | Common field failure |
|---|---|---|
| True North Heading | `TYPE_ROTATION_VECTOR` + `GeomagneticField.declination` | Ignoring declination causes up to 15°–20° bearing error in North America |
| Landscape / Tilted | `SensorManager.remapCoordinateSystem()` before `getOrientation` | Compass spins wildly when user tilts phone upright to sight a landmark |
| Circular Smoothing | Wrap angles on unit circle (`atan2(sin, cos)`) before EMA | Averaging 359° and 1° linearly snaps arrow to 180° South |
| All-Day Battery | `PRIORITY_HIGH_ACCURACY` only in active track foreground service | Leaving 1 Hz GPS active when screen sleeps drains 40% battery/afternoon |

→ **Glenn — Atlas, the declination half is already built; the throttle half is
not.** `MainActivity.kt:56` already uses `GeomagneticField`, and
`AndroidHeadingSource.kt:22` uses `TYPE_ROTATION_VECTOR` — Pack 9 §2's true-north
fusion is the shape Atlas follows. What Pack 9 §2 itself still does NOT address:
audit C15 — heading-up rotation is unthrottled at sensor rate
(`SENSOR_DELAY_UI`, every rotation-vector event forwarded,
`AtlasMap.kt:1042–1052` calls `rotateMap` → `moveCamera` on every tick).
**v1.1 UPDATE:** the deadband/throttle rule now exists in the book — in Pack 4
§4.4, not in Pack 9 (low-pass + ≥3° deadband, throttle ≤5 Hz; see "Changelog —
v1 → v1.1", Site 1, and D11 for the numbers question). C15 is still live in
code and still needs its fix; it is no longer true that "no deadband/throttle
rule exists anywhere in this book". The "40% battery/afternoon" figure is unsourced — treat as a warning,
not a measurement. The Sensors book is the deeper source for compass/GNSS
behavior; Pack 9 is the field checklist version.

### 9.3 OSM, Esri / ArcGIS & CARTO ingestion commands

Convert open OpenStreetMap extracts and county Esri/ArcGIS layers into
offline-ready WGS84 GeoJSON or vector MBTiles once on desktop, or plug CARTO's
clean GL styles directly into MapLibre.

```bash
# 1. OpenStreetMap (.osm.pbf -> OpenMapTiles vector MBTiles via Planetiler/Tilemaker)
tilemaker --input region-latest.osm.pbf --output region_osm.mbtiles \
  --config config-openmaptiles.json --process process-openmaptiles.lua

# 2. Esri / ArcGIS File Geodatabase (.gdb) or FeatureServer REST -> WGS84 GeoJSON
ogr2ogr -f GeoJSON -t_srs EPSG:4326 parcels.geojson county_data.gdb ParcelsLayer
curl -s "https://services.arcgis.com/.../FeatureServer/0/query?where=1%3D1&outFields=*&f=geojson" -o arcgis.geojson

# 3. CARTO Free Basemap Style URL (MapLibre GL vector: positron / dark-matter / voyager)
# https://basemaps.cartocdn.com/gl/dark-matter-gl-style/style.json
```

→ **Glenn — IndiOSINT, command 2 is the parcel-ingest command the 4-pack
never printed.** `ogr2ogr` from a county `.gdb` (needs GDAL's OpenFileGDB
driver, built in) or `curl ?f=geojson` from a FeatureServer — both reprojected
to EPSG:4326 before anything downstream. Command 1 is the OSM basemap build
(Geofabrik `.osm.pbf` → OpenMapTiles `.mbtiles`). Command 3 is a remote style
URL — online only, never in the offline `style.json` (see §8.3 carve-out).

### 9.4 Zero-device GIS CI verification gates

```python
# Zero-device GIS CI gate: verify offline style.json & MBTiles integrity
import json, sqlite3
style = json.load(open("app/src/main/assets/style_offline.json"))
bad = [v for v in (style.get("sprite", ""), style.get("glyphs", "")) if
       str(v).startswith("http")]
assert not bad, f"Remote asset leak in offline style: {bad}"
con = sqlite3.connect("app/src/main/assets/sample_region.mbtiles")
meta = dict(con.execute("SELECT name, value FROM metadata").fetchall())
assert {"name", "format", "bounds", "minzoom", "maxzoom"} <= meta.keys()
assert con.execute("SELECT COUNT(*) FROM tiles").fetchone()[0] > 0
print("GIS CI GATE PASSED:", meta["name"], meta["format"])
```

**Verify KML / GPX & ArcGIS pagination:** ArcGIS FeatureServers cap responses
at `maxRecordCount` (often 1,000–2,000 features). Paginate with `resultOffset` +
`resultRecordCount` until `exceededTransferLimit` is false. **Hardware
Airplane-Mode smoke gate:** before tagging a release, toggle Airplane Mode on a
physical phone, clear app cache, cold-launch the map, zoom from Z6 to Z18, and
confirm zero blank tiles, missing labels, or crash logs.

→ **Glenn — Atlas, this gate is the executable form of three audit findings —
and it is necessary but not sufficient.** The `http` leak assertion is Golden
Rule 8 in code (and the executable form of the 4-pack's "grep `style.json` for
remote URLs"). The metadata assertion is the build-time half of B3 (validate
`bounds`/`minzoom`/`maxzoom`/`format`) and B13 (scanner lists broken packs).
What the gate does NOT check, and the audit asks for: that every `asset://`
glyph/sprite path in `style.json` resolves to a real file (B6/C2 — the
directories are currently empty); that the style's `source-layer` names match
the pack's `vector_layers` (B5); that the pack's `minzoom`/`maxzoom` are
enforced at runtime (B4). Extend the gate with those three assertions before
adopting it — the printed gate alone would pass Atlas's current broken state
on the glyph half (no `http` leaks, but no glyphs either). **Note the gate's
own flaw:** `str(v).startswith("http")` also matches `https` (fine), but the
`sprite`/`glyphs` values are assumed to be strings — in the style spec they
are, so this holds. The gate runs with zero device (pure Python + sqlite3) —
it belongs in CI, not on the phone.

**Pack 9 gaps:** the deadband/throttle rule for heading-up rotation (Atlas C15)
now lives in Pack 4 §4.4 as of v1.1 (low-pass + ≥3° deadband, ≤5 Hz) — Pack 9
§2 itself still carries no throttle rule; the "40% battery/afternoon" figure is unsourced; the CI gate doesn't assert
`asset://` paths exist or `source-layer` names match (see §9.4); no
`mapboxTileCountLimitExceeded` observer for the OfflineManager path; the
`acceptFix` filter has no dwell-timer or hysteresis coupling to Pack 7's
geofence (the two halves are presented separately — wire them together: a fix
rejected by `acceptFix` must not advance the geofence dwell counter).
**v1.2 UPDATE:** Pack 8 §2 now *prescribes* the glyph-path CI assertion
("Assert in CI that `style.json` glyphs resolves to real `.pbf` files (not
empty `.keep` stubs)"), but the Pack 9 §4 gate code is unchanged — it still
asserts only no-`http` leaks, metadata keys, and tile count. The gate
extension still needs to be written (D14).

---

## Pack 10 — Visual Gallery, Superset Decoder & Master Index (REVISED)

*(3 pp, was Pack 4's 2 pp. The 4-pack's Pack 4 was "Visual Geospatial Gallery,
'What Do I Call That?' & Index" — same role, expanded.)*

### 10.1 Four production geospatial & MapLibre architectures

Four boxed wireframe cards (real boxes with arrows, not ASCII):

- **A. 100% Offline Field & OSM Topo App:** `OSM MBTiles+DEM` → `127.0.0.1
  Tiles` → `SQLite R*Tree` → `MapLibre GPU`; `Pins + Geofence`, Airplane OK.
  Packs 1, 3, 4 (Compose), 5 (Loopback), 7 (R*Tree), 8 (OSM).
- **B. Esri / ArcGIS + PMTiles Hybrid ETL:** `ArcGIS / .gdb` → `ogr2ogr + REST`
  → `Tippecanoe` → `PMTiles Range` → `Regional Pack`; `SHA-256 Sync`. Packs 2
  (PMTiles/GDAL), 5 (Delivery), 8 (Esri), 9 (ETL/CI).
- **C. 3D Terrain & Recon Elevation Stack:** `Terrain-RGB` → `Hillshade+3D` →
  `LOS / Profile`; `Lossless PNG`, `10 m Contours`, `Offline Math`. Packs 3
  (Hillshade), 6 (Terrain-RGB & Contours), 9 (Compass).
- **D. CARTO + Telemetry Analytics Stack:** `CARTO Style` → `Clusters/Heat` →
  `feature-state`; `Positron / Dark`, `SDF Sprites`, `0 ms Select`. Packs 1
  (GPX/KML), 7 (Simplify), 8 (CARTO/Clusters), 9 (GPS).

→ **Glenn — Atlas:** A is the atlas architecture (offline field app + loopback
+ R*Tree + OSM topo); C is the terrain half (DEM + hillshade + LoS — the
`TerrainProfile.kt` shape). **HuntingDog:** A as well (its packs + pins +
scent-cone are the field-app shape, minus the R*Tree half). **IndiOSINT:** B
(Esri parcels → PMTiles/ETL) + D's clustering half for dense tracts.
**Pathfinder:** none — no MapLibre integration; do not map these blueprints
onto the GM's fantasy grid.

### 10.2 "What Do I Call That?" — strict-superset decoder (24 rows)

**Verified row-by-row: all 13 original Pack 4 rows preserved + 11 new = 24. A
true strict superset — unlike the Graphics book's decoder regression, nothing
was dropped.**

| # | When you want to… | Call it this | Category | Pack |
|---|---|---|---|---|
| 1 | Fix pins plotting in the ocean / Antarctica | `[lon, lat]` vs `(lat, lon)` axis swap | Coords | 1 |
| 2 | Measure true meters between two GPS pins | Haversine / `distanceBetween` | Geodesy | 1 |
| 3 | Export waypoints + custom PNG icons | KMZ (zipped `doc.kml` + icons) | Formats | 1 |
| 4 | Export trail tracks with elevation & time | GPX (`<trk>` + `<wpt>`) | Formats | 1 |
| 5 | Query XYZ tiles inside an `.mbtiles` DB | TMS Y-Flip: `(1 << z) - 1 - y` | MBTiles | 2 |
| 6 | Fix corrupt/blank local vector MBTiles | `Content-Encoding: gzip` header | MVT PBF | 2 |
| 7 | Host a 10 GB map with zero tile server | PMTiles (HTTP Range) | Hosting | 2 |
| 8 | Turn a huge GeoJSON into offline tiles | `tippecanoe -zg -o out.mbtiles` | GIS CLI | 2 |
| 9 | Add 3D shaded-relief topo hills offline | `raster-dem` + `hillshade` layer | Terrain | 3 |
| 10 | Scale trail width smoothly as you zoom in | `["interpolate", …, ["zoom"]]` | Style JSON | 3 |
| 11 | Update live GPS dot with zero map flicker | `source.setGeoJson(...)` | Runtime | 3 |
| 12 | Stop map labels vanishing in Airplane Mode | Local `asset://` SDF PBF glyphs | Offline | 3 |
| 13 | Inspect pin metadata when user taps map | `queryRenderedFeatures(pt, id)` | Hit-test | 3 |
| 14 | **NEW** Stop map flickering inside Compose sheets | `textureMode(true)` + `LifecycleEventObserver` | Compose | 4 |
| 15 | **NEW** Serve local MBTiles cleanly over loopback | `127.0.0.1` + HTTP 204 + `noBackupFilesDir` | Storage | 5 |
| 16 | **NEW** Read exact elevation meters from offline map | Terrain-RGB lossless PNG + `gdal_contour` | DEM | 6 |
| 17 | **NEW** Query 100k+ offline pins in <1 ms | SQLite `USING rtree(...)` BBox index | Spatial | 7 |
| 18 | **NEW** Stop geofence alerts flapping near border | Ray-cast + hysteresis exit buffer | Geofence | 7 |
| 19 | **NEW** Group 5,000 pins & recolor SVG icons with live | `withCluster(true)` + `spreet --sdf` | Density | 8 |
| 20 | **NEW** Highlight tapped pin with zero GeoJSON rebuild | `setFeatureState()` + numeric Feature id | State | 8 |
| 21 | **NEW** Build offline vector maps from OpenStreetMap | `.osm.pbf` + `tilemaker` / `planetiler` | OSM | 8–9 |
| 22 | **NEW** Use clean light/dark basemaps for analytics | CARTO Positron / Dark Matter / Voyager | CARTO | 8–9 |
| 23 | **NEW** Pull county parcels from Esri / ArcGIS | ArcGIS REST `?f=geojson` / `ogr2ogr .gdb` | Esri | 8–9 |
| 24 | **NEW** Reject forest-canopy GPS spikes & fix north | accuracy ≤ 25 m + `GeomagneticField` | Field | 9 |

→ **Glenn:** rows 1, 5, 6, 11, 12 are still the atlas debugging checklist in
order: axis swap → Y-flip → gzip header → `setGeoJson()` → local glyphs. New
rows that land on live audit findings: 14 (Pack 4 embedding — Atlas uses
SurfaceView default, no `textureMode`), 15 (Pack 5 loopback — the B1/B9 fix
shape), 16 (Pack 6 DEM — the C1 source declaration), 17 (Pack 7 R*Tree — the
100k-pin path), 19–20 (Pack 8 clustering + feature-state — C17 and A13). Row
13 is the IndiOSINT tap-an-allotment path; rows 8/21/23 are the CadNSDI build
commands; row 7 is still the one row that does not apply to an offline-first
Android app (PMTiles is static web hosting).

### 10.3 Copy-ready AI prompt-builder templates

**TEMPLATE 1: KML/KMZ & GPX IMPORT/EXPORT MODULE** *(unchanged from the 4-pack)*
> Write a Kotlin/Python KML, KMZ, and GPX parser/exporter for [AppName]:
> - Enforce strict coordinate order: KML uses `"lon,lat,alt"` (no spaces after
>   commas), GeoJSON uses `[lon, lat]`, GPX uses `lat="..." lon="..."`.
> - Support KMZ ZIP extraction (reading `doc.kml` safely with zip-slip checks),
>   round exported coordinates to 5–6 decimals, and compute distances/bearings
>   with Haversine.

**TEMPLATE 2: OFFLINE OSM, Esri/ArcGIS & TERRAIN-RGB ETL** *(rewritten — was the
generic ogr2ogr/tippecanoe pipeline)*
> Create a reproducible offline GIS ETL script for a regional map pack:
> - Build OpenMapTiles vector MBTiles from `.osm.pbf` via tilemaker/planetiler,
>   ingest county Esri `.gdb` / ArcGIS FeatureServer (`?f=geojson`) via ogr2ogr
>   to EPSG:4326, and generate lossless PNG Terrain-RGB + 10 m contours.
> - Verify metadata (bounds, minzoom, maxzoom, format), TMS Y-flip tile rows,
>   and SHA-256 manifest before bundling.

**TEMPLATE 3: MAPLIBRE NATIVE ANDROID OFFLINE MAP & FIELD GPS** *(rewritten —
was the generic MapView lifecycle spec)*
> Implement an offline-first MapLibre Native Android Compose screen for
> [AppName]:
> - Wire MapView (`textureMode=true`) with `LifecycleEventObserver` +
>   `onLowMemory()`; load `style.json` pointing only to `127.0.0.1` MBTiles and
>   local `asset://` SDF glyphs + sprites (or CARTO Positron/Dark Matter when
>   online).
> - Use SQLite R*Tree viewport queries, GeoJSONSource clustering + in-place
>   `setGeoJson()`, 48 dp `queryRenderedFeatures()` hit-testing, and
>   canopy-filtered GPS fixes.

→ **Glenn — Atlas:** Template 1 is the spec for the *next* KML iteration after
the streaming-parser fix (KMZ + GPX + export + zip-slip checks — none of which
the current parser claims); Template 3 is the spec for the MapLibre screen the
atlas still needs if it doesn't have one. **Caution on Template 1:** its
"no spaces after commas" strictness contradicts the shipped parser's lenient
behaviour (§1.4) — if this template is ever pasted verbatim, the parser must
not be regressed to reject spaced coordinates. The zip-slip check it demands
(KMZ is a ZIP; never extract a `../` entry blindly) is genuinely new and worth
keeping — and the audit verified it is already satisfied
(`AndroidGisImporter.kt:145–215`, `normalizeArchivePath`). Template 2 is the
IndiOSINT parcel-build spec with a real source named. Template 3 is now the
full field-map spec — but note it names `textureMode(true)` and R*Tree and
clustering together, which no single Glenn app has today; HuntingDog has the
first two-thirds of it (textureMode + LifecycleEventObserver + onLowMemory +
`setGeoJson()` + `queryRenderedFeatures`, but no R*Tree, no clustering, no
48 dp box, no canopy filter). **Caution on Template 3:** its
`textureMode(true)` advice is proven on HuntingDog's 11.8.0/OpenGL — verify on
Atlas's 13.3.1/Vulkan before adopting there.

### 10.4 Top 8 Golden Rules for rock-solid offline maps & GIS apps (REVISED)

1. **Guard Axis Order:** GeoJSON/KML = `[lon, lat]`; Android/GPX = `(lat, lon)`.
2. **Always Flip Y for MBTiles:** apply `(1 << z) - 1 - y_xyz` on every SQLite lookup.
3. **Respect Gzipped MVT:** serve vector MBTiles with `Content-Encoding: gzip` & HTTP 204.
4. **Bundle Offline Assets:** ship local glyphs & SDF sprite so Airplane Mode keeps labels.
5. **Mutate Sources in Place:** call `setGeoJson()` or `setFeatureState()` on ticks/taps.
6. **Never Lossy-Compress DEMs:** use lossless PNG/WebP for Terrain-RGB elevation tiles.
7. **Respect Provider Licenses:** attribute OSM/CARTO; paginate ArcGIS REST & use API keys.
8. **Gate Offline URLs in CI:** assert zero http/https leaks in offline `style.json`.

→ **Glenn:** rules 1–5 are the 4-pack's rules 1–5 (3 gains "& HTTP 204", 5
gains "or `setFeatureState()`"). Rules 6–8 are NEW, replacing the 4-pack's
Overzoom / Haversine / Airplane Mode. The dropped rules are not deleted from
the book — Overzoom survives in Pack 5 §4, Haversine in decoder row 2 and Pack
1, Airplane Mode in Blueprint A and Pack 9 §4's smoke gate — but they are no
longer Top 8. Rule 6 is the Pack 6 lossless-DEM rule (a 1-bit Red error =
6,553 m). Rule 7 is the Pack 8 provider table in one line — and it is the
closest the Geo set ever gets to licensing, without ever naming Meshtastic
(#16). Rule 8 is Pack 9 §4's CI gate in one line. **Keep the 4-pack's Top 8 in
§10.6** — the Overzoom rule in particular is still the build-size decision for
every basemap, and dropping it from the Top 8 must not read as dropping it
from the practice.

### 10.5 Ten-pack Master Index (quick-jump map)

- **Pack 1:** WGS84 (4326) → Web Mercator (3857) → Z/X/Y diagram; `[lon, lat]`
  vs `(lat, lon)` axis-order rule; GeoJSON vs KML/KMZ vs GPX vs GeoPackage;
  GeoJSON & KML Placemark side-by-side templates; Haversine distance & 5-decimal
  GPS precision.
- **Pack 2:** Raw GIS → Tippecanoe/GDAL → Archive pipeline; `.mbtiles` SQLite
  schema & TMS Y-flip SQL query; gzipped PBF vector tile header gotcha; MBTiles
  vs PMTiles vs MVT vs Terrain-RGB; `ogr2ogr`, `tippecanoe` & `pmtiles convert` CLI.
- **Pack 3:** Sources → Style Layers → GPU Canvas diagram; data-driven
  `interpolate`, `match` & `filter` JSON; layer types `fill`, `line`, `circle`,
  `symbol`, `hillshade`; in-place `setGeoJson()` & MapView lifecycle; bundled
  offline glyphs/sprites & `queryRenderedFeatures`.
- **Pack 4:** `AndroidView` + `LifecycleEventObserver` embedding;
  `textureMode(true)` vs SurfaceView; camera padding & 48 dp touch box;
  `easeCamera` follow rules; style-readiness guard; `onLowMemory()` forwarding.
- **Pack 5:** 127.0.0.1 loopback tile server (TMS flip + gzip magic bytes +
  HTTP 204); storage comparison (MBTiles vs PMTiles vs OfflineManager, 6,000-tile
  default); atomic `.part` install into `noBackupFilesDir`; disk-budget table.
- **Pack 6:** Mapbox vs Terrarium Terrain-RGB decode formulas; lossless-PNG rule;
  `gdal_contour` + tippecanoe contour pipeline; layer-stack order;
  `fill-extrusion`; LoS / track-profile recipe.
- **Pack 7:** SQLite `rtree` viewport/radius queries; ray-casting
  point-in-polygon; hysteresis geofence; Douglas-Peucker, forward azimuth,
  destination point, antimeridian split; raw-vs-simplified track split.
- **Pack 8:** Supercluster `withCluster(true)` + rollup properties;
  `spreet --sdf` SDF sprites; heatmap crossfade; `setFeatureState()`;
  OSM / CARTO / Esri provider table + license rules.
- **Pack 9:** Canopy GPS spike filter (accuracy ≤ 25 m, speed ≤ 55 m/s);
  `elapsedRealtimeNanos`; true-north fusion (`TYPE_ROTATION_VECTOR` +
  `GeomagneticField`); battery tiers; OSM/Esri/CARTO ingestion commands;
  zero-device Python CI gate + Airplane-Mode smoke gate.
- **Pack 10:** 4 production geospatial architectures; 24-row strict-superset
  decoder; 3 copy-ready prompts (KML/MBTiles/MapLibre — Templates 2–3
  rewritten); revised Top 8 Golden Rules; complete 10-pack cross-reference index.

### 10.6 Retained: the 4-pack's Top 8 Golden Rules (superseded, not deleted)

1. **Guard Axis Order:** GeoJSON/KML = `[lon, lat]`; Android/GPX = `(lat, lon)`.
2. **Always Flip Y for MBTiles:** apply `(1 << z) - 1 - y_xyz` on every SQLite lookup.
3. **Respect Gzipped MVT:** serve vector MBTiles with `Content-Encoding: gzip`.
4. **Bundle Offline Assets:** ship local glyphs & sprite so Airplane Mode never hides labels.
5. **Mutate Sources in Place:** call `setGeoJson()` instead of recreating layers on GPS ticks.
6. **Overzoom Vector Tiles:** stop building at Z14 and let MapLibre overzoom cleanly to Z20.
7. **Use Haversine Math:** compute distances & bearings on a sphere, never flat degree math.
8. **Test in Airplane Mode:** verify zero remote URLs in `style.json` on real field hardware.

---

## Per-project application (where each pack lands hardest)

| Project | Pack 1 | Pack 2 | Pack 3 | Pack 4 | Pack 5 | Pack 6 | Pack 7 | Pack 8 | Pack 9 | Pack 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| **Sovereign Atlas Engine** | Axis-order contract at the KML→Android boundary; KML `lon,lat,alt` template is the parser's input shape; 5–6 decimal rounding for exports | **The basemap half**: MBTiles SQLite schema + TMS-flip SQL is the lookup; gzip-PBF header if tiles are ever served locally; `ogr2ogr`/`tippecanoe` build the basemap on PC | **The render half**: `vector` basemap source + `geojson` overlay source, layer Z-order, `setGeoJson()` GPS updates, `asset://` glyphs, MapView lifecycle, `queryRenderedFeatures` taps | **The embedding spec Atlas lacks**: `textureMode(true)` vs current SurfaceView default; `LifecycleEventObserver` + `onLowMemory()` (C12); 48 dp touch box (C16); `padding(...)` form unverified — see §4.3 | **The loopback fix shape**: B1/B9 — gzip header + 204 + `Cache-Control`; `noBackupFilesDir` is the third G2 candidate (backup rules don't exclude `offline_packs`); atomic install is the B7 shape | Mapbox decode already built (`DemEngine.kt:92`, `MapboxDemDecoder.kt:14`); Terrarium explicitly unsupported; `raster-dem` source declaration is the C1 fix shape; hillshade 0.45–0.6 vs Atlas's stacked 1.0 + 0.8 (C3) | R*Tree is new — the 100k-pin path (A5/A7); ray-cast is the off-screen tract test; Douglas-Peucker is the render-side complement to the vertex cap | Clustering closes C17; `setFeatureState()` is the A13 fix shape; `spreet --sdf` is the sprite half of B6/C2; glyph half now HAS a pipeline in v1.1 (`fontnik`/`build-glyphs`, §8.2 — dirs still empty in code, D12) | Canopy filter is new for Atlas GPS; declination already built (`MainActivity.kt:56`); C15 throttle now prescribed in v1.1 Pack 4 §4.4 (3°/5 Hz vs audit's 0.5–1°/10 Hz — D11), still unbuilt in code; §9.4 CI gate is the executable B3/B6/B13 check (extend it first) | Blueprints A + C are the atlas architecture; decoder rows 1/5/6/11/12 + new 14/15/16/17/19/20 are the debug checklist; Templates 1 & 3 are the next-build specs |
| **HuntingDog** | Same axis contract; `point(lat, lon)` helper is the single swap site; default camera `LatLng(46.0, -94.5)` z6.0 (central MN) | MN regional packs built on PC; `mbtiles:///` + `pmtiles://file://` via resource transform (no loopback server) | Four `GeoJsonSource`s updated in place; `circleColor(Expression.get("color"))` per-pin data-driven color; no `symbol`/`hillshade` yet | **Already implements it**: `textureMode(true)` + `LifecycleEventObserver` + `ComponentCallbacks.onLowMemory()` + `addOnDidFailLoadingMapListener` + resource-transform URL gate — the in-house reference; missing only the 48 dp box | Already follows the storage rule (`noBackupFilesDir/map_packs`); no loopback server — the native `mbtiles://` path instead | Entirely new ground: no Terrain-RGB, no hillshade, no `raster-dem` | R*Tree + Douglas-Peucker are the breadcrumb-track rules (raw 1 Hz fixes vs simplified render track); ray-cast is the stand/blind geofence shape | No clustering, no `setFeatureState` — dense pins are individual dots; `spreet --sdf` is the icon path if pins ever need icons + labels | Monotonic clock already the house pattern (`FieldSensorRepository` uses `elapsedRealtimeNanos` for fix age); canopy filter + declination fusion are the additions | Blueprint A is the HuntingDog architecture (minus R*Tree); Template 3 is two-thirds implemented |
| **IndiOSINT** | Haversine for allotment distances; BBOX `[minLon, minLat, maxLon, maxLat]` viewport filter; GeoJSON pin template for a tract | **CadNSDI pipeline**: polygons → `ogr2ogr` 4326 → `tippecanoe -zg --drop-densest-as-needed` → vector MBTiles; verify `metadata` (`bounds`, `minzoom`, `maxzoom`, `format=pbf`) | `fill` layer for parcel polygons, `circle`/`symbol` for pins, `match` expressions to colour tracts by status, `queryRenderedFeatures` for tap-a-tract metadata | No MapView in IndiOSINT — MapLibre hits are transport-only (`SecureHttpClientProvider` installs the tile transport); Pack 4 does not land | Not applicable (no packs, no loopback) | Not applicable (no DEM path) | **The parcel path**: R*Tree viewport queries over thousands of tracts; ray-cast point-in-polygon for unrendered tracts | Esri row is the parcel source (FeatureServer `?f=geojson` / `.gdb`); clustering for dense tract views | **The C1 fix shape**: canopy filter (accuracy ≤ 25 m) + `elapsedRealtimeNanos` — but the audit's "every 2s" doesn't match the current 10 s / 50 m constants; re-check before re-filing | Template 2 is the parcel-build spec (now with a real source named); decoder rows 2/8/13/21/23; Golden Rules 1/2/7 |
| **Pathfinder God** | **NO MapLibre integration — do not file geo material here.** The GM map is a non-georeferenced fantasy grid (zero `maplibre`/`mbtiles`/`GeoJson` hits, re-verified 5 Dec 2026). The 4-pack notes' Pathfinder rows were aspirational only. | — | — | — | — | — | — | — | — | — |
| **LexiForge / Vision-Engine / Tagger** | No direct application — no maps in these apps as specced | None | None (MapView lifecycle pattern rhymes with the Kotlin notes' lifecycle rules, but that is the Kotlin set's ground, not this one's) | None | None | None | None | None | None | None |

### IndiOSINT allotment geometry — the acreage rule, restated for maps

The handbook gives the rendering tools; the facts come from Glenn's records, and
the map must never blur them:

- **BLM patent MV-0660-379, Indian Allotment 1331: 640 acres**, signed 26 Sep 1907
  (Moses One Feather, Pine Ridge). Render the full-patent polygon only with the
  640-acre figure.
- **IIM tract 344 1331-C is a 160-acre split portion** of that allotment. It gets
  its own polygon, its own `fill`, its own label — **never present 1331-C as the
  full patent, and never label it 640 acres**.
- In practice: two `fill` features (or two `match` branches on one `fill` layer),
  distinct colours/labels, with `queryRenderedFeatures` returning the tract's own
  acreage on tap. The `match` expression in §3.2 is the mechanism; the acreage
  figures are Glenn's, not the handbook's. Pack 7's ray-cast is the off-screen
  version of the same test ("is this point inside 1331 or inside 1331-C").

### HuntingDog — the second MapLibre app, mapped to this handbook

HuntingDog (`~/workspace/repos/HuntingDog`, main `631fa79`) is the offline-first
Kotlin Android outdoors companion — MN atlas, MapLibre offline maps, tactical
pins, field sensors — and it is the book's Pack 4 made concrete:

- **Pack 4, implemented:** `NativeMapCanvas.kt` (180 lines) — `textureMode(true)`
  + `LifecycleEventObserver` with started/resumed state sync + `ComponentCallbacks`
  `onLowMemory()` forwarding + `addOnDidFailLoadingMapListener` + a `FileSource`
  resource transform that rewrites any non-local URL to
  `asset://map/blocked-resource` (runtime enforcement of Golden Rule 8 — the book
  only gates it in CI). Copy this file's pattern, not the book's snippet, when
  porting Pack 4 to Atlas (the book's snippet double-calls `onDestroy()`).
- **Pack 3, implemented:** four `GeoJsonSource`s (`vault-pins`, `public-lands`,
  `vault-tracks`, `scent-cone`) updated in place with `setGeoJson()`; tap via
  `queryRenderedFeatures(point, "tactical-pins")` (bare point — no 48 dp box
  yet); `circleColor(Expression.get("color"))` data-driven per-pin color.
- **Pack 5, implemented (storage half):** packs in `noBackupFilesDir/map_packs`
  (`FieldViewModel.kt:75`) — the book's recommended location. No loopback server;
  packs served via MapLibre's native `mbtiles:///` + `pmtiles://file://` schemes.
- **Packs 6/7/8, new ground:** no Terrain-RGB, no hillshade, no R*Tree, no
  clustering, no `setFeatureState`, no geofence, no Douglas-Peucker. The
  breadcrumb track renders full 1 Hz fixes — the Douglas-Peucker split (raw for
  stats, simplified for render) is the next step.
- **Pack 9, half implemented:** `FieldSensorRepository.kt` already uses
  `SystemClock.elapsedRealtimeNanos()` for fix age and records accuracy per fix;
  the canopy filter itself (accuracy ≤ 25 m, speed ≤ 55 m/s) is not yet applied.
- **Version split:** HuntingDog pins `org.maplibre.gl:android-sdk:11.8.0`
  (OpenGL ES); Atlas pins 13.3.1 (Vulkan default); latest stable 13.8.0. Any
  shared MapLibre guidance must be tested on both backends.

---

## Relation to the Kotlin Android, Python/SQLite & Sensors handbooks

**Overlap — same rules, two angles.** No contradictions found where they touch
the same ground:

- MapView lifecycle forwarding (`onStart`/`onResume`/`onPause`/`onStop`/
  `onLowMemory`/`onDestroy`, `AndroidView` + `DisposableEffect`) — this set
  names the methods and now supplies the full Pack 4 spec; the Kotlin notes
  (Pack 2 §2.2/§2.6) supply the lifecycle mechanics (`SavedStateHandle`,
  `collectAsStateWithLifecycle`, `repeatOnLifecycle`). Use both: this set for
  *what* to forward, Kotlin set for *how* lifecycle works. The Atlas audit's
  C18 (non-lifecycle-aware collection drives style reloads — `collectAsState()`
  on map-driving flows) is the Kotlin side of the same contract.
- Room/SQLite — this set's only SQLite content is the MBTiles `metadata` +
  `tiles` schema, one `SELECT`, and now the Pack 7 R*Tree virtual table. The
  SQL/SQLite notes govern everything else (WAL, migrations, `VACUUM INTO`,
  FTS5). The Kotlin notes' Room guidance (explicit `Migration`, `@Upsert`,
  SSOT) is the shape *if* tile/overlay data ever goes through Room — this set
  asserts "easy SQL queries & Room integration" for MBTiles without showing any
  of it, and the Atlas audit verified there is no Room in the tile path.
- 16 KB alignment / R8 / ADB / release hardening — Kotlin notes Pack 3 and the
  Gradle book only. This set says nothing about any of it; an Atlas APK still
  needs all of it (audit D2/D3).
- Python/CLI — the Python notes cover wrapping CLIs and SQLite from Python;
  this set supplies the actual `ogr2ogr` / `tippecanoe` / `pmtiles` /
  `tilemaker` / `gdal_contour` / `spreet` command lines to wrap. Pack 9 §4's
  CI gate is a Python script — the Python notes' `subprocess` + `sqlite3`
  patterns are how it gets invoked from CI.
- Sensors / GNSS / CameraX — Pack 9's GPS/compass material overlaps the
  [Sensors notes](android-sensors-gnss-camerax-master-handbook-notes.md)
  (GNSS + `elapsedRealtimeNanos` age math, compass + declination, field
  testing). The Sensors book is the deeper source (test matrices, accuracy
  thresholds, MGRS/UTM, SunCalc); Pack 9 is the field checklist version. Where
  they disagree, the Sensors book's device-verified numbers win — Pack 9's
  "accuracy ≤ 25 m" matches the Sensors book's Pack 1 threshold, but the Sensors
  book also records the 20f-vs-25f internal inconsistency, so treat 25 m as the
  working value, not gospel. The Sensors book's Atlas B2 finding (two pack
  directories) is now extended by Pack 5's third candidate — see §5.3.

**Genuinely new in this set (not in the Kotlin, Python, SQL, or Sensors sets):**
the whole geospatial layer — EPSG:4326 vs 3857 and the ±85.05° clamp, the slippy
Z/X/Y pyramid and Z14 ≈ 10 m/px, the `[lon, lat]` vs `(lat, lon)` axis-order
bug, GeoJSON/KML/KMZ/GPX/GeoPackage format selection, the KML `lon,lat,alt`
no-spaces convention, Haversine vs flat math, 5–6 decimal ≈ 1.1 m precision,
the MBTiles SQLite schema and TMS Y-flip SQL, the gzipped-PBF
`Content-Encoding: gzip` gotcha, MBTiles vs PMTiles vs MVT vs Terrain-RGB,
`ogr2ogr`/`tippecanoe`/`pmtiles convert`, MapLibre Sources → Layers → GPU,
data-driven `interpolate`/`match`/`filter` expressions, the five layer types,
`setGeoJson()` in-place mutation, bundled `asset://` SDF glyphs/sprites,
`queryRenderedFeatures`, GeoJSON clustering, overzooming Z14→Z20, the
KML/MBTiles/MapLibre prompt templates — **and now:** the Compose embedding
spec (`textureMode`, `LifecycleEventObserver`, 48 dp touch box), the loopback
tile server (127.0.0.1 + HTTP 204 + gzip magic bytes), the `noBackupFilesDir`
pack-storage rule with atomic install, the disk-budget table, Terrain-RGB
Mapbox/Terrarium decode formulas, the `gdal_contour` contour pipeline,
`fill-extrusion`, SQLite R*Tree viewport queries, ray-casting point-in-polygon,
hysteresis geofencing, Douglas-Peucker, Supercluster rollups,
`setFeatureState()`, `spreet --sdf` SDF sprites, the OSM/CARTO/Esri provider
table with license rules, the canopy GPS spike filter, true-north fusion, and
the zero-device Python GIS CI gate. **v1.1 adds two more:** the heading-up
throttle prescription (Pack 4 §4.4 — low-pass + ≥3° deadband, ≤5 Hz) and the
offline PBF glyph pipeline (Pack 8 §2 — `fontnik` / `build-glyphs`,
256-codepoint blocks). Both are detailed in "Changelog — v1 → v1.1".

**How they pair:** the Kotlin set is the **language + architecture + build
layer**; this set is the **map layer** that sits on top of it in exactly two
apps (Atlas and HuntingDog), with IndiOSINT as a secondary consumer (parcels +
GPS logging, no MapView). For Atlas, load both — Kotlin notes for what holds
the app up, these notes for what it draws. For HuntingDog, the same pairing
holds, with this set's Pack 4 as the already-implemented reference.

---

## Corrections, gaps & caveats

### Retained from the 4-pack (all still hold — the reprint fixed none of them)

1. **No date/version printed anywhere.** Cite as "undated, version-agnostic"
   rather than assigning a date. No MapLibre, tippecanoe, GDAL, or PMTiles
   version is pinned — verify current releases before copying any CLI flag
   behaviour that could have changed (notably `tippecanoe -zg` defaults and
   `pmtiles convert` options). Verified live 5 Dec 2026: MapLibre Android
   latest stable is 13.8.0; Atlas pins 13.3.1, HuntingDog pins 11.8.0.
   **v1.1:** partially addressed in metadata only — the v1.1 PDF carries real
   Title/Author metadata naming the patch, but still no date and still no
   dependency versions pinned.
2. **Meshtastic licensing is the real Atlas blocker and this handbook never
   mentions it.** The set says "zero API-key lock-in" and "open-source" about
   MapLibre, which is true of MapLibre (BSD-licensed) — but the Atlas cannot
   distribute an SDK/APK until the Meshtastic licensing issue (#16, with #10
   and #9 also open; main `ec1b005` at audit time) is resolved. Nothing in this
   handbook moves that blocker. Do not read "open-source maps" as "ready to
   ship". The 10-pack adds provider licensing (Golden Rule 7, Pack 8) and still
   never names Meshtastic. **v1.1 re-verified 5 Dec 2026: zero `meshtastic` hits
   in the whole v1.1 text — still unmentioned.**
3. **KML "no spaces after commas" vs the shipped parser — the parser is more
   lenient, correctly.** Handbook: strict `lon,lat,alt`. Atlas
   `KmlStreamingParser.kt:632–639`: splits on whitespace, splits on `,`,
   `trim()`s each part — spaced coordinates parse fine. Do not regress the
   parser to enforce the handbook's producer-side convention, and do not paste
   Template 1 verbatim without that carve-out. The Atlas audit re-verified
   this (correction 1) and filed A18: the lenient behavior has no test pinning
   it. **Do not reintroduce `KmlStreamingParserV5.kt`** — that filename was
   Phoenix's own error, fixed everywhere; there is no V5 file in the tree.
4. **"Room / JSON" in Blueprint B is unexplained.** The 4-pack's card B showed
   KML/GPX → "Room / JSON" → GeoJSON, but no section said what Room does in
   that path. Treat it as "local store", not as a requirement that KML go
   through Room. (The 10-pack's Blueprint B is a different card — Esri/ArcGIS +
   PMTiles Hybrid ETL — and the "Room / JSON" box is gone. The KML-parser goal
   is parser work, not Room work.)
5. **"Easy SQL queries & Room integration" for MBTiles is asserted, never
   shown.** No Room entity, DAO, or integration code appears. The one SQL
   statement in the set (§2.2) is raw SQLite. Do not assume the atlas reads
   tiles through Room — the audit verified there is no Room in the tile path.
   (Pack 7's R*Tree snippet is raw SQLite too — Room would need a `@RawQuery`
   or manual `SupportSQLiteDatabase` path.)
6. **`mbtiles://` is used but never defined.** Template 3 points `style.json`
   at "local `mbtiles://` tiles" with no scheme definition, no example
   `sources` block, and no MapLibre Android dependency coordinates anywhere in
   the set. The integration layer (Gradle artifact, version, `MapView` import,
   style-JSON `sources` block) must come from MapLibre's own docs. HuntingDog's
   code now defines the scheme by usage (`mbtiles:///` + `pmtiles://file://`
   passed through a `FileSource` resource transform,
   `NativeMapCanvas.kt:68`); Atlas uses `mbtiles://file://…` in
   `MapStyleSync.kt:88` for the initial style.
7. **No `OfflineManager` / downloaded packs in Pack 3.** "Offline" in Packs
   1–3 always means *bundled* `.mbtiles` / `asset://` glyphs. Pack 5 §2 now
   covers `OfflineManager` (built-in downloader, verified 6,000-tile default
   limit) — but as a *caching* story, not a pack story. If the atlas ever needs
   downloadable map regions (as opposed to a shipped basemap file), the
   `OfflineManager` path is the one to take, and it is still untested in
   Glenn's code (zero hits in Atlas).
8. **PMTiles is a web-hosting answer, not an offline-Android one.** Decoder
   row 7 ("host a 10 GB map with zero tile server") and Template 2's optional
   `pmtiles convert` assume static HTTP hosting with Range requests. For the
   offline-first Atlas APK they buy nothing; don't build a PMTiles path for
   the phone. (HuntingDog's `pmtiles://file://` usage is the local-file
   exception, not the hosted form.)
9. **GeoJSON "heavy above ~20 MB" is an undated rule of thumb.** Directionally
   right (GeoJSON is verbose JSON; the overlay should stay small), but the 20 MB
   figure has no measurement behind it in the text. The atlas's streaming KML
   parser exists precisely because overlay files can be large — the runtime
   GeoJSON should still be the *parsed, filtered* subset, not a whole-file dump.
10. ** `tippecanoe` property survival is unaddressed.** `-zg
    --drop-densest-as-needed` thins dense geometry; the handbook never says how
    to guarantee a key property (e.g. an allotment number, a tract ID) survives
    simplification into the tile. For IndiOSINT parcels, verify the property is
    present in the built tile before shipping the archive — don't assume.
11. **No `gdal_translate` command line.** Named in the pipeline diagram (§2.1)
    as the raster/DEM builder, but no invocation is printed. Raster/DEM builds
    need GDAL's own docs. (Pack 6 adds `gdal_contour` but still no
    `gdal_translate`.)
12. **"5 decimals ≈ 1.1 m" and "30%+ size cut" are the handbook's figures.**
    The 1.1 m figure is correct at the equator (5 decimals ≈ 1.11 m) and
    *better* (smaller) at Minnesota latitudes since longitude degrees shrink
    with `cos(lat)`; the 30%+ size cut is plausible but unmeasured in the text.
    Treat the rounding rule as sound and the percentage as guidance.
13. **Z14 ≈ 10 m/px, Z0 = 1 tile, Z = 0..22** are the handbook's pyramid
    figures as printed; standard slippy-map values, consistent with the TMS
    spec. No contradiction with anything in Glenn's notes.
14. **Physical file order is Pack 10, 1, 2, 3, 4, 5, 6, 7, 8, 9** (not 1–10).
    Cite pack numbers, not PDF page numbers, when pointing someone at a
    section. (The 4-pack's order was Pack 4, 1, 2, 3.)
15. **Layout scrambling is minor and recoverable.** Worst: Pack 10 decoder
    split across pp. 1–2, Pack 3 §2 JSON wrapping mid-token, Pack 1 §1 diagram
    columns interleaving. All figures and code above are the reconstructed
    forms; no section required a visual re-read.

### New in the 10-pack (verified against Glenn's code 5 Dec 2026)

16. **Pack 5 adds a THIRD pack directory — G2 gets harder, not easier.**
    Atlas has two directories already (audit B2, still live):
    `filesDir/offline_packs` (`AppServices.kt:91`,
    `PACK_JOURNAL_DIR = "offline_packs"`, `OfflinePacks.kt:16`) vs
    `getExternalFilesDir("mbtiles")` (`AndroidOfflineMapRepository.kt:40`).
    Pack 5 prescribes a third: `noBackupFilesDir/tiles`. HuntingDog already
    uses the book's location (`noBackupFilesDir/map_packs`,
    `FieldViewModel.kt:75`). New evidence for G2, verified in code: Atlas's
    `backup_rules.xml` / `data_extraction_rules.xml` exclude ONLY
    `atlas_chat_outbox.xml` — `filesDir/offline_packs` is NOT excluded, so Auto
    Backup (25 MB per-app quota) chokes on multi-hundred-MB packs exactly as
    Pack 5 warns. `getExternalFilesDir` is excluded from Auto Backup by
    default; `noBackupFilesDir` is never backed up. Ranking on backup behavior
    alone: `noBackupFilesDir` > `getExternalFilesDir` > `filesDir`. G2 must
    now pick among three, and the book never acknowledges the choice.
17. **MIME-type inconsistency between the two books.** 4-pack §2.2 says
    `Content-Type: application/x-protobuf`; 10-pack Pack 5's `serveTile` says
    `application/vnd.mapbox-vector-tile`; Atlas's `MbtilesCache` returns
    `application/x-protobuf` (audit B8). Both are accepted by MapLibre in
    practice — pick one and pin it; the P4 fix should use the MIME the cache
    already emits. Pack 5's magic-byte gzip detection (`0x1f 0x8b`) is the more
    robust of the two header strategies since it doesn't trust metadata.
18. **Pack 4's `CameraPosition.Builder().padding(0.0, 0.0, 0.0, …)` is
    unverified as printed.** No `CameraPosition.Builder().padding(...)` usage
    exists in either repo (all `.padding(` hits are Compose
    `Modifier.padding`), and the SDK's `Builder` exposes `padding(double[])` —
    an array, not four doubles. Do not paste §4.3's camera snippet verbatim;
    confirm the overload against 13.3.1 first (or pass
    `doubleArrayOf(0.0, 0.0, 0.0, sheetHeightPx.toDouble())`). The rest of the
    snippet checks out. No Android SDK on this VM, so this could not be
    compile-checked — flag it as unverified, not as wrong. **v1.1 re-verified:
    still printed verbatim in Pack 4 §3.**
19. **Pack 4's snippet double-calls `onDestroy()`.** The observer handles
    ON_DESTROY → `mapView.onDestroy()` AND `onDispose` calls `onDestroy()` —
    two paths to the same call. HuntingDog's `NativeMapCanvas.kt` avoids it
    with started/resumed flags and a single `onDestroy()` in `onDispose`.
    Copy HuntingDog's version, not the book's. **v1.1 re-verified: still
    printed verbatim in Pack 4 §1 (ON_DESTROY branch + `onDispose`).**
20. **Pack 4 never mentions the style-load failure listener.** Atlas has zero
    failure listeners (audit C1/C6 — a failed style load = infinite splash);
    HuntingDog registers `addOnDidFailLoadingMapListener` and surfaces a
    failure string. The book's Pack 4 is incomplete on this point — the
    HuntingDog pattern is the Atlas fix shape.
21. **Pack 6's Terrarium half does not apply to Atlas.** Mapbox decode is
    already built (`DemEngine.kt:92`, `MapboxDemDecoder.kt:14`, with tests);
    Terrarium is explicitly rejected
    (`AndroidOfflineMapRepository.kt:74–75`). Do not wire a Terrarium decoder.
    The book presents the two encodings as co-equal options without saying
    when to pick which.
22. **Pack 5's loopback snippet and `installTilePack` are sketches, not
    drop-ins.** `TileResponse` is the book's invented type;
    `downloadWithRangeResume` and `sha256Hex` are undefined helpers. The
    shapes are right (TMS flip, gzip magic bytes, 204, `.part` + SHA-256 +
    atomic rename) — the helpers still need writing.
23. **Pack 9's CI gate is necessary but not sufficient for Atlas.** It asserts
    no `http` leaks in `style.json` and metadata keys + tile count > 0 — but
    it does NOT assert that `asset://` glyph/sprite paths resolve to real
    files (B6/C2 — the directories are currently empty), that the style's
    `source-layer` names match the pack's `vector_layers` (B5), or that
    `minzoom`/`maxzoom` are enforced at runtime (B4). The printed gate would
    pass Atlas's current broken state on the glyph half. Extend it with those
    three assertions before adopting.
24. **Pack 9's "40% battery/afternoon" is unsourced.** Treat as a warning, not
    a measurement. Likewise Pack 5 §4's disk-budget numbers (25–85 MB vector
    topo, 350–900 MB satellite raster) are unsourced planning ranges.
25. **IndiOSINT C1's "every 2s" doesn't match current code.** Measured 5 Dec
    2026: `SpatialLoggingEngine.kt` requests updates at `MIN_TIME_MS = 10_000L`
    (10 s) and `MIN_DELTA_METERS = 50f` (:101, :104), with a 50 m re-check in
    the callback (:67) — no accuracy rejection, no lifecycle gate visible in
    this read. Either the file changed since the Dec 4 Kotlin audit or C1 read
    a different call site. Re-check before re-filing C1 as written. Pack 9 §1
    is still the fix shape for the accuracy half.
26. **~~No deadband/throttle rule for heading-up rotation anywhere in the
    book.~~ FIXED in v1.1 (Pack 4 §4.4).** Atlas C15 (unthrottled rotation at
    sensor rate, `SENSOR_DELAY_UI`, every event → `rotateMap` → `moveCamera`)
    was unaddressed by Packs 4 and 9 alike in v1. The v1.1 book now prescribes
    low-pass smoothing + ≥3° deadband + throttle `easeCamera()` ≤5 Hz — but the
    numbers differ from the audit's suggested ~0.5–1° / ~10 Hz, "60 Hz compass
    tick" is imprecise for `SENSOR_DELAY_UI`, and Atlas calls `moveCamera()`,
    not `easeCamera()`. C15 is still live in code (re-verified 5 Dec 2026).
    Full detail + D11 in "Changelog — v1 → v1.1", Site 1.
27. **Pack 7's R*Tree assumes a SQLite-backed overlay store Atlas doesn't
    have.** Atlas overlay features live in `GeoJSONSource`s, not in a
    Room/SQLite table — adopting R*Tree means adding a spatial index table
    alongside the overlay store. The book's snippet is raw SQLite; Room would
    need a `@RawQuery` or manual `SupportSQLiteDatabase` path. The ray-cast
    also assumes valid closed rings (audit A8 — no minimum ring size, no
    winding normalization in either parser).
28. **Pack 8's clustering changes the tap contract.** A tap on a cluster
    returns a cluster feature (with `point_count`), not a pin — the handler
    must branch on `["has", "point_count"]` before calling
    `getStringProperty("id")`. Atlas's tap-id contract (audit C9/C23) must be
    settled first or the cluster tap path inherits the same dual-channel id
    confusion. `setFeatureState()` likewise rides on numeric feature IDs.
29. **~~The glyph half of B6/C2 still has no pipeline in any book.~~ FIXED in
    v1.1 (Pack 8 §2, named).** Pack 8's `spreet --sdf` (verified real:
    flother/spreet 0.14.0, `--sdf`/`--retina`/`--unique`/`--recursive`) closes
    the sprite half. The glyph half now has a named pipeline: `fontnik` /
    `build-glyphs`, `glyphs/{fontstack}/{range}.pbf` 256-codepoint blocks, TTF/OTF
    input in `assets/` — verified real 5 Dec 2026 (mapbox/node-fontnik,
    `build-glyphs <fontstack> <output dir>`). The v1 note's "font-maker" name is
    superseded — the correct tool is fontnik. Caveats: no command line printed,
    no version pinned, the CI gate still doesn't assert glyph paths exist, and
    the Atlas glyph directories (`glyphs/.keep`, `sprites/.keep`) are still
    empty in code. Full detail + D12 in "Changelog — v1 → v1.1", Site 2.
30. **Version split across the family (verified live 5 Dec 2026).** Atlas pins
    `org.maplibre.gl:android-sdk:13.3.1` (`app/build.gradle:154`) — Vulkan by
    default since 13.0.0. HuntingDog pins `11.8.0`
    (`app/build.gradle.kts:84`) — OpenGL ES. Latest stable is 13.8.0 (Maven
    Central). Atlas is two minors behind; HuntingDog is two majors behind.
    Pack 4's `textureMode` advice is proven on HuntingDog's 11.8.0/OpenGL —
    verify TextureView + Vulkan on Atlas before adopting there. Any shared
    MapLibre guidance must be tested on both backends.
31. **Pack 9 §1 and Pack 7 §2 are presented separately but must be wired
    together.** A fix rejected by `acceptFix` (canopy spike) must not advance
    the geofence dwell counter — otherwise a single multipath jump both plots
    wrong AND arms the geofence. The book never states the coupling.

---

## Decisions for Glenn (→ Glenn lines, collected)

- **G2 (Atlas audit, restated with new evidence):** canonical pack directory —
  now a three-way choice: `filesDir/offline_packs` (current tile cache),
  `getExternalFilesDir("mbtiles")` (current repository), or
  `noBackupFilesDir/tiles` (Pack 5's prescription, already HuntingDog's
  choice). Backup behavior now ranks `noBackupFilesDir` first (Atlas's backup
  rules don't exclude `offline_packs`; Auto Backup's 25 MB quota chokes on
  packs). Migration of existing user files is part of the decision.
- **G1 (Atlas audit):** style model — per-feature properties + `match`
  expressions vs. per-feature layers (audit A2: KML `<Style>` silently
  dropped; Pack 8's `setFeatureState()` is a third option for selection state
  only, not for authored styles).
- **G3 (Atlas audit):** glyph/sprite sourcing — vendor real SDF PBF glyphs +
  a sprite sheet (Pack 8's `spreet --sdf` covers sprites; the glyph pipeline
  is still unsourced in every book), or generate at build time; plus a CI/gate
  check that every `asset://` path in `offline_style.json` exists (Pack 9 §4's
  gate needs extending first — see correction 23).
- **G5 (Atlas audit):** `addLayerBelow` device verdict — the repo's own
  comments disagree ("both forms render on device" vs. the standing fact that
  it produces non-painting layers). Pack 4 doesn't mention it; the audit's fix
  is plain `addLayer` in fixed install order.
- **MapLibre version split:** Atlas 13.3.1 (Vulkan) vs HuntingDog 11.8.0
  (OpenGL ES) vs latest 13.8.0. Bump HuntingDog, bump Atlas, or pin both where
  they are and test shared guidance on both backends? Any bump is a
  device-verified decision, not a drive-by.
- **Pack 4 adoption for Atlas:** `textureMode(true)` (SurfaceView
  punch-through vs. frame latency on the 4 GB Moto G — device check) +
  `LifecycleEventObserver` + `onLowMemory()` (C12) + failure listener (C1/C6).
  Copy HuntingDog's `NativeMapCanvas.kt`, not the book's snippet (double
  `onDestroy`, unverified `padding(...)` form).
- **Pack 5 adoption for Atlas:** loopback-server corrections (gzip header,
  204 for missing tiles, distinct quota-exhausted signal — B1/B9) + atomic
  pack install with SHA-256 (B7) + pack-cap enforcement (B10). All three are
  independently shippable; the audit's suggested first batch (P1+P2+P4) already
  covers the directory + terrain + gzip thirds.
- **Pack 6 scope for Atlas:** contours pipeline (`gdal_contour` +
  `tippecanoe`) — new build artifact, needs a PC-side job; `fill-extrusion`
  for no-fly zones — new layer type, needs a `height_m` property source.
  Terrarium is out (explicitly unsupported in code).
- **Pack 7 adoption:** R*Tree index table alongside the overlay store
  (Atlas/HuntingDog) vs. parcel viewport queries (IndiOSINT, the textbook
  case). Which repo first? IndiOSINT's parcels are the cleanest fit; Atlas's
  100k-vertex path is the most urgent.
- **Pack 8 adoption:** clustering on the waypoint/marker overlay sources
  (Atlas C17, HuntingDog dense pins) — but only after the tap-id contract
  (C9/C23) is settled, since cluster taps branch on feature identity.
- **Pack 9 adoption:** canopy filter for Atlas GPS + IndiOSINT logging
  (accuracy ≤ 25 m) — and re-check C1's "every 2s" against the current 10 s /
  50 m constants before re-filing. CI gate adoption for Atlas: extend with the
  three missing assertions (correction 23) first.
- **IndiOSINT C1 re-check:** the audit's "GPS every 2s" vs. the measured
  10 s / 50 m — which call site did C1 read, and is the lifecycle-gate half
  still open?
- **Pathfinder:** no decision — there is no MapLibre integration to decide
  about. Do not approve geo work against Pathfinder on the basis of this book.
- **D11 (v1.1, Atlas C15 throttle numbers):** book's ≥3° deadband + ≤5 Hz vs
  the audit's ~0.5–1° + ~10 Hz. Glenn's call; device-verified on the Moto G
  either way. Note `moveCamera` (Atlas's actual call) vs the book's
  `easeCamera`. Full detail in "Changelog — v1 → v1.1", Site 1.
- **D12 (v1.1, glyph pipeline adoption):** adopt `fontnik`/`build-glyphs` as
  the build-time glyph job? Which fontstack, which ranges (Latin-only `0-255`
  or wider), where the job lives (PC script/CI) — and extend the Pack 9 §4 CI
  gate to assert every `asset://` glyph/sprite path in `offline_style.json`
  resolves. Full detail in "Changelog — v1 → v1.1", Site 2.
- **D13 (v1.1, audit lens):** **recommend a DELTA track, not a full re-audit**
  — the book changed in exactly two sites, both already mapped to live audit
  findings (C15, B6/C2-glyph-half). Delta: (a) C15 fix plan with D11's numbers;
  (b) glyph pipeline end-to-end verification + B6/C2-glyph-half fix plan with
  D12's choices; (c) re-confirm the still-wrong items (Meshtastic 0 hits,
  double-onDestroy, padding form) so the next full audit inherits them.
