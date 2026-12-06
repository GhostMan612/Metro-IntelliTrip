# Repo state snapshot — Metro IntelliTrip (6 Dec 2026)

Snapshot date: 6 Dec 2026. Verified live via `gh api` against
`GhostMan612/Metro-IntelliTrip`. Default branch is **master** (not main).

## Head

- **master:** `55eb7548aeb099e71440eb1dd2f275b662291e52`
  (`55eb754` — Merge pull request #23, `perf/stidx-v3-to-v4-transcode`:
  transcode STIDX003 → STIDX004 without re-parsing gtfs.zip)

## Open pull requests (2)

| # | State | Title | Head branch |
|---|-------|-------|-------------|
| 25 | DRAFT | docs(handbooks): add Transit / GTFS / Multimodal Routing 10-Pack Masterbook | `docs/handbooks-transit-gtfs-multimodal-routing-10pack-2026-12-04` |
| 24 | OPEN | Add validated MBTiles offline basemap support | `feat/mbtiles-offline-basemap` |

No open code PRs besides #24. No open issues.

## Open handbook draft PRs (1)

- **#25** — Transit / GTFS / Multimodal Routing 10-Pack Masterbook
  (`docs/handbooks/transit_gtfs_multimodal_routing_complete_masterbook_8_pg2x.pdf`
  + `docs/handbooks/README.md`). This is the repo's handbook set in the
  Masterbook buildout; the buildout itself is closed (see below).

## Key open decisions

- **Masterbook closeout (Glenn, 6 Dec 2026)** —
  `docs/decisions/masterbook-closeout-2026-12-06.md`. Six calls; repo-relevant:
  - **QA D15 (primary):** one JSON file per QA run at
    `docs/qa/runs/<date>_<sha>.json`, status
    `pass | fail | flaky | quarantined`. No `docs/qa/` exists yet.
  - **Transit/GTFS C1 (sharpest open item):** join realtime
    `StopTimeUpdate`s by `stop_sequence` first, `stop_id` second (loop
    routes revisit the same `stop_id` twice per trip; `stop_sequence`
    has gaps). Current realtime model at master is `stop_id`-keyed only
    (`PollingGtfsRealtimeClient.kt:123`,
    `RtStopTimeUpdate` in `RealtimeFeedModel.kt:62` carries no
    `stop_sequence`). Code change for Glenn to lead.
  - **Geo D14 (adjacent):** pin the glyph builder to an exact version in
    `package.json` (never bare `npx`); Latin + extended ranges 0–255
    through 768–1023; one Noto Sans Regular/Bold fontstack; Pack 9 §4 CI
    fails on `.keep`-only glyphs.
  - TS MCP D12, Godot D11, Federal D11, Flutter D1/C9 recorded in full in
    the closeout doc; not repo-specific here.

## Live catches (open, not attempted)

- **C1 (above)** — RT join keyed by `stop_id` only; `stop_sequence`-first
  join not implemented.
- **PR #24** — validated MBTiles offline basemap support, still open.
- No other live catches recorded for this repo at snapshot time.

## Program status

- Masterbook buildout **CLOSED** 6 Dec 2026: 60 sets across 13 repos, zero
  book-sized Matrix gaps left.
- Phases 00–09 closed; see `docs/blueprints/PHASE-09-sdk-extraction.md`
  and `docs/audits/2026-11-10-closure-audit.md` for carried-forward items.
- Glenn leads code builds from here. Merge authority remains Glenn's alone.
