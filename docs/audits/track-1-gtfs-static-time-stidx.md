> Provenance: audit written 5 Dec 2026 against master 55eb754; verdict NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR. Placed in-repo 7 Dec 2026 (closeout, PR TBD); content below this line unchanged.

# Track 1 — GTFS Static / Time Math / STIDX — Adversarial Audit

- **Repo:** GhostMan612/Metro-IntelliTrip, local clone `~/workspace/repos/Metro-IntelliTrip`
- **Head audited:** `master 55eb754` (merge of PR #23, STIDX v3→v4 transcode), clean tree, verified by `git log`/`git status` at audit time.
- **Lens:** Transit GTFS / Multimodal Routing 10-Pack, Packs 1–2 (notes: `~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md`, read in full first).
- **Date:** 2026-12-05. **Auditor role:** read-only. No commits, pushes, merges, PRs, code changes, or builds. No Gradle run was attempted or claimed: no Android SDK/JDK on this VM, so **no test was executed here**; every test cited below is a test *read in source*, not a test *run*. Anything labelled "verified" means verified by reading code, not by execution.
- **Scope note:** the service-day→epoch conversion lives in the app shell and the routing module, not in `atlas-domain`/`atlas-gtfs-static` — the audit followed it there. Findings are numbered `T1-Mn` (MAJOR) / `T1-mn` (MINOR).

## Verdicts

| Claim | Verdict | One line |
|---|---|---|
| **C4** — no SQLite timetable; custom binary STIDX004; zero sqlite/Room hits in `.kt`/`.kts`; versions 002/003/004; PR #23 lossless v3→v4 transcode; atomic swap built | **HELD, with two corrections** | No SQLite timetable is correct, but STIDX004's reverse index has **no time dimension at all** (stop→trips only, no `(stop_idx, dep_sec)` equivalent), and the nearby-stops path is a **linear scan + Haversine, no bounding-box prefilter**. |
| **C10** — Pack 1 time math built/test-pinned; DST anchor + yesterday-query were open questions | **INCOMPLETE — not satisfied** | Parse/`>24h`/yesterday-query are real on the **board** side, but the anchor is **midnight + absolute Duration, not noon-minus-12h** (wrong by 1 h for post-jump trips on both DST transition days), and the **planner never queries yesterday's service day** (single `serviceDate`, silent empty results 00:00–04:00). |
| **C11** — missing stop times carried as nulls, not interpolated; BOM handling was an open question | **HELD in substance, with three corrections** | Nulls confirmed end-to-end and no interpolation exists anywhere — but `shape_dist_traveled` is parsed then **dropped by STIDX** (interpolation is impossible from stored data), the **BOM case is unhandled and worse than unhandled** (the CSV reader is byte-wise, so non-ASCII text is also corrupted), and null handling is **not uniformly graceful** (planner fabricates a zero-duration leg for null arrivals). |

**Counts: 5 MAJOR, 9 MINOR.** Sharpest finding: **T1-M1** — the midnight anchor makes every post-transition departure wrong by exactly 1 hour on both DST Sundays (8 Mar and 1 Nov 2026, America/Chicago), in both the board and the planner; it is a two-days-a-year, whole-day wrong-time bug, and there is no DST test anywhere in the repo.

---

## 1. C4 — STIDX vs Pack 2 SQLite (HELD, with corrections)

### 1.1 No SQLite timetable — VERIFIED

Grep over all `.kt`/`.kts` for `sqlite|RoomDatabase|WITHOUT ROWID|Room\(` returns exactly four hits, all MBTiles magic-byte sniffing, none a timetable:

- `app/src/main/java/com/intellitrip/BasemapImport.kt:101-102,145` — `SQLITE_MAGIC = "SQLite format 3\u0000"` header check on an imported basemap file.
- `core/atlas-offline/.../PmtilesFormat.kt:65,68-69` — same magic check distinguishing MBTiles from PMTiles.
- `core/atlas-offline/src/jvmTest/.../PmtilesFixture.kt:58` — test fixture magic bytes.

Zero `RoomDatabase`, zero `WITHOUT ROWID`, zero SQL of any kind against a timetable. The notes' C4 claim on this point is correct as written.

### 1.2 STIDX format, versions, transcode — VERIFIED

`core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StopTimeIndex.kt`:

- Magics at `:189-191`: `STIDX004` (current), `STIDX003`, `STIDX002`; `detectFormat` (`:452-460`) rejects anything else with `StopTimeIndexFormatException`.
- Format history in the class doc comment (`:14-31`): v2 dropped `pickup_type`/`drop_off_type`; v3 added restrictions + data-length check; v4 encodes the reverse index as 4-byte trip ordinals.
- Lossless v3→v4 transcode: `upgradeV3ToV4` (`:193-255`) rewrites only the reverse-index section, verbatim-copies the forward trip table (`:230-231`), returns `null` (fail-closed) on any malformed input, and requires zero trailing bytes (`:249`). Wired in via `StaticFeedSnapshotStore.reindexStopTimes` (`StaticFeedSnapshotStore.kt:232,282`) and called from `StaticFeedRefresher.kt:215` when no current index exists.
- Round-trip/format tests exist in source: `StopTimeIndexTest.kt` (`roundTripsStopTimesForATrip`, `legacyIndexStillReadsWithNullRestrictions`, `v3IndexStillReadsWithRestrictionsAndTriggersUpgrade`, `upgradeV3ToV4ProducesEquivalentIndex`, `corruptV4OrdinalIsRejected`, `dataLengthMismatchIsRejected`). Read, not run.

### 1.3 CORRECTION 1 — STIDX004 is NOT a `(stop_idx, dep_sec)` equivalent

The notes' C4 frames STIDX as the repo's answer to Pack 2's `(stop_idx, dep_sec)` index. It is not. What STIDX004 actually indexes:

- **Forward:** trip → segments `(start offset, row count)` into `stop-times.dat`; each row is `stopSequence, arrivalSec, departureSec, pickup, dropOff, stopId` (`StopTimeIndex.kt:64-90`, `FIXED_RECORD_BYTES = 16` plus variable stop-id bytes). Times are stored as integer seconds with `-1` = null (`:73-74`).
- **Reverse:** `stopId -> Set<TripKey>` only (`:122-141` writer, `:430-449` reader). In v4 the values are 4-byte ordinals into the forward trip table (`:189-191` doc comment, `~80% smaller index`); there is **no departure-time component, no ordering by time, and no time-range lookup**. A "next departures at stop S" query cannot be answered from the index: the caller must enumerate every trip serving S, read each trip's full row list, and sort in memory.
- There is no shape-skip cache and no shape index of any kind in STIDX. The only cache is a per-trip row cache: an insertion-ordered `LinkedHashMap<TripKey, List<StopTime>>` LRU capped at **2,048 entries** (`StopTimeIndex.kt:313-330`), with the comment that a 512-entry window thrashed on the real feed. That cap is the only documented query-time bound in the index, and it bounds *rows held*, not latency.
- No latency bound is documented or tested anywhere: `StopTimeIndexTest.kt` has no timing assertion, and Pack 2's "< 2 ms" claim has no counterpart test. The real-feed latency evidence lives only in a comment in the planner (`StaticNetworkPlanner.kt` doc on `maxStopsPerEnd`, quoting 2.2–9.2 s plan times at various caps) — i.e. plan latency is seconds, not milliseconds, and is bounded by candidate caps, not by the index.

This is recorded as **T1-m1** (MINOR — architecture/perf gap, not a correctness bug): the reverse index answers "which trips serve this stop", never "what departs next".

### 1.4 CORRECTION 2 — nearby stops: Haversine yes, bounding-box index no

Pack 2's "bounding-box index on (lat, lon) + Haversine sort" is half built:

- Haversine itself is real and shared: `GeoMath.distanceMeters` (`core/atlas-domain/.../GeoMath.kt:32-42`), used by the board (`IntelliTripViewModel.kt:904-911`), the planner (`StaticNetworkPlanner.kt:1142-1160 nearestStops`, `:952`, `:1125`), and the web spike (`WebProduction.kt:148-153`).
- But every nearby-stops path is a **full linear scan** over all stops with a Haversine per stop, then filter/sort: board scans `feed.stops` (`IntelliTripViewModel.kt:905-912`, radius **1,000 m**, scan cap 12 stops, `NEARBY_RADIUS_METERS = 1_000.0` at `:1169`, `NEARBY_STOP_SCAN_LIMIT = 12` at `:1178`); planner `nearestStops` scans `network.stops` (`:1142-1160`, default `maxWalkMeters = 2_000.0`, `Journey.kt:14`, cap 12 stops per end). No spatial index, no bounding-box prefilter on the stop scan itself.
- `GeoMath.METERS_PER_LATITUDE_DEGREE` (`GeoMath.kt:22-23`) exists and *is* used for a bounding box — but only in the scope resolver (`DefaultScopeResolver.kt:221-222`), not in any nearby-stops query. Pack 2's "500 m in < 1 ms" has no counterpart: actual radii are 1,000 m (board) / 2,000 m (planner default), with no timing test.

Folded into **T1-m1**. The linear scan is O(stops) per board build / plan; on the ~850k-stop-time Twin Cities feed the stop count is the smaller factor, which is presumably why it survives — but it is not the book's indexed shape, and the ViewModel comment (`:904`) admits the Haversine is "trig-heavy" enough to have needed a dedup fix.

### 1.5 Atomic swap — VERIFIED (both halves)

- Static snapshots: `StaticFeedSnapshotStore.kt:36-46` doc comment ("each validated payload is written to its own immutable snapshot directory, then a small pointer file is moved into place atomically"), `activateStaged` (`:124+`, serialized commit under a lock), `abortRefresh` deleting the stage on validation failure; refresher flow `StaticFeedRefresher.kt:124-166` (stage → parse → `activateStaged`, abort on any exception).
- Basemaps: `OfflineBasemapStore.kt:99+` (generation-based install, `.tmp-$token` staging at `:166-167`, manifest atomically replaced, `:377-380` generation token/hash naming). Verified by reading; the notes' line numbers match the code.

### 1.6 feed_info.txt / expiry warning / .db.gz shipping — ABSENT (verified)

- Zero `feed_info` / `feed_end_date` hits in any main-source `.kt` file. The only hits are test fixtures (`GtfsFixtures.kt:139-140`, `GtfsStaticParserTest.kt:86`, `JvmOfflineLoadFeedTest.kt:57`) — the parser never reads the file. `GtfsStaticParser.parseFromZip` (`GtfsStaticParser.kt:143-166`) reads agency/routes/stops/trips/calendar/calendar_dates/shapes/frequencies/transfers/stop_times and nothing else.
- Expiry is approximated, not read from the feed: `StaticFeedRefresher.deriveMetadata` (`StaticFeedRefresher.kt:174-182`) sets `validFrom`/`validTo` to the min/max of calendar + calendar_dates dates — **not** `feed_info.txt`'s `feed_start_date`/`feed_end_date`. And `StalenessModel.classify(entry)` (`StalenessModel.kt:50-52`) ignores the `validityEnd` it carries (`CacheEntry.validityStart/validityEnd`, `:26-27`, wired from metadata in `JvmOffline.kt:26-27`) and classifies purely on `fetchedAt` age (fresh ≤ 12 h, stale ≤ 7 d, expired after). A feed whose validity window has ended but was fetched recently still classifies FRESH. Recorded as **T1-m2** (MINOR — no expiry warning; mitigated in practice because an ended calendar yields empty boards rather than wrong times, but the rider gets silence, not an explanation).
- No `.db.gz` shipping, no off-device build: the refresh path downloads the GTFS ZIP and parses it **on the device** (`StaticFeedRefresher.activate`, `:124-166`: `parseFromZip` on the payload, STIDX built on-device via the stop-time sink). Pack 2's "build off-device, ship a compressed bundle" is unadopted by design. Recorded as **T1-m8** (MINOR, architecture divergence; the on-device parse cost is the thing Pack 2 was trying to avoid, and the ~850k-row streaming parser + sink exists precisely because of it).

---

## 2. C10 — Pack 1 time math (INCOMPLETE — not satisfied)

### 2.1 What is verified (board side + parse side)

- `GtfsServiceTime` (`core/atlas-domain/.../GtfsServiceTime.kt`): integer seconds, `MAX_SECONDS = 99*3600+59*60+59` (`:37`), `parse` splits `H:MM:SS` with no hour cap (`:47-66`), never touches `LocalTime`. `GtfsServiceTimeTest` pins `25:30:00 → 91800`, `24:15:00 → 87300`, `26:05:00 → 93900`, no-wrap, and malformed rejection (`GtfsServiceTimeTest.kt:11-56`). Read, not run.
- **The yesterday-service-day query DOES exist — on the board.** The notes' "not found" is corrected: `DepartureBoard.resolveServiceTime` (`app/.../ui/DepartureBoard.kt:334-355`) tries offsets `-1..1` days and takes the earliest future candidate, with a comment explaining why "closest" was the wrong tiebreak (25:30 at 07:00 resolving to 01:30 past). `IntelliTripViewModel.nearbyDepartures` mirrors it (`IntelliTripViewModel.kt:898-901`): `candidateDates = (-1..1).map { todayAgency.plus(...) }`, filtered per-trip through `isServiceActive` (`:934-940`), then `DepartureBoard.occurrences` (`:243-296`) binds each occurrence to its service date. Tests read in `DepartureBoardTest.kt:295-333`: `serviceDayPastMidnightIsNotWrappedIntoTheSameEvening` (25:30 at 07:00 → next-day 01:30), `serviceDayStartingOnThePreviousDateResolvesForward` (03:00 at 02:00 resolves forward), `occurrencesKeepTheServiceDateForAfterMidnightTrips` (25:30 on 5 Oct service date → 01:00 6 Oct, serviceDate preserved). So the book's headline example — a 1:15 AM Saturday bus belonging to Friday's 25:15 service day — **is** returned by the board, provided Friday's service is active for the Friday date.
- `ServiceCalendar` (`ServiceCalendar.kt:20-44`): weekday bitmask within `[startDate, endDate]`; `calendar_dates.txt` ADDED wins over absence, REMOVED wins over presence; no calendar data at all → assume active (documented fixture choice). Tests read in `ServiceCalendarTest.kt` cover weekday on/off, REMOVED deactivates, ADDED activates Saturday, date-range respected, no-data-assumes-active, legacy allow-list.

### 2.2 T1-M1 (MAJOR) — the anchor is midnight + absolute Duration, not noon-minus-12h

Zero "noon" hits in any `.kt` file — confirmed. The service-day→epoch conversion was found, and it is the same midnight-anchored pattern at **all three** conversion sites:

1. `DepartureBoard.onServiceDate` (`DepartureBoard.kt:306-307`):
   `serviceDate.atStartOfDayIn(zone) + serviceTime.secondsSinceServiceDayStart.toLong().seconds`
2. `DepartureBoard.occurrences` frequency path (`DepartureBoard.kt:283`): same expression.
3. `DepartureBoard.resolveServiceTime` (`DepartureBoard.kt:351`): same expression for each candidate date.
4. `GtfsServiceTime.instantOn` (`StaticNetworkPlanner.kt:1178-1182`): `date.atStartOfDayIn(zone)` + `seconds.seconds`, with the doc comment "Times past 24:00:00 correctly land on the following day" — true for the date arithmetic, false for the wall-clock on DST days.

Why this is wrong: `atStartOfDayIn` returns the instant of local midnight; adding a `kotlin.time.Duration` to an `Instant` is absolute-time addition, not wall-clock addition. On a DST transition day the service day is 23 h (spring) or 25 h (fall), so every service time after the 02:00 jump lands 1 hour off the wall clock the agency published:

- **Spring forward, Sun 8 Mar 2026** (verified: `America/Chicago` 10:00 that day is CDT −0500; 01:30 is CST −0600). Service day Sun 8 Mar, midnight CST = 06:00 UTC. A 10:00 departure should be 15:00 UTC; midnight + 10 h = 16:00 UTC = **11:00 CDT** — 1 h late. A 25:30 trip (01:30 Mon wall, 06:30 UTC) computes as 06:00 UTC + 25.5 h = 07:30 UTC = **02:30 CDT** — 1 h late.
- **Fall back, Sun 1 Nov 2026** (verified: 10:00 is CST −0600). Midnight CDT = 05:00 UTC. A 10:00 departure should be 16:00 UTC; midnight + 10 h = 15:00 UTC = **09:00 CST** — 1 h early. A 25:30 trip computes 06:30 UTC = **00:30 CST** instead of 01:30 — 1 h early.

Scope: not overnight-only — **every departure after the 02:00 transition on those two service days** (i.e. most of the day's service) is shifted by exactly one hour, in both the board and the planner, and in RT matching downstream of them (RT `resolve` compares against these instants). The book's noon-minus-12h anchor exists precisely because local noon is unambiguous on transition days; the repo implements the shape the book warns against. There is **no DST test anywhere**: grep for `DST|daylight|spring-forward|fall-back` across `app/src/test`, `core/*/src/commonTest`, `core/*/src/jvmTest` returns nothing; all post-midnight tests use October 2026 dates (`DepartureBoardTest.kt:295-333`, 5–6 Oct), safely away from any transition.

Severity MAJOR (wrong-time, silent, twice a year, whole-day). Fix shape is Pack 1 verbatim: anchor at local noon minus 12 h plus seconds, or equivalently construct a `LocalDateTime` wall-clock time and convert with the zone (`LocalDateTime(serviceDate + dayOffset, h, m, s).toInstant(zone)` with explicit gap/overlap handling) — see plan sketch P1.

### 2.3 T1-M2 (MAJOR) — the planner never queries yesterday's service day

The board does it; the planner does not. `StaticNetworkPlanner.planWithRealtime` (`StaticNetworkPlanner.kt:228-229`):

```kotlin
val earliest = request.departAt ?: Clock.System.now() + 60.seconds
val serviceDate = earliest.toLocalDateTime(effectiveZone).date
```

One date, derived from the wall-clock date of `departAt`. Every downstream check is against that single date: `SearchContext.isServiceActive` memoizes `serviceCalendar.isActive(serviceKey, serviceDate)` (`:496-499`); `buildOptions` filters `if (!context.isServiceActive(trip.serviceKey)) continue` (`:308`); all `instantOn` calls pass the same `serviceDate` (`:321, :338, :365, :403, :843, :857, :1076-1077`). No `-1` day pass exists anywhere in the planner (grep for `minus(1` / `previousDay` / `yesterday` in the routing module returns only test-fixture date arithmetic, unrelated).

Concrete failure: rider plans at **Sat 01:15** for a bus whose trip runs on Friday service at **25:15**. `serviceDate` = Saturday. Friday's `service_id` is not active Saturday (weekday calendar + no Saturday exception) → the trip is filtered at `:308` and never becomes a candidate. The same trip is also missed as a *continuation*: a Friday 23:30 departure arriving Saturday 00:45 cannot be boarded in a plan whose `departAt` is Saturday 00:50 either, even though the rider is standing at the stop while it is still running. Result is silent: no error, no "overnight service" note — the planner returns zero journeys (or only Saturday-service journeys), while the Explore board next to it correctly shows the 01:15 departure. Board/planner disagreement on the same feed at the same instant is exactly what `ServiceCalendar`'s doc comment (`ServiceCalendar.kt:8-11`) says the shared implementation exists to prevent — and the divergence is not in the calendar, it is in the *dates queried*.

Mitigation noted, not exonerating: the hybrid OTP fallback (`HybridRoutingProvider` — remote OTP answers what the static planner cannot) could in principle cover these journeys when online, but that is untested here and does not help offline, which is the planner's purpose. Severity MAJOR (silent wrong answer / missing journeys, nightly 00:00–04:00 window).

### 2.4 Agency timezone — VERIFIED (with one display caveat)

- Parser stores `agency_timezone` as a `TimeZone` (`GtfsStaticParser.kt:230-233`, `runCatching { TimeZone.of(it) }.getOrNull()` — an invalid zone silently becomes null, see T1-m7).
- Planner: `effectiveZone` = first agency declaring a zone, else `America/Chicago` default (`StaticNetworkPlanner.kt:152-153, 204`).
- Board: `IntelliTripViewModel.nearbyDepartures` uses the feed's first agency zone with the same default (`IntelliTripViewModel.kt:895-897`, comment "GTFS times are agency-local, not device-local"); `DepartureBoard.build` defaults to `America/Chicago` (`DepartureBoard.kt:146`) with the comment that callers with a feed should pass the agency zone explicitly.
- Caveat (MINOR, folded into T1-m6): display formatting uses the *device* zone — `Formatting.formatterTime` (`app/.../ui/Formatting.kt:9-10`) calls `toLocalDateTime(TimeZone.currentSystemDefault())`. For a rider whose phone is not in America/Chicago, instants are correct but rendered in device time; whether that is a bug or a feature depends on intent, and no comment states it. Not counted separately.

---

## 3. C11 — missing stop times as nulls; BOM (HELD, with corrections)

### 3.1 Nulls, not interpolation — VERIFIED

- Parser: `GtfsStaticParser.kt:408-409` — `arrivalTime = field(iArr)?.let { GtfsServiceTime.parse(it) }`, `departureTime = field(iDep)?.let { ... }` — nullable, no interpolation, no defaulting. `shape_dist_traveled` is also parsed (`:390` header index, `:413` `field(iDist)?.toDoubleOrNull()` into `StopTime.shapeDistTraveled`).
- Grep for `interpolat` across all `.kt` returns only map-vehicle interpolation (`TransitRenderPipeline.kt:110-138`, `MapCanvas.kt:162,192`) and MapLibre `Expression.interpolate` — **zero** stop-time interpolation anywhere. Pack 2's "linearly interpolate missing seconds by `shape_dist_traveled` once during the SQLite build" is unadopted in full.
- STIDX round-trips the nulls with a `-1` sentinel (`StopTimeIndex.kt:73-74` write, `:349-355` read: `takeIf { it >= 0 }?.let { GtfsServiceTime.ofSeconds(it) }`).

### 3.2 CORRECTION 1 — `shape_dist_traveled` is parsed, then thrown away

The data Pack 2's interpolation needs does not survive storage:

- `StopTimeIndexWriter` writes sequence/arrival/departure/pickup/dropOff/stopId only (`StopTimeIndex.kt:64-90`); the reader hard-codes `timepoint = null, shapeDistTraveled = null` (`:358-359`).
- The binary cache is no better: `StaticFeedBinaryCache` serializes agencies/routes/stops/trips/calendars/frequencies/transfers/shapes but **no stop times at all** (`StaticFeedBinaryCache.kt:116`: `stopTimes = emptyList()` on read — stop times live only in STIDX). Grep for `shapeDist|timepoint` in `StaticFeedBinaryCache.kt` returns nothing.

So even a future "interpolate on ingest" fix cannot work off the stored snapshot without either widening the STIDX record format (a v5) or re-parsing the ZIP. Any plan for Pack 2 interpolation must budget for that. Recorded as **T1-m3** (MINOR as a standalone gap; it is the feasibility constraint on fixing T1-M5).

### 3.3 CORRECTION 2 — BOM unhandled, and the CSV reader is byte-wise (T1-M3, MAJOR)

The notes asked whether the BOM case is handled or unhandled. It is unhandled — and the mechanism is worse than a missing strip:

- CSV parsing lives in `GtfsCsv` (`core/atlas-gtfs-static/.../GtfsCsv.kt`). `forEachRow` feeds table bytes to `ByteRecordReader`, which builds every field **one byte at a time**: `val c = bytes[index].toInt().toChar()` (`GtfsCsv.kt:88-90` area — the `nextRecord` loop). Bytes are never UTF-8-decoded anywhere on the CSV path. There is no `decodeToString`, no `Charsets.UTF_8`, no `\ufeff` handling in `GtfsStaticParser.kt` or `GtfsCsv.kt` (grep for `BOM|\ufeff|utf-8|UTF-8` in the gtfs-static module returns only the *binary-cache* modified-UTF-8 code and the RT decoder's string validation — nothing on the CSV path). The `parse(feedId, files: Map<String,String>)` overload just re-encodes the string to bytes and runs the same byte path.
- Consequence for BOM: a UTF-8 BOM is bytes `EF BB BF`. Each byte becomes a separate garbage char (`0xEF` → `U+FFEF` via sign-extended `toInt().toChar()`, etc.), prepended to the first header name. `header.map { it.trim() }` (`GtfsCsv.kt:52,72`) does not strip it, so the first column lookup fails: `Columns.indexOf("agency_id"/"stop_id"/...)` returns `-1`.
- Consequence for the feed: `agency.txt` is parsed first (`GtfsStaticParser.parseFromZip`, `:152`), so a BOM on `agency.txt` makes `agency_name` unresolvable and the **whole feed fails** with the misleading `GtfsValidationException("agency.txt row is missing agency_name")`. A BOM on `stops.txt` fails the same way at `stop_id`. The rider-visible result of a municipal feed with a BOM is "no schedules", with an error that names the wrong cause.
- Consequence beyond BOM: **all non-ASCII text is corrupted the same way** — any UTF-8 multi-byte sequence (é, ñ, —, etc. in stop names, route long names, headsigns) is decoded as two-plus Latin-1-ish garbage chars. This is not a hypothetical: it is the direct, mechanical result of `bytes[index].toInt().toChar()` on every byte of every field. (Contrast: ZIP entry *names* are decoded properly with `decodeToString` in `ZipReader.kt:104`.)
- No test covers it: grep for `BOM|FEFF|non-ascii` across the gtfs-static and app test trees returns nothing.

Severity MAJOR (feed-level parse failure on a common municipal export quirk — the book's Pack 1 BOM trap is precisely this — plus silent text corruption for every non-ASCII name). The fix is small (UTF-8-decode table bytes once, strip a leading U+FEFF) but the blast radius is the entire parser; see plan sketch P3.

### 3.4 CORRECTION 3 — null handling is not uniformly graceful (T1-M5, MAJOR)

The board and the planner handle nulls differently, and one path fabricates times:

- **Board — drops silently.** `IntelliTripViewModel.kt:935-936`: `val scheduled = stopTime.departureTime ?: stopTime.arrivalTime ?: return@flatMap emptyList()` — a row with *both* times null vanishes from the board with no marker. A row with only an arrival borrows it as the departure (dwell-time error, silent, usually minutes).
- **Planner, boarding — skips silently.** `StaticNetworkPlanner.kt:321`: `board.departureTime?.instantOn(serviceDate, effectiveZone) ?: continue` — a trip whose boarding row has no departure is never a candidate. `:988, :1019, :1025` do the same for frequency/template lookups (`?: continue` / `?: return null`).
- **Planner, alighting — fabricates.** `transitLeg` (`StaticNetworkPlanner.kt:1076-1091`): `scheduledArrival` is nullable, but the leg is still built with `arrival = scheduledArrival ?: departure` — a null arrival becomes a **zero-duration leg** (arrival == departure), and `duration = arrival - departure` = 0. A trip whose alighting stop has no arrival time is therefore presented as instantaneous, with no flag. Worse, the *transfer* search keys off arrival: `:934` `firstAlight.arrivalTime?.secondsSinceServiceDayStart ?: return null` aborts the whole onward search for that candidate when the first alight arrival is null, and `:857` / `:403` propagate null arrivals into connection math that then silently drops the journey.
- Net: nulls are *tolerated* (no crash found on the null paths — the `?:` chains hold), but they produce **silently wrong or silently missing** answers in three different ways depending on which field is null and which surface you are on. No test pins any null-time board/planner behaviour: `GtfsStaticParserTest` has `stopTimesPreserveTimesBeyondMidnight` and `stopTimesAreOrderedByStopSequence` but no null-time case; `GtfsFixtures.kt:122` always fills both times.

Severity MAJOR (silent wrong answer). The honest fix is Pack 2 interpolation at ingest (which needs T1-m3's format change) or, at minimum, an explicit "time unknown" state that never renders as a time; see plan sketch P5.

### 3.5 CSV parsing location (for the record)

CSV parsing lives in `GtfsCsv.kt` (`GtfsCsv.forEachRow` streaming over raw bytes; `ByteRecordReader.nextRecord` handling quotes/embedded newlines/CR). ZIP inflation lives in `ZipReader.kt` (portable central-directory reader, methods 0/8 only, Zip64/encrypted/bzip2/LZMA rejected with `GtfsArchiveException`). Entry lookup is by basename (`readByBasename`), so a ZIP with `gtfs/stops.txt` paths still parses. No `decodeToString`/`Charsets` anywhere on the CSV path — that absence is itself the T1-M3 evidence.

---

## 4. Remaining Pack 1 coverage (edge cases)

All verified by reading code; test citations are to tests read in source, not run.

| Area | Finding |
|---|---|
| `calendar.txt` omitted | Tolerated. `parseFromZip` (`GtfsStaticParser.kt:158-159`): `entry("calendar.txt")?.let {...} ?: emptyList()`. Only requirement is that *one of* agency/calendar/calendar_dates exists (`:150-151`); note the error message says "Missing required GTFS files: agency.txt" even when the missing set is different — misleading message, MINOR, folded into T1-m7. `ServiceCalendar.isActive` with no data returns `true` (`ServiceCalendar.kt:24-27`); `servicesOn` with no data returns `emptySet()` unless legacy dates exist (`:37-42`) — an inconsistency between the two methods, but `servicesOn`'s only caller is `RoutingNetwork.servicesOn` (`StaticNetworkPlanner.kt:160-161`), which is not on the plan path, so impact is untested, not observed. |
| ADDED outside a calendar row | Works, tested in source. `ServiceCalendar.isActive` checks the exception *first* (`ServiceCalendar.kt:30-31`): ADDED returns true regardless of calendar rows. `ServiceCalendarTest.addedExceptionActivatesSaturday` covers it. |
| REMOVED inside a calendar row | Works, tested in source. Same first-check (`:30-31`); `removedExceptionDeactivatesWeekday` covers it. |
| `exception_type` other than 1/2 | **T1-m4 (MINOR).** `parseCalendarDates` (`GtfsStaticParser.kt:443-455`): `if (exception == 2) REMOVED else ADDED` — an invalid value (0, 3, 99) is silently treated as ADDED. GTFS defines only 1/2; the parser should reject anything else. A corrupt feed could silently *add* service on a date. |
| `frequencies.txt` | Parsed (`GtfsStaticParser.kt:513-529`): `trip_id`, `start_time`/`end_time` via `GtfsServiceTime.parse` (so `>24h` windows work), `headway_secs` (required), `exact_times` (optional int). Used for headway expansion in both board (`DepartureBoard.occurrences`, `:271-296`, cap 300 runs) and planner (`expandedRuns`, `:686-726`, cap 300). **But `exact_times` is parsed and never read for semantics** (zero non-test uses; only stored and round-tripped through `StaticFeedBinaryCache.kt:232,236`): every frequency trip is expanded as exact schedule regardless of `exact_times = 0` (frequency-based). **T1-m5 (MINOR)** — the book's "check `exact_times`: 0 = frequency-based, 1 = schedule-based" is unimplemented; currently the board/planner present headway-derived times with the same confidence as exact ones. |
| `block_id` | Parsed (`GtfsStaticParser.kt:356`), persisted through the binary cache (`StaticFeedBinaryCache.kt:186,192`), and **never used**: zero non-test, non-serialization reads. No layover/vehicle-continuity logic, no Pack 4 block-delay propagation (that is Track 3/4 territory; here: the field exists and is dead). **T1-m6 (MINOR).** |
| Shapes | `shapes.txt` read (`GtfsStaticParser.kt:461-483`, `parseShapes`): points grouped by `shape_id`, sorted by `shape_pt_sequence` (with an already-sorted fast path), then **stride-downsampled to max 1,500 points per shape** (`:492-505`, `MAX_SHAPE_POINTS_PER_SHAPE = 1500`). Trip→shape linkage via `Trip.shapeKey` is validated (`validateReferences`, `GtfsStaticParser.kt:552+`). Shape simplification is stride decimation, not Douglas-Peucker — that is C6's finding, out of this track's scope, noted here only so the shape half of Pack 2 is not double-claimed. |
| `stop_sequence` gaps | Handled: rows are sorted by `stopSequence` on read (`StopTimeIndexReader.stopTimesFor`, `StopTimeIndex.kt:363` — `sortedBy { it.stopSequence }`; parser `STOP_TIME_ORDER`, `GtfsStaticParser.kt:414-416`; planner `RoutingNetwork.stopTimesByTrip`, `StaticNetworkPlanner.kt:123`). Gaps are fine because nothing assumes consecutiveness. Duplicates are not rejected: `indexOfFirst` picks the first match (`StaticNetworkPlanner.kt:315`), and loop-route handling keys on `(stopKey, stopSequence)` pairs (`:773, :840, :872`). A feed with duplicate `(trip, stop_sequence)` rows would silently drop the second — untested, MINOR, folded into T1-m7. |
| `route_type` extended types | Parsed as a raw `Int` (`GtfsStaticParser.kt:248-251`, required field; `Route.routeType: Int`, `StaticTransit.kt:13`) and **never interpreted**: no `700 = Bus` mapping, no mode label, no filtering by type anywhere in app/routing/map code (grep for `routeType` outside the model/parser/cache returns only `Realtime.kt:35` route-type *counts*). The notes' "verified correct, no correction needed" for `route_type 700 = Bus` is true only of the *book's* claim about GTFS, not of the repo — the repo carries the value and does nothing with it. **T1-m6 (MINOR)** — dead data, not a wrong answer. |
| `parent_station` / `location_type` | `parent_station` parsed (`GtfsStaticParser.kt:315-316`) and **used**: planner groups platforms by parent station for same-complex transfers (`StaticNetworkPlanner.kt:115-117` `stopsByParentStation`, `:605-613` `linkedBoardingStops`, `:943-950` sibling boarding). `location_type` parsed (`:314`) and **never used** — no station-vs-stop distinction in board, planner, or map code. **T1-m6 (MINOR)** — a station row (`location_type = 1`, typically no times) is treated like any other stop; harmless today because station rows rarely carry stop times, but the distinction the book calls out is not modelled. |
| `stop_times.txt` validation | Unknown trip/stop references are rejected (`GtfsStaticParser.kt:398-401`); unknown route/shape references rejected (`:562-571`). Missing `trip_id`/`stop_id`/`stop_sequence` rejected. Missing *times* are not — by design (C11). Malformed time strings throw `IllegalArgumentException` from `GtfsServiceTime.parse`, not `GtfsValidationException` — inconsistent error type, MINOR, folded into T1-m7. |
| Agency timezone | Verified — see §2.4. |

### MINOR findings consolidated

- **T1-m1** — STIDX004 has no time dimension; reverse index is stop→trips only; no `(stop_idx, dep_sec)` equivalent; no documented/tested latency bound; nearby-stops is a linear scan + Haversine (1,000 m board / 2,000 m planner default), no bounding-box prefilter. Perf/architecture gap.
- **T1-m2** — `feed_info.txt` never parsed; no `feed_end_date` expiry warning; `validTo` is derived from calendar ranges, and `StalenessModel` ignores `validityEnd` entirely (age-based only). Expired feeds fail silent, not loud.
- **T1-m3** — `shape_dist_traveled`/`timepoint` parsed then dropped by STIDX (reader hard-codes nulls) and absent from the binary cache (which stores no stop times at all); Pack 2 interpolation cannot be built on stored data without a format change.
- **T1-m4** — `exception_type` values other than 1/2 silently treated as ADDED.
- **T1-m5** — `exact_times` parsed, stored, never read for semantics; frequency trips always expanded as exact schedule.
- **T1-m6** — Dead or uninterpreted parsed data: `block_id` (parsed + persisted, never used), `route_type` (raw int, no 700=Bus or any mode mapping), `location_type` (parsed, never used). `parent_station` is the exception — it is used.
- **T1-m7** — Parser robustness nits (each small, none user-visible today): `GtfsServiceTime.parse` with a huge hour (`9999999999:00:00`) throws `NumberFormatException` from `toInt()` rather than a validation error; `parseGtfsDate` substrings without a length check (short date → `StringIndexOutOfBoundsException`); the "missing agency.txt" error fires when the missing file is a different one of the trio; duplicate `(trip, stop_sequence)` rows silently keep the first; display formatting uses device tz (`Formatting.kt:9-10`) while scheduling uses agency tz, with no comment stating the intent.
- **T1-m8** — No off-device build / `.db.gz` shipping: the GTFS ZIP is downloaded and parsed on the device at refresh; STIDX is built on-device. Architecture divergence from Pack 2, not a bug.
- **T1-m9** — `ServiceCalendar.servicesOn` returns `emptySet()` when there is no calendar data and no legacy dates, while `isActive` on the same state returns `true` — the two methods disagree about the empty-feed case. Only caller is `RoutingNetwork.servicesOn`, not on the plan path, so impact is untested; flagging so the inconsistency is not baked into a future caller.

---

## 5. Findings list (severities)

| ID | Severity | Title | Primary evidence |
|---|---|---|---|
| T1-M1 | MAJOR | DST anchor is midnight + absolute Duration, not noon-minus-12h — every post-jump departure wrong by 1 h on both transition days, board + planner | `DepartureBoard.kt:306-307,351`; `StaticNetworkPlanner.kt:1178-1182`; zero DST tests; 8 Mar / 1 Nov 2026 verified as transition days in America/Chicago |
| T1-M2 | MAJOR | Planner never queries yesterday's service day — post-midnight (00:00–04:00) journeys silently missing; board disagrees with planner | `StaticNetworkPlanner.kt:228-229,496-499,308`; contrast `IntelliTripViewModel.kt:898-901`, `DepartureBoard.kt:334-355` |
| T1-M3 | MAJOR | CSV reader is byte-wise, no UTF-8 decode, no BOM strip — BOM'd feed fails whole parse with misleading error; all non-ASCII text corrupted | `GtfsCsv.kt` `ByteRecordReader` byte→char loop; zero BOM/UTF-8 hits on CSV path; `GtfsStaticParser.kt:408-409` path; no BOM test |
| T1-M4 | MAJOR | Planner frequency expansion throws on negative/out-of-range shifted times — the "skip negative runs" guard is dead code | `StaticNetworkPlanner.kt:708-713` (`ofSeconds` throws before the `< 0` check); contrast `DepartureBoard.kt:282` (`seconds >= 0` guard); `GtfsServiceTime.kt:20-24` require |
| T1-M5 | MAJOR | Null stop times produce silently wrong/missing answers, differently per surface — zero-duration legs, dropped trips, dropped board rows; no interpolation | `StaticNetworkPlanner.kt:321,934,1076-1091`; `IntelliTripViewModel.kt:935-936`; `GtfsStaticParser.kt:408-409`; no null-time tests |
| T1-m1 | MINOR | No `(stop_idx, dep_sec)` equivalent; linear-scan nearby stops; no latency bound | `StopTimeIndex.kt:122-141,313-330`; `IntelliTripViewModel.kt:904-912`; `StaticNetworkPlanner.kt:1142-1160` |
| T1-m2 | MINOR | `feed_info.txt` never parsed; no expiry warning; staleness ignores `validityEnd` | `GtfsStaticParser.kt:143-166`; `StaticFeedRefresher.kt:174-182`; `StalenessModel.kt:26-27,50-52` |
| T1-m3 | MINOR | `shape_dist_traveled`/`timepoint` dropped by STIDX + binary cache — interpolation not buildable from stored data | `StopTimeIndex.kt:358-359`; `StaticFeedBinaryCache.kt:116` |
| T1-m4 | MINOR | Invalid `exception_type` silently treated as ADDED | `GtfsStaticParser.kt:443-455` |
| T1-m5 | MINOR | `exact_times` parsed, never used | `GtfsStaticParser.kt:523`; zero non-test reads |
| T1-m6 | MINOR | Dead/uninterpreted parsed data: `block_id`, `route_type`, `location_type` | `GtfsStaticParser.kt:314,356`; `StaticTransit.kt:13,38`; planner uses only `parentStation` |
| T1-m7 | MINOR | Parser robustness nits (overflow, short date, misleading error, duplicate sequences, display tz) | `GtfsServiceTime.kt:60`; `GtfsStaticParser.kt:120-130,150-151`; `Formatting.kt:9-10` |
| T1-m8 | MINOR | No off-device build / `.db.gz` shipping; parse + index built on-device | `StaticFeedRefresher.kt:124-166` |
| T1-m9 | MINOR | `ServiceCalendar.servicesOn` disagrees with `isActive` on empty calendar data | `ServiceCalendar.kt:24-27` vs `:37-42` |

Label discipline: every claim above is **verified** (read in code at the cited line) except where explicitly marked **derived** (the DST wall-clock arithmetic in T1-M1, derived from `atStartOfDayIn` + `Duration` semantics and verified transition dates — no test run), **untested** (all tests cited were read, none executed — no Gradle/SDK on this VM), or **assumed** (nothing in this track rests on an assumption; the one place the notes assumed — "no yesterday query" — was checked and found false for the board, true for the planner).

---

## 6. Draft plan sketches (one per MAJOR)

### P1 — Fix T1-M1: noon-minus-12h (or wall-clock) service-day conversion

- **Scope:** single shared conversion. Replace the midnight-anchored expression at all four sites with one function, e.g. `GtfsServiceTime.instantOn(date, zone)` in the routing module (or a domain-level helper both app and routing use) implementing Pack 1 verbatim: `noon = LocalDateTime(date, 12, 0).toInstant(zone); noon - 12.hours + seconds.seconds`. Alternatively construct wall-clock `LocalDateTime` and convert with explicit gap/overlap policy — but noon-minus-12h is the book's rule and the smaller change. Sites: `DepartureBoard.onServiceDate` (`:306-307`), `DepartureBoard.occurrences` frequency path (`:283`), `DepartureBoard.resolveServiceTime` (`:351`), `StaticNetworkPlanner.instantOn` (`:1178-1182`). Delete the duplicated expressions so a fifth site cannot drift.
- **Files to touch:** `app/.../ui/DepartureBoard.kt`, `core/atlas-routing/.../StaticNetworkPlanner.kt`, plus tests in `app/src/test/.../ui/DepartureBoardTest.kt` and a new routing test.
- **Acceptance criteria:** (1) Spring-forward fixture: service day Sun 8 Mar 2026, 10:00 → 15:00 UTC and 25:30 → 06:30 UTC next day; (2) fall-back fixture: Sun 1 Nov 2026, 10:00 → 16:00 UTC and 25:30 → 07:30 UTC; (3) non-transition regression: existing post-midnight tests still pass; (4) board and planner agree on the same fixture (shared helper, single test asserting both paths).
- **Verification:** JVM/host-testable entirely (`kotlinx.datetime`, no Android). Add the two DST fixtures to CI as unit tests; no device run needed. Do **not** claim the fix is verified until those tests run in CI — they cannot run on this VM.

### P2 — Fix T1-M2: planner queries yesterday's service day

- **Scope:** `planWithRealtime` should consider service dates `{departAtDate - 1, departAtDate}` (and, for symmetry with the board, `+1` is unnecessary for departures but keep the window explicit and documented). Minimal shape: run `buildOptions` per candidate date with `isServiceActive` checked against that date, merge candidates, dedupe by journey id (ids already embed `serviceDate`, `journeyId` at `:660-674`). Cheaper alternative: keep a single search but pass a *set* of active service dates into `SearchContext` and evaluate each trip against the date its times belong to — larger refactor, same acceptance bar. Either way the transfer/onward searches must carry the trip's own service date, not the plan date, or a Friday-night trip's second leg will be evaluated against Saturday's calendar.
- **Files to touch:** `core/atlas-routing/.../StaticNetworkPlanner.kt` (`planWithRealtime` `:228-229`, `SearchContext` `:482-499`, `buildOptions` `:285+`, `transitLeg`/`journeyId` date plumbing), tests in `StaticNetworkPlannerTest.kt` / `RoutingCorrectnessTest.kt`.
- **Acceptance criteria:** (1) synthetic fixture: Friday-only service trip at 25:15, plan at Sat 01:15 → journey returned with serviceDate Friday; (2) same fixture planned at Sat 03:00 for a 25:15 trip already departed → no journey (no resurrection of past trips); (3) no duplicate journeys when a trip is active on both dates; (4) board/planner agreement test on the same fixture (both surfaces return the 01:15 departure).
- **Verification:** JVM/host-testable (planner is pure Kotlin, fixtures in-code). No device run needed.

### P3 — Fix T1-M3: UTF-8 + BOM in the CSV path

- **Scope:** decode table bytes to text once, in UTF-8, before record splitting — or teach `ByteRecordReader` to skip a leading `EF BB BF` and decode multi-byte sequences. Preferred: in `GtfsCsv.forEachRow` / `parse`, `bytes.decodeToString()` then strip a single leading `\uFEFF`, then run the existing record reader over the decoded text (this also fixes non-ASCII names, which a BOM-only strip would not). Keep the byte path for `ZipReader` (already correct) untouched. Check the `parse(String)` overload does not double-encode.
- **Files to touch:** `core/atlas-gtfs-static/.../GtfsCsv.kt` (reader + `parse`), tests in `GtfsStaticParserTest.kt` / `GtfsCsv`-adjacent tests (add BOM fixture + non-ASCII stop-name fixture), `GtfsFixtures.kt` (add `feed_info`-style BOM variant or a dedicated fixture).
- **Acceptance criteria:** (1) feed with BOM on every `.txt` parses identically to the same feed without BOM; (2) stop name with multi-byte UTF-8 (e.g. "Café — Nicollet") round-trips byte-identical through parse → STIDX → read; (3) a BOM'd `agency.txt` no longer produces "missing agency_name"; (4) invalid UTF-8 still fails closed with a clear error rather than mojibake.
- **Verification:** JVM/host-testable (common-test + jvmTest). No device run needed. Note: the live Metro Transit feed's BOM status is unknown — check the real feed once (CI `RealFeedSmokeTest` fixture) and record whether it has a BOM, so the test reflects a real input.

### P4 — Fix T1-M4: guard frequency expansion before constructing times

- **Scope:** in `StaticNetworkPlanner.expandedRuns` (`:686-726`), validate the shifted range *before* calling `GtfsServiceTime.ofSeconds`: compute `delta`, check `minShifted >= 0 && maxShifted <= GtfsServiceTime.MAX_SECONDS` for the trip's rows, skip the run if out of range (matching the existing comment's intent and the board's `seconds >= 0` guard at `DepartureBoard.kt:282`). Same guard at the second `ofSeconds` call site (`:1052-1056` — verify it has the same exposure when touched). Do not widen `MAX_SECONDS`: 99:59:59 is the GTFS domain cap.
- **Files to touch:** `core/atlas-routing/.../StaticNetworkPlanner.kt`, tests in `StaticNetworkPlannerTest.kt` (frequency trip whose `start_time` precedes the template's first departure; frequency run that would push a late-night template past 99:59:59).
- **Acceptance criteria:** (1) the negative-delta fixture plans without throwing and the run is skipped (or clamped per a documented rule — pick skip, it matches the comment); (2) the >MAX fixture plans without throwing; (3) normal frequency expansion unchanged (existing frequency tests pass).
- **Verification:** JVM/host-testable. No device run needed.

### P5 — Fix T1-M5: make null stop times explicit (interpolate or surface, never fabricate)

- **Scope (two stages, Glenn's call on order):** Stage A (small, correctness-first): stop fabricating — `transitLeg` must return null / skip the leg when `scheduledArrival` is null instead of `arrival = departure` (`StaticNetworkPlanner.kt:1090-1091`), and the board must mark a borrowed arrival-time departure as approximate rather than exact (or drop the row with an explicit "no time" state). Stage B (Pack 2 proper): interpolate missing times by `shape_dist_traveled` at ingest — this requires T1-m3's format work first (widen the STIDX record to carry `shapeDistTraveled`/`timepoint`, i.e. a STIDX005, or interpolate in the parser before the sink and store the interpolated values with a flag distinguishing them from published times). Do not interpolate silently: interpolated times must be distinguishable in the model (a boolean or a provenance marker) so the UI never presents a computed time as a published one.
- **Files to touch:** Stage A: `StaticNetworkPlanner.kt` (`transitLeg`, `:934` early-return, `:321` skip), `IntelliTripViewModel.kt:935-936`, `DepartureBoard.kt` (status enum if a new state is added). Stage B: `GtfsStaticParser.kt` (interpolation pass), `StopTimeIndex.kt` (record format + version bump + reader), `StaticFeedBinaryCache.kt` (if times move there), `StopTimeIndexTest.kt` + `GoldenFormatTest.kt` (golden bytes will change — update deliberately, not blindly).
- **Acceptance criteria:** (1) fixture with null arrival at the alighting stop → no zero-duration leg appears in any journey; (2) fixture with both times null at a boarding stop → trip skipped on both surfaces, with a logged/diagnostic reason; (3) Stage B only: fixture with timepoints + `shape_dist_traveled` → interpolated times match linear interpolation to the second, and interpolated rows are flagged in the model; (4) existing tests pass, golden format bytes updated intentionally with a format-version bump.
- **Verification:** Stage A JVM/host-testable. Stage B JVM/host-testable for the math and format; the *real-feed* check (how often Metro Transit actually omits times) needs the live-feed fixture in CI (`RealFeedSmokeTest` path) — count null rows on the real feed and record the number in the PR. No device run needed for either stage.

---

## 7. Method note

Every file:line cited was read in the local clone at `55eb754` during this audit. Greps run: `sqlite|RoomDatabase|WITHOUT ROWID` (all `.kt`/`.kts`); `noon`; `atStartOfDayIn|ZoneId|America/Chicago|LocalDateTime|toEpoch|epoch|Instant|plusHours|minusHours`; `yesterday|previousDay|minusDays`; `feed_info|feed_end_date`; `shape_dist|interpolat`; `blockId`; `nearbyStops|haversine|bounding`; `\.db\.gz|gzip`; `BOM|\ufeff|utf-8|UTF-8|decodeToString|Charsets`; `arrivalTime|departureTime` (all consumers); `DST|daylight|spring-forward|fall-back|25:|post-midnight` (all test trees); `exactTimes`; `routeType|parentStation|locationType`; `servicesOn(` callers. DST transition dates verified with `TZ='America/Chicago' date -d '2026-03-08'` / `'2026-11-01'`. No Gradle, no test execution, no network, no writes to the repo.
