> Status: LANDED in PR #52 (Plan E Stage B — shared 3-tier stop-time interpolation, merged 7 Dec 2026). D1 deferred to D5 per D-E1. Spec kept as the record of what was built.

# SPEC — Plan E Stage B: Interpolate missing stop times at ingest (STIDX005) (audit M5)

## Audit finding
- **M5 (T1-M5):** Null stop times produce silently wrong/missing answers, differently per surface — board drops rows with both times null silently (`IntelliTripViewModel.kt:935-936`); planner skips boarding candidates silently (`StaticNetworkPlanner.kt:321`); planner *fabricates* a zero-duration leg when the alighting arrival is null (`transitLeg`, `:1076-1091`, `arrival = scheduledArrival ?: departure`). No null-time tests.
- **T1-m3 (blocking constraint):** `shape_dist_traveled` / `timepoint` are parsed then **dropped by STIDX** — the writer stores sequence/arrival/departure/pickup/dropOff/stopId only (`StopTimeIndex.kt:64-90`); the reader hard-codes `timepoint = null, shapeDistTraveled = null` (`:358-359`). The binary cache is no better: it stores no stop times at all (`StaticFeedBinaryCache.kt:116`, `stopTimes = emptyList()` on read). Pack 2 interpolation cannot be built on stored data without a format change.
- Plan E Stage A (stop fabricating — `transitLeg` returns null / skips the leg when `scheduledArrival` is null; board marks borrowed times as approximate or drops the row with an explicit "no time" state) is the correctness-first half and must land BEFORE this stage.

## Fix shape
Two sub-steps, in order:
1. **Format change (STIDX005):** widen the STIDX record to carry `shapeDistTraveled` and `timepoint` (or interpolate in the parser before the sink and store the interpolated values with a provenance flag — pick one, document the choice). Bump the format version (STIDX004 → STIDX005) and provide the upgrade/transcode path the same way v3→v4 was done (`upgradeV3ToV4`, `StopTimeIndex.kt:193-255`, fail-closed on malformed input, zero trailing bytes). Update `StopTimeIndexTest.kt` + `GoldenFormatTest.kt` — golden format bytes change **intentionally** with the version bump, never blindly.
2. **Interpolation pass (Pack 2):** linearly interpolate missing `arrival_time` / `departure_time` by `shape_dist_traveled` once, at ingest. **Never interpolate silently:** interpolated times must be distinguishable in the model (a boolean or provenance marker) so the UI never presents a computed time as a published one.

## Files to touch
- `GtfsStaticParser.kt` (interpolation pass; `shape_dist_traveled` is already parsed at `:390,413` — keep it).
- `StopTimeIndex.kt` (record format + version bump + reader + upgrade path).
- `StaticFeedBinaryCache.kt` (only if stop times move there).
- `StopTimeIndexTest.kt` + `GoldenFormatTest.kt` (golden bytes updated intentionally).
- `StaticNetworkPlanner.kt` / `IntelliTripViewModel.kt` / `DepartureBoard.kt` (only to consume the provenance flag, if the UI marks interpolated times).

## Acceptance criteria
1. Fixture with timepoints + `shape_dist_traveled` → interpolated times match linear interpolation to the second, and interpolated rows are flagged in the model.
2. Fixture with null arrival at the alighting stop → no zero-duration leg appears in any journey (Stage A behaviour preserved).
3. Existing tests pass; golden format bytes updated intentionally with the version bump.
4. Real-feed null-row count recorded in the PR (audit open question OQ-8: how often does Metro Transit actually omit times? Count null rows on the live feed via the CI `RealFeedSmokeTest` path and record the number).

## Verification
- Stage B math + format: JVM/host-testable (`:core:atlas-gtfs-static:jvmTest`).
- Real-feed check: CI live-feed fixture — count null rows, record the number.
- No device run needed for the math/format; a board visual check that interpolated times are marked (if the UI marks them) is device-only.

## Dependencies / sequencing
- **Requires Plan E Stage A merged first** (stop fabricating).
- **Moot if Glenn chooses SQLite migration (decision D1)** — if the timetable moves to the book's `WITHOUT ROWID` schema, interpolation happens in the SQLite build instead and this spec does not apply.
- Related: M3 (CSV reader) — the interpolation pass reads `shape_dist_traveled`, which must survive the CSV path intact.
