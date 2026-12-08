# Evals: chain-consistency check (manual procedure)

Run before any merge. The question it answers: does every spec
requirement trace to a plan task and a check, and does every plan task
trace to a requirement?

## What it checks

1. Every requirement ID (`R1`, `R2`, ...) appearing in `spec/*.md`
   appears somewhere in `plan/*.md` (the task that implements it).
2. Every plan task heading (`T1`, `T2`, ...) is followed, within its
   task block, by at least one requirement ID — the task cites what it
   implements.
3. Spec and plan files exist in matching slugs: a `spec/<slug>.md`
   without a `plan/<slug>.md` (or vice versa) is reported, not failed,
   so a chain mid-flight isn't punished for being mid-flight.

## Running it (manual — no script, no workflow)

There is deliberately no checker script and no CI workflow for this
check in this repo: the VM token cannot touch `.github/workflows/*`,
and no watcher/automation half is ported (see `CHAIN.md`). Until the
laptop crew adds a checker (its own PR, with good/broken fixtures
proving it can pass and fail), run the check by hand before merge:

```sh
# from the repo root, for the slug under review:
grep -oh 'R[0-9]\+' artifact-chain/spec/<slug>.md | sort -u
grep -oh 'R[0-9]\+' artifact-chain/plan/<slug>.md | sort -u
# every R-id in the first list must appear in the second; every T-task
# in the plan must cite at least one R-id in its block.
```

Record the result in the PR body under Verification (which R-ids were
checked, any orphans found). It is a heuristic over Markdown
conventions, not a proof: a requirement mentioned in passing counts as
traced, and the check can't tell whether the implementation is
correct. The review pass is still the correctness gate.

## Other evals worth adding per project

- **Reversal count:** intent edits after the first spec commit, counted
  from version history. A rising count means the intent stage is being
  rushed.
- **Gate dwell:** time between intent acceptance and spec approval, and
  between spec approval and merge. Long dwells point at the real
  bottleneck.
- **Verification coverage:** share of acceptance criteria with a
  recorded run (command, result, environment) vs. criteria closed by
  review alone.
