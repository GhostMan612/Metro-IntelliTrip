# REA Pass 2 — Deep Pass: OneBusAway Android → Metro-IntelliTrip

- **Date:** 2026-12-07
- **Target:** `OneBusAway/onebusaway-android`, `main`
- **Metro baseline:** `GhostMan612/Metro-IntelliTrip`, master `9685075` (verified live via `gh api` at read time; HEAD commit date 2026-12-07T13:41:20Z — same SHA pass 1 used).
- **Method:** read-only via `gh api` (contents/tree/search). No clone, no `git`, no build, no code copied into any repo, no PR.
- **Builds on:** `~/workspace/metro-intellitrip-docs/rea-pass-1/onebusaway.md` (326 lines). Pass-1 findings are NOT repeated here except where this pass re-verifies or corrects them. This file covers only what pass 1 left unread, plus live re-verification of the license, the 12-item gap list, and the `serviceAlerts` surfacing question.
- **Evidence scratch (not deliverables):** `~/workspace/metro-intellitrip-docs/rea-pass-2/oba2/` (OBA files fetched via API), `metro-*.kt` (Metro files fetched via API), `metro-tree.txt` (671-path Metro master tree).

## 0. License re-verified live — REUSABLE CODE (same license both sides)

- **Upstream HEAD checked:** `27c5818fcabf1fcfb021124eb27094f8a2232a72`, committed 2026-11-02T07:17:13Z ("Night light: Start/Stop Light toggle… (#2425)"); repo `pushed_at` 2026-11-30T21:48:09Z, default branch `main`.
- **LICENSE file text (607 bytes, read live):** `Copyright (C) 2011 Paul Watts and individual contributors. All rights reserved. Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0 …` — **Apache License 2.0, unchanged from pass 1.**
- GitHub's API `license` field still reads `spdx_id: NOASSERTION` / `key: "other"` — do not trust it; the file text is unambiguous. Every source file read in this pass carries the standard Apache 2.0 header (most `Copyright (C) 2026 Open Transit Software Foundation`; older files `Copyright (C) 2011 Paul Watts …`).
- **Metro is also Apache 2.0.** Pass-1 conditions still apply: retain per-file headers, preserve copyright notices, state significant changes, no OBA/OTSF trademarks. Ported functions keep their Apache header + a one-line `Adapted from OneBusAway/onebusaway-android …` provenance note.
- **No upstream movement since pass 1:** HEAD (`27c5818`, 2026-11-02) predates pass 1's read (2026-12-07) and there have been no commits since — the tree pass 1 read is the tree this pass read. Nothing in pass 1's findings was invalidated by upstream change.

## 1. Deep reads — every pass-1 "could not verify live" item, resolved

All paths are under `onebusaway-android/src/main/java/org/onebusaway/android/…` unless noted. Line numbers are from the files as fetched at HEAD `27c5818`.

### 1a. The 60 s arrivals poll loop — VERIFIED (direct read)

**File:** `ui/arrivals/ArrivalsContent.kt`

- `REFRESH_PERIOD = 60.seconds` — line 89, KDoc: "Refresh interval matching the legacy ArrivalsListFragment (fixed 60s, not the server value)."
- `nextArrivalsPollDelay(sinceLastResponse, earlyRetryAfter)` — line 97: `(earlyRetryAfter ?: REFRESH_PERIOD) - sinceLastResponse`, coerced into `[0, REFRESH_PERIOD]`. The delay is measured from the last *response*, not from the last poll start, so a slow fetch does not shorten the next interval — and a pause/resume keeps the same schedule (KDoc lines 92–96).
- `ArrivalsPolling(viewModel)` — lines 110–120: a `@Composable` that runs `lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (isActive) { delay(nextArrivalsPollDelay(WallTime.now() - viewModel.lastResponseTime, viewModel.earlyRetryAfter)); viewModel.refresh() } }`. Runs only while RESUMED (cancelled on pause, like the legacy Handler) and refreshes immediately on resume if the wait already elapsed (KDoc lines 104–109). Shared by the standalone screen and the map panel.
- `ALERT_PAGE_SIZE = 3` — line 102: the alert list shows 3 alerts before the "show more" link, page size 3 per tap — "keeps a busy alert feed from crowding out the arrivals."

**Companion read — `ui/arrivals/ArrivalsViewModel.kt` (317 lines, fetched in full):**

