# Handoff — Metro-IntelliTrip laptop crew

What the VM cannot do, and what the laptop crew needs to do. Written
8 Dec 2026 (exhaustion run). Every item names why the VM stops here,
what the next step is, and where its spec lives. Nothing here is
guessed — decisions are Glenn's, device work needs a device, workflow
work needs Glenn's browser or a workflow-scope token.

## 1. RAPTOR Phase B — needs Glenn's D5 call + MP-05 blueprint
- **Why the VM stops:** D5 is undecided. ADR-008 locks Phase A scope
  only (STIDX v5 flat-binary CSR + pattern grouping, round-based
  RAPTOR). Building Phase B would settle D5 inside a PR.
- **Next step:** get the D5 call, then build from
  `docs/reconciliation/specs/raptor-lite-mp05.md` (Plans J/M/N are
  merged; Phase B boarding semantics — stay-seated boarding, type-5
  veto, block-derived edges — are the design).
- **Spec:** `docs/reconciliation/specs/raptor-lite-mp05.md`,
  `docs/decisions/ADR-008-raptor-stidx-v5.md`.

## 2. D6 fares — needs Glenn's D6 call
- **Why the VM stops:** undecided, and the live feed ships no fare
  files today — an implementation would have nothing to map.
- **Next step:** check the live feed for fare files, then the call.
  The R12 fare *rule model* is ported dormant (#68); the fare
  *engine* still needs Conveyal gtfs-lib.
- **Spec:** `docs/reconciliation/specs/gtfs-fares-v2.md`.

## 3. D10 traffic (MnDOT) — needs Glenn's D10 call
- **Why the VM stops:** undecided; MnDOT API research first.
- **Next step:** research the MnDOT API, then the call.
- **Spec:** `docs/reconciliation/specs/traffic-mndot.md`.

## 4. Device / browser legs — need a device
- **Why the VM stops:** no Android SDK/JDK on this VM, no device.
  Nothing here is claimable from the VM.
- **Next step:** run the checklists and file QA D15 receipts at
  `docs/qa/runs/<date>_<sha>.json`: W-04 production-host proof,
  W-01/W-02/W-06 physical device checklists, splash cold-start
  eyeball (light + dark, Moto G), Plan O glide-loop device proof,
  Plan R audible/vibration proof.
- **Spec:** `docs/reconciliation/specs/device-verification-checklists.md`.

## 5. Laptop-work merge — overseen process only
- **Why the VM stops:** substantial work exists on Glenn's laptop;
  it has never been pushed. Merging diverged local work needs the
  overseen process, not a VM guess.
- **Next step:** re-check remote branches (last check 7 Dec ~17:42
  CST showed no laptop branch pushed), then merge ONLY as PRs from
  rebased branches: green CI + MERGEABLE/CLEAN, squash-merge, prune
  after confirming. No direct pushes to `master`.
- **Spec:** `docs/reconciliation/specs/local-clone-resync.md`.

## 6. Layer-3 splash asset — needs a designed asset
- **Why the VM stops:** no animation asset exists and none may be
  invented. Layers 1+2 are live (#82); layer 3 waits on design.
- **Next step:** design a Lottie JSON (preferred, ≤200 KB, 1–2 s) or
  animated WebP from the existing arrow mark; add the dependency only
  when the asset exists; device eyeball gate on Moto G.
- **Spec:** `docs/splash/layer-3-spec.md`.

## 7. Dead departures toggle — product call (Glenn)
- **Why the VM stops:** `departuresOpen` has no reachable UI trigger
  (flagged in #59). Wiring it or removing it is a product decision.
- **Next step:** Glenn decides; then build or delete accordingly.

## 8. Plan V (M23 master-plan truth pass) — BLOCKED
- **Why the VM stops:** the worker's answer was removed by safety
  classifiers (6 Dec 2026). Do NOT re-delegate, rephrase, re-create,
  or answer it from knowledge. Do not go looking for its branch/PR.
- **Next step:** re-commission is Glenn's call.
- **Known state:** all 17 MP links + all 9 DEC links in
  `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md` point at
  nonexistent files; §11 DoD names `assembleRelease`/`apiCheck`,
  neither in CI. (Last live check, master `6c92176`.)

## 9. D14 CI-gate half — needs a workflow edit
- **Why the VM stops:** the GitHub token on this VM cannot touch
  `.github/workflows/*`. The VM half (pinned fontnik 0.7.7, Noto
  Sans fontstack, 8 PBFs) landed in #106.
- **Next step:** add the gate to `ci.yml` (Pack 9 §4 check fails if
  `app/src/main/assets/glyphs/` contains only `.keep` stubs or is
  missing any of the 8 expected `.pbf` files). Glenn's browser or a
  workflow-scope token.
- **Spec:** `docs/geo-glyph-pipeline.md` (CI-gate section).

## 10. QA D15 receipts — process note, not a build
- No fresh *committed* receipt is owed: CI emits a receipt per run
  as a build artifact, never auto-committed (`docs/qa/SCHEMA.md`,
  `ci.yml:58–68`). The committed baseline
  `docs/qa/runs/2026-12-07_8edc247.json` is historical evidence; do
  not rewrite it. The emitter double-listing bug is fixed (#98); the
  next receipt from CI will not double-list.

## 11. Spec-only audit items (from the 5 Dec audit diff)
- **T3-m1 (>2 transfers):** planner caps at 2; supporting 3 is a
  search restructure, rejecting is an API change. Glenn's call. The
  UI requests 2 today, so the silent cap is unreachable.
- **T3-m4 (shapes, D9):** shapes decision not made; shape-following
  animation also open. No build without D9.
- **T4-m10 (shape-following animation):** optional larger work;
  straight-line lerp is the current interpolation.
- **T4-m11 (2-stops-remaining alert):** needs a product call +
  device proof. Cue today is distance-only (100 m).
- **T5-m1 (SHA-pin actions):** supply-chain hardening, Glenn's call.
- **T1-m1 (STIDX time dimension):** deferred to RAPTOR (D5).
- **T1-m8 (off-device build / `.db.gz` shipping):** architecture
  divergence, not a bug. No build proposed.
- **OQ-1 (CI runs wasmJs/Karma tests?):** **VERIFIED (9 Dec 2026, CI run `48439910738`).** `test jvmTest` executes JVM/Android unit tasks only (143 actionable tasks, no Karma); `.github/workflows/ci.yml:53-56` runs a dedicated `Wasm browser tests` step (`CHROME_BIN=/usr/bin/google-chrome`) executing `wasmJsBrowserTest` across the 5 browser-tested modules (`atlas-offline`, `atlas-map-web`, `atlas-gtfs-realtime`, `atlas-web-spike`, `atlas-routing`; 91 actionable tasks). **OQ-5 (frequency TripUpdates `start_time`?):** **VERIFIED (9 Dec 2026 live capture).** Live Metro Transit `gtfs.zip` has no `frequencies.txt` (`hasFrequenciesTxt=false`) and `tripupdates.pb` carried `0/706` `start_time` values (`GtfsRealtimeLiveCaptureTest`; details in `docs/rea/rea-pass-3-2026-12-08.md`), so the `±60 s` frequency run-start strictness never over-rejects live Metro Transit updates.

## Notes
- The audit-diff sweep's "stale-spec" note on
  `docs/reconciliation/specs/ci-trigger-gap-plan-u.md` was wrong:
  the file already carries a `LANDED in PR #65` status header (the
  closeout placed it that way). Do not "fix" it.
- The 8 Dec exhaustion run built and merged P1–P13 (PRs #97–#109)
  and placed all 7 handbooks (#88–#94). Its diff is at
  `~/workspace/metro-intellitrip-docs/audit-diff-phase-b-2026-12-08.md`
  (workspace only).
