# REA Pass — OpenTripPlanner (opentripplanner/OpenTripPlanner)

Research only. No code copied into any repo, no PR opened, nothing built.
All OTP source read live via the GitHub contents API (`gh api .../contents/...`,
base64-decoded) on 2026-12-07; Metro files read the same way at master `9685075`
(head commit: "docs+contract: ADR-008 STIDX v5 CSR + RAPTOR scope, live-feed
baseline, pattern contract (D1/D5 Phase A) (#67)").

- **OTP revision read:** `dev-2.x` (default branch) at `7dbb775`, 2026-12-07 12:35 UTC.
  `pom.xml` declares version `2.11.0-SNAPSHOT`.
- **Metro context read first:** `docs/decisions/ADR-008-raptor-stidx-v5.md` (D1 STIDX v5
  flat-binary CSR + D5 round-based RAPTOR scope, Phase A complete, Phases B–C follow);
  file tree `~/workspace/metro-intellitrip-docs/rea-tree-master.txt`; context
  `~/workspace/metro-intellitrip-docs/reconciliation-2026-12-06/RECONCILIATION.md`.
  Every Metro path named below was verified present in that tree file.

## 1. License verdict — READ THE FILE, NOT THE API FIELD

- GitHub API `license` field for OTP returns `spdx_id: "NOASSERTION"`, `key: "other"`.
  That field is **wrong/incomplete**; the file text governs.
- `LICENSE` (2,195 bytes, read in full): **GNU Lesser General Public License v3,
  "either version 3 of the License, or (at your option) any later version"**
  (LGPL-3.0-or-later). Root also ships `lgpl-3.0.txt`. The file additionally carries
  incorporated-work notices: part of the codebase is under **Apache License 2.0**
  (Brian Ferris / Google / Codemass / Laurent Gregoire / JH Labs) and part under
  **LGPL-2.1-or-later** (Eric Grosso). So: the work as a whole is LGPL-3.0-or-later
  with Apache-2.0 and LGPL-2.1 components inside it.
- **Metro's license:** Apache License 2.0 (`LICENSE` in GhostMan612/Metro-IntelliTrip,
  verified live).

### What LGPL-3.0-or-later means for a public Kotlin repo — precisely

- **Linking (dynamic, unmodified library):** LGPL permits an Apache-2.0 (or proprietary)
  program to link an *unmodified* LGPL library without the whole program becoming
  LGPL, provided the LGPL parts stay LGPL, notices are kept, and users can replace /
  relink the library (LGPLv3 §§4–6: provide the library's source, allow reverse
  engineering for debugging modifications, use a shared-library mechanism or supply
  relinkable object files). Metro already does the clean version of this: it talks
  to OTP as a **remote service** over HTTP
  (`core/atlas-routing/.../routing/OpenTripPlannerRoutingProvider.kt`) — no OTP code
  is in the repo, so no copyleft obligation touches Metro code at all.
- **Copying source into Metro: NOT license-compatible as Apache-2.0.** Copying an
  OTP `.java` file (or a translation/port of it) into Metro creates a derivative
  work of LGPL code. The copied code must remain LGPL-licensed, keep its copyright
  notices, and be distributed under LGPL terms; it cannot be re-licensed Apache-2.0.
  Metro would also owe LGPL §6 relinking/debugging rights for the modified library.
  In practice this means: **no OTP file, class, or close translation may be pasted
  into Metro and called Apache-2.0.** A separately-licensed `LGPL-3.0` file living
  inside the repo would be legally possible but is a packaging/attribution burden
  Glenn has not approved — and it is technically pointless here (next bullet).
- **Portability kills even library reuse.** OTP is a Java server; Metro's planner is
  Kotlin Multiplatform `commonMain` (JVM + Android + WasmJs). There is no linking
  boundary in `commonMain` — a JVM `.jar` dependency cannot run on WasmJs. So even
  the LGPL-permitted "link the library" route is unavailable for the planner core;
  only the remote-service route (already built) works.
- **Ideas/algorithms are not copyrightable as code.** Re-implementing a pattern
  described below in Metro's own Kotlin, from the algorithm description (e.g. the
  published RAPTOR paper OTP cites), is **IDEAS-ONLY and license-clean**. Do not
  copy OTP's code structure line-for-line, variable names, or comments; write the
  Metro implementation from the pattern description and Metro's own tests.

**Blanket verdict for every pattern in §2–§7: IDEAS-ONLY. No pattern below is
REUSABLE CODE.** The rest of this document says, per pattern, *what* to re-implement
and *where* in Metro — never *paste this file*.

---

## 2. Pattern 1 — RAPTOR implementation structure

### What OTP does (verified in source)

- **Module split.** RAPTOR is a standalone library module `raptor/` (submodules
  `raptor/router`, `raptor/data`), decoupled from the transit model by SPI
  interfaces in `org.opentripplanner.raptor.spi`. The search never touches GTFS
  objects; it sees only `RaptorRoute`, `RaptorTripPattern`, `RaptorTripSchedule`,
  `RaptorTimeTable`, `RaptorTransfer`.
