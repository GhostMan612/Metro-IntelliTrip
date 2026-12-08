# REA Pass 2 — Deep Pass: MOTIS (candidate #4)

**Target repo:** GhostMan612/Metro-IntelliTrip, `master` 9685075, Apache-2.0
**Candidate:** [motis-project/motis](https://github.com/motis-project/motis) — "multimodal routing, geocoding, and map tiles"
**Pass 1 rank:** #4, license MIT, 642 stars, pushed 2026-11-30 (per pass 1)
**Checked:** 2026-12-07 (this pass, all reads live via `gh api` unless marked "search-index")
**Author of this file:** REA pass-2 deep-pass worker (research only — no builds, commits, PRs, merges; no code copied into any repo)

---

## 1. License verification (direct read)

- **LICENSE file, read live** (`gh api repos/motis-project/motis/contents/LICENSE`): MIT License, **Copyright (c) 2024 MOTIS Project**, standard MIT grant + notice condition ("The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software").
- **HEAD checked:** `35b4b090aaad8457ae08ab68c1c8c0b235f2aa92`, committed 2026-12-07T17:05:20Z, message "alert text/image: untagged language has to be the default (#1725)". Repo `pushed_at` 2026-12-07T17:44:50Z, 642 stars, default branch `master`.
- **Latest release (direct read):** v2.11.4, published 2026-10-21T11:41:28Z. HEAD is ~7 weeks past the latest release.
- **Third-party license notices that matter:**
  - The routing core is **not in this repo** — it is the `nigiri` submodule (`motis-project/nigiri`, pinned commit `7575542b44cc6ea4015266b681b85b3be1fc5824`, 2026-11-16). nigiri LICENSE read live: **MIT, Copyright (c) 2022 MOTIS Project**, 46 stars. Same permissive terms, different copyright line/year — keep both notices if anything derived from either is copied.
  - Street routing is the `osr` submodule (`motis-project/osr`, "memory efficient multi-mode OpenStreetMap router"): **MIT**, read live.
  - Tile serving is the `tiles` submodule (`motis-project/tiles`, "Tile server — available as C++ library as well as server executable"): **MIT**, 14 stars, read live.
  - Web UI (`ui/api/LICENSE`): **MIT, Copyright (c) 2024 MOTIS Project**, read live.
  - Other pinned deps in `.pkg` (read live): `adr` (geocoding), `cista` (serialization), `boost` 1.89.0, `geo`, `net`, `reflect-cpp`, `openapi-cpp`, `prometheus-cpp`, `lz4`, `mimalloc`, `unordered_dense`, `utl`, `ctx`, `tg`, `googletest`, `opentelemetry-cpp`. Their individual licenses were **not** each read in this pass — all are permissive in the MOTIS project's own usage, but any vendored copy must be re-checked per dependency. The ones that matter for reuse (nigiri, osr, tiles) are all MIT.
  - **Verdict on license: MIT throughout the reuse-relevant surface.** Metro is Apache-2.0; MIT code is compatible with attribution + notice kept. No copyleft anywhere on the path examined.

---

## 2. What MOTIS actually is (architecture, direct read)

MOTIS v2 (this master) is a **C++ monorepo server**, not a library. Build: CMake 3.20+, C++20, Boost.Asio/Beast HTTP, protobuf (GTFS-RT), optional CUDA. Three runtime phases: `./motis config <osm.pbf> <gtfs.zip>` → `./motis import` (preprocesses into a `data/` folder) → `./motis server` (HTTP on :8080). Inputs: one OSM PBF + multiple GTFS/NeTEx feeds (incl. GTFS Flex, GTFS Fares v2) + multiple GTFS-RT / SIRI-ET / SIRI-SX / SIRI-FM / VDV 454 AUS feeds + GBFS. Features are toggleable in `config.yml`.

Layering (all verified from the tree + file reads):

| Layer | Where | Language | Role |
|---|---|---|---|
| HTTP/API + endpoints | `src/endpoints/*.cc`, `include/motis/endpoints/` | C++ | REST API (OpenAPI 3.1.0, `openapi.yaml`, 220 KB) |
| Routing core | `nigiri` submodule (`include/nigiri/routing/…`) | C++ (+ optional CUDA) | RAPTOR + multi-criteria RAPTOR + trip-based (TB) search + GPU RAPTOR |
| Street routing | `osr` submodule | C++ | OSM multi-mode routing (foot/bike/car), footpath generation |
| Geocoding | `adr` submodule | C++ | address/stop fuzzy completion |
| Tiles | `tiles` submodule | C++ | vector-tile import + serving |
| RT application | `nigiri/rt/*` + `src/rt_update.cc` | C++ | GTFS-RT → RT timetable overlay |

**Nothing in the MOTIS repo is Kotlin/JVM.** Code search on the repo returns 0 Kotlin hits; the 3 "java" hits are `ui/src/app.html`, `ui/api/tsconfig.json`, `ui/pnpm-lock.yaml` (false positives — the web UI). The engine is C++ end to end.

---

## 3. Deep read (a): the routing engine — nigiri RAPTOR vs OTP

### 3.1 Round structure (read: `nigiri/include/nigiri/routing/raptor/raptor.h`, full file)

nigiri's `raptor` is a templated class over `<direction SearchDir, bool Rt, via_offset_t Vias, search_mode SearchMode>`:

- **Rounds are transfer-count rounds, exactly like classic RAPTOR:** `execute()` runs `k = 1 .. min(max_transfers, kMaxTransfers) + 2`, one scanned pass per round over routes marked in the previous round. `end_k` caps at `kMaxTransfers + 2`. Round `k` produces journeys with `k-1` transfers; results are collected into a `pareto_set<journey>` per destination.
- **Marking discipline:** bitvecs `station_mark_` / `prev_station_mark_` / `route_mark_` / `rt_transport_mark_` — a stop improved in round k-1 marks its routes for scanning in round k; scanning stops early when nothing is marked (`if (!any_marked) break`). This is the standard RAPTOR marked-routes optimisation, same family as OTP's.
- **Two route loops per round:** `loop_routes<…>(k)` scans static routes; when `Rt` is true, `loop_rt_routes<…>(k)` additionally scans real-time transports. Static and RT are scanned as **separate loops over separate data structures** (see §4).
- **Boarding by earliest-transport lookup:** `get_earliest_transport` / binary search over trip departures within a route (pattern-grouped trips sorted by departure). Frequency handling is by headway arithmetic at scan time (consistent with ADR-008's "closed-form frequency handling in every round" goal — nigiri does not materialise frequency runs either).
- **Pruning machinery OTP does not have in the same form:**
  - **Lower bounds (`lb_`):** per-location lower-bound travel times to destination; footpath/transfer relaxations are rejected when `fp_target_time + lb > time_at_dest` (`fp_update_prevented_by_lower_bound_` counter). This is a Dijkstra-style target-pruning inside RAPTOR.
  - **Ping/pong bounds (`fill_bounds` / `within_bounds`):** a reverse ("ping") search populates per-round, per-location, per-via arrival bounds; the forward ("pong") search prunes any label worse than the bound for the remaining rounds. The code comment notes ping comparison must use `<=` (loose pruning) "so cells with equal arrival times are still populated… Loose pruning with `<=` instead of `<` is always enabled on the CPU. Measured to have ~ the same performance as strict pruning." Bounds are folded across rounds (min/max per round) and across via slots.
  - **Via stops (`Vias` template param, `via_stops_`, `stay_`):** the search natively supports ordered via stops with dwell ("stay") times, tracked as extra label dimensions per location (`best_[i][v]`, `round_times_[k][i][v]`). OTP has no equivalent first-class via mechanism in its RAPTOR.
  - **One-to-all mode (`search_mode::kOneToAll`):** `one_to_all_arrivals_` records arrivals per round for all locations — the analogue of OTP's one-to-many / isochrone searches, built into the same engine.
  - **Intermodal destinations:** a special end station (`special_station::kEnd`) with `dist_to_end_` / `td_dist_to_end_` lets a query end with a street leg (walk/bike/car from the last stop to an arbitrary point), not just at a stop.
- **Multi-criteria variant:** `mcraptor.h` (separate from plain `raptor`) does label-setting Pareto search with a 16-bit criteria bitfield (`mc_criteria.h`): `non_transit_` (7 bits, 5-min bins, saturating at 127), `uses_avoided_mode_` (1 bit), `group_` (3 bits), `switches_` (4 bits). Dimensions are pluggable (`mc_dim` base; `non_transit_dim`, `avoided_modes_dim`, …). Criteria are packed into `criteria_bits_t` (32-bit, register-sized; "narrower costs the GPU ~0.5%").
- **Trip-based (TB) alternative:** `nigiri/routing/tb/query_engine.h`, `tb_search.h`, `tb_data.h` — a trip-based search engine sits alongside RAPTOR; `routing.cc` selects between them. OTP has no TB engine.
- **GPU RAPTOR:** `nigiri/routing/gpu/` (`mcraptor.cuh`, `raptor_impl.cuh`, `device_timetable.cuh`, …) — CUDA implementation of the same algorithms, behind `NIGIRI_CUDA`. No Metro relevance (Android/KMP), but it explains why the criteria bitfield is register-sized.
- **Traffic-day bitsets:** the static timetable stores per-transport service-day bitsets (README: "efficient traffic day bitsets that allows efficient loading of full year timetables! Loading one year of timetable doesn't take much more RAM than loading one month"). This is the same idea as Metro's STIDX service-day handling, but bitset-compressed in the timetable itself rather than in a separate index.

### 3.2 How it differs from OTP's RAPTOR (grounded comparison)

| Aspect | nigiri (MOTIS) — read in code | OTP — well-established design, stated here as the comparison baseline |
|---|---|---|
| Round structure | Transfer-count rounds over marked routes; separate static + RT route loops per round | Same round structure; single loop over patterns with TripTimes resolved per pattern |
| RT handling | **Separate RT timetable overlay** (`rt_timetable`); static timetable is never mutated; RT transports are separate entities, "currently not grouped into routes to simplify the code" (comment in `rt_timetable.h`) | RT updater **mutates in-memory TripTimes** inside the same timetable; RT is a view over the static schedule |
| Pareto criteria | Plain RAPTOR: arrival time + transfers. McRAPTOR: 16-bit packed bitfield (non-transit minutes, avoided modes, group, switches) | Pareto on arrival time, transfers, and **generalized cost** (a weighted scalar combining time, wait, walk, fare-ish penalties) |
| Footpaths | Precomputed footpath graph from OSM (`osr`/`compute_footpaths.cc`) + GTFS `transfers.txt`; **time-dependent footpaths** (td footpaths) that replace static ones at RT-profile stops; footpath relaxations pruned by lower bounds + ping/pong bounds | Footpaths from street graph (or `transfers.txt`); transfers via TransferIndex; no time-dependent footpath concept |
| Transfer times | Per-location transfer time (`get_transfer_time`), adjustable by `transfer_time_settings` (min/additional/factor — mirrored in the API as `minTransferTime`, `additionalTransferTime`, `transferTimeFactor`); `kNoTransferAllowed` sentinel disables transfers at a stop | Per-stop transfer time from `transfers.txt` / station defaults; `minTransferTime` request param |
| Via stops | First-class: ordered vias with stay times as label dimensions | No first-class via support in RAPTOR |
| One-to-all | Built into the same templated engine | Separate search type |
| Frequency | Closed-form headway arithmetic at scan time | Frequency entries expanded in TripPattern |
| Street legs | Intermodal end-station + `osr` street router integrated into the same query (foot/bike/car egress) | Street routing via separate street graph, joined at stops |
| Scale target | Planet-scale, full-year timetables, low memory (bitsets, cista serialization) | Agency/region-scale, in-memory graph |
| Language | C++ (+CUDA) | Java |

**What this means for Metro:** nigiri is a *second, independent* RAPTOR reference implementation alongside OTP — exactly the role the task brief anticipates ("MOTIS is a second RAPTOR reference alongside OTP"). The useful lift is **algorithmic, not code**: ping/pong bounds, lower-bound pruning, the separate-RT-overlay idea, time-dependent footpaths, and the 16-bit packed Pareto bitfield. None of it drops into KMP `commonMain` as C++.

### 3.3 Transfer handling (read: `raptor.h` `update_transfers`, `update_footpaths`, lines 531–700)

Per round, after the route scans, three relaxation passes run in order:

1. **`update_transfers(k)`** — for each stop improved in the previous round, relax the *same-stop* transfer: arrival + per-location transfer time (adjusted by `transfer_time_settings`) becomes the round-k departure readiness at that stop. If the stop is a destination, arrival is relaxed with transfer time 0. Stops whose base location differs (child stops vs parent station, via `rtt_->base(l)` / `tt_.base(l)`) propagate the arrival to the parent station. Transfer time `kNoTransferAllowed` disables the transfer entirely. Every relaxation is gated by three prunes: better than current best, loosely better than best time at destination, and lower-bound-reachable (`fp_target_time + lb <= time_at_dest`) plus ping/pong `within_bounds`.
2. **`update_intermodal_footpaths(k)`** — street-network legs (walk/bike/car) from improved stops, using `osr` routing results / offsets.
3. **`update_footpaths(k)`** — precomputed footpath edges (stop → stop, walk seconds). If a source stop has **time-dependent footpaths** for the active profile, the static footpaths are *replaced* by the td ones for that source (forward search skips static footpaths from td sources; backward search skips targets that are td sources). The same lower-bound + ping/pong pruning applies. Footpath durations pass through `adjusted_transfer_time(transfer_time_settings_, …)`, so the API's `transferTimeFactor` scales walks too.
4. **`update_td_offsets(k)`** — time-dependent offset (e.g. elevator / level-change) relaxations.

**Metro mapping:** this is the closest analogue to Metro's `TransferConfidenceScorer` + STIDX footpath table (ADR-008: footpaths from `transfers.txt` + `parent_station` siblings + `pathways.txt`). nigiri's three-tier split (same-stop transfer time → precomputed footpath graph → time-dependent footpaths) is a cleaner decomposition than Metro's current single footpath table, and the "td footpaths replace static footpaths at that source" rule is a portable idea.

### 3.4 Footpath generation (read: `src/compute_footpaths.cc` header + tree)

Footpaths are computed at **import time** from the OSM street network (`osr`), not at query time: walking edges between nearby stops, with durations from real street routing rather than crow-flies distance. Metro's ADR-008 footpath table is sourced from `transfers.txt` + parent-station siblings (+ `pathways.txt` where applicable) — i.e. schedule-declared transfers only. nigiri adds **radius-derived street-routed footpaths** between stops that have no declared transfer. The Phase B question in ADR-008 ("whether bounded walk-radius footpaths join the table") is exactly the decision nigiri already made: yes, bounded radius, street-routed, precomputed at import.

---

## 4. Deep read (b): GTFS-RT application — how delays propagate

### 4.1 Fetch loop (read: `src/rt_update.cc`, full file, 480 lines; `include/motis/config.h`)

- `run_rt_update()` spawns a coroutine that repeats `update_rt()` every `config.timetable_->update_interval_` seconds — **default 60 s** (`config.h:140`, `update_interval_{60}`; HTTP timeout default 30 s). Metro polls at 120 s TTL; MOTIS's default is twice as frequent.
- **No conditional fetch.** `http_GET` sends only the headers configured statically in `config.yml` (`ep.headers_`). A grep of `include/motis/http_req.h` for `ETag` / `If-None-Match` / `If-Modified-Since` / `conditional` returns **nothing**. MOTIS re-downloads the full feed every cycle. Metro's `ConditionalFetch.kt` (ETag polling) is ahead of MOTIS here — there is nothing to lift; if anything, Metro's conditional fetch is the better pattern.
- All endpoints for all datasets are fetched **in parallel** (`boost::asio::experimental::make_parallel_group`, wait-for-all), then applied to one fresh RT timetable. Per-endpoint Prometheus metrics: updates requested / successful / error, last-update timestamp, and detailed parse statistics (`n::rt::statistics`: total entities, success/fail, alerts, vehicles, trip-resolve errors, unsupported schedule relationships, feed timestamp).
- Failure of one endpoint does not fail the cycle: the exception is caught per endpoint, logged, and counted; the other endpoints still apply.
- **Atomic swap:** the finished `rt_timetable` is wrapped in a new `rt` object (with elevators + a `railviz_rt_index`) and published with `std::atomic_store(&d.rt_, …)` — readers never see a half-applied update. This is the same atomic-pointer-swap idea as Metro's STIDX generation-pointer swap, applied to the RT layer.
- **Incremental vs full rebuild:** if `config.timetable_->incremental_rt_update_` is set, the new RT timetable is *copied from the previous one* (`n::rt_timetable{*d.rt_->rtt_}`) and updated in place; otherwise a fresh RT timetable is created for "today" (`n::rt::create_rt_timetable(*d.tt_, today)`) and every feed is re-applied from scratch each cycle. Default is full rebuild per cycle — simple, and the 60 s cadence bounds staleness.
- Elevator state (SIRI-FM) is fetched the same way and carried over on failure ("keeping previous elevators").

### 4.2 Delay propagation model (read: `nigiri/include/nigiri/rt/rt_timetable.h`, `gtfsrt_update.h`, `frun.h`)

The core design decision, stated in the `rt_timetable.h` header comment:

- **The static timetable is immutable.** RT never mutates it. Instead, a **separate `rt_timetable`** holds "RT transports": modified copies of static trips with per-stop event times (arrival/departure deltas relative to a base day), plus brand-new trips that did not exist in the static schedule (added trips, looked up by `trip_id`).
- To change a static trip, nigiri **deactivates bits** for the affected static transport in a *copied* bitfield appended to the RT timetable's own `bitfields_`, and re-points the transport's `transport_traffic_days_` entry at the copy, tagged with `kRtBitfieldFlag` (`0x8000'0000`). The static timetable's bitfields are untouched.
- **RT transports are not grouped into routes** ("to simplify the code. If this leads to performance issues during the routing, grouping into routes can be introduced for real-time routing as well"). The RAPTOR RT loop (`loop_rt_routes`) therefore scans per-transport, not per-route — a deliberate simplicity-vs-speed trade-off, and a known performance caveat.
- **Per-stop state:** `rt_data_state` per event — `kNoRtData`, `kInconsistent`, `kObserved`, `kPropagated`, `kPredicted`. Delays are classified by provenance: *observed* (vehicle already passed the stop), *propagated* (delay carried forward from an earlier observed stop), *predicted* (schedule-based forecast). This is a finer distinction than Metro's current RT model (which fuses TripUpdates into departures) and is directly relevant to Metro's stale-badge / confidence work: a propagated delay is less certain than an observed one.
- **Delay propagation itself:** a TripUpdate's per-stop delay is applied to the RT transport's event times; downstream stops inherit the delay until a later update overrides it (`frun` = "full run" — the RT view of one trip run with scheduled vs actual stops, tracks, and times; `run_stop` exposes `get_stop()` vs `get_scheduled_stop()`, `get_track_override()`, per-event provider/trip/route). `resolve_conflicts()` runs after all feeds are applied (in `finalize_rtt`) to reconcile overlapping updates from multiple feeds for the same trip; `update_lbs()` refreshes the lower bounds after RT application.
- **Cancellation:** cancelled RT transports are skipped in the RAPTOR RT loop (`rt_transport_is_cancelled_` check when marking).
- **Alerts:** `gtfsrt_alert.h` / `gtfsrt_resolve_run.h` — service alerts resolved against trips/stops/routes with per-entity success/failure statistics.
- **RT interval:** the RT timetable covers a bounded window around the base day (`kRtIntervalBuffer` = 1440 min on each side); `is_in_rt_interval()` gates which static transports are RT-eligible. Trips outside the window are static-only — a clean answer to "how far ahead does RT apply", which Metro's 120 s TTL + stale badges approximate differently.

**Metro mapping:** Metro's `PollingGtfsRealtimeClient.kt` + `PortableFeedDecoder.kt` fuse TripUpdates into departures on top of the static index. nigiri's overlay model is architecturally cleaner (static data never mutated; RT is a separate, atomically swapped layer) and its `rt_data_state` provenance taxonomy (observed / propagated / predicted / inconsistent) is a portable idea for Metro's `Realtime.kt` / `RealtimeEntities.kt` confidence/staleness model. The full-rebuild-per-cycle + atomic swap is also directly portable as a pattern. The per-transport (ungrouped) RT scan is a *caution*, not a pattern to copy.

---

## 5. Deep read (c): the tiles server and offline map delivery

- **Endpoint (read: `src/endpoints/tiles.cc`, full file):** `GET /tiles/{z}/{x}/{y}.mvt`-style URLs parsed by `tiles::parse_tile_url`; serves `application/vnd.mapbox-vector-tile`, gzip-encoded, from a pre-imported tile DB (`tiles_data_.db_handle_` / `pack_handle_` / `render_ctx_`). It **requires** gzip in `Accept-Encoding` (otherwise HTTP 501) and returns 404 for unparseable tile URLs. This is a thin shim over the `tiles` library's `get_tile()`.
- **Library (read: `motis-project/tiles` README, direct):** "All-in-one vector tile server backend" — imports OSM `.pbf` (+ coastline shapefiles) into a tile database via `tiles-import`, serves Mapbox Vector Tile spec tiles consumable by any compatible renderer (mapbox-gl-js etc.), with Lua-scripted map profiles and example Mapbox GL styles. Also usable as an embeddable C++ library or a standalone server executable. Status note in its README: "Basic functionality works, performance (import and server) is good (also for the planetfile), fancy features are in active development."
- **What it implies for offline map delivery:** MOTIS's model is **server-side vector tiles rendered on demand from an OSM import** — the opposite of Metro's model. Metro ships **prebuilt MBTiles** offline (`MbtilesTileServer.kt`, `MbtilesValidator.kt`, `app/src/main/assets/offline/debug-gtfs.zip` pattern; MapLibre reads local MBTiles). MOTIS has no MBTiles concept and no on-device story: it assumes a server with the OSM planet/region import and serves tiles over HTTP. The `tiles` library is C++ and cannot run in Metro's KMP commonMain.
- **Portable ideas only:**
  - Vector-tile + gzip + Mapbox spec is the same wire format MapLibre already consumes — no change needed in Metro.
  - The Lua-profiled style concept (one import, restyleable layers) is a build-time idea for whoever generates Metro's MBTiles, not a runtime lift.
  - The endpoint's strictness (gzip-required → 501, unknown tile → 404) is a minor API-design note.
- **Verdict: IDEAS-ONLY, and thin ones.** Do not chase MOTIS for offline maps; Metro's MBTiles approach is the right on-device answer and MOTIS offers no code for it.

---

## 6. Deep read (d): the API / HTTP surface

`openapi.yaml` (OpenAPI 3.1.0, version `v6`, 220,384 bytes, read live) exposes:

| Path | Ops | What it does |
|---|---|---|
| `/api/v6/plan` | GET + POST | Journey planning (the main endpoint). Params (read): `maxTransfers` (0 = direct only), `minTransferTime`, `additionalTransferTime`, `transferTimeFactor`, `pedestrianProfile` (**enum `FOOT` / `WHEELCHAIR`** — accessibility is a first-class profile for pedestrian routing in transfers), `pedestrianSpeed`, `arriveBy` (departure vs arrival time semantics), time-window params, `date`/`time`. |
| `/api/v1/one-to-many` | GET + POST | One origin → many destinations |
| `/api/experimental/one-to-many-intermodal` | GET + POST | Intermodal one-to-many |
| `/api/v6/one-to-all` | GET | Isochrone / all-destinations |
| `/api/v1/geocode`, `/api/v1/reverse-geocode` | GET | ADR geocoding |
| `/api/v6/trip` | GET | Single trip detail |
| `/api/v6/refresh-itinerary` | GET + POST | Re-plan / refresh a previously returned itinerary (RT-aware refresh) |
| `/api/v6/stoptimes` | GET | Departures board |
| `/api/v6/map/trips`, `/api/v1/map/initial`, `/api/v6/map/stops`, `/api/v1/map/levels`, `/api/experimental/map/routes`, `/api/experimental/map/route-details` | GET | Map overlays: trips, stops, levels (indoor), routes |
| `/api/v1/rentals` | GET | GBFS sharing vehicles |
| `/api/v1/health` | GET | Health check |
| `/api/debug/transfers` | GET | Debug transfer graph |

Plus an MCP endpoint (`src/endpoints/mcp.cc` — MOTIS exposes its API to AI agents) and OJP (`src/endpoints/ojp.cc`, the European Open Journey Planning standard).

**Relevance to Metro's `HybridRoutingProvider` pattern** (`core/atlas-routing/.../HybridRoutingProvider.kt`, `OpenTripPlannerRoutingProvider.kt`, `RoutingProvider.kt` in `core/atlas-contracts`): the `plan` endpoint is the same shape as OTP's plan endpoint — JSON in, journeys out — so a MOTIS-backed provider would plug into the same `RoutingProvider` seam as the OTP provider. Differences that matter for a provider implementation: `maxTransfers` counts *changes* (not legs); `pedestrianProfile=WHEELCHAIR` is a query param (Metro's step-free wheelchair axis maps directly onto it, no post-filtering needed); `refresh-itinerary` gives RT-aware re-planning of a held itinerary (Metro has no equivalent endpoint — its refresh is client-side re-query); `one-to-all` gives isochrones natively.

**JVM/Kotlin surface — verified, and it exists (but not from MOTIS itself):**
- **motis-ktor-client** (`Litote/motis-ktor-client`, verified live via `gh api` + search-index README): Kotlin Multiplatform Ktor client for the MOTIS API, defaulting to Transitous (`https://api.transitous.org/`). Generated from the MOTIS **v2.10.2** OpenAPI spec with `openapi-ktor-client-generator`. Targets: **JVM (`jvm`), JS, wasmJs, iOS/macOS/Linux native**. Maven Central: `org.litote:motis-ktor-client:<version>`. Clients: `RoutingClient` (`plan`, `oneToMany`, `oneToManyPost`, `oneToManyIntermodal`, `oneToManyIntermodalPost`, `oneToAll`), `GeocodeClient`, `TimetableClient` (`trip`, `refreshItinerary`, `stoptimes`), `MapClient`, `DebugClient`, `Client` (`health`). **License: Apache-2.0** (the bundled OpenAPI spec inside it is MIT, per its README). Latest release **v0.2.0, 2026-11-24**. Repo pushed 2026-12-07T11:21:13Z, **1 star** — tiny, single-maintainer, very new. The generated spec (v2.10.2) lags the live API (v6 / v2.11.4) by one minor — endpoint drift must be checked before use.
- **motis-java-client** (`bileto/motis-java-client`, search-index only): Java/Spring API client, 3 stars, updated 2026-10-22. Not verified by direct read; JVM-only, Spring-based — a poor fit for KMP commonMain.
- **Transitous** (community MOTIS instance, `api.transitous.org`, global coverage): usable as a remote routing backend with a usage policy requiring a `User-Agent` header with app name, version, and contact. This is the only realistic way Metro talks to MOTIS without self-hosting: remote service, not embedded engine.
- **No JNI / bindings / WASM build of the engine itself** was found in the MOTIS repo (no `jni/`, no wasm target in CMake presets observed in the tree listing; the repo ships native binaries per platform). A search-index blog claim about "WASM implementations of the MOTIS engine" was **not** corroborated by any direct read and is treated as unverified.

---

## 7. What is C++ (not portable) vs portable

| Item | Form | Portable to Metro? |
|---|---|---|
| nigiri RAPTOR / McRAPTOR / TB / GPU search | C++ templates + CUDA, `cista` serialization, bitvecs | **No, as code.** Concepts only (see §8). A C++ engine does not drop into KMP commonMain. |
| nigiri RT overlay (`rt_timetable`, `gtfsrt_update`) | C++ / protobuf | **No, as code.** Overlay model + provenance taxonomy are portable concepts. |
| osr street router + footpath generation | C++ | **No, as code.** Bounded-radius street-routed footpaths are a portable *import-time* idea. |
| tiles library + endpoint | C++ | **No.** Metro's MBTiles path is the correct on-device answer. |
| adr geocoder | C++ | **No.** Metro has no geocoder surface in scope. |
| MOTIS server binary (self-hosted) | Native binaries per platform | **As a remote service only.** Metro's `HybridRoutingProvider` could talk to a self-hosted MOTIS or Transitous over HTTP. Not on-device. |
| OpenAPI spec (`openapi.yaml`, MIT) | YAML | **Yes, as a spec.** Regenerate a KMP client from it (or use motis-ktor-client, Apache-2.0). |
| motis-ktor-client | Kotlin Multiplatform, Apache-2.0 | **Yes, as a dependency** — JVM target exists; Android target is *not* listed (jvm/js/wasmJs/native only — no `android` target in the table). Needs verification that the JVM artifact works on Android / whether an Android target can be added. |
| Algorithmic patterns (bounds, overlays, td footpaths, bitfield Pareto) | Prose / pseudocode in this report | **Yes, as ideas** — reimplement in Kotlin in `commonMain`. |

---

## 8. Pattern → Metro mapping (verdicts)

All Metro paths verified against the live master tree listing saved at `~/workspace/metro-intellitrip-docs/rea-pass-2/metro-tree-9685075.txt`. Metro files cited exist at `master` 9685075.

### REUSABLE CODE (MIT, copy only with attribution + notice kept)

1. **The OpenAPI spec as a client-generation input.** `openapi.yaml` (MIT) can be fed to an OpenAPI generator to produce a KMP client, or the existing `motis-ktor-client` (Apache-2.0, see #2) can be depended on. **Touches:** new provider in `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/` (sibling of `OpenTripPlannerRoutingProvider.kt`), implementing `core/atlas-contracts/.../RoutingProvider.kt`; surfaced through `HybridRoutingProvider.kt`. **Caveat:** generated spec is v2.10.2 vs live v2.11.4 — regenerate from the live spec before trusting it.
2. **`motis-ktor-client` as a dependency (not a copy).** Apache-2.0, KMP, JVM target. **Touches:** same provider files as #1, plus build files. **Caveats:** 1 star, single maintainer, v0.2.0 (2026-11-24), no Android target listed — verify Android/JVM-artifact compatibility and the v2.10.2 spec lag before adopting. Do not vendor its generated code without checking the generator's output license header (the spec inside is MIT; the client is Apache-2.0).
3. **Nothing else is directly copyable.** The engine, RT layer, street router, tiles, and geocoder are all C++. There is no Kotlin, no JNI, no WASM engine artifact in the repo to copy.

### IDEAS-ONLY (reimplement in Kotlin; do not port C++ line-by-line)

4. **Ping/pong + lower-bound pruning for RAPTOR.** Reverse search populates per-round/per-location bounds; forward search prunes labels worse than the bound; footpath relaxations additionally gated on `target_time + lb <= best_time_at_dest`. **Touches:** `core/atlas-routing/.../StaticNetworkPlanner.kt` (Phase B/C of ADR-008 D5, `docs/decisions/ADR-008-raptor-stidx-v5.md`). **Value:** the main performance lever nigiri has that Metro's planned RAPTOR (ADR-008 Phase A) does not yet specify. **Status:** open decision D5 — this is a reference for the Phase B/C design, not a settled choice.
5. **Separate RT timetable overlay (static immutable + RT layer + atomic swap).** Static index never mutated; RT updates build a fresh overlay and swap it atomically; full rebuild per cycle with an incremental option. **Touches:** `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt`, `core/atlas-domain/.../Realtime.kt`, `RealtimeEntities.kt`, and the STIDX refresh path in `core/atlas-gtfs-static/.../StaticFeedRefresher.kt`. **Value:** cleaner than mutating fused departures; makes "stale RT" a property of the overlay's age, which fits Metro's stale-badge model.
6. **RT provenance taxonomy: observed / propagated / predicted / inconsistent (+ no-data).** Per-event state instead of a single delay number. **Touches:** `core/atlas-domain/.../Realtime.kt`, `RealtimeEntities.kt`; display in `app/src/main/java/com/intellitrip/DepartureRealtime.kt`. **Value:** directly improves transfer-confidence and stale-badge semantics — a propagated delay should score lower confidence than an observed one. Feeds `TransferConfidenceScorer.kt`.
7. **Three-tier transfer model: same-stop transfer time → precomputed footpath graph → time-dependent footpaths (td replaces static at that source).** **Touches:** `core/atlas-routing/.../TransferConfidenceScorer.kt`, `StaticNetworkPlanner.kt`, and the STIDX v5 footpath table writer/reader (`core/atlas-gtfs-static/.../StopTimeIndex.kt`, ADR-008). **Value:** gives ADR-008 Phase B a concrete decomposition; the td-footpath replacement rule is the novel part (elevator/level-change dependent walks).
8. **Bounded-radius, street-routed footpaths at import time.** **Touches:** STIDX v5 footpath table (`StopTimeIndex.kt` + ADR-008 Phase B decision point). **Value:** answers ADR-008's open Phase B question ("whether bounded walk-radius footpaths join the table") with a precedent: yes, bounded, precomputed at import. Metro would need its own street network source (OSM extract) — that dependency is the cost.
9. **16-bit packed Pareto bitfield (non-transit minutes / avoided modes / group / switches).** **Touches:** `core/atlas-routing/.../StaticNetworkPlanner.kt` (Pareto selection, currently 3-axis per ADR-008/ADR-007) and `core/atlas-domain/.../Journey.kt`. **Value:** a compact multi-criteria label representation if Metro ever extends beyond its 3-axis Pareto (e.g. adding a walk-time or avoided-mode axis). Note the GPU-driven reason for the packing (register size) does not apply to Metro; the *idea* of saturating binned criteria does.
10. **Via stops with stay times as first-class label dimensions.** **Touches:** `StaticNetworkPlanner.kt`, `Journey.kt`. **Value:** low priority; Metro has no via-stop feature. Noted for completeness.
11. **RT update cadence + metrics discipline.** 60 s default poll (vs Metro's 120 s TTL), parallel per-endpoint fetch, per-endpoint success/error/last-update metrics, detailed parse statistics, failure of one feed never fails the cycle. **Touches:** `PollingGtfsRealtimeClient.kt`, `ConditionalFetch.kt`. **Value:** operational pattern; note MOTIS does *not* do conditional fetch (see §9 — Metro is ahead here).
12. **Wheelchair as a pedestrian profile query param (`pedestrianProfile=WHEELCHAIR`).** If Metro ever talks to a MOTIS/Transitous backend, step-free routing is a server-side param, not client post-filtering. **Touches:** `HybridRoutingProvider.kt` / `OpenTripPlannerRoutingProvider.kt` (provider contract) and the wheelchair axis in the planner. **Value:** only in the remote-service scenario.

### DO NOT LIFT / HONEST LIMITS

- **The C++ engine does not drop into KMP commonMain.** No JNI bindings, no WASM build, no Kotlin code in the repo. Any "embed MOTIS in the app" idea is a non-starter without a separate native-library project (JNI + NDK + packaging the OSM/GTFS import pipeline) — out of scope for this pass and, for an offline-first Android app, the wrong shape. The realistic integration is **remote service** (self-hosted MOTIS or Transitous) behind `HybridRoutingProvider`.
- **RT transports ungrouped into routes** is a known nigiri simplification with a performance caveat, stated in its own header comment. Do not copy that shape into Metro's planner.
- **No conditional fetch in MOTIS.** Metro's ETag polling (`ConditionalFetch.kt`) is better; do not regress it toward MOTIS's always-full-download loop.
- **Transitous as a backend** means depending on a community service with a usage policy (User-Agent with app name/version/contact required) and no SLA. Metro's offline-first design (STIDX + MBTiles) exists precisely to avoid that dependency. A MOTIS provider only makes sense as a *fallback/online* leg in `HybridRoutingProvider`, never as the primary.
- **motis-ktor-client is 1 star / v0.2.0 / single maintainer.** Treat as a candidate dependency to evaluate, not a trusted foundation. Its spec lag (v2.10.2 vs v2.11.4) must be closed by regenerating from the live spec.

---

## 9. MOTIS vs Metro — where Metro is ahead

Worth recording so the comparison is honest in both directions:

- **Conditional fetch:** Metro `ConditionalFetch.kt` does ETag polling; MOTIS re-downloads full feeds every 60 s with no conditional headers.
- **Offline-first:** Metro's STIDX flat-binary index + MBTiles work with no network. MOTIS is a server; its offline story is "run the server yourself."
- **KMP portability:** Metro's planner/index are pure `commonMain` Kotlin (JVM + Android + WasmJs). MOTIS is native-only.
- **STIDX v5's columnar pattern layout** (ADR-008) is arguably better suited to RAPTOR scanning than nigiri's `cista`-serialized timetable for the on-device case — nigiri optimises for server memory, STIDX for zero-dependency multiplatform reads.

---

## 10. What stayed unverified

- **Individual licenses of the 17 pinned `.pkg` dependencies** other than nigiri/osr/tiles (adr, cista, boost, geo, net, reflect-cpp, openapi-cpp, prometheus-cpp, lz4, mimalloc, unordered_dense, utl, ctx, tg, googletest, opentelemetry-cpp). Only the three reuse-relevant ones were read live. No copyleft is suspected, but a vendoring decision must re-check each.
- **`motis-java-client`** (bileto, 3 stars): search-index only; not read directly. JVM/Spring shape makes it a poor KMP fit regardless.
- **Whether `motis-ktor-client`'s JVM artifact works on Android**, and whether its generated models cover the v6 `plan` response fully. Not tested (research only, no builds). The repo's target table lists no `android` target.
- **Blog claim of a WASM MOTIS engine build:** seen in search-index results only; no corroboration in the repo tree (no wasm target found). Treated as unverified.
- **Transitous coverage for Metro Transit (Minneapolis)** specifically: Transitous is global "as far as available"; whether Twin Cities GTFS/GTFS-RT is actually in its instance was not checked in this pass. A remote-service decision must verify coverage + the usage policy first.
- **OTP-side details** in the §3.2 comparison table are stated from established OTP design knowledge, not from a fresh OTP read in this pass; they are the comparison baseline, not findings about MOTIS.
- **No HTTP 429 encountered.** All `gh api` reads succeeded; no verdict is conditional on rate limiting.

---

## 11. Source index (direct reads unless noted)

- MOTIS repo meta + LICENSE + HEAD: `gh api repos/motis-project/motis`, `…/commits/master`, `…/contents/LICENSE` (HEAD `35b4b090`, 2026-12-07).
- MOTIS tree (recursive): `gh api repos/motis-project/motis/git/trees/master?recursive=1`.
- `.pkg` (pinned deps incl. nigiri `7575542b`), `CMakeLists.txt`, `README.md`, `openapi.yaml` (220,384 bytes, v6), `src/rt_update.cc` (full), `src/http_req.cc` (partial), `src/endpoints/routing.cc` (partial), `src/endpoints/tiles.cc` (full), `include/motis/config.h` (grep: `update_interval_{60}`), `ui/api/LICENSE`.
- nigiri: repo meta + LICENSE (MIT 2022), `include/nigiri/routing/raptor/raptor.h` (full, ~700 lines), `raptor/mcraptor.h` (partial), `routing/mc_criteria.h` (partial), `rt/rt_timetable.h` (partial), `rt/gtfsrt_update.h` (partial), `rt/frun.h` (partial).
- tiles lib: repo meta (MIT, 14 stars) + README (direct read).
- osr lib: repo meta (MIT).
- motis-ktor-client: repo meta + README via `gh api` (Apache-2.0, v0.2.0, 2026-11-24, 1 star); target/usage detail via search-index (klibs.io) — flagged as search-index where it exceeds the direct read.
- Metro: `~/workspace/metro-intellitrip-docs/rea-pass-2/metro-tree-9685075.txt` (all cited Metro paths verified present); ADR-008 read live via `gh api` (`GhostMan612/Metro-IntelliTrip`, `docs/decisions/ADR-008-raptor-stidx-v5.md`, ref `master`).
