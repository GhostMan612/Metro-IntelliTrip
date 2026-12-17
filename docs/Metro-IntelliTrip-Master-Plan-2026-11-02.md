> Historical recovery plan copied from `docs/recovery/MASTER_PLAN.md` (`Metro-IntelliTrip-recovery-overlay-2026-11-02.zip`). **Clean-room truth pass (2026-12-16) against `master` (`7d24093`):** the original 2026-11-02 `docs/recovery/` overlay files were not placed verbatim in this repository; all links below have been reconciled to live repository files, and current program state lives in [REPO_STATE.md](REPO_STATE.md).

# Metro IntelliTrip: Recovery Master Plan

**Date:** 2026-11-02 (truth-checked 2026-12-16 against `master` @ `7d24093`)
**Historical baseline:** `master` @ `5032833`
**Sources:** `AUDIT-2026-11-02.md` (73 findings) and `FINDINGS-ADDENDUM.md` (N-1) *(external overlay inputs; not committed in-repo)*
**Scope:** 17 historical phases (MP-00 to MP-16) and 9 decisions (DEC-001 to DEC-009)
**Live state:** [REPO_STATE.md](REPO_STATE.md) · [DECISIONS.md](../artifact-chain/decisions/DECISIONS.md)

## 1. The story so far

Metro IntelliTrip grew the way good side projects do, one honest phase at a time:

- Phase 00 laid down portable, Android-free core modules.
- Phase 01 taught the app to read Metro Transit's GTFS and keep stop times in a disk index.
- Phase 03 put live vehicles on a MapLibre map.
- Phase 05 added a scope engine, so the camera, the data window and the render budget could move independently.
- Phase 06 added a planner, and Phase 09 drew an SDK facade around the whole thing.

By October the architecture diagram was credible and CI was green on every push.

The 2026-11-02 audit read every file and ran the core modules against small scenarios. It found a system
whose tests check its *shape* rather than its *promises*:

- **Planner:**
  - It never asks what day it is, so a Saturday plan lists weekday buses.
  - It can't find a trip that needs a transfer.
  - It tells a rider 1.5 km away to "walk" to an 08:00 bus that departs at 08:00.
- **Departure board:** it shows timetable times in the phone's time zone and calls them "Live".
- **Map:** it snaps back after every pinch, because a gesture becomes a radius and the radius becomes a
  zoom again through a different formula.
- **Radar:** its URL is missing half its template.

None of this is exotic. Each is one missing input or one wrong formula. Together they mean the app can't
yet be trusted for the trip that matters most: a Saturday ride with a transfer.

This plan doesn't start over, because the bones are good: a pure-Kotlin core, a disk index, a scope model
and provider contracts. Instead it repairs the truth from the bottom up:

1. **Data:** what the feed says.
2. **Time:** which day and which zone.
3. **Search:** which journeys exist.
4. **App spine:** what the UI may do on the main thread.
5. **What the rider sees.**
6. **New features, then the release.**

Each phase leaves the system more correct than it found it, and proves it with a test that failed
beforehand.

## 2. What "recovered" means

The program is done when all of these are true and evidenced:
1. A Saturday 10:00 plan from Terminal 1–Lindbergh to East Bank returns a Blue Line (901) → Green Line
   (902) journey. Every leg is catchable, meaning each walk ends before its boarding.
2. The departure board for any stop:
   - lists only trips running on that service day,
   - shows times in America/Chicago,
   - labels predicted and scheduled times honestly,
   - never crashes on duplicate rows.
3. The map stays exactly where the rider leaves it, and programmatic framing fits real geometry.
4. Radar paints precipitation from a source the owner is licensed to use, with attribution.
5. Predictions and service alerts from Metro Transit reach the board, the stop sheet and the planner.
6. Cold start never needs the network, and a corrupt file never silently erases a rider's data.
7. CI passes every live gate in [.github/workflows/ci.yml](../.github/workflows/ci.yml): QA receipt emitter/validator tests and committed receipt validation, Geo D14 glyph fontstack gate, `test jvmTest` (with live Metro Transit GTFS fixture), 6-module `wasmJsBrowserTest`, `lint`, `assembleDebug`, 16 KB ELF page-size alignment gate (Gradle G3), `:sample:host:run`, `publishAtlasToLocalRepo` + `sample/sdk-consumer` + `tools/atlas_maven.py verify`, `GTFS validator` (`mini_gtfs.zip` hard gate + advisory live feed), and API 34 `Instrumented tests`. *(Note: `assembleRelease` and `apiCheck` are not wired in `.github/workflows/ci.yml`.)*
8. Every document describes the code as it is today.
9. A fresh re-audit finds no open Critical or High issue.