- `lastResponseTime: WallTime` — line 107: wall-clock time of the last completed load, read by the screen's polling loop.
- `earlyRetryAfter: Duration?` — lines 111–117: "How soon after `lastResponseTime` to poll again when that refresh met a rate limit… Only after the first refresh in a row that wasn't fresh: one early retry per streak, so a limit that persists doesn't speed the board up. Null otherwise."
- `refreshGeneration` — line 131, KDoc lines 124–130: a plain `Int` bumped at the start of every `refresh()`; a refresh applies its result only while still the latest. The poll loop awaits its own `refresh()` sequentially, but `manualRefresh`/`loadMore` each launch one concurrently, so a user refresh can finish out of order — without the guard the older-started one would clobber the fresher result (#1933). Confined to the ViewModel dispatcher, so no synchronization needed.
- `refresh(): Boolean` — lines 142–167: suspends until done (so the poll loop measures the 60 s interval from completion); on generation mismatch returns `false` without applying anything (lines 150–151); sets `lastResponseTime = WallTime.now()` (line 151); `fresh` is true only when a fresh network response landed and was applied — stale fallback, hard failure, or a superseded completion return `false`; `earlyRetryAfter = if (!fresh && lastRefreshFresh) rateLimit.rateLimitedFor() else null` (line 165). A failed refresh keeps existing content; `ArrivalsUiState.Error` surfaces only when there is nothing to show.

**Verdict — `nextArrivalsPollDelay` + `ArrivalsPolling` shape → REUSABLE CODE (adapted).** The delay formula and the RESUMED-scoped loop are small, pure/Compose-idiomatic logic under Apache 2.0. Metro touch: `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`startRefreshJob` — currently a single sequential loop with `delay(backoffMs(failures))`, 15 s base doubling to 120 s cap) and/or `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`. The portable core is: *measure the interval from the last completed response, not from poll start; clamp the early-retry delay into the same bound; one early retry per rate-limit streak.* The Compose `repeatOnLifecycle(RESUMED)` wrapper is Android/Compose-coupled — Metro takes the timing rule, not the composable. Note the cadence difference: OBA polls arrivals every 60 s; Metro polls realtime every 10 s (per `PollingGtfsRealtimeClient.kt`) — the 60 s literal is OBA-tuned and must NOT be copied as a constant; take the formula.

**Verdict — `refreshGeneration` guard → NOT APPLICABLE today / IDEAS-ONLY (constraint).** Confirms pass 1's call: Metro's `startRefreshJob` is a single sequential loop with no concurrent manual-refresh path, so the race the guard fixes (#1933) cannot occur. Record it as a constraint: *if* a manual-refresh path is ever added alongside the loop, the generation guard (or equivalent) must come with it. No Metro file to touch now.

### 1b. `TripObservationRepository.nextPollDelayMs` + `RateLimitGate` — VERIFIED (direct read)

**File:** `extrapolation/data/TripObservationRepository.kt` (287 lines, fetched in full)

- `DEFAULT_POLL_INTERVAL_MS = 10_000L` — line 33; `MAX_BACKOFF_MULTIPLIER = 8` — line 34; `FIRST_RETRY_DELAY_MS = 1_000L` — line 35.
- `nextPollDelayMs(consecutiveFailures, intervalMs, rateLimited = false)` — lines 53–61, pure function: `0` failures → `intervalMs`; otherwise exponential retry doubling per failure, capped at `intervalMs * 8`; the shift is bounded (`coerceAtMost(30)`) so a long outage can't overflow. The retry *start* depends on `rateLimited`:
  - Otherwise (dropped connection, 5xx): starts at 1 s — below the interval — "the failed poll may be a session's first, with nothing on screen yet, and a prompt retry usually lands."
  - Rate-limited: starts at `intervalMs` (normal cadence once, then doubling) — "a 429 adds no load beyond healthy polling. A prompt retry would be refused too and may count against the quota." The KDoc is candid that the refusal duration is barely measured (one probe of Puget Sound's edge limiter, 2026-10-23: still refused at 10 s, clear by 20 s), so the interval is chosen to cost nothing extra, not to match a known block length.
- `pollWithBackoff(intervalMs, fetch, onSuccess)` — lines 164–180: `while (true)` loop; on success resets `failures = 0` and `rateLimited = false`; on failure increments `failures` and latches `rateLimited = rateLimited || it.isRateLimited` (sticky across the streak); delays `nextPollDelayMs(failures, intervalMs, rateLimited)`.
- The repository's Flows are **cold and per-collector** (KDoc lines 64–75): each poll loop runs only while its Flow is collected and stops the moment collection is cancelled — no shared singleton poller, no manual start/stop. Consumers read the current snapshot synchronously via `lookupTripState(tripId)` (cheap, fine for per-frame loops).
- Also in this file: `OfferedSchedules` (lines 262–282) — a per-trip "next try" schedule so schedule/shape backfills are offered on a staggered cadence rather than all at once.

**File:** `api/net/RateLimitGate.kt` (81 lines, fetched in full)

- One "rate-limited until T" gate per deployment, shared by every request that deployment is sent (#2410). After any request comes back a 429, the gate stays closed until `COOLDOWN` after that request was *sent*; a request meant for that deployment in the meantime fails fast with `RateLimitedException` **without touching the network**.
- Rationale (KDoc lines 27–37): Puget Sound's limit is one bucket for everything the client sends — the AWS edge applies it (`Server: awselb/2.0`) before the API key is even read (#2405). A caller backing off on its own doesn't help while the others keep draining the bucket; failing fast keeps each caller's existing error path, and a poll loop's backoff still sees the failure as `isRateLimited`. Holding requests until the gate reopened would release them together — the burst that trips the limit in the first place.
- Keyed by deployment (base URL), so one region's limit doesn't block another. `pass(deployment, block)` (lines ~54–59): returns a fast failure if closed; otherwise runs the block and closes the gate on a *real* 429 only (a local refusal passed back out of the block was never sent, so it says nothing new). The cooldown counts from when the request was *sent*, not when its 429 arrived — a request already in flight when the gate closed doesn't push the gate out. `closedFor(deployment)` — line 61; `close(deployment, sentAt)` — lines 65–68, `maxOf` so a later-sent 429 holds longer.
- `COOLDOWN = 10.seconds` — line 79, a tuning constant signed off in #2410: the API sends no `Retry-After`; the only measurement is the same 2026-10-23 probe (refused at 10 s, clear by 20 s). It matches the poll loops' first retry after a 429 (`nextPollDelayMs`), so that retry is the first request through with nothing else sent in the meantime; it "must not be longer." If the limit is still standing, the retry's 429 closes the gate again.

**Verdicts:**

- **`nextPollDelayMs` → REUSABLE CODE (adapted).** Pure Kotlin, no Android imports, Apache 2.0. Port into `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` (which today does 10 s poll with doubling backoff to 120 s max on failure) or into `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`backoffMs`). The portable improvements over Metro's current backoff: (a) split the retry start by failure kind — 1 s first retry for transient (connection/5xx) failures vs full-interval start for 429s; (b) the sticky `rateLimited` latch across a failure streak; (c) the `coerceAtMost(30)` shift bound. Keep the OBA KDoc's honesty about the 10 s/20 s probe being a single measurement — the 429 branch is tuned to Puget Sound's edge, not a universal constant. Retain Apache header + provenance note.
- **`RateLimitGate` → REUSABLE CODE (adapted, with a scope caveat).** Small, nearly pure logic (only dependency is a monotonic clock + a `RateLimitedException` type — Metro has `ProviderResult.RateLimited(retryAfter)` in `core/atlas-contracts/.../ProviderContracts.kt`). Port as a per-feed gate in `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` or beside `ConditionalFetch.kt`. Metro's case is *weaker* than OBA's: Metro polls one agency's feeds, not a shared multi-endpoint bucket, so the cross-caller drain argument is thinner — but the fail-fast-without-network property still prevents a 429 storm from the concurrent vehicles + trip-updates + alerts fetches in `IntelliTripViewModel.kt`. The 10 s `COOLDOWN` is a Puget Sound measurement; Metro Transit's actual refusal window is unmeasured — treat the constant as a starting value to validate, not a fact. Retain Apache header + provenance note.
- **Cold per-collector polling Flows → IDEAS-ONLY.** Metro's `PollingGtfsRealtimeClient` is already a single poller owned by the ViewModel loop; the cold-Flow shape is an alternative architecture, not a port. Note only as a design option if Metro ever splits per-screen pollers.
- **`OfferedSchedules` staggered backfill → IDEAS-ONLY (minor).** A per-key next-try map; relevant only if Metro adds staggered schedule/shape backfills (e.g. in `core/atlas-gtfs-static/.../StaticFeedRefresher.kt`). No code to port now.

