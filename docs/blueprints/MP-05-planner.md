# MP-05 — Planner rebuild: full RAPTOR over STIDX v5

**Lane:** A · **Size:** XL · **Status:** Phase A complete (contract + baseline,
#67); Phase B complete (`RaptorPlanner` #119 + R5 half-headway #117 + parity
gates & 10-pair live-feed OD corpus #126 — kept `internal`, not yet the app
default); Phase C (STIDX v5 + cutover) specified, awaiting Glenn's D5 sign-off.
**Decisions:** D5 scope locked by ADR-008
(`docs/decisions/ADR-008-raptor-stidx-v5.md`); D1 (index format) resolved
there as STIDX v5. ADR-007 hybrid topology stands.
**Spec lineage:** `docs/reconciliation/specs/raptor-lite-mp05.md` (audit
M13/M10/M14 findings) superseded in scope by ADR-008, which keeps the cap
removal, closed-form frequency and Pareto requirements and adds the
pattern-CSR index, footpath table and phased rollout.

## Objective

Replace `StaticNetworkPlanner`'s candidate enumeration with round-based
RAPTOR over a pattern-grouped CSR index, so journey completeness, transfer
depth and latency stop depending on candidate caps, while preserving every
rider-facing contract the current planner satisfies.

## Why now

Baseline measured in ADR-008 on the live Metro Transit feed: 467 patterns
for 21,805 trips, STIDX v4 at 26.6 MB vs a projected v5 at 14.1 MB, warm
planner median 396 ms / p95 868 ms. The current planner enumerates
candidates (≤400, ≤120 at 2 transfers), materializes frequency runs on the
first leg, and applies a top-N `journeyCutoff` during search before #42's
Pareto selection runs.

## In scope

- Round-based RAPTOR: rounds `k = 0..maxTransfers`, marked-stop set, route
  scan per round, early exit when a round improves nothing.
- 3+ transfers (no silent cap at 2).
- Closed-form frequency arithmetic in every round (no run materialization).
- Footpath relaxation between rounds from a CSR footpath table
  (`transfers.txt` + `parent_station` siblings first; bounded walk-radius
  edges only if Phase B parity shows OD gaps).
