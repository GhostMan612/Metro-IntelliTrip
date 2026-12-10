# Brain — Metro-IntelliTrip

The knowledge index. How to use this repo's knowledge, and where the
work that is still open lives.

## How to use it

1. **Read `docs/REPO_STATE.md` first** — the single true-state file:
   current master head, merged PRs, open decisions, device list.
2. **Read `brain.md` (this file)** — the map of where everything lives.
3. **Read `intent.md`, `memory.md`, `soul.md`** — what the repo is
   for, where it has been, how it behaves.
4. **Then the handbooks** (`docs/handbooks/README.md`) for the rules
   of each domain, and the specs/audits/REA reports below for the
   evidence behind them.
5. **Then `artifact-chain/CHAIN.md`** — the status board: what is
   open, who owns it, and the five rungs.

## Handbooks (10 books + README)

- `docs/handbooks/README.md` — the index; each entry records the
  book, its fit against this repo's code (verified, not the book's
  claims), the corrections the audit lens found, and Glenn's open
  decisions. **Transit entry corrected in the closeout:** C1/C2/C10/
  C11 now record their fixes (#31/#35/#36/#37/#40/#52/#30).
- `docs/handbooks/transit_gtfs_multimodal_routing_complete_masterbook_8_pg2x.pdf`
  — Transit, GTFS / GTFS-RT & Offline Multimodal Routing, 10 packs.
- `docs/handbooks/geospatial_maplibre_mbtiles_complete_10pack_masterbook_v1.2.pdf`
  — Geospatial, MapLibre & MBTiles, v1.2.
- `docs/handbooks/testing_qa_master_complete_10pack_masterbook_v1.2.pdf`
  — Testing & QA Master, v1.2.
- `docs/handbooks/kotlin_android_complete_10pack_masterbook.pdf`
  — Kotlin & Android, 10-pack (#88).
- `docs/handbooks/jetpack_compose_complete_10pack_masterbook.pdf`
  — Jetpack Compose, 10-pack (#89).
- `docs/handbooks/android_gradle_kts_ndk_16kb_complete_10pack_masterbook.pdf`
  — Android Gradle KTS, NDK & 16 KB, 10-pack (#90).
- `docs/handbooks/android_security_hardening_complete_10pack_masterbook.pdf`
  — Android Security Hardening, 10-pack (#91).
- `docs/handbooks/oss_licensing_compliance_sbom_complete_10pack_masterbook_v1.2.pdf`
  — Open-Source Licensing, Commercial Compliance & SBOM, v1.2 (#92).
- `docs/handbooks/git_github_actions_cicd_complete_10pack_masterbook_v1.1.pdf`
  — Git & GitHub Actions CI-CD, v1.1 (#93).
- `docs/handbooks/android_graphics_filament_lottie_canvas_complete_10pack_masterbook.pdf`
  — Android Graphics: Filament, Lottie & Compose Canvas, 10-pack (#94).
- Working notes (the raw material the README entries were distilled
  from): `docs/notes/` — transit-gtfs, geo-maplibre, qa-master.

## Specs (build instructions for the laptop crew)

`docs/reconciliation/specs/` — one file per open item, each with a
one-line status header (landed vs still-open):

- `raptor-lite-mp05.md` — full RAPTOR, needs D5 + MP-05 blueprint.
  R5 frequency evidence added (REA pass 3): half-headway for
  itineraries recommended, Monte Carlo reserved for accessibility.
- `gtfs-fares-v2.md` — fares, needs D6 + live-feed fare check.
  gtfs-lib finding added (REA pass 3): no Fares-v2 evaluator exists
  in gtfs-lib; the engine must be written fresh per this spec.
- `disruption-model-navitia.md` — disruption model, spec-only,
  ideas-only (REA pass 3, Navitia AGPL-3.0): three periods, Effect
  taxonomy, stay_in connection type, schedule-rewriting cancellations.
- `traffic-mndot.md` — traffic, needs D10 + MnDOT API research.
- `stidx005-null-interpolation-stage-b.md` — LANDED in #52.
- `ci-mini-gtfs-validator.md` — LANDED in #51.
- `ci-trigger-gap-plan-u.md` — LANDED in #65.
- `device-verification-checklists.md` — device legs W-04/W-01/W-02/W-06.
- `local-clone-resync.md` — local-clone re-sync (Glenn/laptop step).

## Audit reports

- `docs/audits/transit-gtfs-10pack-audit-2026-12-05.md` — consolidated
  audit, verdict NOT RECONCILED (0 blockers, 23 MAJOR / 42 MINOR),
  plans A–V, decisions D1–D10.
- `docs/audits/track-1…5.md` — the five track reports behind it.
- `docs/audits/2026-11-10-closure-audit.md` — the earlier closure
  audit (untouched by the closeout).

## REA reports (reuse evidence)

- `docs/rea/rea-pass-1-2026-12-07.md` + `docs/rea/pass-1/` —
  OneBusAway, OpenTripPlanner, Transportr (ideas + permissive code).
- `docs/rea/rea-pass-2-2026-12-07.md` + `docs/rea/pass-2/` — 12 apps
  (incl. MOTIS, Öffi, Organic Maps, OsmAnd, GraphHopper, Digitransit,
  Transit, Citymapper, Metro Transit official). Guardrails: permissive
  code only with attribution; GPL/AGPL clean-room spec only;
  decompiled proprietary code never pasted anywhere — these `.md`
  reports are clean; no decompiled source was pushed.
- `docs/rea/rea-pass-3-2026-12-08.md` + `docs/rea/pass-3/` — R5
  (MIT, reusable-logic-only; half-headway boarding merged in #117),
  Conveyal gtfs-lib (BSD-2, do-not-adopt-for-v2), Navitia (AGPL-3.0,
  ideas-only). Transitous live routed query + live Metro Transit
  GTFS-RT capture (`PortableFeedDecoder == JvmFeedDecoder` PASS, OQ-1 /
  OQ-5 verified) executed 9 Dec 2026 and appended in #122 (`2489add`).
  Disruption spec added:
  `docs/reconciliation/specs/disruption-model-navitia.md`.
- Auto-copy result: 14/14 merged (PRs #68–#81); what stayed
  spec-only is listed in `docs/reconciliation/RECONCILIATION.md`
  (REA auto-copy section).

## Decision logs

- `docs/decisions/reconciliation-calls-2026-12-06.md` — D-M1/D-L1/D-E1
  locked, Plan U fixed, Plan V still needed.
- `docs/decisions/masterbook-closeout-2026-12-06.md` — the masterbook
  closeout decisions (QA D15, Geo D14, and the rest).
- `docs/decisions/ADR-008-raptor-stidx-v5.md` — D1/D5 Phase A scope.
- `artifact-chain/decisions/DECISIONS.md` — the chain's append-only
  log; mirrors the above by link, does not duplicate them.

## Reconciliation log

- `docs/reconciliation/RECONCILIATION.md` — the full run log (6–7 Dec
  2026): baseline, Waves 1–3, specs, REA auto-copy, splash, and the
  closeout itself. The workspace original carries the closeout record;
  this in-repo copy is the log as placed.

## Splash

- `docs/splash/layer-3-spec.md` — layer-3 animated launch composable
  (spec-only; asset design is a laptop-crew task). Layers 1+2 (#82)
  were reverted in #120 (`16e2124`) per Glenn's full-revert order; no
  splash code is currently on `master`.

## Laptop-crew handoff (Phase 5 — the queue)

1. **RAPTOR Phase C (STIDX v5 + cutover)** — Phase B engine (#119),
   R5 half-headway mode (#117), and parity gates + live-feed OD corpus
   (#126) are complete (`internal`). Phase C STIDX v5 + app-default
   cutover await Glenn's D5 sign-off (`docs/blueprints/MP-05-planner.md`).
2. **D6 fares** — feed has no fare files today; check the feed, then
   the call. Spec in-repo.
3. **D10 traffic** — MnDOT research, then the call. Spec in-repo.
4. **Device legs W-01/W-02/W-06 (manual)** — W-04 wasmJs durability is
   done (#55/#62/#123), and 20/20 instrumented + launch smoke runs are
   recorded on BLU B160V API 34 (#125) and primary-target Motorola Moto
   G (2025) API 36 (`9dc3283`, receipt `2026-12-10_9dc3283.json`);
   interactive device checklists remain manual (splash cold-start
   eyeball moot after #120). Checklists in-repo; results per QA D15.
5. **Laptop-work merge** — overseen rebased-PR process ONLY (no
   laptop branch pushed; local clone + secondary worktree resynced onto
   `origin/master` 9–10 Dec 2026). No direct pushes to `master`, no
   merging diverged branches without rebase + green CI.
6. **Layer-3 splash asset design** — Lottie JSON preferred, ≤200 KB,
   from the existing arrow mark (spec-only; #82 layers 1+2 reverted in
   #120).
7. **Dead departures toggle** — product call (flagged in #59).
8. **Plan V — still BLOCKED.** No output to push; re-commission is
   Glenn's call. Do not re-run it from the VM.
9. **D14 CI-gate half — DONE (#121, `20fc9f9`).** Workflow gate live in
   `.github/workflows/ci.yml`; VM half (script + fontstack) landed in
   #106. Spec: `docs/geo-glyph-pipeline.md`.
