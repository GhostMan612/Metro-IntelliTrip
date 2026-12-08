# Handbooks

Reference masterbooks placed in this repo as draft PRs. Each entry records the
book, its fit against this repo's code (verified against the clone, not the
book's claims), the corrections the audit lens found, and the decisions the
book leaves for Glenn. Glenn is the sole merge authority.

## Transit, GTFS / GTFS-RT & Offline Multimodal Routing Complete 10-Pack Masterbook

- `transit_gtfs_multimodal_routing_complete_masterbook_8_pg2x.pdf` — Transit, GTFS / GTFS-RT & Offline Multimodal Routing Complete 10-Pack Masterbook, all 10 packs, 12 pp (Pack 10 first in file order, then Packs 1–9). Real metadata: Title "Transit, GTFS / GTFS-RT & Offline Multimodal Routing — Complete 10-Pack Masterbook", Author "Sovereign Engineering Masterbook Series", Producer pypdf, no date/version. Packs: 1 GTFS Core & Time Math; 2 Offline SQLite & Shapes; 3 GTFS Realtime Protobuf; 4 Static + RT ETA Fusion; 5 RAPTOR & CSA Routing; 6 Multimodal Street Engines; 7 Fares v2, Headways & A11y; 8 Live Maps & Stop Alerts; 9 Validation & Routing CI; 10 Gallery, Decoder & Index (4 blueprints, 22-row decoder verified, 4 agent prompts, Top 10 Golden Rules).

Fit here: this is the first handbook set written for a repo Glenn already owns that does the thing — a live Metro Transit trip planner with a hand-built GTFS static parser, a hand-rolled GTFS-RT protobuf decoder, a custom binary timetable index (STIDX), and an OTP hybrid router. Most packs land as verify-don't-add on one half and a live gap on the other.

Corrections (verified against master 3ebbc75f, 8 Dec 2026; originally verified against the clone at master 55eb754):