## 3. How we work
- **Truth before features.** Data, time and search are correct before any new UI is built.
- **Test-first from the audit.** Every finding task starts with a test that reproduces the audit's
  evidence and fails.
- **One seam per phase.** Each phase owns a declared set of paths. Touching anything else is a stop, not a
  shortcut.
- **Expand, adapt, contract.**
  - Core phases add correct APIs.
  - The app adapts only at call sites until its own phases.
  - MP-14 contracts the public surface and freezes it.
- **Decisions are human-owned.** A decision is recorded before the phase that needs it starts. The agent
  supplies facts and a non-binding recommendation.
- **Local-first.**
  - No network at startup and none in default tests.
  - Origin and destination stay on the device unless the rider opts into remote routing.
- **No database layer.** Persistence stays in atomic file stores. The stop-time index is a versioned
  binary file, not a database.
- **Evidence over assertion.** A phase is DONE when its gate report says PASS and links the proof.

## 4. Trajectory: four stages

| Stage | Phases | What you can demo at the end |
|---|---|---|
| 0 · Baseline | MP-00 | Overlay committed; today measured: test counts, real-feed timings, both phones |
| 1 · Correct core | MP-01 … MP-05 | JVM: Saturday plan with a real transfer, DST-day times right, UTF-8 names, transactional refresh |
| 2 · Honest app | MP-06 … MP-10 | Both phones: calendar-true board with predictions, map that stays put, valid styling, radar |
| 3 · Rider beta | MP-11 … MP-13 | Search, my location, arrive-by, alerts; remote routing per DEC-003; offline basemap per DEC-004 |
| 4 · Release candidate | MP-14 … MP-16 | Frozen SDK API, minified release from CI, truthful docs, clean re-audit |

## 5. Phase map

> Only [MP-05](blueprints/MP-05-planner.md) exists as a standalone `MP-XX` blueprint in this repository; the other 16 `MP-XX` overlay blueprints (`MP-00`–`MP-04`, `MP-06`–`MP-16`) were not placed in-repo. The `Repo status / live path` column maps each phase to actual live documents and artifacts as of `master` (`7d24093`).

