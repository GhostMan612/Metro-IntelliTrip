package com.intellitrip.gtfsrt

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderError
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.AlertActiveWindow
import com.intellitrip.domain.AlertCause
import com.intellitrip.domain.AlertEffect
import com.intellitrip.domain.alertSeverityOf
import com.intellitrip.domain.DataScope
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceAlert
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTimeRelationship
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import com.intellitrip.domain.Vehicle
import com.intellitrip.domain.VehicleKey
import com.intellitrip.domain.VehicleType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.math.sqrt

class GtfsRealtimeException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Fetches a GTFS-Realtime payload. Acquisition is always explicit. */
fun interface GtfsRealtimeFetcher {
    fun fetch(url: String): ByteArray

    /**
     * Async variant on the browser `fetch` bridge (M4c). The default keeps
     * JVM behavior (sync read on the caller's pool); wasmJs overrides it.
     */
    suspend fun fetchAsync(url: String): ByteArray =
        kotlinx.coroutines.withContext(ioDispatcherForFetch()) { fetch(url) }

    /**
     * Conditional variant (audit T2-m9): fetch [url], sending
     * `If-None-Match: [ifNoneMatch]` when a validator is supplied, and
     * report whether the payload changed.
     *
     * The default implementation preserves the legacy unconditional
     * behavior — a plain [fetchAsync] reported as
     * [ConditionalFetchResult.Modified] with no ETag — so existing
     * fetchers, fakes, and SAM lambdas keep compiling and behaving
     * exactly as before. Platform fetchers override this to send the
     * validator and honor `304 Not Modified`.
     */
    suspend fun fetchConditional(
        url: String,
        ifNoneMatch: String? = null,
    ): ConditionalFetchResult =
        ConditionalFetchResult.Modified(fetchAsync(url), etag = null)

    private fun ioDispatcherForFetch(): kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default
}

/**
 * Maps a decoded GTFS-Realtime feed into feed-scoped domain models.
 *
 * The [feedId] supplied here is the static feed this realtime feed extends; it
 * is declared explicitly by the caller and is never inferred from
 * `FeedEntity.id` (ADR-011). Entities without a stable identity are dropped
 * rather than assigned a fabricated key.
 */
