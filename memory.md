# Memory — Metro-IntelliTrip

Where this repo has been. Every claim here is verified against live
master or the reconciliation log (`docs/reconciliation/RECONCILIATION.md`);
anything unverifiable is labeled as such. Refreshed 10 Dec 2026.

## Where it stands

- **Master head:** `9dc3283` (PR #128, 10 Dec 2026; latest code head
  `961739f`, PR #126). Zero open PRs, zero open issues.
- **Default branch is `master`** (not main). Atlas SDK `0.4.2`
  (`atlasVersion=0.4.2` in `gradle.properties`, tag `atlas-v0.4.2` →
  `71bbcec`, `atlas-maven` tip `04db318`); binary cache format v6.
- **Repo:** GhostMan612/Metro-IntelliTrip, public Kotlin, live Metro
  Transit trip planner, Minneapolis.

## How it got here (Dec 2026)

- **5 Dec 2026 — audit.** Transit/GTFS 10-pack adversarial audit:
  verdict **NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR**,
  plans A–V, decisions D1–D10. In-repo now at `docs/audits/`.
- **6 Dec 2026 — Waves 1–3.** All audit fixes merged (PRs #24–#49,
  then #50–#67): MBTiles basemap + hardening, CSV BOM, stale-vehicle
  dimming, swap gate, mini-GTFS fixture, stop_sequence + schedule
  relationship (C1), feed TTL, delay propagation (C2), noon anchor
  (C10), yesterday service day, frequency guard, transfer buffers,
  null stop times Stage A, Pareto selection, honest walks, wheelchair
  step-free path, lifecycle gate, arrival-cue latch, QA D15 receipts,
  gtfs-validator CI gate, Plan E Stage B interpolation, ETag polling,
  decision log, IndexedDB store (W-04), Geo + QA handbooks, glide-loop
  JVM test, QA-M14 rotation tests, Plan R wiring test, Plan B
  follow-ups, W-09 web host, Plan E `~` marker, Plan L UI half,
  Plan U CI triggers, Atlas 0.4.1, ADR-008 STIDX v5 + RAPTOR scope.
- **7 Dec 2026 — REA auto-copy, 14/14 merged** (PRs #68–#81):
  GraphHopper fare model (dormant), arrival-gate progress, LocationState
  enum, offline lifecycle, foot-model values, GraphHopper engine
  fallback, stale fallback + badge, itinerary list, LCE grammar,
  stay-seated parser, MOTIS provider, duplicate-collapse, alert
  filtering, OBA polling discipline. Left spec-only: fare engine,
  Phase B boarding semantics, F16 radius calibration, and the rest
  listed in `docs/rea/rea-pass-2-2026-12-07.md` §8.
- **7 Dec 2026 — splash** (PR #82, **reverted 10 Dec 2026 in PR #120**):
  layers 1+2 (launch theme + SplashScreen API) were reverted per Glenn's
  full-revert order (`16e2124`); no splash code is on `master`. Layer 3
  (animated launch composable) remains spec-only at
  `docs/splash/layer-3-spec.md`; no logo exists, none invented.
- **7–8 Dec 2026 — closeout** (PRs #83–#87, #95–#96, #110): audit, specs, reconciliation
  log + REA reports, splash spec, research notes placed in-repo; the
  four root files (this set); the artifact chain
  (`artifact-chain/`); REPO_STATE refresh + Transit README corrections (#110).
- **8 Dec 2026 — handbook placements + exhaustion run.** All 7 Codex Brain sets placed and merged (PRs #88–#94): Kotlin, Compose, Gradle, Security, OSS v1.2, Git/CI v1.1, Graphics. Audit-diff sweep built and merged P1–P13 (PRs #97–#109): debug asset → test resources, QA emitter dedup, D14 glyph pipeline (generation succeeded on the VM; 8 PBFs shipped), servicesOn agreement, parser strictness, trimToSpan connector, headway active window, early-arrival badge, match-rate logging, OTP request params, scorer real transfers, Alert.cause, docs honesty.
- **8–10 Dec 2026 — 0.4.2 release, RAPTOR Phase B + parity, live captures, W-04, device runs** (PRs #111, #113–#128): 4-file lowercase rename (#113), QA D15 receipt for `341c084` (#114), Atlas SDK `0.4.2` bump + `atlas-v0.4.2` publish (#115), MP-05 planner blueprint (#116), REA pass-3 distill (#118), RAPTOR Phase B engine (#119) + R5 half-headway average-case mode (#117) + parity gaps closed & 10-pair live Metro Transit OD corpus (#126 — internal, 10/10 exact earliest-arrival match, warm median 130 ms vs 298 ms), splash revert (#120), D14 CI glyph fontstack gate (#121), live Transitous routed query + live Metro Transit GTFS-RT capture & OQ-1/OQ-5 verification (#122), W-04 durable IndexedDB `PlatformFileStore` on wasmJs + CI browser test (#123), doc contradiction cleanup (#124), BLU B160V Android 14 / API 34 `20/20` instrumented run (#125), `REPO_STATE` refresh (#127), foundation refresh + QA D15 receipt `2026-12-10_961739f.json` (#128), and primary-target Motorola Moto G (2025) Android 16 / API 36 `20/20` instrumented + cold-launch smoke run (`2026-12-10_9dc3283.json`, 97 suites / 892 tests).

## Decisions locked

- **D-M1 — Plan M Pareto: keep the merged 3-axis rule.** The
  verbatim 2-axis rule has a genuine dominance bug. PR #42 stands.
  (Glenn, 6 Dec ~21:05 CST; PR #54.)
- **D-L1 — Plan L wheelchair: keep the build option.** Step-free
  routing implemented, tested, green. (Glenn, 6 Dec ~21:05 CST;
  PR #54.)
- **D-E1 — Plan E Stage B / D1: Stage B DONE; D1 deferred to RAPTOR
  (D5).** PR #52 landed; 0 nulls / 1,035,864 live stop_times rows
  validates not churning STIDX vs SQLite until RAPTOR dictates the
  layout. (Glenn, 6 Dec ~21:05 CST; PR #54.)
- **Plan U (M22): FIXED.** CI branch filters removed (PR #65).
- **Plan S CI step: LANDED** (PR #51). **Plan E Stage B: LANDED**
  (PR #52).
- Full record: `docs/decisions/reconciliation-calls-2026-12-06.md`
  and `docs/decisions/masterbook-closeout-2026-12-06.md`.

## Decisions still open (Glenn's calls, not guessed)

- **D5 — RAPTOR Phase C (STIDX v5) + app-default cutover.** Direction
  locked by ADR-008; Phase B engine (`RaptorPlanner`, internal, #119),
  R5 half-headway mode (#117), and full parity gates + 10-pair live
  Metro Transit OD corpus (#126) are complete. Phase C (STIDX v5) and
  switching `AtlasHost.kt` off `StaticNetworkPlanner` await Glenn's D5
  sign-off. Spec: `docs/reconciliation/specs/raptor-lite-mp05.md`;
  blueprint: `docs/blueprints/MP-05-planner.md`.
- **D6 — GTFS-Fares v2.** Feed ships no fare files today; build
  nothing until the feed check + the call. Spec:
  `docs/reconciliation/specs/gtfs-fares-v2.md`.
- **D10 — traffic (MnDOT).** Research first, then the call. Spec:
  `docs/reconciliation/specs/traffic-mndot.md`.
- **D1 — STIDX vs SQLite.** Bundled with D5 per D-E1.
- **Product call — dead departures toggle.** `departuresOpen` has no
  reachable UI trigger (flagged in PR #59). Needs a product decision,
  not a code fix.
- **Layer-3 splash asset design.** Lottie JSON (preferred) or animated
  WebP, ≤200 KB, built from the existing arrow mark. Spec:
  `docs/splash/layer-3-spec.md`.

## Blocked items and why

- **Plan V (M23 master-plan truth pass) — BLOCKED.** The worker's
  answer was removed by safety classifiers (6 Dec 2026 ~09:01 CST).
  Do NOT re-delegate, rephrase, re-create, or answer it from
  knowledge. Do not go looking for its branch/PR. Re-commission is
  Glenn's call. Status at last live check (master `6c92176`): all 17
  MP links + all 9 DEC links in the master plan point at nonexistent
  files; §11 DoD still names `assembleRelease`/`apiCheck`, neither
  in CI.
- **Phase 1 docs work — RESOLVED by this closeout.** The first Phase 1
  worker's answer was removed by safety classifiers (7 Dec 2026
  ~04:26Z); Glenn re-commissioned the docs work fresh on 7 Dec
  ~23:34 CST. This closeout IS that re-commission — written fresh
  from verified live state, not recovered.

## Laptop work (Glenn, 7 Dec ~17:41 CST)

Substantial work exists on Glenn's laptop for this repo; merging it
back needs an overseen process. Laptop work merges ONLY as PRs from
rebased branches, green CI + MERGEABLE/CLEAN, squash-merge, prune
after confirming. No direct pushes to `master`, no merging diverged
branches without rebase + green CI. Remote check 7 Dec ~17:42 CST:
**no laptop branch is pushed** — remote branches are `master` and
`atlas-maven` plus short-lived VM placement/build branches as they
come and go.

## Device-only verification (never claimable from the VM)

W-04 durable wasmJs storage is done (#55, #62, #123). Physical-device
instrumented + launch smoke runs recorded on BLU B160V Android 14 /
API 34 (#125, 20/20 on `0e2e735`) and primary-target Motorola Moto G
(2025) Android 16 / API 36 (10 Dec 2026, 20/20 in 28.23 s + cold-launch
smoke clean `TotalTime: 4262 ms` on `9dc3283`, receipt
`2026-12-10_9dc3283.json`).
Remaining manual checklists: W-01/W-02/W-06 interactive checks
(backgrounding/GPS/glide, stale dimming, offline MBTiles restart,
circulator, TalkBack, audible cue, ride-along, street walk, DST clock);
splash cold-start eyeball is moot after #120 reverted #82.
Checklists: `docs/reconciliation/specs/device-verification-checklists.md`;
results per QA D15 at `docs/qa/runs/<date>_<sha>.json`.
