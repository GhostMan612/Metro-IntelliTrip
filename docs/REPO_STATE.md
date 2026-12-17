# Repo state snapshot — Metro IntelliTrip (16 Dec 2026)

Snapshot date: 16 Dec 2026. Reconciled live via `gh` against
`GhostMan612/Metro-IntelliTrip` (Work Order 1 closeout, 16 Dec 2026).
Default branch is **master** (not main). This snapshot names the
verified parent head below; the snapshot commit itself is its child.

## Head

- **master:** `7d24093` — docs(qa): record primary-target Moto G 2025
  (API 36) verification + D15 receipt (#129), on top of `9dc3283` (#128)
  and `961739f` (#126, latest code head prior to WO1). Work Order 1
  (`chore/wo1-hardening-plan-v-decisions`) executes on top of `7d24093`:
  `D-0007` dead UI cleanup, `Security S2` HTTPS/loopback endpoint check,
  `D6` comment/doc scrub, `Gradle G3` 16 KB ELF CI gate, `Git G1/S3/Q6`
  40-char SHA-pinned workflows, clean-room `Plan V` truth pass, `QA D15/Q7`
  schema update, `ATLAS_MAVEN_DISTRIBUTION.md` `0.4.2` update, and full
  15-decision Option-A closeout.
- CI for #129: **success** (runs 48646172423 / 48646231004, all six
  checks green: Build and verify, GTFS validator, Instrumented tests);
  CI for #128: **success** (runs 48642742871 / 48642781344); CI for #126:
  **success** (run 48556658738).

## Open pull requests and issues

- **Zero open PRs, zero open issues.** #117 (R5 half-headway,
  formerly the one open draft) merged as `1bf4c55` on 10 Dec 2026;
  #118–#125 have also merged since the last snapshot.
  (Verified live 10 Dec 2026.)

## Branches and tags

- Remote branches: only **`master`** and **`atlas-maven`** (the
  immutable published Maven repository; separate history by design).
  The #108/#109 head branches were auto-deleted by GitHub on merge.
- `deleteBranchOnMerge` is on; merged head branches are deleted.
- Tags: `archive/android-legacy-2026-11-08`, `atlas-v0.2.0`,
  `atlas-v0.3.0`, `atlas-v0.3.1`, `atlas-v0.3.2`, `atlas-v0.3.3`,
  `atlas-v0.4.0`, `atlas-v0.4.1`, `atlas-v0.4.2`.
- Lightweight GitHub rulesets block branch deletion and force-pushes
  on `master` and `atlas-maven` (enforcing the immutable-release
  contract at the GitHub layer); normal PR merges and fast-forward
  publish pushes are unaffected.

## Atlas SDK publication state

- `atlasVersion=0.4.2` on master; previous release 0.4.1: tag
  `atlas-v0.4.1` → `6638416`. Tag `atlas-v0.4.2` → `71bbcec`
  (8 Dec 2026), `atlas-maven` tip `04db318`.