class GtfsRealtimeMapper(
    private val feedId: FeedId,
    private val routeTypes: Map<String, Int> = emptyMap(),
) {

    /** Parses a GTFS `yyyyMMdd` date (formerly `BASIC_ISO_DATE`); also accepts ISO `yyyy-MM-dd`. */
    private fun parseGtfsDate(value: String): LocalDate {
        if (value.contains('-')) return LocalDate.parse(value)
        val year = value.substring(0, 4).toInt()
        val month = value.substring(4, 6).toInt()
        val day = value.substring(6, 8).toInt()
        return LocalDate(year, month, day)
    }

    fun vehicles(feed: RtFeedMessage): List<Vehicle> =
        feed.entities.mapNotNull { entity ->
            val vehicle = entity.vehiclePosition ?: return@mapNotNull null
            val position = vehicle.position ?: return@mapNotNull null
            val latitude = position.latitude ?: return@mapNotNull null
            val longitude = position.longitude ?: return@mapNotNull null
            val vehicleId = vehicle.vehicle?.id?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val trip = vehicle.trip
            val timestamp = vehicle.timestamp.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) }
                ?: feed.headerTimestamp.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) }
            val routeId = trip?.routeId?.takeIf { it.isNotBlank() }
            Vehicle(
                key = VehicleKey(feedId, vehicleId),
                routeKey = routeId?.let { RouteKey(feedId, it) },
                tripKey = trip?.tripId?.takeIf { it.isNotBlank() }?.let { TripKey(feedId, it) },
                position = GeoPoint(latitude, longitude),
                bearing = position.bearing,
                speedMps = position.speed,
                updatedAt = timestamp ?: Instant.DISTANT_PAST,
                vehicleType = vehicleType(routeId?.let { routeTypes[it] }),
            )
        }

    fun tripUpdates(feed: RtFeedMessage): List<TripUpdate> =
        feed.entities.mapNotNull { entity ->
            val update = entity.tripUpdate ?: return@mapNotNull null
            val trip = update.trip ?: return@mapNotNull null
            val tripId = trip.tripId.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            TripUpdate(
                tripKey = TripKey(feedId, tripId),
                routeKey = RouteKey(feedId, trip.routeId),
                vehicleKey = update.vehicle?.id?.takeIf { it.isNotBlank() }?.let { VehicleKey(feedId, it) },
                directionId = trip.directionId,
                startDate = trip.startDate.takeIf { it.isNotBlank() }?.let {
                    runCatching { parseGtfsDate(it) }.getOrNull()
                },
                startTime = trip.startTime.takeIf { it.isNotBlank() }?.let {
                    runCatching { GtfsServiceTime.parse(it) }.getOrNull()
                },
                // M8: a TripUpdate without its own timestamp inherits the
                // feed header timestamp, exactly like vehicles() below.
                // The local fetch instant is NOT provider time: stamping
                // it here would re-stamp frozen data as fresh (only ~53%
                // of live TripUpdates carry a timestamp). When the header
                // is absent too the timestamp stays null and
                // DepartureRealtime rejects the update: unknown age is
                // not fresh. A zero wire value counts as absent, as on
                // the vehicle path.
                timestamp = update.timestamp?.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) }
                    ?: feed.headerTimestamp.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) },
                scheduleRelationship = tripRelationship(trip.scheduleRelationship),
                stopTimeUpdates = update.stopTimeUpdates.map { stopUpdate ->
                    StopTimeUpdate(
                        stopKey = StopKey(feedId, stopUpdate.stopId),
                        arrivalDelaySeconds = stopUpdate.arrival?.delay,
                        departureDelaySeconds = stopUpdate.departure?.delay,
                        arrivalTime = stopUpdate.arrival?.time?.let(Instant::fromEpochSeconds),
                        departureTime = stopUpdate.departure?.time?.let(Instant::fromEpochSeconds),
                        scheduleRelationship = stopTimeRelationship(stopUpdate.scheduleRelationship),
                        stopSequence = stopUpdate.stopSequence,
                    )
                },
            )
        }

    fun alerts(feed: RtFeedMessage): List<ServiceAlert> =
        feed.entities.mapNotNull { entity ->
            val alert = entity.alert ?: return@mapNotNull null
            val headline = alert.headerText.translations.firstOrNull()
                ?: alert.descriptionText.translations.firstOrNull()
                ?: return@mapNotNull null
            ServiceAlert(
                id = entity.id,
                headline = headline,
                severity = alertSeverityOf(alert.severityLevelNumber),
                affectedRoutes = alert.informedEntities.mapNotNull { selector ->
                    selector.routeId.takeIf { it.isNotBlank() }?.let { RouteKey(feedId, it) }
                }.toSet(),
                affectedStops = alert.informedEntities.mapNotNull { selector ->
                    selector.stopId.takeIf { it.isNotBlank() }?.let { StopKey(feedId, it) }
                }.toSet(),
                affectsAgency = null,
                effect = alertEffect(alert.effectNumber),
                cause = alertCause(alert.causeNumber),
                description = alert.descriptionText.translations.firstOrNull(),
                url = alert.url.translations.firstOrNull(),
                // GTFS-Realtime `active_period` (wire field 1): a bound of 0 reads as absent —
                // OBA #990 treats a `to` of 0 as open-ended, and a `from` of 0 is the epoch, so
                // mapping both to null is equivalent and keeps the domain free of epoch
                // spellings. GTFS-RT `active_period` is canonically seconds per spec — no
                // seconds-vs-millis magnitude heuristic (that ambiguity is an OBA REST
                // artifact; see the REA report §3b).
                activePeriod = alert.activePeriod.map { range ->
                    AlertActiveWindow(
                        start = range.start?.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) },
                        end = range.end?.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it) },
                    )
                },
            )
        }

    private fun vehicleType(routeType: Int?): VehicleType = when (routeType) {
        0, 3, 11, 12 -> VehicleType.RAIL
        4 -> VehicleType.FERRY
        else -> VehicleType.BUS
    }

    /**
     * GTFS-Realtime `Alert.Effect` wire numbers: NO_SERVICE=1,
     * REDUCED_SERVICE=2, SIGNIFICANT_DELAYS=3, DETOUR=4,
     * ADDITIONAL_SERVICE=5, MODIFIED_SERVICE=6, OTHER_EFFECT=7,
     * UNKNOWN_EFFECT=8, STOP_MOVED=9, NO_EFFECT=10,
     * ACCESSIBILITY_ISSUE=11. An omitted field decodes as 8, and an
     * unknown future number degrades to UNKNOWN_EFFECT — never a
     * crash, and never a badge suppression the feed did not ask for.
     */
    private fun alertEffect(value: Int): AlertEffect = when (value) {
        1 -> AlertEffect.NO_SERVICE
        2 -> AlertEffect.REDUCED_SERVICE
        3 -> AlertEffect.SIGNIFICANT_DELAYS
        4 -> AlertEffect.DETOUR
        5 -> AlertEffect.ADDITIONAL_SERVICE
        6 -> AlertEffect.MODIFIED_SERVICE
        7 -> AlertEffect.OTHER_EFFECT
        9 -> AlertEffect.STOP_MOVED
        10 -> AlertEffect.NO_EFFECT
        11 -> AlertEffect.ACCESSIBILITY_ISSUE
        else -> AlertEffect.UNKNOWN_EFFECT
    }

    /**
     * GTFS-Realtime `Alert.Cause` wire numbers: UNKNOWN_CAUSE=1,
     * OTHER_CAUSE=2, TECHNICAL_PROBLEM=3, STRIKE=4, DEMONSTRATION=5,
     * ACCIDENT=6, HOLIDAY=7, WEATHER=8, MAINTENANCE=9,
     * CONSTRUCTION=10, POLICE_ACTIVITY=11, MEDICAL_EMERGENCY=12.
     * An omitted field decodes as 1, and an unknown future number
     * degrades to UNKNOWN_CAUSE — the same discipline as [alertEffect].
     */
    private fun alertCause(value: Int): AlertCause = when (value) {
        1 -> AlertCause.UNKNOWN_CAUSE
        2 -> AlertCause.OTHER_CAUSE
        3 -> AlertCause.TECHNICAL_PROBLEM
        4 -> AlertCause.STRIKE
        5 -> AlertCause.DEMONSTRATION
        6 -> AlertCause.ACCIDENT
        7 -> AlertCause.HOLIDAY
        8 -> AlertCause.WEATHER
        9 -> AlertCause.MAINTENANCE
        10 -> AlertCause.CONSTRUCTION
        11 -> AlertCause.POLICE_ACTIVITY
        12 -> AlertCause.MEDICAL_EMERGENCY
        else -> AlertCause.UNKNOWN_CAUSE
    }

    /**
     * GTFS-Realtime TripDescriptor.ScheduleRelationship:
     * SCHEDULED=0, ADDED=1, UNSCHEDULED=2, CANCELED=3, DUPLICATED=4,
     * REPLACEMENT=5. Unknown wire values are treated as SCHEDULED: the
     * trip stays on the board unless the provider positively says
     * otherwise. Display treatment lives in the consumers, not here:
     * only SCHEDULED trips earn a live prediction ([DepartureRealtime])
     * or a delay-derived status ([StaticNetworkPlanner]); CANCELED is an
     * explicit state; anything else stays on the printed schedule.
     */
    private fun tripRelationship(value: Int): ScheduleRelationship = when (value) {
        0 -> ScheduleRelationship.SCHEDULED
        1 -> ScheduleRelationship.ADDED
        2 -> ScheduleRelationship.UNSCHEDULED
        3 -> ScheduleRelationship.CANCELED
        4 -> ScheduleRelationship.DUPLICATED
        5 -> ScheduleRelationship.REPLACEMENT
        else -> ScheduleRelationship.SCHEDULED
    }

    /**
     * GTFS-Realtime StopTimeUpdate.ScheduleRelationship:
     * SCHEDULED=0, SKIPPED=1, NO_DATA=2, UNSCHEDULED=3. Unknown wire values
     * are treated as NO_DATA, never as a live prediction.
     */
    private fun stopTimeRelationship(value: Int): StopTimeRelationship = when (value) {
        0 -> StopTimeRelationship.SCHEDULED
        1 -> StopTimeRelationship.SKIPPED
        2 -> StopTimeRelationship.NO_DATA
        3 -> StopTimeRelationship.UNSCHEDULED
        else -> StopTimeRelationship.NO_DATA
    }

    // (Severity mapping lives in the domain: `alertSeverityOf`, OBA's `severityOf` rule.)
}

