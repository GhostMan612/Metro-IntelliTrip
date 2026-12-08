# Plan: <name>

Status: DRAFT — awaiting spec approval (Build gate)
Spec: <link>. Intent: <link>.
No implementation is authorized by this plan alone; approval of the
spec authorizes implementation, task by task, with review per
`review/REVIEW.md`.

## Task order

### T1 — <task>
Files: <exact paths>
- <What changes, concretely.>
- Done when: <observable completion condition.>
- Proof: <acceptance criterion ID, test, or run.>

### T2 — <task>
<Repeat. Order tasks by dependency: foundations before the features
that depend on them. Note parallelizable tasks and why — parallel only
on disjoint file sets; planner-core work serializes.>

## Verification gate

- Host/CI: <CI jobs by name — Build and verify, GTFS validator,
  Instrumented tests — and where they run. Never claim a run that did
  not happen. No Gradle build/test on this VM.>
- Chain-consistency check: every requirement traces to a task and a
  check; no orphan tasks. (Manual procedure:
  `evals/chain-consistency-check.md`.)
- Runtime/device/integration: <checks, environment, and where results
  are recorded — per QA D15 at `docs/qa/runs/<date>_<sha>.json`.>

## Risks carried into the build

<What the build must still resolve, and which task owns each item.>
