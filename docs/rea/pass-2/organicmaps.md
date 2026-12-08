# REA Pass 2 — Deep Pass: Organic Maps (candidate #6)

- **Candidate:** Organic Maps — https://github.com/OrganicMaps/organicmaps
- **Target:** GhostMan612/Metro-IntelliTrip, master `9685075`, Apache-2.0
- **Pass 1 rank:** #6 (16,257 stars, pushed 2026-12-07, license Apache-2.0 read from LICENSE text)
- **Pass 2 checked:** 2026-12-07 (America/Chicago)
- **Method:** direct live reads via `gh api` (repo contents + releases). Every file cited below was read as file text through the GitHub contents API at the commit below, except where marked "search-index" (GitHub code-search results, not file reads). No code was copied into any repo. No builds, commits, pushes, PRs, or merges.

## 0. Identity checked

| Field | Value |
|---|---|
| HEAD SHA | `389c466cf6c90d229cf2256b011a822fe6f36cee` |
| HEAD date | 2026-12-04T22:56:03Z ("Release notes 2026.12.02") |
| Default branch | `master` |
| Latest release | `2026.12.02-5-android`, published 2026-12-02T23:48:55Z |
| Stars at check | 16,260 (pass 1: 16,257) |
| Repo size | ~10.3 GB (`size` 10,276,072 KB — includes test data, fonts, prebuilt maps in `data/`) |
| Pushed at | 2026-12-07T20:02:19Z |
| Release cadence (recent) | 2026-07-23, 2026-08-27, 2026-09-29, 2026-11-11, 2026-12-02 — roughly monthly |

## 1. License — VERIFIED live

- `LICENSE` (10,280 bytes, blob `5431dc12a1a08538a658cbc512941cea40b758b4`) is the **full standard Apache License 2.0 text**, read head-to-tail via the contents API (sections 1–9 plus the Appendix). **Verdict: code is Apache-2.0 — REUSABLE CODE conditions apply.**
- `NOTICE` (read in full): Copyright 2020 My.com B.V. (Mail.Ru Group); Copyright 2020–2026 Organic Maps Contributors. It states binary data files (`.mwm`, `.twm`) are under a **separate license** (see `DATA_LICENSE.txt`), and that most libraries in `3party/` and `tools/osmctools` carry their own licences — check each `LICENCE`/`COPYING`/`NOTICE` file. It also asks (not a licence condition, but a stated request) that any project reusing the source or UI include a visible, human-readable mention of "Organic Maps Project" with a clickable link to https://organicmaps.app in About / Main Menu, and says white-label use requires contacting `legal@organicmaps.app`.
- **GitHub API quirk:** `gh api repos/OrganicMaps/organicmaps` returned `"license": "NOASSERTION"` even though the LICENSE file text is plainly Apache-2.0. The file text governs; the API field is wrong/missing here. Do not cite the API field as the licence.
- `LICENSES/` directory holds third-party licence texts (Apache-2.0, BSD-2/3-Clause, MIT, ISC, Zlib, ODbL-1.0, BSL-1.0, SGI-B-2.0, SZ3, plus Windows LGPL-3.0/GPL-3.0 for Qt 6). A `.reuse/dep5` file and `data/copyright.html` carry the full copyright-notice list.
- **Third-party notices relevant to reuse:**
  - `3party/` includes HarfBuzz, FreeType, ICU, Boost headers, expat, pugixml, zlib-ng, minizip, glm, earcut, stb_image, googletest, and others — each under its own licence; any lift must check the specific subdirectory's licence, not the top-level Apache-2.0.
  - Windows builds bundle Qt 6 (LGPL-3.0 or GPL-3.0) — Android/KMP work is unaffected.

### 1a. The data licence is the real constraint — NOT the code licence

`DATA_LICENSE.txt` (read in full) governs the **compiled binary data files** (`.mwm` maps, `.twm` terrain, `packed_polygons.bin`, other `.bin` files), which are a **separate licence from the source code**:

