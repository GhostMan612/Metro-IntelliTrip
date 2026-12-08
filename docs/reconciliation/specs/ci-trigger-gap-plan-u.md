> Status: LANDED in PR #65 (Plan U — CI branch filters removed, merged 7 Dec 2026). Spec kept as the record of what was built.

# SPEC — Plan U: Close the CI trigger gap (audit M22)

## Audit finding
- **M22 (T5-M6):** `ci.yml` triggers only on `push` / `pull_request` with `branches: [master]`. A PR whose base is any other branch (feature→feature, release branch, docs branch) runs zero checks, silently — the same M7 pattern already filed against LexiForge (GC-M7) and Tagger (M7). Combined with no `schedule:` trigger, feed drift is only caught when someone pushes to master or opens a master-based PR.
- Evidence: `.github/workflows/ci.yml:3-8` (read 5 Dec 2026, master 55eb754). Verified by grep over `.github/workflows/` — no other trigger exists.
- Related: M20 (live-feed CI) — the weekly schedule run also gives feed drift a detection path that does not depend on a push.

## Why spec-only (blocked from this VM)
The GitHub token on this VM **cannot touch `.github/workflows/*`** (verified 30 Nov 2026 — tree creation 404s on those entries while identical calls succeed for other paths). Do NOT attempt the edit from this VM and do not fight it. This change needs Glenn's browser/laptop or a token with workflow scope.

## Exact fix shape
File: `.github/workflows/ci.yml` (`:3-8` only — do not touch anything else in the file).

Current (as read):
```yaml
on:
  push:
    branches: [master]
  pull_request:
    branches: [master]
```
Change to:
```yaml
on:
  push:
    branches: [master]
  pull_request:
    # No `branches:` filter — every PR gets CI, whatever its base branch.
  schedule:
    # Weekly feed-drift detection (feed changes are otherwise only caught on push).
    - cron: '0 6 * * 1'
```
Notes:
- The exact `cron` time is Glenn's call; Monday 06:00 UTC is a suggestion, not a requirement. Keep it weekly, not daily (CI fetches the live feed and runs instrumented tests — expensive).
- Do NOT add a `paths:` filter in this change (out of scope; the file currently has none).
- Same fix shape as LexiForge GC-M7 / Tagger M7 — but verify against this repo's file, do not paste theirs blindly.

## Acceptance criteria
1. A PR based on a non-master branch shows a CI run (both jobs: "Build and verify", "Instrumented tests").
2. A weekly scheduled run appears in Actions.
3. Existing master-push / master-PR behaviour unchanged.

## Verification
- Observable in GitHub Actions only — not JVM-testable.
- After applying: open a throwaway PR based on a non-master branch (or retarget an existing draft), confirm checks appear; check the Actions tab for the scheduled run after the first Monday 06:00 UTC.

## Dependencies / sequencing
- None — independent of all code plans. Land any time Glenn applies it.
- Related specs: `ci-mini-gtfs-validator.md` (Plan S CI half) touches the same file's fetch step — if both land, apply them together and re-verify the whole file reads correctly.
