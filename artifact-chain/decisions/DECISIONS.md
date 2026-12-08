# Decision log

Append-only. New entries go at the end, in `D-####` order. Never edit,
reorder, or delete an existing entry — correct one by appending a new
entry that references it. Format and rules: `decisions/README.md`.
Template: `decisions/decision-template.md`.

This log mirrors the repo's decision records by link; it does not
duplicate them. Full text lives in `docs/decisions/`; entries here
record the chain-visible decision and where the evidence is.

## D-0001 — 2026-12-06 — Glenn

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, D-M1
- **Question:** Plan M (Pareto): keep the merged 3-axis rule, or adopt the audit's verbatim 2-axis rule?
- **Previous decision:** None — first decision.
- **New decision:** Keep the merged 3-axis rule (arrival + strictly-fewer-transfers + walking). CLOSED.
- **Reason:** The verbatim 2-axis rule has a genuine dominance bug (walkable stops pruning valid transit legs; equal-transfer journeys dominating each other). PR #42 (`f83691ca`) stands.
- **Supersedes:** none.

## D-0002 — 2026-12-06 — Glenn

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, D-L1
- **Question:** Plan L (Wheelchair, PR #45): keep the built step-free implementation, or delete it?
- **Previous decision:** None — first decision.
- **New decision:** Keep the build option. CLOSED.
- **Reason:** Step-free routing is implemented, tested, and green on master (`cbd6952c`). No reason to delete working accessibility support. #45 stands as built.
- **Supersedes:** none.

## D-0003 — 2026-12-06 — Glenn

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, D-E1
- **Question:** Plan E Stage B / D1 (STIDX vs SQLite): churn the index now, or defer?
- **Previous decision:** None — first decision.
- **New decision:** Stage B DONE (PR #52, `812bfd1`); D1 deferred to RAPTOR (D5). CLOSED as a Stage B item; D1 OPEN, bundled with D5.
- **Reason:** The live feed has 0 nulls out of 1,035,864 stop_times rows — the call is validated without touching the disk index format. Do not churn STIDX vs SQLite until full RAPTOR (D5) dictates the layout. Phase A update: ADR-008 locks D1 to STIDX v5 flat-binary CSR + pattern grouping.
- **Supersedes:** none.

## D-0004 — 2026-12-07 — Glenn (open)

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, Still open; `docs/reconciliation/specs/raptor-lite-mp05.md`
- **Question:** D5 — full RAPTOR vs hybrid?
- **Previous decision:** None — open.
- **New decision:** OPEN. ADR-008 locks Phase A scope only; Phase B (engine) + Phase C (v5 cutover) need the D5 call + the MP-05 blueprint.
- **Reason:** A spec pack cannot decide; it can only present.
- **Supersedes:** none.

## D-0005 — 2026-12-07 — Glenn (open)

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, Still open; `docs/reconciliation/specs/gtfs-fares-v2.md`
- **Question:** D6 — GTFS-Fares v2 integer-cent fares, or stay fare-URL-only?
- **Previous decision:** None — open.
- **New decision:** OPEN. The live feed ships no fare files today; build nothing until the feed check + the call.
- **Reason:** A spec pack cannot decide; it can only present.
- **Supersedes:** none.

## D-0006 — 2026-12-07 — Glenn (open)

- **Artifact / gate:** `docs/decisions/reconciliation-calls-2026-12-06.md`, Still open; `docs/reconciliation/specs/traffic-mndot.md`
- **Question:** D10 — traffic (MnDOT API): build, or keep weather-only?
- **Previous decision:** None — open.
- **New decision:** OPEN. MnDOT API research first, then the call.
- **Reason:** A spec pack cannot decide; it can only present.
- **Supersedes:** none.

## D-0007 — 2026-12-07 — Closeout (open, product call)

- **Artifact / gate:** PR #59 body; `BRAIN.md` handoff list
- **Question:** Dead departures toggle — `departuresOpen` has no reachable UI trigger. Wire it, or remove it?
- **Previous decision:** None — open.
- **New decision:** OPEN. Needs a product decision, not a code fix.
- **Reason:** Flagged in PR #59, not fixed there; the toggle's fate is a product call.
- **Supersedes:** none.
