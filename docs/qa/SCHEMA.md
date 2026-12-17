# QA Run Receipts — v1.2 Schema (QA D15)

Canonical QA evidence contract for this repo, locking the v1.2 M15 fields
referenced by `docs/decisions/masterbook-closeout-2026-12-06.md` (QA D15).
One JSON file per QA run. Committed receipts live in `docs/qa/runs/`;
CI additionally emits a fresh receipt per run as a build artifact
(never auto-committed back to `master`).

## Path and naming

- Committed receipts: `docs/qa/runs/<YYYY-MM-DD>_<short-sha>.json`
  - UTC date, short SHA = first 7 (or more, up to 40) lowercase hex chars
    of `commit_sha`.
- `run_id` is the filename stem: `<YYYY-MM-DD>_<short-sha>`.
- Filename pattern (enforced for files under `docs/qa/runs/`):
  `^\d{4}-\d{2}-\d{2}_[0-9a-f]{7,40}\.json$`
- One file per run avoids merge conflicts across PR branches.

## Top-level fields (all required)

| Field | Type | Contract |
| --- | --- | --- |
| `schema_version` | string | Exactly `"1.2"` |
| `run_id` | string | `<YYYY-MM-DD>_<short-sha>`; equals filename stem under `docs/qa/runs/` |
| `timestamp_utc` | string | ISO-8601 UTC, ending in `Z` |
| `repo` | string | `GhostMan612/Metro-IntelliTrip` (derived from git remote when possible) |
| `branch` | string | Branch name, or `detached-<short-sha>` fallback |
| `commit_sha` | string | 7–40 hex chars (emitter writes full SHA, lowercase) |
| `trigger` | string | `"ci"` or `"local"` |
| `workflow_run_id` | string \| null | GitHub Actions run id for CI runs; `null` otherwise |
| `status` | string | `"pass" \| "fail" \| "flaky" \| "quarantined"` (see rollup) |
| `duration_ms` | integer ≥ 0 | Sum of suite durations |
| `suites` | array | Per-suite objects (below); may be empty only when no JUnit reports were discovered |
| `flaky_tests` | string[] | Test FQNs/names treated as flaky for this run |
| `quarantined_tests` | string[] | Test FQNs/names quarantined for this run |
| `environment` | object | `{ os: string, jdk: string, gradle: string }`, all non-empty |
| `notes` | string | Free text (may be empty) |

Suite objects: `{ name: string, status: enum, total: int, passed: int,
failed: int, skipped: int, duration_ms: int }` — counts are integers ≥ 0;
`failed` counts JUnit failures + errors; `passed = max(0, total − failed − skipped)`.

## Status rollup

Applied in this exact precedence (enforced by the validator):

1. any suite `== "fail"` → `"fail"`
2. else any suite `== "quarantined"` or `len(quarantined_tests) > 0` → `"quarantined"`
3. else any suite `== "flaky"` or `len(flaky_tests) > 0` → `"flaky"`
4. else → `"pass"`

A top-level `status` inconsistent with the rollup is a validation error.

## Emitter and validator

`scripts/qa/emit_qa_run.py` — Python 3 standard library only, no dependencies.

```bash
# Emit from Gradle JUnit reports (**/build/test-results/**/*.xml):
python3 scripts/qa/emit_qa_run.py --emit [--output PATH | --output-dir DIR]
    [--trigger ci|local] [--workflow-run-id ID] [--notes TEXT]
    [--flaky NAME[,NAME]] [--quarantined NAME[,NAME]]

# Validate one receipt or every *.json in a directory (exit != 0 on violation):
python3 scripts/qa/emit_qa_run.py --validate docs/qa/runs

# Script unit tests:
python3 -m unittest discover -s scripts/qa -p "test_*.py"
```

Environment metadata is collected from the host: OS from the platform,
JDK version from `java -version` (or `JAVA_VERSION`), Gradle version from
`gradle/wrapper/gradle-wrapper.properties`. Commit SHA comes from
`GITHUB_SHA` or `git rev-parse HEAD`; repo from the `origin` remote.

## CI behavior

The `Build and verify` job in `.github/workflows/ci.yml`:

1. Runs the script unit tests and validates every committed receipt in
   `docs/qa/runs/` — a malformed historical receipt fails the build.
2. After the Gradle test steps (`if: always()`), emits a fresh receipt to
   `build/qa/` with `--trigger ci` and the Actions run id, validates it,
   and uploads it as the `qa-run-receipt` artifact (14-day retention).

CI never commits or pushes back to `master`; committed receipts are
produced by humans/agents locally and reviewed like any other change.

## Relation to workchain verification receipts

`docs/workchains/README.md` requires runnable verification evidence and
durable receipts per gate — a receipt is never `PASS` on narrative alone.
A QA D15 receipt satisfies that evidence role for a run when:

- it validates via `--validate` (schema, types, enum, rollup, filename),
- its `commit_sha` names the exact tree that was tested, and
- it is either committed under `docs/qa/runs/` (local baseline) or
  attached as the run's `qa-run-receipt` CI artifact (CI runs).

Skipped tests are evidence, not pass: they appear in `skipped` counts and
never inflate `passed`.

## Physical-device receipts (QA D15 follow-on)

The one-file-per-run `docs/qa/runs/<YYYY-MM-DD>_<short-sha>.json` contract is
also the canonical record for physical-device verification runs. Do not create
a separate accumulating `docs/qa/device_results.json` file; instead, emit a
standard v1.2 receipt and record the device model, Android OS / API level,
tested `commit_sha`, and `:app:connectedDebugAndroidTest` plus cold-launch
smoke counts in `notes` alongside the local JUnit `suites`.

## Flake and quarantine SLA (QA Q7)

Any test flagged via `--flaky` or `--quarantined` is governed by a **24-hour
SLA**: within 24 hours it must either be fixed or formally quarantined with a
named owner recorded in the decision log (`artifact-chain/decisions/DECISIONS.md`).
Per the status rollup above, any run containing quarantined tests rolls up to
`"quarantined"` and must never report `"pass"`.