| Phase | Title | Lane | Size | Depends | Needs | Fixes | Repo status / live path |
|---|---|---|---|---|---|---|---|
| MP-00 | Baseline & guardrails | P | S | — | — | U-10, B-3, B-4 | Overlay blueprint not placed; live baseline in [REPO_STATE.md](REPO_STATE.md) & [PHASE-00](blueprints/PHASE-00-foundation.md) |
| MP-01 | GTFS ingest correctness | A | M | MP-00 | — | H-4, M-8, L-3, D-9, N-1 | Overlay blueprint not placed; [PHASE-01](blueprints/PHASE-01-transit-static.md) (UTF-8/BOM `#30`, fail-closed `#101`) |
| MP-02 | Snapshot store, streaming ingest & index v3 | A | L | MP-01 | — | M-7, M-8, M-9, M-10, H-3, B-5 | Overlay blueprint not placed; binary cache now v6 (`#77`), [WO-012](workchains/WO-012-static-feed-transaction-integrity.md) |
| MP-03 | Service calendar & service-day time | A | M | MP-02 | — | C-1, H-7 | Overlay blueprint not placed; [ADR-011](ADR/011-gtfs-feed-identity-and-service-time.md) (noon−12h `#36`, cross-date `#37`/`#61`) |
| MP-04 | Realtime adapter correctness | B | M | MP-00 | — | H-5, H-6, L-6, U-2, U-3, U-8, M-23 | Overlay blueprint not placed; [PHASE-02](blueprints/PHASE-02-transit-realtime.md) (`stop_sequence` `#31`, TTL `#34`, downstream delay `#35`, ETag `#53`) |
| [MP-05](blueprints/MP-05-planner.md) | Planner rebuild (RAPTOR-lite) | A | XL | MP-03, MP-04 | — | C-1, C-2, C-3, H-7, M-1, M-2, M-10, M-16, U-1 | Live blueprint; Phases A–B landed (`#67`, `#117`, `#119`, `#126`, internal); `D5` locked (`D-0009`), Phase C cutover queued for Work Order 2 — [raptor-lite-mp05.md](reconciliation/specs/raptor-lite-mp05.md) |
| MP-06 | App spine | D | L | MP-05 | — | H-3, M-5, M-6, M-7, M-9, M-10, M-17, M-21, M-22, D-10, L-9 | Overlay blueprint not placed; [PHASE-06](blueprints/PHASE-06-routing.md) & [WO-013](workchains/WO-013-android-rider-interaction-gates.md) |
| MP-07 | Departures & stop detail | D | M | MP-06 | — | C-1, H-1, H-2, H-3, H-7, L-9, U-2 | Overlay blueprint not placed; [WO-011](workchains/WO-011-rider-departure-truth.md) (`#33`, `#63`, `#74`, `#76`, `#99`, `#104`) |
| MP-08 | Camera, scope & lifecycle | D | M | MP-07 | — | C-5, M-14, M-15, M-19, M-20, L-2, B-1 | Overlay blueprint not placed; [PHASE-05](blueprints/PHASE-05-scope-engine.md) (`STARTED` gates `#47`/`#58`, rotation `#59`) |
| MP-09 | Rendering, styling & selection | D | M | MP-08 | — | M-4, M-12, M-13, L-4, L-5, L-7, L-8, L-9 | Overlay blueprint not placed; [PHASE-03](blueprints/PHASE-03-live-map.md) & [VISUAL-00](blueprints/VISUAL-00-overview.md) (D14 glyphs `#106`/`#121`) |
| MP-10 | Weather & radar | C | M | MP-09 | DEC-002, DEC-009 | C-4, M-3, M-18, L-1, U-7, U-8, D-3 | Overlay blueprint not placed; [PHASE-04](blueprints/PHASE-04-weather.md) & [ADR-003](ADR/003-weather-provider.md) |
| MP-11 | Rider features | D | L | MP-09 | DEC-006, DEC-007 | U-1, U-2, U-3, U-4, M-16, L-9, D-7 | Overlay blueprint not placed; [PHASE-07](blueprints/PHASE-07-transfer-intelligence.md) & [VISUAL-02](blueprints/VISUAL-02-rider-tasks.md) (step-free `#45`/`#64`, alerts `#80`) |
| MP-12 | Remote routing (OTP) | D | M | MP-11 | DEC-003 | M-11, U-6, D-6 | Overlay blueprint not placed; [OTP_DEPLOYMENT.md](OTP_DEPLOYMENT.md) & [WO-018](workchains/WO-018-otp-sdk-release-boundary.md) (OTP `#107`, MOTIS `#78`/`#122`) |
| MP-13 | Offline basemap | D | M | MP-11 | DEC-004 | U-5 | Overlay blueprint not placed; [PHASE-08](blueprints/PHASE-08-offline.md) & [WO-017](workchains/WO-017-offline-basemap-install-render.md) (MBTiles `#24`/`#32`) |
| MP-14 | SDK boundary | P | M | MP-10, MP-11, MP-12, MP-13 | — | M-23, U-8, U-10 | Overlay blueprint not placed; [PHASE-09](blueprints/PHASE-09-sdk-extraction.md) & [ATLAS_MAVEN_DISTRIBUTION.md](ATLAS_MAVEN_DISTRIBUTION.md) (`0.4.2`) |
| MP-15 | Release & build hygiene | P | M | MP-14 | DEC-005, DEC-008 | B-1, B-2, B-4, B-5, U-9, D-11, D-13, L-10 | Overlay blueprint not placed; [RELEASE.md](RELEASE.md) & [device-verification-checklists.md](reconciliation/specs/device-verification-checklists.md) |
| MP-16 | Docs truth & closeout | P | M | MP-15 | DEC-001 | D-1, D-2, D-4, D-5, D-8, D-12, D-13 | Overlay blueprint not placed; [REPO_STATE.md](REPO_STATE.md) & [2026-11-10-closure-audit.md](audits/2026-11-10-closure-audit.md) |

