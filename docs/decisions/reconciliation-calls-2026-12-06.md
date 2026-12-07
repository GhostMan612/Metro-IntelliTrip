# Reconciliation decisions — 6 Dec 2026

Decided by Glenn (Metro-IntelliTrip side chat, 6 Dec 2026 ~21:05 CST), locking the three flags left open by Wave 2. Context: Wave 2 complete (master 55eb754 → 6a09feec, PRs #24–#49); since then #50 QA-D15, #51 Plan S CI step, #52 Plan E Stage B, #53 T2-m9 ETag merged. Master at decision time: `6c92176`. Zero open PRs, zero open issues.

## D-M1 — Plan M (Pareto): keep the merged 3-axis rule. CLOSED.
The audit's verbatim 2-axis rule has a genuine dominance bug (walkable stops pruning valid transit legs; equal-transfer journeys dominating each other). Strictly-fewer-transfers + walking as the 3rd axis is the mathematically sound Pareto frontier (PR #42, `f83691ca`). Lock it; the verbatim-rule flag is closed.

## D-L1 — Plan L (Wheelchair, PR #45): keep the build option. CLOSED.
Step-free routing is implemented, tested, and green on master (`cbd6952c`). No reason to delete working accessibility support. #45 stands as built; the build-vs-delete flag is closed.

## D-E1 — Plan E Stage B / D1 (STIDX vs SQLite): Stage B DONE; D1 deferred to RAPTOR (D5). CLOSED as a Stage B item; D1 OPEN, bundled with D5.
PR #52 (`812bfd1`) landed spec-compliant 3-tier interpolation. The live feed having 0 nulls out of 1,035,864 stop_times rows validates the call: future/third-party GTFS feeds are covered without touching the disk index format. Do not churn STIDX vs SQLite until full RAPTOR (D5) actually dictates the index layout.
**Phase A update:** ADR-008 (`ADR-008-raptor-stidx-v5.md`) locks D1 to STIDX v5 flat-binary CSR + pattern grouping and pins the D5 round-based RAPTOR scope, with live-feed baselines measured (467 patterns; STIDX v4 26,649,988 bytes vs projected v5 14,057,062; warm planner median 396ms). D1/D5 remain open for Phases B–C (engine, then v5 writer/reader cutover).

## Plan U (M22, CI trigger gap): FIXED.
Verified live at master `6c92176`: `.github/workflows/ci.yml` had
`branches: [master]` on both `push` and `pull_request` — non-master-base
PRs got no CI. Fixed by removing both branch filters (push and
pull_request now trigger on every ref) and adding `workflow_dispatch`
for manual runs; the per-ref concurrency group bounds duplicate runs.
`atlas-publish.yml` was audited and needed no change (tag trigger +
`workflow_dispatch` already present).

## Plan V (M23, master-plan truth pass): STILL NEEDED — re-commission is Glenn's call.
Verified live at master `6c92176` (read-only status check, not a re-run of the pass): in `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md`, all 17 MP blueprint links (`blueprints/MP-00`–`MP-16.md`) and all 9 DEC links (`decisions/DEC-001`–`DEC-009.md`) point at files that do not exist in the repo; §11 Definition of Done still names `assembleRelease` and `apiCheck`, neither of which is in CI. The earlier Plan V worker's answer was removed by safety classifiers and is not recovered, re-created, or re-delegated here. Whether to commission a fresh truth pass is Glenn's decision.

## Still open (not decided here)
- Big architecture decisions (next wave): D1 (STIDX vs SQLite) bundled with D5 (full RAPTOR), D6 (fares), D10 (traffic).
- Hardware / browser verification: W-04 (Wasm IndexedDB), W-09 (browser E2E), W-01/W-02/W-06 physical device checklists.
