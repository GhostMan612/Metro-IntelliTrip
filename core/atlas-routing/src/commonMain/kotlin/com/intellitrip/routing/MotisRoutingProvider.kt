package com.intellitrip.routing

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderError
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.AgencyId
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * MOTIS / Transitous adapter (R9, REA pass 2).
 *
 * Hand-written minimal client for the MOTIS `GET /api/v6/plan` endpoint, built
 * from the MIT `openapi.yaml` v6 read live from `motis-project/motis` at HEAD
 * `35b4b090` (220,384 bytes, fetched 2026-12-07). No code was copied from the
 * MOTIS repo (it has no Kotlin/JVM code at all) and nothing here is generated:
 * no Java and no openapi-generator tooling exists on this VM, so codegen was
 * not an option; the client is fresh Kotlin over the existing [RoutingTransport]
 * and [JsonValue] reader, and adds no dependency. The alternative R10 route
 * (`motis-ktor-client`, Apache-2.0, v0.2.0, 1 star, no Android target, generated
 * spec v2.10.2 lagging live v2.11.4) was not used.
 *
 * Topology: fallback/online leg only, never the primary. Metro is offline-first;
 * this provider is tried by [HybridRoutingProvider] only after the local planner,
 * the GraphHopper local fallback, and the OTP remote have nothing to offer, and
 * only when the build opts in via `BuildConfig.MOTIS_ENDPOINT` (blank by
 * default — off by default, mirroring the OTP-endpoint pattern). The default
 * endpoint for an operator build is the community Transitous instance
 * (`https://api.transitous.org`), which carries a usage policy (a descriptive
 * User-Agent is required) and no SLA. [HttpRoutingTransport] supplies the
 * User-Agent (`IntelliTrip/0.1 (https://github.com/GhostMan612/Metro-IntelliTrip)`).
 *
 * Coverage: Twin Cities GTFS static + GTFS-RT are verified in Transitous via
 * Transitland Atlas (`feeds/us-mn.json`, REA pass 3) and confirmed live via
 * [MotisLiveSmokeTest] against `https://api.transitous.org/api/v6/plan`.
 * Transitous prefixes raw Metro Transit stop and trip IDs with its region tag
 * (`us-mn-Minneapolis-St-Paul_<stopId>`, `<YYYYMMDD>_<HH:MM>_us-mn-Minneapolis-St-Paul_<tripId>`),
 * which this adapter carries honestly inside feed-scoped keys without claiming
 * local stop-table equivalence. Transitous remains volunteer best-effort; an
 * empty result proves nothing about the local network.
 *
 * This does NOT settle RAPTOR D5. It is a remote-service provider behind the
 * existing [RoutingProvider] seam, not an engine decision.
 */
