> Status: BLUEPRINT WRITTEN — `docs/blueprints/MP-05-planner.md` (8 Dec 2026).
> D5 scope is locked by ADR-008; D1 is bundled with D5 per D-E1. The
> RAPTOR engine itself (Phase B) is not built yet.

# SPEC — Full RAPTOR-lite rebuild, MP-05 (audit M13/M10/M14, decision D5)

## Audit findings
- **M13 (T3-M4 = T5-M4):** No Pareto / dominance handling — results are `sortedBy { arrival }` then `.take(maxJourneys)` (`StaticNetworkPlanner.kt:258,271`, `maxJourneys = 5`); each onward search keeps only the earliest connection. A slower 0-transfer direct bus is crowded out by five faster 1-transfer journeys. No dominance pruning in either direction. The Pack 9 Pareto CI assertion is unimplementable until MP-05 lands or dominance pruning is added to the candidate planner.
- **M10 (T3-M1):** No boarding buffer (same-stop buffer `0L`; same-station siblings walk-time only; `transfers.txt` pairs `minTransferSeconds ?: 0`). No default 180 s buffer anywhere in routing.
- **M14 (T3-M5):** All walks are crow-flies Haversine; no street graph, no barriers, no bikes. Walk speed 1.35 m/s (`GeoMath.kt:29`) compounds the optimism.
- **MP-05 status (T3 §C5.5, T5-M7):** Master plan row confirmed (`docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md:107` — MP-05, Lane A, XL, Depends MP-03, MP-04). The blueprint the plan links, `docs/blueprints/MP-05-planner.md`, **does not exist** — `docs/blueprints/` contains no `MP-00`…`MP-16` file at all; all 17 MP links in the master plan's phase map are dead. The gate "rounds ≤ maxTransfers + 1 (MP-05 G3)" (master plan `:214`) is an acceptance gate for work not built; the planner has no rounds at all (zero `raptor` / `pareto` / `footpath` hits in any `.kt`).