/** Marks a failure thrown by [GtfsRealtimeFetcher] (as opposed to decoding). */
private class FetchFailure(cause: Throwable) : RuntimeException(cause)

/**
 * Polling GTFS-Realtime client. Polling is conservative and backed off on
 * failure; no push transport is assumed.
 */
class PollingGtfsRealtimeClient(
    val feedId: FeedId,
    private val urls: RealtimeFeedUrls,
    private val fetcher: GtfsRealtimeFetcher,
    private val providerId: String = "gtfs-realtime",
    private val pollIntervalMillis: Long = 10_000,
    private val clock: () -> Instant = { Clock.System.now() },
    // `Dispatchers.IO` is JVM-only (unresolved on wasmJs); Default is the
    // portable choice. Fetch+decode are short and bounded, so the CPU pool
    // is acceptable (an expect/actual IO dispatcher is a later refinement).
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Defaults to the platform decoder (JVM: Java protobuf; wasmJs: stub). */
    private val decoder: FeedDecoder = platformFeedDecoder(),
    /**
     * Monotonic clock for the shared 429 gate, mirroring [clock]. Null takes the gate's own
     * monotonic origin. Tests pass a driven clock so the gate's 10 s cooldown can elapse
     * without waiting out real time.
     */
    private val gateClock: (() -> Duration)? = null,
) {

    data class RealtimeFeedUrls(
        val vehiclePositions: String,
        val tripUpdates: String,
        val alerts: String,
    )

    companion object {
        /**
         * Feed-level TTL (audit M8 / Glenn D4): a GTFS-Realtime feed whose
         * header timestamp is older than this is stale, however fresh the
         * HTTP 200 that carried it is. [poll] then emits
         * `ProviderResult.StaleSuccess` instead of `Success` — the first
         * time any production provider emits it.
         *
         * 120 s deliberately matches the per-update prediction window
         * (`DepartureRealtime.MAX_PREDICTION_AGE_SECONDS`) and the board's
         * live-vehicle window (`IntelliTripViewModel.LIVE_VEHICLE_MAX_AGE_SECONDS`):
         * a frozen feed's predictions expire exactly when they would have
         * as timestamped updates. The book's 180 s is the D4 alternative
         * Glenn has not settled; the render pipeline dims stale vehicles
         * at 90 s (`TransitRenderPipeline.STALE_VEHICLE_THRESHOLD_SECONDS`),
         * which is a render-layer calibration, not a prediction window,
         * and is deliberately not unified here.
         */
        const val FEED_TTL_SECONDS: Long = 120L
    }

    private val mapper = GtfsRealtimeMapper(feedId)

    // One fail-fast 429 gate for the whole feed, shared by the vehicles, trip-updates and
    // alerts polls (REA R6, OBA `RateLimitGate`): a 429 on any feed closes it for all three,
    // so the concurrent fetchers can't re-trip the limit together.
    private val rateLimitGate = RateLimitGate(gateClock ?: RateLimitGate.monotonicClock())

    // Conditional-fetch state (audit T2-m9), keyed by feed URL so
    // TripUpdates, VehiclePositions and ServiceAlerts never share a
    // validator or a cached snapshot.
    private val conditionalLock = Mutex()
    private val etagsByUrl = mutableMapOf<String, String>()
    private val snapshotsByUrl = mutableMapOf<String, CachedSnapshot>()

    private class CachedSnapshot(
        val feed: RtFeedMessage,
        val sourceTimestamp: Instant?,
    )

    fun vehiclePositions(): Flow<ProviderResult<List<Vehicle>>> =
        poll(urls.vehiclePositions, mapper::vehicles)

    fun tripUpdates(): Flow<ProviderResult<List<TripUpdate>>> =
        poll(urls.tripUpdates, mapper::tripUpdates)

    fun alerts(): Flow<ProviderResult<List<ServiceAlert>>> =
        poll(urls.alerts, mapper::alerts)

    private fun <T> poll(url: String, transform: (RtFeedMessage) -> T): Flow<ProviderResult<T>> =
        flow {
            var failures = 0
            var rateLimited = false
            while (currentCoroutineContext().isActive) {
                val fetchedAt = clock()
                val result: ProviderResult<T> = try {
                    // acquisition and parsing run off the caller's thread so callers
                    // may collect from the main dispatcher without blocking it.
                    withContext(ioDispatcher) {
                        val storedEtag = conditionalLock.withLock { etagsByUrl[url] }
                        // REA R6 (OBA `RateLimitGate`): the fetch runs behind the feed's shared
                        // 429 gate — a request sent while the gate is closed fails fast here
                        // without touching the network. A real 429 from the fetcher closes the
                        // gate and surfaces as `RateLimited`, never as `NetworkFailure`.
                        val outcome = rateLimitGate.pass(feedId.value) {
                            try {
                                fetcher.fetchConditional(url, storedEtag)
                            } catch (e: RateLimitedException) {
                                throw e
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                throw FetchFailure(e)
                            }
                        }
                        when (outcome) {
                            is ConditionalFetchResult.Modified -> {
                                val feed = decoder.decode(outcome.bytes)
                                val sourceTimestamp = feed.headerTimestamp.takeIf { it > 0 }
                                    ?.let { Instant.fromEpochSeconds(it) }
                                // Store validator + snapshot only after the
                                // payload decoded: a malformed 200 must not
                                // leave behind an ETag that suppresses the
                                // retry that replaces it.
                                conditionalLock.withLock {
                                    val etag = outcome.etag?.takeIf { it.isNotBlank() }
                                    if (etag != null) {
                                        etagsByUrl[url] = etag
                                    } else {
                                        etagsByUrl.remove(url)
                                    }
                                    snapshotsByUrl[url] = CachedSnapshot(feed, sourceTimestamp)
                                }
                                val freshness = FreshnessMetadata(
                                    sourceTimestamp = sourceTimestamp,
                                    fetchedAt = fetchedAt,
                                    age = fetchedAt - (sourceTimestamp ?: fetchedAt),
                                    providerId = providerId,
                                )
                                // M8: feed-level TTL. A frozen feed (fixed header
                                // timestamp, HTTP 200) used to arrive as a plain
                                // Success and render stale LIVE ETAs indefinitely.
                                // Past the TTL it is StaleSuccess instead — the
                                // data is still delivered (consumers keep the last
                                // snapshot), but it is labelled stale. A feed with
                                // no header timestamp at all has unknowable age and
                                // is stale by the same rule the vehicle path uses
                                // (missing timestamp -> DISTANT_PAST): unknown age
                                // is not fresh. A header dated in the future
                                // (provider clock ahead of the device) yields a
                                // negative age and stays Success.
                                val feedAge = sourceTimestamp?.let { fetchedAt - it }
                                if (feedAge == null || feedAge.inWholeSeconds > FEED_TTL_SECONDS) {
                                    ProviderResult.StaleSuccess(
                                        data = transform(feed),
                                        freshness = freshness,
                                    )
                                } else {
                                    ProviderResult.Success(
                                        data = transform(feed),
                                        freshness = freshness,
                                    )
                                }
                            }

                            is ConditionalFetchResult.NotModified -> {
                                val cached = conditionalLock.withLock { snapshotsByUrl[url] }
                                if (cached == null) {
                                    // 304 with nothing cached is a malformed
                                    // server/edge response: fail closed as a
                                    // fetch error and drop the validator so
                                    // the next poll starts unconditional.
                                    // Never emit an empty snapshot.
                                    conditionalLock.withLock { etagsByUrl.remove(url) }
                                    throw FetchFailure(
                                        GtfsRealtimeException(
                                            "304 Not Modified for $url without a cached snapshot"
                                        )
                                    )
                                }
                                outcome.etag?.takeIf { it.isNotBlank() }?.let { refreshed ->
                                    conditionalLock.withLock { etagsByUrl[url] = refreshed }
                                }
                                // The 304 reaffirms the cached snapshot at the
                                // poll instant: freshness.fetchedAt is now, so
                                // a live feed answering 304 does not decay to
                                // StaleSuccess. Per-entity timestamps inside the
                                // cached payload are untouched — consumers'
                                // own aging windows still apply to them. A
                                // cached feed whose age was never knowable
                                // stays StaleSuccess: unknown age is not fresh.
                                val freshness = FreshnessMetadata(
                                    sourceTimestamp = cached.sourceTimestamp,
                                    fetchedAt = fetchedAt,
                                    age = fetchedAt - (cached.sourceTimestamp ?: fetchedAt),
                                    providerId = providerId,
                                )
                                if (cached.sourceTimestamp == null) {
                                    ProviderResult.StaleSuccess(
                                        data = transform(cached.feed),
                                        freshness = freshness,
                                    )
                                } else {
                                    ProviderResult.Success(
                                        data = transform(cached.feed),
                                        freshness = freshness,
                                    )
                                }
                            }
                        }
                    }
                } catch (e: RateLimitedException) {
                    ProviderResult.RateLimited(e.retryAfter)
                } catch (e: FetchFailure) {
                    ProviderResult.NetworkFailure(ProviderError("Network failure for $url", e.cause))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ProviderResult.MalformedResponse(ProviderError("Malformed GTFS-Realtime payload for $url", e))
                }
                emit(result)
                // A stale feed is still a successful fetch: the server
                // answered and the payload decoded. Only real failures
                // (network / malformed) escalate the backoff — backing
                // off on StaleSuccess would only slow recovery detection.
                val failed = result !is ProviderResult.Success &&
                    result !is ProviderResult.StaleSuccess
                if (failed) {
                    failures++
                    // Sticky latch (OBA `pollWithBackoff`): once any failure since the last
                    // success was a 429, the longer backoff holds through later non-429
                    // failures — a later timeout doesn't mean the refusal has lifted.
                    rateLimited = rateLimited || result is ProviderResult.RateLimited
                    delay(nextPollDelayMs(failures, pollIntervalMillis, rateLimited))
                } else {
                    failures = 0
                    rateLimited = false
                    delay(pollIntervalMillis)
                }
            }
        }
}

