# artifact-chain/

The artifact chain for Metro-IntelliTrip, adapted by hand from the
council overlay scaffold (`~/workspace/council-overlay/artifact-chain/`,
reference only — `install.sh` was NOT run, nothing was copied wholesale).

## Layout

- `CHAIN.md` — the status board: current head, merged work, open items
  with owners, the five rungs.
- `intent/` — one file per change: the **why**. Template in
  `templates/intent-template.md`.
- `spec/` — one file per change: the **what**. Template in
  `templates/spec-template.md`.
- `plan/` — one file per change: the **how**. Template in
  `templates/plan-template.md`.
- `review/REVIEW.md` — review passes, severity definitions (P0/P1/P2),
  merge thresholds. Findings go in the PR, not in a side channel.
- `decisions/` — the append-only decision log (`DECISIONS.md`),
  rules (`README.md`), and entry template.
- `evals/` — RSI (`RSI.md`), the chain-consistency check
  (`chain-consistency-check.md`, manual procedure), and metrics
  (`metrics/README.md`).

## The chain, in one paragraph

Intent → spec → plan → diff → PR → incident record. Each step cites
the governing artifact and the evidence; the next agent can re-verify
every claim from the chain alone. Every PR body carries Intent /
Evidence / Work Order / Verification. A claim with no evidence is not
counted toward any gate.

## What is NOT here (deliberately)

No Council loop, no MCP server, no watcher scripts, no webhook or CI
triggers, no workflow files, no skills/, hooks/, examples/, or harness
configs. The Pathfinder pilot has not cleared its two-full-turns bar,
so the loop half is not portable yet. Triggers here are human handoff
+ PRs. If the loop ever ports, it ports as its own proposal to Glenn,
not as a silent addition to this folder.

## Rules that bind the chain itself

- A gated decision is never silently rewritten. Reversals go in
  `decisions/DECISIONS.md` (date, author, reason, what it supersedes).
- Chain changes are code-reviewed like product changes (diff, own
  findings, Glenn approves). No self-grading: the agent that proposes
  a chain change does not write its metrics file.
- A chain change touches chain files only — never product code, never
  `master` directly, never a workflow file. No auto-commit / auto-push
  / auto-merge, ever.