## Fix shape (Pack 5 as the build spec)
1. **Write the MP-05 blueprint first** (`docs/blueprints/MP-05-planner.md`, honest status per code) — MP-05 cannot be estimated without it. Fix the master-plan links in the same pass (or fold into the docs truth pass).
2. **RAPTOR core:** rounds `k = 1..MAX_TRANSFERS` — collect routes serving any stop improved in round k−1 (marked stops); for each route scan stops in sequence and board the earliest trip departing ≥ `best[k-1][stop]`; relax downstream arrival times; relax footpath transfers from newly marked stops (walk ≤ 800 m / 10 min); early-exit when no stop improves. Typical metro queries converge in 2–3 rounds (< 20 ms on mobile per the book — measure on device, do not assert the book's number).
3. **Footpath table:** precompute a compact footpaths table of all stop pairs within 600 m (walking speed ~1.2 m/s per the book — note the repo currently uses 1.35 m/s; decide and document) during the feed build, so the transfer step is an instant array scan.
4. **Transfer buffers:** a realistic boarding buffer (e.g. `transfers.txt` `min_transfer_time` or default 180 s) between legs.
5. **Pareto pruning:** keep a journey only if no other journey is both earlier-or-equal arriving and fewer-or-equal transfers (strict on at least one axis); return at least one representative per transfer count present.
6. **Keep the hybrid:** `HybridRoutingProvider` — local RAPTOR first, remote OTP covers what it cannot; `PartialResult` degradation on remote failure. OTP path must also be fixed per T3-m7 (it currently ignores `maxTransfers`/walk parameters and drops leg geometry — gate the endpoint on that fix).
7. **Bikes (Pack 6):** model distinct access speeds (walk 1.2 m/s vs bike 4.2 m/s) and respect GTFS `bikes_allowed` before routing cyclists onto peak-hour rail cars that ban bicycles. Only if a bike mode is offered; otherwise record explicitly that cycling is unsupported.

## Files to touch
- `core/atlas-routing/.../StaticNetworkPlanner.kt` (replace internals) **or** a new RAPTOR module per MP-05 (decide in the blueprint; keep `HybridRoutingProvider` + `OpenTripPlannerRoutingProvider` interfaces stable).
- `core/atlas-routing/src/commonTest/.../StaticNetworkPlannerTest.kt`, `RoutingCorrectnessTest.kt` (Pareto + rounds cases).
- `docs/blueprints/MP-05-planner.md` (new), `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md` (link fixes).
- Feed build (footpath table): `GtfsStaticParser.kt` / STIDX build, as the blueprint decides.

## Acceptance criteria
1. Pack 9 Pareto CI test: faster 1-transfer route AND slightly slower 0-transfer direct bus both returned; strictly dominated itinerary pruned.
2. MP-05 gate G3: rounds ≤ maxTransfers + 1, asserted in a test.
3. Transfer-buffer test: a departure at arrival + 0 s same-stop is never offered (see Plan J for the interim version of this rule).
4. Footpath-table test: stop pairs within 600 m precomputed; transfer step uses the table, not a live scan.
5. Existing planner tests pass; no regression on daytime plans.

## Verification
- JVM/host-testable (planner is pure Kotlin, fixtures in-code).
- Device-only: latency on Moto G (the book's < 20 ms is unsourced — measure p50/p95 on device and record); barrier behaviour on real streets (walk the route).

## Dependencies / sequencing
- **Requires Glenn's D5 call** (RAPTOR-lite vs keep StaticNetworkPlanner + OTP hybrid).
- **Requires Plans J (transfer buffers), M (Pareto selection), N (honest walks interim) merged first** — they are the smallest MP-05 slices that fix user-visible losses without building full RAPTOR. Do not start full RAPTOR until the MP-05 blueprint exists.
- Related: Plan V (master-plan truth pass) covers the doc side of the dead MP links. **Note:** Plan V's worker answer was removed by safety classifiers 6 Dec 2026 — do NOT re-delegate or re-create Plan V; its status is blocked, recorded in `RECONCILIATION.md`.

## REA pass 3 — R5 frequency evidence (RECOMMENDATION, D5 stays open)

Distilled 8 Dec 2026 from `docs/rea/rea-pass-3-2026-12-08.md` + `docs/rea/pass-3/r5.md`
(R5 `conveyal/r5`, `dev` at `5ee90b0b`, 3 Dec 2026, MIT). This is evidence and a
recommendation only — **D5 is NOT settled here**; Glenn's D5 call still gates the
blueprint and Phase B.

R5 (`FastRaptorWorker.java`) does not pick a side in the OTP-vs-MOTIS frequency
disagreement — it has **three frequency boarding modes**, and the mode is the answer:

- **HALF_HEADWAY** — board at `earliest + headway/2`
  (`getAverageCaseFrequencyDepartureTime`, lines 852–873). Activated by setting
  `monteCarloDraws = 0`, documented in-code as a "hidden feature".
- **MONTE_CARLO** — a fresh MersenneTwister phase offset in `[0, headway)` per
  frequency entry per iteration (`FrequencyRandomOffsets.java`), re-randomized
  before each draw; default `monteCarloDraws = 220` (`ProfileRequest.java:241`).
- **UPPER_BOUND** — worst case, `earliest + headway` (lines 822–834). Not a user
  mode: a pruning pass interleaved with the scheduled search in Monte Carlo mode
  only, to tighten the range-RAPTOR upper bound.

**Recommendation:** for Metro's rider-facing planner (one itinerary per query),
MOTIS/ADR-008's closed-form half-headway stands, and R5 corroborates it — R5's
own half-headway mode is the same arithmetic (`earliest + headway/2`), and it
exists precisely because Monte Carlo is the wrong tool when one answer is needed.
OTP materialization is the odd one out (correct but expensive). Monte Carlo is
reserved for any future accessibility/isochrone work, not for itineraries. The
MP-05 blueprint should specify half-headway boarding for frequency trips in the
journey planner. R5's `FrequencyRandomOffsets` phasing solver is a bonus reference
if Metro ever needs synchronized schedules — Metro's feed has no `frequencies.txt`
today, so this is all future-facing.

**Negatives recorded (do not cite otherwise):**

- R5's `ProfileRequest.wheelchair` is "not fully implemented and doesn't work"
  (`ProfileRequest.java:195-198`) — R5 is **not** a wheelchair reference for D-L1.
- The R5 engine as a whole is **not adoptable**: Java 25 toolchain
  (`build.gradle:13-14`), Kryo/Guava/Trove/GeoTools dependencies, no stable API
  (README:12 — "third-party projects using R5 as a library may not work with
  future releases"), and a server-side network build needing an OSM street graph
  Metro does not have (audit M14).

**Copy status:** the reusable-logic half (half-headway utility + test, standalone,
unwired) is draft PR #117 (`rea/pass3-r5-half-headway`, head `718bbd9`,
D5-gated — do NOT merge until D5 is called). The engine itself stays ideas-only.