/** Applies a [DataScope] filter to realtime snapshots fetched for a feed. */
object RealtimeScopeFilter {

    fun filter(vehicles: List<Vehicle>, scope: DataScope): List<Vehicle> =
        vehicles.filter { vehicle ->
            val routes = scope.routes
            val trips = scope.trips
            val scopeVehicles = scope.vehicles
            val routeOk = routes == null || (vehicle.routeKey != null && vehicle.routeKey in routes)
            val tripOk = trips == null || (vehicle.tripKey != null && vehicle.tripKey in trips)
            val vehicleOk = scopeVehicles == null || vehicle.key in scopeVehicles
            val boundsOk = scope.bounds?.contains(vehicle.position) ?: true
            val radiusOk = scope.radius?.let {
                haversineMeters(it.center, vehicle.position) <= it.meters
            } ?: true
            routeOk && tripOk && vehicleOk && boundsOk && radiusOk
        }

    private fun haversineMeters(a: GeoPoint, b: GeoPoint): Double = GeoMath.distanceMeters(a, b)
}

/**
 * Collapse duplicate trip updates down to **one entry per trip instance**.
 *
 * Adapted from OneBusAway Android (`onebusaway-android/src/main/java/org/onebusaway/android/api/data/ArrivalDedup.kt`,
 * `collapseDuplicateTripInstances`, Apache-2.0, upstream HEAD `27c5818`, 2026-11-02).
 * OBA collapses per-stop arrival rows keyed on `(tripId, serviceDate, stopSequence)`; Metro's
 * unit is the whole-trip [TripUpdate], so the instance key here is `(tripId, startDate,
 * startTime)` — trip + service date + frequency-run start. Two updates for the same trip on
 * different service dates, or two runs of one frequency trip, are different instances and
 * survive, exactly as OBA's loop-route two-visits case does.
 *
 * A trip instance is one GTFS trip on one service day, i.e. exactly one thing a rider could
 * board. More than one [TripUpdate] for it is always a provider-side vehicle-matching artifact,
 * never two departures: the feed emits one update per vehicle it matched to the trip's block,
 * and that matching can double up in at least two observed shapes (OBA #1710, #2012):
 *
 * - **The block-id phantom (#1710).** When a trip's real-time prediction reaches the server
 *   with no assigned vehicle, the server stamps the GTFS **block id** onto it as a stand-in
 *   `vehicleId`. If the real vehicle later matches the same block, one trip instance briefly
 *   yields two updates — the real coach and the schedule-only phantom — until the phantom ages
 *   out.
 * - **Two coach ids on one block (#2012).** Some feeds assign two ordinary vehicle ids to the
 *   same block, so *neither* update's `vehicleId` is the block id and the block-id rule above
 *   can't see the duplicate.
 *
 * Which duplicate survives is decided by an explicit preference order — two exact rules and,
 * between them, one flagged inference:
 *
 * 1. **Not the block-id phantom** ([blockIdOf]) — the #1710 rule, unchanged and exact: an update
 *    whose `vehicleId` is the trip's own block id is the server's schedule-only stand-in. When
 *    the block id can't be resolved (trip absent from the static feed) no update is treated as
 *    a phantom.
 * 2. **Backed by a real AVL fix** — ⚠️ **the one soft rule here; suspect it first.** An update
 *    whose vehicle has a reported position ([hasVehiclePosition]) is taken to be the one whose
 *    coach genuinely reported, so its vehicle id is the one worth carrying downstream. Metro's
 *    [TripUpdate] carries no position of its own, so unlike OBA — where the last-known location
 *    rides on the arrival row itself — the caller supplies the position lookup from the
 *    vehicle-positions snapshot. Nothing in the payload states which update is real; this
 *    infers it from a correlation observed across a handful of live duplicate pairs (#2012),
 *    so it is the one step in this function that could simply be wrong.
 *
 *    **If you are debugging a wrong coach number, a stale/absent vehicle position, or a
 *    board row showing the wrong on-map pin state — start here.** Picking the wrong duplicate
 *    would produce exactly those symptoms and nothing else: the ETA and status come from the
 *    scheduled/predicted times, which are identical between duplicates, so a bug in *those* is
 *    not this rule's doing. Dropping the rule entirely is a safe fallback — rules 1 and 3
 *    alone are exact and still yield one update per instance.
 * 3. **Feed order** — first update wins, so the result is deterministic whatever order the
 *    feed used.
 *
 * Order is preserved, and a list with no duplicate trip instance is returned untouched — so
 * [blockIdOf] and [hasVehiclePosition] are never called on a duplicate-free poll.
 */