Some findings span phases on purpose. C-1 (service calendars) is fixed in the domain (MP-03), the
planner (MP-05) and the board (MP-07), and it closes only when all three gates pass.

## 6. Dependency graph

```mermaid
flowchart LR
  MP00[MP-00 Baseline]
  subgraph S1["Stage 1: correct core"]
    MP01[MP-01 Ingest] --> MP02[MP-02 Store and index v3] --> MP03[MP-03 Calendar and time]
    MP04[MP-04 Realtime]
    MP03 --> MP05[MP-05 Planner]
    MP04 --> MP05
  end
  subgraph S2["Stage 2: honest app"]
    MP06[MP-06 App spine] --> MP07[MP-07 Departures] --> MP08[MP-08 Camera] --> MP09[MP-09 Render]
    MP09 --> MP10[MP-10 Weather]
  end
  subgraph S3["Stage 3: rider beta"]
    MP11[MP-11 Rider features] --> MP12[MP-12 OTP]
    MP11 --> MP13[MP-13 Offline basemap]
  end
  subgraph S4["Stage 4: release candidate"]
    MP14[MP-14 SDK boundary] --> MP15[MP-15 Release] --> MP16[MP-16 Docs and closeout]
  end
  MP00 --> MP01
  MP00 --> MP04
  MP05 --> MP06
  MP09 --> MP11
  MP10 --> MP14
  MP11 --> MP14
  MP12 --> MP14
  MP13 --> MP14
  D29{{DEC-002 DEC-009}} -.-> MP10
  D67{{DEC-006 DEC-007}} -.-> MP11
  D3{{DEC-003}} -.-> MP12
  D4{{DEC-004}} -.-> MP13
  D58{{DEC-005 DEC-008}} -.-> MP15
  D1{{DEC-001}} -.-> MP16
```

## 7. Lanes and parallel work
- **Lane A, data core (MP-01 → MP-02 → MP-03 → MP-05):** strictly serial. Each phase consumes the
  previous one's contracts.
- **Lane B, realtime core (MP-04):** may run beside MP-01 to MP-03.
  - It owns `core/atlas-gtfs-realtime` plus the realtime domain and contract files.
  - It leaves the app untouched, because its new constructor parameters have defaults.
  - Confirm with `trace overlap MP-04 MP-0x` before starting it in parallel.
- **Lane D, app (MP-06 → MP-09, then MP-11):** serial, because these phases share the ViewModel,
  `MainActivity` and `MapCanvas`.
- **Lane C, weather (MP-10):** follows MP-09, because its renderer and chrome edits overlap MP-09's.
  - Its pure `core/atlas-weather` tasks are conflict-free.
  - If radar becomes urgent, a human may re-sequence the whole phase. Don't split it.
- **MP-12 and MP-13:** both are unblocked by MP-11, but they overlap in the app layer. Run them one after
  the other, in either order.
- **With one agent:** follow `trace next`. It returns the earliest eligible phase in plan order and lists
  anything else that is eligible.

## 8. Decisions (human-owned)

