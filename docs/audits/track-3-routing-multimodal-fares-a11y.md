> Provenance: audit written 5 Dec 2026 against master 55eb754; verdict NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR. Placed in-repo 7 Dec 2026 (closeout, PR TBD); content below this line unchanged.

# Track 3 — Routing / Multimodal / Fares / A11y — Adversarial Audit Findings

**Repo:** GhostMan612/Metro-IntelliTrip — local clone `~/workspace/repos/Metro-IntelliTrip`,
checked out on `master` **55eb754** (merge PR #23 `perf/stidx-v3-to-v4-transcode`), clean tree.
Default branch is `master`, not `main`.
**Lens:** Transit / GTFS / GTFS-RT & Offline Multimodal Routing 10-Pack Masterbook, Packs 5–7
(notes: `~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md`,
read in full first; source claims C5/C6/C7 in that file treated as **claims, not facts**).
**Date:** 5 Dec 2026. **Mode:** read-only, code + docs only. No commit, push, merge, PR, or code
modification. **No build or test run was performed** — no Android SDK/JDK on this VM, so no Gradle
result is claimed anywhere in this file; every test-coverage statement below is a read of test
source, not an execution. No live feed was fetched; feed-content exposure (e.g. whether Metro
Transit's live `gtfs.zip` contains `exact_times=1` rows) is **untested**, not assumed.

## Verdicts

| Claim | Verdict | One line |
|---|---|---|
| **C5** — RAPTOR-lite is planned (MP-05), not built; routing today is a hybrid candidate-search planner + remote OTP adapter | **HELD, with corrections** | Core claim verified in full; the handbook's "default 180 s boarding buffer" is **not** in code (null `min_transfer_time` → 0 s, same-stop buffer is literally 0 s); walk speed is 1.35 m/s, not the book's 1.2; the app requests `maxTransfers = 2`, not the planner's null-default 1; the MP-05 blueprint file does not exist |
| **C6** — Shape simplification is stride decimation, not Douglas-Peucker; no Polyline6 | **HELD, with corrections** | `simplify()` verified as stride decimation; **additionally** shapes are stride-decimated a second time at ingest (cap 1500), `simplify()` ignores zoom, and viewport clipping drops through-segments; MapLibre bulk GeoJSON verified, but it is **five** sources, not the book's "single GeoJsonSource" |
| **C7** — No GTFS-Fares v2 at all; a11y half-built; frequencies parsed and used | **INCOMPLETE / PARTLY WRONG** | Fares half **held** (zero fare-file hits; `Agency.fareUrl` is the only fare surface, and it is never displayed). Frequencies half **held with a correction** (`exact_times` is parsed but never read — schedule-based frequency trips get phantom synthetic runs). A11y half **wrong as written**: `wheelchairAccessible` is trip-level only, is parsed and stored but **never consumed anywhere** — not "plumbed through the board"; there is no stop-level `wheelchair_boarding` field at all, no step-free filter, and no `pathways.txt`/`levels.txt` |

**Counts: 5 MAJOR, 8 MINOR.** Severity per brief: MAJOR = wrong route, impossible transfer,
wrong fare/a11y info, or missing capability the plan promises; MINOR = gap, doc drift, perf.

---

## C5 — Routing: what the planner really is (verified)

### C5.1 No RAPTOR, no rounds, no Pareto, no footpath table — VERIFIED

- Zero `raptor` / `pareto` / `footpath` hits in any `.kt` file (case-insensitive, whole repo
  excluding `/build/`). The only `raptor` hits in the repo are docs: `docs/ADR/007-routing-core.md:19`
  ("OTP's RAPTOR algorithm is better than the in-process planner") and
  `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md:107` (the MP-05 row).
- The only `round` hits in routing code are `round trip` in test comments; there is no
  round-based search. `StaticNetworkPlanner` (`core/atlas-routing/.../StaticNetworkPlanner.kt`,
  1188 lines) is a candidate-search planner:
  - collects candidate boardings across origin stops, earliest-departure first
    (`buildOptions`, `:290-...`);
  - direct journeys via `directJourney` (`:725`), one-transfer via `onwardJourney` (`:752`),
    two-transfer via `doubleOnwardJourney` (`:818`), each taking the **earliest catchable**
    onward connection (`earliestConnection`, `:925`) — never a set of Pareto-optimal trade-offs;
  - results are `options.sortedBy { it.arrival }` then `.take(maxJourneys)` (`:258`, `:271`) —
    earliest arrival wins, nothing else is ranked or retained (see finding T3-M4).
- Transfer pruning uses reverse indexes and reachability caches (`SearchContext`, `:~470-670`),
  plus a "transfer hubs" set built from destination-reaching trips (`transferHubStops`) — that is
  a pruning heuristic, not a footpath table. No precomputed stop-pair walk table exists anywhere.

### C5.2 Bounds and candidate limits — VERIFIED (with the exact numbers)

| Bound | Value | Location |
|---|---|---|
| `maxTransfers` when request leaves it null | **1** | `StaticNetworkPlanner.kt:294` (`request.maxTransfers ?: 1`) |
| `maxTransfers` the app actually requests | **2**, both modes | `IntelliTripViewModel.kt:1280` (DEPART_AT), `:1288` (ARRIVE_BY) |
| `maxJourneys` returned | 5 | `StaticNetworkPlanner.kt` ctor, `:~171` |
| Departure window | 180 min from earliest | `:180` |
| `maxCandidates` boardings expanded | 400 (1-transfer); **120** when `maxTransfers >= 2` | `:182`, `:332-336`, `MAX_TWO_TRANSFER_CANDIDATES = 120` (`:1162`) |
| Access stops per end | 12 nearest within walk limit | `:199`, `:231-232` |
| `maxWalkMeters` / walk speed defaults | 2000 m / **1.35 m/s** | `Journey.kt:13-14` (`TripPlanRequest`); `GeoMath.WALK_SPEED_METERS_PER_SECOND = 1.35` (`GeoMath.kt:29`) |
| Frequency-run expansion cap (planner) | 300 runs per window | `StaticNetworkPlanner.kt` `expandedRuns` (`:676-724`) |

- **Correction to the handbook note:** the book's walk speed is 1.2 m/s (Pack 5 footpaths, Pack 6
  bike/walk); the repo uses **1.35 m/s** everywhere (`GeoMath.kt:29`, doc'd as "a brisk but
  ordinary walking pace, ~4.9 km/h"). A 1.35 m/s walk over a crow-flies distance is doubly
  optimistic next to the book's numbers — see T3-M5.
- `maxTransfers >= 3` is **silently capped at 2**: `doubleOnwardJourney` is the deepest search
  and is gated only on `>= 2` (`:408`); nothing errors, clamps visibly, or reports the cap
  (finding T3-m1).

### C5.3 Transfers come from `transfers.txt` + parent stations — VERIFIED, and the buffer story is worse than the claim

- `transfers.txt` is parsed (`GtfsStaticParser.kt:157,220`, `parseTransfers` `:529-549`) into
  `Transfer(fromStopKey, toStopKey, type, minTransferSeconds: Int?)` (`StaticTransit.kt:82-87`).
  `min_transfer_time` is nullable; absent → `null` (`:546`).
- `earliestConnection` (`StaticNetworkPlanner.kt:925-1007`) builds boarding stops three ways:
  1. **Same stop: buffer `0L`** — `boardingStops[firstAlight.stopKey] = 0L` (`:939`). A departing
     trip leaving in the same second the rider alights is "catchable".
  2. **Same-station siblings: walk time only, no `min_transfer_time`** — haversine metres ÷ walk
     speed (`:949-957`); the feed's `min_transfer_time` is never consulted for these.
  3. **`transfers.txt` pairs: walk time + `min_transfer_time`, null → 0** —
     `(walking / walkSpeedMps).toLong() + (transfer.minTransferSeconds ?: 0)` (`:962-963`).
- **There is no default 180 s boarding buffer anywhere in routing.** The only `180` in the
  routing module is the 180-minute departure window (`:180`) and the ±180 s realtime-delay
  thresholds (`:1086-1087`). The handbook's "transfers.txt `min_transfer_time` or default 180 s"
  (Pack 5) is **not implemented**: a `transfers.txt` row without `min_transfer_time`, a
  same-station change, and a same-stop change all resolve to walk-time-only or zero buffer.
  Finding T3-M1.
- `TransferType` is effectively boolean in the search: only `NO_TRANSFER` is ever tested
  (`:611` in pruning, `:960` in the timed search). `RECOMMENDED` / `TIMED` / `TRANSFER` are
  never distinguished, and `transfer_type` 4/5 (in-seat transfers) are folded into
  `RECOMMENDED`/`TIMED` (`GtfsStaticParser.kt:535-536`) with no `IN_SEAT` value in the enum
  (`StaticTransit.kt:89`). Unknown `transfer_type` defaults to `RECOMMENDED` (`:545`) —
  silently permissive. Finding T3-m2.
- `TransferConfidenceScorer` / `TransferIntelligenceService` exist (`TransferConfidenceScorer.kt`,
  `TransferIntelligenceService.kt`) but are **post-hoc scoring, not search**: the planner
  hardcodes `confidence = TransferConfidence.SCHEDULED_UNKNOWN, rationale = "scheduled buffer
  from static timetable"` on every connection it builds (`onwardJourney`, `doubleOnwardJourney`),
  and scoring runs only afterwards via `AtlasEngine.planJourney`
  (`AtlasEngine.kt:106,112`, `evaluateTransfers` `:156`). The scorer's own
  `min_transfer_time` guard (`TransferConfidenceScorer.kt:63-72`, "Buffer Xs is below the minimum
  transfer time of Ys") **can never fire through the engine path**: `AtlasEngine` passes
  `emptyList()` as the transfers argument at `:106` and `:112`, and `evaluateTransfers` defaults
  it to `emptyList()` too. Finding T3-m3. (The ViewModel imports `TransferIntelligenceService`
  at `IntelliTripViewModel.kt:28` but never uses it — dead import.)

### C5.4 OTP adapter + hybrid — VERIFIED

- `OpenTripPlannerRoutingProvider` (`core/atlas-routing/.../OpenTripPlannerRoutingProvider.kt`,
  331 lines) is a **remote** adapter: constructor `baseUrl`, `planUrl` builds a GET against
  OTP 1.x REST (`/otp/routers/default/plan`, `mode=TRANSIT,WALK`, `numItineraries=5`,
  `:69-113`); response mapping is hand-rolled JSON (`parsePlan`, `:125-...`), verified per
  ADR-007 against a hand-authored OTP 2.x payload, not a live capture (ADR-007, "Consequences").
- `HybridRoutingProvider` (`HybridRoutingProvider.kt:23-76`): local first; remote only when local
  returns zero journeys; failures degrade to `PartialResult` with gaps recorded, never an empty
  `Success`. Matches ADR-007 (`docs/ADR/007-routing-core.md` — "Hybrid. The in-process
  `StaticNetworkPlanner` answers first; an OTP service covers what it cannot"), which is where
  ADR-007 is documented (the claim's parenthetical question — answered: `docs/ADR/007-routing-core.md`).
- Wiring is opt-in at build time: `AtlasHost.engineForRouting` (`AtlasHost.kt:202-226`) uses
  local-only when `BuildConfig.OTP_ENDPOINT` is blank (default: the Gradle property
  `intellitrip.otpEndpoint` defaults to empty, `app/build.gradle.kts:9-16,31`), Hybrid otherwise.
  **No remote endpoint is committed; the OTP path is dead by default.** Live OTP verification
  is an open item (AGENTS.md "Phase status", `docs/OTP_DEPLOYMENT.md:96-100` — response mapper
  tested against structurally faithful OTP 2.x payloads, field drift "remains a deployment-time
  check"). Untested from this VM.
- **Correction / gap:** `planUrl` never sends `maxTransfers`, walk speed, or max walk distance
  (`:69-113` builds only from/to/arriveBy/numItineraries/mode/date/time), and `HybridRoutingProvider`
  returns remote journeys unfiltered — so a configured OTP can return 3+-transfer itineraries the
  local planner would refuse, and the app presents them identically. Finding T3-m7 (latent while
  the endpoint is unset). The adapter also drops OTP leg geometry (`mapLeg`, `:181-...`, reads no
  `legGeometry` field), so OTP journeys fall back to straight stop-to-stop connectors in
  `RouteGeometry` when the trip cannot be resolved to a local shape.
- **Doc claim is false:** ADR-007:18, `HybridRoutingProvider.kt:20`, and `docs/OTP_DEPLOYMENT.md:5`
  all say OTP covers "fare-aware itineraries". The adapter reads **no fare field** from any OTP
  response (full read of the file: `mapLeg`/`mapItinerary`/`buildTransfers` touch only
  times, ids, names, points, `departureDelay`/`delay`, `realTime`). There is no fare-aware
  itinerary on either path. Finding T3-m6 (doc drift; no user impact while OTP is unset).

### C5.5 MP-05 status — VERIFIED, plus a doc-drift correction

- Master plan row confirmed: `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md:107` —
  `MP-05 | Planner rebuild (RAPTOR-lite) | A | XL | MP-03, MP-04`.
- The "rounds ≤ maxTransfers + 1 (MP-05 G3)" phrase exists exactly once, at master-plan **`:214`**,
  in a latency-budget table ("Planner latency on device | > 3 s p50 on D2 | Index v3 per-stop
  departures, bounded access stops, rounds ≤ maxTransfers + 1 (MP-05 G3)") — it is an MP-05
  **acceptance gate**, not current code. Confirmed: no rounds exist in code (C5.1).
- **Correction:** the blueprint the master plan links to, `docs/blueprints/MP-05-planner.md`,
  **does not exist** — `find . -name "MP-05*"` returns nothing, and `docs/blueprints/` contains
  no `MP-00`…`MP-16` file at all (only `KMP-01-migration.md`, the UI/UX recovery plan,
  `PHASE-00`…`PHASE-09`, `VISUAL-00`…`VISUAL-03`). All 17 MP links in the master plan's phase
  map are dead links. MP-05 is a table row and a gate reference, not a written blueprint.
  Finding T3-m6.
- Pack 6 note from the handbook notes **held**: the book's OTP row ("higher JVM RAM; best for
  dedicated transit servers") does not apply — OTP here is a remote service, never embedded.

### C5.6 Walk / bike — VERIFIED (crow-flies everywhere, no bike)

- Every distance in routing is **great-circle (haversine), never street distance**:
  access/egress legs (`walkLeg`, `StaticNetworkPlanner.kt:1118-1132`, `:1125` `haversineMeters`),
  access-stop selection (`nearestStops`, `:1142-1160`, `:1152`), transfer walks (`:952`, `:962`).
  `GeoMath.distanceMeters` (`GeoMath.kt:34-43`) is the haversine formula; the doc comment on
  `walkMinutes` (`GeoMath.kt:44-53`) says "Straight-line walking time" openly. There is no OSM
  graph, no Valhalla/OSRM, no pedestrian routing on device. The book's barrier warning (a stop
  120 m away across a fenced interstate is really a 1.4 km detour; straight-line underestimates
  by 40–100%) applies in full. Finding T3-M5.
- **Bikes: zero.** No `bikes_allowed` / bike-speed hit in any production `.kt` file; the only
  "bike" hit is a comment in `Journey.kt:64` ("A mode this build does not render as transit,
  such as a bike-share hop"). No `Leg` variant, no speed, no `bikes_allowed` field on `Trip`
  (`StaticTransit.kt:32-41`). Pack 6's bike-and-ride rule (bike 4.2 m/s, respect `bikes_allowed`)
  is entirely unadopted — a cyclist gets walking legs at 1.35 m/s and no bike-permission check.
  Folded into T3-M5.

---

## C6 — Shapes: stride decimation, confirmed twice over (verified)

### C6.1 `simplify()` is stride decimation — VERIFIED

`TransitRenderPipeline.simplify()` (`core/atlas-map/.../TransitRenderPipeline.kt:159-172`), read in full:

```kotlin
private fun simplify(points: List<GeoPoint>): List<GeoPoint> {
    if (points.size <= MAX_SHAPE_POINTS) return points
    val step = (points.size / MAX_SHAPE_POINTS).coerceAtLeast(1)
    val reduced = ArrayList<GeoPoint>(MAX_SHAPE_POINTS + 1)
    var index = 0
    while (index < points.size) { reduced += points[index]; index += step }
    if (reduced.last() !== points.last()) reduced += points.last()
    return reduced
}
```

- `MAX_SHAPE_POINTS = 2_000` (`:27`). Step = `size / 2000`, integer division; every Nth point
  kept, first and last forced. No perpendicular-distance test, no ε, no angle test — it is
  **blind stride decimation**, not Douglas-Peucker. Zero `Polyline6` / `Douglas` / `Peucker`
  hits in any `.kt`/`.kts` file repo-wide. Pack 2's "Douglas-Peucker (ε = 5 m) + Google
  Polyline6 cuts storage 10×" is unadopted. C6 core claim **held**.
- **Correction — it is decimation twice, not once.** Shapes are stride-decimated **at ingest**
  too: `GtfsStaticParser.downsample` (`GtfsStaticParser.kt:492-503`, `MAX_SHAPE_POINTS_PER_SHAPE
  = 1500`, `:505`) uses the identical stride algorithm on `shapes.txt` at parse time ("retaining
  them all exhausted a phone heap"). A shape therefore survives at most 1500 points in the feed,
  then at most 2000 (no-op in practice, since 1500 < 2000) at render. The render cap is near-dead
  code for parsed shapes; the ingest cap is the binding one. Finding T3-m4.
- **Correction — `simplify()` ignores zoom.** Its own doc comment (`:155-158`) says it "drops
  points that are visually indistinguishable at the current zoom", but the function takes no zoom
  parameter and applies the same stride in both the `SIMPLIFIED` (zoom 13–14) and `INDIVIDUAL`
  (zoom ≥ 14) buckets (`zoomBucket`, `:30-34`; `render`, `:36-69`). A zoomed-in street-level view
  gets the same decimation as the zoomed-out one.
- **Can it drop sharp turns / distort shapes? Yes, by construction.** Stride keeps points by
  index, not by geometry: on a winding route with > 1500 shape points, a 90° turn falling
  between two kept indices is replaced by a chord cutting the corner. The risk is bounded in
  practice (1500 points per shape is generous for Metro Transit route shapes; a shape must
  exceed 1500 points before any point is dropped at all), but the failure mode is silent
  distortion, not graceful degradation — and there is no test asserting a kept turn (checked
  `TransitRenderPipelineTest.kt` — no simplify/turn test; coverage read, not run). Finding T3-m4.
- **Adjacent bug in the same function:** shapes are clipped by **point containment**
  (`render`, `:51`: `shape.points.filter { input.camera.bounds.contains(it) }`), not by
  segment–bounds intersection. A long straight segment crossing the viewport with both endpoints
  outside it contributes zero points and the line vanishes from that viewport. Finding T3-m4.

### C6.2 Adjacent built claims — VERIFIED

- **`RouteGeometry` trims shapes to the ridden span — held.** `RouteGeometry.build`
  (`core/atlas-map/.../RouteGeometry.kt:21-56`): transit legs follow the trip's GTFS shape via
  `trimToSpan` (`:63-72`, nearest-shape-point indices, sublist between them); walk legs are
  straight 2-point connectors (`:33`); legs with no shape fall back to a straight
  from→to connector (`:45`). One wrinkle: when both endpoints map to the **same** nearest shape
  point (`fromIndex == toIndex`), `trimToSpan` returns the **whole shape** (`:67`) — a two-stop
  ride can draw the entire route. Finding T3-m8.
- **MapLibre adapter does bulk GeoJSON source/layer updates — held, with a correction on
  "single".** `MapLibreMapRenderer.render` (`core/atlas-map-android/.../MapLibreMapRenderer.kt:211-220`)
  pushes four whole-FeatureCollection `setGeoJson` calls per frame (vehicles, clusters, stops,
  shapes) via `updateSource` (`:511-513`), plus `applyRoutes` (`:255-277`) for the planned
  journey; `attachLayers` (`:367`) creates **five** named `GeoJsonSource`s
  (`VEHICLES/CLUSTERS/STOPS/SHAPES/ROUTES_SOURCE`, `:666-...`) plus a separate user-location
  source, with a `SymbolLayer` only for the rotated vehicle glyphs (`:444-...`,
  `iconRotate` from the `bearing` property). The book's "single MapLibre GeoJsonSource +
  SymbolLayer" is not literally true — it is five sources — but the substance holds: bulk
  updates, zero Android View markers per vehicle (class doc, `:14-20`). No per-vehicle view
  anywhere. Verified.

---

## C7 — Fares / frequencies / a11y (verified, with one claim overturned)

### C7.1 No GTFS-Fares v2 at all — VERIFIED

- Zero hits repo-wide (`.kt`, `.kts`, `.md`) for `fare_products`, `fare_leg_rules`,
  `fare_transfer_rules`, `timeframes`, `fare_attributes`, `fare_rules`. No fare model, no fare
  parser, no fare computation, no integer-cent amount anywhere.
- The only fare surface is `Agency.fareUrl: String?` (`core/atlas-domain/.../Agency.kt:13`),
  parsed from `agency_fare_url` (`GtfsStaticParser.kt:276`) and round-tripped through the binary
  cache (`StaticFeedBinaryCache.kt:152,157`). **It is never read by the app**: zero `fareUrl`
  hits in `app/` outside the parser/cache. It is a stored URL nobody displays or links. The
  handbook-notes line "Agency.fareUrl is the only fare surface" is true but understates it —
  it is not even a surface; it is dead data.
- Docs agree fares are out of scope: master plan `:237` ("Build traffic, fares or
  accessibility-aware routing. Those are for DEC-009 or later work"), `PRODUCT_BRIEF.md:18`
  ("Fare payment or rider accounts" — out of scope), `VISUAL-02-rider-tasks.md:84`
  ("Fare comparison (Citymapper has it; we don't have fare data — omit)"). Pack 7's fares half
  is entirely new capability; D6 stands. No fare finding is filed as a bug — it is a
  documented deferral — but see T3-m6 for the false "fare-aware itineraries" doc claim on the
  OTP path.

### C7.2 Wheelchair / a11y — CLAIM OVERTURNED: parsed, stored, never used

- `wheelchairAccessible: Int?` exists on **`Trip`**, not on `Stop`
  (`core/atlas-domain/.../StaticTransit.kt:40`). It is parsed from `trips.txt`
  `wheelchair_accessible` (`GtfsStaticParser.kt:358`) and persisted in the binary cache
  (`StaticFeedBinaryCache.kt:187,193`).
- **It is never consumed.** Every `wheelchairAccessible` / `wheelchair` hit in production code
  is the parser or the cache; all other hits are tests constructing fixtures with
  `wheelchairAccessible = null`. Zero hits in `app/`, zero in the planner, zero in the board.
  The handbook-notes claim that it "is plumbed through the board" is **wrong**: nothing in
  `DepartureBoard.kt` or `IntelliTripViewModel.kt` reads it, displays it, or filters on it.
- **There is no stop-level `wheelchair_boarding` at all.** The `Stop` model
  (`StaticTransit.kt:20-31`) has no wheelchair field; zero `wheelchair_boarding` hits
  repo-wide; `parseStops` (`GtfsStaticParser.kt:316-...`) never reads the column. The GTFS
  value semantics (0 = unknown, 1 = yes, 2 = no) exist nowhere in code — no constant, no
  comment, no branch treats 0 as anything, because nothing treats the field as anything.
  A rider cannot filter to step-free trips, cannot see which trips are accessible, and cannot
  tell an unknown from a confirmed-inaccessible trip. Finding T3-M3.
- **No `pathways.txt` / `levels.txt` anywhere** — zero hits in `.kt`, `.kts`, and `.md`.
  No elevator/escalator/ramp model, no vertical transfer time, no step-free transfer routing.
  The planner's transfer walks (`earliestConnection`) have no step-free variant. Pack 7's
  pathways half is entirely absent. Also no cross-reference of GTFS-RT `Alert`
  `Effect.ACCESSIBILITY_ISSUE` (Pack 7 "live a11y") — zero `ACCESSIBILITY_ISSUE` hits.
  Finding T3-M3.
- Note the asymmetry the claim missed: the repo parses the *trip*-level a11y column and drops
  the *stop*-level one, which is backwards from rider need — a wheelchair rider's binding
  constraint is usually the station/stop (can I get onto the platform?), not the vehicle.

### C7.3 `frequencies.txt` parsed and used for headways — VERIFIED, with an `exact_times` correction

- **Parsed:** `parseFrequencies` (`GtfsStaticParser.kt:508-528`) — requires `trip_id`,
  `start_time`, `end_time`, `headway_secs` (missing `headway_secs` throws), optional
  `exact_times`; stored on `Frequency(tripKey, startTime, endTime, headwaySeconds, exactTimes?)`
  (`StaticTransit.kt:74-80`), cached in the binary format (`StaticFeedBinaryCache.kt:232,236`).
  Both `parseFromZip` (`:156`) and `parse` (`:219`) entry points consume it. Verified.
- **Used in the planner:** `expandedRuns` (`StaticNetworkPlanner.kt:676-724`) expands each
  frequency window into runs at `headwaySeconds` intervals (cap 300), and
  `earliestCatchableRun` (`:1009-1080`) computes the earliest catchable run in closed form.
  Tests exist by name (`StaticNetworkPlannerTest.frequencyTripRepeatsAtHeadway`, `:300`) —
  read, not run.
- **Used in the board:** `DepartureBoard.occurrences` (`DepartureBoard.kt:241-300`) expands
  frequency windows the same way (cap `MAX_FREQUENCY_RUNS = 300`, `:123`, `:280`), dedupes by
  `(tripId, serviceDate, departure)` (`:298-300`); `IntelliTripViewModel.nearbyDepartures`
  (`:877-997`) feeds it per-trip frequencies and first-departure anchors; headway is shown as
  `", every $it min"` (`DepartureBoard.kt:100`, `headwayMinutes` `:70-71,199`).
  **When frequencies exist, the template stop time is NOT listed** — `occurrences` returns only
  expanded runs (`:262-276` branch replaces, not augments, the non-frequency path at `:258-268`).
  Planner and board agree on this, so the two surfaces are consistent with each other.
- **Correction — `exact_times` is parsed and then ignored everywhere in production.**
  The only `exactTimes` reads are in tests. Neither `expandedRuns`, `earliestCatchableRun`,
  nor `occurrences` consults it. Per GTFS, `exact_times=1` means schedule-based: the
  `stop_times.txt` rows are the real departures and `frequencies.txt` merely declares the
  headway. This code treats every frequency row as frequency-based: it fabricates synthetic
  runs at headway intervals anchored at `startTime` and drops the template's literal scheduled
  times. If the live Metro Transit feed carries any `exact_times=1` row, the board and the
  planner show departures that do not exist and hide the real ones. **Exposure is untested**
  (no live feed was fetched on this VM; needs a one-line check against `gtfs.zip`). Finding T3-M2.
- **Minor:** the board's headway label uses only the **first** frequency row per trip
  (`IntelliTripViewModel.kt:990-991`: `v.firstOrNull()?.let { it.headwaySeconds / 60 }`), so a
  trip with peak/off-peak windows is labelled with the wrong headway for half the day.
  Finding T3-m5.

---

## Findings

### MAJOR

**T3-M1 — No boarding buffer on same-stop / same-station transfers: the planner can suggest a 0-second connection.**
*Evidence:* `StaticNetworkPlanner.kt:939` (same-stop buffer `0L`), `:949-957` (same-station
siblings: walk time only), `:962-963` (`transfers.txt` pairs: walk + `minTransferSeconds ?: 0`),
and no `180`-second default anywhere in routing (only `180`-minute window `:180` and ±180 s
delay thresholds `:1086-1087`). A departing trip leaving in the same second the rider alights
is "catchable"; a same-platform change across a station gets no alight/board time at all.
*Impact:* impossible transfer — a rider following the plan misses the connection; the
confidence scorer that could have caught it post-hoc never sees the transfer either (T3-m3).
*Severity:* MAJOR.

**T3-M2 — `exact_times` ignored: schedule-based frequency trips get phantom departures.**
*Evidence:* `exactTimes` parsed (`GtfsStaticParser.kt:523`, `StaticTransit.kt:78`) but never
read in production; `expandedRuns` (`StaticNetworkPlanner.kt:676-724`),
`earliestCatchableRun` (`:1009-1080`), and `DepartureBoard.occurrences`
(`DepartureBoard.kt:262-276`) expand every frequency row into synthetic headway runs and drop
the template's literal scheduled times. *Impact:* wrong departures on board and in plans if
the feed contains `exact_times=1` rows. *Exposure:* **untested** — needs a live-feed check
(see plan sketch). *Severity:* MAJOR (conditional on feed content; the code defect itself is
certain).

**T3-M3 — Wheelchair accessibility is dead data: parsed, stored, never shown, never filterable; stop-level `wheelchair_boarding` doesn't exist.**
*Evidence:* `Trip.wheelchairAccessible` (`StaticTransit.kt:40`, parsed `:358` in
`GtfsStaticParser.kt`) has zero consumers in `app/` or planner — all non-parser hits are tests
passing `null`. `Stop` (`StaticTransit.kt:20-31`) has no wheelchair field; zero
`wheelchair_boarding` / `pathways.txt` / `levels.txt` / `ACCESSIBILITY_ISSUE` hits repo-wide.
No step-free filter exists for riders. *Impact:* wrong/missing a11y info — a wheelchair rider
gets zero signal about which trips or stops are usable, while the data model carries the field
as if the capability existed. *Severity:* MAJOR.

**T3-M4 — No Pareto / dominance handling: results are earliest-arrival top 5 only.**
*Evidence:* `StaticNetworkPlanner.kt:258,271` (`sortedBy { it.arrival }`, `.take(maxJourneys)` with
`maxJourneys = 5`); `onwardJourney`/`doubleOnwardJourney` keep only the earliest onward
connection each. *Impact:* a slower 0-transfer direct bus is crowded out of the result set by
five faster 1-transfer journeys — the exact trade-off Pack 5's Pareto test
("assert RAPTOR returns both a faster 1-transfer route and a slightly slower 0-transfer direct
bus") is designed to protect. There is no dominance pruning in either direction: no
Pareto-optimal set is computed, and no dominated itinerary is pruned. *Severity:* MAJOR
(missing capability Pack 5 / MP-05 promise; user-visible choice loss).

**T3-M5 — All walks are crow-flies; no street graph, no barriers, no bikes.**
*Evidence:* haversine everywhere — `walkLeg` (`StaticNetworkPlanner.kt:1125`), `nearestStops`
(`:1152`), transfer walks (`:952`, `:962`); `GeoMath.distanceMeters` is great-circle
(`GeoMath.kt:34-43`), doc'd as "Straight-line walking time" (`:44-53`). Walk speed 1.35 m/s
(`GeoMath.kt:29`) compounds the optimism. Zero `bikes_allowed`/bike-speed surface; only hit is
the `Journey.kt:64` comment. *Impact:* wrong route — a stop 120 m away across a fenced
interstate/river/rail corridor is treated as a 2-minute walk (the book's 40–100% underestimate
applies in full); cyclists get walking legs and no bike-permission check. *Severity:* MAJOR
(architectural; MP-05 / Pack 6 scope — see plan sketch for the honest interim fix).

### MINOR

**T3-m1 — `maxTransfers >= 3` is silently capped at 2.**
`doubleOnwardJourney` is the deepest search, gated only on `>= 2`
(`StaticNetworkPlanner.kt:408`); a request for 3 transfers returns ≤ 2-transfer journeys with
no error, clamp, or notice. *Severity:* MINOR (the app only ever asks for 2).

**T3-m2 — `TransferType` collapses to a boolean; in-seat transfers unmodelled.**
Only `NO_TRANSFER` is tested (`StaticNetworkPlanner.kt:611,960`); `RECOMMENDED`/`TIMED`/
`TRANSFER` are indistinguishable in search. `transfer_type` 4/5 (in-seat) fold to
`RECOMMENDED`/`TIMED` (`GtfsStaticParser.kt:535-536`); unknown types default to `RECOMMENDED`
(`:545`), silently permissive. *Severity:* MINOR.

**T3-m3 — The scorer's `min_transfer_time` guard is dead in the engine path.**
`TransferConfidenceScorer.kt:63-72` checks `buffer < minTransfer`, but `AtlasEngine.planJourney`
passes `emptyList()` for transfers (`AtlasEngine.kt:106,112`) and `evaluateTransfers` defaults
to it (`:156`). The planner enforces `min_transfer_time` for `transfers.txt` pairs in search,
so rider impact is nil today — but the only post-hoc check of the rule can never fire.
*Severity:* MINOR.

**T3-m4 — Shape decimation is stacked, zoom-blind, and clips through-segments.**
Ingest downsample cap 1500 (`GtfsStaticParser.kt:492-505`) + render `simplify()` cap 2000
(`TransitRenderPipeline.kt:159-172`), both blind stride; `simplify()` takes no zoom though its
doc comment claims zoom-relative behaviour (`:155-158`); viewport clipping is by point
containment, so a segment crossing the viewport with both endpoints outside vanishes
(`:51`). Stride can chord-cut sharp turns on shapes over the cap. *Severity:* MINOR (visual
fidelity; 1500 points/shape is generous for this feed).

**T3-m5 — Headway label uses the first frequency row only.**
`IntelliTripViewModel.kt:990-991` (`v.firstOrNull()?.let { it.headwaySeconds / 60 }`) — a trip
with peak/off-peak windows shows one headway all day. *Severity:* MINOR.

**T3-m6 — Doc drift: "fare-aware itineraries" is false, and the MP-05 blueprint does not exist.**
ADR-007:18, `HybridRoutingProvider.kt:20`, `docs/OTP_DEPLOYMENT.md:5` promise fare-aware OTP
itineraries; the adapter reads no fare field (full read of
`OpenTripPlannerRoutingProvider.kt`). Master plan `:107` links `docs/blueprints/MP-05-planner.md`,
which does not exist — nor does any `MP-00`…`MP-16` blueprint; all 17 MP links are dead.
*Severity:* MINOR (no user impact while OTP is unset; blueprint gap blocks MP-05 start).

**T3-m7 — OTP path ignores `maxTransfers` and walk parameters and drops leg geometry (latent).**
`planUrl` (`OpenTripPlannerRoutingProvider.kt:69-113`) sends no `maxTransfers`, walk speed, or
max-walk; `HybridRoutingProvider` returns remote journeys unfiltered; `mapLeg` reads no
`legGeometry`, so unresolved OTP trips fall back to straight connectors in `RouteGeometry`.
Latent while `OTP_ENDPOINT` is blank (the default); becomes live the moment an endpoint is
configured. *Severity:* MINOR (escalates to MAJOR on first OTP configuration — gate the
endpoint on this fix).

**T3-m8 — `trimToSpan` falls back to the whole shape for short rides.**
`RouteGeometry.kt:67`: when both endpoints map to the same nearest shape point
(`fromIndex == toIndex`), the full shape is returned — a two-stop ride can draw the entire
route line. *Severity:* MINOR (visual).

---

## Draft-plan sketches (one per MAJOR fix)

### P-T3-M1 — Real transfer buffers (scope: planner + tests; JVM-testable)

- **Scope:** introduce a minimum boarding buffer applied to *every* transfer kind: same-stop,
  same-station, and `transfers.txt` pairs. Concretely: `earliestConnection`
  (`StaticNetworkPlanner.kt:925-1007`) — replace the `0L` same-stop buffer (`:939`) with
  `max(walk, DEFAULT_MIN_TRANSFER_SECONDS)`; add the feed `min_transfer_time` (where a
  `transfers.txt` row exists for that pair) to the sibling-station branch (`:949-957`); keep
  `:962-963` but change `?: 0` to `?: DEFAULT_MIN_TRANSFER_SECONDS`. Pick the default from the
  book (180 s) or a smaller same-platform value, and record the choice in a named constant with
  a comment — do not leave a bare literal. Decide whether realtime predicted buffers
  (`TransferConnection.predictedBuffer`) may shrink the buffer; default no.
- **Files:** `core/atlas-routing/.../StaticNetworkPlanner.kt`,
  `core/atlas-routing/src/commonTest/.../StaticNetworkPlannerTest.kt` (extend
  `walkingTransferIsCatchableOnlyWithEnoughBuffer`, `:183`, with same-stop and sibling cases),
  `core/atlas-routing/src/commonTest/.../RoutingCorrectnessTest.kt`.
- **Acceptance:** a departure at arrival + 0 s same-stop is never offered; a departure at
  arrival + default buffer is; a `transfers.txt` `min_transfer_time` larger than the default
  wins; existing tests pass. **JVM/host-testable end to end** (planner is pure Kotlin, fixtures
  exist); device-only check is the rider-visible buffer on a real transfer.

### P-T3-M2 — Honour `exact_times` (scope: parser consumers + board; JVM-testable + one live-feed check)

- **Scope:** (1) one-line live-feed check first: download `gtfs.zip` and grep `frequencies.txt`
  for `exact_times=1` — if absent, this fix is dormant-proofing, say so in the PR. (2) In
  `expandedRuns` (`StaticNetworkPlanner.kt:676-724`), `earliestCatchableRun` (`:1009-1080`),
  and `DepartureBoard.occurrences` (`DepartureBoard.kt:241-300`): when the frequency row has
  `exactTimes == 1`, do **not** expand — use the template `stop_times.txt` rows as scheduled
  departures (the non-frequency path). `exact_times=0`/absent keeps current expansion.
  Consider a shared `Frequency.isScheduleBased` helper so planner and board cannot drift apart
  a second time.
- **Files:** `StaticNetworkPlanner.kt`, `DepartureBoard.kt`,
  `StaticNetworkPlannerTest.kt` (`frequencyTripRepeatsAtHeadway`, `:300`, plus an
  `exact_times=1` case), `DepartureBoardTest.kt`, `RoutingCorrectnessTest.kt`.
- **Acceptance:** an `exact_times=1` trip appears on the board and in plans exactly at its
  `stop_times.txt` times, never at synthetic headway times; `exact_times=0` behaviour unchanged.
  **JVM-testable**; the feed check is a manual/CI step, not device work.

### P-T3-M3 — Make wheelchair data real or stop carrying it (scope: parser + domain + UI; needs Glenn's D6-adjacent call)

- **Scope:** (1) Parse `wheelchair_boarding` into `Stop` (`GtfsStaticParser.parseStops`,
  `StaticTransit.kt:20-31`, binary cache) — the field the rider actually needs. (2) Decide,
  Glenn's call: **either** build the step-free path (planner filter: exclude trips with
  `wheelchairAccessible == 2` and stops with `wheelchair_boarding == 2` when step-free mode is
  on; board badge for `== 1`; never treat `0`/unknown as accessible) **or** delete the dead
  `Trip.wheelchairAccessible` field so the codebase stops implying a capability it lacks.
  (3) If the step-free path is built, add `pathways.txt`/`levels.txt` parsing in a follow-up —
  do not promise station-internal step-free routing from stop flags alone. No
  `ACCESSIBILITY_ISSUE` alert cross-reference in this fix; note it as follow-up.
- **Files:** `StaticTransit.kt`, `GtfsStaticParser.kt`, `StaticFeedBinaryCache.kt`,
  `StaticNetworkPlanner.kt` (+ `TripPlanRequest` step-free flag), `DepartureBoard.kt`,
  `IntelliTripViewModel.kt`, app UI for the filter toggle.
- **Acceptance:** with step-free on, a plan never boards a `wheelchairAccessible == 2` trip or
  a `wheelchair_boarding == 2` stop; with it off, behaviour is unchanged; `0` is never shown as
  accessible. Planner half is **JVM-testable**; the toggle, badge, and TalkBack behaviour are
  **device-only**.

### P-T3-M4 — Pareto-optimal result set (scope: planner; JVM-testable — this is MP-05's core, Phase 1 of it)

- **Scope:** replace earliest-arrival-only ranking (`StaticNetworkPlanner.kt:258,271`) with a
  dominance pass: keep a journey only if no other journey is both earlier-or-equal arriving
  **and** fewer-or-equal transfers (strict on at least one axis); then return up to
  `maxJourneys` with at least one representative per transfer count present (so a slower
  0-transfer direct always survives if one exists). Keep the existing top-N arrival cutoff
  (`journeyCutoff`) for search cost, but apply dominance at selection time, not search time.
  Add the book's Pack 9 Pareto CI test (faster 1-transfer + slower 0-transfer both returned;
  strictly dominated itinerary pruned). This is the smallest MP-05 slice that fixes the
  user-visible loss without building full RAPTOR.
- **Files:** `StaticNetworkPlanner.kt`, `StaticNetworkPlannerTest.kt`,
  `RoutingCorrectnessTest.kt`, optionally `RoutingFixtures.kt`.
- **Acceptance:** fixture with a 25-min direct bus and a 21-min 1-transfer journey returns
  both; a journey strictly worse on both axes is absent; top-5 cap still respected.
  **JVM-testable end to end.**

### P-T3-M5 — Honest walks without a street graph (scope: planner + UX copy; JVM-testable, device-verified)

- **Scope (interim, no new engine):** (1) stop presenting crow-flies walks as walkable facts:
  label walk legs with the straight-line basis and, where the walk crosses a known barrier
  class, surface uncertainty — at minimum, never offer an access/egress/transfer walk whose
  crow-flies distance is the *only* evidence across a water/rail/highway corridor. A cheap
  honest version: cap the *effective* walk used for transfer feasibility below the display
  walk (e.g. apply the book's 40–100% underestimate as a safety factor on transfer walks only,
  so a "2-minute" crow-flies transfer is not treated as catchable when the real walk is 4).
  (2) Bike: add `bikes_allowed` to `Trip` and refuse bike-mode routing onto banning trips —
  but only if a bike mode is actually offered; otherwise record explicitly that cycling is
  unsupported rather than silently giving walk legs. (3) Full fix is MP-05 + Pack 6: an
  on-device pedestrian graph (Atlas's SQLite road graph is the in-house reference) or an OTP
  street-leg delegation — a Glenn decision (D5), not this fix.
- **Files:** `StaticNetworkPlanner.kt` (transfer-walk safety factor), `GeoMath.kt` (document the
  crow-flies limitation where the number is produced), `GtfsStaticParser.kt` + `Trip` (only if
  bike mode is built), UI copy where walk times are shown.
- **Acceptance:** a transfer whose crow-flies walk is X is only offered when the connection
  survives the safety factor; walk legs are labelled as straight-line estimates in UI copy.
  Planner half **JVM-testable**; barrier behaviour on real streets is **device-only**
  (walk the route).

---

## Method, labels, and open questions

- **Labels used:** every claim above is tagged in-line as VERIFIED (read in code, file:line
  cited), ASSUMED (nowhere — no claim in this file rests on assumption), or UNTESTED (exactly
  two: whether the live Metro Transit feed contains `exact_times=1` rows, and any live-OTP
  behaviour — both need a feed fetch / a configured endpoint, neither available on this VM).
  Test-existence statements are reads of test source, **not** executions — no Gradle run was
  performed and none is claimed.
- **Out of scope for this track, noticed in passing:** C1/C2/C4 (RT `stop_sequence`, delay
  propagation, STIDX) belong to other tracks; the `ViewModel` dead import of
  `TransferIntelligenceService` (`IntelliTripViewModel.kt:28`) is a one-line cleanup, not a
  finding.
- **Sharpest finding:** **T3-M1** — the planner suggests 0-second connections. It is the only
  finding where the code does the opposite of what the handbook (and any rider) would assume,
  on the most-travelled path in the app, with no compensating check anywhere downstream.
- **For Glenn (decisions):** D5 (RAPTOR-lite vs. hybrid — this track's evidence says the hybrid
  is correct but thin: no buffers, no Pareto, crow-flies walks; MP-05 needs its blueprint
  written before it can be estimated); D6 (fares/a11y — fares are a documented deferral, a11y
  needs the build-or-delete call in P-T3-M3). No merge, no PR, no code changed by this audit.