- Contents: OSM data (ODbL), Wikipedia text (CC BY-SA 4.0), Sonny's LiDAR DTMs (CC BY 4.0), SRTM/ASTER, Copernicus WorldDEM-30 (© DLR/Airbus, all rights reserved), ETOPO 2022 (NOAA), GB Code-Point/Northern Ireland postcodes (OGL), US Census TIGER.
- `.mwm` / `packed_polygons.bin` are **Produced Works under ODbL**.
- Conditions: (1) clear visible attribution "Map data © OpenStreetMap and Organic Maps" **on the map and in About / Main Menu**, with clickable links to https://organicmaps.app and https://openstreetmap.org/copyright; (2) **no redistribution/embedding of the binary files without that attribution**; (3) **no white-labelling / rebranding without explicit written permission** (`legal@organicmaps.app`).
- **Consequence for Metro:** Metro's own `docs/OFFLINE_BASEMAP_LICENSING.md` (master, read live) states the app "does not bundle, host, or redistribute any basemap archive or style" and that an importer/distributor must clear the licence themselves. Shipping OM's `.mwm` files inside Metro-IntelliTrip would violate both that posture and the DATA_LICENSE white-label clause. **Do not bundle, host, or redistribute OM `.mwm`/`.twm`/`.bin` files.** Any use of OM map data would need the attribution UI plus, for white-label, written permission — a Glenn decision, not an engineering default.

## 2. What the repo is (architecture in one paragraph)

Organic Maps is a **C++ core + thin platform shells** app. The map engine lives in `libs/` (`drape` + `drape_frontend` rendering, `indexer` feature model, `map` framework, `search`, `storage`, `routing`, `transit`, `generator` for building maps, `platform`, `base`, `coding`, `geometry`), with `android/` (Java + JNI, `android/app` + `android/sdk`) and `iphone/` shells, a `qt` desktop app, and `tools/python/maps_generator/` driving the C++ `generator_tool`. The Android app is Java/Kotlin-adjacent UI over JNI into the C++ core — there is **no Kotlin/KMP code to lift**. This shapes every verdict below: the portable value is almost entirely **design patterns and small self-contained logic**, not copyable implementation.

## 3. (a) Offline vector-tile storage format + download/update model

### 3.1 The `.mwm` format — a single-file, multi-section offline map

- One `.mwm` file per region ("country"), where "country" means one file defined by a boundary polygon in `data/borders/*.poly`, not necessarily a geographic country. The world is segmented into manageably small downloadable files; there are two special files, `World.mwm` and `WorldCoasts.mwm` (small simplified world + coastline water cover, used when no regional map is downloaded yet). Both ship in the repo under `data/` as test/sample data.
- **Minnesota granularity (search-index + borders listing):** the metro area is split across several files — `data/borders/US_Minnesota_Minneapolis.poly`, `US_Minnesota_Rochester.poly`, `US_Minnesota_North.poly`, `US_Minnesota_Saint Cloud.poly` (52 code-search hits for "Minnesota", including `data/countries.json`, `data/countries_meta.txt`, `data/hierarchy.txt`). A Minneapolis rider would need at least the Minneapolis file; the Twin Cities are not one file. (Exact per-file byte sizes were not read.)
- Each `.mwm` is a multi-section container (`libs/indexer/data_header.hpp`, `dat_section_header.hpp`): a `DataHeader` records map type (`World` / `WorldCoasts` / `Country`), geometry coding params, bounding rect, and up to 4 geometry scales. Sections inside one file cover geometry, search indexes, routing, transit, cities/boundaries, altitude, etc. — i.e. **one file carries rendering + search + routing + transit together**, unlike Metro's split (PMTiles/MBTiles basemap + GTFS zip + separate indexes).
- `tools/python/maps_generator/README.md` (read): maps are built by the Python `maps_generator` driver around the C++ `generator_tool` from OSM PBF (default Geofabrik extracts), with per-country boundary polygons, optional coastline generation, and custom regions cut from a GeoJSON polygon. **Version lock stated in the README: "Use the `generator_tool` and application from the same release. The application does not support maps built by a generator_tool newer than the app."** Metro would inherit the same lock if it ever generated its own `.mwm` files.
- **Metro format gate:** Metro accepts only PMTiles v3 / Android-validated MBTiles + MapLibre style JSON v8 (`docs/OFFLINE_BASEMAP_LICENSING.md`); unknown formats are rejected. `.mwm` is **not an accepted Metro format** today. Adopting it would be a format decision (Glenn), not a code lift.

### 3.2 The download/update state machine — the most portable pattern in the repo

`libs/storage/` (read: `storage.hpp`, `storage_defines.hpp`, `downloading_policy.hpp`, `diff_scheme/` listing + `diff_types.hpp`, `diff_scheme_loader.hpp`):

