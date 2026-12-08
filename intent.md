# Intent — Metro-IntelliTrip

Status: LIVE — this file states what the repo is for. It changes only by a
PR that says why, and a decision that contradicts it is recorded in
`artifact-chain/decisions/DECISIONS.md`, never silently rewritten.

## What this repo is

Metro-IntelliTrip is a live Metro Transit trip planner for Minneapolis–
Saint Paul, Minnesota. Kotlin Android app plus the Atlas SDK (Kotlin
Multiplatform: JVM + wasmJs), built on hand-rolled GTFS static parsing,
a hand-written GTFS-RT protobuf decoder, a custom binary timetable
index (STIDX), and an OpenTripPlanner hybrid router. Live map is
MapLibre with an MBTiles offline basemap served over a loopback tile
server.

## Who it serves

Metro Transit riders in the Twin Cities — including riders who need
step-free routing (wheelchair users), riders on flaky connections
(offline basemap, on-device data), and riders who need honest times
(live predictions with staleness shown, never fabricated).

## What it does

- Departure board: scheduled + realtime departures per stop, with
  delay propagation, approximate-time marking (`~`), and staleness
  badges.
- Trip planning: static planner (candidate search, 1–2 transfers,
  Pareto-optimal selection) + remote OTP adapter; step-free filter,
  transfer buffers, honest straight-line walk labels.
- Live map: stops, shapes, routes, vehicles, clusters; vehicle
  freshness dimming; arrival cue latched once per journey.
- Feed discipline: conditional refresh (ETag), feed TTL, atomic
  snapshot swap, synthetic `mini_gtfs.zip` + gtfs-validator CI gate.
- Weather: NWS alerts + RainViewer radar (live). No traffic.

## Non-goals

- **No on-device AI, no GGUF, no LLM.** Verified repeatedly (6–7 Dec
  2026): this repo contains no GGUF/llama/model-store code. The
  shared Documents/`.Sovereign_GGUFs` rule does not apply here;
  nothing to re-point, nothing to build.
- **No fares until D6.** The live feed ships no fare files today;
  the GTFS-Fares v2 spec (`docs/reconciliation/specs/gtfs-fares-v2.md`)
  is spec-only until Glenn calls D6.
- **No traffic until D10.** Weather only; the MnDOT spec
  (`docs/reconciliation/specs/traffic-mndot.md`) is spec-only until
  Glenn calls D10.
- **No account, no cloud.** On-device only; no sign-in, no server
  side of ours. (OTP/MOTIS are third-party routing providers.)
- **No full RAPTOR until D5.** RAPTOR Phase B needs Glenn's D5 call
  + the MP-05 blueprint; ADR-008 locks Phase A scope only.

## Standing rules that bind this repo

- **Merge rule (Glenn, 6 Dec 2026 ~10:29 CST; auto-merge + auto-prune
  7 Dec ~17:17 CST):** merge ONLY after CI is verified green on the PR
  head AND the PR is MERGEABLE/CLEAN — never on "no run yet", never on
  a stale green from an older head. Mark drafts ready for review
  first (drafts cannot merge via API). Squash-merge. Prune the branch
  ONLY after confirming the merge succeeded, as a separate step, never
  chained to the merge. Red stays open.
- **No guessing decisions.** D1/D5/D6/D10 and any other open call
  stays specced, never silently decided inside a PR body.
- **No force-push, ever.** No direct pushes to `master`. Laptop work
  merges only as PRs from rebased branches, green CI +
  MERGEABLE/CLEAN, squash-merge (Glenn, 7 Dec ~17:41 CST).
- **No workflow edits from this VM.** The token cannot touch
  `.github/workflows/*`; workflow changes need Glenn's browser/laptop
  or a workflow-scope token.
- **No Gradle build/test on this VM** (no Android SDK/JDK). CI is the
  only verification gate. Never claim a test passed until CI on that
  PR's head is green; say so in every PR body.
- **Fail loudly, fix in a PR.** A red gate blocks; a finding is fixed
  in the same PR or recorded as deferred with a reason. Never silently
  rewrite a finding, never delete a finding file, never push to `master`.
- **Plan V is blocked.** The master-plan truth pass worker's answer
  was removed by safety classifiers (6 Dec 2026); do not re-delegate,
  rephrase, re-create, or answer it from knowledge. Re-commission is
  Glenn's call.
- **Evidence-first.** Every claim verified against live master or
  labeled as such. A claim with no evidence is not counted toward any
  gate.