### 1c. `ArrivalAdapters.asArrivalData` — VERIFIED (direct read)

**File:** `api/adapters/ArrivalAdapters.kt` (135 lines, fetched in full)

- `ArrivalDeparture.asArrivalData(directionId)` — line 30: adapts the wire DTO to the `ArrivalData` model, or drops an unrecoverable frequency row whose scheduled and predicted times were all replaced by the server's no-prediction sentinel.
- `hasCollapsedFrequencySentinel` — lines 46–60: for a frequency instance, the server's predicted-time setters also overwrite the corresponding scheduled times. When both timepoint predictions are absent, all four timestamps equal either the bare sentinel (`-1` / `0`) or its `slack * 1000 - 1` spelling. The positive spelling always ends in `999` (schedule slack is whole seconds). Rule: frequency row present, all four timestamps equal, and the candidate is `<= 0` or (predates the frequency service window AND ends in `999` ms). Deliberately no upper bound — visits at downstream stops can occur after the trip-origin frequency window ends.
- `predictedServerTimeOrNull(epochMs, scheduledDwellMs)` — lines 87–90: decodes a wire predicted time into "the instant" or `null` ("no prediction") so the domain model carries absence as nullable rather than an epoch a consumer could mistake for a real timestamp ("parse, don't validate"). Two spellings of absence, both the same server sentinel (`TimepointPredictionRecord` defaults both predicted fields to `-1`):
  - `-1` / `0` verbatim — a closed/suppressed stop keeps `predicted: true` and sends these (stop `1_82673`, #1687).
  - `-1` plus the stop's slack time — a positive number that sailed past the non-positive check. The server does `if (departureTime <= 0) departureTime = arrivalTime + slack * 1000`, then copies it onto the arrival too, so both fields come across as exactly `slack * 1000 - 1`. Live example: a 1 Line platform with a 30 s scheduled dwell sent `29999` for both, which as an epoch rendered as an ETA of **-496,029 hours** (#2144; filed upstream as onebusaway-application-modules#474).
  - `scheduledDwellMs` (this stop time's own scheduled dwell = the server's slack) makes the second case decodable *exactly*: reconstruct the artifact the server would have produced and compare for equality. It cannot collide with a real prediction (a dwell is ~1e4 ms; a genuine predicted instant is ~1.8e12). A stop with no scheduled dwell reduces to the first case (`0 - 1 == -1`), which is why the bug hid so long.
- `DtoArrivalData` — lines 91–135: thin delegation of every field; `hasPlottableVehicle` (lines 131–135) is true only when `tripStatus.activeTripId == tripId` **and** a location exists (`lastKnownLocation != null || position != null`) — if the block's vehicle is still upstream on an earlier trip, its `activeTripId` differs and no marker is drawn for this trip (#1992). Confirms pass 1's reading of the flag's semantics from the model side.

**Verdict — sentinel handling (`hasCollapsedFrequencySentinel`, `predictedServerTimeOrNull`) → NOT APPLICABLE to Metro's protobuf path / IDEAS-ONLY (test only).** Both are fixes for **OBA REST server** artifacts: the server's sentinel arithmetic and its predicted-setter overwriting scheduled times. Metro decodes GTFS-RT protobuf directly (`GtfsRealtimeMapper` in `PollingGtfsRealtimeClient.kt`); GTFS-RT has no `-1` sentinel convention and no server rewriting scheduled times. Do NOT port. The portable takeaway is a *test*: Metro's mapper tests should assert that a `StopTimeUpdate` with an absent/zero prediction never renders as an epoch-near-1970 ETA — the same class of bug, different wire. If Metro ever ingests OBA REST, revisit. Metro file: `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (mapper tests only).
**Verdict — `DtoArrivalData` thin-delegation shape → IDEAS-ONLY.** Metro's mapper already does wire→domain in one step; the delegation pattern is a style choice, not a port. The `hasPlottableVehicle` refinement (active-trip-id match + location presence) is already recorded in pass 1 §1 as a 1-field addition to `Departure` in `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`.

### 1d. Wide-alert dialog internals — VERIFIED (direct read)

**Files:** `ui/home/widealert/WideAlertDialog.kt` (68 lines), `ui/home/widealert/WideAlertViewModel.kt` (68 lines), `ui/home/widealert/WideAlertsRepository.kt` (52 lines), `database/widealerts/AlertsRepository.kt` (24 lines), `widealerts/GtfsAlertCallBack.kt` (6 lines — the whole file is a `fun interface`).

- `WideAlert` — `WideAlertsRepository.kt` line 25: `data class WideAlert(val title: String, val message: String, val url: String?)`. Just three fields.
- `WideAlertDialog(alert, onDismiss)` — `WideAlertDialog.kt` lines 36–67: a **non-dismissible** warning dialog (old `GtfsAlertsHelper.showWideAlertDialog`): `dismissOnBackPress = false`, `dismissOnClickOutside = false`, empty `onDismissRequest`; warning icon; title + scrollable message; "More info" opens `alert.url` in a browser (shown only when a URL is present) and dismisses; "Dismiss" just clears it. Back/scrim do nothing, mirroring legacy `setCancelable(false)`.
- `WideAlertViewModel` — lines 36–68: a self-contained feature module streaming the current region's wide alerts. Keyed on the whole `Region.sidecarTarget` (host + embedded id, #2165), not the id alone — a deep-link-added region can share an id with a directory region on a different host; keying on id alone would make that switch look like no change. `flatMapLatest` cancels the prior region's stream on region change (replacing the old `alertsJob`). `dismiss()` clears the current alert until the next emit.
- `WideAlertsRepository.wideAlerts(regionId): Flow<WideAlert>` — lines 28–52: a `callbackFlow` bridging the callback-based `GtfsAlerts` fetcher, which spawns its own thread and invokes the callback at most once — possibly never, when there are no alerts — "so a Flow is the correct shape: it simply emits zero or more alerts."
- `AlertsRepository` (wide alerts, `database/widealerts/`) — lines 20–23: reads/writes the region wide-alert "already shown" markers. `isAlertExists(alertId)` — has this alert already been recorded (shown); `insertAlert(alert)` — records an alert as shown so it isn't surfaced again. Synchronous DAO calls, reached from the fetcher's background thread via a Hilt entry point.
- `GtfsAlertCallBack` — the entire file is `fun interface GtfsAlertCallBack { fun onAlert(title: String, message: String, url: String) }`.

**Verdict — wide-alert pattern → IDEAS-ONLY.** Metro has no region-wide alert concept (single agency; its `ServiceAlert` is already feed-scoped) and no sidecar. What transfers, if Metro ever adds an agency-wide banner (e.g. a Metro Transit system-wide disruption): (a) the non-dismissible dialog shape for genuinely region-wide alerts vs the dismissible per-stop dialog (§1e below); (b) "already shown" markers keyed by alert id so a republished alert isn't re-surfaced; (c) the `Flow` that emits zero-or-more (possibly never) rather than a one-shot nullable. Metro files it would touch (future only): `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (state) + a new banner/dialog in `app/src/main/java/com/intellitrip/ui/` — no file exists for it today, which is itself gap #9.

### 1e. `ServiceAlertsDialog` internals — VERIFIED (direct read)

**File:** `ui/home/arrivals/ServiceAlertsDialog.kt` (108 lines, fetched in full)

- `ServiceAlertsDialog(content, onShowAlert, onHideAlert, onShowHiddenAlerts, onHideAllAlerts, onDismiss)` — lines 46–108: centered modal, `usePlatformDefaultWidth = false`, 90% width, max height 560 dp, 16 dp rounded corners, `surfaceContainerHigh`, 8 dp elevation, test tag `focus_alert_panel`.
- Header row: title ("Service alerts") + **"Hide alerts" TextButton** + close icon. The KDoc comment (lines ~82–86) is a deliberate placement decision: "Hide alerts" lives here rather than on a stop-level menu (where the retired standalone screen kept it, #1898) — "it is an action on the alerts this dialog is showing, so it appears exactly where there are alerts to hide." Tapping it calls `onHideAllAlerts()` then dismisses.
- Body delegates to `ServiceAlertsContent(alerts, hiddenAlertCount, onShowAlert, onHideAlert, onShowHiddenAlerts, …)` with a vertical scroll — the dialog is a thin shell; the list, per-alert hide buttons, and "show hidden (N)" affordance live in the shared content composable. Content comes from the last-good response (`content.alerts`), never a fresh fetch (per pass 1 §3).
- Contrast with the wide-alert dialog (§1d): this one is freely dismissible (back/scrim/close all work); only region-wide alerts get the non-dismissible treatment.

**Verdict — dialog shell + placement rule → IDEAS-ONLY.** The dialog is Compose/Material3-coupled; nothing to port verbatim. The transferable design rules for Metro's (currently nonexistent) alert UI: (a) hide-all belongs on the alerts surface itself, not a stop menu; (b) dialog content from last-good data, never a fresh fetch; (c) per-stop alerts dismissible, region-wide alerts non-dismissible. Metro files: new alert UI in `app/src/main/java/com/intellitrip/ui/` (no file exists today) fed by `IntelliTripViewModel.kt` state; hide state per pass-1 §3c in `SavedPlacesStore.kt` shape.

### 1f. `SearchCenter` — VERIFIED (direct read)

**File:** `location/SearchCenter.kt` (46 lines, fetched in full)

- `SearchCenter(locationRepository, regionRepository)` — lines 30–46: resolves the location to center a "near me" search on: the device's last known location, falling back to the current region's center, else null. `current()` — line 37: `lastKnownLocation() ?: regionCenter()`; `regionCenter()` — line 40: the current region's `span()` center as a `Location`.
- `DEFAULT_SEARCH_RADIUS_METERS = 40000` — line 44: radius for the wide fallback search around the region center.
- Injectable (unscoped); replaces the static `LocationUtils.getSearchCenter`.

**Verdict — `SearchCenter` fallback chain → IDEAS-ONLY.** Three lines of logic; the *rule* (last-known location → region/feed center → null; a wide 40 km fallback radius around the center) is the portable part. Metro has no stop search at all (gap #10) and no region concept; when search lands, the fallback chain maps to: device location → current viewport/focus center → null, with the lookup against the on-device static index (`core/atlas-gtfs-static/.../StopTimeIndex.kt` or `InMemoryStaticTransitProvider.kt`). Metro files: new search UI + `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (or a new search module); `LocationProvider.kt` in `core/atlas-contracts/` already exists as the location seam.

### 1g. `RegionCache` / `RegionMapper` — VERIFIED (direct read)

**Files:** `region/RegionCache.kt` (130 lines), `region/RegionMapper.kt` (127 lines), both fetched in full.

- `RegionCache` — Room-backed region cache; every read/write awaits the one-time importer via `ImportGate` first, so a cached region survives the migration. Maps between Room rows and domain `Region` through the pure `RegionMapper`.
- `loadRegions(forceReload)` — lines 77–114: the source-fallback chain — prefer the cache (unless forced), then the server, then — if forced — the cache again, then the bundled resource. A server/resource result is persisted. Null only when every source failed. Two details worth carrying:
  - **Custom regions survive every path:** cache paths get them for free (they're rows like any other); server/bundled paths union them back in (`results + customRegions()`) — "without that, a forced reload would drop the rider's own region out of the picker list" (#2027).
  - **An empty bundled result is a total failure, not a wipe:** returns null "so callers surface 'couldn't load regions'" instead of falling through to `save([])`, which would wipe the cache.
- `save(regions)` — lines ~58–63: replaces the whole cache with the *usable* subset only (`isRegionUsable` filter), mapped through `RegionMapper.toEntities`.
- `saveCustom(request)` — lines 116–124: re-adding a server already present updates that region in place — matched on the exact `Region.obaBaseUrl`, so it keeps its id and stays the same entity to anything holding a reference (the persisted region-id preference, most of all). Otherwise it gets a fresh id from `nextCustomRegionId` (negative ids, can't collide with directory ids). The sidecar's own id rides along separately as `Region.sidecarRegionId` (#2165) and never becomes the row's key. Deliberately does NOT go through `save` (whose usable-filter and whole-cache replace are the directory refresh's business).
- `deleteCustom(region)` — lines 125–129: removes a custom region; a directory region is never deleted here — the refresh owns those rows.
- `RegionMapper` — lines 32–127: pure mapping between cache rows (`RegionWithChildren`) and domain `Region`, kept free of Room/Android types so it is JVM-unit-testable. Nullable integer flags read as false when absent, matching legacy `Cursor.getInt` (NULL → 0) semantics. `toRegion` builds the domain object (a cached region is always `active`); `toEntities` is the exact inverse projection.

**Verdicts:**

- **`RegionMapper` pure-mapping discipline → REUSABLE CODE (adapted, future use).** The mapper itself is Room-row-coupled (its input/output types are OBA's `RegionRecord`/`RegionWithChildren`), so it cannot be ported as-is — but the *shape* (a pure, platform-free, exactly-invertible mapper object between cache rows and a domain type, JVM-unit-testable, with explicit NULL→false flag semantics) is directly reusable when Metro builds its feed-directory cache. This strengthens pass 1's §5a verdict: `shouldForceReload`/`resolveRegionStatus` remain the only verbatim-portable pieces; `RegionMapper` adds a reusable *pattern* (not code) for the cache layer. Metro files (future only): new feed-directory module beside `core/atlas-scope/`, anchored on `FeedId`.
- **`RegionCache.loadRegions` fallback chain → IDEAS-ONLY.** The rules transfer, the Room code doesn't: (a) cache → server → cache-again-if-forced → bundled fallback, null only on total failure; (b) user-added entries unioned back in on every non-cache path; (c) never persist an empty result over a good cache. If Metro ever ships a bundled feed directory, these three rules are the spec. Same future Metro files as above, plus `core/atlas-gtfs-static/.../StaticFeedRefresher.kt` as the refresh analogue.

### 1h. `RouteFavoritesRepository` internals — VERIFIED (direct read)

**File:** `database/oba/RouteFavoritesRepository.kt` (136 lines, fetched in full)

- `RouteFavorites` interface — lines 40–58: the narrow route-starring surface (live starred-id set + wholesale star/unstar write), segregated from the repository's full dependency set so a consumer that only stars routes is JVM-unit-testable with a fake (#1909).
- `favoriteRouteIds(): Flow<Set<String>>` — lines 83–86: import-gated, deduped via `distinctUntilChanged` so an unrelated `routes` write (a route recorded on an arrivals load) doesn't re-emit an identical set.
- `setFavorite(routeId, shortName, longName, url, favorite)` — lines 96–120: wholesale star/unstar (#1751). Serialized per route id by `writeGuard: KeyedMutex<String>` (line 79) so two rapid taps can't land out of order (#2001). Ensures the `routes` row exists (so the Starred Routes folder can JOIN it for its display name/URL) before flipping the flag — **without counting a "use"**: "a favorite toggle must not bump the recents / frequency ordering" (#1727 review). Reports the bookmark analytics event. On a star, backfills full route details from the network on the app scope so it completes even if the user navigates away; only on a star (an unstar drops the row from the folder anyway). A failed backfill is a no-op — the row keeps whatever it had.
- `backfillRouteDetails(routeId, regionId)` — lines 122–134: fetches the route's full details, resolves display names with shared fallbacks (short→long; long→description) so the folder shows a real name even when the agency ships an empty `long_name`.

**Verdict — route-favorites rules → IDEAS-ONLY.** Room/DAO/Hilt-coupled; nothing portable verbatim. The transferable rules (beyond pass 1 §4, which already covered the headline): (a) segregate a narrow, fake-able interface so starring is unit-testable without the store; (b) `distinctUntilChanged` on the starred-id Flow so unrelated writes don't re-emit; (c) a favorite toggle must not count as a "use" for recents ordering — this is a *new* rule pass 1 did not record, and it directly constrains gap #10's recents design (if `SavedPlacesStore.kt` gains `useCount`, starring must not bump it); (d) backfill display names off the starring action's scope so it survives navigation, and treat backfill failure as a no-op. Metro files: `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` (store shape) + `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (reactive overlay).

### 1i. Resolution summary — pass-1 §9, all items closed

| Pass-1 unread item | Status now | Evidence |
|---|---|---|
| 60 s arrivals poll loop body | **VERIFIED** | `ArrivalsContent.kt:89,97,110–120` |
| `TripObservationRepository.nextPollDelayMs` | **VERIFIED** | `TripObservationRepository.kt:33–35,53–61,164–180` |
| `RateLimitGate` | **VERIFIED** | `RateLimitGate.kt:54–68,79` |
| `ArrivalAdapters.asArrivalData` | **VERIFIED** | `ArrivalAdapters.kt:30,46–60,87–90,91–135` |
| Wide-alert dialog internals | **VERIFIED** | `WideAlertDialog.kt:36–67`, `WideAlertViewModel.kt:36–68`, `WideAlertsRepository.kt:25,28–52`, `AlertsRepository.kt:20–23`, `GtfsAlertCallBack.kt` (whole file) |
| `ServiceAlertsDialog` internals | **VERIFIED** | `ServiceAlertsDialog.kt:46–108` |
| `SearchCenter` | **VERIFIED** | `SearchCenter.kt:30–46` |
| `RegionCache` / `RegionMapper` | **VERIFIED** | `RegionCache.kt:44–129`, `RegionMapper.kt:32–127` |
| `RouteFavoritesRepository` internals | **VERIFIED** | `RouteFavoritesRepository.kt:40–58,79–134` |

Nothing from pass 1 §9 remains unread. No HTTP 429 was hit at any point in this pass; no verdict below is conditional on rate limiting. All findings are direct reads (file fetched via `gh api` contents and read in full), except the Metro `serviceAlerts` check in §3, which combines a code-search result with direct reads of the three files the search returned.

## 2. Gap list re-verification (pass-1 §8, all 12, against live Metro master 9685075)

Upstream is unchanged since pass 1 (§0), so no gap was closed by an upstream change. Metro-side re-checks were done live for the gaps with the highest stakes; the rest stand on pass 1's verified reads of the same master SHA (no Metro commits between pass 1 and this pass — master is still `9685075`, HEAD date 2026-12-07T13:41:20Z).

1. **No duplicate-trip-instance dedup — STILL OPEN.** No new evidence; pass 1's read of `DepartureBoard.build` / `GtfsRealtimeMapper` stands.
2. **No occupancy on `Vehicle`/`Departure` — STILL OPEN.** Pass 1's read stands.
3. **No per-departure alert linkage; `ServiceAlert` has no description/URL/active-period — STILL OPEN, re-verified live.** `core/atlas-domain/.../RealtimeEntities.kt:44–53`: `ServiceAlert(id, headline, severity, affectedRoutes, affectedStops, affectsAgency, effect = UNKNOWN_EFFECT)` — no `description`, no `url`, no active-period field. `PollingGtfsRealtimeClient.kt:166` `alerts(feed)` exists; a grep of the file for `activePeriod`/`active_period` returns nothing — the mapper still drops `active_period`.
4. **No `isStale` surfacing on the departure board — STILL OPEN.** Pass 1's read stands.
5. **No window widening; fixed 2 h horizon — STILL OPEN.** Pass 1's read stands.
6. **ETA math anchored on device clock, not feed header time — STILL OPEN.** Pass 1's read stands.
7. **No 429 early-retry despite `RateLimited.retryAfter` existing — STILL OPEN.** Pass 1's read stands; this pass adds the OBA-side detail that makes the fix concrete (§1a–1b: one early retry per streak + a per-deployment fail-fast gate).
8. **No ticking countdown — `minutesUntil` frozen at build — STILL OPEN.** Pass 1's read stands.
9. **No service-alert banner/dialog/badge/per-row indicator in rider UI — STILL OPEN, re-verified live (see §3).**
10. **No stop search, no recents, no custom stop names, no route favorites, no per-stop hidden routes — STILL OPEN.** Pass 1's read stands; this pass adds one new constraint from `RouteFavoritesRepository` (§1h rule c): starring must not bump recents/use-count.
11. **No multi-feed/region configuration — STILL OPEN (future-facing only).** Pass 1's read stands; this pass adds the `RegionCache` fallback-chain rules and the `RegionMapper` pure-mapping pattern to the future spec (§1g).
12. **Silent board truncation with no `limitExceeded` signal — STILL OPEN.** Pass 1's read stands.

## 3. `serviceAlerts` surfacing on live Metro master — CONFIRMED (direct reads + code search)

- `gh api` code search `repo:GhostMan612/Metro-IntelliTrip serviceAlerts` returns **2 files** (search-index result, not a direct read — but both files were then fetched and read directly):
  - `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` — state field `serviceAlerts: List<ServiceAlert> = emptyList()` (line 64) + `serviceAlertsFetchedAt: Instant?` (line 65); `onServiceAlerts` stores them (lines 1357–1358); **the only consumer is line 1181: `accessibilityAlerts = current.serviceAlerts`**.
  - `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` — the producer side (`alerts()` flow, line 333; mapper `alerts(feed)`, line 166).
- Direct reads of the three UI files pass 1 named: `DepartureBoard.kt` mentions `ServiceAlert` only twice — the import (line 9) and the `accessibilityAlerts` parameter (lines 172, 193), used solely at lines 240–246 to veto the step-free badge when an `ACCESSIBILITY_ISSUE`-effect alert names the stop or route (and only when the departure would otherwise have been badged; the headline rides on the departure so the row can say *why* the badge is missing). `ExploreScreen.kt` and `MapFeatureSheet.kt`: **0 matches** for `serviceAlerts`/`ServiceAlert`.
- **Conclusion: pass 1's claim stands exactly.** On live master `9685075`, service alerts surface nowhere in the rider UI besides the accessibility-badge veto in `DepartureBoard.kt`. No banner, dialog, badge, or per-departure indicator exists. This is gap #9, still open. (Caveat: the code-search index could in principle miss a file, but the three UI files most likely to consume alerts were read directly and contain no other consumer; the ViewModel itself has exactly one consumer line.)

## 4. Consolidated verdict table — deep-pass additions and corrections to pass 1

| # | Pattern (OBA source) | Verdict | Metro file it would touch |
|---|---|---|---|
| 2e | Arrivals poll loop: interval measured from last response + early-retry clamp — `ArrivalsContent.kt:89,97,110–120` | **REUSABLE CODE** (adapted; timing rule only, not the 60 s literal) | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`startRefreshJob`), `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 2f | `nextPollDelayMs`: split retry start by failure kind (1 s transient / full-interval 429), sticky `rateLimited` latch, shift bound — `TripObservationRepository.kt:53–61,164–180` | **REUSABLE CODE** (adapted) | `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt`, `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`backoffMs`) |
| 2g | `RateLimitGate`: per-deployment fail-fast 429 gate, cooldown from send time — `RateLimitGate.kt:54–68,79` | **REUSABLE CODE** (adapted; 10 s cooldown is a Puget Sound measurement — validate for Metro Transit) | `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (or beside `ConditionalFetch.kt`) |
| 1e | Sentinel handling: collapsed-frequency-sentinel drop + `predictedServerTimeOrNull` — `ArrivalAdapters.kt:30,46–60,87–90` | NOT APPLICABLE (OBA REST artifacts; Metro is protobuf) — take only the *test* (no epoch-near-1970 ETA) | `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (mapper tests only) |
| 3e | Wide-alert dialog: non-dismissible region-wide dialog + already-shown markers — `WideAlertDialog.kt:36–67`, `AlertsRepository.kt:20–23` | IDEAS-ONLY (future agency-wide banner only) | New UI in `app/src/main/java/com/intellitrip/ui/` + `IntelliTripViewModel.kt` |
| 3f | Service-alerts dialog: hide-all lives on the alerts surface; content from last-good data — `ServiceAlertsDialog.kt:46–108` | IDEAS-ONLY | New alert UI in `app/src/main/java/com/intellitrip/ui/` + `SavedPlacesStore.kt` (hide state) |
| 4b | `SearchCenter`: last-known → region center → null; 40 km wide fallback — `SearchCenter.kt:37–44` | IDEAS-ONLY | New search UI + `core/atlas-contracts/.../LocationProvider.kt` seam; lookup in `core/atlas-gtfs-static/.../StopTimeIndex.kt` |
| 5c | `RegionCache.loadRegions`: cache → server → cache → bundled; custom entries unioned back; never persist empty over good cache — `RegionCache.kt:77–114` | IDEAS-ONLY (future feed-directory spec) | New feed-directory module beside `core/atlas-scope/`; `core/atlas-gtfs-static/.../StaticFeedRefresher.kt` |
| 5d | `RegionMapper`: pure, invertible, platform-free cache↔domain mapping — `RegionMapper.kt:32–127` | REUSABLE CODE *pattern* (not verbatim — types are OBA Room rows); strengthens pass-1 §5a | Same future module as 5c |
| 4c | Route favorites: narrow fake-able interface; `distinctUntilChanged` starred set; **star must not bump recents**; backfill off starring scope, failure = no-op — `RouteFavoritesRepository.kt:40–58,83–86,96–134` | IDEAS-ONLY (+ one new constraint on gap #10's recents design) | `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`, `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` |
| 2h | `refreshGeneration` out-of-order guard — `ArrivalsViewModel.kt:124–131,142–167` | NOT APPLICABLE today (no concurrent refresh path in Metro); record as constraint | — (only if a manual-refresh path is added) |
| 2i | Cold per-collector polling Flows; `OfferedSchedules` staggered backfill — `TripObservationRepository.kt:64–75,262–282` | IDEAS-ONLY (design options, no port now) | — / `core/atlas-gtfs-static/.../StaticFeedRefresher.kt` (future) |

**New top findings from this pass, in value order (extending pass 1's top 5):**

1. **`RateLimitGate` + `nextPollDelayMs` (REUSABLE CODE).** The most directly portable new material: Metro's `ProviderResult.RateLimited` already exists but has no gate and no failure-kind-split backoff. The gate is the missing piece that keeps three concurrent fetchers (vehicles + trip updates + alerts) from re-tripping a limit together.
2. **Poll-loop timing rule (REUSABLE CODE).** Measure the interval from the last completed response; clamp the early-retry delay into the same bound. Small, exact, and Metro's current `delay(backoffMs(failures))` loop does neither.
3. **Sentinel handling is NOT portable (correction of scope, not of pass 1).** Pass 1 never claimed it was; this pass confirms the negative with the source in hand — do not let a future port attempt lift `predictedServerTimeOrNull` into the protobuf mapper. Only the regression test transfers.
4. **Wide-alert vs per-stop alert dialog asymmetry (IDEAS-ONLY).** Non-dismissible for region-wide, freely dismissible for per-stop, hide-all on the alerts surface itself. These are the UI rules for gap #9's eventual fix.
5. **"Star must not bump recents" (IDEAS-ONLY, new constraint).** Affects gap #10's recents design before it is built: `SavedPlacesStore.kt` must record starring and use-count on separate paths.

## 5. What stayed unverified

- **Nothing from pass 1 §9 remains unread.** All nine items were resolved by direct reads in §1.
- **Metro-side re-verification was selective, not exhaustive:** gaps #1, #2, #4–#8, #10, #12 were not re-read in this pass; they stand on pass 1's verified reads of the identical master SHA (`9685075`, unchanged since pass 1). Gaps #3 and #9 were re-verified live in this pass (§2, §3).
- **The `serviceAlerts` code-search result is search-index evidence** (2 files), corroborated by direct reads of the ViewModel and all three UI files pass 1 named. A search-index miss is theoretically possible but no other consumer is plausible given the direct reads.
- **OBA constants are deployment-tuned, not universal:** `COOLDOWN = 10 s`, the 10 s/20 s refusal probe, `REFRESH_PERIOD = 60 s`, `DEFAULT_SEARCH_RADIUS_METERS = 40000`, and the 1 s transient-retry start are all tuned to Puget Sound / OBA REST behavior. Every verdict that carries one of these flags it as a value to validate for Metro Transit, not a fact to copy.
- **No HTTP 429 was encountered** in this pass; no verdict is conditional on rate limiting.
