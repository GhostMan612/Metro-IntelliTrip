# Repo state snapshot — Metro IntelliTrip (6 Dec 2026)

Snapshot date: 6 Dec 2026. Reconciled live via `gh` against
`GhostMan612/Metro-IntelliTrip` (deep reconciliation, 6 Dec 2026).
Default branch is **master** (not main). This snapshot names the
verified parent head below; the snapshot commit itself is its child.

## Head

- **master:** `93e4d3c` — docs: Testing & QA masterbook v1.2 + state
  to `7e49cdd` (#57). This snapshot update is carried by the
  W-09 / WO-015 change.
- CI for #56: **success** (all three jobs green on head `3b69e77`).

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

- `atlasVersion=0.4.0` on master (bump #43, merged); previous release
  0.3.3: tag `atlas-v0.3.3` → `55eb754`, `atlas-maven` tip
  `8a0e2ae` published from `55eb754`.
- **0.4.0 published:** tag `atlas-v0.4.0` exists and `atlas-maven`
  tip is `eebd4ec` ("Atlas SDK 0.4.0 from `12aaeb1e`").
- **Why 0.4.0, not 0.3.4:** public-API diff of `core/` between
  `55eb754` and the parent head is additive-with-defaults or
  internal throughout (new trailing constructor params all carry
  defaults; #31's `stop_sequence` fields included) — except #36
  (M1), which removed the public top-level extension
  `GtfsServiceTime.instantOn(...): Instant?` (atlas-routing) and
  replaced it with a domain member returning `Instant`. That is
  a binary signature change, so per the release rule this is a
  minor bump.
- Publication: tag `atlas-v0.4.0` triggered `atlas-publish.yml`,
  and `atlas-maven` now contains `com.intellitrip.atlas` 0.4.0 —
  including the C1 `stop_sequence` fix (#31) and the #35–#44
  planner/time fixes missing from 0.3.3 (#45+ landed after the
  `12aaeb1` publish source and ride the next release). Per the
  immutable contract, 0.3.3 is not republished.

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
  v1.2 placed (this PR).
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
    (`wasmJsBrowserTest`, local + CI). Production-host wiring and
    end-to-end offline rendering remain W-09/WO-015.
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
