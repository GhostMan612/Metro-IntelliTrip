# Repo state snapshot — Metro IntelliTrip (6 Dec 2026)

Snapshot date: 6 Dec 2026. Reconciled live via `gh` against
`GhostMan612/Metro-IntelliTrip` (deep reconciliation, 6 Dec 2026).
Default branch is **master** (not main). This snapshot names the
verified parent head below; the snapshot commit itself is its child.

## Head

- **master:** `6638416` — release: bump Atlas SDK to 0.4.1 and
  record Wave 2 decisions + Plan U (#66), on top of `a9086bd`
  (Plan U, #65). This snapshot update is carried by the D1/D5
  Phase A change.
- CI for #66: **success** (all jobs green; publish run 47825965926
  green, `atlas-maven` tip `008099b`).

## Open pull requests and issues

- **None.** Zero open pull requests and zero open issues at
  snapshot time.
- PRs #24 (MBTiles offline basemap) and #25 (handbook masterbook)
  merged 2026-12-06; audit fixes #35–#40 (M9, M1, M2, M4, M10, M5),
  #42 (M13), #44 (M14), #45 (M12), #47 (M15–M17) and #48 (T4-m1)
  merged the same day. QA D15 receipts landed in #50. Decision-log
  #54 locked D-M1/D-L1/D-E1; handbook placements #56 (Geo/MapLibre
  v1.2) and this PR (Testing & QA v1.2) merged 2026-12-06.

## Branches and tags

- Remote branches: only **`master`** and **`atlas-maven`** (the
  immutable published Maven repository; separate history by design).
- `deleteBranchOnMerge` is on; merged head branches are deleted.
  No stale remote branches remain.
- Tags (local == remote): `archive/android-legacy-2026-11-08`,
  `atlas-v0.2.0`, `atlas-v0.3.0`, `atlas-v0.3.1`, `atlas-v0.3.2`,
  `atlas-v0.3.3`, `atlas-v0.4.0`.
