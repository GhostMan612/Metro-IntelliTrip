# Artifact chain — Metro-IntelliTrip

Status board for the chain: **intent → spec → plan → diff → PR →
incident record**. Every PR body carries Intent / Evidence / Work
Order / Verification — the shape Waves 1–3 and the REA run already
used. Adapted from the council overlay's `artifact-chain/` scaffold
(templates + discipline only — no Council loop, no MCP server, no
watcher scripts, no workflow files; the Pathfinder pilot has NOT
cleared its two-full-turns bar, so the loop half is not portable yet).
Triggers here are human handoff + PRs.

## Current state

- **Master head:** `7d38849` (8 Dec 2026, closeout Phase 4, PR #110). See `docs/REPO_STATE.md` for the live
  head — this file is refreshed when REPO_STATE is.
- **Merged work:** Waves 1–3 (PRs #24–#67), REA auto-copy 14/14
  (#68–#81), splash layers 1+2 (#82), handbooks 7/7 (#88–#94),
  exhaustion run P1–P13 (#97–#109), closeout root files (#95),
  chain scaffold (#96), REPO_STATE refresh (#110). Full log:
  `docs/reconciliation/RECONCILIATION.md`.
- **Open PRs / issues:** zero.

## Open items and owners

| Item | Owner | Status |
|---|---|---|
| RAPTOR Phase B | Laptop crew | Needs Glenn's D5 call + MP-05 blueprint; spec in `docs/reconciliation/specs/raptor-lite-mp05.md` |
| D6 fares | Laptop crew | Feed has no fare files today; spec in-repo |
| D10 traffic | Laptop crew | MnDOT research first; spec in-repo |
| Device legs W-04/W-01/W-02/W-06 + splash cold-start eyeball | Laptop crew / device | Checklists in `docs/reconciliation/specs/device-verification-checklists.md`; results per QA D15 |
| Laptop-work merge | Glenn (overseen) | Rebased-PR process only; no laptop branch pushed as of the 7 Dec 17:42 check |
| D14 CI-gate half | Laptop crew | Workflow edit the VM token cannot touch; spec in `docs/geo-glyph-pipeline.md` (CI-gate section); VM half landed in #106 |
| Layer-3 splash asset | Laptop crew (design) | Spec in `docs/splash/layer-3-spec.md` |
| Dead departures toggle | Glenn (product call) | Flagged in #59 |
| Plan V | BLOCKED | Re-commission is Glenn's call; do not re-run from the VM |

## The five rungs

- **Self-aware — in place.** `docs/REPO_STATE.md` (single true-state
  file) + the four root files (`intent.md`, `memory.md`, `soul.md`,
  `brain.md`) + this board. A fresh agent reads REPO_STATE first.
- **Self-teaching — in place.** The 10 handbooks + README entries teach
  the next agent the repo's rules; `brain.md` is the index; the audit
  and REA reports are the worked examples.
- **Self-building — in place.** The spec packs in
  `docs/reconciliation/specs/` let the laptop crew build from
  instructions without this VM. A spec pack cannot decide; it can only
  present — D5/D6/D10 stay Glenn's calls.
- **Self-healing — the CI gates that fail loudly.** Build and verify,
  GTFS validator, Instrumented tests, QA D15 validator. The rule:
  fail loudly, fix in a PR, **NEVER** silently rewrite a finding,
  never delete a finding file, never push to `master`. A red gate
  blocks; the fix leaves a scar (a commit, a decision-log entry, a
  finding) or it did not happen.
- **Self-improving — RSI, templates installed, baseline NOT measured.**
  See `artifact-chain/evals/RSI.md`. Metric: rework rounds per PR.
  Baseline = the next 3 PRs under the loop, change nothing, metrics
  files only (`evals/metrics/<date>-pr<nn>.md`). This closeout
  installs the templates; it does NOT fabricate baseline data. The
  baseline is measured by the laptop crew under the loop.

## What the chain is

Six artifacts: intent, spec, plan, the diff with its tests, the PR
with its review findings, and the incident record that opens the next
intent. Version history is the audit trail. Gates concentrate human
judgment: intent accepted → spec approved → plan built → diff reviewed
→ merge under Glenn's standing auto-merge + auto-prune authorization
(7 Dec ~17:17 CST): merge only when CI is verified green on the PR
head AND the PR is MERGEABLE/CLEAN; drafts marked ready first;
squash-merge; prune only after confirming. Nothing pushes directly to
`master`, nothing auto-commits without a PR, nothing merges red.

## What the chain is NOT (not ported, on purpose)

No Council loop (builder/reviewer/gatekeeper passes across agents),
no MCP server, no watcher scripts, no webhook/CI triggers, no workflow
files, no skills/, hooks/, examples/, or harness configs. Those live
in the overlay package (`~/workspace/council-overlay/`) and in the
Pathfinder pilot; they port only after the pilot clears its
two-full-turns bar and Glenn says go.
