> Provenance: audit written 5 Dec 2026 against master 55eb754; verdict NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR. Placed in-repo 7 Dec 2026 (closeout, PR TBD); content below this line unchanged.

# Track 2 — GTFS-RT / Fusion / Freshness — Adversarial Audit

**Repo:** GhostMan612/Metro-IntelliTrip, local clone `~/workspace/repos/Metro-IntelliTrip`,
head `55eb754` (merge PR #23), default branch `master`, tree clean at audit time.
**Date:** 5 Dec 2026. **Lens:** Transit GTFS / GTFS-RT & Offline Multimodal Routing
10-Pack Masterbook, Packs 3–4 (notes:
`~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md`).
**Method:** code + docs only. No commits, pushes, merges, PRs, code changes, or builds.
No Gradle run was possible or attempted (no Android SDK/JDK on this VM); every
claim below is grounded in files read, except where explicitly labelled
**untested**. Nothing in this track claims a test or build passed.

**Live-feed evidence (read-only, public endpoints, deleted after analysis):**
on 5 Dec 2026 ~17:43 UTC the auditor fetched the agency's own public feeds and
parsed the protobuf wire format with a throwaway script (no repo code executed):
`gtfs.zip` (15,153,268 bytes; 21,805 trips, 1,035,864 `stop_times.txt` rows),
`tripupdates.pb` (699,783 bytes; 702 entities / 702 TripUpdates / 28,324
StopTimeUpdates; `header.timestamp` 1796492612, i.e. fresh at fetch time),
`alerts.pb` (47,707 bytes; 70 alert entities). All counts below come from those
snapshots; the scratch copies were deleted, only this file was written.

## Verdicts

| Claim | Verdict |
|---|---|
| **C1** — `stop_sequence` not decoded anywhere in the GTFS-RT path; `resolve` joins by `stopId` only | **HELD — and stronger than filed.** The agency sends `stop_sequence` on 100% of live StopTimeUpdates and 277 live trips repeat a `stop_id`; the wrong-occurrence failure is real, not hypothetical. |
| **C2** — No downstream delay propagation; the strict half is built | **HELD with one correction.** No propagation (verified). Most of the strict half is verified as filed — **except trip-level CANCELED, which is dead code**: `TripDescriptor.schedule_relationship` is never decoded on either decoder path, so the CANCELED branch in `DepartureRealtime` (and both planner consumers) can never fire from the wire. The handbook's "verified correct" line on the repo's full `ScheduleRelationship` enum is therefore misleading: the enum exists, the value never arrives. |
| **C3** — Freshness is 120 s per-update, not the book's 180 s per-feed; no ETag on RT polls | **HELD in substance, WRONG in mechanism.** The 120 s windows and the ETag absence are verified. But a frozen feed does **not** "keep emitting `StaleSuccess`" — nothing in production code ever constructs a `StaleSuccess`; a frozen feed arrives as a plain `Success`. Worse, the per-update 120 s gate is bypassed for the ~47% of live TripUpdates that carry no timestamp, because `resolve` falls back to `fetchedAt` (just now) — so a frozen feed's predictions pass as fresh. |

**Counts: 4 MAJOR, 9 MINOR.** Sharpest finding: **T2-M3** — the frozen-feed
staleness hole is wider than the handbook states (plain `Success`, not
`StaleSuccess`, plus the `fetchedAt` fallback defeating the only age gate for
nearly half of live TripUpdates).

## 0. Wire-field map — what each decoder actually reads (verified)

GTFS-RT field numbers per the official `gtfs-realtime.proto`. "Skipped" means
the field falls through to `reader.skip(...)` (portable) or is never mapped
(JVM bindings).

| Message | Decoded fields | Skipped fields (silently dropped) |
|---|---|---|
| `FeedMessage` | header=1, entity=2 | — |
| `FeedHeader` | version=1, timestamp=3 | `incrementality`=2 |
| `FeedEntity` | id=1, trip_update=3, vehicle=4, alert=5 | `is_deleted`=2 |
| `TripDescriptor` | trip_id=1, start_time=2, start_date=3, route_id=5, direction_id=6 | **`schedule_relationship`=4** (SCHEDULED/ADDED/UNSCHEDULED/CANCELED/DUPLICATED/REPLACEMENT) |
| `VehiclePosition` | trip=1, position=2, timestamp=5, vehicle=8 | `current_stop_sequence`=3, `stop_id`=7, `current_status`=4, `occupancy_status`=9, `occupancy_percentage`=10, `multi_carriage_details`=11 |
| `Position` | lat=1, lon=2, bearing=3, speed=5 | `odometer`=4 |
| `TripUpdate` | trip=1, stop_time_update=2, vehicle=3, timestamp=4 | `delay`=5, `trip_properties`=6 |
| `StopTimeUpdate` | arrival=2, departure=3, stop_id=4, schedule_relationship=5 | **`stop_sequence`=1** |
| `StopTimeEvent` | delay=1, time=2 | `uncertainty`=3 |
| `Alert` | informed_entity=5, header_text=10, description_text=11, severity_level=14 | **`active_period`=1**, `cause`=6, `effect`=7, `url`=8, `tts_*`=12/13, `image`=15, `cause_detail`=17, `effect_detail`=18 |
| `EntitySelector` | route_id=2, stop_id=5 | `agency_id`=1, `trip`=3, `direction_id`=4 |

Sources: `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PortableFeedDecoder.kt`
(field comments at :60, :221, :310, :381 state the decoded sets explicitly — field 1
and field 4 are absent from the comments as well as the code);
`core/atlas-gtfs-realtime/src/jvmMain/kotlin/com/intellitrip/gtfsrt/JvmFeedDecoder.kt`
(`toRtTripDescriptor()` :44–50 and `toRtTripUpdate()` :57–67 map the same subset —
no `scheduleRelationship`, no `stopSequence`); `RealtimeFeedModel.kt` (:12, :41,
:62, :77 — the portable model has no field to hold either dropped value, so even
the JVM path cannot carry them).

## 1. C1 — `stop_sequence` — HELD (strengthened)

### Verified element by element

- `RtStopTimeUpdate` carries only `stopId`, `arrival`, `departure`,
  `scheduleRelationship` — `RealtimeFeedModel.kt:62-68`. **Verified.**
- `parseStopTimeUpdate` reads wire fields 2, 3, 4, 5; field 1
  (`stop_sequence`) hits the `else -> reader.skip(tag.wire)` branch —
  `PortableFeedDecoder.kt:311-350`, comment at :310 lists only fields 2–5.
  **Verified.** The JVM decoder drops it identically (`JvmFeedDecoder.kt:57-67`).
- Zero `stop_sequence`/`stopSequence` hits in the whole `atlas-gtfs-realtime`
  module — `grep -ri` over `core/atlas-gtfs-realtime/` returns nothing.
  **Verified.** (The string exists elsewhere only on the *static* side:
  `GtfsStaticParser.kt:387,397-398,407`, `StopTimeIndex.kt:72,353,364`,
  `StaticTransit.kt:46` — the static `StopTime.stopSequence` is parsed, stored
  in STIDX, and used by the planner, but never reaches any RT type.)
- `DepartureRealtime.resolve` joins by `stopKey.stopId` only —
  `app/src/main/java/com/intellitrip/DepartureRealtime.kt:71-73`
  (`firstOrNull { it.stopKey.stopId == stopId }`). **Verified.**
- **No other RT consumer joins by sequence — because none can.** The second
  consumer, the planner, joins the same way:
  `StaticNetworkPlanner.kt:1080-1081`
  (`update?.stopTimeUpdates?.firstOrNull { it.stopKey == board.stopKey }`).
  Both consumers take the *first* matching update. **Verified.**
- **The call site already has the sequence and discards it.** The board
  resolves each static `StopTime` row (which carries `stopSequence`) into
  occurrences via `DepartureBoard.occurrences()` /
  `boardableRowsAt()` (`DepartureBoard.kt:241,317-325`), but
  `IntelliTripViewModel.kt:967-978` calls `DepartureRealtime.resolve` with
  `tripId` + `stopId` only — no sequence parameter exists on `resolve`
  (`DepartureRealtime.kt:38-49`). **Verified.**

### Loop-route impact — proven against the live static feed, not hypothetical

- **277 of 21,805 live trips (1.3%) visit the same `stop_id` twice in one
  trip.** Examples from the 5 Dec 2026 `gtfs.zip`: route 123 "4th Street /
  Circulator" trip `855948` visits stop `56938` at sequence 1 (17:40) and
  sequence 9 (18:05) — 25 minutes apart; route 125 "Dinkytown Circulator"
  trips `856296`/`856634`/`857737` repeat stop `56938` at sequences 1 and 12;
  route 698 trip `819995` repeats stop `47705` at sequences 1 and 6 (09:05 /
  09:48). **Verified (live feed).**
- **The agency sends the disambiguator and the repo throws it away:** all
  **28,324 / 28,324** live StopTimeUpdates carry wire field 1
  (`stop_sequence`). **Verified (live feed).**
- **Failure mode, traced end to end:** `boardableRowsAt` filters rows by
  `stopKey` only, so a loop stop yields two board rows for the same
  `tripId`+`stopId` with different scheduled times
  (`DepartureBoard.kt:317-325`); both rows call `resolve` with identical
  keys, and both receive the **first** matching `StopTimeUpdate`
  (`DepartureRealtime.kt:71-73`). If the feed carries updates for both
  occurrences, the second row shows the first occurrence's delay/absolute
  time (up to ~25–43 min wrong on the observed trips); if it carries only
  the later occurrence's update, the earlier row wrongly adopts it. Which
  occurrence's update is "first" depends on feed order, which the code never
  inspects. **Verified (code) + live data confirms the precondition.**
- Mitigating fact, verified: the deviation guard
  (`DepartureRealtime.kt:31,91`, ±6 h) bounds the damage to same-trip
  occurrences; it does not prevent it.

## 2. C2 — Downstream delay propagation — HELD, with one correction

### No propagation — verified

- `resolve` (`DepartureRealtime.kt:38-96`) computes exactly one prediction
  from the matched stop's own `departureTime ?: arrivalTime` or
  `departureDelaySeconds ?: arrivalDelaySeconds` (:86-88). No loop over
  downstream stops, no carried-delay state, no second pass anywhere in the
  file. **Verified.** The planner is the same shape:
  `StaticNetworkPlanner.kt:1080-1082` reads only the board stop's delay.
  **Verified.** No `carriedDelay`/`propagat*` identifier exists in `app/`,
  `core/atlas-routing/`, or `core/atlas-gtfs-realtime/`. **Verified (grep).**

### The strict half — verified item by item, one correction

| Handbook claim | Verdict + evidence |
|---|---|
| Trip + stop + service-date match | **Verified.** `DepartureRealtime.kt:50-53` (tripId, then `startDate != serviceDate` skips). |
| Frequency-run start-time match (±60 s) | **Verified.** `:34,60-62` (`FREQUENCY_START_TOLERANCE_SECONDS = 60`); test-pinned in `DepartureRealtimeTest.kt:126-141` (`frequencyPredictionMustMatchTheRunStartTime`). Note the tolerance is on the *run start*, and a frequency run with no `startTime` in the update is skipped (`?: continue`, :60) — strict, possibly over-strict for frequency trips whose updates omit `start_time`. Untested against live data (whether Metro Transit frequency TripUpdates carry `start_time` was not checked). |
| Provider timestamp freshness | **Verified, with the C3 caveat.** `:63-65` — `update.timestamp ?: fetchedAt ?: continue`, age must be in `0..120`. See T2-M3 for why the `?: fetchedAt` fallback voids this for timestamp-less updates. |
| Vehicle-position-only feed never produces a prediction | **Verified.** `resolve` iterates only the `TripUpdate` list; vehicles live on a separate flow and are never passed in (`IntelliTripViewModel.kt:302-303,647-648` fetch both, `resolve` is called with `current.tripUpdates` only, :967). Test-pinned: `vehicleOnlyFeedProducesNoPrediction` (`DepartureRealtimeTest.kt:74-77`). |
| SKIPPED / CANCELED are explicit states | **Half verified, half dead code — see T2-M2.** Stop-level SKIPPED is real: `StopTimeRelationship` is decoded from wire field 5 (`PollingGtfsRealtimeClient.kt:128`, mapper `stopTimeRelationship()` :179-187, unknown values → NO_DATA) and `resolve` returns `SKIPPED` (`DepartureRealtime.kt:75-78`). Live feed corroborates the values exist: 195 SKIPPED + 2,672 NO_DATA among 28,324 live StopTimeUpdates. **Trip-level CANCELED is unreachable from the wire** (T2-M2). |
| Every rejection returns null, board renders Schedule | **Verified.** All guard failures `continue`/fall through to `return null` (`DepartureRealtime.kt:95`); call site substitutes `DepartureStatus.SCHEDULED` (`IntelliTripViewModel.kt:975-978`). Absence of a TripUpdate therefore renders Schedule, never an assumed on-time — **verified** (`predictionForAnotherStopIsIgnored`, `DepartureRealtimeTest.kt:104-107`; empty list → null, :74-77). |
| Negative delay (early) allowed, never clamped | **Verified.** No clamp in `resolve`; `scheduled + delay.seconds` (:88) admits negative delays, bounded only by the ±6 h deviation guard (:91). The planner likewise surfaces early explicitly (`StaticNetworkPlanner.kt:1087`, `delay < -180 -> EARLY`). **But** the board has no early-specific state: `resolve` returns `DepartureStatus.LIVE` for an early bus exactly as for a late one, and the book's "alert the rider immediately" half has no implementation in the board path (T2-m2). |
| Trip_id drift / match-rate logging (<80% → prompt refresh) | **Absent — verified.** Zero hits for `matchRate`, `match_rate`, `unmatched`, `drift` in `core/` + `app/src/main` (grep). No count of matched vs. unmatched `trip_id`s is kept anywhere; a static/RT ID skew would surface only as silently Schedule rows. |
| Block layover (`block_id` upstream delay) | **Absent — verified.** `block_id` is parsed and stored (`GtfsStaticParser.kt:356`, `StaticTransit.kt:38` `Trip.blockId`, `StaticFeedBinaryCache.kt:186,192`) but no RT/fusion/planner code reads `blockId` (grep over RT + routing + app fusion paths: zero consumers). A bus 12 min late into a 10 min layover produces no warning on the next trip in the block. |

## 3. C3 — Freshness / ETag — HELD in substance, WRONG in mechanism

### The 120 s windows — verified

- `DepartureRealtime.MAX_PREDICTION_AGE_SECONDS = 120L`
  (`DepartureRealtime.kt:28`); `IntelliTripViewModel.LIVE_VEHICLE_MAX_AGE_SECONDS = 120L`
  (`IntelliTripViewModel.kt:1187`), enforced by `isLiveVehicle()` (:1149-1155)
  and applied to the live-trip set (:888). The book's ">90 s dim" is a
  calibration difference: the repo uses 120 s consistently for both
  predictions and vehicle liveness. **Verified.**
- Polling: `pollIntervalMillis = 10_000`, `maxBackoffMillis = 120_000`,
  exponential doubling on failure (`PollingGtfsRealtimeClient.kt:199-200,265-266`).
  ViewModel refresh cadence is 15 s with backoff to 120 s
  (`IntelliTripViewModel.kt:640-668`, `backoffMs` :1215-1216:
  `15_000 * 2^failures` capped at 120,000). **Verified.** Note the ViewModel
  takes `.first()` per refresh, so the polling Flow's own 10 s loop
  effectively restarts each refresh — one fetch per refresh, not a free-running
  10 s loop (C8-adjacent, not re-audited here).

### The `StaleSuccess` mechanism is wrong — nothing ever emits it

- `PollingGtfsRealtimeClient.poll()` (`PollingGtfsRealtimeClient.kt:227-268`)
  emits exactly three outcomes: `ProviderResult.Success` (:246),
  `NetworkFailure` (:259-260), `MalformedResponse` (:262-263). **It never
  constructs a `StaleSuccess`, and performs no feed-age check of any kind**
  — no comparison of `header.timestamp`/`age` against a TTL anywhere in the
  function. **Verified.**
- Repo-wide grep: the only production-code `StaleSuccess` occurrences are
  *consumers* (`IntelliTripViewModel.kt:306,311,651,664`;
  `HybridRoutingProvider.kt:92,103`; wasmJs spike `Platform.kt:481,504`). The
  sole *construction* in the repo is a contracts unit test
  (`ProviderContracts.kt` test). **No production provider emits
  `StaleSuccess`. Verified.**
- Consequence, correcting the handbook: a frozen feed returning HTTP 200 is
  **not** "kept emitting `StaleSuccess`" — it is emitted as a plain
  **`Success`**, and the ViewModel consumes it identically to fresh data
  (`IntelliTripViewModel.kt:310-311` — the handbook's `:311` citation is
  exact for the trip-updates branch; the vehicles branch is :305-306, and
  the auto-refresh loop repeats the pattern at :650-665). The `StaleSuccess`
  branches in the ViewModel are dead arms for the RT path. **Verified.**
- `feed.header.timestamp` **is** read — decoded into
  `RtFeedMessage.headerTimestamp` (`RealtimeFeedModel.kt:13`,
  `PortableFeedDecoder.kt:55`, `JvmFeedDecoder.kt:22`) and recorded as
  `FreshnessMetadata.sourceTimestamp` with `age = fetchedAt - sourceTimestamp`
  (`PollingGtfsRealtimeClient.kt:244-252`) — but **no consumer ever reads
  `sourceTimestamp` or `age` for a TTL decision**: `onTripUpdates`
  (`IntelliTripViewModel.kt:1103-1110`) takes only the updates list and
  `fetchedAt`, discarding `age` entirely; `onVehicles` (:1112-1131) passes
  `ageSeconds` only into a status string (`"Live vehicles: N (Xs old)"`).
  The metadata is recorded and then ignored. **Verified.**
- This also contradicts the repo's own doc: `docs/OFFLINE_MODEL.md:22-24`
  ("Every realtime payload carries timestamp/age. UI marks stale data
  visibly. Do not silently reuse expired realtime positions as current.")
  — the frozen-feed path silently reuses them. **Verified (doc vs. code).**

### The `fetchedAt` fallback voids the only age gate for ~half the feed

- `resolve` computes `reportedAt = update.timestamp ?: fetchedAt ?: continue`
  (`DepartureRealtime.kt:63`) and requires age in `0..120` (:65). That gate
  is sound **only when the TripUpdate carries a timestamp**.
- Live feed: only **369 of 702 TripUpdates (53%) carry wire field 4
  (`timestamp`)**; the other 333 have none. For those, `reportedAt` is
  `fetchedAt` — the instant of the just-completed fetch — so age is ~0 s
  **no matter how old the payload's data is**. A frozen server returning the
  same bytes with HTTP 200 re-stamps every poll as fresh. **Verified (live
  feed + code).**
- The per-vehicle fallback is different and safer: `vehicles()` falls back
  to `feed.headerTimestamp`, else `Instant.DISTANT_PAST`
  (`PollingGtfsRealtimeClient.kt:87-90`), and `isLiveVehicle` then filters
  it out — vehicles cannot pass as fresh on a missing timestamp. Trip
  updates have no equivalent header fallback. **Verified.**
- Net effect: the *only* staleness defence on the prediction path is a
  per-update timestamp check that (a) never sees the feed header age and
  (b) is bypassed whenever the provider omits the per-update timestamp,
  which Metro Transit does for ~47% of TripUpdates. A 40-minute-frozen feed
  (the book's own example) would keep rendering LIVE ETAs from stale data.

### DecodeError / MalformedResponse — verified, mostly sound

- A malformed payload throws `GtfsRealtimeException` in the decoder and the
  polling client maps it to `MalformedResponse`
  (`PollingGtfsRealtimeClient.kt:262-263`); the ViewModel's `else` branch
  sets a status message ("Live predictions unavailable: …",
  `IntelliTripViewModel.kt:666-668`) **and keeps the last snapshot in state**
  (`onTripUpdates` is simply not called). That matches the book's "keep the
  last valid snapshot" half. **Verified.**
- The missing half is the TTL: nothing expires the retained snapshot except
  the per-update age check in `resolve` — which, per T2-M3, stops working
  the moment a fresh (frozen) fetch re-stamps `fetchedAt`. On a hard failure
  (no fetch at all) `fetchedAt` does age and predictions expire after 120 s;
  on a *frozen-but-200* feed they never expire. **Verified.**

### ETag — verified absent on RT, present on static (contrast is real)

- Zero `ETag` / `If-None-Match` / `If-Modified-Since` hits in
  `core/atlas-gtfs-realtime/` production code (the only "ETag" hit near the RT
  path is a debug stub in `AtlasHost.kt:116` returning a fake `"debug"` ETag
  for the *static* acquirer). The JVM RT fetcher sends only `User-Agent`
  plus optional `Authorization`
  (`jvmMain/.../UrlGtfsRealtimeFetcher.kt:32-46`), and the fetcher interface
  returns bare `ByteArray` (`PollingGtfsRealtimeClient.kt:44-46`) — no
  headers, no status — so a 304 response is **structurally unrepresentable**
  without changing the interface. **Verified.**
- Static side, by contrast, is fully conditional: `GtfsFeedAcquirer`
  (`core/atlas-gtfs-static/.../GtfsFeedAcquirer.kt:18-21,74-146`) sends
  `If-None-Match`/`If-Modified-Since`, honours `304 Not Modified`, and
  `StaticFeedRefresher` / `FeedValidators` persist the validators
  (`StaticFeedRefresher.kt:60-71,162,289-330`; `StaticFeedSnapshotStore.kt:29-30,495-528`),
  with the JVM transport setting the request properties
  (`DefaultTransport.jvm.kt:18-21`). `docs/OFFLINE_MODEL.md:27-35` documents
  the contract. **Verified — the contrast the handbook draws is real.**
- The wasmJs `PlatformFetch` ETag plumbing
  (`atlas-contracts/.../PlatformFetch.wasm.kt:38,54,161`) belongs to the
  static/browser-fetch path, not the RT poller. **Verified (no RT caller).**

### Alerts — decoded, never consumed, never time-filtered

- `parseAlert` reads fields 5, 10, 11, 14 only
  (`PortableFeedDecoder.kt:381-382`); **`active_period` (field 1) is
  skipped**, and `RtAlert` (`RealtimeFeedModel.kt:77-86`) has no
  `activePeriod`, `effect`, `cause`, or `url` field. The mapper
  (`PollingGtfsRealtimeClient.kt:134-155`) performs no time filtering —
  it cannot, the data is gone. **Verified.**
- Live feed: **all 70/70 alert entities carry `active_period`** (and 70/70
  carry `header_text`; effects include 29× MODIFIED_SERVICE, 16× DETOUR,
  13× NO_SERVICE, 4× STOP_MOVED, and 1× ACCESSIBILITY_ISSUE). **Verified
  (live feed).**
- The Android app never calls `host.realtime.alerts()`: the only production
  consumer is the wasmJs web-spike (`Platform.kt:497`); the only other
  reference is the client unit test (`PollingGtfsRealtimeClientTest.kt:81`).
  The ViewModel's "alerts" code (`IntelliTripViewModel.kt:490-522`) is
  **weather** alerts (NWS), not transit alerts. So today an expired transit
  alert cannot be shown — because no transit alert can be shown at all.
  The gap is latent: the moment `alerts()` is wired to UI, expired alerts
  will display as current with no filtering available. **Verified.**

## 4. Findings

### MAJOR

- **T2-M1 — `stop_sequence` dropped end-to-end; loop routes get the wrong occurrence's ETA.** Evidence: §1. Live proof: 277/21,805 trips repeat a `stop_id`; agency sends `stop_sequence` on 28,324/28,324 StopTimeUpdates; both consumers take the first `stopId` match. Failure mode is a wrong LIVE ETA (up to ~25–43 min off on observed circulator trips), not merely a missing one. Severity MAJOR (loop-route wrong stop — correctness).
- **T2-M2 — Trip-level `ScheduleRelationship` never decoded; trip-CANCELED is dead code in all three consumers.** Evidence: wire field 4 of `TripDescriptor` skipped in both decoders (`PortableFeedDecoder.kt:221-222`, `JvmFeedDecoder.kt:44-50`); mapper hardcodes `SCHEDULED` (`PollingGtfsRealtimeClient.kt:120`); the CANCELED branches in `DepartureRealtime.kt:67-69`, `StaticNetworkPlanner.kt:1083`, and `TransferConfidenceScorer.kt:48-49` can never fire from live data. The unit test that "pins" the behaviour (`DepartureRealtimeTest.kt:118-123`, `canceledTripIsAnExplicitState`) hand-builds a `TripUpdate` with CANCELED — it tests the branch, not the wire path, so the dead code is test-masked. Live feed had 2 CANCELED TripDescriptors at fetch time: those trips currently render as scheduled/live instead of struck-through. Also note the handbook's "verified correct" line on the enum is wrong as a *system* claim: the enum (`Realtime.kt:32`) is the full GTFS-RT set, but the value never arrives. Severity MAJOR (canceled trip shown as live — correctness).
- **T2-M3 — No feed-level TTL; a frozen feed is consumed as fresh `Success`, and the per-update age gate is bypassed for timestamp-less TripUpdates.** Evidence: §3. `poll()` never checks feed age; no production code emits `StaleSuccess`; ViewModel consumes `Success` and `StaleSuccess` identically; `onTripUpdates` discards `FreshnessMetadata.age`; `resolve`'s `?: fetchedAt` fallback re-stamps frozen data as age ~0 for the 333/702 live TripUpdates without timestamps. Net: a frozen-but-200 feed renders stale LIVE ETAs indefinitely, contradicting `docs/OFFLINE_MODEL.md:22-24`. Severity MAJOR (silent staleness — stale ETA shown as live).
- **T2-M4 — No downstream delay propagation.** Evidence: §2. A bus known +240 s late at its next stop shows Schedule (not a propagated live ETA) at every downstream stop, and the planner prices the connection on the board stop's delay only. Failure mode is under-informing rather than misinforming, but it is Pack 4's headline algorithm and the direct cause of systematically wrong downstream ETAs on the common single-next-stop feed shape (live feed: departure delay present on 24,815 StopTimeUpdates vs. arrival delay on only 661 — delays are overwhelmingly departure-anchored at one stop). Severity MAJOR (correctness gap; downstream ETAs wrong by the carried delay).

### MINOR

- **T2-m1 — NO_DATA/UNSCHEDULED `continue` can fall through to a duplicate TripUpdate for the same trip.** `DepartureRealtime.kt:79-83` skips to the *next* TripUpdate in the list rather than returning null; if the feed ever contains two entities for one `trip_id`, the second could supply a prediction for a stop the first marked NO_DATA. No dedup of TripUpdates by trip exists in the mapper. Minor (edge case, untested against live data — no duplicate-`trip_id` entities were observed in the fetched snapshot).
- **T2-m2 — Early buses get no early badge or rider alert.** Negative delay is allowed (verified, §2) but `resolve` returns plain `LIVE` for early and late alike; the book's "alert the rider immediately" half is unbuilt on the board path (the planner's `EARLY` status exists but the board never surfaces it). Minor (UX gap, not a wrong ETA).
- **T2-m3 — No trip_id drift / match-rate logging.** No matched/unmatched counting, no <80% refresh prompt (verified, §2). A static/RT ID skew degrades silently to Schedule rows. Minor (observability gap).
- **T2-m4 — No block-layover propagation.** `blockId` is parsed and stored but never consulted by any fusion/planner code (verified, §2). Minor (correctness gap, narrower than T2-M4).
- **T2-m5 — Alerts decoded without `active_period`/`effect`/`cause`/`url`, and `alerts()` is unwired in the Android app.** Evidence: §3. Latent: wiring it to UI today would show expired alerts as current, including the 1 live ACCESSIBILITY_ISSUE alert that currently can never surface. Minor (latent; no user-visible symptom today because nothing consumes the feed).
- **T2-m6 — `FreshnessMetadata.age` is computed and then discarded for trip updates.** `onTripUpdates` drops it; only the vehicle path surfaces age, and only as a status string. No feed-age badge exists on the board. Minor (observability gap feeding T2-M3).
- **T2-m7 — Calibration deltas vs. the book: 120 s vs. 180 s TTL, 120 s vs. 90 s stale-vehicle dim.** Both windows verified consistent across predictions and vehicles; the direction (stricter than the book on predictions, looser on dimming) is a calibration choice, not a bug. Minor (doc drift).
- **T2-m8 — Poll backoff never resets after recovery.** `PollingGtfsRealtimeClient.kt:229,265-266`: `backoff` doubles on failure and is never reset to `pollIntervalMillis` on success, so the first failure after a recovery waits out the previously-elevated backoff. Minor (robustness nit).
- **T2-m9 — No ETag / `If-None-Match` on RT polls.** Verified absent (§3); the fetcher interface cannot even represent a 304. Impact today is bandwidth only (full ~700 KB `tripupdates.pb` every poll) — the correctness half of this gap is T2-M3. Minor (bandwidth; fix rides with T2-M3's transport change).

## 5. What was verified as correct (no finding)

- Stop-level `ScheduleRelationship` decoding (0/1/2/3 → SCHEDULED/SKIPPED/NO_DATA/UNSCHEDULED, unknown → NO_DATA) and the SKIPPED explicit state.
- Strict matching: trip + stop + service date, ±60 s frequency-run match, vehicle-only feeds produce no prediction, every rejection → null → Schedule badge; all test-pinned (`DepartureRealtimeTest.kt`, 9 tests — **not run**; Gradle unavailable on this VM, so "pinned" means the test exists and reads as covering the branch, not that it passed here).
- Malformed-payload handling: truncated/invalid bytes → `MalformedResponse`, never a best-effort partial feed or an empty feed (`PortableFeedDecoder.kt` header/entity required-field checks; parity test `DecoderParityTest.kt`).
- Static-side conditional refresh (ETag + Last-Modified + 304) is real and documented; the RT gap is a gap in the RT half only, not in team discipline.
- `feed.header.timestamp` is decoded on both paths; vehicle timestamps fall back to it, else `DISTANT_PAST`, and `isLiveVehicle` gates the map's live set.

## 6. Draft-plan sketches (per MAJOR fix; Glenn decides — D2/D3/D4)

### P1 — Decode `stop_sequence`, join by it first (fixes T2-M1; Glenn D2)

- **Scope:** portable model + both decoders + mapper + domain `StopTimeUpdate` + `resolve` + planner join + call site.
- **Files to touch:** `core/atlas-gtfs-realtime/.../gtfsrt/RealtimeFeedModel.kt`
  (add `stopSequence: Int?` to `RtStopTimeUpdate`); `PortableFeedDecoder.kt`
  (parse field 1 in `parseStopTimeUpdate`, :311); `JvmFeedDecoder.kt`
  (map `stopUpdate.stopSequence`); `PollingGtfsRealtimeClient.kt`
  (carry it into domain `StopTimeUpdate`, `Realtime.kt:10-18`);
  `DepartureRealtime.kt` (accept `stopSequence: Int?`, prefer
  `firstOrNull { it.stopSequence == stopSequence }`, fall back to `stopId`
  only when the update omits it); `IntelliTripViewModel.kt:967`
  (pass `stopTime.stopSequence`); `StaticNetworkPlanner.kt:1080-1081`
  (same join); `DepartureRealtimeTest.kt` + `PortableFeedDecoderTest.kt` /
  `DecoderParityTest.kt` (loop-route fixture: one trip, one `stop_id` twice,
  distinct delays per occurrence).
- **Acceptance:** loop fixture shows occurrence 2's delay on row 2 and
  occurrence 1's on row 1; `stopId`-only fallback still works when the feed
  omits field 1; parity test covers field 1 on both decoders.
- **Verification:** JVM/host-testable (pure decoder + `resolve` unit tests +
  a loop-route fixture built from the 5 Dec 2026 live counts). Device-only:
  visual check on a circulator (routes 123/125) that both occurrences show
  distinct live times.

### P2 — Decode `TripDescriptor.schedule_relationship` (fixes T2-M2; Glenn D2/D3)

- **Scope:** same decoder/model/mapper chain, trip level.
- **Files to touch:** `RealtimeFeedModel.kt` (add `scheduleRelationship` to
  `RtTripDescriptor`); `PortableFeedDecoder.kt` (parse field 4 in
  `parseTripDescriptor`, :222; map 0/1/2/3/4/5 → enum, unknown → SCHEDULED);
  `JvmFeedDecoder.kt` (`trip.scheduleRelationship.number`); `PollingGtfsRealtimeClient.kt:120`
  (replace the hardcoded `SCHEDULED`); no changes needed in the three
  consumers — their CANCELED branches finally become live.
- **Acceptance:** a wire-level fixture with a CANCELED TripDescriptor
  produces `ScheduleRelationship.CANCELED` end to end and the board renders
  CANCELED; ADDED/DUPLICATED/REPLACEMENT map without crashing (decide
  display treatment per value — at minimum never render as live).
- **Verification:** JVM/host-testable (decoder + mapper unit tests; the
  existing `canceledTripIsAnExplicitState` test then covers a reachable
  path, not a hand-built one). Device-only: none beyond the board render,
  which is unit-coverable.

### P3 — Feed-level freshness TTL + timestamp discipline (fixes T2-M3; Glenn D4)

- **Scope:** enforce a feed-age TTL in the polling client, stop re-stamping
  frozen data as fresh, surface staleness in the UI; optionally add ETag.
- **Files to touch:** `PollingGtfsRealtimeClient.kt` (`poll()`: compare
  `feed.headerTimestamp` against `clock()` on every poll; emit
  `StaleSuccess` — the type already exists and the ViewModel already handles
  it — when age exceeds the TTL, e.g. 120 s to match the existing windows,
  or the book's 180 s; decide per D4); `DepartureRealtime.kt` (stop using
  bare `fetchedAt` as `reportedAt` for timestamp-less updates — fall back
  to the *feed* header timestamp, and reject when that too is stale/absent,
  mirroring the vehicle path's `DISTANT_PAST` discipline);
  `IntelliTripViewModel.kt` (`onTripUpdates`: honour `StaleSuccess` —
  currently consumed identically to `Success` at :310-311/:663-665 — by
  rendering Schedule / a stale badge instead of LIVE; stop discarding
  `FreshnessMetadata.age`); `UrlGtfsRealtimeFetcher` + `GtfsRealtimeFetcher`
  (only if ETag is adopted: return headers/status so 304 is representable;
  send `If-None-Match` from the last ETag — the static `GtfsFeedAcquirer`
  is the in-repo template); `docs/OFFLINE_MODEL.md` (record the RT TTL so
  the doc's §"Stale-data behavior" becomes true).
- **Acceptance:** a frozen feed (fixed `header.timestamp`, HTTP 200) yields
  no LIVE prediction after the TTL elapses, even for timestamp-less
  TripUpdates; the board shows Schedule/stale instead; a fresh feed is
  unaffected; `StaleSuccess` is actually emitted by the RT client for the
  first time.
- **Verification:** JVM/host-testable (fake fetcher + fake clock feeding a
  frozen payload through `poll()` → assert `StaleSuccess`; `resolve` with
  timestamp-less update + stale header → null). Device-only: kill-network /
  frozen-feed simulation is host-coverable; no device run needed except a
  visual stale-badge check.

### P4 — Downstream delay propagation (fixes T2-M4; Glenn D3)

- **Scope:** carry each stop's delay forward along the trip's static
  stop order until a later stop specifies its own delay/time.
- **Files to touch:** `DepartureRealtime.kt` (needs the trip's ordered
  static stops — new input, e.g. the `StopTime` list the ViewModel already
  holds at the call site — and a carried-delay walk: matched stop's delay
  applies to all later stops unless overridden; mark propagated rows live
  per the book's `is_live` rule or keep the repo's stricter per-stop
  display — Glenn's D3 call, since the repo deliberately chose strictness);
  `StaticNetworkPlanner.kt:1080-1092` (same carried-delay walk for leg
  pricing); tests in `DepartureRealtimeTest.kt` (single-next-stop fixture:
  delay at stop 5 only → stops 6–8 show propagated ETAs, stop 9 with its
  own delay overrides).
- **Acceptance:** single-next-stop feed produces live propagated ETAs
  downstream; an explicit later delay/time overrides the carried value; a
  SKIPPED downstream stop stays SKIPPED; no propagation crosses a trip
  boundary (block layover is a separate decision, T2-m4).
- **Verification:** JVM/host-testable (pure function + fixtures). Device-only:
  ride-along check that downstream ETAs move when the bus goes late
  mid-route.

## 7. Labels & limits

- **Verified:** every claim above citing a file:line, plus all live-feed
  counts (snapshots fetched 5 Dec 2026 ~17:43 UTC from the public Metro
  Transit endpoints; wire parsing by throwaway script, repo code not
  executed).
- **Assumed:** nothing material. Where the handbook's numbers were reused
  (e.g. "25–43 min" occurrence gaps), they are computed from the fetched
  `stop_times.txt` rows cited in §1.
- **Untested:** all test/build claims — no Gradle run exists on this VM
  (no Android SDK/JDK); test names cited are "exists and reads as covering",
  not "passed". Whether live frequency TripUpdates carry `start_time`
  (affects the strictness note in §2) was not checked. No duplicate-`trip_id`
  entities were observed in the single fetched TripUpdate snapshot, so
  T2-m1's precondition is unconfirmed in live data.
- Repo left untouched: `git status` clean at end of audit; the only file
  written by this track is this findings file.