- **Per-region status enum** (`storage::Status`): `OnDisk` (up to date), `NotDownloaded`, `Downloading`, `Applying` (diff being applied), `InQueue`, `OnDiskOutOfDate` (an update is ready per the server's country list), `DownloadFailed` (no internet), `UnknownError`, `OutOfMemFailed`. A separate `NodeStatus` aggregates leaf statuses up a tree (group node = Downloading if any leaf is downloading, else InQueue / Error / OnDiskOutOfDate / OnDisk / NotDownloaded / Partly). Error codes distinguish `NoInetConnection` from `UnknownError` and `OutOfMemFailed` — i.e. **no-network is a first-class, named state**, not a generic failure.
- **Download queue + progress:** `NodeAttrs` tracks per-node total/local/downloading counters and byte progress separately for map (`.mwm`) and terrain (`.twm`) — terrain is a separate, shareable download. `DownloaderService` / `DownloaderNotifier` / `DownloaderAdapter` on Android expose queue, progress, and status icons.
- **Update model — full file OR binary diff:** `libs/mwm_diff/diff.hpp` defines `MakeDiff(old, new, diffPath)` and `ApplyDiff(old, new, diffPath, cancellable)` with result `Ok / Failed / Cancelled`; `libs/storage/diff_scheme/` (`diff_scheme_loader.hpp`, `diffs_data_source.cpp`, `diff_types.hpp`) tracks per-country diff info `{size, version, isApplied}` and the device's current data version plus a per-map version map (`LocalMapsInfo { m_currentDataVersion, m_localMaps }`). The `Applying` status exists precisely because an update can be a small diff applied locally instead of a full re-download.
- **Downloading policy** (`downloading_policy.hpp`): cellular downloads are **off by default** (`m_cellularDownloadEnabled = false`); failed downloads auto-retry at most **3 times** via a 20-second deferred task (`kAutoRetryCounterMax = 3`, `m_autoRetryWorker(20s)`); `IsDownloadingAllowed()` gates the queue. This is a small, self-contained policy class — the closest thing to liftable logic in the storage layer, though it is C++ and would need a Kotlin rewrite, not a copy.
- **Catalog metadata:** `data/countries.json` (region tree) + `data/countries_meta.txt` (per-region ISO 3166 alpha-2/3, languages, timezone, driving side) drive the downloader UI, including localized names and synonyms (`data/countries_synonyms.csv`, `downloader_search_params.hpp` — the downloader itself is searchable by name/synonym).
- **What was NOT verified:** the server-side update-check cadence/endpoint (how the app learns `OnDiskOutOfDate` — the `countries.txt` version list fetch) and whether diff updates are actually served in production vs. full re-downloads. A GitHub code-search for the update-check call timed out once on TLS (transient, not a 429) and was not retried exhaustively; the diff **infrastructure** is verified in source, its **production availability** is not.

### 3.3 Findings — storage

| # | Pattern (paraphrased) | Verdict | Metro file it would touch |
|---|---|---|---|
| OM-S1 | Named per-region offline states incl. `OnDiskOutOfDate`, `Applying`, and a distinct `NoInetConnection` error (vs. generic failure) | **IDEAS-ONLY** — state-machine design; Metro already has its own store types | `core/atlas-offline/.../OfflineBasemapStore.kt`, `OfflineRegistry.kt`, `StalenessModel.kt` (extend staleness/status vocabulary; add an explicit `Applying`-style state if Metro ever does incremental basemap updates) |
| OM-S2 | Binary-diff updates: small versioned diff applied locally to the old file instead of full re-download (`MakeDiff`/`ApplyDiff`, per-map version map, `Applying` status) | **IDEAS-ONLY** — C++ diff engine + server-side diff generation; not portable to KMP, and Metro's format is PMTiles/MBTiles, not `.mwm` | `core/atlas-offline/.../StalenessModel.kt`, `OfflineBasemapStore.kt`; analog for GTFS: `core/atlas-gtfs-static/.../StaticFeedRefresher.kt`, `StaticFeedBinaryCache.kt` (versioned incremental refresh is the transferable idea, not the diff bytes) |
| OM-S3 | Cellular-off-by-default + max-3 auto-retries on a 20 s deferred task | **IDEAS-ONLY** (tiny policy; rewrite in Kotlin if adopted, do not port C++) | `core/atlas-offline/.../BasemapPolicy.kt` (Metro's download policy — check whether it currently has a cellular gate / retry cap at all) |
| OM-S4 | One file per region + `World`/`WorldCoasts` fallback maps so the map is never blank | **IDEAS-ONLY** — Metro's split is PMTiles + GTFS; the fallback-map idea maps to a bundled minimal basemap | `core/atlas-offline/.../BasemapPolicy.kt`, `app/.../MbtilesTileServer.kt`; product decision (bundle a tiny fallback PMTiles vs. online CARTO fallback, which Metro currently uses when the package is removed) |
| OM-S5 | Copying `.mwm`/`.twm` files or the `generator_tool` into Metro | **DO NOT REUSE** — DATA_LICENSE bars redistribution without attribution and white-label without written permission; Metro's format gate rejects `.mwm`; generator/app version lock | — (Glenn decision if ever revisited; needs `legal@organicmaps.app` + a format ADR) |
| OM-S6 | Minnesota split across 4+ `.mwm` files (Minneapolis / Rochester / North / Saint Cloud) | **IDEAS-ONLY / caution** — region-file granularity is a UX fact: multi-file scope must be atomic per trip | `core/atlas-scope/.../ScopeEngine.kt`, `DefaultScopeResolver.kt` (scope = set of files, not one file; partial scope must be visible, as OM's `Partly` group status is) |

## 4. (b) Map rendering pipeline (vs. Metro's MapLibre renderer)

### 4.1 What OM renders with — Drape, not MapLibre

- OM does **not** use MapLibre. Rendering is its own OpenGL/Vulkan engine: `libs/drape/` (GPU buffers, shaders, `font_texture`, `glyph_manager`) + `libs/drape_frontend/` (`frontend_renderer`, `drape_engine`, `backend_renderer`, `route_renderer`, `traffic_renderer`, `transit_scheme_renderer`, `tile_background_renderer`, `postprocess_renderer`, `overlays_tracker`). `FrontendRenderer` holds one render layer per depth layer, each layer holding render groups (one per tile + render state), each group holding render buckets (vertex-array buffers + optional overlay handles). Tiles are requested/rendered per viewport (`requested_tiles.hpp`, `map_data_provider.hpp`).
- **Styles are MapCSS, compiled to binary:** `docs/STYLES.md` (read in full): human-editable `data/styles/default/include/*.mapcss` (Basemap, Roads, Icons, Subways, labels), light/dark/vehicle variants, priority files for overlays vs. lines vs. areas (`priorities_4_overlays.prio.txt`, `priorities_3_FG/2_BG-top/1_BG-by-size`), compiled by `tools/unix/generate_drules.sh` into `.bin` drules (`data/drules_default.bin`, `drules_merged.bin`, `drules_vehicle.bin`, `drules_outdoors.bin`). Icons are SVG in `data/styles/default/{light,dark}/symbols/`, packed into skin files by `generate_symbols.sh`. Changing a zoom threshold can require rebuilding a map's visibility/scale index with `generator_tool --generate_index`.
- **Metro incompatibility:** Metro styles are MapLibre style JSON v8 validated by `BasemapStyleValidator` (`core/atlas-offline/.../BasemapStyleValidator.kt`). OM's MapCSS→drules pipeline is a **different styling system**; its style files cannot be consumed by MapLibre, and its renderer cannot be dropped into `MapLibreMapRenderer.kt`. The transferable idea is the *compiled-style + explicit priority-order* concept, not any file or code.

### 4.2 Labels / glyphs — directly relevant to Metro Geo D14

- `libs/drape/glyph_manager.hpp` (read): `GlyphManager` selects a font per Unicode codepoint from a configured font list using Unicode-block tables (`m_uniBlocks`, whitelist/blacklist params), shapes text via `ShapeText(utf8, lang)` (RTL flag `m_isRTL`, vertical-layout `yAdvance`), and serves glyph images as **SDF** (`GetGlyphImage(key, sdf)`). `TextMetrics` keeps an inline 16-glyph buffer — comment notes ~94% of OSM labels are ≤16 glyphs after shaping — with heap spill for longer labels.
- **Bundled fonts** (`data/fonts/`, listed): Noto Naskh Arabic, Noto Sans Bengali/Hebrew/Malayalam/Thai, Noto Serif Devanagari, DejaVu Sans, Droid Sans Fallback, Jomolhari, Padauk, Khmer OS, Code2000, Roboto Medium, plus `organic_maps_emoji.ttf`, `unicode_blocks.txt`, `whitelist.txt`, `blacklist.txt`, and ICU data `icudt78l.dat`. Shaping stack in `3party/`: **HarfBuzz + FreeType**.
- **Geo D14 relevance:** OM solves multilingual label rendering by **bundling fonts + per-Unicode-block font selection + SDF glyph atlas**, entirely offline. Metro's own style validator *rejects* styles with remote HTTP(S) `glyphs`/`sprite` URLs (`docs/OFFLINE_BASEMAP_LICENSING.md`), so Metro has the same problem OM solved — but OM's solution is C++ (HarfBuzz/FreeType/JNI) and cannot be lifted into KMP. The idea (bundle a glyph set / local glyphs endpoint, per-script font fallback) is the takeaway; the implementation would be a fresh Metro design (e.g. local glyphs served over the same loopback mechanism as MBTiles), not a port.

### 4.3 Findings — rendering

| # | Pattern (paraphrased) | Verdict | Metro file it would touch |
|---|---|---|---|
| OM-R1 | Custom GL/Vulkan renderer (Drape) with depth-layered render layers → tile render groups → vertex buckets + overlay handles | **IDEAS-ONLY** — C++ engine; Metro is committed to MapLibre (ADR-002) | `core/atlas-map-android/.../MapLibreMapRenderer.kt`, `core/atlas-map/.../TransitRenderPipeline.kt` (only as a layering-order reference) |
| OM-R2 | MapCSS text styles compiled to binary drules + explicit priority files for overlays/lines/areas; light/dark/vehicle style sets | **IDEAS-ONLY** — incompatible with MapLibre style JSON v8 | `core/atlas-offline/.../BasemapStyleValidator.kt` (priority-order idea for transit overlays vs. basemap labels) |
| OM-R3 | Bundled multi-script fonts + per-Unicode-block font selection + HarfBuzz shaping + SDF glyph atlas, fully offline | **IDEAS-ONLY** — C++ stack, not KMP-portable; the *bundled-glyphs* idea is the value | **Geo D14**: `core/atlas-map-android/.../MapLibreMapRenderer.kt`, `core/atlas-offline/.../BasemapStyleValidator.kt` (local glyphs instead of remote `glyphs` URL — fresh design, not a port) |
| OM-R4 | Built-in transit-scheme + traffic + route renderers in the frontend (incl. `transit_scheme_renderer`, `Subways.mapcss`) | **IDEAS-ONLY** — transit rendering concept only; OM's transit data is OSM-derived, Metro's is GTFS | `core/atlas-map/.../TransitRenderPipeline.kt`, `RenderModels.kt`, `app/.../MapCanvas.kt` |

## 5. (c) Offline-first UX posture

- **The app is usable with zero connectivity once maps are on disk.** Search, rendering, routing, and place pages all run against local `.mwm` indexes; the network is needed only to download/update maps (and for online-only extras). There is no "online mode" the app degrades *from* — offline is the default state, which is the opposite of Metro's current posture (online CARTO style is the fallback when the offline package is removed).
- **No-maps / not-ready handling:** `android/app/.../MapPlaceholderActivity.java` (read, head) is a dedicated placeholder screen shown while maps are not ready — it waits on `MapsReadiness` and opens the map only when ready (`mOpenMapWhenReady`), with a continue button for display handoff. The downloader UI is a full subsystem (`android/app/.../downloader/`: `DownloaderActivity`, `DownloaderFragment`, `DownloaderAdapter`, `DownloaderService`, `DownloaderNotifier`, `DownloaderStatusIcon`, `CountrySuggestFragment`, `OnmapDownloader`, `MapManagerHelper`) — per-region download, queue, progress, and status presentation, plus in-map country suggestions (`CountrySuggestFragment`) when the user pans into an undownloaded region.
- **Degraded-mode messaging is status-driven, not banner-driven:** the storage state machine names the failure (`NoInetConnection`, `OutOfMemFailed`, `DownloadFailed`) and the UI surfaces per-region status + retry; downloads are explicitly user-initiated per region, cellular-gated, and auto-retried ≤3 times (see §3.2).
- **World fallback:** with no regional map, the bundled `World.mwm`/`WorldCoasts.mwm` still render a coarse world + coastlines — the map is never blank.

| # | Pattern (paraphrased) | Verdict | Metro file it would touch |
|---|---|---|---|
| OM-U1 | Offline is the default; network only for map download/update — no "online mode" to fall back from | **IDEAS-ONLY** — posture, not code; inverts Metro's current online-fallback | `docs/OFFLINE_MODEL.md`, `core/atlas-offline/.../BasemapPolicy.kt`, `app/.../MapCanvas.kt` |
| OM-U2 | Dedicated "maps not ready" placeholder screen gated on a readiness signal, opening the map only when ready | **IDEAS-ONLY** (small pattern; Metro would implement natively) | `app/.../MapCanvas.kt`, `app/.../MapChrome.kt` (degraded-mode / not-ready messaging; cf. `app/.../MbtilesOfflineTest.kt`) |
| OM-U3 | Per-region status + named no-network error + user-initiated download with cellular gate and bounded auto-retry | **IDEAS-ONLY** | `app/.../MapChrome.kt` (degraded-mode messaging), `core/atlas-offline/.../BasemapPolicy.kt` |
| OM-U4 | In-map suggestion to download the region under the viewport (`CountrySuggestFragment`) | **IDEAS-ONLY** | `app/.../MapChrome.kt`, `app/.../MapFeatureSheet.kt` (prompt to install the basemap/GTFS scope covering the viewport) |

## 6. (d) Search / offline geocoding (Metro stop-search gap)

- `libs/search/` (read: `geocoder.hpp`; listings): a full offline geocoder running against indexes **inside the `.mwm` files** (generated at map-build time) plus `cities_boundaries_table`, postcode points, and a categories cache.
- **Layered-graph design** (from the `Geocoder` class comment, paraphrased): a query is tokenised (with synonyms); each token partition maps to a search class (POI, building, street, city, state…); layers are linked into a graph where an edge means geometric containment (building on street, street in city, city in state); results are the lowest-layer features reachable from the highest layer. Entry points: `GoEverywhere()` and `GoInViewport()` (viewport-constrained search), with a pivot rect, optional device position, category/cuisine filters, and preferred types. Supporting machinery: approximate string matching (Levenshtein DFA), streets matcher, features-layer path finder, ranking/pre-ranking, `categories.txt` / `synonyms.txt` for POI categories and query synonyms.
- **Transit data inside the map:** `libs/transit/transit_types.hpp` (read): the `.mwm` carries a transit section (`TRANSIT_FILE_TAG`) with stops, gates, edges, transfers, lines, shapes, and networks (`TransitHeader`, 36 bytes; `kTransitVersion = 0`) built from **OSM route relations** — not GTFS. OM can therefore render/search transit stops from the map file alone, but its transit graph is OSM-derived and version 0.
- **Metro mapping — the gap is real but the code is not liftable:** Metro has **no stop search**; OM shows what a complete offline search looks like (token layers + containment graph + viewport mode + synonyms + fuzzy match). However: (1) the engine is C++; (2) its indexes are generated by `generator_tool` at `.mwm` build time — Metro would need a GTFS-derived equivalent index, not OM's; (3) OM's transit section is OSM-derived and must never be treated as a substitute for authoritative Metro Transit GTFS (schedules, stop IDs, realtime).

| # | Pattern (paraphrased) | Verdict | Metro file it would touch |
|---|---|---|---|
| OM-G1 | Layered token→feature graph with containment edges (building→street→city→state) + `GoEverywhere` / `GoInViewport` modes | **IDEAS-ONLY** — design for a future stop/place search index | New: stop-search index over GTFS static (no Metro file exists yet); nearest existing: `core/atlas-gtfs-static/.../StopTimeIndex.kt`, `InMemoryStaticTransitProvider.kt` |
| OM-G2 | Synonyms + fuzzy (Levenshtein DFA) matching + category/cuisine filters, all offline | **IDEAS-ONLY** | Same future stop-search surface; `app/.../ExploreScreen.kt` (search UI entry point) |
| OM-G3 | Transit stops/lines/networks embedded in the map file (OSM route relations, v0) | **IDEAS-ONLY, with a warning** — do not treat OSM transit as GTFS | `core/atlas-map/.../TransitRenderPipeline.kt` (stop rendering), `core/atlas-domain/.../StaticTransit.kt` (GTFS remains authoritative) |
| OM-G4 | Copying `libs/search` (Geocoder, indexes) into Metro | **DO NOT REUSE** — C++ core, JNI-bound, indexes are `.mwm`-build-time artefacts | — |

## 7. What is actually portable? (honest summary)

- **Directly reusable code: effectively none.** The valuable parts are all C++ (`libs/storage`, `libs/search`, `libs/drape`, `libs/indexer`, `generator`) behind JNI; Metro is Kotlin/KMP (JVM + WasmJS + Android). The only files small and self-contained enough to even discuss are trivial enums/policy constants (`storage_defines.hpp`, `downloading_policy.hpp`) — and those are a **rewrite in Kotlin**, not a copy; copying them buys nothing over writing the same 30 lines from the design.
- **Ideas-only, high value:** (1) the named offline state machine with `OnDiskOutOfDate` / `Applying` / `NoInetConnection`; (2) versioned binary-diff updates; (3) cellular-off-by-default + bounded retry policy; (4) bundled multi-script fonts + SDF glyph atlas for offline labels (Geo D14); (5) layered-graph offline search with viewport mode; (6) World-fallback + maps-not-ready placeholder UX; (7) per-region downloadable scope with a `Partly` aggregate status.
- **Do not reuse:** OM `.mwm`/`.twm`/`.bin` data files (DATA_LICENSE + Metro's no-redistribution posture + format gate); `libs/search`, `libs/drape`, `generator_tool` (C++, wrong format, wrong stack); any `3party` library without checking its individual licence.

## 8. Open Metro decisions — untouched

Per the task: RAPTOR D5, fares D6, traffic D10 are **not settled** by anything here. OM has a routing core (`libs/routing`, `libs/routing_common`) and a `traffic/` lib, but neither was deep-read (out of scope: map/offline pillar only) and neither would settle a Metro decision — OM routing is OSM/car-pedestrian/bicycle-oriented, not GTFS-RAPTOR, and its traffic feed is a separate online service. No recommendation is made on D5/D6/D10.

## 9. What stayed unverified

- **On-device behaviour:** no build, no run, no install — all findings are source reads. Actual offline rendering, download UX, and search quality were not exercised.
- **Update-check cadence/endpoint:** how/when the app fetches the server country list that marks maps `OnDiskOutOfDate`; one code-search attempt hit a transient TLS handshake timeout (not a 429) and was not retried exhaustively. Diff **infrastructure** verified; diff **availability in production** not verified.
- **Full `.mwm` binary layout:** `DataHeader` + section headers read; the complete section table (exact tags/offsets for search/routing/transit sections) was not parsed byte-by-byte.
- **Per-file sizes / download sizes** for the Minnesota `.mwm` files and the current data version; `countries.json` was confirmed to contain Minnesota entries via code search, not read in full.
- **First-run prompt strings:** the exact first-run "download maps" prompt copy in Android strings was not read (downloader UI structure verified from file listings + `MapPlaceholderActivity`).
- **Search ranking quality / performance:** engine structure read; ranking behaviour and latency not measured.
- **No HTTP 429 encountered** during this pass; no verdict depends on a rate-limited fetch. All verdicts rest on direct `gh api` file reads unless marked "search-index".

## 10. Sources (all live, 2026-12-07)

- Repo metadata + HEAD commit + releases: `gh api repos/OrganicMaps/organicmaps`, `.../commits?per_page=1`, `.../releases?per_page=5`, `.../releases/latest`.
- `LICENSE`, `NOTICE`, `DATA_LICENSE.txt`, `data/copyright.html` (referenced), `.reuse/dep5` (referenced), `LICENSES/` listing — contents API.
- `libs/storage/{storage,storage_defines,downloading_policy}.hpp`, `libs/storage/diff_scheme/{diff_types,diff_scheme_loader}.hpp`, `libs/mwm_diff/diff.hpp`, `libs/indexer/data_header.hpp`, `libs/search/geocoder.hpp`, `libs/transit/transit_types.hpp`, `libs/drape/glyph_manager.hpp`, `libs/drape_frontend/{frontend_renderer,drape_engine}.hpp`, `docs/{STYLES,MAPS}.md`, `tools/python/maps_generator/README.md`, `data/{countries_meta.txt,fonts/}` listings, `android/app/.../{downloader/,MapPlaceholderActivity.java}` — contents API.
- Minnesota borders: GitHub code search `repo:OrganicMaps/organicmaps Minnesota` (52 hits; search-index, not file reads).
- Metro paths verified against `~/workspace/metro-intellitrip-docs/rea-pass-2/metro-tree-9685075.txt` (master `9685075`) and `docs/OFFLINE_BASEMAP_LICENSING.md` read live via `gh api`.