- Wheelchair step-free masks (#45), pathways data (#64), stay-seated
  semantics (`TransferType.STAY_SEATED` / veto), cross-date service
  handling (#61), Plan E Stage B interpolation (#52) as time inputs.
- #42 3-axis Pareto result selection, unchanged contract.
- Realtime as post-pass annotation (sequence-first join, M9 carried
  delays, status derivation), behind an injectable time-accessor seam.
- STIDX v5 writer/reader (ADR-008 layout) and cutover.

## Out of scope

- Street-network walk routing / barriers (Plan N full fix; separate).
- Fare-aware routing (D6) and cross-agency coverage (OTP's lane per
  ADR-007).
- Predicted-time rounds (the time-accessor seam is designed, not wired).
- Remote OTP identity mapping (W-07).

## Architecture

```
TripPlanRequest
   │
   ▼
RaptorPlanner (atlas-routing, commonMain)
   ├─ PatternTable (Phase A contract; CSR pattern/stop arrays)
   ├─ FootpathCsr (stop → (target, seconds, source flags))
   ├─ TimeAccessor (static today; injectable for predicted rounds)
   ├─ step-free / pickup-dropoff / cross-date masks
   └─ ParetoSelector (#42)
   │
   ▼
JourneyOption legs rebuilt from labels + TransferConnection scoring
   │
   ▼
Realtime annotation pass (transitLeg semantics, unchanged)
```

The planner stays behind the existing `RoutingProvider` seam, so
`HybridRoutingProvider` (ADR-007) and the app composition root do not
change shape.

## Algorithm contract

- Labels: `earliest[k][stop]` (seconds) and `parent[k][stop]` for leg
  reconstruction; a stop is *marked* when round k improves it.
- Round scan: for each pattern touched by a marked stop, scan its stops in
  order once; board the earliest trip at or after the current label
  (binary search over trips sorted by first-stop departure, headway
  arithmetic for frequency trips); relax downstream stops.
- Footpath relaxation: after the route scan, relax footpath edges from
  every stop improved this round into round k+1.
- Termination: no improvement in a round, or `k > maxTransfers`.
- Deterministic tie-breaking: earlier arrival, then fewer transfers, then
  pattern id, then trip id.
- Wheelchair: step-free mode filters boarding/alighting by trip and stop
  masks before a label is set (same rules as #45).
- Cross-date: service-date candidates mirror #61's ±1-day window.

## Acceptance gates

1. Rounds never exceed `maxTransfers + 1` (MP-05 G3), asserted.
2. Golden OD parity corpus (Phase A baseline outputs, live feed +
   fixtures): every currently returned journey class is still returned;
   no journey is strictly dominated on the 3 axes.
3. Pareto Pack 9 case: faster 1-transfer AND slightly slower direct both
   returned; strictly dominated itinerary pruned.
4. Frequency parity: expanded runs and closed-form runs agree for the same
   template across the 300-run bound.
5. Overnight/24h+ service times never wrap; >99:59:59 never constructed.
6. Realtime: a live StopTimeUpdate still overrides the static time for
   (trip, sequence) and annotates the interpolated schedule without
   rewriting it.
7. Step-free: an inaccessible trip/stop is never boarded in step-free
   mode.
8. Latency: `RealFeedPlanTimeTest` stays under budget on JVM; Phase C
   tightens it against the ADR-008 baseline (396 ms median warm).

## Phases

- **Phase A (done, #67):** ADR-008, live-feed measurements,
  `PatternTable` internal contract + tests, zero behavior change.
- **Phase B (complete, internal, not cut over — #119, #117, #126):**
  `RaptorPlanner` in `atlas-routing` — round-based scans over pre-compiled
  `PatternTable` primitive arrays, closed-form frequency boarding + opt-in
  R5 half-headway average-case mode (`averageCaseFrequencyBoarding: Boolean =
  false`, #117), injectable `RaptorTimeAccessor` seam, per-round label
  snapshots + pure-transit destination tracking, footpath CSR with `FootWalkModel`
  (#72), `1.4x` transfer walk factor (#44), pathways (#64), `dropOffType`/step-free
  alighting masks (#45), `TransferType.STAY_SEATED` + `blockId` continuation +
  type-5 veto (#77), `#61` cross-date onward connections, per-origin-access
  walking-axis Pareto (#42), and realtime annotation post-pass. Kept `internal`;
  `AtlasHost.kt` still constructs `StaticNetworkPlanner` until Phase C + Glenn's
  D5 cutover sign-off. Verified on JVM + WasmJs ChromeHeadless across all
  acceptance gates 1–7 and a 10-pair live Metro Transit OD parity corpus (#126:
  10/10 pairs exact earliest-arrival match to the second, `raptorRounds <=
  maxTransfers + 1`, 0 strictly dominated results, warm latency median 130 ms /
  p95 246 ms / max 396 ms vs `StaticNetworkPlanner` 298 ms / 517 ms / 988 ms).
- **Phase C:** STIDX v5 writer/reader (pattern CSR, trip time columns with
  Float32 `shape_dist_traveled`, footpath section), v4→v5 reindex,
  cutover, gate 8.

## File map

- `core/atlas-routing/src/commonMain/.../PatternTable.kt` (Phase A, #67)
- `core/atlas-routing/src/commonMain/.../FrequencyBoarding.kt` (R5 half-headway, #117)
- `core/atlas-routing/src/commonMain/.../RaptorPlanner.kt` (Phase B, #119/#117/#126)
- `core/atlas-routing/src/commonMain/.../StaticNetworkPlanner.kt` (retained
  as parity fallback + current app default until Phase C cutover)
- `core/atlas-gtfs-static/src/commonMain/.../StopTimeIndex.kt` (Phase C v5)
- `core/atlas-domain/.../StopTimeInterpolation.kt` (time inputs, unchanged)
- Tests: `RaptorPlannerTest.kt` (JVM + WasmJs ChromeHeadless, Gates 1–7),
  `RaptorLiveFeedParityTest.kt` (10-pair live-feed OD parity corpus, #126),
  plus planned v5 round-trip + transcode tests in `core/atlas-gtfs-static`.

## Risks

- Memory: v5 cuts index size ~47% but RAPTOR labels add `stops × rounds`
  arrays; measure on the 2 GB heap the tests already use.
- Parity drift: the current planner's heuristic pruning may have hidden
  real journeys; the corpus must be seeded from both planners.
- Frequency + realtime interaction: run offsets must stay aligned with
  `firstDepartureSeconds` semantics used by the board.
- Cutover: keep `StaticNetworkPlanner` selectable behind the seam until
  gates pass.

## Verification

- JVM + WasmJs (`wasmJsBrowserTest`) for the pure planner; Android device
  latency is the device-verification checklist's job (Moto G p50/p95
  recorded, never asserted from the book's unsourced figure).
