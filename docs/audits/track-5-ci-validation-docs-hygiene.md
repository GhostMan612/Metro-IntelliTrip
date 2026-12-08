> Provenance: audit written 5 Dec 2026 against master 55eb754; verdict NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR. Placed in-repo 7 Dec 2026 (closeout, PR TBD); content below this line unchanged.

# Track 5 — CI / Validation / Docs-vs-Code (Pack 9 + Hygiene)

**Repo:** GhostMan612/Metro-IntelliTrip — local clone `~/workspace/repos/Metro-IntelliTrip`,
checked out on `master` @ `55eb754` (merge PR #23 `perf/stidx-v3-to-v4-transcode`), clean tree.
Default branch is `master`, NOT `main` — verified (`git log`, `git status` clean).
**Lens:** Transit / GTFS / GTFS-RT & Offline Multimodal Routing 10-Pack Masterbook
(notes `~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md`,
read in full first; Pack 9 = Validation & Routing CI).
**Date:** 2026-12-05. **Method:** read-only code + docs review. **No Gradle build or test
was run** — no Android SDK/JDK on this VM — so nothing below claims a test or build
passed. Every claim carries file:line evidence and a verified / assumed / untested label.

## 1. C9 verdict: HELD (with two corrections and one strengthening)

The source-note claim — *no `gtfs-validator` in CI, no synthetic `mini_gtfs.zip`, CI
fetches the live Metro Transit `gtfs.zip` every run, tag-pinned `@v4` actions, ETag/
Last-Modified validators are the only "validators", fixtures are in-code synthetic GTFS
plus live-feed smoke/plan tests* — **survives independent verification in full**.
Two corrections to the note's framing:

1. **The synthetic fixture is richer than "in-code synthetic GTFS" implies, and it
   already contains Pack 9's headline edge case.** `GtfsFixtures.minimalFeed`
   (`core/atlas-gtfs-static/src/commonTest/kotlin/com/intellitrip/gtfs/GtfsFixtures.kt:101-148`)
   is a 2-stop, 1-trip feed whose only trip runs `23:45:00 → 25:10:00/25:15:00`
   (`:124`), with a `calendar.txt` weekday service (`:130-133`) **and** a
   `calendar_dates.txt` REMOVED exception for 2026-07-04 (`:136-139`), plus
   `feed_info.txt` (`:140-143`). So the 25:15 post-midnight case and the holiday
   override exist as fixture *data* — what is missing is a committed `mini_gtfs.zip`
   artifact, a `gtfs-validator` run, and end-to-end *query* tests through the
   planner (see §3).
2. **The live-feed gate is fail-closed, not fail-open.** `curl -sSf` fails the step on
   any HTTP error and `test -s` fails it on an empty file
   (`.github/workflows/ci.yml`, "Fetch real-feed GTFS fixture" step), and both
   real-feed tests `fail(...)` in CI when the fixture is absent
   (`RealFeedSmokeTest.kt:32-34`, `RealFeedPlanTimeTest.kt:43-45`). A Metro Transit
   outage therefore fails CI loudly rather than silently skipping. That is the
   deliberate trade the note describes — stronger coverage, flakier gate — but the
   flake direction is red CI, not silent green.

Strengthening: the live-feed dependence is worse than "fetches every run" suggests,
because the real-feed tests assert on **feed content and wall-clock behaviour**, not
just parseability — hard-coded count floors (`RealFeedSmokeTest.kt:59-65`) and a
midday-journeys `> 0` + `< 20_000 ms` latency assertion (`RealFeedPlanTimeTest.kt:121-143`).
Any Metro schedule change, service cut, or slow runner can red the gate with no code
change. See T5-M1.

## 2. CI inventory (verified — read in full)

### `.github/workflows/ci.yml` (160 lines)

Triggers: `push: branches: [master]`, `pull_request: branches: [master]` (`:3-8`).
**No `paths:` filter, no `schedule:`/`workflow_dispatch:`.** Concurrency:
`group: ci-${{ github.ref }}`, `cancel-in-progress: true` (`:10-12`).

**Job `build` — "Build and verify", `ubuntu-latest`, 45 min, `permissions: contents: read`:**

| Step | Action / command |
|---|---|
| checkout | `actions/checkout@v4` (tag-pinned) |
| Set up JDK 21 | `actions/setup-java@v4`, `distribution: temurin`, `java-version: '21'` (tag-pinned) |
| Set up Gradle | `gradle/actions/setup-gradle@v4` (tag-pinned) |
| Fetch real-feed GTFS fixture | `curl -sSf -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip`; `test -s gtfs-metro-transit.zip`; `ls -lh`. **A failed fetch fails the job** (`-sSf` exits non-zero on HTTP error; `test -s` on empty file). |
| Unit tests and real-feed verification | `bash ./gradlew -Dintellitrip.gtfs.fixture="$GITHUB_WORKSPACE/gtfs-metro-transit.zip" test jvmTest --console=plain` |
| Android lint | `bash ./gradlew lint` |
| Assemble debug | `bash ./gradlew assembleDebug` |
| Portable JVM sample host | `bash ./gradlew :sample:host:run` |
| Published SDK external consumer | `publishAtlasToLocalRepo` then `bash ./gradlew -p sample/sdk-consumer run` |
| Portable publication contract | `python3 tools/atlas_maven.py stage …` + `verify …` + sdk-consumer run with `-PatlasMavenUrl=file://…/build/atlas-publication` |

**Job `android-tests` — "Instrumented tests", `ubuntu-24.04` (pinned; comment cites
emulator ZIP failures on ubuntu-latest/26.04), 45 min, `contents: read`:**

| Step | Action / command |
|---|---|
| checkout / JDK 21 / Gradle | `actions/checkout@v4`, `actions/setup-java@v4`, `gradle/actions/setup-gradle@v4` (all tag-pinned) |
| Enable KVM | udev rule via sudo |
| Install emulator with retry | sdkmanager 3-attempt retry loop for `emulator`, `platform-tools`, `system-images;android-34;default;x86_64` |
| Run instrumented tests | `reactivecircus/android-emulator-runner@v2` (tag-pinned), api 34, x86_64, pixel_6, boot timeout 900 s, script `bash ./gradlew :app:connectedDebugAndroidTest` |

**What CI does NOT run (verified by absence):** no `assembleRelease` / minified build,
no `apiCheck` / binary-compatibility validation, no `gtfs-validator`, no synthetic
`mini_gtfs.zip`, no `wasmJsTest` invocation (the command is `test jvmTest`; whether
the aggregate `test` task also executes the wasmJs Karma tests on this runner could
not be verified from this VM — see §7, open question OQ-1), no scheduled/nightly run,
no caching config beyond `setup-gradle` defaults.

### `.github/workflows/atlas-publish.yml` (118 lines)

Triggers: `push: tags: ["atlas-v*"]`, `workflow_dispatch` with required `version`
input. Concurrency `group: atlas-publish`, `cancel-in-progress: false`. Job `publish`,
`ubuntu-latest`, 60 min, `permissions: contents: write`. Steps: checkout `@v4`
(`fetch-depth: 0`), setup-java `@v4` (JDK 21), setup-gradle `@v4`, clean-tree check
(`test -z "$(git status --porcelain)"`), version resolution from `gradle.properties`
`atlasVersion` with tag/input cross-check (`atlas-v${VERSION}` must equal the tag),
tool versions, `publishAtlasToLocalRepo`, atlas-maven branch worktree staging,
`tools/atlas_maven.py stage` + `verify`, commit + push to `origin HEAD:atlas-maven`
(skipped when nothing changed), remote-consumer verification with 4-attempt retry
against `raw.githubusercontent.com/.../atlas-maven`.

**Pin style (verified):** all 6 action uses across both workflows are **tag-pinned,
zero SHA-pinned** — `actions/checkout@v4` (×2), `actions/setup-java@v4` (×2),
`gradle/actions/setup-gradle@v4` (×2), `reactivecircus/android-emulator-runner@v2`
(×1). Same posture as LexiForge GC-M1. See T5-m1.

### `gtfs-validator` / `mini_gtfs` grep (verified)

`grep -ri "gtfs-validator|mini_gtfs|mini-gtfs"` across `*.kt`, `*.kts`, `*.yml`,
`*.md`, `*.py` returns **zero hits**. No MobilityData validator anywhere in repo,
CI, or docs. The only "validators" are `FeedValidators` (ETag/Last-Modified)
(`core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StaticFeedSnapshotStore.kt:29`,
used in `StaticFeedRefresher.kt:55,71,162,188,289,304,322,379`).

## 3. Pack 9 edge-case matrix — what is pinned, what is not (verified)

| Pack 9 edge case | Status | Evidence |
|---|---|---|
| `25:15` / `25:30` parses as integer seconds, never wraps | **Pinned** | `GtfsServiceTime.parse("25:30:00") == 91800`, `core/atlas-domain/src/commonTest/kotlin/com/intellitrip/domain/GtfsServiceTimeTest.kt:18`; `GtfsServiceTime.kt` (MAX 99:59:59, never `LocalTime`). `25:30` board resolution pinned in `app/src/test/java/com/intellitrip/ui/DepartureBoardTest.kt:296-299,326`; planner conversion pinned in `core/atlas-routing/src/commonTest/kotlin/com/intellitrip/routing/StaticNetworkPlannerTest.kt:143-152` (`serviceTimesConvertAcrossMidnight`, on non-DST date 2026-10-05). Fixture data has `25:10/25:15` (`GtfsFixtures.kt:124`). |
| Overnight query: Friday 25:15 queried Sat 00:50 | **Board yes, planner NO** | Board: `DepartureBoard.resolveServiceTime` tries `-1..+1` service days (`app/src/main/java/com/intellitrip/ui/DepartureBoard.kt:334-355`); `IntelliTripViewModel.nearbyDepartures` mirrors the `-1..+1` window (`app/src/main/java/com/intellitrip/IntelliTripViewModel.kt:899-902`). **Planner: single `serviceDate = earliest.toLocalDateTime(effectiveZone).date`** (`core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt:229`), all service checks against that one date (`:482-499`). A 00:50 Saturday plan never sees Friday-service 25:xx trips. No test pins an overnight planner query. See T5-M2. |
| DST spring-forward / fall-back (noon-minus-12h) | **NOT pinned; anchor absent; conversion is DST-wrong** | Zero `noon` hits in domain/static code. The only service-time→instant conversion is `GtfsServiceTime.instantOn` (`StaticNetworkPlanner.kt:1177-1182`): `date.atStartOfDayIn(zone) + seconds.seconds` — absolute-duration addition from local midnight. On spring-forward Sunday 2026-03-08 in America/Chicago, midnight CST + 25:30 absolute = 02:30 CDT Monday, but GTFS 25:30 on Sunday's service day is 01:30 CDT Monday — **off by one hour**. Fall-back mirrors the error the other way. No DST test exists anywhere (zero `DST`/`Daylight`/spring-forward hits in tests; only `OpenTripPlannerRoutingProviderTest.kt:133` mentions a CST offset in passing). See T5-M3. |
| Holiday override (`calendar_dates.txt` 1/2) | **Pinned at calendar level only** | `ServiceCalendar.isActive` implements ADDED-outside-row / REMOVED-inside-row (`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/ServiceCalendar.kt:23-37`); pinned in `core/atlas-domain/src/commonTest/kotlin/com/intellitrip/domain/ServiceCalendarTest.kt:31-48` (`removedExceptionDeactivatesWeekday`, `addedExceptionActivatesSaturday`). No end-to-end test plans/boards a holiday-overridden trip. |
| Stale RT (`header.timestamp` > TTL → static fallback) | **Pinned at board level, 120 s not 180 s** | `DepartureRealtimeTest.stalePredictionFallsBackToSchedule` (`app/src/test/java/com/intellitrip/DepartureRealtimeTest.kt:100-102`): update 121 s old → null. `MAX_PREDICTION_AGE_SECONDS = 120L` (per C3 in the source notes). No feed-level TTL test (C3 gap, other track). |
| CANCELED RT trip excluded from itineraries | **Pinned at board level only; planner exclusion untested** | Board: `DepartureRealtimeTest.canceledTripIsAnExplicitState` (`:118-122`); `DepartureBoardTest.kt:179-185`. Routing tests: the only `CANCELED` hits are `TransferConfidenceScorerTest.kt:173,235` (confidence scoring of a leg), **not** itinerary exclusion. No test asserts a canceled trip never appears in a planned journey. |
| Pareto itinerary test (faster 1-transfer vs slower 0-transfer; dominated pruned) | **Absent — no target exists** | Zero `pareto`/`dominated` hits in any `.kt`. The planner is a candidate-search planner (`StaticNetworkPlanner`), not RAPTOR: results are `sortedBy { arrival }` and `take(maxJourneys)` (`StaticNetworkPlanner.kt:258-268`), `maxTransfers` default 1 (`:294`), 1–2 transfer search. No rounds, no Pareto set. MP-05's gate "rounds ≤ maxTransfers + 1 (MP-05 G3)" is a plan aspiration, not code. See T5-M4. |

## 4. Swap gate — before replacing a working offline feed (verified, partial)

What exists (strong half): parse + validate **before** activation, with rejection
leaving the active snapshot untouched. `StaticFeedRefresher.activate`
(`core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StaticFeedRefresher.kt:139-166`)
stages the payload, parses via `GtfsStaticParser.parseFromZip`, and only then calls
`store.activateStaged`; any parse exception → `abortRefresh` + `Rejected`
(same in `refreshBlocking`, `:322-378`). Validators are recorded only after
activation (`:162-164`, `:375`). Pinned by
`StaticFeedRefreshTest.invalidPayloadDoesNotReplaceActiveSnapshot` (`:123-132`)
and `refreshActivatesValidatedSnapshot` (`:32-48`). Atomic swap + one retained
fallback verified: `RETAINED_SUPERSEDED_SNAPSHOTS = 1`
(`StaticFeedSnapshotStore.kt`, companion) and the OFFLINE_MODEL account of the
pointer swap matches the store. `validators.properties` temp-file + move verified:
`recordValidators` writes `$VALIDATORS_FILE.<token>.tmp` then `store.move(temp, target, …)`
(`StaticFeedSnapshotStore.kt:519-533`) — note the move is called with `atomic = false`,
so the "moved into place" claim is true but not an atomic move; minor nuance, not a finding.

What is missing (Pack 9's gate, verbatim: row counts, valid `feed_end_date`,
`integrity_check`):

- **No row-count minimums.** `GtfsStaticParser.parseFromZip` requires only that
  `routes.txt`, `stops.txt`, `trips.txt`, `stop_times.txt` be *present*
  (`GtfsStaticParser.kt:142-148`); empty tables parse fine. `validateReferences`
  (`:555-584`) checks only referential integrity (trip→route/shape, stop_time→stop);
  a feed with zero routes, zero stops, zero trips, zero stop times passes validation
  and activates. (A truncated ZIP fails earlier at the ZIP/CRC layer — the hole is a
  well-formed but empty/depleted feed, e.g. a publisher-side bad export.)
- **No `feed_end_date` check; `feed_info.txt` is never read.** Zero `feed_info` /
  `feedInfo` hits in `commonMain`. `validTo` is derived from calendar dates only
  (`StaticFeedRefresher.deriveMetadata`, `:174-193`). Nothing rejects activation of
  an already-expired feed: `validTo` is recorded and surfaced as staleness
  (`StalenessModel.kt:29-30,55`, `JvmOffline.kt:26-27`) but never enforced at the
  activation gate. OFFLINE_MODEL.md's "stale or superseded feeds are never silently
  activated" is therefore overstated for the *expired* case — an expired feed is
  activated, then reported EXPIRED at load. See T5-M5.
- **`integrity_check` is N/A by architecture** (STIDX binary index, not SQLite —
  C4 in the source notes); the equivalent would be a STIDX checksum/row-count
  verification at activation, which does not exist either.

## 5. Master plan verification (verified)

Read in full: `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md` (baseline `master` @
`5032833`, 17 phases MP-00–MP-16, 9 decisions DEC-001–DEC-009).

- **MP-03/MP-04/MP-05 sequencing as written:** phase map (`§5`) has MP-05 "Planner
  rebuild (RAPTOR-lite)", size **XL**, Lane **A**, **Depends MP-03, MP-04**; §7 states
  "Lane A, data core (MP-01 → MP-02 → MP-03 → MP-05): strictly serial" and
  "MP-04 … may run beside MP-01 to MP-03". The sequencing claim itself is coherent
  and matches the dependency graph in §6. **But it is unverifiable against execution:**
  none of the 17 blueprint files the plan links (`blueprints/MP-00-baseline.md` …
  `blueprints/MP-16-docs-closeout.md`) exists — `docs/blueprints/` contains only
  `PHASE-00`–`PHASE-09`, `VISUAL-*`, `KMP-01-migration.md` and one audit plan — and
  neither `docs/recovery/` (where the plan says its links are relative to) nor
  `docs/decisions/` (DEC-001–DEC-009 targets) exists at all. All 17 phase links and
  all 9 decision links are broken. There is no phase-status tracker in the repo
  (closure audit `docs/audits/2026-11-10-closure-audit.md` contains zero `MP-` mentions),
  and `git log` contains no MP-03/MP-04/MP-05 commits. The plan is a standalone
  recovery document, not a live tracker. See T5-M7.
- **"rounds ≤ maxTransfers + 1 (MP-05 G3)" gate (§10, Risks table):** not current code.
  The planner has no rounds (§3, Pareto row). It is an MP-05 acceptance gate for work
  that has not been built; the plan does not claim otherwise, but nothing in the repo
  marks MP-05 as done, in-progress, or not-started. A reader cannot tell from the repo
  whether MP-03/MP-04 are done either, except by reading code: service calendar
  (`ServiceCalendar.kt`) and realtime adapter exist and are tested; RAPTOR does not.
- **Plan §11 Definition of Done vs actual CI (verified mismatch):** the DoD requires
  "CI is green … unit tests, lint, `assembleDebug`, **`assembleRelease` (minified),
  `apiCheck`, the SDK consumer smoke, the sample host, and instrumented tests on both
  the debug and the minified build." CI has unit tests, lint, `assembleDebug`, the
  consumer smoke, the sample host, and instrumented tests on debug only — **no
  `assembleRelease`, no `apiCheck`, no minified instrumented run** (grep over
  `.github/workflows/` returns nothing for those). The DoD is therefore unmet on its
  own terms, and §2 item 7 ("CI builds the minified release and freezes the SDK's
  public API") and item 8 ("Every document describes the code as it is today") are
  both false today (see also T5-m2 version drift). See T5-M7.
- **Plan §3 "No database layer" vs code:** consistent — STIDX binary index, no SQLite
  timetable (C4). **Plan §12 "Build traffic, fares or accessibility-aware routing …
  for DEC-009 or later":** consistent — no traffic/fares in code (C7/C13 in source notes).
- **DEC-005 note:** plan §8/§10 says "`core/atlas-transit` … DEC-005 executed by the
  human only" / "Protected work in `core/atlas-transit` lost — n/a". The module is in
  fact deleted (ADR-014, noted in AGENTS.md and README.md) — the plan's protective
  language is stale relative to that deletion, but the deletion itself is documented
  elsewhere. Minor; folded into T5-M7.

## 6. Docs-vs-code (verified, each claim checked)

### AGENTS.md — mostly accurate; two staleness items

- **Verified accurate:** module list (`app/`, all `core/atlas-*`, `sample/host/`,
  `core/atlas-transit/` deleted) matches `settings.gradle.kts` includes plus
  `core/atlas-map-web` and `core/atlas-web-spike`, which AGENTS.md omits from its
  list but which exist and are included (see §7). Build/test/lint commands match the
  workflows. Real-feed verification section is accurate, including the fail-closed
  CI behaviour ("In CI (or with an explicit fixture property), missing feed data
  fails the gate" — matches `RealFeedSmokeTest.kt:32-34`).
- **JDK wording (verified consistent, not a mismatch):** AGENTS.md says "Requires a
  JDK 17 toolchain (`jvmToolchain(17)`)"; CI sets up JDK 21. Consistent: 21 is the
  Gradle JVM, 17 is the compile toolchain (`core/atlas-*/build.gradle.kts:41`
  `jvmToolchain(17)`, Foojay auto-provision per `settings.gradle.kts`).
- **"Phases 00-09 are closed"** (AGENTS.md, Phase status) refers to the old
  `docs/blueprints/PHASE-00…09` series, not the master plan's MP-00…MP-16. The two
  numbering schemes coexist without a mapping anywhere in the repo; a reader cannot
  tell which "Phase 06" is meant (blueprint `PHASE-06-routing.md` vs MP-06 app spine).
  Minor; see T5-m4.

### docs/OFFLINE_MODEL.md — verified accurate on every checkable claim

- ETag/Last-Modified conditional refresh, 304-keeps-snapshot, validators replaced on
  304, validators recorded only after activation, atomic replacement, active + 1
  fallback retained: all match `StaticFeedRefresher.kt` and `StaticFeedSnapshotStore.kt`
  (see §4; one nuance: the validators file move uses `atomic = false`,
  `StaticFeedSnapshotStore.kt:532`).
- `validators.properties` beside the snapshot: `StaticFeedSnapshotStore.kt:557`.
- PMTiles 127-byte header validation: `PmtilesFormat.kt:62` (`HEADER_BYTES = 127`),
  magic/version/offsets/counts checks (`:64-128`); rejects MBTiles/SQLite with an
  explicit message (`:65,68-72`).
- Style must be JSON object version 8 with `pmtiles://` source, < 2 MiB:
  `BasemapStyleValidator.kt:8,50,144` (`MAX_STYLE_BYTES = 2 * 1024 * 1024`, `:21`).
- 2 GiB archive limit: `BasemapImport.kt:27` (`MAX_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024`).
- MapLibre pinned `11.13.5`: `core/atlas-map-android/build.gradle.kts:23`.
- "No package is bundled": consistent with repo (no `.pmtiles`/`.mbtiles` committed;
  `.gitignore` excludes `*.zip`; `git status` clean).
- One overstatement (folded into T5-M5): "Offline snapshots record … version/hash,
  and activation/swap metadata so stale or superseded feeds are never silently
  activated" — expiry is recorded, not enforced at activation.

### docs/DATA_SOURCES.md — accurate as a source list; two entries are docs-only

- All six Metro Transit URLs match code usage: static `gtfs.zip` (CI fetch + tests +
  `WebProduction.kt:52`), RT `vehiclepositions.pb` / `tripupdates.pb` / `alerts.pb`
  (`PollingGtfsRealtimeClientTest.kt:23-25`). OTP hybrid topology matches ADR-007 and
  code. RainViewer `radar.past`-only + nowcast-dropped + path-join rule matches the
  provider code per the source notes (not re-verified in this track beyond the URL
  list). NWS User-Agent requirement is a docs claim, not verified here (assumed).
- **GTFS-Flex (`https://svc.metrotransit.org/mtgtfs/gtfs-flex.zip`) and NexTrip
  Swagger are listed but never consumed by any code** — zero `gtfs-flex` / `nextrip`
  hits in `core/` or `app/src`. They are pointers, not live dependencies; the doc
  does not claim they are used, so this is drift-by-omission only. See T5-m3.
- "Traffic (future) — MnDOT … research official developer API before implementation"
  (`DATA_SOURCES.md:47-48`): accurate — zero `traffic` hits in any `.kt` (C13).

### README.md / LICENSE — version drift (verified)

- `README.md:33` says the SDK publishes as `com.intellitrip.atlas:0.2.0`; actual
  `atlasVersion=0.3.3` (`gradle.properties:3`), and tags `atlas-v0.3.0` through
  `atlas-v0.3.3` exist. Same stale `0.2.0` in `docs/SDK_INTEGRATION.md:19`,
  `docs/ATLAS_MAVEN_DISTRIBUTION.md:3,13,27,64,101`, `docs/PLAY_TRACK.md:43-44`.
  The distribution doc's "Status: implemented for the `0.2.0` SDK line" is therefore
  two minor versions behind the published line. See T5-m2.
- LICENSE is Apache 2.0 (full text, `LICENSE:1-5`); README's "Apache 2.0. See
  `LICENSE`" matches; the POM license block in root `build.gradle.kts` also says
  Apache 2.0. Consistent. The README sentence "Verify the choice with yourself
  before publicly publishing the SDK" is advisory, not a factual claim.
- README "Status" section: "Phases 00-09 are closed. Recent KMP/browser work has
  unresolved release gates: real-feed CI, browser realtime decoding/durable restore,
  complete rider controls, and external OTP, RainViewer and Play verification."
  Accurate in substance (real-feed CI exists but is live-dependent; the other gates
  are outside this track). "The active development branch is `master`; GitHub's older
  default `main` still contains only the original README" — consistent with the
  master-plan DEC-001 question being unresolved in-repo; not independently verified
  against the remote (no fetch in this read-only track — assumed).

## 7. Hygiene sweep (verified)

- **Stubs / TODOs / FIXMEs / placeholders:** `grep -rn "TODO|FIXME|XXX|HACK|NotImplementedError|notImplemented|placeholder|PLACEHOLDER|stub"` over `*.kt`/`*.kts` returns **zero TODO/FIXME/XXX/HACK/NotImplementedError**. The `stub`/`placeholder` hits are all legitimate, documented seams, not unfinished work:
  - wasmJs stubs that fail loudly by design: `core/atlas-gtfs-realtime/src/wasmJsMain/kotlin/com/intellitrip/gtfsrt/UrlGtfsRealtimeFetcher.kt:8`, `core/atlas-offline/src/wasmJsMain/kotlin/com/intellitrip/offline/OfflineFileStore.wasmJs.kt:4,9`, `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/GtfsFeedAcquirer.kt:9`, `core/atlas-weather/src/commonMain/kotlin/com/intellitrip/weather/WeatherHttpClient.kt:23,35`, `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt:206` (wasmJs decoder stub).
  - Test fakes named `"stub"` as provider IDs (`AtlasEngineTest.kt:147`, `HybridRoutingProviderTest.kt:40,51,60,79,101,123,144,166`) — test-only.
  - `STYLE_PLACEHOLDER = ""` (`OfflineBasemapStore.kt:360,411`) — an empty-string sentinel, not an unfinished feature.
  - URL-template `{z}/{x}/{y}/{color}/{options}` placeholders (`RainViewerRadarProvider.kt:106`) — template syntax, not a stub.
- **Commented-out code:** ~802 `//` comment lines across `.kt` files; sampled hits are explanatory prose, not commented-out code blocks of substance (e.g. `PortableFeedDecoder.kt:310` field-number note, `StaticNetworkPlanner.kt:855` algorithm note). No disabled feature blocks found.
- **Dead code:** no dead module found. `atlas-web-spike` is a named spike but is live
  in the build (included in `settings.gradle.kts:47`, has jvm+wasmJs targets,
  `core/atlas-web-spike/build.gradle.kts:10,24`, tests, and a vendored MapLibre web
  shell). Whether a spike belongs in the default build is a product decision, not
  a hygiene defect — noted, not filed as a finding.
- **settings.gradle.kts vs directories (verified, no mismatch):** every `include`
  (`:app`, 12 `core/atlas-*` incl. `atlas-map-web` and `atlas-web-spike`,
  `:sample:host`) has a matching directory; every directory under `core/` and
  `sample/` is included **except** `sample/sdk-consumer`, which is intentionally a
  separate Gradle build with its own `settings.gradle.kts`
  (`sample/sdk-consumer/settings.gradle.kts`, `FAIL_ON_PROJECT_REPOS`, resolves the
  Atlas repo from `../../build/atlas-maven` by default). `core/atlas-transit/` is
  correctly absent (deleted per ADR-014). The task's question about `atlas-map-web` /
  `atlas-web-spike` resolves as: both exist, both are real, both are in the build.
- **Dependency pins of note (verified):** no version catalog (`gradle/libs.versions.toml`
  absent — only `gradle/wrapper/` exists). Pins are inline: AGP `8.7.3`, Kotlin
  `2.1.20` (android/jvm/compose/multiplatform), Gradle wrapper `8.10`
  (`gradle/wrapper/gradle-wrapper.properties`), MapLibre Android `11.13.5`,
  Foojay resolver convention `0.8.0` (`settings.gradle.kts`), JDK toolchain 17 with
  CI Gradle JVM 21. No SHA pins anywhere (workflows or Gradle). A `kotlin-js-store/yarn.lock`
  sits at the repo root (tracked — `git status` clean); it is a KMP/JS artifact with
  no README pointer explaining it — trivial clutter, see T5-m5.
- **`.gitignore`:** excludes `*.zip`, so the CI-fetched `gtfs-metro-transit.zip`
  cannot be committed accidentally; `*.jks`/`*.keystore` excluded. Sound.

## 8. Findings

### MAJOR

**T5-M1 — CI is live-feed-dependent: any Metro Transit outage or feed change reds
every push/PR (verified).**
`ci.yml` fetches `https://svc.metrotransit.org/mtgtfs/gtfs.zip` on every run with a
hard-fail gate, and the two real-feed tests assert feed content (count floors
`RealFeedSmokeTest.kt:59-65`: routes > 100, stops > 1,000, trips > 1,000, stop times
> 10,000) and wall-clock behaviour (midday journeys > 0, plan < 20 s,
`RealFeedPlanTimeTest.kt:121-143`). A feed outage, a bad publish, a service cut, or
a slow runner fails CI with zero code changed. There is no committed fallback fixture,
no cached-fixture step, and no `schedule:` run to distinguish "feed changed" from
"code broke". This is the exact failure mode Pack 9 warns about ("never test transit
logic only against a live agency URL"), adopted deliberately per C9 — but the
deliberateness is not recorded anywhere in the repo (no comment in `ci.yml`, no ADR);
a future reader sees only a flaky gate.

**T5-M2 — Planner has no yesterday-service-day search; overnight trips are invisible
to planning 00:00–04:00 (verified, untested edge, correctness risk).**
`StaticNetworkPlanner.planWithRealtime` uses one `serviceDate` — the departAt date
(`StaticNetworkPlanner.kt:229`) — and every service check is against it (`:482-499`).
A Saturday 00:50 plan never considers Friday-service 25:15 trips, even though the
fixture contains exactly such a trip (`GtfsFixtures.kt:124`) and the board handles
it (`DepartureBoard.kt:334-355`, `IntelliTripViewModel.kt:899-902`). Pack 9's
"Friday 24:45 → 25:15 queried Sat 00:50, returned cleanly" case is therefore
satisfied on the board and silently wrong in the planner. No test pins an overnight
planner query.

**T5-M3 — No noon-minus-12h DST anchor; service-time conversion is off by one hour on
DST transition days, with no DST test (verified, untested edge, correctness risk).**
`instantOn` is `date.atStartOfDayIn(zone) + seconds.seconds`
(`StaticNetworkPlanner.kt:1177-1182`). On spring-forward Sunday 2026-03-08
(America/Chicago) that yields 02:30 CDT Monday for a 25:30 Sunday-service trip whose
correct local time is 01:30 CDT; fall-back errs the other way. The only DST-adjacent
pins are a non-DST date (2026-10-05, `StaticNetworkPlannerTest.kt:143-152`) and a CST
offset comment (`OpenTripPlannerRoutingProviderTest.kt:133`). Pack 1's noon-minus-12h
rule (C10's open question) resolves as: **not implemented anywhere**.

**T5-M4 — No Pareto test and no RAPTOR to test; MP-05's G3 gate has no code target
(verified).**
Zero `pareto`/`dominated` hits in any `.kt`. The planner sorts by arrival and takes
the first N (`StaticNetworkPlanner.kt:258-268`) with no dominance pruning, and has no
rounds at all — so the master plan's "rounds ≤ maxTransfers + 1 (MP-05 G3)" gate
(`Metro-IntelliTrip-Master-Plan-2026-11-02.md:107` / §10) cannot be evaluated against
current code. Pack 9's Pareto CI assertion is unimplementable until MP-05 lands;
until then there is no test that would catch a dominated itinerary being returned.

**T5-M5 — Swap gate is incomplete: a well-formed but empty or expired feed would
activate (verified).**
Parse+validate-before-activation and atomic swap are built and test-pinned (§4), but
the gate has no row-count minimums (empty `routes`/`stops`/`trips`/`stop_times`
tables pass `validateReferences`, `GtfsStaticParser.kt:555-584`), no `feed_end_date`
check (`feed_info.txt` is never read by the parser — zero hits in `commonMain`),
and no expiry rejection at activation (`validTo` is derived from calendar dates,
`StaticFeedRefresher.kt:174-193`, recorded, and only surfaced as EXPIRED staleness
at load). The last line of defence for the offline rider currently accepts a
zero-row feed. (Probability is low — Metro's publisher would have to ship a
well-formed empty feed — but the gate is the cheap place to catch it, and Pack 9
names exactly these three assertions.)

**T5-M6 — CI trigger gap: PRs not based on `master` get no CI (verified).**
`ci.yml` triggers only on `push`/`pull_request` with `branches: [master]`. A PR
whose base is any other branch (feature→feature, release branch, docs branch)
runs zero checks, silently — the same M7 pattern already filed against LexiForge
(GC-M7) and Tagger (M7). Combined with no `schedule:` trigger, feed drift is only
caught when someone pushes to master or opens a master-based PR.

**T5-M7 — Master plan is drifted from reality: all phase/decision links broken,
DoD unmet on its own terms (verified).**
`docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md` links 17 blueprints under
`blueprints/MP-*.md` and 9 decisions under `decisions/DEC-*.md`; none of those files
exists (`docs/blueprints/` has no `MP-*` files; `docs/recovery/` and `docs/decisions/`
do not exist). Its §11 DoD requires CI to run `assembleRelease` (minified),
`apiCheck`, and instrumented tests on both debug and minified builds — none of which
exists in `.github/workflows/` (verified by grep). §2 item 7 (minified release +
frozen SDK API from CI) and item 8 ("Every document describes the code as it is
today") are false today. The plan's MP-03/MP-04/MP-05 sequencing is coherent as
written, but with no blueprints, no status tracker, and no MP commits, the repo
cannot show whether any MP phase is done — the plan is a frozen recovery document,
not a live program tracker.

### MINOR

**T5-m1 — All workflow actions tag-pinned, zero SHA-pinned (verified).**
6 uses: `actions/checkout@v4` (×2), `actions/setup-java@v4` (×2),
`gradle/actions/setup-gradle@v4` (×2), `reactivecircus/android-emulator-runner@v2`.
Matches the repo's standing SHA-pin decision context (Glenn's call); a supply-chain
hardening gap, not a correctness issue.

**T5-m2 — SDK version drift in docs: `0.2.0` stated, `0.3.3` published (verified).**
`README.md:33`, `docs/SDK_INTEGRATION.md:19`, `docs/ATLAS_MAVEN_DISTRIBUTION.md:3,13,27,64,101`,
`docs/PLAY_TRACK.md:43-44` all say `0.2.0`; `gradle.properties:3` says `atlasVersion=0.3.3`
and tags `atlas-v0.3.0`–`atlas-v0.3.3` exist. A consumer following the docs pins a
superseded line.

**T5-m3 — `DATA_SOURCES.md` lists GTFS-Flex and NexTrip as if live; neither is
consumed by code (verified).**
Zero `gtfs-flex` / `nextrip` hits in `core/` or `app/src`. Harmless pointers, but
undisclosed as unused — a reader cannot tell they are research notes, not
dependencies.

**T5-m4 — Two phase-numbering schemes coexist with no mapping (verified).**
AGENTS.md / README.md "Phases 00-09 are closed" refers to `docs/blueprints/PHASE-00…09`;
the master plan uses MP-00…MP-16. No file maps one to the other, so "Phase 06" is
ambiguous (blueprint `PHASE-06-routing.md` vs MP-06 app spine).

**T5-m5 — CSV reader has no BOM strip and no UTF-8 decode; non-ASCII text is
mojibake, a BOM breaks the first header (verified, latent).**
All GTFS tables go through `GtfsCsv.forEachRow` → `ByteRecordReader`
(`GtfsCsv.kt:88-128`), which decodes byte-by-byte (`bytes[index].toInt().toChar()`,
`:99`) — Latin-1 per byte, not UTF-8 — with zero `\uFEFF`/BOM handling anywhere in
`core/`. A UTF-8 BOM prepends three garbage chars to the first header name
(`stop_id` lookup → -1); a non-ASCII stop name (e.g. accented characters) decodes
to mojibake. Latent today — the live feed evidently parses in CI — and invisible to
tests because every fixture is ASCII-only. (Adjacent to C11; the fix belongs to the
ingest track, the fixture gap belongs here.) The codebase knows proper UTF-8 decode
(`decodeToString()` is used in `StopTimeIndex.kt:349,399,430,475` and
`StaticFeedSnapshotStore.kt:541`) — just not in the CSV path.

**T5-m6 — `kotlin-js-store/yarn.lock` at the repo root is unexplained clutter
(verified).**
Tracked (tree is clean), no README/AGENTS pointer. Trivial; either document it or
move it under the owning module.

### Verified clean (not findings)

- Zero TODO/FIXME/XXX/HACK/`NotImplementedError` in `.kt`/`.kts`; wasmJs stubs fail
  loudly by design (§7).
- `settings.gradle.kts` matches the directory tree exactly (§7); `sample/sdk-consumer`
  is a separate build by design; `atlas-transit` correctly absent.
- OFFLINE_MODEL.md's checkable claims (ETag/304 contract, PMTiles 127-byte header,
  style v8 / 2 MiB, 2 GiB archive, MapLibre 11.13.5, `validators.properties`,
  active + 1 fallback) all match code (§6).
- Holiday override is unit-pinned (`ServiceCalendarTest.kt:31-48`); stale-RT fallback
  is pinned at 120 s (`DepartureRealtimeTest.kt:100-102`); CANCELED is pinned as an
  explicit board state (`DepartureRealtimeTest.kt:118-122`).
- LICENSE/README/POM agree on Apache 2.0.

### Open questions (untested — could not be verified from this VM)

- **OQ-1:** Does CI's aggregate `test` task execute the wasmJs (Karma) tests for
  `atlas-web-spike` / `atlas-map-web`, or only JVM tests? No karma/node config was
  found in either module's `build.gradle.kts`; confirm in a CI log.
- **OQ-2:** Is CI actually green on `55eb754`? No run was executed or inspected here;
  all CI claims are static (workflow text + test code), not run evidence.
- **OQ-3:** README's "GitHub's older default `main` still contains only the original
  README" was not verified against the remote (no fetch in this read-only track).

## 9. Draft-plan sketches (one per MAJOR; Glenn is sole merge authority — none of this is built)

### P-T5-M1 — Synthetic `mini_gtfs.zip` + `gtfs-validator` in CI (Pack 9, D8)
- **Scope:** commit a 20-stop synthetic `mini_gtfs.zip` (extend `GtfsFixtures.minimalFeed`
  or add a `src/jvmTest/resources/` zip: 2 routes, overnight 25:15 trip, DST dates,
  holiday override, frequencies, transfers); add a CI step running MobilityData
  `gtfs-validator` on it **and** on the downloaded live feed (validator output as an
  artifact, non-blocking at first, blocking once green); add a `RealFeed*` fallback so
  a live-fetch failure skips the live tests but the synthetic suite still gates.
- **Files:** `core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip` (new),
  `.github/workflows/ci.yml` (fetch step → tolerant download + validator step),
  new `MiniGtfsTest.kt` (new), `docs/DATA_SOURCES.md` (fixture note).
- **Acceptance:** `curl` failure no longer fails the whole build job; validator runs
  on both fixtures; synthetic suite passes offline (`-Dintellitrip.gtfs.fixture` unset,
  no network). **Verification:** JVM/host-testable (`./gradlew test jvmTest` with
  network disabled); CI log shows validator step green.

### P-T5-M2 — Yesterday-service-day search in the planner (overnight query)
- **Scope:** in `StaticNetworkPlanner.planWithRealtime`, when `departAt` is in the
  00:00–04:00 window (or always), also build a `SearchContext` for `serviceDate - 1`
  and consider trips whose `instantOn(yesterday)` falls in the departure window;
  keep the single-date fast path otherwise. Mirror the board's `-1..+1` rule.
- **Files:** `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt`
  (`planWithRealtime` ~`:229`, `SearchContext` ~`:482`), new test in
  `StaticNetworkPlannerTest.kt` (Saturday 00:50 plan returns Friday-service 25:15 trip).
- **Acceptance:** the Pack 9 case (Friday 24:45→25:15 queried Sat 00:50) returns the
  trip; no regression on daytime plans (existing suite green).
  **Verification:** JVM/host-testable (`:core:atlas-routing:jvmTest`).

### P-T5-M3 — Noon-minus-12h DST anchor + DST tests
- **Scope:** replace `instantOn`'s `atStartOfDayIn + seconds` with the book's anchor
  (local noon minus 12 h + `seconds`), in `StaticNetworkPlanner.kt:1177-1182` and
  audit the same pattern in `DepartureBoard.resolveServiceTime`
  (`DepartureBoard.kt:334-355`); add DST tests: spring-forward 2026-03-08 and
  fall-back 2026-11-01 service-day conversions for a 25:30 trip, asserting 01:30
  local the next day in both cases.
- **Files:** `StaticNetworkPlanner.kt`, `DepartureBoard.kt`, `StaticNetworkPlannerTest.kt`,
  `DepartureBoardTest.kt` (new DST cases).
- **Acceptance:** 25:30 on DST-transition service days resolves to 01:30 local next
  day; existing 25:30 tests still pass. **Verification:** JVM/host-testable
  (pure `kotlinx.datetime`, no device).

### P-T5-M4 — Pareto pruning + Pareto CI test (depends on MP-05 / D5)
- **Scope:** depends on Glenn's D5 (RAPTOR-lite vs keep StaticNetworkPlanner + OTP).
  If RAPTOR-lite proceeds: implement rounds with Pareto set per stop (arrival vs
  transfers) and the G3 gate (rounds ≤ maxTransfers + 1); add the Pack 9 CI test
  (faster 1-transfer vs slower 0-transfer both returned; strictly dominated
  itinerary pruned). If the hybrid stays: implement dominance pruning over the
  candidate journeys returned by `buildOptions` and pin it with the same test.
- **Files:** `core/atlas-routing/.../StaticNetworkPlanner.kt` (or new RAPTOR module
  per MP-05), `StaticNetworkPlannerTest.kt` (Pareto cases).
- **Acceptance:** both Pareto-optimal options returned; a strictly dominated option
  (slower AND more transfers) never returned. **Verification:** JVM/host-testable.

### P-T5-M5 — Complete the swap gate (row counts + feed validity)
- **Scope:** in `StaticFeedRefresher.activate` (both `activate` and the
  `refreshBlocking` Updated branch), after successful parse and before
  `activateStaged`, assert: `routes`, `stops`, `trips` non-empty and stop-time rows
  > 0 (thresholds: > 0, or feed-relative floors); reject (keep active snapshot) when
  `validTo` (derived) is before today; parse `feed_info.txt` `feed_end_date` when
  present and prefer it over the calendar-derived `validTo`. Add tests:
  empty-tables feed rejected, expired feed rejected, `feed_info.txt` end date honoured.
- **Files:** `GtfsStaticParser.kt` (parse + expose `feed_info.txt`), `StaticFeedRefresher.kt`
  (`:139-166`, `:322-378`), `StaticFeedRefreshTest.kt` (new rejection cases).
- **Acceptance:** empty/expired fixtures are `Rejected` and the previous snapshot
  stays active; valid feeds still activate. **Verification:** JVM/host-testable
  (`:core:atlas-gtfs-static:jvmTest`).

### P-T5-M6 — Close the CI trigger gap (M7 twin)
- **Scope:** remove `branches: [master]` from the `pull_request` trigger (or add all
  likely bases), so any PR gets CI; add a `schedule:` (weekly) run so feed drift is
  caught without a push. Same fix shape as LexiForge GC-M7 / Tagger M7 — but note
  this repo's token cannot touch `.github/workflows/*` from this VM (per standing
  lesson), so the workflow edit needs Glenn's browser/laptop or a token with workflow
  scope.
- **Files:** `.github/workflows/ci.yml` (`:3-8` only).
- **Acceptance:** a PR based on a non-master branch shows a CI run; weekly scheduled
  run appears in Actions. **Verification:** observable in GitHub Actions, not
  JVM-testable.

### P-T5-M7 — Master-plan truth pass (MP-16 / docs closeout)
- **Scope:** either create the 17 `blueprints/MP-*.md` + 9 `decisions/DEC-*.md` files
  the plan links (with honest status: done / in-progress / not-started per code),
  or rewrite the plan's links to the artefacts that actually exist
  (`docs/blueprints/PHASE-*.md`, `docs/ADR/`, `docs/workchains/`); correct §11 DoD
  to match CI (drop `assembleRelease`/`apiCheck`/minified instrumented until MP-15
  lands them, or land those CI jobs first); reconcile the two phase-numbering
  schemes with one mapping note; fix the `0.2.0` → `0.3.3` version drift (T5-m2) in
  the same pass.
- **Files:** `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md`, `README.md`,
  `docs/SDK_INTEGRATION.md`, `docs/ATLAS_MAVEN_DISTRIBUTION.md`, `docs/PLAY_TRACK.md`,
  `AGENTS.md` (phase-status wording).
- **Acceptance:** every link in the master plan resolves; §11 DoD matches
  `.github/workflows/ci.yml` step-for-step; no `0.2.0` remains.
  **Verification:** docs-only; verify by link check + grep, no build.

## 10. Counts and labels

- **MAJOR: 7** (T5-M1…M7). **MINOR: 6** (T5-m1…m6). **Open questions: 3** (OQ-1…OQ-3).
- Every finding above is **verified** against code/docs at the cited file:line,
  except where explicitly labelled **assumed** (README `main`-branch note, NWS
  User-Agent claim) or **untested** (T5-M2/M3 edge behaviour, OQ-1…OQ-3, and all
  CI/test outcomes — no Gradle run was possible on this VM).
- Nothing in this track was modified, committed, pushed, or merged. Glenn is sole
  merge authority.
