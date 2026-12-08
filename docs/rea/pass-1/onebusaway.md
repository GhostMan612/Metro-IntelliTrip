# REA Pass 1 — OneBusAway Android → Metro-IntelliTrip

- **Date:** 2026-12-07
- **Target:** `OneBusAway/onebusaway-android` (official OneBusAway Android app), `main`
- **Metro baseline:** `GhostMan612/Metro-IntelliTrip`, master `9685075` (ADR-008 STIDX v5 CSR + RAPTOR scope landed as #67; D1/D5 Phase A underway). Verified live via `gh api` at read time.
- **Method:** read-only via `gh api` (contents/tree/search). No clone, no `git`, no build, no decompile, no code copied into any repo, no PR.
- **Metro paths below are all verified against** `~/workspace/metro-intellitrip-docs/rea-tree-master.txt`. Metro file contents were read live from master via `gh api` (the local clone under `~/workspace/repos/Metro-IntelliTrip` is stale — it lacks e.g. `ConditionalFetch.kt` — so it was not used as evidence).
- **Evidence scratch (not deliverables):** `~/workspace/metro-intellitrip-docs/rea-pass-1/oba-tree.txt` (1815-path tree), `oba-src/` (OBA files fetched via API), `metro-src/` (Metro files fetched via API).

## 0. License verdict — REUSABLE CODE (same license both sides)

**OneBusAway license: Apache License 2.0.** Read from the file text, not the API field:

- `repos/OneBusAway/onebusaway-android/contents/LICENSE` (607 bytes): `Copyright (C) 2011 Paul Watts and individual contributors. All rights reserved. Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0 …`
- GitHub's API `license` field returns `spdx_id: NOASSERTION` / `key: "other"` for this repo — **do not trust it**; the file text is unambiguous Apache 2.0. Every source file read also carries the standard Apache 2.0 header (most `Copyright (C) 2026 Open Transit Software Foundation`; older files `Copyright (C) 2011 Paul Watts …`).
- **Metro's license is also Apache 2.0** (full Apache 2.0 text in Metro's root `LICENSE`; its API field likewise reads NOASSERTION).

**What this permits:** Apache 2.0 §2–§4 allow use, reproduction, modification, distribution, sublicensing and sale, in source or binary, in a public or private repo, with **no copyleft** — adapted code can live in Metro without re-licensing Metro or opening any other file. Conditions that must be honoured on any reuse: (1) include a copy of the Apache 2.0 license text / retain the per-file license header on adapted files; (2) preserve copyright notices; (3) state significant changes made to adapted files; (4) no use of OneBusAway/OTSF trademarks. Practical rule for Metro: ported functions keep their Apache header + a one-line `Adapted from OneBusAway/onebusaway-android …` provenance note. **IDEAS-ONLY verdicts below are architectural-fit calls, not license calls** — the license never blocks reuse here.

---

## 1. GTFS-RT arrival/departure modeling + the stop→arrivals join

### What OneBusAway does