- Local branches: `master` only. Two worktrees, both clean at `812bfd1`
  (the pre-#53 head, per Glenn 6 Dec 2026 ~21:05 CST). No stashes. Lightweight GitHub
  rulesets block branch deletion and force-pushes on `master`
  and `atlas-maven` (enforcing the immutable-release contract
  at the GitHub layer); normal PR merges and fast-forward
  publish pushes are unaffected.

## Atlas SDK publication state

- `atlasVersion=0.4.1` on master (this bump, patch); previous release
  0.4.0: tag `atlas-v0.4.0` → `12aaeb1`, `atlas-maven` tip
  `eebd4ec` published from `12aaeb1`.
- **0.4.1 published on tag:** merging this bump and pushing tag
  `atlas-v0.4.1` triggers `atlas-publish.yml`, after which
  `atlas-maven` contains `com.intellitrip.atlas` 0.4.1 — covering
  #45–#64 (Plan L wheelchair + UI half, Plan O lifecycle, Plan E
  Stage B interpolation, T2-m9 ETag polling, W-04 IndexedDB store,
  W-09 web host/lifecycle) and Plan U (#65), all missing from
  0.4.0. Per the immutable contract, 0.4.0 and 0.3.3 are not
  republished.
- **Why patch 0.4.1:** public-API diff of `core/` between `12aaeb1`
  and the parent head `a9086bd` is strictly additive — no removed
  or changed public signatures (new `interpolateStopTimes` engine,
  conditional-fetch result + default interface method, trailing-
  default fields `stepFree`/`wheelchairBoarding`/`effect`, new
  `Pathway`/`Level`/`AlertEffect` types). Binary-compatible per
  the release rule.
- **Why 0.4.0 was minor:** the `55eb754`→`12aaeb1` diff contained
  one binary signature change (#36 replaced the public
  `GtfsServiceTime.instantOn(...): Instant?` extension with a
  domain member returning `Instant`), so 0.4.0 was a minor bump.

## Landed since the previous snapshot (`55eb754`)

- PR #31 resolved the Transit/GTFS C1 catch: GTFS-RT
  `stop_sequence` is now plumbed through both decoders and the
  realtime model, and both `DepartureRealtime` and the planner
  join stop-time updates sequence-first, failing closed when
  sequence data is present but unmatched.
- MBTiles offline basemap (#24) plus hardening (#32); CSV BOM
  handling (#30), synthetic mini-GTFS fixture (#29), feed TTL
  timestamps (#34), downstream delay propagation (#35, M9),
  noon-anchored service-day clock (#36, M1), yesterday service-day
  planning (#37, M2), frequency-expansion guard (#38, M4),
  transfer buffers (#39, M10), null stop-time legs (#40, M5),
  Pareto-optimal selection (#42, M13), honest crow-flies walks
  (#44, M14 — 1.4x transfer safety factor, straight-line label,
  `bikes_allowed`), wheelchair step-free path (#45, M12),
  lifecycle gate (#47, M15–M17), arrival-cue latch (#48, T4-m1),
  QA D15 receipts (#50), gtfs-validator CI gate (#51, M20),
  Plan E Stage B 3-tier stop-time interpolation (#52),
  ETag conditional polling with 304 reaffirmation (#53, T2-m9),
  decision-log locking D-M1/D-L1/D-E1 (#54), Geospatial/MapLibre/
  MBTiles masterbook v1.2 placed (#56), Testing & QA masterbook
  v1.2 placed (#57), IndexedDB-backed OfflineFileStore (#55, W-04),
  web host bootstrap + MapLibre lifecycle + Chrome E2E (#62, W-09),
  Plan U CI triggers (#65), Atlas 0.4.1 bump (this PR).
  Binary cache format is v4 (`bikes_allowed` in v3,
  `wheelchair_boarding` in v4).

## Key open decisions

- **Masterbook closeout (Glenn, 6 Dec 2026)** —
  `docs/decisions/masterbook-closeout-2026-12-06.md`. Still open:
  - **QA D15 — complete.** Canonical v1.2 schema at `docs/qa/SCHEMA.md`;
    committed receipts in `docs/qa/runs/` (one JSON per run,
    `<date>_<short-sha>.json`); stdlib emitter/validator at
    `scripts/qa/emit_qa_run.py`; CI validates committed receipts and
    uploads a fresh `qa-run-receipt` artifact per run (never
    auto-commits to `master`).
  - **M20 / Plan S — complete.** MobilityData gtfs-validator 9.0.1
    (pinned JAR + SHA-256) gates `mini_gtfs.zip` at zero
    unallowlisted ERRORs in CI (`scripts/qa/gtfs_validator_gate.py`,
    allowlist currently empty — the one genuine fixture error was
    fixed in the generator); the live feed is advisory-only
    (step-summary counts, `gtfs-validator-reports` artifact).
    `RealFeed*` tests skip via JUnit assumption only on
    fetch/transport failure; bytes-arrived decode/assertion
    failures still fail.
  - **Plan E Stage B — complete.** One shared pure interpolator
    (`interpolateStopTimes` in atlas-domain) fills interior null
    stop times in service-day seconds via shape-distance →
    Haversine → uniform-index tiers, used identically by
    `StaticNetworkPlanner` and the departure board (interpolated
    rows stay marked approximate on the board; realtime still
    annotates over the interpolated schedule). Leading/trailing
    and backwards gaps stay null and skip with a reason. Tier 1
    needs `shape_dist_traveled`, which the disk stop-time index
    does not store, so index-backed paths resolve through
    Tiers 2–3.
  - **T2-m9 — complete.** GTFS-RT polls are conditional: per-URL
    `ETag`/`If-None-Match` with 304 snapshot reaffirmation (no
    re-decode, freshness refreshed), additive `fetchConditional`
    default on `GtfsRealtimeFetcher` (0.4.x-compatible; no
    signature break), JVM `HttpURLConnection` + wasmJs browser
    bridge implementations (CORS-hidden ETag degrades to
    unconditional polling). See `docs/OFFLINE_MODEL.md`.
  - **W-04 / WO-016 (OfflineFileStore) — complete at the store seam.**
    The sync common contract is unchanged (0.4.1-safe): the wasmJs
    actual is an IndexedDB write-through cache (native `Uint8Array`
    payloads, writes resolve on transaction completion) hydrated by
    `open()` and flushed by `awaitDurableWrites()`, with quota
    mapping, corruption fail-closed, and memory-only degradation.
    Proof: `OfflineFileStoreWasmTest` in real Chrome headless
    (`wasmJsBrowserTest`, local + CI). Host wiring landed with
    W-09 (#62, below).
  - **W-09 / WO-015 (+ W-03 browser proof) — substantially complete.**
    The web host now bootstraps the durable store at startup
    (`open()` hydration, manifest persisted + flushed after feed
    activation, quota failures surfaced as status — never a startup
    crash). `WebMapRenderer` lifecycle is hardened: pre-load updates
    queue and replay, post-dispose updates no-op, `destroy()` is
    single-guarded/idempotent (state clears even if JS removal
    throws), and remount works. Browser proof in real ChromeHeadless
    (local + CI, feeding D15 receipts): Wasm static GTFS decode of
    `mini_gtfs.zip`, portable GTFS-RT decode of known bytes, host
    bootstrap reload durability, and renderer lifecycle — the last
    against an explicit MapLibre JS stub at the GL boundary (the
    vendored lib is not on atlas-map-web's test classpath), while a
    probe confirms this Chrome creates real WebGL contexts.
    Remaining: real MapLibre GL rendering/Chromium eye-check and
    production-host basemap rendering (W-09 remainder).
  - **D1 + D5 Phase A — complete.** ADR-008
    (`docs/decisions/ADR-008-raptor-stidx-v5.md`) locks STIDX v5
    flat-binary CSR + pattern grouping (SQLite rejected: no
    zero-dep WasmJs story, async vs sync seam, row-store vs
    columnar scans) and pins round-based RAPTOR scope (caps and
    `journeyCutoff` removed, closed-form frequency in all rounds,
    #42 Pareto preserved, realtime post-pass annotation via an
    injectable time-accessor seam, ADR-007 hybrid intact). Live-feed
    baseline measured on the #51 skip guardrail: 467 patterns,
    STIDX v4 26,649,988 bytes vs projected v5 14,057,062, warm
    planner median 396ms / p95 868ms over the 10-pair corpus.
    Additive internal `PatternTable` contract landed with zero
    behavior change; engine (Phase B) and v5 cutover (Phase C)
    remain open.
  - **Wave 2 decisions locked (D-M1 / D-L1 / D-E1).** Plan M: the
    merged 3-axis Pareto rule stands (arrival + strictly-fewer-
    transfers + walking) — audit flag closed. Plan L: the built
    step-free implementation stands (#45 + UI half #64) —
    build-vs-delete flag closed. Plan E Stage B closed via #52;
    D1 (STIDX vs SQLite) deferred until D5 full RAPTOR dictates
    the index layout. Record:
    `docs/decisions/reconciliation-calls-2026-12-06.md`.
  - **Plan U — complete (#65).** CI branch filters removed: `push`
    and `pull_request` trigger on every ref (plus
    `workflow_dispatch`), so non-master-base PRs get CI. The
    decision-doc Plan U section is updated accordingly.
  - **Geo D14:** pin the glyph builder to an exact version in
    `package.json`. No `package.json` in this repo (builder lives
    elsewhere); not actionable here.
  - C1 (above) is resolved and implemented.
  - TS MCP D12, Godot D11, Federal D11, Flutter D1/C9 recorded in
    full in the closeout doc; not repo-specific here.

## Program status

- Masterbook buildout **CLOSED** 6 Dec 2026: 60 sets across 13 repos, zero
  book-sized Matrix gaps left.
- Phases 00–09 closed; see `docs/blueprints/PHASE-09-sdk-extraction.md`
  and `docs/audits/2026-11-10-closure-audit.md` for carried-forward items.
- Glenn leads code builds from here. Merge authority remains Glenn's alone.
