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

- **Artifact / gate:** PR #59 body; `brain.md` handoff list
- **Question:** Dead departures toggle — `departuresOpen` has no reachable UI trigger. Wire it, or remove it?
- **Previous decision:** None — open.
- **New decision:** OPEN. Needs a product decision, not a code fix.
- **Reason:** Flagged in PR #59, not fixed there; the toggle's fate is a product call.
- **Supersedes:** none.

## D-0008 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md` (Plan V / M23); Work Order 1
- **Question:** Re-commission Plan V (master-plan truth pass), add an archive banner, or leave BLOCKED?
- **Previous decision:** BLOCKED (6 Dec 2026).
- **New decision:** Option A LOCKED — re-commission Plan V as a fresh clean-room truth pass derived strictly from live repository files at `7d24093`. CLOSED in Work Order 1.
- **Reason:** Fixes dead `MP-00..MP-16` / `DEC-001..DEC-009` links and aligns §11 DoD with real CI gates without referencing deleted worker output.
- **Supersedes:** none.

## D-0009 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/decisions/ADR-008-raptor-stidx-v5.md`; `docs/blueprints/MP-05-planner.md`; D5 / D1 / T3-m1
- **Question:** Authorize RAPTOR Phase C (`STIDX v5` CSR) + `AtlasHost.kt` cutover off `StaticNetworkPlanner`?
- **Previous decision:** OPEN (`D-0004`).
- **New decision:** Option A LOCKED — build Phase C (`STIDX v5` CSR, −47% disk) + cut over `AtlasHost.kt` to `RaptorPlanner` (retaining `StaticNetworkPlanner` fallback for 1 cycle; solves `T3-m1` >2 transfers). QUEUED for Work Order 2.
- **Reason:** Phase B parity (10/10 live Metro Transit OD pairs exact earliest-arrival match) and warm latency (−56%, 130 ms vs 298 ms) are proven on `master` (#126).
- **Supersedes:** `D-0004`.

## D-0010 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/reconciliation/specs/gtfs-fares-v2.md`; D6
- **Question:** Build GTFS-Fares v2 engine now or keep deferred and scrub stale "fare-aware" claims?
- **Previous decision:** OPEN (`D-0005`).
- **New decision:** Option A LOCKED — keep GTFS-Fares v2 DEFERRED until live Metro Transit GTFS ships `fare_*.txt`, and scrub the 3 stale `"fare-aware"` OTP claims (`HybridRoutingProvider.kt`, `docs/ADR/007-routing-core.md`, `docs/OTP_DEPLOYMENT.md`). CLOSED / DEFERRED in Work Order 1.
- **Reason:** Live feed ships zero fare files today; building a parser/evaluator now would be dead code.
- **Supersedes:** `D-0005`.

## D-0011 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/REPO_STATE.md` (D9, T3-m4, T4-m10)
- **Question:** Adopt Polyline6 + Douglas-Peucker shape simplification (and shape-following vehicle animation) or keep stride decimation + straight-line glide lerp?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — keep stride decimation + 200 ms straight-line glide lerp. PARKED / DEFERRED.
- **Reason:** Zero observed regression on Moto G (2025); avoids binary cache v7 churn.
- **Supersedes:** none.

## D-0012 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/reconciliation/specs/traffic-mndot.md`; D10
- **Question:** Commission MnDOT live traffic integration or stay weather-only?
- **Previous decision:** OPEN (`D-0006`).
- **New decision:** Option A LOCKED — stay weather-only (NWS alerts + RainViewer radar) for transit v1. PARKED / DEFERRED.
- **Reason:** Highway speed segments add external API/key maintenance without improving transit routing.
- **Supersedes:** `D-0006`.

## D-0013 — 2026-12-10 — Glenn

- **Artifact / gate:** `app/src/main/java/com/intellitrip/MainActivity.kt`; `D-0007`
- **Question:** Wire dead `departuresOpen` / `NearbyDeparturesSheet` toggle or remove it?
- **Previous decision:** OPEN (`D-0007`).
- **New decision:** Option A LOCKED — remove dead `departuresOpen` state, unused `onToggleDepartures` parameter, and unreachable `NearbyDeparturesSheet`. CLOSED in Work Order 1.
- **Reason:** `onToggleDepartures` had no UI caller; removing dead state keeps navigation and rotation state honest.
- **Supersedes:** `D-0007`.

## D-0014 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/splash/layer-3-spec.md`; PR #86 / #120
- **Question:** Commission custom Layer-3 splash asset or keep stock Android launch?
- **Previous decision:** Layers 1+2 reverted (#120); Layer 3 spec-only.
- **New decision:** Option A LOCKED — keep stock Android system launch until a real brand asset is supplied. PARKED / DEFERRED.
- **Reason:** No logo/Lottie asset exists and none is invented.
- **Supersedes:** none.

## D-0015 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/reconciliation/HANDOFF.md` (`T4-m11`)
- **Question:** Add a 2-stops-remaining alert or keep the 100 m progress-gated & latched distance arrival cue?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — keep the 100 m progress-gated & latched arrival cue (#48/#69). PARKED / DEFERRED.
- **Reason:** Works offline with GPS alone without requiring live stop-sequence tracking.
- **Supersedes:** none.

## D-0016 — 2026-12-10 — Glenn

- **Artifact / gate:** `.github/workflows/ci.yml`; `scripts/qa/check_16kb_elf.py`; Gradle G3
- **Question:** Add a 16 KB ELF page-size alignment gate in CI for packaged 64-bit `.so` libraries?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — add a zero-dependency Python 3 stdlib 16 KB ELF gate (`scripts/qa/check_16kb_elf.py`) to `ci.yml` failing closed on any 64-bit `PT_LOAD` `p_align < 16384`. CLOSED in Work Order 1.
- **Reason:** Enforces Android 15+/16 Google Play 16 KB page-size compliance across native dependencies (e.g. MapLibre JNI).
- **Supersedes:** none.

## D-0017 — 2026-12-10 — Glenn

- **Artifact / gate:** `.github/workflows/ci.yml`; `.github/workflows/atlas-publish.yml`; Git G1 / Security S3 / QA Q6 / T5-m1
- **Question:** Pin GitHub Actions to 40-char commit SHAs or stay major-tag-pinned?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — pin every `uses:` in `ci.yml` and `atlas-publish.yml` to live-resolved 40-char commit SHAs with `# vX.Y.Z` comments. CLOSED in Work Order 1.
- **Reason:** Low-risk supply-chain hardening with zero workflow behavior regression.
- **Supersedes:** none.

## D-0018 — 2026-12-10 — Glenn

- **Artifact / gate:** `app/build.gradle.kts`; `app/src/main/res/xml/network_security_config.xml`; Security S2
- **Question:** Tighten OTP/MOTIS Gradle endpoint validation to HTTPS-only (+ loopback `127.0.0.1`) or rely solely on runtime network security config?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — enforce `https://` or exact loopback `http://127.0.0.1` at Gradle build time in `app/build.gradle.kts`, matching `network_security_config.xml`. CLOSED in Work Order 1.
- **Reason:** Fails closed at build time instead of deferring cleartext rejection to runtime.
- **Supersedes:** none.

## D-0019 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/handbooks/README.md` (OSS O2)
- **Question:** Add CycloneDX/SPDX SBOM + fail-closed CI license gate or keep permissive-only manual posture?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — defer CI SBOM/license gate; retain verified permissive-only dependency posture (Apache-2.0/MIT/BSD). PARKED / DEFERRED.
- **Reason:** All current dependencies are verified permissive with no copyleft deps in `app/` or `core/`.
- **Supersedes:** none.

## D-0020 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/handbooks/README.md` (Gradle G1 / G4)
- **Question:** Adopt `gradle/libs.versions.toml` version catalog (`G1`) and dual-edition flavors (`G4`)?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — defer both; keep inline version pins and single free `com.intellitrip` edition. PARKED / DEFERRED.
- **Reason:** Avoids build-script churn with no multi-flavor product need.
- **Supersedes:** none.

## D-0021 — 2026-12-10 — Glenn

- **Artifact / gate:** `docs/qa/SCHEMA.md`; QA D15 follow-on / Q7
- **Question:** Keep per-run `docs/qa/runs/<date>_<sha>.json` for physical-device runs (vs single `device_results.json`) and codify the 24-hour flake quarantine SLA?
- **Previous decision:** OPEN.
- **New decision:** Option A LOCKED — lock per-run `docs/qa/runs/<date>_<sha>.json` for physical-device receipts and document the 24-hour flake quarantine SLA in `docs/qa/SCHEMA.md`. CLOSED in Work Order 1.
- **Reason:** Avoids merge conflicts across PR branches while enforcing timely flake triage.
- **Supersedes:** none.

## D-0022 — 2026-12-10 — Glenn

- **Artifact / gate:** `gradle.properties`; `docs/ATLAS_MAVEN_DISTRIBUTION.md`; Atlas SDK release
- **Question:** Publish `0.4.3` immediately for the 5 post-`0.4.2` `core/` commits or bundle with `D5` Phase C into `0.5.0`?
- **Previous decision:** `atlas-v0.4.2` published (`71bbcec` → `atlas-maven` `04db318`).
- **New decision:** Option A LOCKED — hold `atlasVersion=0.4.2` during Work Order 1 and bundle post-`0.4.2` `core/` additions with `D5` Phase C into Atlas SDK **`0.5.0`** in **Work Order 2**.
- **Reason:** Avoids an extra consumer version bump immediately ahead of the `STIDX v5` + `RaptorPlanner` cutover.
- **Supersedes:** none.