| ID | Question | Needed before | Recorded as |
|---|---|---|---|
| DEC-001 | Which branch is GitHub's default and the integration branch? | MP-16 | `master` — [REPO_STATE.md](REPO_STATE.md) |
| DEC-002 | Which radar source, under which license? | MP-10 | NWS alerts + RainViewer provisional — [ADR-003](ADR/003-weather-provider.md) |
| DEC-003 | Rebuild remote routing on OTP 2.x, or retire it? | MP-12 | Hybrid local-first + opt-in OTP 2.x & MOTIS/Transitous — [ADR-007](ADR/007-routing-core.md), [OTP_DEPLOYMENT.md](OTP_DEPLOYMENT.md) |
| DEC-004 | Which offline basemap format? | MP-13 | Validated MBTiles over `127.0.0.1` loopback — [REPO_STATE.md](REPO_STATE.md) (D7, `#24`/`#32`) |
| DEC-005 | Should `core/atlas-transit` be excluded from the build or deleted by the human? | MP-15 | Retired & deleted — [ADR-014](ADR/014-retire-atlas-transit.md) |
| DEC-006 | How are schedule refreshes prompted without startup network? | MP-11 | User-triggered refresh, zero startup network — [PHASE-01](blueprints/PHASE-01-transit-static.md), [PHASE-08](blueprints/PHASE-08-offline.md) |
| DEC-007 | Place search: offline stops only, or a geocoder too? | MP-11 | Offline stops from loaded GTFS feed — [REPO_STATE.md](REPO_STATE.md) |
| DEC-008 | Which release channel, and who holds the signing key? | MP-15 | Env-gated keystore in `app/build.gradle.kts`, immutable SDK Maven on `atlas-maven` — [ATLAS_MAVEN_DISTRIBUTION.md](ATLAS_MAVEN_DISTRIBUTION.md), [RELEASE.md](RELEASE.md) |
| DEC-009 | Weather forecast and traffic: build, retire, or defer? | MP-10 | Weather live (`atlas-weather`); traffic parked weather-only per locked `D10` — [DECISIONS.md](../artifact-chain/decisions/DECISIONS.md), [REPO_STATE.md](REPO_STATE.md) |

- **Overlay decision files & ADR numbering:** the 2026-11-02 overlay pre-assigned `decisions/DEC-001`–`DEC-009.md` and `ADR-015`–`ADR-023`, none of which were created in this repository. Under `docs/ADR/`, files run `001`–`011` plus `014` (`012`–`013` were never committed).
- **Live decision records in `docs/decisions/`:** [ADR-008-raptor-stidx-v5.md](decisions/ADR-008-raptor-stidx-v5.md) (D1/D5 RAPTOR + STIDX v5 design scope), [reconciliation-calls-2026-12-06.md](decisions/reconciliation-calls-2026-12-06.md) (D-M1/D-L1/D-E1 and Plan U), and [masterbook-closeout-2026-12-06.md](decisions/masterbook-closeout-2026-12-06.md) (QA D15, Geo D14), mirrored in [DECISIONS.md](../artifact-chain/decisions/DECISIONS.md).

## 9. Effort and cadence
- **Total:** sizes add up to roughly 45–65 agent sessions, or about 45–55 if DEC-003 retires OTP. A
  session is about 1–2 hours of agent work plus human review.
- **Pace:** at four sessions a week that's about three to four months. Lane B in parallel saves roughly
  two weeks.
- **Heaviest phases:**
  - MP-05, the planner, is XL. Its T1 goldens are written first, so the search is built against fixed
    expectations.
  - MP-02 (store and index) and MP-06 (app spine) are L, and both carry most of the memory and
    threading risk.

## 10. Risks

| Risk | Early signal | Mitigation |
|---|---|---|
| Real-feed memory on D2 (BLU View 5) | OOM or ANR during refresh | MP-02 streaming parse with a 512 MB JVM gate; MP-06 device check; `largeHeap` removed only after proof (MP-15) |
| Planner latency on device | > 3 s p50 on D2 | Index v3 per-stop departures, bounded access stops, rounds ≤ maxTransfers + 1 (MP-05 G3) |
| Agent drift: unowned files, fixes "in passing" | `trace diffcheck` failures | OWNED PATHS, deny rules, explicit staging, PR-REVIEW, independent review for C/H |
| Radar license | DEC-002 rules out RainViewer | IEM provider behind the same interface; radar stays out of public builds until decided |
| MapLibre bump for PMTiles changes rendering | DEVICE-SMOKE S-03 or S-09 regress | Spike first, isolated commit, no other upgrades alongside (MP-13) |
| AGP or CI upgrades break the build | CI red after a bump | One version step per commit, CI between steps (MP-15) |
| Feed changes under the tests | Real-feed counts drift | Goldens use fixtures; real-feed tests are opt-in, with tolerances |
| Decisions stall | `trace next` shows WAITING | Recommendations in each DEC; MP-14 is the hard stop |
| Protected work in `core/atlas-transit` lost | n/a | Edit deny rule; never staged; DEC-005 executed by the human only |