fun List<TripUpdate>.collapseDuplicateTripInstances(
    blockIdOf: (tripId: String) -> String?,
    hasVehiclePosition: (vehicleId: String) -> Boolean = { false },
): List<TripUpdate> {
    if (size < 2) return this
    val tripInstance = { u: TripUpdate -> Triple(u.tripKey.tripId, u.startDate, u.startTime) }
    val byInstance = withIndex().groupBy { (_, update) -> tripInstance(update) }
    // Every update is already its own instance — the overwhelmingly common case.
    if (byInstance.size == size) return this

    fun TripUpdate.isBlockIdPhantom(): Boolean {
        val vehicleId = vehicleKey?.vehicleId ?: return false
        return vehicleId == blockIdOf(tripKey.tripId)
    }

    // ⚠️ The soft rule — see preference 2 in the KDoc. Everything else in this function is
    // exact; this one infers "the coach that reported a position is the real one" and is the
    // first thing to suspect if a duplicate-prone stop shows the wrong vehicle id or position.
    fun TripUpdate.hasAvlFix(): Boolean {
        val vehicleId = vehicleKey?.vehicleId ?: return false
        return hasVehiclePosition(vehicleId)
    }
    // Lowest wins, so each key is phrased "false sorts first": not-a-phantom before phantom,
    // located before unlocated, then the earliest feed position.
    val preference = compareBy<IndexedValue<TripUpdate>>(
        { it.value.isBlockIdPhantom() },
        { !it.value.hasAvlFix() },
        { it.index },
    )
    val kept = byInstance.values.mapTo(HashSet()) { group -> group.minWith(preference).index }
    return filterIndexed { index, _ -> index in kept }
}