- C1 — FIXED by PR #31 (`fix(gtfs-rt): decode stop_sequence and TripDescriptor schedule_relationship`, merged as `56466d7`): `stop_sequence` (wire field 1) is now decoded in both GTFS-RT decoders, carried through `RtStopTimeUpdate` and the realtime model, and both `DepartureRealtime` and the planner join stop-time updates sequence-first, failing closed when sequence data is present but unmatched. The 55eb754 finding (join by `stopId` only — wrong occurrence on loop routes) no longer applies.
- C2 — FIXED by PR #35 (`fix(rt): propagate delays downstream along the trip`, merged as `86b4895`): delays now propagate downstream along the trip — `DepartureRealtime.resolve` gains an optional `tripStops` list and a propagated prediction is a fallback across TripUpdates (an explicit later update still wins); the planner's `transitLeg` carries the delay for board delay/status only. D3 recorded in the PR body: the book's `is_live` rule is adopted for propagated rows, with the strict-display downgrade named as the escape hatch. The strict half (trip + stop + service-date match, ±60 s frequency-run tolerance, SKIPPED/CANCELED explicit, every rejection returns null) stands.
- C3 — PARTLY FIXED: the RT half now has ETag conditional polling with 304 reaffirmation (PR #53, merged as `6c92176` — per-URL `ETag`/`If-None-Match`, no re-decode on 304, freshness refreshed). Freshness stays 120 s per-update, not the book's 180 s per-feed (`MAX_PREDICTION_AGE_SECONDS = 120L`, Plan H, PR #34 merged as `c28b7d1` — feed-level TTL + timestamp discipline, first production emission of `StaleSuccess`); the book's 180 s is not adopted. D4 settled by implementation. The static side HAS conditional refresh (ETag + Last-Modified, 304 handling) — the discipline was never the gap, only the RT half, and that half is now closed.
- C4 — There is NO SQLite timetable at all — STIDX, a custom binary index, instead (STIDX004, lossless v3→v4 transcode in PR #23, merged as 55eb754; binary cache now v6 — see REPO_STATE.md). Pack 2's `WITHOUT ROWID` schema is a migration alternative, not a description of current code. The atomic-swap half of Pack 2 IS built, twice over (static snapshots + basemaps, SHA-256). ADR-008 (PR #67) locks STIDX v5 flat-binary CSR as the direction; D1 deferred to D5.
- C5 — RAPTOR-lite is planned (MP-05), not built. Routing today is `StaticNetworkPlanner` (candidate search, 1–2 transfers) + remote OTP adapter. Pack 5 is the direct spec for MP-05. ADR-008 (PR #67) locks the STIDX v5 CSR + round-based RAPTOR scope (Phase A); the engine (Phase B) and v5 cutover (Phase C) need the D5 call + the MP-05 blueprint.
- C12 — PR #24 IS the book's Pack 8, already written (`feat/mbtiles-offline-basemap`, commit `7fb8b22`): `MbtilesTileServer`, `MbtilesValidator`, `OfflineBasemapStore` rework. The audit's probed gaps are FIXED by PR #32 (Plan Q, merged as `8ae55e1` — `PRAGMA integrity_check` + `COUNT(*)` probe, non-blank `name`, format/minzoom/maxzoom/bounds validation, tiles outside the declared zoom range/grid rejected, sampled tile bytes magic-checked; see also the Geo entry G1). The attribution/license check is still absent as a code check (style-controlled per `docs/OFFLINE_BASEMAP_LICENSING.md`).
- C13 — Traffic is future/docs-only (weather is live: NWS alerts, RainViewer radar). Correction to the standing brief: weather yes, traffic no.
- Also verified: C6 stride decimation, not Douglas-Peucker, no Polyline6; C7 no GTFS-Fares v2 at all (`fareUrl` only; D6 open — PR #68 ported the GraphHopper fare rule model dormant, the fare ENGINE is not ported); `wheelchairAccessible` plumbed AND `pathways.txt`/`levels.txt` now parsed (PR #45 + UI half #64, binary cache v5); `frequencies.txt` IS parsed; C8 the lifecycle gate LANDED (PR #47 — refresh, location, and map glide loop gated on STARTED via the ON_START/ON_STOP observer; `repeatOnLifecycle` itself was NOT adopted — the gate uses only coroutines + the existing observer, no new dependency) and polling is ViewModel-owned, one-shot `.first()` per refresh, but `autoRefresh` defaults off so the battery concern is user-gated; C9 the synthetic `mini_gtfs.zip` + gtfs-validator half LANDED (PR #29 fixture, PR #51 CI gate — MobilityData gtfs-validator 9.0.1 pinned JAR + SHA-256, zero unallowlisted ERRORs on `mini_gtfs.zip`); CI still fetches the live Metro Transit `gtfs.zip` every run for the advisory live-feed check; C10 the noon-minus-12h anchor LANDED (PR #36 — single shared `GtfsServiceTime.instantOn`, noon minus 12h plus offset, DST-pinned tests for both Sundays) and the yesterday-service-day query LANDED (PR #37 — `candidateServiceDates`, plus PR #61 mirroring the +1 service date and finding cross-date transfers); C11 UTF-8 decode + BOM strip LANDED (PR #30), null stop times no longer fabricate zero-duration legs (PR #40, Stage A — `transitLeg` returns null, arrival-only board rows marked approximate), and interior nulls are now interpolated by one shared 3-tier interpolator (PR #52, Stage B — shape-distance → Haversine → uniform-index tiers, used identically by planner and board).

Decisions for Glenn: D1 STIDX vs Pack 2 SQLite — OPEN, deferred to D5 (ADR-008 locks STIDX v5 CSR as the direction); D2 decode `stop_sequence` and join by it? — CLOSED, yes, PR #31; D3 downstream delay propagation vs strict per-stop matching? — CLOSED, the book's `is_live` rule adopted for propagated rows, PR #35; D4 180 s feed-level TTL + ETag on RT polls, or keep the 120 s per-update window with no ETag? — CLOSED by implementation: 120 s kept (PR #34), ETag landed (PR #53); D5 RAPTOR-lite (MP-05) as the Pack 5 build spec, or keep StaticNetworkPlanner + OTP hybrid? — OPEN (ADR-008 Phase A done, engine needs the call); D6 GTFS-Fares v2 integer-cent fares, or stay fare-URL-only? — OPEN; D7 PR #24 MBTiles — merge now under the Pack 8 lens, or hold for the audit? — CLOSED, merged (PR #24 + hardening #32); D8 add the synthetic `mini_gtfs.zip` + `gtfs-validator` half (Pack 9), or keep live-feed-only CI? — CLOSED, landed (PR #29, #51); D9 Polyline6 + Douglas-Peucker vs current stride decimation? — OPEN; D10 Traffic — MnDOT API research (docs say future): build, or keep weather-only? — OPEN.

Working notes (tuned to this repo): `~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md` (159 lines) on Phoenix's side.

## Geospatial, MapLibre & MBTiles Complete 10-Pack Masterbook (v1.2 Patched)

- `geospatial_maplibre_mbtiles_complete_10pack_masterbook_v1.2.pdf` — Geospatial, MapLibre & MBTiles Complete 10-Pack Masterbook, all 10 packs, 21 pp (Pack 10 first in file order, then Packs 1–9). Real metadata: Title "Geospatial, MapLibre & MBTiles — Complete 10-Pack Masterbook (v1.2 Patched: Heading-Up & PBF Glyph CLI)", Author "Sovereign Engineering Masterbook Series", Producer pypdf, no date printed, no dependency versions pinned. SHA-256 `6f2849c67cee2fc56751ffc32c257c2f86ab6991ac64f35066a00ab453f5beed` (1,698,184 bytes). Packs: 1 Coordinates/Projections/GeoJSON/KML/GPX; 2 Offline Tiles MBTiles/PMTiles/MVT/GDAL; 3 MapLibre GL Style JSON/Layers/Offline; 4 Android & Compose Lifecycle; 5 Offline Packs/Tile Storage/Local Tile Servers; 6 Terrain-RGB/Contours/3D; 7 R*Tree/Geofencing/Math; 8 Clusters/Sprites/Providers; 9 Field GPS/Compass/Provider ETL/GIS CI Gates; 10 Gallery/Decoder/Index (24-row superset decoder, Top 8 Golden Rules). v1.2 changes exactly one site over v1.1 (Pack 8 §2: the glyph CLI `npx build-glyphs Font.ttf assets/glyphs/Font/` + the CI assertion prescription); v1.1's two patches were the heading-up throttle row (Pack 4 §4.4) and the named fontnik glyph pipeline (Pack 8 §2).

Fit here: this repo IS the book's Pack 2/3/5 subject — a MapLibre Android renderer (`MapLibreMapRenderer.kt`) plus a web renderer, an MBTiles/PMTiles offline basemap installed from local storage and served over a 127.0.0.1 loopback tile server, and a GeoJSON overlay (stops/shapes/routes/vehicles/clusters). The basemap/overlay split the book insists on is exactly this repo's shape. The KML half of Pack 1, the terrain half of Pack 6, and the R*Tree half of Pack 7 do not land here (no KML parser, no DEM, no rtree usage).

Corrections (verified against the clone at master 4111fbb):

- G1 — The audit's M19 gaps are FIXED by PR #32 (Plan Q, MBTiles hardening, merged as `8ae55e18`): `MbtilesValidator` now runs `PRAGMA integrity_check` + a `COUNT(*)` probe, requires a non-blank `name`, validates format/minzoom/maxzoom/bounds, rejects tiles outside the declared zoom range/grid, and magic-checks sampled tile bytes (PNG/JPEG/WebP; gzip-compressed pbf) against the declared format.
- G2 — The loopback server emits `Content-Encoding: gzip` when the tile bytes are gzip (`MbtilesTileServer.kt:153`, `isGzip()` on 0x1F 0x8B), and pins `application/x-protobuf` for pbf — the Pack 2 form, not Pack 5's `application/vnd.mapbox-vector-tile`. The book's two MIME spellings disagree; this repo picks Pack 2's.
- G3 — Database connections are cached per archive (`archive.database`, reopened only if closed) — the PR #24-era "fresh SQLiteDatabase per tile request" is fixed. `close()` has a caller now: `AtlasHost.close()` forwards to `mbtilesTileServer.close()` (`AtlasHost.kt:154–155`); the server doc says the host calls it only when the activity is really finishing, never on rotation.
- G4 — Post-install revalidation is real on the Android host: `OfflineBasemapStore.styleFor` runs the host-supplied full revalidation at bind time (`OfflineBasemapStore.kt:75–77`); without a host validator it falls back to SQLite magic bytes + minimum size (`:293`). The T4-m3 "magic-bytes only" gap is closed where a host validator exists.
- G5 — Provider attribution/license check is STILL ABSENT as a code check. Neither `MbtilesValidator` nor `BasemapStyleValidator` asserts attribution; attribution is style-controlled per `docs/OFFLINE_BASEMAP_LICENSING.md` ("The style controls labels, colours, fonts, and attribution"). The book's Golden Rule 7 / Pack 5 §4 attribution rule has no enforcement here.
- G6 — There is NO glyph pipeline in this repo. No `package.json`, no `build-glyphs`, no `fontnik`, no `assets/glyphs/` (verified: zero `package.json`/`build-glyphs` hits repo-wide). `BasemapStyleValidator` rejects styles whose `url`/`tiles`/`sprite`/`glyphs` point at remote HTTP(S) — the Pack 9 §4 no-http-leaks half, at runtime — but nothing resolves local glyph paths to real `.pbf` files, and CI has no glyph assertion at all. The book v1.2's prescribed assertion (reject `.keep` stubs) is not implemented anywhere. D14 stands.
- G7 — Heading-up throttle (book Pack 4 §4.4, v1.1) has NO call site here. The renderer uses `moveCamera`, not `easeCamera`; zero `deadband`/`throttle`/`heading`/`compass` hits repo-wide; vehicle orientation is `iconRotate` on the symbol (bearing expression), not camera rotation. D11's numbers question does not apply unless a heading-up mode is ever added.
- G8 — The book's double-`onDestroy()` anti-pattern (correction 19) is NOT present: `destroy()` calls `mapView.onDestroy()` once (`MapLibreMapRenderer.kt:357`); no `onDispose`/`DisposableEffect` in the file.
- G9 — KML does not land here: the repo has no KML parser (only `GeoJsonWriter.kt`); Pack 1's KML half and its "no spaces after commas" rule are not applicable. The overlay is GeoJSON throughout (`attachLayers` adds stops/shapes/routes/vehicles/clusters sources).
- G10 — Pack 7's R*Tree is unused (0 code-search hits); the renderer sets no min/max zoom from pack metadata (no `minZoom`/`maxZoom` hits in `MapLibreMapRenderer.kt`) — the validator enforces the declared zoom range at import, the client does not re-enforce it at render. Overzoom-to-Z20 is a build decision the repo has not taken a position on.
- Also verified: the loopback server binds `127.0.0.1`, 5 s socket timeout, and rejects `..`, `\`, `%`, `?`, `#` in request targets (Pack 5 §1's hardening, as built).

Decisions for Glenn: D14 (closeout Geo D14, extends D12) — adopt the printed `npx build-glyphs Font.ttf assets/glyphs/Font/` command as the build-time glyph job? Pin the version first (book v1.2 prints bare `npx` — correction C32, unpinned = unreproducible; node-fontnik 0.7.7 current per its docs)? Which ranges — all 256 as printed, or Latin-only `0-255`? Which fontstack (font, weights)? Where the job lives (PC script/CI)? And write the Pack 9 §4 gate extension the book now prescribes (assert `style.json` glyphs resolves to real `.pbf` files, rejecting `.keep` stubs). The tool's project name is fontnik (mapbox/node-fontnik) — v1.2 invokes only `build-glyphs` (correction C33), so keep the name in the work order. D11 (heading-up throttle numbers, book ≥3°/≤5 Hz vs audit ~0.5–1°/~10 Hz) is NOT APPLICABLE here unless heading-up mode is added.

Working notes (tuned to this repo): `~/workspace/research_notes/geo-maplibre-master-handbook-notes.md` (with `geo-maplibre-v1.2-raw.txt`, `geo_maplibre_mbtiles_v11_raw.txt`).

Box-set note: the Drive folder also holds a "10-Pack Masterbook (Complete Box Set)" subfolder (the same book split into 11 per-pack files); its 00 file is the v1 book (1,689,429 B, SHA-256 `2dbd7495eea167fbd738e3d573db81d5c9f8eb339aa56d69d2fd64fd58dd8087`), not v1.2 — only the top-level v1.2 single PDF was placed.

## Testing & QA Master Complete 10-Pack Masterbook (v1.2 Patched)

- `testing_qa_master_complete_10pack_masterbook_v1.2.pdf` — Testing & QA Master Complete 10-Pack Masterbook, all 10 packs, 21 pp (Pack 10 first in file order, then Packs 1–9). Real metadata: Title "Testing & QA Master — Complete 10-Pack Masterbook (v1.2 Patched: Full QA-M14/QA-M15)", Author "Sovereign Engineering Masterbook Series", Producer pypdf, no date printed, no dependency versions pinned. SHA-256 `1a512ebdb2ece3b9139379eda8f72c2712deed68a64aff46911adbd6667d9934` (1,601,566 bytes). Packs: 1 Test Pyramid/Unit/Doubles; 2 Integration/Contract/DB/API/Flow; 3 E2E/Compose UI/ADB Device QA/CI Gates; 4 Property-Based/Fuzzing/Mutation; 5 Snapshot/Visual Regression/Goldens; 6 Async/Concurrency/Race/Stress; 7 AI/RAG/Agent Eval; 8 Performance/Load/Soak; 9 Flaky Triage/Coverage/Quality CI; 10 QA Strategy Gallery/Index (20-row decoder). Title overstates the patch (correction C10): "Full QA-M14/QA-M15" but only the QA-M15 callout changed in v1.2; QA-M14 is byte-identical to v1.1.

Fit here: this repo's test setup is the book's Pack 1–3 shape with the Pack 9 discipline partially built. JVM/common unit tests (67 `*Test.kt` files in the tree), `runTest` virtual-time testing in 5 places, 2 instrumented test files (`AtlasHostInstrumentedTest`, `RiderSurfaceInstrumentedTest`), 1 `createComposeRule` hit, and CI with 3 jobs (Build and verify, GTFS validator, Instrumented tests). QA D15 is implemented (PR #50): `docs/qa/SCHEMA.md` + `docs/qa/runs/` + `scripts/qa/emit_qa_run.py` + CI validate/emit steps.

Corrections (verified against the clone at master 4111fbb):

- Q1 — D15 is implemented, but it CONFLICTS with the book v1.2's QA-M15 prescription. The book says store device runs in a SINGLE accumulating file `docs/qa/device_results.json` with fields `timestamp_utc`, `suite_name`, `device_model`, `android_api`, `git_sha`, `cold_start_ms`, `peak_rss_mb`, `status`. Glenn's D15 chose one JSON file per run at `docs/qa/runs/<date>_<sha>.json` (status `pass|fail|flaky|quarantined`) to avoid merge conflicts across PR branches. The repo's decision stands; the book's device-results file does not exist here (0 `device_results` / `cold_start_ms` hits) and no device result has been recorded yet. The open question is whether device runs follow D15's per-run shape or the book's single-file shape — see Decisions.
- Q2 — QA-M14 rotation gap is OPEN in code: 0 `ActivityScenario` / `StateRestorationTester` / `SavedStateHandle` hits. The book gives the pattern (`recreate()` + `StateRestorationTester`, `rememberSaveable`, zero duplicate collectors) but no test in this repo uses it.
- Q3 — Turbine is NOT used (0 hits): Pack 2 §2.4's Flow-assertion pattern has no adoption here; `runTest` is used in 5 places.
- Q4 — MockWebServer is NOT used (0 hits): no mocked HTTP contracts. CI fetches the live Metro Transit feed instead — stronger coverage, flakier gate (the same trade the Transit book's C9 records).
- Q5 — Paparazzi/Roborazzi goldens are NOT used (0 hits): Pack 5's snapshot/visual-regression half has no adoption here.
- Q6 — CI actions are TAG-pinned, not SHA-pinned: `checkout@v5`, `setup-java@v5`, `gradle/actions/setup-gradle@v4`, `actions/cache@v4`, `actions/upload-artifact@v4`, `android-emulator-runner@v2` (Glenn's #46 bumped checkout/setup-java to v5). The book contradicts itself — Pack 9 §2's template is SHA-pinned, Pack 3 §4's starter is tag-pinned — and the repo as built follows the tag-pinned starter. `--cov-fail-under=80` is N/A: no Python, no coverage gate in CI. Plan U still open (`branches: [master]` on both triggers).
- Q7 — The 24-hour quarantine SLA is only PARTIALLY back in the book (C4): v1.2 restores the number inside the QA-M15 callout ("Fix or quarantine flakes within 24 h") but the standalone "Zero Broken Windows" callout is still gone. The repo's quarantine machinery exists (`SCHEMA.md` implements the `flaky`/`quarantined` status rollup with `flaky_tests`/`quarantined_tests` fields and `--flaky`/`--quarantined` emitter flags) — but no 24h SLA is recorded as a repo rule.
- Q8 — Test-data builders (C5): the fixture-factory pattern was dropped from the book in v1.1 and is still absent in v1.2. The repo uses golden fixtures instead (`mini_gtfs.zip`, PR #29/#51). Standing practice, not book content.
- Q9 — The book's CI templates (Template C, Pack 3 §4 starter, Pack 9 §2 template) write `.github/workflows/*.yml` — this VM's token CANNOT touch those files. Workflow changes need Glenn's browser or a workflow-scope token; what is usable from here unchanged is writing the tests themselves, reading workflow files, and verifying CI status on PR heads.

Decisions for Glenn: D15 follow-on — device runs: extend D15's one-file-per-run shape to device results, or adopt the book's single `docs/qa/device_results.json`?; QA-M14 adoption — rotation/config-change tests for which screens, and where in CI?; quarantine 24h SLA — record it as a repo rule or keep it as the book's flake-only number?; CI action pinning — SHA-pin per the book's Pack 9 template, or stay tag-pinned as now?

Working notes (tuned to this repo): `~/workspace/research_notes/qa-master-handbook-notes.md` (with `qa-v11-diff`, `qa-v12-diff`).

Box-set note: the Drive folder also holds a "10-Pack Masterbook (Complete Box Set)" subfolder (the same book split into 11 per-pack files); its 00 file is the v1 book (1,597,983 B, SHA-256 `e0ddd213e6d9f0ddfa40787c27a716e55a2db17e99f0066b3569f98152a24102`), not v1.2 — only the top-level v1.2 single PDF was placed.

## Kotlin & Android Complete 10-Pack Masterbook

- `kotlin_android_complete_10pack_masterbook.pdf` — Kotlin & Android Complete 10-Pack Masterbook (All 10 Packs Combined), all 10 packs, 25 pp (Pack 10 first in file order). Real metadata: Title "Kotlin & Android Complete 10-Pack Masterbook (All 10 Packs Combined)", Author "Gemini", Producer pypdf, no date/version. SHA-256 `56731780ea22d05fcab8d7a5afff9899ba7ba9d7fb043c088ba4231330b96bea` (1,934,456 bytes). Drive set: "Kotlin & Android Cheat Sheets (4-Pack)". Packs: 1 Core Kotlin, Null Safety, Coroutines & Flow; 2 Architecture, Room SQLite, Hilt DI & WorkManager; 3 Gradle KTS, Flavors, NDK, 16 KB & ADB QA; 4 Networking, OkHttp, Retrofit & Offline-First Sync; 5 Lifecycle, Process Death, SavedState & Navigation; 6 Foreground Services (API 34–36), Notifications & Doze; 7 Scoped Storage, MediaStore, SAF & DataStore; 8 Performance, Memory, StrictMode & Baseline Profiles; 9 Kotlin Testing, Turbine, Migrations & Compose UI QA; 10 Visual Gallery, 15-Row Decoder, Muse Prompts & 10-Pack Index.

Fit here: this repo is Kotlin throughout (237 `.kt` files at master `cdc87ee`); kotlinx-coroutines 1.9.0 + kotlinx-datetime/serialization in `app/build.gradle.kts`; Retrofit 2.11.0 + OkHttp 4.12.0, so Pack 4 lands; Compose UI throughout `app/src/main/java/com/intellitrip/ui/` (Pack 5's UI half); 91 test files with `runTest` virtual-time precedent (Pack 9 partially).

Corrections (verified against master `cdc87ee`):

- K1 — No Room, Hilt, WorkManager, DataStore, or Tink in `app/build.gradle.kts`: Pack 2's SSOT stack and Pack 7's DataStore+Tink half do not describe this repo. Offline state is the custom STIDX binary timetable index + `SavedPlacesStore` (see Transit entry C4), not Room. The book is a reference for a future migration, not a description.
- K2 — No foreground service anywhere: no FGS in the manifest, no `Service` subclass in the tree (only GTFS service-calendar domain names). Pack 6 does not land here; polling is ViewModel-owned (Transit entry C8).
- K3 — No NDK build in the app module: no `ndkVersion`/CMake in `app/build.gradle.kts`; the only native code arrives via the MapLibre dependency (`proguard-rules.pro` keeps its JNI layer). Pack 3's NDK half is reference-only here.

Decisions for Glenn: none arising from this book — the non-landing halves (Room SSOT, FGS, NDK build) are reference-only; adopting any of them would be a new decision, not one this placement makes.

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/01-kotlin/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

Box-set note: the Drive folder's top-level 00 file is the 4-pack master handbook (899,718 B); it was superseded by the 10-pack combined file in the "10-Pack Masterbook (Complete Box Set)" subfolder — only the 10-pack file was placed.

## Jetpack Compose Complete 10-Pack Masterbook

- `jetpack_compose_complete_10pack_masterbook.pdf` — Jetpack Compose Complete 10-Pack Masterbook (All 10 Packs Combined), all 10 packs, 63 pp (Pack 10 first in file order). Real metadata: no Title/Author in the PDF metadata, Producer pypdf, no date/version. SHA-256 `39370a1989c082279add8c6cd347b2d8b941beff1acf461808ae248917284c62` (2,200,787 bytes). Drive set: "Jetpack Compose Cheat Sheets (10-Pack)". Packs: 1 UI & Screen Architecture; 2 Canvas HUDs, Maps & Audio/EQ; 3 Motion, Gestures & AGSL Shaders; 4 Architecture, StateFlow & Data; 5 Testing, ADB QA & Release; 6 Material 3 Theming & Adaptive Layouts; 7 AI, Voice & Hardware Visual Quick-Peek; 8 Visual UI Wireframe Gallery; 9 Full-Screen App Archetypes Gallery; 10 Master Index & Prompt-Builder.

Fit here: this repo IS Compose — Compose BOM 2024.09.03, material3, activity-compose, lifecycle-viewmodel-compose in `app/build.gradle.kts`; UI screens under `app/src/main/java/com/intellitrip/ui/` (`DepartureBoard`, `ExploreScreen`, `ItineraryList`, `MapCanvas`, `RiderNavigation`) + `ui/theme/Theme.kt` (Pack 6 lands); `MapCanvas.kt` is the Canvas surface (Pack 2 partially); core-splashscreen 1.0.1 (Pack 5's release half partially).

Corrections (verified against master `cdc87ee`):

- C1 — No Lottie/Coil in the app deps (`app/build.gradle.kts` comments it explicitly: layer-3 animated launch composable is spec-only, open PR #86). Pack 2's Lottie half and Pack 3's motion half are reference-only until the splash asset is designed.
- C2 — No AGSL or JankStats in the app module's dependency list: Pack 3's AGSL half is unverified against this tree (absence checked in the app module's deps only, not asserted repo-wide from module code).

Decisions for Glenn: none arising from this book — Lottie adoption is already gated on the splash-asset design decision (PR #86 / splash template), not a new decision this placement makes.

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/02-compose/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

## Android Gradle KTS, NDK & 16 KB Compliance Complete 10-Pack Masterbook

- `android_gradle_kts_ndk_16kb_complete_10pack_masterbook.pdf` — Android Gradle KTS, NDK & 16 KB Compliance Complete 10-Pack Masterbook, all 10 packs, 21 pp (Pack 10 first in file order). Real metadata: no Title/Author in the PDF metadata, Producer pypdf, no date/version. SHA-256 `c1f957284d9a60ac96032929097a56fe60b107f86d34926f1a1888fb5de4dc94` (1,857,423 bytes). Drive set: "Android Gradle KTS, NDK & 16 KB Compliance Cheat Sheets (10-Pack)". Packs: 1 Gradle KTS Architecture, Version Catalogs & Lifecycle; 2 Build Types, Product Flavors & Dual-Edition Apps; 3 Dependencies, BOMs, KSP & Multi-Module Convention Plugins; 4 R8 Shrinking, ProGuard Rules, Resource Shrinking & Retrace; 5 Android NDK, CMake Integration, ABIs & Native Packaging; 6 Google Play 16 KB Page-Size Compliance; 7 APK vs AAB Signing, Play App Signing & Bundletool; 8 Gradle Build Performance, Config Cache & Disk Isolation; 9 GitHub Actions Android CI-CD, 16 KB Gates & Play Tracks; 10 Master Index & Visual Gallery.

Fit here: this repo IS multi-module KTS — `app` + 13 `core/*` modules, `settings.gradle.kts`, Gradle wrapper with jar, Foojay toolchain resolver 0.8.0 (JDK 17 auto-provision); R8 minify + resource shrinking in release with `app/proguard-rules.pro`; release signing env-gated (unsigned by default, `KEYSTORE_FILE` etc.); CI uses `gradle/actions/setup-gradle@v4` with JDK 21 Temurin.

Corrections (verified against master `cdc87ee`):

- G1 — No version catalog: no `libs.versions.toml` anywhere in the tree; versions are pinned inline per build file (Compose BOM 2024.09.03, Retrofit 2.11.0, OkHttp 4.12.0). Pack 1's catalog prescription is not adopted.
- G2 — No NDK build: no `ndkVersion`/CMake in `app/build.gradle.kts`; native code arrives only via the MapLibre dependency. Packs 5–6 are reference-only except the 16 KB concept itself.
- G3 — No 16 KB ELF gate in CI: `ci.yml` has no 16kb/16 KB step in any of its 3 jobs (build, gtfs-validator, android-tests). Pack 6/9's gate prescription is not built; the Play 16 KB deadline the book cites is unaddressed here.
- G4 — No dual-edition flavors: single `applicationId com.intellitrip`, no `productFlavors` in `app/build.gradle.kts`. Pack 2's free/pro half does not land (single free app).

Decisions for Glenn: 16 KB gate — add the Pack 6/9 ELF check (`readelf` + `zipalign -P 16`) to CI, or accept the gap against the Play deadline the book cites?; version catalog — adopt `libs.versions.toml` per Pack 1, or keep inline pins?

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/03-gradle/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

## Android Security Hardening Complete 10-Pack Masterbook

- `android_security_hardening_complete_10pack_masterbook.pdf` — Android Security Hardening Complete 10-Pack Masterbook, all 10 packs, 21 pp (Pack 10 first in file order). Real metadata: no Title/Author in the PDF metadata, Producer pypdf, no date/version. SHA-256 `4f18ef7b8bc73bc1539d21c2fd3bd6ae8f8ac4d5a580f953162501e462a7350e` (1,598,953 bytes). Drive set: "Android Security Hardening Cheat Sheets (4-Pack)". Packs: 1 Secrets, Android Keystore & Cryptography; 2 Network, TLS, OkHttp & WebView; 3 Manifest, IPC, Storage & Release Hardening; 4 BiometricPrompt, CryptoObject, StrongBox & Attestation; 5 SQLCipher, Scoped Storage, FileProvider & Screen Privacy; 6 Deep Links, Intent Redirection, Tapjacking & Providers; 7 NDK Memory Safety, JNI Hardening & 16 KB ELF Flags; 8 OAuth2 PKCE, Passkeys & Single-Flight Sessions; 9 Security Testing, APK Self-Audit, R8 & SHA-Pinned CI; 10 Threat Gallery & Master Index (20-row superset decoder).

Fit here: OkHttp 4.12.0 + Retrofit 2.11.0 (Pack 2 lands); `app/src/main/res/xml/network_security_config.xml` verified — cleartext denied by default, allowed only for `127.0.0.1` (the loopback tile server, matching the Geo book's Pack 5 hardening); manifest is minimal (INTERNET, FINE+COARSE location, VIBRATE; single exported launcher activity); R8 minify in release; release signing env-gated.

Corrections (verified against master `cdc87ee`):

- S1 — No Keystore/Biometric/SQLCipher/Tink in the app deps or tree paths: Packs 1/4/5's local-vault halves do not land (no secrets stored on-device beyond the env-gated release keystore, which never ships in-repo).
- S2 — Plain-http endpoints are still constructible: `app/build.gradle.kts` `require()` accepts `http://` or `https://` for the opt-in OTP/MOTIS endpoints. In practice the network security config blocks cleartext to any non-loopback host, so the config — not the build check — is the enforcement point.
- S3 — No SHA-pinned actions in CI (Pack 9): `checkout@v5`, `setup-java@v5`, `setup-gradle@v4`, `cache@v4`, `upload-artifact@v4`, `android-emulator-runner@v2` are all tag-pinned; only the gtfs-validator CLI download is SHA-256-pinned. (Same observation as the Git book's G1.)

Decisions for Glenn: tighten the build check to https-only (S2), or keep the current split where the network security config is the enforcement point?

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/04-security/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

Box-set note: the Drive folder's top-level 00 file is the 4-pack master handbook (735,354 B); it was superseded by the 10-pack combined file in the "10-Pack Masterbook (Complete Box Set)" subfolder — only the 10-pack file was placed.

## Git & GitHub Actions CI-CD Complete 10-Pack Masterbook (v1.1)

- `git_github_actions_cicd_complete_10pack_masterbook_v1.1.pdf` — Git & GitHub Actions CI-CD Complete 10-Pack Masterbook, all 10 packs, 20 pp (Pack 10 first in file order). Real metadata: no Title/Author in the PDF metadata, Producer pypdf, no date printed. SHA-256 `af18dd0827f44492e1f5bf584d07f9febebf974d2d1762aabb6b3094d5e710a5` (1,608,836 bytes). Drive set: "Git & GitHub Actions CI-CD Cheat Sheets (4-Pack)". Packs: 1 Git Mastery, Branching, Rescue & gh CLI; 2 GitHub Actions Workflows, Matrix & Caching; 3 Security, OIDC, Releases & Reusable Workflows; 4 Git Worktrees, Bisect, Interactive Rebase & Clean Branches; 5 Supply-Chain Hardening, 40-Char SHA Pinning & zizmor; 6 Release Engineering release.yml, Checksums & Attestations; 7 Runner Portability, Shell Safety & Composite Actions; 8 Rulesets, Merge Queues, CODEOWNERS & PR Hygiene; 9 .gitattributes, Pre-Commit Hooks & Secret Purge Recovery; 10 CI/CD Gallery, Superset Decoder & 10-Pack Master Index (20-row decoder).

Fit here: the repo's workflow IS the book's shape — draft PRs, squash merge, worktrees used in past reconciliation; CI triggers on push + pull_request with per-ref concurrency cancel; 3 jobs (build, gtfs-validator, android-tests); QA D15 per-run JSON receipts (`build/qa/*.json` uploaded as the `qa-run-receipt` artifact, 14-day retention).

Corrections (verified against master `cdc87ee`):

- G1 — Actions are tag-pinned, not 40-char SHA-pinned: `checkout@v5`, `setup-java@v5`, `setup-gradle@v4`, `cache@v4`, `upload-artifact@v4`, `android-emulator-runner@v2` (Pack 5's prescription not adopted). Nuance: the gtfs-validator CLI download IS SHA-256-pinned (`ci.yml`), so supply-chain pinning exists for the binary, not for actions.
- G2 — No CODEOWNERS, no rulesets file in-tree, no `release.yml`: Pack 8's CODEOWNERS/rulesets half and Pack 6's tag-triggered release half are not built (only `ci.yml` + `atlas-publish.yml` exist under `.github/workflows/`).
- G3 — No `.gitattributes` in the tree: Pack 9's `.gitattributes` half is not adopted.
- G4 — Workflow files cannot be edited from this VM (token lacks workflow scope — same constraint the QA entry's Q9 records). The book's CI templates that write `.github/workflows/*.yml` need Glenn's browser or a workflow-scope token.

Decisions for Glenn: SHA-pin actions (Pack 5) vs stay tag-pinned?; adopt a Pack 6 `release.yml` (checksums + attestations) — tied to versioning/releases, currently `versionCode 1` / `0.1.0` with no release flow?

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/06-git/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

Box-set note: the Drive folder's top-level 00 file is the 4-pack master handbook (722,976 B); it was superseded by this 10-Pack Complete Edition v1.1 (7 Dec 2026). The box-set subfolder's 00 file is the unversioned 20-page masterbook (1,604,153 B) — only the v1.1 file was placed.

## Open-Source Licensing, Commercial Compliance & SBOM Governance Complete 10-Pack Masterbook (v1.2)

- `oss_licensing_compliance_sbom_complete_10pack_masterbook_v1.2.pdf` — Open-Source Licensing, Commercial Compliance & SBOM Governance Complete 10-Pack Masterbook, all 10 packs, 12 pp (Pack 10 first in file order). Real metadata: Title "Open-Source Licensing, Commercial Compliance & SBOM Governance — Complete 10-Pack Masterbook (v1.1 Patched)", Author "Sovereign Engineering Masterbook Series", Producer pypdf, no date printed. SHA-256 `a1379f98a01d1aa31bc118a8989163955ed98b1153600c865b2815fc84481aca` (1,502,228 bytes). Drive set: "Open-Source Licensing, Commercial Compliance & SBOM Governance (10-Pack Masterbook)". Packs: 1 License Taxonomy & Commercial Matrix; 2 Copyleft, Linking, IPC & Clean Room; 3 AI Models, Weights & Research-Only Traps; 4 Fonts, Maps, Audio & Creative Commons Assets; 5 Android AboutLibraries 15.3.0 & Native .so; 6 Python/C++/Godot Polyglot Auditing; 7 SBOM CycloneDX 1.7 / SPDX 3.0 / CISA 2026; 8 Dual Licensing, NOTICE & Commercial Editions; 9 CI License Policy Gates & SBOM; 10 Master Index, Decoder & Compliance Gallery (22-row decoder).

Version note (verified): this is the Drive v1.2 file (7 Dec 2026, supersedes the v1.1 file dated 5 Dec 2026), but its embedded PDF title still reads "v1.1 Patched" — the version label inside the file was not bumped with the rebuild. Spot-check: the v1.2 file's JUCE wording (JUCE/Tracktion offer GPLv3, not AGPLv3 — no SaaS network-use trigger) reads correct.

Fit here: repo is Apache-2.0 (`LICENSE` verified); app-module deps are all permissive-family (Compose/Retrofit/OkHttp/coroutines, Apache-2.0) with no GPL/AGPL dep declared in `app/build.gradle.kts`; MapLibre native licensing is covered by `docs/OFFLINE_BASEMAP_LICENSING.md` (attribution is style-controlled per the Geo entry G5); no AI weights/GGUF in this repo (Pack 3's ML-BOM half does not land — repo uses no GGUF/LLM).

Corrections (verified against master `cdc87ee`):

- O1 — No AboutLibraries: Pack 5's AboutLibraries 15.3.0 strict-mode gate is not adopted — no such dep in `app/build.gradle.kts`, no in-app license UI.
- O2 — No SBOM in CI: `ci.yml` emits no CycloneDX/SPDX SBOM on any job (no sbom/cyclone hits); Pack 7/9's per-release SBOM + fail-closed license gate is not built.
- O3 — No NOTICE file in the tree (only `LICENSE` + `docs/OFFLINE_BASEMAP_LICENSING.md`); Pack 8's NOTICE half is not adopted.

Decisions for Glenn: adopt Pack 9's CI license gate + per-release SBOM emission, or keep the current no-gate posture (permissive deps only, no enforcement)?

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/05-oss/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

## Android Graphics — Filament, Lottie & Compose Canvas Complete 10-Pack Masterbook

- `android_graphics_filament_lottie_canvas_complete_10pack_masterbook.pdf` — Android Graphics, Filament, Lottie & JankStats Complete 10-Pack Masterbook, all 10 packs, 21 pp (Pack 10 first in file order). Real metadata: no Title/Author in the PDF metadata, Producer pypdf, no date/version. SHA-256 `c92e4beb09540e170aa472131135a7b3690691d483b08ebf7a7c61c9eed157d5` (1,875,047 bytes). Drive set: "Android Graphics - Filament, Lottie & Compose Canvas Cheat Sheets (4-Pack)". Packs: 1 Google Filament & .filamat PBR Materials; 2 Lottie & dotLottie in Jetpack Compose; 3 Compose Canvas, Path & AGSL RuntimeShader; 4 In-App Frame Measurement — Jetpack JankStats & FrameMetrics; 5 Compose Graphics Performance — graphicsLayer, drawWithCache & Blur; 6 Filament Advanced — glTF 2.0, IBL Lighting & Touch Picking; 7 Compose Motion, Shared Element Transitions & Spring Physics; 8 Android Hardware Surfaces — SurfaceView, TextureView & Vulkan; 9 GPU Profiling, Overdraw Audits & Screenshot QA; 10 Master Index & Visual Gallery.

Fit here: the repo's graphics surface is MapLibre + Compose Canvas (`MapCanvas.kt`, `MapLibreMapRenderer.kt`) — Packs 2/3 partially (Canvas, not AGSL); splash Layers 1+2 built (launch theme + SplashScreen API), Layer 3 spec-only (open PR #86); Material 3 theming via `ui/theme/Theme.kt`.

Corrections (verified against master `cdc87ee`):

- R1 — No Filament, no Lottie: neither appears in `app/build.gradle.kts` deps (the build file comments "No Lottie/Coil" explicitly). Packs 1/6 (Filament/glTF) and Pack 2's Lottie half do not land — the repo renders maps, not 3D/PBR or Lottie animation.
- R2 — No JankStats/FrameMetrics dep in the app module: Pack 4's in-app frame telemetry is not built; frame performance is unmeasured in-app.
- R3 — No GPU profiling in CI: Pack 9's overdraw/screenshot QA half is not built (CI's 3 jobs cover build, GTFS validation, instrumented tests).

Decisions for Glenn: none arising from this book — Filament/Lottie adoption would be new features (splash Layer 3 already has its own design gate in PR #86), not decisions this placement makes.

Working notes: `~/workspace/masterbook-codex-brain/metro-placements/07-graphics/` (Drive PDF + SHA-256 + tree listing at master `cdc87ee`).

Box-set note: the Drive folder's top-level 00 file is the 4-pack master handbook (785,299 B); it was superseded by the 10-pack combined file in the "10-Pack Masterbook (Complete Box Set)" subfolder — only the 10-pack file was placed.