- **0.4.2 covers #67–#114** on top of 0.4.1: ADR-008 Phase A contract,
  REA auto-copy #68–#81, splash layers 1+2 (#82), closeout docs
  #83–#87, handbooks #88–#94, root files + artifact-chain scaffold
  (#95–#96), T-wave fixes #97–#109, REPO_STATE refreshes
  (#110/#111/#113), D14 glyph pipeline (#106), D15 attestation
  (#114), plus the Plan U CI triggers (#65).
- **Why patch 0.4.2:** public-API diff of `core/` between `6638416`
  and parent head `1ead542` has no removed or changed public
  signatures. Additions are additive (trailing defaults, new types,
  default interface methods); `TransferType` gained STAY_SEATED /
  STAY_SEATED_NOT_ALLOWED with existing entries preserved, and the
  static binary-cache VERSION moved 5 → 6 with legacy readers kept.
- Publication: tag `atlas-v0.4.2` now exists (→ `71bbcec`, `atlas-maven`
  tip `04db318`); per the immutable contract 0.4.0/0.4.1/0.4.2 are not
  republished. Per locked decision **`D-0022`** (Option A, 10 Dec 2026),
  `atlasVersion` stays `0.4.2` during Work Order 1 and the 5 post-`0.4.2`
  strictly-additive/internal `core/` commits (#119, #122, #123, #117,
  #126) will ship bundled with `D5` Phase C in Atlas SDK **`0.5.0`**
  under **Work Order 2**. `docs/ATLAS_MAVEN_DISTRIBUTION.md` examples
  refreshed to `0.4.2`.

## Landed since the previous snapshot (`6638416`, #66)

One line per merged PR, #24–#129 (titles read live via `gh pr view`;
merge SHAs are the squash-merge commits on master unless noted).
PRs #1–#23 predate this reconciliation (Nov 2026).

- #24 `Add validated MBTiles offline basemap support` — `880716d`
  (merge commit, pre-mandate).
- #25 `docs(handbooks): add Transit / GTFS / Multimodal Routing
  10-Pack Masterbook` — `c96fe9d`.
- #26 `docs(knowledge-base): closeout decisions + repo state snapshot
  (2026-12-06)` — `c3340ce`.
- #27 `fix(map): make stale-vehicle dimming real (audit M18)` —
  `67cfc1b`.
- #28 `fix(feed): complete the swap gate — row counts + feed validity
  (audit M21)` — `0f12783`.
- #29 `test(gtfs): synthetic mini_gtfs.zip fixture + offline suite
  (audit M20, partial)` — `92780fc`.
- #30 `fix(gtfs-static): UTF-8 decode + BOM strip in CSV path (audit
  M3)` — `fce9fd8`.
- #31 `fix(gtfs-rt): decode stop_sequence and TripDescriptor
  schedule_relationship (audit M6/M7, closeout C1)` — `56466d7`.
- #32 `fix(mbtiles): integrity + tile-content verification (audit
  M19, PR #24 follow-up)` — `8ae55e1`.
- #33 `fix(gtfs): honour exact_times=1 in planner and departure board
  (Plan K, audit M11)` — `0971c0f`.
- #34 `fix(rt): feed-level TTL + timestamp discipline (audit M8, Plan
  H)` — `c28b7d1`.
- #35 `fix(rt): propagate delays downstream along the trip (audit M9,
  Plan I)` — `86b4895`.
- #36 `fix(time): anchor service-day clock at noon minus 12h (audit
  M1, Plan A)` — `ec7dfcc`.
- #37 `fix(planner): query yesterday's service day in
  planWithRealtime (audit M2, Plan B)` — `fa1b209`.
- #38 `fix(planner): guard frequency expansion before constructing
  times (audit M4, Plan D)` — `6b675c6`.
- #39 `fix(planner): real transfer buffers in earliestConnection
  (audit M10, Plan J)` — `496a25f`.
- #40 `fix(planner): stop fabricating zero-duration legs for null
  stop times (audit M5, Plan E Stage A)` — `48fccf7`.
- #41 `docs: reconcile repo state snapshot to 48fccf7` (Glenn) —
  `b679d85`.
- #42 `fix(planner): Pareto-optimal result selection (audit M13, Plan
  M)` — `f83691c`.
- #43 `release: bump Atlas SDK to 0.4.0` (Glenn) — `12aaeb1`.
- #44 `fix(planner): honest crow-flies walks — transfer safety factor
  + straight-line label + bikes_allowed (audit M14, Plan N)` —
  `c1c383a`.
- #45 `fix(a11y): parse wheelchair_boarding + step-free filter and
  board badge (audit M12, Plan L)` — `cbd6952`.
- #46 `ci: bump checkout and setup-java to v5` (Glenn) — `f26be72`.
- #47 `fix(lifecycle): gate refresh, location, and map glide loop on
  STARTED (audit M15–M17, Plan O)` — `795e69c`.
- #48 `fix(cue): latch the arrival cue to once per journey (audit
  T4-m1, Plan R)` — `4abcad5`.
- #49 `docs: reconcile repo state snapshot to 4abcad5b (Wave 2)` —
  `6a09fee`.
- #50 `feat(qa): canonical QA D15 receipt schema, emitter/validator,
  and CI gate` — `5d865f9`.
- #51 `feat(ci): gtfs-validator gate and RealFeed graceful skip
  (M20/Plan S)` — `a120281`.
- #52 `feat(planner): shared interpolated stop times (Plan E Stage
  B)` — `812bfd1`.
- #53 `feat(gtfs-rt): ETag conditional polling with 304 reaffirmation
  (T2-m9)` — `6c92176`.
- #54 `docs: lock reconciliation calls (D-M1, D-L1, D-E1) +
  REPO_STATE to 6c92176` — `4111fbb`.
- #55 `feat(offline): durable IndexedDB-backed OfflineFileStore on
  wasmJs (W-04/WO-016)` — `3dcc334`.
- #56 `docs(handbooks): place Geospatial/MapLibre/MBTiles masterbook
  v1.2` — `7e49cdd`.
- #57 `docs(handbooks): place Testing & QA masterbook v1.2 +
  REPO_STATE to 7e49cdd` — `93e4d3c`.
- #58 `test(glide): JVM-test the MapCanvas glide-loop lifecycle gate
  (audit M17, Plan O)` — `ea6439f`.
- #59 `QA-M14: rotation/config-change tests + rememberSaveable fixes
  for peek sheets` — `383df0a`.
- #60 `test(cue): ViewModel-level wiring test for the Plan R
  arrival-cue latch (audit T4-m1)` — `04fbf1f`.
- #61 `fix(planner): mirror +1 service date and find cross-date
  transfers (audit M2, Plan B follow-ups)` — `7d7fe53`.
- #62 `feat(web): host offline bootstrap, MapLibre lifecycle
  hardening, Chrome E2E (W-09/WO-015)` — `8fcfc6b` (another agent's
  work, landed mid-run).
- #63 `feat(board): render '~' marker for approximate departure times
  (Plan E)` — `38fced9`.
- #64 `Plan L UI half: step-free toggle, board badge, pathways, alert
  cross-reference, OTP wheelchair flag` — `37c1165`.
- #65 `fix(ci): drop master-only branch filters so all PRs and pushes
  get CI (Plan U)` — `a9086bd`.
- #66 `release: bump Atlas SDK to 0.4.1` — `6638416`.
- #67 `docs+contract: ADR-008 STIDX v5 CSR + RAPTOR scope, live-feed
  baseline, pattern contract (D1/D5 Phase A)` — `9685075`.
- #68 `rea/r12: port GraphHopper reader-gtfs fare rule model (dormant,
  D6 open)` — `78db45c`.
- #69 `rea: progress-gate the arrival cue on the final leg (OsmAnd
  F15, ideas-only)` — `51c62ea`.
- #70 `Add derived LocationState enum (DENIED/DISABLED/ENABLED)` —
  `19e2080`.
- #71 `REA auto-copy: OsmAnd offline lifecycle — delta space check +
  HTTP Range resume (IDEAS-ONLY)` — `b182a60`.
- #72 `REA R7: port GraphHopper foot-model values + rules into
  walk-time computation` — `224694f`.
- #73 `feat(routing): GraphHopper embeddable engine as optional local
  fallback (R8)` — `9b623a9`.
- #74 `feat(board): stale fallback + isStale badge (REA R1,
  OneBusAway)` — `c7b7240`.
- #75 `REA pass 2 steal-list #3: itinerary results list + leg timeline
  (ideas-only)` — `6802954`.
- #76 `feat(board): LCE 3-state grammar in Compose (REA R11,
  Transportr LceAnimator)` — `b580e6c`.
- #77 `fix(gtfs): keep transfer types 4/5 identity + trip ids in
  parser (REA OTP stay-seated)` — `9042e04`.
- #78 `feat(routing): MOTIS/Transitous provider as second online
  fallback (R9)` — `a95c7b0`.
- #79 `REA R2: Duplicate trip-instance collapse (OneBusAway
  ArrivalDedup)` — `ede7c99`.
- #80 `REA R3: Alert active-window filtering (OneBusAway
  planActiveAlerts)` — `28b35ae`.
- #81 `REA R4+R5+R6: OBA polling discipline — nextPollDelayMs,
  RateLimitGate, response-anchored refresh` — `6aa76b8`.
- #82 `feat(splash): custom startup splash — launch theme +
  SplashScreen API (layers 1+2)` — `8061b99`.
- #83 `docs(audits): place 5 Dec 2026 transit/GTFS 10-pack audit +
  tracks 1-5 (NOT RECONCILED)` — `dfcc6e5`.
- #84 `docs(reconciliation): place 8 build specs (landed vs
  still-open)` — `e5e90dd`.
- #85 `docs(reconciliation+rea): place full reconciliation log + REA
  pass 1/2 reports` — `cdc87ee`.
- #86 `docs(splash): place layer-3 launch-composable spec` —
  `7c1b328`.
- #87 `docs(notes): place handbook working notes (transit-gtfs,
  geo-maplibre, qa-master)` — `4918395`.
- #88 `docs(handbooks): place Kotlin & Android complete 10-pack
  masterbook` — `4866075`.
- #89 `docs(handbooks): place Jetpack Compose complete 10-pack
  masterbook` — `74c5a96`.
- #90 `docs(handbooks): place Android Gradle KTS, NDK & 16 KB complete
  10-pack masterbook` — `7b2164f`.
- #91 `docs(handbooks): place Android Security Hardening complete
  10-pack masterbook` — `466a90c`.
- #92 `docs(handbooks): place OSS Licensing, Compliance & SBOM complete
  10-pack masterbook (v1.2)` — `0d75ac0`.
- #93 `docs(handbooks): place Git & GitHub Actions CI-CD complete
  10-pack masterbook (v1.1)` — `2e0b7eb`.
- #94 `docs(handbooks): place Android Graphics Filament, Lottie &
  Compose Canvas complete 10-pack masterbook` — `3ebbc75f`.
- #95 `docs(root): add intent.md, memory.md, soul.md, brain.md` —
  `0ea9eb2`.
- #96 `docs(chain): add artifact-chain scaffold (CHAIN, templates,
  decisions, RSI evals)` — `41fc74c`.
- #97 `fix(test): load debug GTFS feed from test resources, drop dead
  main asset` — `d015aa4`.
- #98 `fix(qa): dedup duplicate suite names in QA receipt emitter` —
  `373c52b`.
- #99 `fix(board): headway pill uses the active frequency window
  (T3-m5)` — `9d8290e`.
- #100 `fix(domain): servicesOn agrees with isActive on an empty feed
  (T1-m9)` — `74dacb4`.
- #101 `fix(gtfs): fail closed on invalid parser input (T1-m4, T1-m7,
  T3-m2)` — `78e2ab2`.
- #102 `fix(map): trimToSpan falls back to a connector on a degenerate
  span (T3-m8)` — `80574f4`.
- #103 `feat(gtfs-rt): decode Alert.cause into the domain alert
  (T2-m5)` — `43801ca`.
- #104 `feat(board): early-arrival status (T2-m2)` — `7dcb438`.
- #105 `feat(rt): log TripUpdate→static-trip match rate per poll
  (T2-m3)` — `c0f357e`.
- #106 `feat(geo): D14 offline glyph pipeline — pinned fontnik + Noto
  Sans fontstack` — `ce9dc5f`.
- #107 `fix(otp): honour request parameters and carry leg geometry
  (T3-m7)` — `63d1802`.
- #108 `fix(scorer): pass real static transfers to transfer
  intelligence (T3-m3)` — `16c8da4`.
- #109 `docs: mark NexTrip + GTFS-Flex reference-only; document
  kotlin-js-store yarn.lock` — `9ce043b`.
- #110 `docs: refresh REPO_STATE to 3ebbc75f + correct Transit
  handbook README (closeout Phase 4)` — `7d38849`.
- #111 `docs: Phase C/D foundation refresh — MEMORY/BRAIN/CHAIN to
  7d38849, REPO_STATE refresh, Geo G6 correction, HANDOFF.md` —
  `f8bd52c`.
- #112 `docs: REPO_STATE touch-up — record #108/#109 merged, head
  7d388497` — **closed UNMERGED** (subsumed by #111, not a merge).
- #113 `docs: rename 4-file foundation to fleet lowercase pattern` —
  `341c084`.
- #114 `qa: D15 attestation receipt for master 341c084` — `1ead542`.
- #115 `release: bump Atlas SDK to 0.4.2` — `71bbcec`.
- #116 `docs: write the MP-05 planner blueprint (RAPTOR over STIDX v5)`
  — `661653f`.
- #117 `feat(routing): R5 half-headway frequency boarding, wired as
  RAPTOR average-case mode` — `1bf4c55`.
- #118 `docs(rea): distill REA pass 3 — R5/gtfs-lib/Navitia into specs
  + repo state` — `62fd7be`.
- #119 `feat(routing): round-based RAPTOR engine (D5 Phase B)` —
  `29efec6`.
- #120 `Revert "feat(splash): custom startup splash — launch theme +
  SplashScreen API (layers 1+2) (#82)"` — `16e2124`.
- #121 `ci(geo): add D14 glyph fontstack gate to CI` — `20fc9f9`.
- #122 `test(live): opt-in Transitous + GTFS-RT capture tests and
  OQ-1/OQ-5 verification` — `2489add`.
- #123 `feat(offline): durable IndexedDB PlatformFileStore on wasmJs
  + host wiring (W-04)` — `09d7c2d`.
- #124 `docs: reconcile stale claims (Plan O badge, ADR-008 status,
  W-09/W-04 scope, step-free UI, D15 ledger)` — `0e2e735`.
- #125 `docs: record first physical-device run (BLU B160V, 20/20
  instrumented)` — `31dd989`.
- #126 `fix(routing): close RAPTOR parity gaps and add live-feed OD
  parity corpus (MP-05)` — `961739f`.
- #127 `docs: refresh REPO_STATE to master 961739f` — `f9cccce`.
- #128 `docs: refresh 4-file foundation + MP-05/HANDOFF and add QA D15
  receipt for 961739f` — `9dc3283`.
- #129 `docs(qa): record primary-target Moto G 2025 (API 36) verification
  + D15 receipt` — `7d24093`.

## Decision ledger (all 15 Option-A calls locked 10 Dec 2026; full record in `artifact-chain/decisions/DECISIONS.md` `D-0008..D-0022`)

- **D5 + D1 + T3-m1 (RAPTOR Phase C `STIDX v5` + cutover, `D-0009`) — LOCKED, QUEUED FOR WORK ORDER 2.**
  ADR-008 (#67) locks STIDX v5 flat-binary CSR + pattern grouping and
  round-based RAPTOR scope. Phase B (`RaptorPlanner` internal #119, R5
  half-headway #117, parity gates + 10-pair live Metro Transit OD corpus
  #126 — 10/10 exact earliest-arrival match, warm median 130 ms vs
  298 ms) is complete on `master`. Option A is locked: build Phase C
  (`STIDX v5` CSR) and cut over `AtlasHost.kt` to `RaptorPlanner`
  (retaining `StaticNetworkPlanner` fallback 1 cycle; solves `T3-m1` >2
  transfers) → bundle into Atlas SDK **`0.5.0`** (`D-0022`) in **Work
  Order 2** (NOT started in Work Order 1).
  Spec: `docs/reconciliation/specs/raptor-lite-mp05.md`; blueprint:
  `docs/blueprints/MP-05-planner.md`.
- **D6 GTFS-Fares v2 (`D-0010`) — CLOSED / DEFERRED (Option A).** Live
  Metro Transit feed ships zero fare files today; #68 dormant `FareRule`
  model stands with no fare engine built until the feed ships `fare_*.txt`.
  Stale `"fare-aware"` OTP claims scrubbed in `HybridRoutingProvider.kt`,
  `docs/ADR/007-routing-core.md`, and `docs/OTP_DEPLOYMENT.md` in WO1.
- **D10 Traffic / MnDOT (`D-0012`) — PARKED / DEFERRED (Option A).**
  Stay weather-only (NWS alerts + RainViewer radar) for transit v1.
- **D9 Polyline6 + Douglas-Peucker / T3-m4 / T4-m10 (`D-0011`) — PARKED / DEFERRED (Option A).**
  Keep stride shape decimation + 200 ms straight-line glide lerp.
- **D-0007 Dead `departuresOpen` UI toggle (`D-0013`) — CLOSED (Option A, WO1).**
  Dead `departuresOpen` state, unused `onToggleDepartures` parameter, and
  unreachable `NearbyDeparturesSheet` removed in WO1 (`Explore` /
  `MapFeatureSheet` own active departure surfaces).
- **Splash / Layer 3 (`D-0014`) — PARKED / DEFERRED (Option A).**
  Keep stock Android launch (`#82` reverted in `#120`) until a real brand
  asset is supplied (`docs/splash/layer-3-spec.md`).
- **T4-m11 2-stops-remaining alert (`D-0015`) — PARKED / DEFERRED (Option A).**
  Keep 100 m progress-gated & latched distance arrival cue (#48/#69).
- **Gradle G3 16 KB ELF CI gate (`D-0016`) — CLOSED (Option A, WO1).**
  Zero-dependency Python stdlib gate (`scripts/qa/check_16kb_elf.py` +
  unit tests) wired into `.github/workflows/ci.yml`, failing closed if
  any packaged 64-bit (`arm64-v8a` / `x86_64`) `PT_LOAD` segment has
  `p_align < 16384`.
- **Git G1 / Security S3 / QA Q6 / T5-m1 (`D-0017`) — CLOSED (Option A, WO1).**
  Every GitHub Action `uses:` in `.github/workflows/ci.yml` and
  `.github/workflows/atlas-publish.yml` pinned to live-resolved 40-char
  commit SHAs with `# vX.Y.Z` comments.
- **Security S2 HTTPS/loopback build check (`D-0018`) — CLOSED (Option A, WO1).**
  `app/build.gradle.kts` OTP/MOTIS endpoint `require()` tightened to
  `https://` or exact loopback `http://127.0.0.1`, matching
  `app/src/main/res/xml/network_security_config.xml`.
- **OSS O2 SBOM / CI license gate (`D-0019`) — PARKED / DEFERRED (Option A).**
  Permissive-only dependency posture retained (no CI SBOM gate).
- **Gradle G1 / G4 Version catalog & flavors (`D-0020`) — PARKED / DEFERRED (Option A).**
  Keep inline dependency pins and single free `com.intellitrip` edition.
- **Atlas SDK release posture (`D-0022`) — LOCKED, QUEUED FOR WORK ORDER 2 (Option A).**
  Hold `atlasVersion=0.4.2` during Work Order 1 (do not re-publish `0.4.2`);
  bundle the 5 post-`0.4.2` strictly-additive/internal `core/` commits with
  `D5` Phase C into Atlas SDK **`0.5.0`** in Work Order 2.
- **D4 180 s feed TTL + ETag on RT polls** — SETTLED BY
  IMPLEMENTATION. 120 s per-update TTL kept (#34, Plan H — matches
  `MAX_PREDICTION_AGE_SECONDS` / board 120 s; the book's 180 s not
  adopted); ETag conditional polling with 304 reaffirmation landed
  (#53, T2-m9). Device proof of the gate behaviour outstanding.
- **D14 glyph pipeline** — LANDED (#106, 8 Dec 2026): pinned fontnik
  (`tools/glyphs/package.json` + lockfile), `tools/glyphs/
  build-glyphs.sh`, Noto Sans Regular + Bold `.pbf` ranges 0–1023
  shipped in `app/src/main/assets/glyphs/`, spec at
  `docs/geo-glyph-pipeline.md`; the CI glyph fontstack gate landed in
  #121.
- **D2/D3/D7/D8 — CLOSED by merged work.** D2 decode `stop_sequence`
  and join by it: yes, #31. D3 downstream delay propagation vs
  strict per-stop matching: the book's `is_live` rule adopted for
  propagated rows (#35). D7 #24 MBTiles: merged (#24 + hardening
  #32). D8 synthetic `mini_gtfs.zip` + gtfs-validator: landed (#29,
  #51).
- **Wave 2 decisions locked (D-M1 / D-L1 / D-E1, #54).** Plan M: the
  merged 3-axis Pareto rule stands. Plan L: the built step-free
  implementation stands (#45 + UI half #64). Plan E Stage B closed
  via #52. Record: `docs/decisions/reconciliation-calls-2026-12-06.md`.
- **QA D15 / Q7 (`D-0021`) — CLOSED (Option A, WO1).** Canonical v1.2
  schema at `docs/qa/SCHEMA.md` now locks per-run
  `docs/qa/runs/<date>_<short-sha>.json` for physical-device receipts
  as well (no separate `device_results.json`) and documents the 24-hour
  flake quarantine SLA. Latest committed receipt `2026-12-10_9dc3283.json`
  (status `pass`, local trigger, 97 suites, 892 tests, 0 failed, 0
  skipped, commit `9dc3283`, PR #128 + primary-target Moto G 2025 API 36
  20/20 instrumented & cold-launch smoke attestation). Previous receipts
  `2026-12-10_961739f.json` and `2026-12-08_341c084.json` are preserved.
- **Plan U — complete (#65).** CI branch filters removed: `push`
  and `pull_request` trigger on every ref (plus `workflow_dispatch`).
- **Plan V (M23 master-plan truth pass, `D-0008`) — CLOSED (Option A, WO1).**
  Explicitly re-commissioned as a fresh clean-room truth pass derived
  strictly from live repo files at `7d24093`: dead `MP-00..MP-16` and
  `DEC-001..DEC-009` links resolved cleanly (`MP-05-planner.md` linked;
  unplaced overlay files annotated without broken links; decisions
  mapped to live ADRs/`DECISIONS.md`/`REPO_STATE.md`), and §11 DoD
  aligned strictly with real `.github/workflows/ci.yml` gates.
- **Masterbook closeout (Glenn, 6 Dec 2026)** —
  `docs/decisions/masterbook-closeout-2026-12-06.md`. Buildout CLOSED
  6 Dec 2026: 60 sets across 13 repos, zero book-sized Matrix gaps
  left. Merge authority: Glenn's standing auto-merge order (7 Dec
  2026 ~17:17 CST) — all green PRs authorized for auto-merge +
  auto-prune (CI green on the PR head AND MERGEABLE/CLEAN, drafts
  marked ready first, squash-merge, prune only after confirming the
  merge; red stays open).
- TS MCP D12, Godot D11, Federal D11, Flutter D1/C9 recorded in full
  in the closeout doc; not repo-specific here.

## Program status

- Masterbook buildout: the 6 Dec 2026 closeout (60 sets, 13 repos)
  was superseded 8 Dec 2026 — 7 more books were placed and merged
  (#88–#94), 10 PDFs now on master. The "CLOSED" line below is the
  historical 6 Dec record, not the current state.
- Phases 00–09 closed; see `docs/blueprints/PHASE-09-sdk-extraction.md`
  and `docs/audits/2026-11-10-closure-audit.md` for carried-forward items.
- Closeout Phases 1–4 done: audit + specs placed (#83–#84),
  reconciliation log + REA reports (#85), splash layer-3 spec (#86),
  handbook working notes (#87), handbooks #88–#94, root files (#95),
  artifact-chain scaffold (#96), REPO_STATE refreshes (#110/#111/#113),
  REA pass-3 distill (#118), RAPTOR Phase B (#119), REPO_STATE refreshes
  (#127/#128/#129), and Work Order 1 decision closeout (this PR). Phase 5
  is the closeout log update (workspace file, not a repo PR).
- Glenn leads code builds from here.
- Binary cache format is **v6** (`Transfer.fromTripKey`/`toTripKey`
  in v6, #77; pathways/levels in v5, #64; `wheelchairBoarding` in
  v4, #45; `bikesAllowed` in v3, #44; v1/v2 caches still read).
- Splash: layers 1+2 REVERTED (#120, 10 Dec 2026 — Glenn's
  full-revert order; the #82 launch theme + SplashScreen API are
  off master). Layer 3 remains spec-only
  (`docs/splash/layer-3-spec.md` — animated launch composable,
  Lottie JSON preferred, ≤200 KB, 1–2 s). No splash code on master;
  the cold-start eyeball is moot unless the layers return.
- GGUF / on-device AI: **not applicable.** Verified live: this repo
  uses no on-device AI and no GGUF/LLM — code search for `gguf` /
  `llama` returns docs-only mentions (intent.md, handbooks README,
  reconciliation log, handbook notes). The canonical shared GGUF
  store (Documents/.Sovereign_GGUFs) needs nothing here; nothing to
  re-point, nothing to build.
- Specs inventory (`docs/reconciliation/specs/`, 9 files):
  `ci-trigger-gap-plan-u.md` (landed #65),
  `ci-mini-gtfs-validator.md` (landed #51),
  `stidx005-null-interpolation-stage-b.md` (landed #52),
  `raptor-lite-mp05.md` (D5-gated; R5 frequency evidence added, pass 3),
  `gtfs-fares-v2.md` (D6-gated; gtfs-lib finding added, pass 3),
  `traffic-mndot.md` (D10-gated),
  `disruption-model-navitia.md` (spec-only, ideas-only, pass 3),
  `device-verification-checklists.md` (device-only),
  `local-clone-resync.md` (laptop step).
- Handbooks inventory (`docs/handbooks/`, 10 PDFs + README): Transit
  / GTFS / Multimodal Routing 10-pack; Geospatial/MapLibre/MBTiles
  v1.2; Testing & QA v1.2; Kotlin & Android; Jetpack Compose;
  Android Gradle KTS, NDK & 16 KB; Android Security Hardening; Git &
  GitHub Actions CI-CD v1.1; OSS Licensing, Compliance & SBOM v1.2;
  Android Graphics Filament, Lottie & Compose Canvas (#94).
- REA inventory (`docs/rea/`): pass-1 report + 3 app notes
  (onebusaway, opentripplanner, transportr); pass-2 report + 12 app
  notes; pass-3 report + 3 detail files (r5, gtfs-lib, navitia).
  Verdicts, pass 3: R5 MIT reusable-logic-only (engine ideas-only);
  gtfs-lib BSD-2 do-not-adopt-for-v2 (Fares-v1 parse/validate only);
  Navitia AGPL-3.0 ideas-only (disruption model + stay-in). 14 copy
  PRs #68–#81 merged; R5 half-headway ported + wired as
  `averageCaseFrequencyBoarding` (#117, default false), RAPTOR
  engine landed (#119), parity closed (#126).
  Transitous coverage VERIFIED (config): Twin Cities GTFS + GTFS-RT
  in Transitous (`feeds/us-mn.json`, static
  `f-9zv-twin~cities~minnesota` + RT `f-twin~cities~minnesota~rt`
  via Transitland Atlas, matching the Metro Transit feed/version) —
  caveats: aggregation, not a direct URL; volunteer best-effort
  ("prefer the dedicated provider for critical use cases"); the
  "non-commercial open-source apps only" usage line UNVERIFIED
  (search-sourced only). Left spec-only: R12 fare engine (fresh build
  per spec — gtfs-lib supplies no Fares-v2 evaluator), F16 speed-scaled
  arrival radius (calibration decision), TRACKING visual state,
  durable partial-byte persistence, StopDetailBody LCE wiring,
  GraphHopper real-engine test, itinerary follow-ups
  (fares/CO₂, per-leg map focus, earlier/later paging,
  gallery shape, intermediate stops, occupancy — the step-free
  toggle UI shipped in #64), OBA hide/read
  persistence + alert dialog UI. Live verification closed in #122
  (`2489add`, 9 Dec 2026 addendum in `docs/rea/rea-pass-3-2026-12-08.md`):
  (a) live MOTIS/Transitous routed query against
  `https://api.transitous.org/api/v6/plan` returned HTTP 200 with 5
  mapped journeys (`Green`, `agencyId=0`, `51409` → `56009`; near-now
  probe returned 5 scheduled-only journeys, `liveAnnotated=0`); (b)
  read-only Metro Transit GTFS-RT capture (`svc.metrotransit.org/mtgtfs/*.pb`)
  verified `PortableFeedDecoder == JvmFeedDecoder` across all 3 feeds
  (`tripupdates.pb`, `vehiclepositions.pb`, `alerts.pb`), 706 distinct
  TripUpdates (0 duplicates / OQ-6, 392 entity timestamps / M8, 706
  `start_date`, 0 `start_time` with `hasFrequenciesTxt=false` / OQ-5,
  662 `SCHEDULED` / 44 `CANCELED`), 27,376 StopTimeUpdates (100%
  `stop_sequence`, 23,263 with both time+delay, 2,393 `SKIPPED`, 1,720
  `NO_DATA`), 703/706 (99.58%) static `trip_id` match (3 unmatched:
  `918985`, `919058`, `920722`), 652 vehicles, and 72 alerts (1 live
  `ACCESSIBILITY_ISSUE`); OQ-1 CI Wasm browser test scope verified
  (5 modules in run `48439910738`, expanded to 6 modules in #123).
- Device verification: W-04 store seam done (#55) + production-host
  proof (#62) + wasmJs durable IndexedDB `PlatformFileStore` (#123);
  **two physical-device runs recorded:** (1) BLU B160V, Android 14 /
  API 34, `:app:connectedDebugAndroidTest` 20/20 passed on master
  `0e2e735`, launch smoke clean (#125, 9 Dec 2026); (2) **primary-target
  Motorola Moto G (2025)** (`moto g - 2025`, Android 16 / API 36,
  `arm64-v8a`), `:app:connectedDebugAndroidTest` **20/20 passed** in
  28.23 s (`AtlasHostInstrumentedTest` 8, `RiderSurfaceInstrumentedTest`
  6, `RotationStateInstrumentedTest` 6) + cold-launch smoke clean
  (`Status: ok`, `LaunchState: COLD`, `TotalTime: 4262 ms`, zero
  `AndroidRuntime:E` crashes) on master `9dc3283` (10 Dec 2026,
  receipt `2026-12-10_9dc3283.json`).
  W-01/W-02/W-06 checklists partially evidenced by these runs (see
  `docs/reconciliation/specs/device-verification-checklists.md`);
  still manual: backgrounding/GPS/glide, stale dimming, offline
  MBTiles restart, circulator, TalkBack, audible cue, ride-along,
  street walk, DST clock. Splash cold-start eyeball moot — layers
  reverted (#120).
- Laptop work: substantial work exists on Glenn's local laptop;
  merging it back needs an overseen process — PRs from rebased
  branches only, CI green on the head AND MERGEABLE/CLEAN,
  squash-merge, prune after confirming. No direct pushes to master,
  no merging diverged branches without rebase + green CI. No laptop
  branch is pushed to the remote.
- `kotlin-js-store/yarn.lock`: **KEPT (verified 16 Dec 2026).**
  Byte-identical (`134,644` B, SHA-256
  `5e29a6e4a7cd82b9e4384d367da0c3df957b0a0a519b3e8e0752bdd3dc7d8f87`)
  to `build/js/yarn.lock`; Kotlin Multiplatform's `YarnRootExtension`
  defaults `lockFileDirectory` to `<rootDir>/kotlin-js-store` and wires
  the root `kotlinRestoreYarnLock` task into `kotlinNpmInstall` for
  reproducible `wasmJsBrowserTest` (Karma/webpack) runs.
- Local clone: Glenn's local laptop clone (`c:\Metro IntelliTrip` +
  secondary worktree `C:\Metro IntelliTrip-routing`) resynced cleanly
  onto `origin/master` (9–10 Dec 2026). Local-git work in the VM clone
  remains stopped by an execution-risk flag (the VM clone is not used
  for builds, diffs, or pushes).

## Laptop-crew handoff queue

- **Queued for Work Order 2:** `D5 + D1 + T3-m1` Phase C (`STIDX v5`
  CSR writer/reader + `AtlasHost.kt` `RaptorPlanner` cutover, retaining
  `StaticNetworkPlanner` fallback 1 cycle) → Atlas SDK **`0.5.0`**
  bump & publish (`D-0009`, `D-0022`).
- **Closed in Work Order 1:** Plan V clean-room truth pass (`D-0008`),
  D6 deferred + 3 stale `"fare-aware"` claims scrubbed (`D-0010`),
  `D-0007` dead `departuresOpen`/`NearbyDeparturesSheet` removed
  (`D-0013`), Gradle G3 16 KB ELF CI gate (`D-0016`), Git G1/S3/Q6
  40-char SHA-pinned workflows (`D-0017`), Security S2 HTTPS/loopback
  endpoint build check (`D-0018`), QA D15/Q7 schema & 24h quarantine
  SLA (`D-0021`), `ATLAS_MAVEN_DISTRIBUTION.md` `0.4.2` refresh, and
  `kotlin-js-store/yarn.lock` Gradle verification.
- **Parked / Deferred (Option A locked 10 Dec 2026):** `D9` stride +
  straight-line lerp (`D-0011`), `D10` weather-only (`D-0012`), Splash
  stock launch until real brand asset exists (`D-0014`), `T4-m11` 100 m
  progress-gated arrival cue (`D-0015`), `OSS O2` SBOM/license gate
  (`D-0019`), `Gradle G1/G4` version catalog & flavors (`D-0020`).
- **Remaining manual device checklists:** W-01/W-02/W-06 interactive
  items (20/20 instrumented + cold-launch smoke passed on BLU B160V
  API 34 in #125 and primary-target Motorola Moto G 2025 API 36 in #129;
  splash eyeball moot after #120 revert).
- **Previously closed laptop-crew items:** D14 CI-gate half (#121),
  MOTIS/Transitous live routed query + Metro Transit GTFS-RT live
  capture + OQ-1/OQ-5 (#122), W-04 wasmJs durable IndexedDB store
  (#123), QA D15 receipts (`2026-12-10_961739f.json` #128,
  `2026-12-10_9dc3283.json` #129), local-clone re-sync, foundation
  refresh (#128/#129).