| OBA piece | File | Class / function |
|---|---|---|
| Display-model interface for one arrival | `onebusaway-android/src/main/java/org/onebusaway/android/models/ArrivalData.kt` | `interface ArrivalData` (+ `FrequencyWindow`) |
| Wire envelope → resolved snapshot; references-pool join | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/StopArrivalsDataSource.kt` | `class StopArrivals`, `interface StopArrivalsDataSource`, `class DefaultStopArrivalsDataSource`, `fun StopArrivals.situations()` |
| Wire DTO → `ArrivalData` adapter | `onebusaway-android/src/main/java/org/onebusaway/android/api/adapters/ArrivalAdapters.kt` | `fun …asArrivalData(...)` (referenced by `StopArrivals`; not fetched in full) |
| Duplicate trip-instance collapse | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/ArrivalDedup.kt` | `fun List<ArrivalData>.collapseDuplicateTripInstances(blockIdOf: (tripId: String) -> String?)` |
| Arrival → display rows (ETA, lateness text) | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalInfo.kt` | `class ArrivalInfo`, `fun liveEta(now: ServerTime): Long` |
| (route, direction) row grouping, stable sort | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/RouteRowGroup.kt` | `fun <T : RouteDirectionItem> groupByRouteDirection(…)`, `data class RouteRowGroup` |
| Viewport arrivals in one request | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/NearbyArrivalsDataSource.kt` | `class NearbyArrivals`, `sealed interface NearbyArrivalsResult` (`Loaded` / `Unsupported` / `Failed`), `fun isEndpointAbsent(error)` |

Key design facts (read from source):

- `ArrivalData` carries **both** scheduled and predicted arrival *and* departure as server-clock instants (`ServerTime`), plus `predicted: Boolean`, `status`, `frequency: FrequencyWindow?`, `situationIds: List<String>` (per-arrival alerts), `historicalOccupancy` / `predictedOccupancy: Occupancy?`, `scheduleDeviation: Long`, `lastKnownLat/Lon`, and `hasPlottableVehicle` — true only when a live vehicle is actively serving *this exact trip* and has a plottable position. That last flag is deliberately distinct from `predicted` (a deviation-only prediction is `predicted` but not plottable) and is what lets an ETA-pill tap reframe the map to that vehicle (#1992).
- `StopArrivals` keeps the OBA REST `EntryWithReferences` envelope **private**; the UI only ever sees model interfaces (`ObaStop`/`ObaRoute`/`ObaTrip`/`ObaSituation`) via reference resolvers (`stop()`, `route()`, `agencyName()`, `trip()`, `situation()`). `situations()` merges stop-level alert ids + every arrival's `situationIds`, de-duplicated by id, order preserved.
- **Uniqueness invariant:** after adaptation, `(tripId, serviceDate, stopSequence)` is unique across the list — the ETA strip keys its pills by exactly that triple, and a duplicate key is a fatal `IllegalArgumentException` at measure time (#2012).
- **Dedup rules** (`collapseDuplicateTripInstances`, KDoc is explicit about exact vs inferred): (1) *exact* — drop the block-id phantom: an entry whose `vehicleId` equals the trip's own `blockId` is the server's schedule-only stand-in (#1710); (2) *flagged inference, "suspect it first"* — prefer the entry carrying a last-known AVL fix (`lastKnownLat/Lon != null`), because both duplicates usually share the same interpolated position; (3) feed order, first wins. Deterministic, order-preserving, no-op when nothing duplicates.
- `NearbyArrivals` exposes `limitExceeded: Boolean` — the server truncates by distance from the query centre, so a truncated response drops the farthest bays outright; OBA surfaces that instead of silently showing a partial box. Endpoint absence is a durable verdict keyed on **HTTP 404 and nothing else** (`isEndpointAbsent`); OBA envelope 404s, timeouts, 5xx and parse errors stay transient.
- `ArrivalInfo.liveEta(now)` recomputes ETA against a ticking `now` — the countdown is a function of the display time, not a frozen value.

### Metro today (verified on master 9685075)

- `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Realtime.kt` — `TripUpdate` / `StopTimeUpdate` (arrival/departure delay *or* absolute time, `StopTimeRelationship`, `ScheduleRelationship`). No occupancy, no per-update alert linkage, no `hasPlottableVehicle` equivalent, no `FrequencyWindow` type (frequency is `Frequency` + `headwayMinutes` elsewhere).
- `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` — `GtfsRealtimeMapper.tripUpdates()/vehicles()/alerts()` maps raw GTFS-RT protobuf straight to domain; feed-scoped keys per ADR-011; unknown `ScheduleRelationship` wire values → `NO_DATA`, never a fabricated prediction. No duplicate-instance collapse anywhere in the mapper.
- `app/src/main/java/com/intellitrip/DepartureRealtime.kt` — `object DepartureRealtime`, `fun resolve(...)`: strict match on trip + stop + service date, frequency-run start within 60 s, provider timestamp fresh (120 s), skipped/canceled explicit, absolute time preferred over delay, 6 h max-deviation guard. Every rejection returns null → board renders Schedule.
- `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` — `object DepartureBoard`, `fun build(...)`: joins on-device static `stop_times` (disk index) with `TripUpdate`s; `Departure` carries `isLive`, `vehicleReporting` (vehicle presence ≠ prediction — same *distinction* as OBA's `predicted` vs `hasPlottableVehicle`, but without the plottable-position requirement), `predictionAgeSeconds`, `minutesUntil` **computed once at build time and never negative** (no ticking recompute), per-stop cap 3 / max 6 stops, 2 h horizon. `occurrences()` dedups only frequency expansion by `(tripId, serviceDate, departure)`. `boardableRowsAt()` filters to the exact stop row and `pickupType != 1`.
- Metro's stop→arrivals join is **local** (static index + RT feed), not a server references-pool — there is no OBA-style envelope to resolve against.

### Gaps Metro currently lacks (checked against the files above)

1. **No duplicate trip-instance collapse.** If Metro Transit's feed ever double-matches one trip instance (two vehicle ids on one block, or a block-id phantom), `DepartureBoard.build` has no `(tripId, serviceDate, stopSequence)` uniqueness step; two rows for one boardable event are possible. (Not observed live — flagged as a latent gap, not a confirmed bug.)
2. **No occupancy** in `Realtime.kt` / `RealtimeEntities.kt` / `Departure`.
3. **No per-departure alert linkage** — `ServiceAlert` knows affected routes/stops, but a `Departure` never names the alerts that apply to *it* (see §3).
4. **Silent truncation** — `build()` does `.take(maxStops)` / `.take(perStop)` with no `limitExceeded`-style signal to the rider.
5. **`minutesUntil` is frozen at build time**; OBA recomputes ETA against a ticking clock (`liveEta(now)`).

### Verdicts

- **`collapseDuplicateTripInstances` → REUSABLE CODE.** Pure Kotlin, no Android imports, Apache 2.0. Port (adapted) into `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (`GtfsRealtimeMapper`) or as a post-map step before `DepartureRealtime.resolve` / `DepartureBoard.build`, keyed on Metro's `(tripKey, serviceDate, stopSequence)` — Metro's `StopTimeUpdate` already carries `stopKey`, and `TripUpdate` carries `tripKey` + `startDate`; the block-id input would come from the static trip record. Keep OBA's own caveat: rule 2 (AVL-fix preference) is a heuristic inference, and the KDoc's "suspect it first" warning should travel with the port. Retain Apache header + provenance note.
- **`ArrivalData` / `StopArrivals` references-pool shape → IDEAS-ONLY.** The *pattern* (wire envelope private; UI sees only model interfaces; one resolved snapshot per stop) is sound, but Metro has no OBA REST envelope — its join is protobuf feed + on-device static index, and its `FeedId`-scoped keys (ADR-011) already play the identity role the references pool plays in OBA. Do not port the classes; the applicable takeaway is the uniqueness invariant `(tripId, serviceDate, stopSequence)` (see above) and the `situationIds`-per-arrival field (see §3).
- **`hasPlottableVehicle` distinction → IDEAS-ONLY (small).** Metro's `vehicleReporting` vs `isLive` split in `DepartureBoard.kt` already captures the core idea; the refinement (require an actual plottable position before offering map-reframe) would be a 1-field addition to `Departure`, not a code port.
- **`limitExceeded` truncation surfacing → IDEAS-ONLY.** One boolean + UI string; add to `DepartureBoard.build` output when the caps bite. No OBA code to copy — the *behavior* is the pattern.
- **Occupancy → IDEAS-ONLY.** GTFS-RT `VehiclePosition.occupancy_status` exists on the wire; Metro's `Vehicle` (`RealtimeEntities.kt`) has no occupancy field. Adding one is new Metro code informed by OBA's `historicalOccupancy` / `predictedOccupancy` split, not a port.

---

## 2. Polling / freshness — how stale is decided and what the UI shows

### What OneBusAway does

| OBA piece | File | Class / function |
|---|---|---|
| Arrivals poll loop + refresh guard | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsViewModel.kt` | `class ArrivalsViewModel`, `suspend fun refresh(): Boolean`, `refreshGeneration`, `earlyRetryAfter`, `lastResponseTime` |
| Stale fallback + window widening | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsRepository.kt` | `class DefaultArrivalsRepository`, `fun getArrivals(stopId, minutesAfter)`, `private data class LastGood`, `MINUTES_AFTER_DEFAULT = 65`, `MINUTES_AFTER_INCREMENT = 60`, `MINUTES_AFTER_MAX = 1440` |
| Stale flag in UI state | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsUiState.kt` | `sealed interface ArrivalsUiState`, `data class Content(… val isStale: Boolean, …)` |
| Server-clock anchoring | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/ServerClockNormalization.kt` | `fun serverNowOrDeviceClock(serverCurrentTime: Long): Long`, `fun situationEpochToMillis(timestamp: Long): Long` |
| Vehicle poller (map) | `onebusaway-android/src/main/java/org/onebusaway/android/map/RouteVehiclePoller.kt` | `class RouteVehiclePoller`, `fun start/resume/pause/stop`, `VEHICLE_REFRESH_PERIOD_MS = 10_000` (defined in `map/MapDecisions.kt`) |
| Poll backoff (vehicle observations) | `onebusaway-android/src/main/java/org/onebusaway/android/extrapolation/data/TripObservationRepository.kt` | `fun nextPollDelayMs(…)` (referenced by `RouteVehiclePoller`; file not fetched in full) |

