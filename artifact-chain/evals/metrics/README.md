# evals/metrics/

One file per PR under the loop: `evals/metrics/<date>-pr<nn>.md`.
No metrics file, no RSI — without it you are changing the chain on
anecdotes.

## File shape

```markdown
# Metrics — PR <nn> — <YYYY-MM-DD>

- **PR:** <number + title>
- **Rework rounds:** <n> — one findings file + its fix push = one round.
  0 = merged after the first review with zero findings.
- **First-review P0 count:** <n>
- **First-review P1 count:** <n>
- **CI first-pass:** <pass/fail — green on the first head, or not>
- **Gate dwell:** <intent acceptance → spec approval → merge, in hours/days>
- **Notes:** <what the chain caused, if anything — vague spec? missing
  template field? threshold wrong? One line, or "nothing observed".>
```

## Baseline

**Batch 1 = the next 3 PRs, change nothing.** The only new thing is
the metrics file per PR. Baseline batch 1 is open — **0 of 3
recorded.** PRs #24–#82 are NOT baseline data (merged before RSI
started, no metrics files). The baseline is measured by the laptop
crew under the loop; this closeout installs the templates and does
NOT fabricate baseline data.

## Rules

- The agent that proposes a chain change does not write its metrics
  file. Metrics come from CI + the reviewer + the recorded run.
- A metrics file is evidence, not a verdict: one good PR proves
  nothing; a falling trend over 5–10 PRs does.
