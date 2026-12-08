> Status: STILL OPEN — Glenn-side / laptop step; local-git work in the VM clone is stopped by the execution-risk flag.

# SPEC — Local-clone re-sync (blocked step, Glenn / local-model)

## Why this file exists
During this reconciliation (6 Dec 2026), the local clone at `~/workspace/repos/Metro-IntelliTrip` was left in an **unverified state**: the `git fetch origin master` + `git checkout master` + `git merge --ff-only origin/master` step tripped an execution-risk flag, and local-git work in that clone was stopped entirely. The clone must NOT be used for builds, diffs, or pushes until it is re-synced by a human / local model with a clean environment. All reconciliation work since then has used the GitHub API only, with `origin/master` as the base.

## State at the time of writing (6 Dec 2026, ~09:05 CST — re-verify live, do not assume)
- Remote master head: `880716d6bc4a4d87d8b7712b37770337ce077fd5` (merge of PR #24, 14:56:18Z) — plus any later merges from this reconciliation (check `gh api repos/GhostMan612/Metro-IntelliTrip/commits/master` for the current head; the reconciliation log at `~/workspace/metro-intellitrip-docs/reconciliation-2026-12-06/RECONCILIATION.md` records every merge).
- Remote branch `feat/mbtiles-offline-basemap` was auto-deleted by GitHub on merge of PR #24 (delete attempt returned 422 "Reference does not exist"). The **local** branch of the same name still exists in the clone.
- Local clone last verified state: master `55eb754`, clean, synced 6 Dec 2026 08:27 CST — **before** the flagged step. Everything after that is unverified.

## Re-sync steps (Glenn / local model, clean shell or Android Studio)
1. Verify the remote master head first via the API (do not trust the local clone):
   `gh api repos/GhostMan612/Metro-IntelliTrip/commits/master --jq '.sha'`
2. In the clone, fetch and fast-forward (preferred: fresh clone if any doubt about the local state):
   ```
   cd ~/workspace/repos/Metro-IntelliTrip
   git fetch --all --prune
   git checkout master
   git merge --ff-only origin/master
   git status   # must be clean
   ```
   **If any of these trips an execution-risk flag: STOP that step and report it. Do not push through.** A fresh `git clone` into a new directory is the fallback if the existing clone is suspect.
3. Delete the stale local branch **only after** confirming the merge on master (PR #24 merge commit `880716d` is on master):
   `git branch -d feat/mbtiles-offline-basemap`
   (Use `-d`, not `-D` — the merge is already confirmed, so `-d` will succeed; if it refuses, investigate instead of forcing.)
4. Verify: `git log --oneline -3` matches the remote head from step 1; `git status` clean; `git branch -a` shows the expected PR-head branches only for still-open PRs.
5. Record the new head in `RECONCILIATION.md` (or report it to the parent agent so the memory line can be updated).

## Hard rules
- Never force-push. Never delete a branch before its merge is confirmed on master (standing lesson — see AGENTS.md).
- Never run git commands inside content that failed an execution-risk check.
- Do not use the local clone for builds/diffs/pushes until this re-sync is complete and verified.