Key design facts:

- **Cadence:** arrivals poll every **60 s** (loop lives in the screen, driven by host lifecycle; `ArrivalsViewModel` KDoc); vehicle positions every **10 s** (`VEHICLE_REFRESH_PERIOD_MS`, measured from each load's *completion* so network time is excluded). Polls pause on map `onPause` and resume with only the *remainder* of the period (`nextVehicleDelay`); retained responses survive a pause so the map redraws immediately.
- **Window widening:** `getArrivals` starts at 65 min after now and widens by 60 min while the fetch returns empty, up to 1440 min — but only on *empty*, never on *failed* ("a wider window can't fix a failed request", #2410).
- **Stale fallback:** `DefaultArrivalsRepository` holds `lastGood: AtomicReference<LastGood(snapshot, receivedAt: ElapsedTime, loaded)>`. On refresh failure with prior data it re-projects the last good **server** clock forward by elapsed *monotonic* device time (`ServerTime(lastGood.currentTime) + (elapsedClock.now() - receivedAt)`) so stale ETAs keep advancing without reintroducing device clock skew (#1612), flags `isStale = true`, and republishes via `compareAndSet` so a concurrent fresh load can never be rolled back. A fresh load publishes unconditionally. Failure with *no* prior data → `IOException` → `ArrivalsUiState.Error`.
- **Out-of-order guard:** `ArrivalsViewModel.refreshGeneration` — a refresh applies its result only while still the latest; a user refresh racing the poll loop can't clobber fresher state (#1933). `refresh()` returns whether *fresh* data landed; the poll interval is measured from completion.
- **429 handling:** `earlyRetryAfter` — one early retry per rate-limit streak, until the server may be asked again (`ObaRateLimit.rateLimitedFor()`), so a stop opened mid-cooldown isn't left on stale data for a full minute (#2410).
- **Server-clock discipline:** every ETA/age/alert-window check is computed against the response's server `currentTime`, wrapped in the `ServerTime` type so device-clock values can't leak in (#1612, #1620). Degenerate `currentTime == 0` falls back to the device clock (`serverNowOrDeviceClock`) to avoid ~28-million-minute countdowns.
- **Per-frame dead-reckoning:** between 10 s polls the map sampler dead-reckons vehicles to the frame clock from the retained poll + its monotonic `loadTime` (`RouteVehiclePoller` KDoc).

### Metro today (verified on master 9685075)

- `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` — `class PollingGtfsRealtimeClient`: 10 s poll, doubling backoff to 120 s max on failure; emits `ProviderResult.Success` with `FreshnessMetadata(sourceTimestamp = feed header time, fetchedAt, age, providerId)`.
- `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/ProviderContracts.kt` — `sealed interface ProviderResult` with `Success`, **`StaleSuccess`**, `Unavailable`, `RateLimited(retryAfter)`, `AuthFailure`, `MalformedResponse`, `PartialResult`, `Timeout`, `NetworkFailure`.
- `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` — `startRefreshJob()`: single sequential loop, `delay(backoffMs(failures))` (15 s base, doubling per failure, cap 120 s); vehicles + trip updates + alerts fetched concurrently via `async`; alerts failure never counts toward vehicle backoff; `RateLimited` → status text + backoff. `onVehicles` / `onTripUpdates` / `onServiceAlerts` accept both `Success` and `StaleSuccess` identically. `DepartureRealtime.MAX_PREDICTION_AGE_SECONDS = 120` gates predictions by `(now - reportedAt)` where `now` is device clock.
- `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/StalenessModel.kt` — `class StalenessModel`, `enum Freshness { FRESH, STALE, EXPIRED, ABSENT }`: 12 h fresh / 7 d usable; realtime may only be presented as live while FRESH.
- `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/ConditionalFetch.kt` — `sealed interface ConditionalFetchResult` (`Modified(bytes, etag)` / `NotModified(etag)`), `fun conditionalEtag(headers)` — ETag/304 support for feed fetches.

### Gaps Metro currently lacks

1. **No explicit stale flag on the departure board.** Metro has `StaleSuccess` in the contract and `predictionAgeSeconds` on `Departure`, but `DepartureBoard.kt` / the rider UI carry no `isStale`-equivalent: on poll failure the ViewModel only sets a status string ("Refresh failed: …" / "Live predictions unavailable: …") while the old departures stay on screen with no marker that they are last-good data. OBA's `ArrivalsUiState.Content.isStale` is the missing bit.
2. **No window widening.** Metro board horizon is a fixed 2 h (`DepartureBoard.occurrences`, `horizon = 2.hours`); a stop with no departures in 2 h shows nothing rather than widening.
3. **Device-clock-anchored ETA math.** `DepartureRealtime.resolve` measures prediction age against device `now`; a skewed device clock can reject fresh predictions (age outside 0..120 s) or accept stale ones. OBA anchors on the feed/response server time. Metro *has* the feed header timestamp in `FreshnessMetadata.sourceTimestamp` — it just isn't used as the ETA clock.
4. **No 429 early-retry.** Metro's `ProviderResult.RateLimited` carries `retryAfter`, but `startRefreshJob` treats it as an ordinary failure with backoff; there is no "one early retry when the cooldown ends" path.
5. **No ticking countdown** (see §1: `minutesUntil` frozen at build).

### Verdicts

- **Stale-fallback projection (`lastServerTime + elapsed monotonic time`, `isStale` flag) → REUSABLE CODE (adapted).** The formula and the AtomicReference/CAS publish discipline are small, platform-neutral logic under Apache 2.0; port as a `LastGood`-style holder in the app layer (`app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`) or as a `StaleSuccess`-aware wrapper feeding `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, surfacing an `isStale` flag on the board state. Metro already has `ProviderResult.StaleSuccess` — the OBA piece supplies the *projection + flag* Metro never built on top of it. Retain Apache header + provenance note.
- **Server-clock anchoring (`ServerTime` type + `serverNowOrDeviceClock`) → IDEAS-ONLY (with a reusable fragment).** The *type discipline* (a distinct server-instant type so device clock can't leak into ETA math) is the portable idea; Metro would implement it as a `kotlinx.datetime.Instant` sourced from `FreshnessMetadata.sourceTimestamp` in `DepartureRealtime.resolve` / `DepartureBoard.build`, not by porting OBA's Android `ServerTime` class. The one-line fallback `if (serverTime > 0) serverTime else deviceClock` is trivially reusable as written.
- **Window widening (65 → +60 → 1440) → IDEAS-ONLY.** A loop around the existing board build in `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` (widen `horizon` only on empty, never on fetch failure). Numbers are OBA-tuned (65 min default fits a departures board; Metro's 2 h horizon may want different constants) — take the rule, not the literals.
- **Refresh-generation guard → NOT APPLICABLE / IDEAS-ONLY.** Metro's `startRefreshJob` is a single sequential loop; concurrent user-refresh vs poll races of the OBA kind (#1933) don't exist in that shape. Note it as a constraint if a manual-refresh path is ever added alongside the loop.
- **429 early-retry → IDEAS-ONLY.** Use `ProviderResult.RateLimited.retryAfter` in `IntelliTripViewModel.kt` to schedule one early poll at cooldown end. Small logic, no OBA code to port verbatim (OBA's `ObaRateLimit` is Android/Retrofit-coupled).
- **Pause/resume-with-remainder + dead-reckoning between polls → IDEAS-ONLY.** Metro's `VehicleFollow` (`app/src/main/java/com/intellitrip/VehicleFollow.kt`, `object VehicleFollow`, `fun update(...)`) already does follow-state updates from polls; OBA's remainder-aware resume and per-frame dead-reckoning are refinements to consider for `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` / vehicle rendering, not ports.

---

## 3. Alerts / service alerts — handling and surfacing

### What OneBusAway does

| OBA piece | File | Class / function |
|---|---|---|
| Alert model | `onebusaway-android/src/main/java/org/onebusaway/android/models/ObaSituation.kt` | `interface ObaSituation` (+ `AllAffects`, `Consequence`, `ActiveWindow`, severity constants `SEVERITY_NO_IMPACT … SEVERITY_VERY_SEVERE`) |
| Wire → model (incl. seconds/millis fix) | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/StopArrivalsDataSource.kt` | `internal class DtoSituation` |
| Active-alert planning + severity mapping + hide state | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsRepository.kt` | `fun planActiveAlerts(situations, isActive): List<AlertItem>`, `fun activeAlertFor(situationIds, activeSituationIds): String?`, `fun severityOf(severity: String?): AlertSeverity`, `data class AlertHideState`, `data class AlertItem`, `data class AlertDetails` |
| Hide/read persistence | `onebusaway-android/src/main/java/org/onebusaway/android/database/oba/ServiceAlertDao.kt` | `interface ServiceAlertDao` (`hideDecisions(): Flow`, `markRead`, `setHidden`, `setAllHidden`) |
| Alert dialog | `onebusaway-android/src/main/java/org/onebusaway/android/ui/home/arrivals/ServiceAlertsDialog.kt` | (dialog UI; file fetched, not read in full) |
| Per-leg alerts on itineraries | `onebusaway-android/src/main/java/org/onebusaway/android/ui/tripresults/TripAlerts.kt` | `fun TripLeg.alertItems(): List<TripAlertItem>`, `fun TripLeg.loudestAlertTone(): AlertSeverity?`, `fun TripAlert.contentKey(): String` |
| Region-wide ("wide") alerts | `onebusaway-android/src/main/java/org/onebusaway/android/database/widealerts/AlertsRepository.kt`, `…/ui/home/widealert/WideAlertDialog.kt`, `…/widealerts/GtfsAlertCallBack.kt` | (files listed; `AlertsRepository.kt` fetched, 1004 bytes, not read in full) |
| Active-window check | (legacy helper, referenced by `ArrivalsRepository.toData`) | `SituationUtils.isActiveWindowForSituation(situation, nowEpochMs)` |

Key design facts:

- **Active-first, then group by content.** `planActiveAlerts` filters to the active set *first* (active-window check against server `now`), then groups by `contentKey` — a key over the rider-visible text — so an expired duplicate can't become a group's representative and suppress a still-active one, and a feed republishing the same disruption under a fresh id doesn't read as a new alert. Each row carries the full grouped id set (`AlertItem.situationIds`) so hide state follows the *content* as the feed rotates ids (#1593).
- **Severity mapping:** `severityOf` maps `NO_IMPACT` → INFO, `SEVERE`/`VERY_SEVERE` → ERROR, everything else (including unknown) → WARNING — an unstated severity is never silently demoted to INFO. Same rule on the OTP leg path (`TripAlertSeverity.tone()`).
- **Hide state is a reactive overlay, not a re-fetch.** `ServiceAlertDao.hideDecisions()` is a `Flow` of explicit hide/show decisions; `AlertHideState.isHidden(alert, hideByDefault)` resolves: explicit hide on any grouped id wins → explicit show → "hide all alerts" preference. Visibility is a total function of snapshot + store, so hiding updates every surface with no re-fetch and no flash. Read is stamped separately (`markRead`); the dialog's content comes from the last good response (`alertDetails(id)`), never a fresh fetch.
- **Per-arrival indicator:** `activeAlertFor` returns the first of an arrival's `situationIds` that is currently active, so a row lights up only for an alert the banner is also surfacing (#1687 Bug 2).
- **Per-leg, loudest-first:** trip alerts are drawn under the leg they belong to (one row per distinct alert, loudest first), never collapsed to a single head-of-itinerary banner; a leg's symbol is marked with its loudest tone.
- **Wire-unit normalization:** `situationEpochToMillis` (see §2) normalizes seconds-or-millis active windows to millis at the adapter, mirroring the server's own `toMillis` (magnitude threshold 1e12).

### Metro today (verified on master 9685075)

- `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/RealtimeEntities.kt` — `data class ServiceAlert(id, headline, severity: AlertSeverity { INFO, WARNING, SEVERE }, affectedRoutes: Set<RouteKey>, affectedStops: Set<StopKey>, affectsAgency: AgencyId?)`. **No `description`, no `url`, no `activePeriod`/active-window fields, no `cause`/`effect`.**
- `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` — `GtfsRealtimeMapper.alerts(feed)`: headline = first translation of `headerText` else `descriptionText`; severity 4 → SEVERE, 3 → WARNING, else INFO; `affectedRoutes`/`affectedStops` from `informedEntities`. **GTFS-RT `active_period` is dropped on the floor — the mapper never reads it.**
- `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` — `onServiceAlerts` stores `serviceAlerts` + `serviceAlertsFetchedAt` in state; alerts refresh on the same poll, and an alerts failure never counts toward vehicle backoff. **The only consumer found is `accessibilityAlerts = current.serviceAlerts`** (feeds the step-free-badge suppression logic); `grep serviceAlerts` over `app/src/main/java/com/intellitrip/ui/ExploreScreen.kt` and `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` returns nothing — no service-alert banner, dialog, badge, or per-departure indicator exists in the rider UI.
- No hide/read persistence for alerts anywhere in the Metro tree; no `contentKey`-style identity.

### Gaps Metro currently lacks

1. **No active-window filtering** — and the data to do it (`active_period`) is discarded in the mapper. An expired alert and a future alert are indistinguishable from a live one.
2. **No alert description / URL / cause / effect** — headline-only `ServiceAlert` can't fill a details dialog.
3. **No surfacing at all** in rider UI (no banner/dialog/badge); alerts only suppress accessibility badges.
4. **No per-departure alert linkage** (see §1) and no per-row indicator.
5. **No hide/read state**, no content-identity dedup (a republished alert under a new id would duplicate).

### Verdicts

- **`planActiveAlerts` + `activeAlertFor` + `severityOf` → REUSABLE CODE (adapted).** Small pure functions, no Android dependencies except the `AlertSeverity` enum they map onto (Metro's own `AlertSeverity` in `RealtimeEntities.kt` is the direct analogue). Port into `core/atlas-domain/.../RealtimeEntities.kt` (or a new `AlertPlanning`-style pure module beside it) once `ServiceAlert` gains active-window fields: filter-active-first, group-by-content-key, per-departure first-active-id, unknown-severity → WARNING. Keep Apache header + provenance note. **Prerequisite:** the mapper must first preserve `active_period` (below).
- **Preserving `active_period` + description/url in `GtfsRealtimeMapper.alerts` → IDEAS-ONLY (Metro-native work).** OBA's `DtoSituation` shows which fields matter, but Metro decodes protobuf directly — this is extending Metro's own `ServiceAlert` and mapper, not porting OBA code.
- **`situationEpochToMillis` → NOT NEEDED for Metro's protobuf path (note, don't port blindly).** The seconds-vs-millis ambiguity is an **OBA REST** artifact (server converts GTFS-RT seconds to millis on ingestion inconsistently). Metro's GTFS-RT `active_period` is canonically seconds per spec — normalize once at the mapper to `Instant`, no magnitude heuristic. Port the *test* (both units accepted) only if Metro ever ingests OBA REST.
- **Hide/read persistence (`ServiceAlertDao` + `AlertHideState` overlay) → IDEAS-ONLY.** The Room DAO is Android/Room-coupled; Metro's durable stores are `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` (atomic flat file) and the `core/atlas-contracts` durable abstractions. Take the *architecture*: hide decisions as a reactive flow, visibility as a pure function of (snapshot + decisions + preference), dialog content from last-good data — reimplement on Metro's store.
- **Per-leg loudest-first alert rows (`TripAlerts.kt`) → IDEAS-ONLY.** Applies when Metro's routing surfaces itineraries with legs (`core/atlas-routing/...`); Metro's `Journey` model has no alert attachment today. The rule "one row per distinct alert, loudest first, hung under its own leg" is the portable design.

---

## 4. Stop search / nearby stops / favorites / recent stops UX

### What OneBusAway does

| OBA piece | File | Class / function |
|---|---|---|
| Stop search | `onebusaway-android/src/main/java/org/onebusaway/android/ui/search/StopSearchRepository.kt` | `interface StopSearchRepository`, `class DefaultStopSearchRepository`, `fun ObaStop.toStopSearchResult(userInfo)` |
| Search origin | `onebusaway-android/src/main/java/org/onebusaway/android/location/SearchCenter.kt` | `class SearchCenter` (referenced; file not fetched) |
| Location-backed search source | `onebusaway-android/src/main/java/org/onebusaway/android/api/data/LocationSearchDataSource.kt` | `fun stopsNearOrEmpty(lat, lon, query, …)` (referenced) |
| Recents dropdown (mixed stops + routes) | `onebusaway-android/src/main/java/org/onebusaway/android/ui/home/chrome/SearchRecentsDropdown.kt` | `fun SearchRecentsDropdown(recents: List<RecentItem>, onRecentStop, onRecentRoute)` |
| Stop favorites + custom names | `onebusaway-android/src/main/java/org/onebusaway/android/database/oba/StopFavoritesRepository.kt` | `class StopFavoritesRepository`, `fun setFavorite(…)`, `fun setUserName(…)`, `KeyedMutex` write guard |
| Route favorites | `onebusaway-android/src/main/java/org/onebusaway/android/database/oba/RouteFavoritesRepository.kt` | `class RouteFavoritesRepository` (fetched; not read in full) |
| Recent-stop recording (use count) | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsRepository.kt` | `fun recordStop(stop, now): Boolean`, `stopDao.markStopUsed(…)` — once per session, latched on write |
| Per-stop hidden routes / "show only this route" | `onebusaway-android/src/main/java/org/onebusaway/android/ui/arrivals/ArrivalsRepository.kt` + `ArrivalsViewModel.kt` | `fun setHiddenRoutes(stopId, routeIds)`, `fun showOnlyRoute/hideRoute/unhideRoute/showAllRoutes` |

Key design facts:

- **Search = server query + local decoration.** `DefaultStopSearchRepository.search(query)` resolves a "near me" centre (`SearchCenter`), calls `stopsNearOrEmpty` (server-side stop number/name search near the user), then decorates each hit with the user's own data — favorite flag and custom name from the stop-user-info map. A transport/parse failure is `Result.failure`; a server error code yields *no results* (not an error). Display name = custom name if the rider renamed the stop (#2414), else the formatted server name; `isCustomName` is carried so the UI can show it.
- **Recents are earned by use, not by starring.** Viewing a stop records it (`markStopUsed`, bumps `USE_COUNT`) **once per session** — not on every 60 s poll — so Recent stops reflect stops the rider actually opened. The recents dropdown mixes stops and routes in one list with distinct glyphs, reusing the same row content as search results; tapping reveals the stop/route on the map.
- **Favorite writes are order-safe.** `StopFavoritesRepository.setFavorite` *ensures the row exists first* (inserts identity — id/name/code/coords + current region — only when absent, never clobbering an existing custom name/use-count), then flips the flag; a per-stop `KeyedMutex` serializes rapid star/unstar taps so two taps can't land out of order (#2001). The same guard covers renames, so a star and a rename racing can't each insert the row and lose the other's write. Starring a stop works from the focus banner the moment a stop is focused, not only after its arrivals load (#684).
- **Route stars are wholesale + backfilled.** Starring a route stars the whole route (#1751) and backfills full route details (short/long name, URL) from the API so the long name renders later; the starred-id set is a reactive `Flow` overlaid by the ViewModel, so star toggles re-flag rows and re-order the list (starred route groups lift to the top) with no re-fetch.
- **Per-stop route filtering** (#2366): hide-this-route / show-only-this-route / show-all, stored per stop, applied as a reactive overlay (no re-fetch); only routes the stop still serves count toward the hidden set.

### Metro today (verified on master 9685075)

- `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` — `class SavedPlacesStore`, `data class SavedStop(feedId, stopId, name, lat, lon, savedAt, lastRouteId?)`: atomic temp-file + backup writes, `adoptFeedScope`, v2 header. **Saved stops only** — one flat list, no favorite-vs-recent distinction, no use-count, no custom names, no route favorites, no per-stop route hiding.
- `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` — nearby stops come from the on-device static provider (`stops` sorted by distance, `maxStops = 6`, `perStop = 3`, radius filter). **There is no stop-search UI or search module anywhere in the Metro tree** (no `search/` files; `grep` over the tree file confirms).
- Metro already has a per-key lock primitive in another module: `core/atlas-gtfs-static/.../PlatformLock.kt` (+ `SimpleLock` expect/actual).

### Gaps Metro currently lacks

1. No stop search (by name or stop number) at all.
2. No recents (no use-count / last-used tracking on viewed stops).
3. No custom stop names; no stop favorites distinct from saved places.
4. No route favorites; no per-stop hidden-routes / show-only-this-route.

### Verdicts

- **All of §4 → IDEAS-ONLY.** These are UX + store-shape patterns, not portable code: OBA's implementations are Room/ContentProvider-coupled (`StopDao`, `RouteFavorites`, `ImportGate`) while Metro persists via `SavedPlacesStore`'s flat file and KMP contracts. What transfers:
  - *Search decorates server results with local user data* (favorite/custom name) — maps to Metro as: search the on-device static index, decorate with `SavedPlacesStore` state. Touch: new search UI + `core/atlas-gtfs-static/.../InMemoryStaticTransitProvider.kt` (or `StopTimeIndex.kt`) for the lookup.
  - *Recents via once-per-session use-count* — add `lastUsedAt`/`useCount` to `SavedStop` in `SavedPlacesStore.kt`; record on stop-focus, not on every poll.
  - *Ensure-row-before-favorite + per-key write guard* — Metro's `PlatformLock.kt` already supplies the primitive; the *rule* (insert identity only when absent; serialize per stop id) ports as logic into `SavedPlacesStore.kt`.
  - *Reactive favorite overlay (star re-orders with no re-fetch)* — architecture for `IntelliTripViewModel.kt` state derivation; OBA's `favoriteRouteIds(): Flow<Set<String>>` is the shape to copy.
  - *Per-stop hidden routes* — new per-stop filter state alongside `SavedPlacesStore.kt`, applied in `DepartureBoard.kt`'s build step as a pure filter.

---

## 5. Region / agency configuration (many agencies, one app)

### What OneBusAway does

| OBA piece | File | Class / function |
|---|---|---|
| Region model | `onebusaway-android/src/main/java/org/onebusaway/android/region/Region.kt` | `data class Region` (equality by `id` only), `val sidecarId`, `val sidecarTarget`, `val usesOtp2` |
| Region repository | `onebusaway-android/src/main/java/org/onebusaway/android/region/RegionRepository.kt` | `interface RegionRepository`, `class DefaultRegionRepository`, `val region: StateFlow<Region?>`, `suspend fun refresh(): RegionStatus`, `fun choose/addCustomRegion/deleteCustomRegion` |
| Pure selection decisions | `onebusaway-android/src/main/java/org/onebusaway/android/region/RegionResolution.kt` | `sealed interface RegionStatus` (`Skipped`/`Fixed`/`Changed`/`Unchanged`/`NeedsManualSelection`/`Failed`), `REGION_UPDATE_THRESHOLD_MS` (7 days), `fun shouldForceReload(…)`, `fun resolveRegionStatus(current, closest, autoSelect)` |
| Directory client + bundled fallback | `onebusaway-android/src/main/java/org/onebusaway/android/api/bridge/RegionsClient.kt` | `object RegionsClient`, `fun fetchRegionsFromServer(context)`, `fun parseBundledRegions(context)` (bundled `R.raw.regions_v3`) |
| Region cache / mapping | `onebusaway-android/src/main/java/org/onebusaway/android/region/RegionCache.kt`, `RegionMapper.kt`, `RegionStateHolder.kt` | (listed; not fetched in full) |

Key design facts:

- A `Region` is one deployment's **endpoints + capabilities**: `obaBaseUrl`, `siriBaseUrl`, `bounds[]`, `supportsObaDiscoveryApis` / `supportsObaRealtimeApis` / `supportsSiriRealtimeApis`, `otpBaseUrl` + `otpBaseGraphqlUrl` (non-blank GraphQL URL is *the* explicit protocol signal — `usesOtp2` — never sniffed from URL shape), separate bikeshare flags per protocol (OTP1 vs OTP2 genuinely differ per region), `sidecarBaseUrl` + `sidecarRegionId`/`sidecarTarget` (host *and* id jointly identify a sidecar), payment fields, `custom` flag.
- **Selection is pure and explicit:** `resolveRegionStatus` picks the closest region by bounds when auto-select is on; a *custom* region (user-added via deep link, negative id so it can't collide with directory ids, no bounds) is **never auto-replaced** and never auto-selected; manual selection is a first-class outcome (`NeedsManualSelection` with the usable regions sorted by name). Force-reload rule is a pure function: no region yet, cache older than **7 days**, or app version increased.
- **Resilience:** live directory fetch, with a **bundled `regions_v3` fallback** parsed offline; custom regions survive directory refreshes. All caches are **region-scoped** — `StopCacheRepository` refuses region-less queries so feeds can never mix.
- Capability flags gate features per deployment (e.g. a region without realtime APIs simply doesn't offer them) rather than the app probing endpoints and failing.

### Metro today (verified on master 9685075)

- Metro is **single-feed by construction**: `core/atlas-domain/.../Agency.kt` is a per-feed static record (`id`, `feedId`, `name`, `url`, `timezone`, `lang`, `phone`, `fareUrl`, `email`); every realtime entity is keyed by `FeedId` (ADR-011, `docs/ADR/011-gtfs-feed-identity-and-service-time.md`); `core/atlas-contracts/.../RealtimeProviders.kt` (`TransitRealtimeProvider` / `TripUpdateProvider` / `ServiceAlertProvider`) are feed-scoped; `core/atlas-scope/.../ScopeEngine.kt` + `DefaultScopeResolver.kt` resolve *viewport/focus* scope (camera/data/render), not agency scope. There is no region directory, no capability-flag set, no bounds-based feed selection, no custom-feed affordance.

### Gaps / assessment

- Metro has **no multi-agency gap to fix today** — it is a Metro Transit app, and OBA's region machinery exists to serve dozens of deployments. The gap is *future-facing*: if Metro ever adds a second agency (e.g. MVTA, SouthWest Transit), it currently has no place to put per-deployment endpoints, capability flags, or bounds-based selection; the `FeedId` seam is the right anchor point (a Region-like config attaches to a `FeedId`, it does not replace it).

### Verdicts

- **`shouldForceReload` + `resolveRegionStatus` → REUSABLE CODE (adapted, future use).** Tiny pure functions, no Android dependencies, Apache 2.0. They are the only pieces worth lifting verbatim (adapted to Metro's `FeedId`/feed-directory types when/if a second feed lands). Keep Apache header + provenance note.
- **The rest of the region system → IDEAS-ONLY.** Take the design rules, not the code: (1) capability flags per deployment instead of endpoint probing; (2) an explicit protocol signal (a non-blank URL field) instead of sniffing; (3) custom/user-added feeds never auto-replaced, with out-of-band ids; (4) bundled fallback directory; (5) every cache scoped by feed/region id, never unscoped. If built, it lands as a new feed-directory module beside `core/atlas-scope/` + `core/atlas-gtfs-static/.../StaticFeedRefresher.kt`, keyed off `FeedId`.

---

## 6. Offline / caching behavior for arrivals

### What OneBusAway does

- `onebusaway-android/src/main/java/org/onebusaway/android/database/oba/StopCacheRepository.kt` — `class StopCacheRepository`, `data class CachedViewport`: read-through Room cache of **map stops per viewport** + route-id → GTFS-type lookup for marker colours. `stopsFor(…)` returns cached stops overlapping a viewport not older than the TTL, capped (`MAX_CACHED_STOPS_PER_REGION = 4000`, "an order of magnitude above the in-memory viewport LRU (200)"); `save(nearby, regionId, now)` upserts a network load and evicts. All rows region-scoped; TTL is a purely local wall-clock timer. Backed by `database/oba/MapStopCacheDao.kt` / `MapStopCacheEntities.kt` / `MapStopCacheMappers.kt`.
- **Arrivals themselves are not cached offline.** The only arrivals durability is the in-memory `lastGood` stale fallback (§2). `NearbyArrivalsSupport.kt` holds the in-memory Unsupported-verdict memo.
- `onebusaway-android/src/main/java/org/onebusaway/android/extrapolation/data/` — `TripStateCache.kt`, `NeighborTripCache.kt`, `ShapeCache.kt`, `BoundedLruCache.kt`: bounded in-memory caches backing trip observation / dead-reckoning, not offline arrivals.

### Metro today (verified on master 9685075)

- Metro's static GTFS is **fully on-device** (ZIP parse → binary cache → disk index): `core/atlas-gtfs-static/.../StaticFeedBinaryCache.kt`, `StaticFeedSnapshotStore.kt`, `StaticFeedRefresher.kt`, `StopTimeIndex.kt`; `core/atlas-offline/.../OfflineRegistry.kt`, `StalenessModel.kt` (12 h fresh / 7 d usable), `OfflineBasemapStore.kt`; `core/atlas-gtfs-realtime/.../ConditionalFetch.kt` (ETag/304). Workchain WO-016 covers wasm realtime durable snapshots (`docs/workchains/WO-016-wasm-realtime-durable-snapshots.md`).

### Assessment

- OBA needs a viewport stop cache **because it is server-dependent**; Metro's on-device static index already answers "which stops are near me" offline, so the pattern is largely obviated. Metro is *ahead* of OBA here for static data, and roughly at parity for realtime (in-memory last-good vs durable snapshots in progress via WO-016).
- The one transferable discipline is TTL + per-feed eviction caps on any future viewport cache (e.g. if Metro ever caches rendered stop clusters in `core/atlas-map/.../TransitRenderPipeline.kt`).

### Verdict

- **IDEAS-ONLY.** TTL-cutoff + upsert-and-evict + per-region cap shape from `StopCacheRepository` (adapt the constants, not the Room code). No offline-arrivals pattern exists in OBA to take — do not claim otherwise.

---

## 7. Consolidated verdict table

| # | Pattern (OBA source) | Verdict | Metro file it would touch |
|---|---|---|---|
| 1a | Duplicate trip-instance collapse — `ArrivalDedup.kt` / `collapseDuplicateTripInstances` | **REUSABLE CODE** (adapted; keep rule-2 heuristic warning) | `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` (`GtfsRealtimeMapper`) |
| 1b | References-pool snapshot — `StopArrivalsDataSource.kt` / `StopArrivals` | IDEAS-ONLY | — (no Metro equivalent needed; `FeedId` keys already do this) |
| 1c | Truncation surfacing — `NearbyArrivalsDataSource.kt` / `limitExceeded` | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 1d | Ticking ETA — `ArrivalInfo.kt` / `liveEta(now)` | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` (`minutesUntil`) |
| 2a | Stale fallback + `isStale` — `ArrivalsRepository.kt` / `LastGood`, `ArrivalsUiState.kt` / `Content.isStale` | **REUSABLE CODE** (adapted projection + flag) | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 2b | Server-clock anchoring — `ServerClockNormalization.kt` / `serverNowOrDeviceClock` | IDEAS-ONLY (+ 1-line fallback reusable) | `app/src/main/java/com/intellitrip/DepartureRealtime.kt` (use `FreshnessMetadata.sourceTimestamp` as ETA clock) |
| 2c | Window widening 65→+60→1440 — `ArrivalsRepository.kt` | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` (`occurrences` horizon) |
| 2d | 429 early-retry — `ArrivalsViewModel.kt` / `earlyRetryAfter` | IDEAS-ONLY | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`RateLimited.retryAfter`) |
| 3a | Active-alert planning — `ArrivalsRepository.kt` / `planActiveAlerts`, `activeAlertFor`, `severityOf` | **REUSABLE CODE** (adapted; needs `active_period` first) | `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/RealtimeEntities.kt` (+ mapper) |
| 3b | Alert field preservation (`active_period`, description, URL) | IDEAS-ONLY (Metro-native mapper work) | `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` (`GtfsRealtimeMapper.alerts`) |
| 3c | Hide/read overlay — `ServiceAlertDao.kt` / `AlertHideState` | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` (store shape) + `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` |
| 3d | Per-leg loudest-first rows — `TripAlerts.kt` / `alertItems`, `loudestAlertTone` | IDEAS-ONLY | `core/atlas-routing/` journey rendering (when legs gain alerts) |
| 4 | Search / recents / favorites / per-stop route filter — `StopSearchRepository.kt`, `SearchRecentsDropdown.kt`, `StopFavoritesRepository.kt`, `ArrivalsViewModel.kt` (`showOnlyRoute`…) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, new search UI |
| 5a | Pure region decisions — `RegionResolution.kt` / `shouldForceReload`, `resolveRegionStatus` | **REUSABLE CODE** (adapted; future multi-feed use) | New feed-directory module (anchor: `FeedId`); beside `core/atlas-scope/` |
| 5b | Region system (endpoints, capability flags, directory, custom feeds) | IDEAS-ONLY | Same as 5a |
| 6 | Viewport stop cache TTL + eviction — `StopCacheRepository.kt` | IDEAS-ONLY | `core/atlas-map/src/commonMain/kotlin/com/intellitrip/map/TransitRenderPipeline.kt` (only if a viewport cache is ever built) |

**Top 5 by value for Metro, in order:**

1. **§2a — stale fallback + `isStale` flag (REUSABLE CODE).** Metro already has `ProviderResult.StaleSuccess` and `FreshnessMetadata` but never surfaces staleness on the board; OBA's monotonic projection + CAS-publish + flag is the missing half.
2. **§3a + §3b — alert active-window filtering (REUSABLE CODE once the mapper preserves `active_period`).** Metro currently drops `active_period` and surfaces alerts nowhere in rider UI; this is the biggest rider-visible gap in the pass.
3. **§1a — duplicate trip-instance collapse (REUSABLE CODE).** Small, pure, prevents a whole class of double-listed departures; needs the static trip's block id as the phantom input.
4. **§2b — server-clock-anchored ETA math (IDEAS-ONLY).** Metro has the feed header timestamp already; using it as the ETA clock closes a device-skew hole in `DepartureRealtime.resolve`'s 120 s freshness gate.
5. **§4 — recents + search (IDEAS-ONLY).** No stop search and no recents exist in Metro at all; OBA's once-per-session use-count + search-decorated-with-local-data is the proven shape, built on `SavedPlacesStore.kt`.

## 8. What Metro currently lacks (gap list, all verified against master files)

1. No duplicate-trip-instance dedup (§1).
2. No occupancy on `Vehicle`/`Departure` (§1).
3. No per-departure alert linkage; `ServiceAlert` has no description/URL/active-period (§1, §3).
4. No `isStale` surfacing on the departure board (§2).
5. No window widening; fixed 2 h horizon (§2).
6. ETA math anchored on device clock, not feed header time (§2).
7. No 429 early-retry despite `RateLimited.retryAfter` existing (§2).
8. No ticking countdown — `minutesUntil` frozen at build (§1).
9. No service-alert banner/dialog/badge/per-row indicator in rider UI; alerts only suppress accessibility badges (§3).
10. No stop search, no recents, no custom stop names, no route favorites, no per-stop hidden routes (§4).
11. No multi-feed/region configuration (future-facing only; Metro is single-agency by design today) (§5).
12. Silent board truncation with no `limitExceeded` signal (§1).

## 9. Could not verify live

- **OBA's 60 s arrivals poll loop body** — the loop itself lives in a Compose screen/host file (`ArrivalsViewModel` KDoc states it; the screen file was not fetched). The 60 s figure is attested by the ViewModel KDoc and by repeated "every 60s poll" comments in `ArrivalsRepository.kt`, not by reading the loop. The 10 s vehicle period **was** verified (`MapDecisions.kt:95`).
- **`TripObservationRepository.nextPollDelayMs` and `RateLimitGate`** — found via code search (`search/code`) but files not fetched; backoff shape beyond `RouteVehiclePoller`'s KDoc is unconfirmed.
- **`ArrivalAdapters.asArrivalData`** — referenced by `StopArrivals`/`NearbyArrivals` but not fetched in full; the wire→`ArrivalData` mapping details (e.g. corrupt-timestamp dropping) are taken from callers' KDoc, not the adapter source.
- **`WideAlertDialog` / `AlertsRepository` (wide alerts), `ServiceAlertsDialog` internals, `SearchCenter`, `RegionCache`/`RegionMapper`, `RouteFavoritesRepository` internals** — files located (and in two cases fetched) but not read in full; claims about them above are limited to what their callers/documented interfaces state.
- **Whether Metro's rider UI surfaces `serviceAlerts` anywhere besides `accessibilityAlerts`** — checked by `grep serviceAlerts` over `IntelliTripViewModel.kt`, `ExploreScreen.kt`, and `MapFeatureSheet.kt` (master). Other UI files (`SecondaryScreens.kt`, `RiderNavigation.kt`, `MapChrome.kt`) were **not** grepped for alert surfacing; a banner there would have been missed. Recommend a confirming grep before treating gap #9 as absolute.
- **Live Metro Transit feed behavior** (duplicate trip instances, alert `active_period` values) — not probed; gap #1 is latent, not observed.
- **OBA `main` HEAD SHA at read time** — tree/contents were read live but the exact commit SHA was not recorded; file contents are as of 2026-12-07.
