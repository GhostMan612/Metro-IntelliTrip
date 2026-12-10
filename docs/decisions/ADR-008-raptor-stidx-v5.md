# ADR-008: Full RAPTOR (D5) over STIDX v5 flat-binary CSR (D1)

Status: Accepted for design scope (Phase A complete). The D5 build
authorization and the Phase B/C cutover remain Glenn's call, so
`docs/REPO_STATE.md` keeps D5 listed as OPEN.
Context: D1 (STIDX vs SQLite) was deferred until D5 (full RAPTOR) dictated
the index layout (`docs/decisions/reconciliation-calls-2026-12-06.md`, D-E1).
This ADR closes that bundle's design question. ADR-007's hybrid topology
(local planner first, OTP for cross-agency/fare gaps) is preserved.

## Decision — D1: STIDX v5, flat binary CSR + pattern grouping

SQLite is rejected for the timetable index:

- **WasmJs has no zero-dependency SQLite.** Any option (wa-sqlite, a
  SQLDelight wasm driver) adds npm/JS glue and an asynchronous query API
  that collides with the synchronous `StopTimeSource` seam — the same
  boundary problem W-04 (#55) had to absorb for IndexedDB.
- **Row-store vs columnar scans.** RAPTOR scans patterns column-wise;
  a relational row store would re-materialize rows per scan or need
  covering indexes that replicate CSR anyway.
- STIDX already proves the flat-binary model on all targets (pure
  commonMain Kotlin over `ByteArray`, JVM + Android + WasmJs, zero
  dependencies), with atomic generation publishing and a data-length
  guard against half-published pairs.

### STIDX v5 layout (Phase C writer/reader; Phase A measured)

- **Header:** magic, version = 5, data-length guard, counts
  (stops, patterns, trips, footpaths).
- **Dictionaries:** stop ids / trip ids / route ids interned to Int32
  ordinals (length-prefixed UTF-8, as today).
- **Pattern table (CSR):** `pattern_stop_offsets` + `pattern_stop_ordinals`
  — the ordered stop sequence of each distinct pattern.
- **Trip time columns:** trips grouped by pattern and sorted by
  first-stop departure; flat Int32 arrival/departure arrays per row,
  bit-packed pickup/drop-off/wheelchair flags, and a Float32
  `shapeDistTraveled` column (restores Plan E Stage B Tier-1
  interpolation on disk-index paths, where v4 returns null).
- **Reverse index (CSR):** stop → pattern ordinals.
- **Footpath table (CSR):** stop → (target stop ordinal, walk seconds,
  source flags), sourced from `transfers.txt` + `parent_station`
  siblings (+ `pathways.txt` where applicable). Whether bounded
  walk-radius footpaths join the table is decided from Phase A
  measurements in Phase B.
- **Publishing/migration:** same atomic generation pointer swap as v4;
  version check triggers v4 → v5 reindex/transcode at refresh
  (precedent: `reindexStopTimes` for STIDX002/003 → 004).

## Decision — D5: round-based RAPTOR scope

The current `StaticNetworkPlanner` enumerates candidates (≤400, ≤120 for
2-transfer searches), materializes frequency runs on the first leg, and
prunes during search (`journeyCutoff`) before the #42 Pareto selection
ever sees the full set. Full RAPTOR replaces enumeration with
round-based label-setting:

- Rounds `k = 0..maxTransfers` (3+ transfers supported), one scanned
  pass per round over marked routes/patterns; boarding by binary
  search / headway arithmetic — **closed-form frequency handling in
  every round, no run materialization anywhere**.
- The 400/120 candidate caps and the premature `journeyCutoff` are
  removed: labels are bounded by stops × rounds, not by candidate
  products. The #42 3-axis Pareto selection (arrival +
  strictly-fewer-transfers + walking, ≥1 representative per transfer
  count) is preserved as the result contract.
- Footpath relaxation between rounds over the footpath CSR above.
- Wheelchair step-free masks per trip/stop (#45) and pathways data
  (#64) ride the pattern/trip flags; cross-date service handling
  (#61) and Plan E Stage B interpolation (#52) are preserved as
  inputs to the time columns.
- **Realtime posture (Phase B):** post-pass annotation exactly as
  today (`transitLeg` sequence-first join + M9 carried delays) for
  deterministic parity. Boarding lookups are designed behind an
  injectable time-accessor seam so predicted-time rounds can plug
  in later without another planner rewrite.
- ADR-007 hybrid topology unchanged: local RAPTOR first (privacy,
  offline), OTP adapter for cross-agency/fare-aware coverage.

## Baseline measurements (live Metro Transit feed, Phase A)

Measured by `LiveFeedBaselineMeasurementTest` (atlas-routing jvmTest,
real fixture; numbers recorded verbatim from the run):

| Measure | Value |
| --- | --- |
| Stops / routes / trips / stop_times | 8,630 / 126 / 21,805 / 1,035,864 |
| Distinct patterns (route + stop sequence) | **467** |
| Distinct patterns (stop sequence alone) | **467** (identical: no sequence is shared across routes in this feed) |
| Stops per pattern (min / median / p95 / max) | 2 / 41 / 98 / 141 |
| Trips per pattern (min / median / p95 / max) | 1 / 11 / 213 / 389 |
| STIDX v4 exact bytes (data + index) | 21,395,139 + 5,254,849 = **26,649,988** |
| Projected STIDX v5 bytes | **14,057,062** (−47%: stopDict 74,981 + tripDict 218,050 + routeDict 839 + patternCsr 86,528 + stopToPatternCsr 119,116 + tripColumns 13,466,232 + tripPatternIds 87,220 + 4,096 header allowance) |
| Planner latency, 10-pair corpus ×2 timed runs after warmup (this machine) | min 5ms / median **396ms** / p95 868ms / max 1,003ms (n=20) |

Reading: 467 patterns for 21,805 trips (~47 trips/pattern) is the
structural leverage RAPTOR + CSR exploit — today's planner re-decodes
and re-scans every trip; a pattern scan visits each stop sequence once
per round. The v5 projection also shows trip time columns dominate
size (13.47MB of 14.06MB), so flag bit-packing is secondary to the
ordinal dictionary win.

## Rollout

- **Phase A (this change):** this ADR, the measurements above, and an
  additive internal pattern-grouped contract (`PatternTable` in
  atlas-routing) with zero routing behavior change.
- **Phase B:** core RAPTOR engine behind the existing planner seam
  (rounds, footpaths, frequency arithmetic, wheelchair/cross-date/
  interpolation parity), golden OD corpus parity against the current
  planner.
- **Phase C:** STIDX v5 writer/reader + cutover behind the planner
  seam, tightened latency gate (baselines above are the before
  numbers; cold-start parse/index costs measured in Phase A test
  harness, not this table), `StaticNetworkPlanner` retained as
  parity fallback until gates pass.

## Consequences

- Two index generations coexist during migration (v4 reader path stays
  until Phase C cutover); reindex-on-refresh precedent absorbs this.
- Pattern-grouped storage bakes the pattern definition (route +
  ordered stops) into the format; a feed-level pattern change is a
  normal snapshot generation bump, handled by atomic publish.
- D6 (fares) and D10 (traffic) remain open decision-log items,
  untouched by this ADR.