private const val MAX_BACKOFF_MULTIPLIER = 8
private const val FIRST_RETRY_DELAY_MS = 1_000L

/**
 * Next poll delay after [consecutiveFailures] failed polls in a row: [intervalMs] when it is 0,
 * otherwise an exponential retry doubling per failure, capped at [MAX_BACKOFF_MULTIPLIER] times
 * [intervalMs]. Pure, so it is unit-testable without coroutine machinery.
 *
 * Adapted from OneBusAway Android (`extrapolation/data/TripObservationRepository.kt`,
 * `nextPollDelayMs`, Apache-2.0, upstream HEAD `27c5818`, 2026-11-02).
 *
 * Where the retry starts depends on [rateLimited] — whether a failure since the last success was
 * an HTTP 429:
 * - **Otherwise** (a dropped connection, a 5xx) it starts at [FIRST_RETRY_DELAY_MS], below the
 *   interval: the failed poll may be a session's first, with nothing on screen yet, and a prompt
 *   retry usually lands.
 * - **Rate limited** it starts at [intervalMs] — the normal cadence once, then doubling — so a
 *   429 adds no load beyond healthy polling. A prompt retry would be refused too and may count
 *   against the quota. How long a refusal lasts is barely measured (one probe of Puget Sound's
 *   edge limiter, 2026-10-23: still refused at 10 s, clear by 20 s), so the interval is chosen
 *   to cost nothing extra, not to match a known block length.
 *
 * Metro differences, stated: the cap is `intervalMs * 8`, replacing the client's old
 * `maxBackoffMillis` (120 s) constructor parameter — at Metro's 10 s poll interval the failure
 * cap is now 80 s. The 120 s feed TTL (`FEED_TTL_SECONDS`) is unchanged.
 */
fun nextPollDelayMs(consecutiveFailures: Int, intervalMs: Long, rateLimited: Boolean = false): Long {
    if (consecutiveFailures <= 0) return intervalMs
    val cap = intervalMs * MAX_BACKOFF_MULTIPLIER
    val first = if (rateLimited) intervalMs else FIRST_RETRY_DELAY_MS
    // Bound the shift so a long outage can't overflow; the cap is reached long before 2^30 s.
    val retry = first shl (consecutiveFailures - 1).coerceAtMost(30)
    return retry.coerceAtMost(cap)
}


