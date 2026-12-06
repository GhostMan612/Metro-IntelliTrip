# Repo state snapshot — Metro IntelliTrip (6 Dec 2026)

Snapshot date: 6 Dec 2026. Reconciled live via `gh` against
`GhostMan612/Metro-IntelliTrip` (deep reconciliation, 6 Dec 2026).
Default branch is **master** (not main). This snapshot names the
verified parent head below; the snapshot commit itself is its child.

## Head

- **master:** `48fccf7b7a69df339003173a5e0708a3e9bfe905`
  (`48fccf7` — fix(planner): stop fabricating zero-duration legs for
  null stop times, audit M5 Plan E Stage A, #40)
- CI on `48fccf7`: **success** (run 47691180353, Build and verify +
  Instrumented tests). Local `gradlew.bat test` also passes at the
  same sha.

## Open pull requests and issues

- **None.** Zero open PRs and zero open issues at snapshot time.
- PRs #24 (MBTiles offline basemap) and #25 (handbook masterbook)
  merged 2026-12-06; audit fixes #35–#40 (M9, M1, M2, M4, M10, M5)
  merged the same day.

## Branches and tags

- Remote branches: only **`master`** and **`atlas-maven`** (the
  immutable published Maven repository; separate history by design).
- `deleteBranchOnMerge` is on; merged head branches are deleted.
  No stale remote branches remain.
- Tags (local == remote): `archive/android-legacy-2026-11-08`,
  `atlas-v0.2.0`, `atlas-v0.3.0`, `atlas-v0.3.1`, `atlas-v0.3.2`,
  `atlas-v0.3.3`.
- Local branches: `master` only. Two worktrees, both clean at the
  head above: this checkout on `master`, `C:\Metro IntelliTrip`
  detached at the same sha. No stashes. No branch protection on
  `master` or `atlas-maven` (protection is currently by process:
  changes land via PR).

## Atlas SDK publication state

- `atlasVersion=0.3.3` on master; tag `atlas-v0.3.3` → `55eb754`;
  `atlas-maven` tip `8a0e2ae` published from `55eb754`.
- **Published artifacts lag master source:** 25 commits touching
  `core/` landed after `55eb754` (planner/time/realtime audit
  fixes, #31–#40), so the published 0.3.3 does not contain them.
- Per the immutable distribution contract, do not republish 0.3.3.
  The next release needs a version bump (e.g. 0.3.4) plus an
  `atlas-v0.3.4` tag to trigger `atlas-publish.yml`.
  **Outstanding release decision.**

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
  transfer buffers (#39, M10), null stop-time legs (#40, M5).

## Key open decisions

- **Atlas republication** — see above; needs a version decision.
- **Masterbook closeout (Glenn, 6 Dec 2026)** —
  `docs/decisions/masterbook-closeout-2026-12-06.md`. Still open:
  - **QA D15:** one JSON file per QA run at
    `docs/qa/runs/<date>_<sha>.json`. No `docs/qa/` exists yet.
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