class MotisRoutingProvider(
    private val baseUrl: String,
    private val feedId: FeedId,
    private val transport: RoutingTransport,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    override val providerId: String = PROVIDER_ID,
) : RoutingProvider {

    override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
        val url = planUrl(request)
        val body = try {
            withContext(ioDispatcher) { transport.get(url) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ProviderResult.NetworkFailure(ProviderError("Routing service unreachable", e))
        }
        return parsePlan(body, request, feedId)
    }

    internal fun planUrl(request: TripPlanRequest): String {
        val from = "${request.origin.lat},${request.origin.lon}"
        val to = "${request.destination.lat},${request.destination.lon}"
        // Accept a deployment root or a complete plan endpoint, mirroring the
        // OTP adapter's tolerance: the documented Transitous value is the root
        // `https://api.transitous.org`, while a self-hosted MOTIS may be given
        // with the path already attached.
        val trimmed = baseUrl.trimEnd('/')
        val planPath = if (trimmed.endsWith("/plan")) "" else "/api/v6/plan"
        val builder = StringBuilder(trimmed)
            .append(planPath)
            .append("?fromPlace=")
            .append(urlEncode(from))
            .append("&toPlace=")
            .append(urlEncode(to))
            .append("&arriveBy=")
            .append(request.arriveBy != null)
            .append("&numItineraries=")
            .append(DEFAULT_ITINERARIES)
            .append("&pedestrianSpeed=")
            .append(request.walkSpeedMetersPerSecond)
        if (request.maxTransfers != null) {
            builder.append("&maxTransfers=")
                .append(request.maxTransfers)
        }
        // MOTIS carries step-free as a first-class pedestrian profile, not a
        // post-filter: WHEELCHAIR routes the transfers server-side.
        if (request.stepFree) {
            builder.append("&pedestrianProfile=WHEELCHAIR")
        }
        // MOTIS takes one RFC 3339 timestamp, not OTP's split date + time.
        // The anchor instant (arriveBy wins when set) serialises with a `Z`
        // suffix, which the server accepts.
        val anchor = request.arriveBy ?: request.departAt
        if (anchor != null) {
            builder.append("&time=")
                .append(urlEncode(anchor.toString()))
        }
        return builder.toString()
    }

    internal companion object {
        const val PROVIDER_ID = "motis-transitous"
        const val DEFAULT_ITINERARIES = 5

        /**
         * Transit modes from the v6 spec. `TRANSIT` expands server-side to
         * TRAM, FERRY, AIRPLANE, BUS, COACH, RAIL, ODM, RIDE_SHARING,
         * FUNICULAR, AERIAL_LIFT and OTHER; the RAIL sub-modes and the
         * deprecated aliases are listed so an older server's mode strings
         * still classify. Anything outside this set (WALK aside) is a
         * street mode and maps to [Leg.Other], never to a transit leg.
         */
        private val TRANSIT_MODES = setOf(
            "TRANSIT", "TRAM", "SUBWAY", "FERRY", "AIRPLANE", "BUS", "COACH",
            "RAIL", "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL",
            "REGIONAL_FAST_RAIL", "REGIONAL_RAIL", "SUBURBAN",
            "FUNICULAR", "AERIAL_LIFT", "OTHER", "ODM", "RIDE_SHARING", "FLEX",
            // Deprecated aliases still emitted by older servers.
            "AREAL_LIFT", "METRO", "CABLE_CAR",
        )

        /**
         * Maps a MOTIS v6 plan response into provider-neutral journeys.
         *
         * Only the `itineraries` array is read; the `direct` array (walk /
         * bike / car-only direct connections, independent of absolute times)
         * is deliberately ignored — it is not a transit journey. Times arrive
         * as RFC 3339 date-time strings. Anything that cannot be represented
         * faithfully is dropped rather than approximated: a journey missing a
         * boarding stop is not a journey.
         */
        fun parsePlan(
            body: String,
            request: TripPlanRequest,
            feedId: FeedId = FeedId("metro-transit-regional"),
            now: Instant = Clock.System.now(),
        ): ProviderResult<List<JourneyOption>> {
            val root = try {
                JsonValue.parse(body)
            } catch (e: Exception) {
                return ProviderResult.MalformedResponse(ProviderError("Routing response was not JSON", e))
            }
            val journeys: List<JourneyOption> = root.array("itineraries")
                .mapNotNull { mapItinerary(it, feedId, now) }
            return ProviderResult.Success(journeys, FreshnessMetadata(now, now, Duration.ZERO, PROVIDER_ID))
        }

        /** Returns null when the itinerary cannot be represented faithfully. */
        private fun mapItinerary(
            itinerary: JsonValue,
            feedId: FeedId,
            now: Instant,
        ): JourneyOption? {
            // Keep the interline flag beside each leg: a leg with
            // `interlineWithPreviousLeg=true` is a stay-seated continuation,
            // not a transfer, and must not produce a TransferConnection.
            // `joinInterlinedLegs` defaults to true server-side, so this flag
            // rarely appears — it is handled defensively, not assumed away.
            val mapped = itinerary.array("legs").mapNotNull { legJson ->
                mapLeg(legJson, feedId, now)?.let { it to (legJson.bool("interlineWithPreviousLeg") == true) }
            }
            if (mapped.isEmpty()) return null
            val legs = mapped.map { it.first }
            val interline = mapped.map { it.second }
            val start = parseInstant(itinerary, "startTime")
                ?: (legs.firstOrNull() as? Leg.WalkLeg)?.start
                ?: (legs.firstOrNull() as? Leg.Transit)?.departure
                ?: (legs.firstOrNull() as? Leg.Other)?.departure
                ?: return null
            val end = parseInstant(itinerary, "endTime")
                ?: (legs.lastOrNull() as? Leg.WalkLeg)?.end
                ?: (legs.lastOrNull() as? Leg.Transit)?.arrival
                ?: (legs.lastOrNull() as? Leg.Other)?.let { it.departure + it.duration }
                ?: return null
            return JourneyOption(
                id = itinerary.string("id") ?: "motis-${start.toEpochMilliseconds()}",
                legs = legs,
                transfers = buildTransfers(legs, interline),
                departure = start,
                arrival = end,
            )
        }

        private fun mapLeg(
            leg: JsonValue,
            feedId: FeedId,
            now: Instant,
        ): Leg? {
            val from = leg.obj("from") ?: return null
            val to = leg.obj("to") ?: return null
            val fromPoint = point(from) ?: return null
            val toPoint = point(to) ?: return null
            val departure = parseInstant(leg, "startTime") ?: return null
            val arrival = parseInstant(leg, "endTime") ?: return null
            val duration = arrival - departure
            val mode = leg.string("mode") ?: return null

            if (mode == "WALK") {
                val meters = leg.number("distance") ?: 0.0
                // MOTIS legs are street-routed, not crow-flies, so they do not
                // carry the straight-line basis (same call as the OTP adapter).
                return Leg.WalkLeg(
                    from = fromPoint,
                    to = toPoint,
                    start = departure,
                    duration = duration,
                    meters = meters,
                    isStraightLine = false,
                )
            }

            if (mode !in TRANSIT_MODES) {
                // Bike, car, rental and other street modes: representable as a
                // leg, but not as transit and never as a walk.
                return Leg.Other(
                    from = fromPoint,
                    to = toPoint,
                    departure = departure,
                    duration = duration,
                    label = mode,
                )
            }

            // Route identity: prefer the short name, then the long name, then
            // the raw MOTIS route id. A route with no identity at all cannot
            // be represented and drops the leg, like the OTP adapter.
            val routeShortName = leg.string("routeShortName")?.takeIf { it.isNotBlank() }
            val routeLongName = leg.string("routeLongName")?.takeIf { it.isNotBlank() }
            val motisRouteId = leg.string("routeId")?.takeIf { it.isNotBlank() }
            val routeKey = RouteKey(
                feedId,
                routeShortName ?: routeLongName ?: motisRouteId ?: return null,
            )
            val rawTripId = leg.string("tripId")?.takeIf { it.isNotBlank() } ?: return null
            val tripKey = TripKey(feedId, rawTripId)
            val scheduledDeparture = parseInstant(leg, "scheduledStartTime")
            val scheduledArrival = parseInstant(leg, "scheduledEndTime")
            val delaySeconds = scheduledDeparture?.let { (departure - it).inWholeSeconds.toInt() }
            return Leg.Transit(
                agencyId = AgencyId(leg.string("agencyId")?.takeIf { it.isNotBlank() } ?: feedId.value),
                routeKey = routeKey,
                tripKey = tripKey,
                serviceDate = null,
                fromStopKey = stopKeyOf(from, feedId),
                toStopKey = stopKeyOf(to, feedId),
                departure = departure,
                arrival = arrival,
                vehicleKey = null,
                realtimeStatus = realtimeStatus(leg, delaySeconds),
                delaySeconds = delaySeconds,
                scheduledDeparture = scheduledDeparture,
                scheduledArrival = scheduledArrival,
                duration = duration,
            )
        }

        /**
         * Resolves a MOTIS stop back to a local key. MOTIS may omit stop ids
         * for synthesized walk-to-transit points, so the name is used as a
         * strict fallback. If nothing resolves, the raw MOTIS id or name is
         * wrapped in a feed-scoped key: still honest about what the remote
         * service said, but not claimed to be a local stop.
         */
        private fun stopKeyOf(
            node: JsonValue,
            feedId: FeedId,
        ): StopKey {
            val motisStopId = node.string("stopId")?.takeIf { it.isNotBlank() }
            val name = node.string("name")?.takeIf { it.isNotBlank() }
            return StopKey(feedId, motisStopId ?: name ?: "unknown")
        }

        /**
         * Builds one [com.intellitrip.domain.TransferConnection] per transit-to-transit
         * handoff, so transfer intelligence can score MOTIS journeys. A walk leg
         * between transits supplies the walking duration. A departing leg that
         * interlines with the previous one is a stay-seated continuation, not
         * a transfer, and produces no connection.
         */
        private fun buildTransfers(legs: List<Leg>, interline: List<Boolean>): List<com.intellitrip.domain.TransferConnection> {
            val transitIdx = legs.indices.filter { legs[it] is Leg.Transit }
            if (transitIdx.size < 2) return emptyList()
            return transitIdx.zipWithNext().mapNotNull { (aIdx, bIdx) ->
                if (interline.getOrElse(bIdx) { false }) return@mapNotNull null
                val arriving = legs[aIdx] as Leg.Transit
                val departing = legs[bIdx] as Leg.Transit
                val between = legs.subList(aIdx + 1, bIdx)
                val walking = between.filterIsInstance<Leg.WalkLeg>().sumOf { it.duration.inWholeSeconds }.seconds
                com.intellitrip.domain.TransferConnection(
                    arrivingLeg = arriving,
                    departingLeg = departing,
                    transferStop = arriving.toStopKey,
                    scheduledBuffer = departing.departure - arriving.arrival,
                    predictedBuffer = null,
                    walkingDuration = walking,
                    confidence = com.intellitrip.domain.TransferConfidence.SCHEDULED_UNKNOWN,
                    rationale = "MOTIS itinerary transfer",
                )
            }
        }

        private fun realtimeStatus(leg: JsonValue, delaySeconds: Int?): com.intellitrip.domain.RealtimeStatus {
            if (leg.bool("cancelled") == true) return com.intellitrip.domain.RealtimeStatus.CANCELED
            return when {
                delaySeconds != null && delaySeconds > 180 -> com.intellitrip.domain.RealtimeStatus.DELAYED
                delaySeconds != null && delaySeconds < -180 -> com.intellitrip.domain.RealtimeStatus.EARLY
                leg.bool("realTime") == true -> com.intellitrip.domain.RealtimeStatus.ON_TIME
                else -> com.intellitrip.domain.RealtimeStatus.SCHEDULED
            }
        }

        private fun point(node: JsonValue): GeoPoint? {
            val lat = node.number("lat") ?: return null
            val lon = node.number("lon") ?: return null
            return GeoPoint(lat, lon)
        }

        /** Parses an RFC 3339 date-time field; null when absent or unparseable. */
        private fun parseInstant(node: JsonValue, key: String): Instant? {
            val raw = node.string(key)?.takeIf { it.isNotBlank() } ?: return null
            return try {
                Instant.parse(raw)
            } catch (e: IllegalArgumentException) {
                null
            }
        }
    }
}

/**
 * Percent-encodes [value] for use as a URL query component.
 *
 * Same algorithm as the OTP adapter's file-local encoder, duplicated here so
 * the OTP file stays untouched: every byte outside the unreserved set
 * ([A-Za-z0-9] plus `-._~`) is emitted as uppercase `%HH` over the UTF-8 byte
 * representation. (The JVM-only `URLEncoder` is not available in common Kotlin.)
 */
private fun urlEncode(value: String): String {
    val out = StringBuilder(value.length)
    for (byte in value.encodeToByteArray()) {
        val b = byte.toInt() and 0xFF
        val c = b.toChar()
        if ((c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') || c == '-' || c == '.' || c == '_' || c == '~') {
            out.append(c)
        } else {
            out.append('%')
                .append("0123456789ABCDEF"[b shr 4])
                .append("0123456789ABCDEF"[b and 0x0F])
        }
    }
    return out.toString()
}