- **Worker loop.** `org.opentripplanner.raptor.rangeraptor.DefaultRangeRaptorWorker`
  (class javadoc cites Delling/Pajor/Werneck, "Round-Based Public Transit Routing",
  and Conway et al. 2017; notes it originated as a rewrite of Conveyal R5's RAPTOR):
  per round — `routeTransit()` (scan only routes serving stops touched in the
  previous round: `state.stopsTouchedPreviousRound()` → `transitData.routeIndexIterator(stops)`,
  then `boardAndAlightRoute` walks the pattern's stop positions in order, boarding
  when the stop was reached last round, alighting otherwise), then `applyTransfers()`
  (relax footpaths from every stop touched by transit this round), then
  `state.transitsForRoundComplete()`. `hasMoreRounds()` delegates to
  `state.isNewRoundAvailable()`. Rounds = number of transfers; state keeps best
  arrival per stop per round.
- **Strategies are pluggable.** `RangeRaptorWorker` + `RoutingStrategy`:
  `rangeraptor/standard/ArrivalTimeRoutingStrategy` (single-criterion earliest
  arrival; RAPTOR itself supplies transfers as the second Pareto criterion) and
  `rangeraptor/multicriteria/MultiCriteriaRoutingStrategy` (Pareto-optimal
  McRR). `StdWorkerState` vs `McRangeRaptorWorkerState`. Cost handling is a
  separate `RaptorCostCalculator` SPI.
- **Range RAPTOR.** `RangeRaptor` + `rangeraptor/transit/RaptorSearchWindowCalculator`
  (listed, not read in full): the same worker is re-run over a departure-time
  window to yield Pareto-optimal solutions over departure time, not just one
  departure instant. Reverse search supported (`ReverseRaptorTransitCalculator`).
- **Boarding search — binary search with a threshold.** `RaptorTimeTable`
  (interface javadoc, read in full): "Raptor uses a binary search to find the
  right trip-schedule, so even for long time-tables the Raptor search perform
  quite well"; timetables must be sorted by first-stop departure; `getTripSchedule`
  "needs to be FAST - it is in the most critical line of execution in Raptor".
  `raptoradapter/transit/request/TripScheduleBoardSearch`: "The search uses a
  binary search if the number of trip schedules is above a given threshold"
  (linear scan below it — "slow when the number of schedules is very large, let
  say more than 300"); `TripScheduleSearchFactory.BINARY_SEARCH_THRESHOLD = 50`
  ("optimal value was about 50" on Entur/Norway data). Forward = board search,
  reverse = alight search. Boarding is shared logic in
  `rangeraptor/support/TimeBasedBoardingSupport` (earliest-board-time =
  prev-arrival + board slack, then `tripSearch.search(...)`).
- **Board/alight times are NOT stored in search state.** `rangeraptor/transit/TripTimesSearch`:
  "The board and alight times are not stored in the stop-arrival state to save
  memory and to speed up the search. Searching for this after the search is done
  to create paths is ok, since the number of paths is a very small number compared
  to stop-arrivals during the search." Path reconstruction re-derives times from
  the trip + board/alight stop positions (`findAlightStopPositionAfter` /
  `findBoardStopPositionBefore` on `RaptorTripPattern`, which handle loop patterns
  visiting the same stop twice).
- **`RaptorTripSchedule` contract** (read in full): `tripSortIndex()` (must increase
  with departure time), `arrival(stopPos)` / `departure(stopPos)` in seconds,
  and `relativeTravelDuration(boardTime)` — a proxy for on-board duration with two
  stated invariants (differences between boardings on one trip must equal real
  segment durations; all trips in a pattern must agree at one anchor stop). This
  is how the multi-criteria search compares boardings without knowing the alight stop.
- **Frequency handling — the important correction.** The `DefaultRangeRaptorWorker`
  class javadoc says "This version does NOT support … Frequency routes, supported
  by the original code using Monte Carlo methods". That javadoc is **stale**:
  the adapter layer *does* support frequencies, as a separate search plugged in
  behind the same `RaptorTripScheduleSearch` interface:
  `raptoradapter/transit/frequency/TripFrequencyBoardSearch` — "Searches for a
  concrete trip time for a frequency based pattern", scanning `FrequencyEntry`s
  for `nextDepartureTime(stopPosition, earliestBoardTime)`, then
  `frequency.materialize(...)` to synthesize concrete `TripTimes` for that
  departure (with `headway` / `routingSlack`). `FrequencyBoardOrAlightEvent` /
  `FrequencyBoardingEvent` carry the materialized trip. So OTP's frequency
  pattern is: **keep the schedule virtual (start/end/headway), materialize one
  concrete trip at search time per boarding candidate, never expand the whole
  frequency into trips.** Note the asymmetry with ADR-008: OTP materializes
  *one* trip per boarding decision; ADR-008 wants *closed-form headway arithmetic
  in every round, no run materialization anywhere* — a stricter design than OTP's.
  OTP also keeps frequencies separate from scheduled trips per pattern:
  `TripPatternForDate` holds `tripTimes[]` *and* `frequencies[]` filtered to the
  service date, with a TODO noting "We expect a pattern only containing trips or
  frequencies" (mixed patterns are not cleanly merged).
- **Date filtering happens before the search, not in it.**
  `TripPatternForDate` javadoc: "A TripPattern with its TripSchedules filtered by
  validity on a particular date. This is to avoid having to do any filtering by
  date during the search itself." Metro's ADR-008 cross-date handling (#61) is the
  same idea in different clothes (see mapping).

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `DefaultRangeRaptorWorker` round loop | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` | IDEAS-ONLY. ADR-008 Phase B is exactly this: replace candidate enumeration (≤400 / ≤120 caps, premature `journeyCutoff`) with rounds over marked patterns. OTP confirms the shape: only routes serving previously-touched stops are scanned per round; transfers relaxed between rounds. |
| `RaptorTimeTable` + `TripScheduleBoardSearch` (binary search, threshold 50) | `StaticNetworkPlanner.kt` (boarding lookups) + `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StopTimeIndex.kt` (STIDX v4; v5 per ADR-008) | IDEAS-ONLY. ADR-008 already specifies "boarding by binary search / headway arithmetic". OTP adds a concrete tuning datum: binary search only pays above ~50 trips/pattern; below that, linear scan. Metro's measured feed has median 11 trips/pattern, p95 213, max 389 (ADR-008) — so a thresholded search (linear for small patterns, binary for large) is directly applicable to STIDX v5's per-pattern sorted trip columns. Do not copy the threshold blindly; Metro's 467-pattern feed is far smaller than Entur/Norway, so re-measure. |
| `TripFrequencyBoardSearch` / `FrequencyEntry.materialize` | `StaticNetworkPlanner.kt` (today materializes frequency runs on the first leg only — ADR-008) + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/GtfsServiceTime.kt` | IDEAS-ONLY, and **OTP does not provide the pattern ADR-008 wants**. OTP materializes one concrete trip per boarding; ADR-008 demands closed-form headway arithmetic in *every* round with no materialization anywhere. OTP is evidence the problem is real (its own worker javadoc once declared frequencies unsupported; the adapter bolted them on as a separate search), not a template. Metro must design its own closed-form boarding — this is a D5 Phase B design item, not a reuse. |
| `TripTimesSearch` (defer board/alight times to path reconstruction) | `StaticNetworkPlanner.kt` | IDEAS-ONLY. Metro currently materializes legs during search; OTP's "store only stop-arrival + trip, re-derive times for the few surviving paths" is a memory/latency win worth adopting in Phase B, and it is what makes Metro's label-bounded state (stops × rounds) cheap. |
| `RaptorTripSchedule.relativeTravelDuration` invariants | `StaticNetworkPlanner.kt` (Pareto selection) | IDEAS-ONLY. If Phase B adds a multi-criteria (cost) variant, the two invariants are the exact contract the trip-time columns must satisfy; worth lifting as a *spec sentence* (not code) into the Phase B design. |
| Range RAPTOR over a departure window | `StaticNetworkPlanner.kt` + `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/PatternTable.kt` (Phase A additive contract) | IDEAS-ONLY. Metro plans a single departure time; OTP's window iteration is the established way to offer "later departure, earlier arrival" alternatives. No Metro gap is claimed here — it is a future option, not Phase B scope. |

**Gap OTP has that Metro lacks:** none in RAPTOR structure beyond what ADR-008
already scopes (Phase B). The one *divergence* is frequency handling (above):
OTP's materialize-one-trip approach is weaker than ADR-008's closed-form goal.

## 3. Pattern 2 — Transfer modeling

### What OTP does (verified in source)

- **Two transfer kinds, kept separate.** (a) *Regular transfers*: precomputed
  stop→stop walk paths with duration + generalized cost.
  `org.opentripplanner.raptor.spi.RaptorTransfer`: `stop()`, `durationInSeconds()`,
  `c1()` (generalized cost in centi-seconds, "stored, not calculated for each
  invocation"), `materialize()` (transfers may be flyweights valid only until the
  iterator advances). `RaptorTransferDataProvider.getTransfersFromStop(int)`.
  (b) *Constrained transfers*: trip/route-specific rules from GTFS `transfers.txt`
  (`transfer_type` 0–5: stay-seated/interlining, guaranteed, not-allowed, etc.).
  `RaptorTransferConstraint` (read in full): `isNotAllowed()`, `isRegularTransfer()`,
  `isStaySeated()` ("Also known as interlining of GTFS trips with the same block
  id"). `RaptorConstrainedBoardingSearch` finds the next *allowed* trip when a
  constraint applies to specific trips.
- **Board/alight slack is per-mode, array-indexed for speed.**
  `raptoradapter/transit/DefaultSlackProvider` implements `RaptorSlackProvider`:
  `transferSlack()` (one constant), `boardSlack(slackIndex)` / `alightSlack(slackIndex)`
  backed by `int[]` indexed by transit-mode ordinal — "kept in an array, indexed
  by the mode ordinal, and not in a Map, because it is faster. The board-slack
  and alight-slack lookup is done for every stop-arrival computation". The pattern
  carries a `slackIndex()` (`RaptorTripPattern.slackIndex()`: "Alight and board
  slack is added by raptor based on this index… different board and alight slacks
  for each 'type' of RaptorTripPattern"). In the worker, alight slack is applied
  at alighting and *removed at the next boarding if a constrained transfer applies*
  (`ArrivalTimeRoutingStrategy.alightConstrainedTransferExist` comment).
- **Constrained boarding falls back to regular.** `ArrivalTimeRoutingStrategy.boardWithConstrainedTransfer`:
  if the constrained search finds nothing, it retries `boardWithRegularTransfer`;
  if it finds a NOT-ALLOWED constraint, it does not board. Guaranteed transfers
  can *override* board slack (see `TimeBasedBoardingSupport.searchForConstrainedBoarding`).
- **Regular transfers are built from the street network, not from GTFS.**
  `transfer/dataimport/RegularTransitTransferGenerator` (GraphBuilderModule):
  "generates regular (non-constrained) transfers through the regular-transfer
  module — the primary source of regular transfers for Raptor routing whenever a
  [street] Graph is available (production graph builds always have one, even
  without OSM data — see `StreetTransferPathProvider`'s straight-line fallback)".
  `transit/transfer/.../regular/RegularTransferGenerator` (interface): "Generates
  a profile's regular transfer path templates for all stops. Typically done at
  graph build time and serialized to reduce startup time", with a realtime
  incremental counterpart (`RegularTransferRealtimeUpdater`). `transfers.txt`
  supplies only the *constrained* overlay; the walk mesh comes from the street graph.
- **Minimum transfer times** in OTP are therefore two-layered: (1) the walk
  duration of the precomputed transfer path itself (which *is* the minimum —
  you cannot transfer faster than the walk), plus (2) `transfers.txt`
  `min_transfer_time` as a constrained-transfer rule where present, plus (3) the
  mode-based board/alight slack. There is no single "min transfer time" field
  consulted at search time; the walk duration + slack *is* the enforcement.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `RaptorTransfer` (precomputed stop→stop, duration + stored cost, flyweight + `materialize()`) | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` (`transfersByFromStop`, footpath CSR in ADR-008) + `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/TransferConfidenceScorer.kt` | IDEAS-ONLY. ADR-008's footpath CSR (stop → target, walk seconds, source flags) is the same shape as OTP's transfer table. Two portable ideas: (1) precompute + store the cost with the transfer rather than recomputing per use (OTP's `c1()` warning); (2) the flyweight/materialize distinction matters for STIDX v5's flat arrays — a footpath entry read from a `ByteArray` is only valid until the next read, so any footpath retained into a `JourneyOption` must be copied out. Metro currently builds walking legs on the fly from `nearestStops` + `transfers.txt`; the CSR table is the Phase B/C change. |
| `RaptorTransferConstraint` (stay-seated / guaranteed / not-allowed) + constrained-boarding fallback | `StaticNetworkPlanner.kt` (`Transfer` from `transfers.txt` incl. `TransferType`) + `TransferConfidenceScorer.kt` | IDEAS-ONLY. **Gap (verified): Metro has no stay-seated/interlining or guaranteed-transfer semantics.** Metro parses `transfers.txt` into `Transfer` (incl. `minTransferSeconds`, used by the scorer) but the planner treats transfers as generic walks; OTP shows the correct layering: constrained search first, fall back to regular boarding, never board on NOT-ALLOWED. Metro Transit's feed does use block-id interlining in principle; whether any `transfer_type` 4/5 rows exist in the live feed was NOT checked — that is a feed-data question for Phase B, not assumed here. |
| `DefaultSlackProvider` (per-mode board/alight slack arrays; single transfer slack) | `StaticNetworkPlanner.kt` + `TransferConfidenceScorer.kt` (comfortable 5 min / tight 2 min buffers; `minTransferSeconds` check) | IDEAS-ONLY. Metro's scorer uses fixed 5/2-minute buffers and a GTFS `minTransferSeconds` floor *after* planning (scoring only). OTP applies slack *inside* the search (earliest board time = prev arrival + board slack) so infeasible boardings never happen. Portable idea for Phase B: move slack into the RAPTOR boarding step (per-mode, array-indexed — cheap in Kotlin as an `IntArray` by mode ordinal) and keep the scorer as the *explanation* layer, not the enforcement layer. Note the semantic difference: OTP slack is a search input; Metro's buffers are a post-hoc confidence label. Do not conflate them. |
| Street-graph-derived transfer mesh | `StaticNetworkPlanner.kt` (`nearestStops` walk-radius) | IDEAS-ONLY, and a **deliberate divergence, not a gap**: OTP builds its walk mesh from a street graph (OSM); Metro is offline-first with no street graph and uses walk-radius + `transfers.txt` + `parent_station` siblings (ADR-008 footpath table; bounded walk-radius footpaths are a Phase B measurement decision). OTP confirms the *table* shape, not the source. |

## 4. Pattern 3 — Wheelchair / accessibility routing

### What OTP does (verified in source)

OTP handles wheelchair accessibility in **two independent layers** — a hard filter
at data-provider time and a soft cost at search time. Both were read:

- **Hard filter (data provider).** `raptoradapter/transit/request/DefaultTransitDataProviderFilter`
  (read in full): built from the request (`requireWheelchairAccessibleTrips`,
  `requireWheelchairAccessibleStops`, plus bike/car, banned trips, cancellations).
  `tripTimesPredicate`: if `requireWheelchairAccessibleTrips`, a trip is excluded
  unless `tripTimes.getWheelchairAccessibility() == Accessibility.POSSIBLE`
  (note: `NO_INFORMATION` is *excluded* under the hard filter — unknown is not
  treated as accessible). `filterAvailableStops`: if
  `requireWheelchairAccessibleStops`, the board/alight `BitSet` is AND-ed with
  `tripPattern.getWheelchairAccessible()` — a per-stop bitset. The filter runs
  when `TripPatternForDate` is built, so the search itself never sees
  inaccessible trips/stops. The same filter also drops realtime-cancelled trips
  unless `includeRealtimeCancellations`, and planned (NeTEx) cancellations unless
  `includePlannedCancellations`.
- **Soft cost (search time).** `raptoradapter/transit/cost/WheelchairCostCalculator`
  (read in full): a `RaptorCostCalculator` decorator. On every boarding it adds
  `wheelchairBoardingCost[trip.wheelchairBoarding().ordinal()]` to the delegate's
  boarding cost, where the per-`Accessibility` cost is
  `POSSIBLE → ZERO_COST`, `NO_INFORMATION → requirements.unknownCost()`,
  `NOT_POSSIBLE → requirements.inaccessibleCost()` (configurable
  `AccessibilityPreferences`). So in multi-criteria search an inaccessible trip
  is *expensive*, not impossible; the hard filter is what makes it impossible.
  Wheelchair cost applies to *boarding only* (`boardingCost`); `transitCost`,
  `transitArrivalCost`, `waitCost` delegate unchanged.
- **Where the flags live.** `RaptorTripPattern.boardingPossibleAt / alightingPossibleAt`
  javadoc: "This should include checks like: Does the pattern allow boarding at
  the given stop? Is this accessible to wheelchairs (if requested)." I.e. the SPI
  *permits* pushing accessibility into board/alight possibility, but OTP's own
  adapter implements it via the provider filter + cost decorator instead — the
  pattern-level hook is the extension point, the filter is the implementation.
  Stop-level accessibility is a `BitSet` on the pattern; trip-level is an
  `Accessibility` enum on `TripTimes` (`getWheelchairAccessibility()`).
- **API surface.** Metro already uses this: `OpenTripPlannerRoutingProvider` sends
  `&wheelchair=true` only when `request.stepFree` (comment cites "OTP 2.x honours
  `wheelchair=true` on the plan endpoint").

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `DefaultTransitDataProviderFilter` hard filter (trip `Accessibility.POSSIBLE` only; stop `BitSet` AND) | `StaticNetworkPlanner.kt` (`stepFreeAllowsTrip`: `!request.stepFree \|\| trip.wheelchairAccessible != 2`; `stepFreeAllowsStop`: `!request.stepFree \|\| stop.wheelchairBoarding != 2`; `stepFreeAllowsPathwayMove` via `Pathway.isStepFree`) + `core/atlas-gtfs-static/.../GtfsStaticParser.kt` (parses `wheelchair_boarding`, `wheelchair_accessible`) | IDEAS-ONLY. **Metro already has the hard filter, and its semantics differ from OTP's in one deliberate way: Metro treats unknown as allowed** (`!= 2` passes 0 = unknown and 1 = accessible), while OTP's hard filter requires `POSSIBLE` and excludes unknown. This is a policy difference, not a bug — Metro's feed has sparse wheelchair data, so fail-open avoids empty results — but it should be a *documented* decision, because OTP's choice (fail-closed on unknown) is the conservative default. ADR-008 says "Wheelchair step-free masks per trip/stop (#45) and pathways data (#64) ride the pattern/trip flags" — that is exactly OTP's bitset-per-pattern shape. Portable idea: encode the per-stop wheelchair mask as a bitset in STIDX v5's pattern/trip flag columns (ADR-008 already plans bit-packed flags), so the Phase B search can AND a mask instead of per-stop lookups. |
| `WheelchairCostCalculator` (soft cost: unknown/inaccessible boarding penalties) | `StaticNetworkPlanner.kt` (Pareto selection: arrival + transfers + walking) + `TransferConfidenceScorer.kt` | IDEAS-ONLY. **Gap (verified): Metro has no accessibility *cost* — only a hard allow/deny.** In Metro, a step-free request either admits a trip or not; there is no preference gradient (accessible > unknown > inaccessible) among admitted options, and no way to express "prefer accessible, accept unknown if much faster". OTP's decorator is the pattern: a per-boarding additive cost keyed by an accessibility enum, applied only in the (multi-criteria) cost path, leaving the hard filter as the guarantee. For Phase B this is a small, separable addition to the Pareto/cost layer — but it needs a D-decision on the unknown-cost value (Metro's fail-open policy suggests unknown cost ≈ 0, which would make the decorator a no-op for unknown; flag for Glenn, do not decide). |
| Stop `BitSet` + trip enum, filtered at pattern-build time | `core/atlas-gtfs-static/.../StopTimeIndex.kt` + ADR-008 STIDX v5 flag columns | IDEAS-ONLY. OTP's "filter at data-provider build, never in the search loop" is the performance lesson: Metro's current per-leg `stepFreeAllowsStop/Trip` checks inside enumeration become, in RAPTOR, a precomputed per-pattern mask. ADR-008 already designs this; OTP confirms it. |

## 5. Pattern 4 — Fare modeling (D6)

### What OTP does (verified in source)

- **Fares are post-search, per-leg products — never a search criterion.**
  `org.opentripplanner.routing.fares.FareService` (interface, read in full):
  "Computes a fare for a given sequence of legs" — `ItineraryFare calculateFares(Itinerary itinerary)`,
  "serialized as part of the Graph". The RAPTOR search knows nothing about fares.
- **`FareProduct`** (`model/fare/FareProduct.java`, read in full): "A ticket that a
  user can purchase to travel. It may be valid for the entirety of an itinerary or
  just for some of its legs." Fields: `FeedScopedId id`, `name`, `Money price`,
  nullable `RiderCategory category`, nullable `FareMedium medium`. Key method
  `uniqueInstanceId(ZonedDateTime startTime)`: a dedup id built from start time +
  product id + currency + amount + medium + category, UUID-hashed — "there can be
  two legs which have the fare products day pass and single ticket each. However,
  the day passes have the same instance id meaning it's a single fare product for
  both legs. The two single tickets have different instance ids" (i.e. two singles
  must be bought, one day pass covers both). This is the transfer-rule mechanism:
  identity, not arithmetic.
- **`ItineraryFare`** (read in full): two collections — `itineraryProducts`
  (covers the entire itinerary, e.g. day pass; field is `@Deprecated`) and
  `legProducts` (`Multimap<Leg, FareOffer>`, insertion-ordered, "valid for a subset
  of legs but not the entire itinerary"). `addFareProduct(Leg, FareOffer)`,
  `isEmpty()`. `FareOffer` pairs a product with its uses.
- **GTFS-Fares v2 ingestion.** Mappers (listed via code-search results before the
  rate limit; file existence verified by listing where possible):
  `gtfs/mapping/FareProductMapper` (fare_products.txt),
  `FareLegRuleMapper` (fare_leg_rules.txt), `FareTransferRuleMapper`
  (fare_transfer_rules.txt). The fare *rules* (leg groups, transfer windows,
  product selection) are data, evaluated when `calculateFares` runs — not
  compiled into the search.
- **Status flag:** the whole `model/fare` package is annotated `@Sandbox` — OTP's
  own marker for "not yet stable API". Fare code is young and churning relative
  to the RAPTOR core.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `FareService.calculateFares(Itinerary)` (post-search) | **No Metro file — gap verified.** Tree grep for `fare`/`Fare` across `rea-tree-master.txt` returns nothing; no fare model, parser, or UI exists in the repo. | IDEAS-ONLY. This bears on **D6 (fares, open)** without deciding it: OTP's architecture *decides the layering question* — fares attach to a finished itinerary, never to the search — and Metro should adopt that layering when D6 is decided, because it keeps RAPTOR (D5) fare-free and lets fares land later without a planner rewrite. The concrete portable ideas: (1) a `FareProduct` value type (id + name + money + optional rider category + optional medium); (2) `uniqueInstanceId`-style dedup so a pass covering two legs is charged once (this is the whole transfer-rule problem in miniature); (3) leg-keyed `Multimap<Leg, FareOffer>` attachment rather than a single itinerary total. What OTP does *not* answer (and D6 must): Metro Transit's actual fare structure is zone/transfer-based with Go-To cards, not GTFS-Fares v2 products — whether the feed even ships `fare_products.txt` / `fare_leg_rules.txt` was NOT checked, and OTP's GTFS-Fares v2 mappers may have nothing to map. Do not assume the feed has fare files. |
| `FareProductMapper` / `FareLegRuleMapper` / `FareTransferRuleMapper` | `core/atlas-gtfs-static/.../GtfsStaticParser.kt` (would gain fare files) + `core/atlas-gtfs-static/.../StaticFeedBinaryCache.kt` | IDEAS-ONLY. If D6 chooses GTFS-Fares v2, the parser gains three small tables alongside `frequencies.txt`/`transfers.txt`/`pathways.txt`; fares do not belong in STIDX (they are not timetable data). If D6 chooses a Metro-Transit-specific fare table, OTP's mappers are irrelevant. Either way, no code is reusable — only the "fares are data + a post-search evaluator" shape. |

## 6. Pattern 5 — GTFS static ingestion

### What OTP does (verified in source)

- **Patterns are keyed by stop sequence (plus pickup/drop-off), grouped at import.**
  `gtfs/GenerateTripPatternsOperation` (read, 224 lines): collects all `Trip`s,
  groups them by `StopPattern` (constructed from the trip's `StopTime`s) via a
  `Multimap<StopPattern, TripPatternBuilder>` ("linked hashset configuration
  ensures that TripPatterns are created in the same order as Trips are imported,
  as a workaround for issue #6067"), `findOrCreateTripPattern` per trip, and
  stores `tripPattern.getStopPattern() → tripPattern`. Pattern ids are
  `routeId + ":" + direction` + a per-key counter. Frequencies are collected
  separately (`frequenciesForTrip`, `freqCount` vs `scheduledCount`). Trips with
  a single stop are allowed for flex. Degenerate trips and trips with undefined
  service raise import issues (`TripDegenerate`, `TripUndefinedService`) instead
  of silently loading.
- **Model layering.** Import builds `TransitDataImportBuilder` → `TripPattern`
  (`transit/model/network/TripPattern`, with `StopPattern`, `TripTimes`,
  `FrequencyEntry`) → `Timetable` per pattern per date → `TripPatternForDate`
  (date-filtered view for search). Shapes are attached per pattern
  (`shapesByTripPattern`, `TripShapeFactory`). A `DeduplicatorService` interns
  repeated objects at import.
- **Stop-time indexing is by trip and by stop, in memory.** The search-facing
  indexes are the `RaptorTransitDataProvider` (route index iterator over touched
  stops) and the per-pattern timetables; OTP is a server with the whole graph in
  RAM, so it never needed a disk index — there is no STIDX analogue.
- **Service-date handling.** `TripPatternForDate` computes `startOfRunningPeriod`
  / `endOfRunningPeriod` from the first/last trip (or frequency start/end) via
  `ServiceDateUtils.asDateTime(serviceDate, seconds)` — i.e. service-day seconds
  + date, with after-midnight running periods spanning calendar dates. The
  search then works purely in seconds-since-service-day-start.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `GenerateTripPatternsOperation` (group trips by `StopPattern`, keyed multimap, pattern id = route:direction + counter) | `core/atlas-gtfs-static/.../GtfsStaticParser.kt` + `core/atlas-routing/.../PatternTable.kt` (Phase A additive contract) + `core/atlas-gtfs-static/.../StopTimeIndex.kt` | IDEAS-ONLY. **Convergence, not a gap:** ADR-008 independently reached the same design (467 distinct patterns for 21,805 trips; pattern = route + ordered stops; trips grouped by pattern, sorted by first-stop departure). OTP corroborates two details worth keeping: (1) group by the *stop sequence object* (hash key), not by route id — ADR-008's "route + stop sequence" matches, and OTP's note that Metro's feed has "no sequence shared across routes" (467 = 467) is consistent; (2) pattern ids need a disambiguator when one route has several patterns — OTP uses `route:direction + counter`; Metro's STIDX v5 should make sure its pattern ordinal→id mapping is stable across reindex (ordinal alone is not a stable id). OTP's import-issue discipline (degenerate/undefined-service trips raise issues, not silent skips) is also worth mirroring in `GtfsStaticParser` validation errors. |
| `TripPatternForDate` (date-filtered view; running-period dates) | `core/atlas-domain/.../GtfsServiceTime.kt` + `core/atlas-domain/.../ServiceCalendar.kt` + `StaticNetworkPlanner.kt` (cross-date #61) | IDEAS-ONLY. OTP's "filter by date once, at provider build" is the pattern ADR-008's cross-date handling should follow in Phase B: resolve the service date(s) before the rounds start, hand the search a date-pinned view, never branch on calendar inside the round loop. Metro's `GtfsServiceTime` already handles >24h times and the noon-anchored DST-safe conversion (Pack 1 rule) — OTP's `ServiceDateUtils.asDateTime` is the same idea; Metro's is the more careful of the two on DST (verified in the file: noon-minus-12h anchor). No change needed; note as corroboration. |
| In-memory graph, no disk index | `core/atlas-gtfs-static/.../StaticFeedBinaryCache.kt` + `StopTimeIndex.kt` | No OTP analogue — Metro's STIDX is *ahead* of OTP here for its constraints (offline-first, WasmJs, atomic publish with generation pointer + data-length guard). OTP has nothing to teach about the binary format; the lesson runs the other way (OTP assumes RAM). |

## 7. Pattern 6 — Real-time updates applied to the model

### What OTP does (verified in source)

- **Copy-on-write TripTimes; scheduled data is never mutated.**
  `updater/trip/gtfs/TripTimesUpdater.createUpdatedTripTimesFromGtfsRt` (javadoc
  read): "The existing TripTimes must not be modified directly because they may
  be shared with the underlying scheduledTimetable, or other updated Timetables.
  The `TimetableRepository` performs the protective copying of this Timetable…
  to avoid repeatedly cloning the same Timetable when several updates are applied
  to it at once." Updates build a `RealTimeTripTimesBuilder` from the scheduled
  `TripTimes` (`createRealTimeWithoutScheduledTimes`), apply the patch, and return
  a `TripTimesPatch` (new `TripTimes` + list of skipped stop indices).
- **Delay interpolation both directions.** `TripTimesUpdater` takes
  `ForwardsDelayPropagationType` and `BackwardsDelayPropagationType`; imports
  `ForwardsDelayInterpolator` / `BackwardsDelayInterpolator` (package
  `updater/trip/gtfs/interpolation/`). Forward: a delay at one stop propagates to
  later stops; backward: delays propagate to previous stops, with the option to
  mark those stops `NO_DATA`. Metro's `StopTimeInterpolation` (domain) is the
  static-schedule cousin of this; OTP's is the realtime one.
- **Update taxonomy is explicit.** `GtfsRealTimeTripUpdateAdapter.forUpdate`
  (read in full) wires four handlers per update task: `ScheduledTripHandler`
  (update to a known trip), `NewTripHandler` (added trip — creates a pattern via
  `TripPatternCache` + `RealTimeTripShapeFactory`), `CanceledTripHandler`,
  `DuplicatedTripHandler` (same trip twice). Entity lookups go "directly against
  the given mutable buffer (which falls back to scheduled data), so they see
  in-progress real-time additions not yet committed to a published snapshot" —
  a staged buffer, published atomically, mirroring Metro's atomic generation
  pointer in spirit.
- **Cancellations are first-class in the search filter.** `TripTimes.isCanceled()`;
  `DefaultTransitDataProviderFilter` excludes cancelled trips unless the request
  opts into `includeRealtimeCancellations`, and `filterAvailableStops` re-includes
  cancelled stops as available when that flag is set (so a cancelled trip can
  still be *shown*). Planned (NeTEx) cancellations are a separate flag.
- **Polling + fuzzy matching + incrementality.** `updater/trip/gtfs/updater/http/PollingTripUpdater`
  (read): polls the GTFS-RT HTTP source, `incrementalityOfLastUpdates()` (full vs
  differential), `fuzzyTripMatching` flag (`GtfsRealtimeFuzzyTripMatcher` matches
  updates to trips by route/direction/time when the trip id is absent or wrong).
- **Stale RT — NOT VERIFIED.** I read `TripTimesUpdater`, `GtfsRealTimeUpdateHandler`,
  `GtfsRealTimeTripUpdateAdapter`, and `PollingTripUpdater` in full and found **no
  explicit feed-age / staleness check** (no `timestamp`/`stale`/`expired`/`purge`
  logic in those files; `TripUpdate` handling keys off the update's own
  `startDate`/trip descriptor, not wall-clock age). OTP's staleness handling, if
  any, lives elsewhere (possibly in `TimetableRepository` expiry or the updater
  framework) and I did not chase it — do not claim OTP lacks it. What is verified:
  OTP trusts the poll cadence + per-trip updates and never consults a "how old is
  this feed" clock in the trip-update path. Metro's 10-minute `staleAfter` rule in
  `TransferConfidenceScorer` therefore has **no OTP analogue found**; it is a
  Metro-side invention, and a reasonable one for a client that cannot control the
  poller.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `TripTimesUpdater` copy-on-write + `TripTimesPatch` | `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/RealtimeFeedModel.kt` + `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` + `StaticNetworkPlanner.kt` (post-pass annotation, ADR-008) | IDEAS-ONLY. ADR-008 Phase B keeps "post-pass annotation exactly as today (`transitLeg` sequence-first join + M9 carried delays) for deterministic parity", with boarding lookups behind an injectable time-accessor seam for predicted-time rounds later. OTP's copy-on-write is the *end state* that seam is for: when Metro plugs predicted times into rounds, the scheduled `StopTime` data must never be mutated by an update — updates must produce new values (or a patch overlay) and the scheduled table stays pristine. Worth writing into the Phase B design as an invariant now, while the seam is being cut. |
| Forward/backward delay interpolation | `core/atlas-domain/.../StopTimeInterpolation.kt` + `RealtimeFeedModel.kt` | IDEAS-ONLY. **Gap (verified, partial):** Metro interpolates *static* missing stop times and carries delays forward (M9); OTP also propagates delays *backward* with a `NO_DATA` option for stops before the first observed update. Backward propagation matters when a vehicle is already late at the first observed stop — earlier stops on that trip are in the past anyway for a forward search, so the practical Metro value is small; note it as a known asymmetry, not a Phase B requirement. |
| Four-handler taxonomy (scheduled / added / canceled / duplicated) | `RealtimeFeedModel.kt` + `core/atlas-domain/.../Realtime.kt` + `TransferConfidenceScorer.kt` (cancellation → LOW) | IDEAS-ONLY. Metro handles cancellations (`ScheduleRelationship.CANCELED` → LOW confidence; `RealtimeStatus.CANCELED`) and added-trip updates exist in the GTFS-RT model, but there is no explicit "duplicated trip" handling and no staged-buffer publish in the realtime path (Metro's atomicity lives in the *static* feed cache). OTP's handler split is a useful checklist for `PollingGtfsRealtimeClient` robustness work; not Phase B scope. |
| Polling + fuzzy matching + full/differential | `PollingGtfsRealtimeClient.kt` + `core/atlas-gtfs-realtime/.../ConditionalFetch.kt` | IDEAS-ONLY. Metro already has conditional fetch; OTP's fuzzy matcher (match by route/direction/time when trip id is missing) is a resilience idea for Metro Transit's feed if trip-id mismatches ever appear in practice — no evidence they do; do not build on speculation. |
| (No staleness check found) | `TransferConfidenceScorer.kt` (`staleAfter = 10.minutes` → `SCHEDULED_UNKNOWN`) | No OTP pattern to map. Metro's rule stands on its own; OTP neither confirms nor contradicts it. |

## 8. How this bears on D5 and D6 — without deciding them

- **D5 (RAPTOR, open; Phase A done, Phase B next).** OTP corroborates ADR-008's
  shape at every point that matters (round loop over marked patterns; binary-search
  boarding with a size threshold; transfers relaxed between rounds; date filtering
  before the search; accessibility as precomputed masks; slack inside the search)
  and contradicts it at exactly one point: **frequency handling**. OTP
  materializes one concrete trip per boarding decision; ADR-008 demands closed-form
  headway arithmetic with no materialization anywhere. OTP is therefore evidence
  *for* the difficulty of the frequency problem, not a source for its solution —
  Phase B must design the closed-form boarding itself. OTP also offers two
  cheap Phase B additions that do not change the ADR: defer board/alight time
  computation to path reconstruction (`TripTimesSearch`), and thresholded
  binary-vs-linear boarding search (re-measure the threshold on Metro's feed).
  Nothing here re-decides D1 (STIDX v5 stands; OTP has no disk index and assumes
  RAM) or D5's scope (rounds, footpath CSR, Pareto contract preserved).
- **D6 (fares, open).** OTP decides only the *layering*: fares are a post-search
  evaluator over finished itineraries, never a search input. The fare-product /
  dedup-instance / leg-keyed-attachment shape (`FareProduct`, `uniqueInstanceId`,
  `ItineraryFare.legProducts`) is the portable core, and it fits Metro because
  Metro has no fare code at all today — D6 starts from a clean slate. The open
  D6 questions OTP cannot answer: whether Metro Transit's feed ships GTFS-Fares v2
  files at all, and whether Metro's zone/Go-To fare structure maps onto products
  or needs a transit-specific table. Both are feed-data questions for the D6
  decision, not assumptions in this pass.

## 9. What could not be verified live

1. **GitHub code-search API rate-limited** (HTTP 403 `rate limit exceeded`, user
   ID 85476477, 2026-12-07 14:28 UTC) after two search calls. Worked around by
   browsing `contents/` directory listings and reading files directly; no finding
   above depends on a search-only result except the *existence* of the three
   fare mappers (`FareProductMapper`, `FareLegRuleMapper`, `FareTransferRuleMapper`),
   which were named in search results but not individually re-fetched — treat
   those three filenames as "reported by search, not re-verified by direct read".
   (The `model/fare/` directory listing *was* read directly and confirms the fare
   model files that were read in full.)
2. **OTP stale-realtime handling: not found, not disproven.** No staleness/age/
   expiry logic in the four RT files read in full (§7). It may live in
   `TimetableRepository` or the updater framework; not chased.
3. **OTP `RaptorSearchWindowCalculator` and the `multicriteria` Pareto-state
   internals were listed, not read.** Range-window and McRR claims rest on the
   worker + strategy files read, plus the module layout — sufficient for the
   mapping, not a line-level verification.
4. **Feed-data questions, not checked:** whether Metro Transit's live feed ships
   `transfers.txt` rows of type 4/5 (stay-seated/guaranteed), any `fare_products.txt`
   / `fare_leg_rules.txt` / `fare_transfer_rules.txt`, or `frequencies.txt` rows
   at all. Each is a one-command check against the feed, left for Phase B / D6.
5. **OTP branch note:** default branch is `dev-2.x`, not `main`/`master`; all reads
   used the default branch implicitly via the contents API.