## 11. Definition of done (program)

> **Overlay-tools note (2026-12-16 truth pass):** `trace check`, `TRACEABILITY.md`, `AGENT_PROTOCOL.md`, standalone 17 gate reports, `DEVICE-SMOKE`, `RELEASE-READINESS`, and `DOCS-TRUTH` were part of the 2026-11-02 overlay bundle and are **not present in this repository**. Live verification uses QA D15 receipts ([docs/qa/SCHEMA.md](qa/SCHEMA.md)), [REPO_STATE.md](REPO_STATE.md), and [device-verification-checklists.md](reconciliation/specs/device-verification-checklists.md).

- [ ] CI is green on `master` in [.github/workflows/ci.yml](../.github/workflows/ci.yml) across all three jobs:
  - **Build and verify:** QA receipt emitter/validator unit tests & committed receipt validation (`docs/qa/runs/`), Geo D14 glyph fontstack gate, `test jvmTest` (with live Metro Transit GTFS fixture), 6-module `wasmJsBrowserTest`, CI QA receipt emission + artifact upload, `lint`, `assembleDebug`, 16 KB ELF page-size alignment gate (Gradle G3), `:sample:host:run`, and `publishAtlasToLocalRepo` + `sample/sdk-consumer` + `tools/atlas_maven.py verify`.
  - **GTFS validator:** pinned MobilityData `gtfs-validator` hard gate on `mini_gtfs.zip` + advisory live-feed validation.
  - **Instrumented tests:** API 34 emulator (`pixel_6`, `x86_64`) `:app:connectedDebugAndroidTest`.
  - *Not in CI:* `assembleRelease` (minified) and `apiCheck` are **not** present in `.github/workflows/ci.yml` (and instrumented tests run on the debug build in CI).
- [ ] Physical-device verification passes and is attested via QA D15 receipts (`docs/qa/runs/`) and [device-verification-checklists.md](reconciliation/specs/device-verification-checklists.md) (BLU B160V API 34 and primary-target Motorola Moto G 2025 API 36 both recorded 20/20 `:app:connectedDebugAndroidTest` + clean cold-launch smoke in [REPO_STATE.md](REPO_STATE.md); interactive manual checklist items remain tracked there).
- [ ] All architectural/product decisions locked in [DECISIONS.md](../artifact-chain/decisions/DECISIONS.md) (`D-0001`–`D-0022`) are executed through their queued work orders (specifically `D5` RAPTOR Phase C `STIDX v5` + `AtlasHost.kt` cutover and Atlas SDK `0.5.0` queued for Work Order 2) and reflected in [REPO_STATE.md](REPO_STATE.md).
- [ ] All in-repo documentation matches the live codebase and CI configuration with zero broken links.

## 12. What this plan deliberately doesn't do
- Rewrite the app, or restyle it beyond what fixes require (dark basemap, standard sheets).
- Add a database, a DI framework, analytics, accounts or API keys.
- Build traffic or fares in this pass: fares (`D6`) and traffic (`D10`) remain deferred; wheelchair step-free routing subsequently landed under Plan L (`#45`/`#64`, locked in `D-L1`).
- Touch `core/atlas-transit` (subsequently retired and deleted under [ADR-014](ADR/014-retire-atlas-transit.md); no longer present in `settings.gradle.kts` or on disk).
- Fix anything "in passing". Every change has a task, and every task has a finding.

## 13. Reading order
1. [REPO_STATE.md](REPO_STATE.md) — current `master` head, merged PRs, CI/device evidence, and open queue.
2. [brain.md](../brain.md) — knowledge index (handbooks, specs, audits, REA reports).
3. [DECISIONS.md](../artifact-chain/decisions/DECISIONS.md) — append-only decision log mirroring `docs/decisions/`.
4. [MP-05-planner.md](blueprints/MP-05-planner.md) — the active planner blueprint (RAPTOR over STIDX v5).

*(The 2026-11-02 overlay's `AGENT_PROTOCOL.md`, `TRACEABILITY.md`, `decisions/README.md`, `blueprints/MP-00-baseline.md`, and `trace` CLI are not present in this repository.)*
