package com.intellitrip.gtfsrt

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderError
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.AlertEffect
import com.intellitrip.domain.AlertSeverity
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
                severity = alertSeverity(alert.severityLevelNumber),
                affectedRoutes = alert.informedEntities.mapNotNull { selector ->
                    selector.routeId.takeIf { it.isNotBlank() }?.let { RouteKey(feedId, it) }
                }.toSet(),
                affectedStops = alert.informedEntities.mapNotNull { selector ->
                    selector.stopId.takeIf { it.isNotBlank() }?.let { StopKey(feedId, it) }
                }.toSet(),
                affectsAgency = null,
                effect = alertEffect(alert.effectNumber),
            )
        }

    private fun vehicleType(routeType: Int?): VehicleType = when (routeType) {
        0, 3, 11, 12 -> VehicleType.RAIL
        4 -> VehicleType.FERRY
        else -> VehicleType.BUS
    }

    private fun alertSeverity(value: Int?): AlertSeverity = when (value) {
        SEVERITY_SEVERE -> AlertSeverity.SEVERE
        SEVERITY_WARNING -> AlertSeverity.WARNING
        else -> AlertSeverity.INFO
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

    private companion object {
        // GTFS-Realtime Alert.SeverityLevel: UNKNOWN_SEVERITY=1, INFO=2,
        // WARNING=3, SEVERE=4. The generated bindings use this numbering.
        const val SEVERITY_SEVERE = 4
        const val SEVERITY_WARNING = 3
    }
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
    private val maxBackoffMillis: Long = 120_000,
    private val clock: () -> Instant = { Clock.System.now() },
    // `Dispatchers.IO` is JVM-only (unresolved on wasmJs); Default is the
    // portable choice. Fetch+decode are short and bounded, so the CPU pool
    // is acceptable (an expect/actual IO dispatcher is a later refinement).
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Defaults to the platform decoder (JVM: Java protobuf; wasmJs: stub). */
    private val decoder: FeedDecoder = platformFeedDecoder(),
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
            var backoff = pollIntervalMillis
            while (currentCoroutineContext().isActive) {
                val fetchedAt = clock()
                val result: ProviderResult<T> = try {
                    // acquisition and parsing run off the caller's thread so callers
                    // may collect from the main dispatcher without blocking it.
                    withContext(ioDispatcher) {
                        val storedEtag = conditionalLock.withLock { etagsByUrl[url] }
                        val outcome = try {
                            fetcher.fetchConditional(url, storedEtag)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            throw FetchFailure(e)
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
                delay(if (failed) backoff else pollIntervalMillis)
                if (failed) backoff = (backoff * 2).coerceAtMost(maxBackoffMillis)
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


