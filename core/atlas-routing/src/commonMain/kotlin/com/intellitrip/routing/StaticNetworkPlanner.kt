package com.intellitrip.routing

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.Agency
import com.intellitrip.domain.AgencyId
import com.intellitrip.domain.Calendar
import com.intellitrip.domain.CalendarDate
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.Level
import com.intellitrip.domain.Pathway
import com.intellitrip.domain.interpolateStopTimes
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceCalendar
import com.intellitrip.domain.StopTimeRelationship
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.Transfer
import com.intellitrip.domain.TransferConfidence
import com.intellitrip.domain.TransferConnection
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.domain.TripUpdate
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Supplies a trip's ordered stop times; backed by memory or by the disk index. */
/**
 * Supplies a trip's ordered stop times; backed by memory or by the disk index.
 * Sources that can answer "which trips serve this stop" should override
 * [tripsServing] so a planner can skip irrelevant trips.
 */
interface StopTimeSource {
    fun stopTimesFor(trip: TripKey): List<StopTime>
    fun tripsServing(stop: StopKey): Set<TripKey> = emptySet()

    companion object {
        fun of(stopTimes: List<StopTime>): StopTimeSource =
            indexed(
                stopTimes.groupBy { it.tripKey }
                    .mapValues { (_, rows) -> rows.sortedBy { it.stopSequence } },
                stopTimes.groupBy { it.stopKey }
                    .mapValues { (_, rows) -> rows.map { it.tripKey }.toSet() },
            )

        fun indexed(
            stopTimesByTrip: Map<TripKey, List<StopTime>>,
            tripsByStop: Map<StopKey, Set<TripKey>>,
        ): StopTimeSource = IndexedStopTimeSource(stopTimesByTrip, tripsByStop)
    }
}

/** In-memory source that can also answer "which trips serve this stop". */
class IndexedStopTimeSource(
    private val byTrip: Map<TripKey, List<StopTime>>,
    private val byStop: Map<StopKey, Set<TripKey>>,
) : StopTimeSource {
    override fun stopTimesFor(trip: TripKey): List<StopTime> = byTrip[trip].orEmpty()
    override fun tripsServing(stop: StopKey): Set<TripKey> = byStop[stop].orEmpty()
}

/** The static network a planner searches: routes, stops, trips and stop times. */
class RoutingNetwork(
    val feedId: FeedId,
    val metadata: FeedMetadata,
    val routes: List<Route>,
    val stops: List<Stop>,
    val trips: List<Trip>,
    stopTimes: List<StopTime> = emptyList(),
    private val stopTimeSource: StopTimeSource? = null,
    val transfers: List<Transfer> = emptyList(),
    val activeServiceDates: Set<LocalDate> = emptySet(),
    val calendars: List<Calendar> = emptyList(),
    val calendarDates: List<CalendarDate> = emptyList(),
    val agencies: List<Agency> = emptyList(),
    val frequencies: List<Frequency> = emptyList(),
    /**
     * `pathways.txt` rows (audit M12 / Plan L): station-internal
     * links. Empty when the feed ships none — and a transfer with no
     * pathway data is never refused for it (unknown is not a ban).
     */
    val pathways: List<Pathway> = emptyList(),
    /** `levels.txt` rows: the named floors pathway endpoints sit on. */
    val levels: List<Level> = emptyList(),
) {
    val stopsByKey: Map<StopKey, Stop> = stops.associateBy { it.key }
    val tripsByKey: Map<TripKey, Trip> = trips.associateBy { it.key }
    val routesByKey: Map<RouteKey, Route> = routes.associateBy { it.key }
    val frequenciesByTrip: Map<TripKey, List<Frequency>> =
        frequencies.groupBy { it.tripKey }

    /** Transfers leaving each stop. Indexed because the transfer search is a hot path. */
    val transfersByFromStop: Map<StopKey, List<Transfer>> by lazy {
        transfers.groupBy { it.fromStopKey }
    }

    /**
     * Pathways by directed stop pair. A bidirectional pathway is
     * indexed both ways, so the step-free gate sees the link
     * whichever direction the rider traverses it.
     */
    val pathwaysByPair: Map<Pair<StopKey, StopKey>, List<Pathway>> by lazy {
        val map = HashMap<Pair<StopKey, StopKey>, MutableList<Pathway>>()
        pathways.forEach { pathway ->
            map.getOrPut(pathway.fromStopKey to pathway.toStopKey) { mutableListOf() } += pathway
            if (pathway.isBidirectional) {
                map.getOrPut(pathway.toStopKey to pathway.fromStopKey) { mutableListOf() } += pathway
            }
        }
        map
    }

    /** Platforms grouped by parent station, for same-complex transfers. */
    val stopsByParentStation: Map<StopKey, List<Stop>> by lazy {
        stops.filter { it.parentStation != null }.groupBy { it.parentStation!! }
    }

    /** Stop times stay ordered so boarding/alighting sequences are stable. */
    val stopTimesByTrip: Map<TripKey, List<StopTime>> by lazy {
        if (stopTimeSource != null) {
            emptyMap()
        } else {
            stopTimes.groupBy { it.tripKey }.mapValues { (_, values) -> values.sortedBy { it.stopSequence } }
        }
    }

    // In-memory reverse index, used only when no source supplies one. Without it the
    // planner would consider every trip in the system for every nearby origin stop.
    private val inMemoryTripsByStop: Map<StopKey, Set<TripKey>> by lazy {
        if (stopTimeSource != null) emptyMap() else stopTimes.groupBy { it.stopKey }
            .mapValues { (_, rows) -> rows.mapTo(LinkedHashSet(rows.size)) { it.tripKey } }
    }

    /** Reads a trip's stop times from the disk index when configured. */
    fun stopTimesFor(trip: TripKey): List<StopTime> =
        stopTimeSource?.stopTimesFor(trip)
            ?: stopTimesByTrip[trip]
            ?: emptyList()

    /**
     * Trips that can be boarded at a stop. Uses the stop-time source's reverse
     * index when available so a large feed is not scanned trip by trip.
     */
    fun tripsServing(stop: StopKey): List<Trip> {
        val keys = stopTimeSource?.tripsServing(stop)
            ?: inMemoryTripsByStop[stop]
            ?: return trips
        return keys.mapNotNull { tripsByKey[it] }
    }

    /** Zone of the first agency that declares one, for service-date conversion. */
    fun agencyZone(fallback: TimeZone = TimeZone.of("America/Chicago")): TimeZone =
        agencies.firstOrNull { it.timezone != null }?.timezone ?: fallback

    /** Delegates to [ServiceCalendar] — the planner and board share one implementation. */
    fun isActive(serviceKey: ServiceKey, date: LocalDate): Boolean =
        ServiceCalendar(calendars, calendarDates, activeServiceDates).isActive(serviceKey, date)

    fun servicesOn(date: LocalDate): Set<ServiceKey> =
        ServiceCalendar(calendars, calendarDates, activeServiceDates)
            .servicesOn(date, trips.mapTo(mutableSetOf()) { it.serviceKey })
}

/**
 * Provider-neutral planner over the static network.
 *
 * Builds walking legs, transit legs and transfer connections from GTFS data.
 * Service-day-relative times are converted to instants using the agency
 * timezone and the service date. Realtime updates are applied as an annotation
 * layer; they never change the underlying schedule.
 */
class StaticNetworkPlanner(
    private val network: RoutingNetwork,
    private val agencyZone: TimeZone = TimeZone.of("America/Chicago"),
    private val maxJourneys: Int = 5,
    /**
     * How far ahead departures are considered. Journeys leaving hours later are not
     * useful next-departure results and expanding them is what made planning crawl.
     */
    private val departureWindowMinutes: Long = 180,
    /** Upper bound on boardings expanded into journeys, applied after the time filter. */
    private val maxCandidates: Int = 400,
    /**
     * Nearest stops considered at each end of the journey. Bounds how many trips
     * enter the search.
     *
     * Measured against the real Metro Transit feed (Minneapolis to St Paul), the
     * cap makes almost no difference to results because `maxCandidates` and the
     * departure window already bound the work:
     *
     * ```
     * cap=8   2.6s   5 journeys      cap=30   5.0s   5 journeys
     * cap=12  2.2s   5 journeys      cap=60   9.2s   5 journeys
     * cap=20  3.3s   5 journeys      cap=120 28.7s   5 journeys
     * ```
     *
     * The default favours latency; raising it costs seconds and buys nothing here.
     */
    private val maxStopsPerEnd: Int = 12,
    override val providerId: String = "static-network",
    /**
     * Called with a human-readable reason whenever a boarding or a leg is
     * skipped because no usable time remains after Plan E Stage B
     * interpolation (leading/trailing/backwards gaps stay null). The
     * planner is KMP common code with no logging framework,
     * so the reason is delivered here: the app wires it to logcat, and
     * tests collect it. Null by default — no behaviour change for callers
     * that do not care why a trip was skipped.
     */
    private val onNullTimeSkip: ((String) -> Unit)? = null,
) : RoutingProvider {

    /** Feed truth wins: the network's agency timezone overrides the default. */
    private val effectiveZone: TimeZone get() = network.agencyZone(agencyZone)

    override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
        val callerContext = coroutineContext
        callerContext.ensureActive()
        return planWithRealtime(request, emptyList(), callerContext::ensureActive)
    }

    fun planWithRealtime(
        request: TripPlanRequest,
        updates: List<TripUpdate>,
    ): ProviderResult<List<JourneyOption>> = planWithRealtime(request, updates) {}

    /**
     * Plans a journey using static schedules plus optional [updates], polling
     * [checkCancelled] at cooperative checkpoints across stop scanning, candidate
     * expansion, and transfer searches.
     */
    fun planWithRealtime(
        request: TripPlanRequest,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): ProviderResult<List<JourneyOption>> {
        checkCancelled()
        val earliest = request.departAt ?: Clock.System.now() + 60.seconds

        val originStops = nearestStops(request.origin, request.maxWalkMeters, maxStopsPerEnd, checkCancelled)
        val destinationStops = nearestStops(request.destination, request.maxWalkMeters, maxStopsPerEnd, checkCancelled)
        if (originStops.isEmpty() || destinationStops.isEmpty()) {
            val missing = buildList {
                add("stops-within-walk-limit")
                if (originStops.isEmpty()) add("no-origin-stops-within-walk-limit")
                if (destinationStops.isEmpty()) add("no-destination-stops-within-walk-limit")
            }
            return ProviderResult.PartialResult(
                data = emptyList(),
                missing = missing,
                freshness = freshness(),
            )
        }

        checkCancelled()
        // Audit M2 / Plan B: a GTFS service day runs past midnight, so a
        // rider planning after midnight is still riding yesterday's service
        // day. The board already queries the surrounding days
        // (DepartureBoard.resolveServiceTime); the planner only ever asked
        // for departAt's own date, so a Friday 25:15 bus planned at
        // Saturday 01:15 returned nothing while the board showed it.
        // Run the search once per candidate service date and merge: each
        // run's first leg carries that run's service date, which is a
        // service date the leg's trip is active on, and an onward leg may
        // carry the *next* service date (a Friday-service first leg
        // connecting to a Saturday-service second leg — see
        // [earliestConnection]). The same physical departure reached from
        // two dates (e.g. a frequency run at 26:00 Friday-service and
        // 02:00 Saturday-service) collapses to one journey.
        val options = candidateServiceDates(earliest.toLocalDateTime(effectiveZone).date)
            .flatMap { serviceDate ->
                buildOptions(
                    request,
                    originStops,
                    destinationStops,
                    serviceDate,
                    earliest,
                    earliest + (departureWindowMinutes * 60).seconds,
                    updates,
                    checkCancelled,
                )
            }
            .distinctBy { physicalJourneyKey(it) }
        checkCancelled()
        val sorted = options.sortedBy { it.arrival }
        val arriveBy = request.arriveBy
        if (arriveBy != null) {
            val feasible = sorted.filter { it.arrival <= arriveBy }
            if (feasible.isEmpty() && sorted.isNotEmpty()) {
                return ProviderResult.PartialResult(
                    data = emptyList(),
                    missing = listOf("arrive-by-unachievable"),
                    freshness = freshness(),
                )
            }
            return ProviderResult.Success(selectParetoOptimal(feasible, maxJourneys), freshness())
        }
        return ProviderResult.Success(selectParetoOptimal(sorted, maxJourneys), freshness())
    }

    private fun freshness(): FreshnessMetadata = FreshnessMetadata(
        sourceTimestamp = network.metadata.fetchedAt,
        fetchedAt = Clock.System.now(),
        age = (Clock.System.now() - network.metadata.fetchedAt).let { if (it.isNegative()) Duration.ZERO else it },
        providerId = providerId,
    )

    /**
     * Service dates that can produce a boardable departure for a plan
     * departing on [departAtDate] (audit M2 / Plan B, follow-ups).
     *
     * Yesterday's service day is a real candidate: GTFS times run past
     * 24:00, so a Friday 25:15 departure happens on Saturday 01:15.
     * The +1 side is real too: a rider planning late in the evening
     * boards a just-past-midnight departure on the *next* service day
     * (a Saturday-service 00:15 bus planned at Friday 23:30). The
     * board's rule is -1..+1 (DepartureBoard.resolveServiceTime); the
     * planner now mirrors the whole rule.
     *
     * Dates are ordered earliest first. The same physical departure
     * reached from two service dates collapses in [physicalJourneyKey],
     * and on a tie the survivor keeps the earliest service date — the
     * date the board binds the overnight occurrence to.
     */
    private fun candidateServiceDates(departAtDate: LocalDate): List<LocalDate> =
        listOf(
            departAtDate.minus(1, DateTimeUnit.DAY),
            departAtDate,
            departAtDate.plus(1, DateTimeUnit.DAY),
        )

    /**
     * Physical identity of a journey: everything that makes two journeys
     * the same bus at the same time, except the service date.
     *
     * The same physical departure can be reached from two service dates
     * (a frequency run at 26:00 Friday-service and 02:00 Saturday-service
     * is one bus at Saturday 02:00), so the service date is nulled out of
     * transit legs before comparing. Walk legs are fully determined by
     * the transit legs and the request, so the leg list is the whole key.
     * Yesterday's run is searched first, so on a tie the surviving
     * journey keeps yesterday's service date — the date the board binds
     * the overnight occurrence to. With the +1 side mirrored the same
     * rule extends: dates are searched earliest first, so the survivor
     * keeps the earliest service date of any run that reaches the
     * departure.
     */
    private fun physicalJourneyKey(journey: JourneyOption): List<Leg> =
        journey.legs.map { leg ->
            if (leg is Leg.Transit) leg.copy(serviceDate = null) else leg
        }

    private fun buildOptions(
        request: TripPlanRequest,
        originStops: List<Stoped>,
        destinationStops: List<Stoped>,
        serviceDate: LocalDate,
        earliest: Instant,
        horizonEnd: Instant,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): List<JourneyOption> {
        checkCancelled()
        val destinationKeys = destinationStops.map { it.stop.key }.toSet()
        val options = mutableListOf<JourneyOption>()
        val maxTransfers = request.maxTransfers ?: 1
        val context = SearchContext(serviceDate, destinationKeys, checkCancelled)

        // Candidate boardings, gathered across all origin stops and ordered by
        // departure so the search can stop once it has seen enough.
        //
        // A rider walks to one stop, so the access walk and the boarding stop
        // must be the same place. Downstream stops on the same trip are *not*
        // interchangeable: boarding there would need a different walk that the
        // journey never accounts for.
        val candidates = ArrayList<Candidate>()
        for (origin in originStops) {
            checkCancelled()
            // Audit M12 / Plan L: in step-free mode a stop the feed
            // marks unboardable for wheelchairs (wheelchair_boarding
            // == 2) boards nothing — the rider walks on to the next
            // stop instead of being offered a bus they cannot board.
            if (!stepFreeAllowsStop(origin.stop.key, request)) continue
            for (trip in context.tripsAt(origin.stop.key)) {
                checkCancelled()
                if (!stepFreeAllowsTrip(trip, request)) continue
                if (!context.isServiceActive(trip.serviceKey)) continue
                val times = context.interpolatedTimes(trip.key)
                if (times.isEmpty()) continue
                val boardIndex = times.indexOfFirst { it.stopKey == origin.stop.key }
                if (boardIndex < 0) continue
                if (!allowsBoarding(times[boardIndex])) continue

                // Frequency trips repeat at headway intervals; expand each
                // repetition as its own candidate (bounded, window-filtered).
                for ((board, shiftedTimes) in expandedRuns(trip.key, times, boardIndex, checkCancelled)) {
                    checkCancelled()
                    // Plan E Stage B: [times] already passed through the
                    // shared interpolator, so this departure may be an
                    // interpolated estimate shared with the departure
                    // board. Only a still-null departure (leading gap, or
                    // a backwards anchor span) is skipped — with a reason,
                    // never silently.
                    val boardInstant = board.departureTime?.instantOn(serviceDate, effectiveZone)
                    if (boardInstant == null) {
                        onNullTimeSkip?.invoke(
                            "skipped boarding with no departure time: " +
                                "trip=${trip.key.tripId} stop=${board.stopKey.stopId} " +
                                "serviceDate=$serviceDate " +
                                "(arrivalTime=${board.arrivalTime?.toString() ?: "null"})",
                        )
                        continue
                    }
                    if (boardInstant < earliest) continue
                    if (boardInstant > horizonEnd) continue
                    candidates += Candidate(origin, boardIndex, board, shiftedTimes)
                }
            }
        }

        // Earliest departures first, then take only as many as we are prepared to
        // expand. Two-transfer search branches quadratically across intermediate
        // stops, so its candidate pool is bounded tighter than single-transfer.
        val candidateLimit = if (maxTransfers >= 2) {
            minOf(maxCandidates, MAX_TWO_TRANSFER_CANDIDATES)
        } else {
            maxCandidates
        }
        val chosen = candidates
            .sortedBy { it.board.departureTime?.instantOn(serviceDate, effectiveZone) }
            .take(candidateLimit)

        // A first leg may alight anywhere the agency allows, not only inside
        // the destination walk area: a transfer station is usually not near
        // the destination at all.
        //
        // Before paying for a timed connection search, require that some trip
        // at the alighting stop can actually get the rider closer: reach the
        // destination (one transfer) or reach a stop that can (two transfers).
        // This is an existence check, not a timetable check; the search below
        // still enforces times and restrictions.
        // Top-N cutoff: once enough journeys are known, a later alighting stop
        // (which arrives no earlier) cannot improve the result set. This keeps
        // the transfer scan from re-searching the whole route after the answer
        // is already on the table.
        fun journeyCutoff(): Instant? {
            if (options.size < maxJourneys) return null
            val arrivals = options.map { it.arrival }.sorted()
            return arrivals[maxJourneys - 1]
        }

        val arriveBy = request.arriveBy
        for (candidate in chosen) {
            checkCancelled()
            val origin = candidate.origin
            val board = candidate.board
            val boardInstant = board.departureTime?.instantOn(serviceDate, effectiveZone)
            // Once departures pass arriveBy and at least one option is recorded
            // (either feasible or proof of arrive-by-unachievable), later departures
            // can never arrive in time.
            if (arriveBy != null && boardInstant != null && boardInstant >= arriveBy && options.isNotEmpty()) {
                break
            }
            val times = candidate.times
            val firstAlightIndex = candidate.boardIndex + 1
            val routeKey = network.tripsByKey[board.tripKey]?.routeKey
            val lastStopKey = times.lastOrNull()?.stopKey

            // Direct: the first downstream stop inside the destination area
            // that permits alighting.
            val directIndex = (firstAlightIndex until times.size).firstOrNull { index ->
                checkCancelled()
                times[index].stopKey in destinationKeys && allowsAlighting(times[index]) &&
                    stepFreeAllowsStop(times[index].stopKey, request)
            }
            if (directIndex != null) {
                val direct = directJourney(
                    request, origin, board, times[directIndex], destinationStops, serviceDate, updates,
                )
                if (direct != null) options += direct
            }

            if (maxTransfers < 1) continue
            val cutoff = journeyCutoff()
            val visitedTransferStops = HashSet<StopKey>()
            for (index in firstAlightIndex until times.size) {
                checkCancelled()
                val alight = times[index]
                if (!allowsAlighting(alight)) continue
                // Audit M12 / Plan L: a step-free transfer never
                // alights at a stop the feed marks unboardable.
                if (!stepFreeAllowsStop(alight.stopKey, request)) continue
                // A stop inside the destination area can still be a transfer
                // point (downtown platforms are both); the direct journey and
                // the onward search are alternatives, not substitutes.
                // Loop routes revisit stops; one connection attempt per stop.
                if (!visitedTransferStops.add(alight.stopKey)) continue

                val alightArrival = alight.arrivalTime?.instantOn(serviceDate, effectiveZone)
                val loopCutoff = minInstant(cutoff, if (options.isNotEmpty()) arriveBy else null)
                if (loopCutoff != null && alightArrival != null && alightArrival >= loopCutoff) break

                val reachesDestination = context.destinationServiceAt(alight.stopKey)
                val reachesAnotherTransfer = maxTransfers >= 2 &&
                    (arriveBy == null || alightArrival == null || alightArrival < arriveBy) &&
                    context.transferServiceAt(
                        alight.stopKey,
                        excludingRoute = routeKey,
                        // A trip that ends here needs another trip of its own
                        // route to continue; that is a real transfer.
                        allowSameRoute = alight.stopKey == lastStopKey,
                    )
                if (!reachesDestination && !reachesAnotherTransfer) continue

                if (reachesAnotherTransfer) {
                    val onward2 = doubleOnwardJourney(
                        request,
                        origin,
                        board,
                        alight,
                        destinationStops,
                        serviceDate,
                        updates,
                        context,
                        cutoff,
                        checkCancelled,
                    )
                    if (onward2 != null) options += onward2
                }
                if (reachesDestination) {
                    val onward = onwardJourney(
                        request,
                        origin,
                        board,
                        alight,
                        destinationStops,
                        serviceDate,
                        updates,
                        context,
                        checkCancelled,
                    )
                    if (onward != null) options += onward
                }
            }
        }
        return options
    }

    /** A boarding opportunity discovered while scanning candidate trips. */
    private class Candidate(
        val origin: Stoped,
        val boardIndex: Int,
        val board: StopTime,
        /** The trip's times for the run this boarding belongs to. */
        val times: List<StopTime>,
    )

    /**
     * One onward connection found by [earliestConnection]: the trip, its
     * boarding stop time and shifted run times, the walking time to reach
     * it — and the service date the onward leg runs on, which may be the
     * next service date after the arriving leg's (cross-date transfer,
     * audit M2 follow-up). Callers build the onward leg against this
     * date, never the run's date.
     */
    private data class ConnectionResult(
        val trip: Trip,
        val board: StopTime,
        val walkingDuration: Duration,
        val times: List<StopTime>,
        val serviceDate: LocalDate,
    )

    /** Memo key for route-aware transfer pruning. */
    private data class TransferServiceKey(
        val stop: StopKey,
        val excludingRoute: RouteKey?,
        val allowSameRoute: Boolean,
    )

    /**
     * Per-plan reachability caches.
     *
     * A stop is worth a timed connection search only if some trip there can
     * reach the destination (one transfer) or reach a stop that can (two
     * transfers). These checks deliberately ignore the timetable: they are
     * necessary conditions used to prune, never a substitute for the search.
     *
     * The sets come from reverse indexes at the destination stops, not from a
     * scan of every trip in the feed. Scanning the feed per plan cost several
     * seconds of stop-time parsing on the real Metro Transit data.
     */
    private inner class SearchContext(
        val serviceDate: LocalDate,
        val destinationKeys: Set<StopKey>,
        val checkCancelled: () -> Unit,
    ) {
        private val serviceCalendar = ServiceCalendar(
            network.calendars,
            network.calendarDates,
            network.activeServiceDates,
        )
        private val activeServiceMemo = HashMap<Pair<ServiceKey, LocalDate>, Boolean>()
        private val tripsAtMemo = HashMap<StopKey, List<Trip>>()
        private val interpolatedTimesMemo = HashMap<TripKey, List<com.intellitrip.domain.StopTime>>()
        private val destinationServiceMemo = HashMap<StopKey, Boolean>()
        private val transferServiceMemo = HashMap<TransferServiceKey, Boolean>()

        /** Memoized service-calendar check for [serviceDate]. */
        fun isServiceActive(serviceKey: ServiceKey, serviceDate: LocalDate = this.serviceDate): Boolean =
            activeServiceMemo.getOrPut(serviceKey to serviceDate) {
                serviceCalendar.isActive(serviceKey, serviceDate)
            }

        /**
         * Trips that have a downstream destination stop allowing alighting,
         * on any service date. Service activity is deliberately NOT
         * filtered here: an onward leg may run on the next service date
         * (cross-date transfer, audit M2 follow-up), so a trip active only
         * tomorrow must still admit the timed search — the timed search in
         * [earliestConnection] enforces the exact service date per leg.
         * This stays a necessary condition only: widening it admits more
         * timed searches, never a journey the search would not have built.
         */
        private val destinationTrips: Set<TripKey> by lazy {
            val result = HashSet<TripKey>()
            for (stop in destinationKeys) {
                checkCancelled()
                for (trip in tripsAt(stop)) {
                    checkCancelled()
                    if (trip.key in result) continue
                    if (network.stopTimesFor(trip.key).any { row ->
                            row.stopKey in destinationKeys && allowsAlighting(row)
                        }
                    ) {
                        result += trip.key
                    }
                }
            }
            result
        }

        /**
         * Stops served by a destination-reaching trip: anywhere a second leg
         * could hand the rider to a third leg that finishes the journey.
         */
        private val transferHubStops: Set<StopKey> by lazy {
            val result = HashSet<StopKey>()
            for (trip in destinationTrips) {
                checkCancelled()
                for (row in network.stopTimesFor(trip)) result += row.stopKey
            }
            result
        }

        /**
         * Trips that pass through a transfer hub. A superset of "reaches a hub
         * after boarding", which is all pruning needs and far cheaper: it is
         * built from the reverse stop index without reading stop times.
         * Service activity is not filtered here either, for the same
         * cross-date reason as [destinationTrips]: the timed search is the
         * authority on which service date a leg runs on.
         */
        private val transferTrips: Set<TripKey> by lazy {
            val result = HashSet<TripKey>()
            for (stop in transferHubStops) {
                checkCancelled()
                for (trip in tripsAt(stop)) {
                    checkCancelled()
                    result += trip.key
                }
            }
            result
        }

        /** Trips serving a stop; memoized because the search asks repeatedly. */
        fun tripsAt(stop: StopKey): List<Trip> {
            checkCancelled()
            return tripsAtMemo.getOrPut(stop) { network.tripsServing(stop) }
        }

        /**
         * Stop times for [tripKey] with interior nulls interpolated by the
         * shared Plan E Stage B engine (atlas-domain), memoized per plan.
         * The departure board runs the same engine over the same rows, so
         * boarding and alighting times agree by construction. Rows the
         * engine leaves null (leading/trailing/backwards gaps) stay null
         * and are skipped with a reason at the call sites.
         */
        fun interpolatedTimes(tripKey: TripKey): List<com.intellitrip.domain.StopTime> =
            interpolatedTimesMemo.getOrPut(tripKey) {
                checkCancelled()
                interpolateStopTimes(network.stopTimesFor(tripKey)) { stopKey ->
                    network.stopsByKey[stopKey]?.location
                }.stopTimes
            }

        /** True when some trip serving [stop] can reach the destination. */
        fun destinationServiceAt(stop: StopKey): Boolean =
            destinationServiceMemo.getOrPut(stop) {
                directDestinationServiceAt(stop) ||
                    linkedBoardingStops(stop).any { directDestinationServiceAt(it) }
            }

        /**
         * True when some trip serving [stop] can reach a destination-serving
         * stop. Stops where only the rider's current route continues are not
         * real interchanges: staying on the vehicle is at least as good,
         * unless this trip terminates here (a short-turn needs its own route
         * to continue).
         */
        fun transferServiceAt(
            stop: StopKey,
            excludingRoute: RouteKey? = null,
            allowSameRoute: Boolean = true,
        ): Boolean = transferServiceMemo.getOrPut(
            TransferServiceKey(stop, excludingRoute, allowSameRoute),
        ) {
            directTransferServiceAt(stop, excludingRoute, allowSameRoute) ||
                linkedBoardingStops(stop).any {
                    directTransferServiceAt(it, excludingRoute, allowSameRoute)
                }
        }

        private fun directDestinationServiceAt(stop: StopKey): Boolean =
            tripsAt(stop).any { it.key in destinationTrips }

        private fun directTransferServiceAt(
            stop: StopKey,
            excludingRoute: RouteKey?,
            allowSameRoute: Boolean,
        ): Boolean = tripsAt(stop).any { trip ->
            trip.key in transferTrips &&
                (allowSameRoute || excludingRoute == null || trip.routeKey != excludingRoute)
        }

        /**
         * Stops a rider may board without a journey leg: platforms sharing a
         * parent station, and `transfers.txt` pairs. Kept in step with
         * [earliestConnection] so pruning never rejects a stop the timed
         * search would have accepted.
         */
        private fun linkedBoardingStops(stop: StopKey): List<StopKey> {
            val linked = LinkedHashSet<StopKey>()
            val parent = network.stopsByKey[stop]?.parentStation
            if (parent != null) {
                linked += parent
                network.stopsByParentStation[parent].orEmpty().forEach { linked += it.key }
            }
            network.transfersByFromStop[stop].orEmpty().forEach { transfer ->
                if (transfer.type != com.intellitrip.domain.TransferType.NO_TRANSFER) {
                    linked += transfer.toStopKey
                }
            }
            linked.remove(stop)
            return linked.toList()
        }

        private val destinationConnectionMemo = HashMap<Pair<StopKey, LocalDate>, List<Trip>>()
        private val transferConnectionMemo = HashMap<Pair<StopKey, LocalDate>, List<Trip>>()

        /**
         * Trips active on [serviceDate] that can carry the rider onward from
         * [stop]. Memoized per plan because transfer searches revisit busy
         * hubs across many first legs. The date is the caller's, not the
         * run's: a cross-date transfer searches the arriving leg's date
         * and the next one (see [earliestConnection]).
         */
        fun connectionTripsAt(
            stop: StopKey,
            allowTransfer: Boolean,
            serviceDate: LocalDate,
        ): List<Trip> {
            val memo = if (allowTransfer) transferConnectionMemo else destinationConnectionMemo
            return memo.getOrPut(stop to serviceDate) {
                tripsAt(stop).filter { trip ->
                    isServiceActive(trip.serviceKey, serviceDate) &&
                        (trip.key in destinationTrips || (allowTransfer && trip.key in transferTrips))
                }
            }
        }
    }

    /** GTFS `pickup_type` 1 means boarding is not allowed at this stop. */
    private fun allowsBoarding(stopTime: StopTime): Boolean = stopTime.pickupType != 1

    /** GTFS `drop_off_type` 1 means alighting is not allowed at this stop. */
    private fun allowsAlighting(stopTime: StopTime): Boolean = stopTime.dropOffType != 1

    /**
     * Step-free gate (audit M12 / Plan L). Only an explicit `2` bans:
     * GTFS `0` means "no information" and null means the feed omitted
     * the column, and neither is evidence the vehicle or stop is
     * unusable — banning the unknown would ban most of the network,
     * since most feeds publish no accessibility data at all. With
     * step-free off (the default) everything passes, so existing
     * behaviour is unchanged until a request opts in.
     *
     * The pruning caches in [SearchContext] are deliberately NOT
     * filtered: they answer "could any trip reach the destination",
     * a necessary condition, and the timed search below is the
     * authority that applies this gate. Filtering the prune would
     * risk dropping a journey the timed search would have kept.
     */
    private fun stepFreeAllowsTrip(trip: Trip, request: TripPlanRequest): Boolean =
        !request.stepFree || trip.wheelchairAccessible != 2

    private fun stepFreeAllowsStop(stopKey: StopKey, request: TripPlanRequest): Boolean =
        !request.stepFree || network.stopsByKey[stopKey]?.wheelchairBoarding != 2

    /**
     * Step-free gate for a station-internal move between two distinct
     * stops (audit M12 / Plan L UI half).
     *
     * A transfer is refused only when the feed publishes pathways
     * between the two stops and NONE of them is step-free
     * ([Pathway.isStepFree]: stairs, escalators, any stair count,
     * or a producer-supplied `wheelchair_accessible == 2`). When
     * several pathways connect the pair and one is step-free — an
     * elevator beside the stairs — the rider takes that one and the
     * transfer stands. When the feed publishes no pathway for the
     * pair, the move is allowed: unknown is not a ban, the same
     * only-explicit-bans rule as stops and trips. A same-stop
     * transfer never reaches this gate (no pathway is traversed).
     *
     * This is deliberately NOT applied to the [SearchContext] prune:
     * the prune answers "could any trip reach the destination" and
     * the timed search below is the authority that applies this gate.
     */
    /**
     * Pathways linking [from] to [to] in the rider's direction. A
     * bidirectional pathway is indexed both ways (see
     * [RoutingNetwork.pathwaysByPair]), so the link is visible
     * whichever direction the rider traverses it.
     */
    private fun pathwaysBetween(from: StopKey, to: StopKey): List<Pathway> =
        network.pathwaysByPair[from to to].orEmpty()

    /**
     * Crow-flies transfer-walk seconds between two stops at
     * [walkSpeedMps], before the [TRANSFER_WALK_SAFETY_FACTOR]: at
     * steps speed when the feed links the stops by stairs
     * ([FootWalkModel.usesSteps]), otherwise at the rider's speed.
     * See [FootWalkModel] for the GraphHopper source of the steps
     * penalty.
     */
    private fun transferWalkSeconds(meters: Double, walkSpeedMps: Double, from: StopKey, to: StopKey): Long =
        if (FootWalkModel.usesSteps(pathwaysBetween(from, to))) {
            FootWalkModel.stepsWalkSeconds(meters, walkSpeedMps)
        } else {
            FootWalkModel.walkSeconds(meters, walkSpeedMps)
        }

    private fun stepFreeAllowsPathwayMove(from: StopKey, to: StopKey, stepFree: Boolean): Boolean {
        if (!stepFree) return true
        val pathways = pathwaysBetween(from, to)
        if (pathways.isEmpty()) return true
        return pathways.any { it.isStepFree }
    }

    /**
     * Stable identity for a journey.
     *
     * Two departures must never share an id: the app selects the active
     * journey by id, so a collision can highlight a different departure. The
     * service date, trip, boarding stop and boarding time separate frequency
     * runs of the same template trip, and the transfer stops record the
     * sequence the journey takes.
     */
    private fun journeyId(
        serviceDate: LocalDate,
        board: StopTime,
        kind: String,
        transferStops: List<StopKey> = emptyList(),
    ): String {
        val departureSeconds = board.departureTime?.secondsSinceServiceDayStart ?: -1
        return buildString {
            append(board.tripKey.feedId.value).append('|')
            append(serviceDate).append('|')
            append(board.tripKey.tripId).append('|')
            append(board.stopKey.stopId).append('@').append(departureSeconds)
            transferStops.forEach { stop -> append("|via:").append(stop.stopId) }
            append('|').append(kind)
        }
    }

    /**
     * Earliest and latest schedule seconds across all arrival/departure
     * times in [times], or null when the trip carries no times at all.
     * Frequency expansion shifts every stop time by one delta, so a whole
     * run is inside the GTFS `0..MAX_SECONDS` domain exactly when both
     * extremes are — which lets both expansion sites validate the shifted
     * range *before* calling `GtfsServiceTime.ofSeconds` (audit M4).
     */
    private fun timeRangeSeconds(times: List<StopTime>): Pair<Int, Int>? {
        var min: Int? = null
        var max: Int? = null
        for (st in times) {
            for (time in listOfNotNull(st.arrivalTime, st.departureTime)) {
                val seconds = time.secondsSinceServiceDayStart
                if (min == null || seconds < min) min = seconds
                if (max == null || seconds > max) max = seconds
            }
        }
        return if (min == null || max == null) null else min to max
    }

    /**
     * Expands a template trip into its actual runs.
     *
     * Frequency-based trips (`exact_times=0` or absent) repeat their
     * template stop times every `headwaySeconds` between `startTime` and
     * `endTime`, anchored at the template's first departure. Schedule-based
     * trips (`exact_times=1`) run exactly at the template's published stop
     * times and are never expanded: expanding one invents departures that
     * do not exist and hides the real ones. Without frequencies this is the
     * single template run. Bounded to 300 repetitions per window for safety
     * (an all-day 5-min headway is 288 runs, so 300 keeps full service
     * without unbounded blowup). The departure board expands the same
     * frequencies differently (top ~20 departures inside a 2-hour horizon)
     * because it is a UI listing, not a search — planner completeness wins
     * there, board boundedness wins here. Both numbers are deliberate.
     */
    private fun expandedRuns(
        tripKey: TripKey,
        times: List<StopTime>,
        boardIndex: Int,
        checkCancelled: () -> Unit,
    ): List<Pair<StopTime, List<StopTime>>> {
        checkCancelled()
        val freqs = network.frequenciesByTrip[tripKey]
        if (freqs.isNullOrEmpty()) return listOf(times[boardIndex] to times)
        val firstDepSec = times.firstOrNull()?.departureTime?.secondsSinceServiceDayStart ?: return listOf(times[boardIndex] to times)
        val out = mutableListOf<Pair<StopTime, List<StopTime>>>()
        // The whole run shifts by one delta, so the run is in range exactly
        // when its earliest and latest stop times are (see timeRangeSeconds).
        // Null when the trip carries no times at all; then no ofSeconds call
        // below can throw and the guard is vacuous.
        val timeRange = timeRangeSeconds(times)
        // Schedule-based rows run at the template's published times; only
        // frequency-based rows expand into headway runs (see Frequency).
        val hasScheduleBasedRow = freqs.any { it.isScheduleBased }
        for (freq in freqs) {
            if (freq.isScheduleBased) continue
            checkCancelled()
            val headway = freq.headwaySeconds
            if (headway <= 0) continue
            var runStart = freq.startTime.secondsSinceServiceDayStart
            var count = 0
            // All-day 5-min headway is 288 runs; 50 truncates legitimate service.
            while (runStart <= freq.endTime.secondsSinceServiceDayStart && count < 300) {
                checkCancelled()
                val delta = runStart - firstDepSec
                // Audit M4: validate the shifted range *before* constructing
                // any time. GtfsServiceTime.ofSeconds throws outside
                // 0..MAX_SECONDS, so the old post-hoc "< 0" check after the
                // map could never fire — the "skip negative runs" guard was
                // dead code. Skip runs whose shifted times would go negative
                // (bad template alignment: a frequency window starting before
                // the template's first departure) or past the 99:59:59 GTFS
                // domain cap, matching the board's `seconds >= 0` guard
                // (DepartureBoard.kt). Do not widen MAX_SECONDS. Later runs
                // shift further forward, so a skipped negative run can still
                // be followed by valid ones; a run past the cap can only be
                // followed by runs further past it, but skipping per run
                // keeps the rule uniform and obviously correct.
                if (timeRange != null &&
                    (timeRange.first + delta < 0 || timeRange.second + delta > GtfsServiceTime.MAX_SECONDS)
                ) {
                    runStart += headway; count++; continue
                }
                val shifted = times.map { st ->
                    st.copy(
                        arrivalTime = st.arrivalTime?.let { GtfsServiceTime.ofSeconds(it.secondsSinceServiceDayStart + delta) },
                        departureTime = st.departureTime?.let { GtfsServiceTime.ofSeconds(it.secondsSinceServiceDayStart + delta) },
                    )
                }
                out += shifted[boardIndex] to shifted
                runStart += headway
                count++
            }
        }
        if (hasScheduleBasedRow) {
            // The published template run, once. A headway run landing
            // exactly on the template time is the same physical departure,
            // and two runs sharing a board time would share a journey id.
            val templateBoardSec = times[boardIndex].departureTime?.secondsSinceServiceDayStart
            if (templateBoardSec != null &&
                out.none { it.first.departureTime?.secondsSinceServiceDayStart == templateBoardSec }
            ) {
                out += times[boardIndex] to times
            }
        }
        return out.ifEmpty { listOf(times[boardIndex] to times) }
    }

    /** One transit leg between a nearby origin stop and a nearby destination stop. */
    private fun directJourney(
        request: TripPlanRequest,
        origin: Stoped,
        board: StopTime,
        alight: StopTime,
        destinationStops: List<Stoped>,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
    ): JourneyOption? {
        val destination = destinationStops.firstOrNull { it.stop.key == alight.stopKey } ?: return null
        val transit = transitLeg(network.tripsByKey[board.tripKey] ?: return null, board, alight, serviceDate, updates)
            ?: return null
        val walkOut = walkLeg(request.origin, origin.stop.location, transit.departure, request, anchorIsEnd = true) ?: return null
        val walkIn = walkLeg(destination.stop.location, request.destination, transit.arrival, request, anchorIsEnd = false) ?: return null
        return JourneyOption(
            id = journeyId(serviceDate, board, "direct"),
            legs = listOf(walkOut, transit, walkIn),
            transfers = emptyList(),
            departure = walkOut.start,
            arrival = walkIn.end,
        )
    }

    /**
     * Two transit legs joined by a transfer connection. The connection carries
     * its own buffers, walking duration and confidence; the journey itself does
     * not.
     */
    private fun onwardJourney(
        request: TripPlanRequest,
        origin: Stoped,
        board: StopTime,
        firstAlight: StopTime,
        destinationStops: List<Stoped>,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
        context: SearchContext,
        checkCancelled: () -> Unit,
    ): JourneyOption? {
        checkCancelled()
        val destinationKeys = context.destinationKeys
        val connection = earliestConnection(
            firstAlight,
            serviceDate,
            context,
            allowTransfer = false,
            walkSpeedMps = request.walkSpeedMetersPerSecond,
            stepFree = request.stepFree,
            checkCancelled = checkCancelled,
        ) ?: return null
        val (secondTrip, secondBoard, walkingDuration, secondTimes, secondServiceDate) = connection
        val boardIndex = secondTimes.indexOfFirst { it.stopKey == secondBoard.stopKey && it.stopSequence == secondBoard.stopSequence }
        if (boardIndex < 0) return null
        // Alighting at the final stop must be permitted, not merely nearby.
        val finalAlight = secondTimes.drop(boardIndex + 1)
            .firstOrNull {
                it.stopKey in destinationKeys && allowsAlighting(it) &&
                    stepFreeAllowsStop(it.stopKey, request)
            } ?: return null
        val destination = destinationStops.firstOrNull { it.stop.key == finalAlight.stopKey } ?: return null

        val firstLeg = transitLeg(network.tripsByKey[board.tripKey] ?: return null, board, firstAlight, serviceDate, updates)
            ?: return null
        val secondLeg = transitLeg(secondTrip, secondBoard, finalAlight, secondServiceDate, updates)
            ?: return null

        val transferStop = network.stopsByKey[firstAlight.stopKey] ?: return null
        val scheduledBuffer = secondLeg.departure - firstLeg.arrival
        val predictedBuffer = if (firstLeg.delaySeconds != null || secondLeg.delaySeconds != null) {
            (secondLeg.departure + (secondLeg.delaySeconds ?: 0).seconds) -
                (firstLeg.arrival + (firstLeg.delaySeconds ?: 0).seconds)
        } else {
            null
        }
        val transfer = TransferConnection(
            arrivingLeg = firstLeg,
            departingLeg = secondLeg,
            transferStop = firstAlight.stopKey,
            scheduledBuffer = scheduledBuffer,
            predictedBuffer = predictedBuffer,
            walkingDuration = walkingDuration,
            confidence = TransferConfidence.SCHEDULED_UNKNOWN,
            rationale = "scheduled buffer from static timetable",
        )

        val walkOut = walkLeg(request.origin, origin.stop.location, firstLeg.departure, request, anchorIsEnd = true) ?: return null
        val walkIn = walkLeg(destination.stop.location, request.destination, secondLeg.arrival, request, anchorIsEnd = false) ?: return null
        return JourneyOption(
            id = journeyId(serviceDate, board, "transfer", listOf(firstAlight.stopKey)),
            legs = listOf(walkOut, firstLeg, secondLeg, walkIn),
            transfers = listOf(transfer),
            departure = walkOut.start,
            arrival = walkIn.end,
        )
    }

    /**
     * Three transit legs joined by two transfer connections.
     * Used when `maxTransfers >= 2`; picks the earliest arrival among all
     * intermediate alight stops on the second leg.
     */
    private fun doubleOnwardJourney(
        request: TripPlanRequest,
        origin: Stoped,
        board: StopTime,
        firstAlight: StopTime,
        destinationStops: List<Stoped>,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
        context: SearchContext,
        cutoff: Instant?,
        checkCancelled: () -> Unit,
    ): JourneyOption? {
        checkCancelled()
        val destinationKeys = context.destinationKeys
        val conn1 = earliestConnection(
            firstAlight,
            serviceDate,
            context,
            allowTransfer = true,
            walkSpeedMps = request.walkSpeedMetersPerSecond,
            stepFree = request.stepFree,
            checkCancelled = checkCancelled,
        ) ?: return null
        val (secondTrip, secondBoard, walking1, secondTimes, secondServiceDate) = conn1
        val boardIdx2 = secondTimes.indexOfFirst { it.stopKey == secondBoard.stopKey && it.stopSequence == secondBoard.stopSequence }
        if (boardIdx2 < 0) return null
        val initialCutoff = minInstant(cutoff, request.arriveBy)
        val secondBoardDep = secondBoard.departureTime?.instantOn(secondServiceDate, effectiveZone)
        if (initialCutoff != null && secondBoardDep != null && secondBoardDep >= initialCutoff) return null
        var best: JourneyOption? = null
        val firstLegTrip = network.tripsByKey[board.tripKey] ?: return null
        val firstLeg = transitLeg(firstLegTrip, board, firstAlight, serviceDate, updates)
            ?: return null
        val visitedMidStops = HashSet<StopKey>()
        for (midIdx in boardIdx2 + 1 until secondTimes.size) {
            checkCancelled()
            val midAlight = secondTimes[midIdx]
            if (!allowsAlighting(midAlight)) continue
            // Audit M12 / Plan L: a step-free second transfer never
            // alights at a stop the feed marks unboardable.
            if (!stepFreeAllowsStop(midAlight.stopKey, request)) continue
            if (!visitedMidStops.add(midAlight.stopKey)) continue
            // Stops arrive in order, so once this leg reaches the current
            // top-N cutoff, best arrival found so far, or arriveBy deadline,
            // no later mid stop can produce a better journey.
            val midArrival = midAlight.arrivalTime?.instantOn(secondServiceDate, effectiveZone)
            val loopCutoff = minInstant(cutoff, best?.arrival, request.arriveBy)
            if (loopCutoff != null && midArrival != null && midArrival >= loopCutoff) break
            // The third leg must be boardable here and able to reach the
            // destination; otherwise the timed search below is wasted work.
            if (!context.destinationServiceAt(midAlight.stopKey)) continue
            val conn2 = earliestConnection(
                midAlight,
                secondServiceDate,
                context,
                allowTransfer = false,
                walkSpeedMps = request.walkSpeedMetersPerSecond,
                stepFree = request.stepFree,
                checkCancelled = checkCancelled,
            ) ?: continue
            val (thirdTrip, thirdBoard, walking2, thirdTimes, thirdServiceDate) = conn2
            if (thirdTrip.key == secondTrip.key) continue
            val boardIdx3 = thirdTimes.indexOfFirst { it.stopKey == thirdBoard.stopKey && it.stopSequence == thirdBoard.stopSequence }
            if (boardIdx3 < 0) continue
            val finalAlight = thirdTimes.drop(boardIdx3 + 1)
                .firstOrNull {
                    it.stopKey in destinationKeys && allowsAlighting(it) &&
                        stepFreeAllowsStop(it.stopKey, request)
                } ?: continue
            val destination = destinationStops.firstOrNull { it.stop.key == finalAlight.stopKey } ?: continue
            val secondLeg = transitLeg(secondTrip, secondBoard, midAlight, secondServiceDate, updates)
                ?: continue
            val thirdLeg = transitLeg(thirdTrip, thirdBoard, finalAlight, thirdServiceDate, updates)
                ?: continue
            val t1 = TransferConnection(
                arrivingLeg = firstLeg, departingLeg = secondLeg,
                transferStop = firstAlight.stopKey,
                scheduledBuffer = secondLeg.departure - firstLeg.arrival,
                predictedBuffer = null, walkingDuration = walking1,
                confidence = TransferConfidence.SCHEDULED_UNKNOWN,
                rationale = "scheduled buffer from static timetable",
            )
            val t2 = TransferConnection(
                arrivingLeg = secondLeg, departingLeg = thirdLeg,
                transferStop = midAlight.stopKey,
                scheduledBuffer = thirdLeg.departure - secondLeg.arrival,
                predictedBuffer = null, walkingDuration = walking2,
                confidence = TransferConfidence.SCHEDULED_UNKNOWN,
                rationale = "scheduled buffer from static timetable",
            )
            val walkOut = walkLeg(request.origin, origin.stop.location, firstLeg.departure, request, anchorIsEnd = true) ?: continue
            val walkIn = walkLeg(destination.stop.location, request.destination, thirdLeg.arrival, request, anchorIsEnd = false) ?: continue
            val journey = JourneyOption(
                id = journeyId(
                    serviceDate,
                    board,
                    "transfer2",
                    listOf(firstAlight.stopKey, midAlight.stopKey),
                ),
                legs = listOf(walkOut, firstLeg, secondLeg, thirdLeg, walkIn),
                transfers = listOf(t1, t2),
                departure = walkOut.start,
                arrival = walkIn.end,
            )
            if (best == null || journey.arrival < best.arrival) best = journey
        }
        return best
    }

    /**
     * Finds the earliest onward trip that boards no earlier than the arrival,
     * including walking transfers.
     *
     * Cross-date transfers (audit M2 follow-up): the onward leg may run on
     * the service date after the arriving leg's — a Friday-service first
     * leg arriving 24:50 connects to a Saturday-service 01:05 departure.
     * Both dates are searched and the earliest departure *instant* wins,
     * so a same-date 25:45 and a next-date 01:45 (one bus at Sat 01:45
     * when the trip runs both days) collapse to the arriving leg's
     * service date, matching the earliest-first ordering in
     * [candidateServiceDates]. The boarding threshold is carried into
     * the next date's seconds frame by the anchor difference between
     * the two service days (Plan A's noon-minus-12h anchor, read off
     * [GtfsServiceTime.instantOn], never re-derived): 86,400 s except
     * across a DST transition. A date before the arriving leg's can
     * never carry a connection, and a date after the next would be a
     * wait of more than a day. Within the next date the wait is bounded
     * too: a departure more than the departure window
     * ([departureWindowMinutes]) after the arrival is not a transfer —
     * the overnight connection is minutes past midnight, not tomorrow's
     * first bus. Without that bound a daily 08:10 departure reads as a
     * catchable connection for an 08:10 arrival, and every "not offered"
     * transfer test gains a next-day journey with a ~24 h wait.
     *
     * Boarding stops are the arrival stop plus:
     * - stops with the same parent station (GTFS station complexes),
     * - `transfers.txt` pairs from the arrival stop (excluding NO_TRANSFER).
     *
     * A connection is only catchable if its buffer covers walking time plus
     * the feed's `min_transfer_time`, floored at
     * `DEFAULT_MIN_TRANSFER_SECONDS` for every transfer kind — including a
     * same-stop transfer, where the rider still needs time to alight and
     * board. Walking speed comes from the request. Realtime predictions
     * never shrink the buffer: feasibility is decided on the static
     * timetable, and the predicted buffer is informational only.
     *
     * Audit M14 / Plan N: the walking time here is a crow-flies
     * (Haversine) estimate, and the book's 40–100% underestimate applies
     * in full — a stop 120 m away across a fenced interstate is not a
     * 2-minute walk. Transfer walks are therefore charged at
     * [TRANSFER_WALK_SAFETY_FACTOR] times the crow-flies time (see the
     * companion) before the buffer is computed, so a transfer that is
     * only just catchable at the un-factored time is not offered. The
     * factor applies to transfer walks only: same-stop connections
     * involve no walk, and access/egress walks are labelled
     * straight-line on the leg instead of being silently inflated.
     *
     * REA R7 / GraphHopper foot model (see [FootWalkModel]): the
     * crow-flies time is computed at steps speed (3 km/h against a
     * 5 km/h mean) when the feed links the two stops by a stairs
     * pathway — the only place Metro knows a walk uses steps. The
     * steps penalty is applied to the base walk first, then the
     * safety factor, so a stairs transfer is charged for both the
     * slower pace and the crow-flies underestimate.
     */
    private fun earliestConnection(
        firstAlight: StopTime,
        arrivingServiceDate: LocalDate,
        context: SearchContext,
        allowTransfer: Boolean,
        walkSpeedMps: Double,
        stepFree: Boolean,
        checkCancelled: () -> Unit,
    ): ConnectionResult? {
        checkCancelled()
        val arrivalSeconds =
            firstAlight.arrivalTime?.secondsSinceServiceDayStart ?: return null
        val nextServiceDate = arrivingServiceDate.plus(1, DateTimeUnit.DAY)
        // Seconds between the two service days' anchors (Plan A: noon
        // minus 12h). 86,400 s except across a DST transition, where it is
        // 82,800 or 90,000 s — read off the shared anchor, never
        // re-derived, so the next-date threshold below is exact there too.
        val nextDateAnchorDeltaSeconds =
            (GtfsServiceTime.instantOn(0, nextServiceDate, effectiveZone) -
                GtfsServiceTime.instantOn(0, arrivingServiceDate, effectiveZone)).inWholeSeconds
        // Absolute instant of the arrival, for the cross-date wait bound
        // below. Read off the same anchor as the threshold shift, so the
        // wait is exact across a DST transition too.
        val arrivalInstant =
            GtfsServiceTime.instantOn(arrivalSeconds, arrivingServiceDate, effectiveZone)
        val fromStop = network.stopsByKey[firstAlight.stopKey]
        val fromLocation = fromStop?.location
        // Candidate boarding stops with their required pre-departure buffer.
        val boardingStops = LinkedHashMap<StopKey, Long>()
        // Audit M10 / Plan J: a same-stop transfer is never a 0-second
        // connection. No walking is involved, but the rider still needs
        // time to alight and board, so the minimum boarding buffer applies.
        boardingStops[firstAlight.stopKey] = DEFAULT_MIN_TRANSFER_SECONDS
        // Same-station siblings: platforms within one station complex. The
        // sibling list is indexed on the network; scanning every stop here was
        // an O(stops) cost inside the hottest loop in the search.
        val parent = fromStop?.parentStation
        if (parent != null && fromLocation != null) {
            val siblings = buildList {
                addAll(network.stopsByParentStation[parent].orEmpty())
                network.stopsByKey[parent]?.let { add(it) }
            }
            for (stop in siblings) {
                checkCancelled()
                if (stop.key == firstAlight.stopKey) continue
                // Audit M12 / Plan L UI half: in step-free mode a
                // sibling reached only by non-step-free pathways
                // (stairs, escalator, ...) is not a transfer
                // boarding point — the rider cannot get there.
                if (!stepFreeAllowsPathwayMove(firstAlight.stopKey, stop.key, stepFree)) continue
                val walking = haversineMeters(fromLocation, stop.location)
                val walkSeconds = factoredTransferWalkSeconds(
                    transferWalkSeconds(walking, walkSpeedMps, firstAlight.stopKey, stop.key),
                )
                // Audit M10 / Plan J: a transfers.txt row for this sibling
                // pair contributes its feed min_transfer_time on top of the
                // walk; every sibling transfer still respects the minimum
                // boarding buffer.
                val feedMinSeconds = network.transfersByFromStop[firstAlight.stopKey]
                    .orEmpty()
                    .firstOrNull { it.toStopKey == stop.key && it.type != com.intellitrip.domain.TransferType.NO_TRANSFER }
                    ?.minTransferSeconds?.toLong()
                val secs = maxOf(walkSeconds + (feedMinSeconds ?: 0L), DEFAULT_MIN_TRANSFER_SECONDS)
                boardingStops[stop.key] = minOf(boardingStops[stop.key] ?: Long.MAX_VALUE, secs)
            }
        }
        // Explicit transfers.txt pairs.
        for (transfer in network.transfersByFromStop[firstAlight.stopKey].orEmpty()) {
            checkCancelled()
            if (transfer.type == com.intellitrip.domain.TransferType.NO_TRANSFER) continue
            // Audit M12 / Plan L UI half: same pathway gate as the
            // same-station siblings above — a transfers.txt pair the
            // rider can only reach by stairs or escalator is not a
            // step-free transfer.
            if (!stepFreeAllowsPathwayMove(firstAlight.stopKey, transfer.toStopKey, stepFree)) continue
            val toStop = network.stopsByKey[transfer.toStopKey] ?: continue
            val walking = if (fromLocation != null) haversineMeters(fromLocation, toStop.location) else 0.0
            // Audit M10 / Plan J: no min_transfer_time in the feed means the
            // default buffer, not zero; a larger feed value wins over the
            // default. The minimum boarding buffer is a floor on every
            // transfer kind, so an explicit small feed value cannot shrink
            // the buffer below it either.
            val secs = maxOf(
                factoredTransferWalkSeconds(
                    transferWalkSeconds(walking, walkSpeedMps, firstAlight.stopKey, transfer.toStopKey),
                ) + (transfer.minTransferSeconds?.toLong() ?: DEFAULT_MIN_TRANSFER_SECONDS),
                DEFAULT_MIN_TRANSFER_SECONDS,
            )
            boardingStops[transfer.toStopKey] = minOf(boardingStops[transfer.toStopKey] ?: Long.MAX_VALUE, secs)
        }
        var best: ConnectionResult? = null
        var bestDeparture: Instant? = null
        for (connectionDate in listOf(arrivingServiceDate, nextServiceDate)) {
            checkCancelled()
            // The earliest boardable second in this date's frame: the
            // arrival plus the required buffer, shifted by the anchor
            // difference between the dates (0 for the arriving date
            // itself). A negative threshold is fine — the earliest run
            // of the day is then catchable, which is exactly the
            // just-past-midnight connection.
            val anchorDeltaSeconds =
                if (connectionDate == arrivingServiceDate) 0L else nextDateAnchorDeltaSeconds
            for ((boardingKey, requiredSeconds) in boardingStops) {
                checkCancelled()
                // Audit M12 / Plan L: in step-free mode a boarding stop
                // the feed marks unboardable (wheelchair_boarding == 2)
                // is never a transfer boarding point — not the alight
                // stop itself, not a same-station sibling, not a
                // transfers.txt pair. The first leg's own alighting gate
                // already refused such a stop; this is the same rule for
                // the onward boarding, so a banned stop cannot re-enter
                // through a linked platform.
                if (stepFree && network.stopsByKey[boardingKey]?.wheelchairBoarding == 2) continue
                val earliestBoardSeconds = arrivalSeconds + requiredSeconds - anchorDeltaSeconds
                // Only trips that can actually reach the destination (or, for a
                // middle leg, another transfer) are candidates at all.
                val onwardTrips = context.connectionTripsAt(boardingKey, allowTransfer, connectionDate)
                for (trip in onwardTrips) {
                    checkCancelled()
                    // Audit M12 / Plan L: a trip the feed marks
                    // wheelchair-inaccessible (== 2) never carries a
                    // step-free onward leg, however early it departs.
                    if (stepFree && trip.wheelchairAccessible == 2) continue
                    if (trip.key == firstAlight.tripKey) continue
                    val times = context.interpolatedTimes(trip.key)
                    if (times.isEmpty()) continue
                    // Consider every stop at this boarding stop, expanded for frequencies.
                    // A stop that prohibits pickup can never be a boarding point.
                    for (bi in times.indices) {
                        val stopTime = times[bi]
                        if (stopTime.stopKey != boardingKey || !allowsBoarding(stopTime)) continue
                        checkCancelled()
                        val (candidate, shifted) =
                            earliestCatchableRun(trip.key, times, bi, earliestBoardSeconds, checkCancelled) ?: continue
                        val departureTime = candidate.departureTime
                        if (departureTime == null) {
                            // Plan E Stage B: same rule as first-leg boarding —
                            // interpolated template times reach here; only a
                            // still-null departure is skipped, with a reason.
                            onNullTimeSkip?.invoke(
                                "skipped connection boarding with no departure time: " +
                                    "trip=${trip.key.tripId} stop=${candidate.stopKey.stopId} " +
                                    "serviceDate=$connectionDate " +
                                    "(arrivalTime=${candidate.arrivalTime?.toString() ?: "null"})",
                            )
                            continue
                        }
                        // Compare instants, not seconds: a same-date 25:45
                        // and a next-date 01:45 are the same clock time on
                        // the same calendar day, and across a DST transition
                        // the two service days are not 86,400 s apart.
                        val departureInstant = departureTime.instantOn(connectionDate, effectiveZone)
                        // A next-date connection is the overnight bus just
                        // past midnight, not tomorrow's first bus: a
                        // departure more than the departure window after
                        // the arrival is a wait of hours, not a transfer.
                        // Same-date candidates are untouched — a long
                        // same-date wait is pre-existing behaviour, not
                        // this PR's regression.
                        if (connectionDate == nextServiceDate &&
                            departureInstant - arrivalInstant > departureWindowMinutes.minutes
                        ) {
                            continue
                        }
                        if (bestDeparture == null || departureInstant < bestDeparture) {
                            bestDeparture = departureInstant
                            best = ConnectionResult(trip, candidate, requiredSeconds.seconds, shifted, connectionDate)
                        }
                    }
                }
            }
        }
        return best
    }

    /**
     * The earliest run of [tripKey] that departs [boardIndex] at or after
     * [earliestDepartureSeconds], with only that run materialized.
     *
     * A frequency trip repeats its template up to hundreds of times. Copying
     * every repetition for every candidate connection is what made the
     * transfer search unusable on a real feed; the earliest catchable run is a
     * closed-form calculation, and later runs on the same template can only
     * arrive later, so the winner is the only run the search needs here.
     *
     * A schedule-based trip (`exact_times=1`) has no headway runs: its only
     * candidate is the published template run, considered when it departs
     * at or after [earliestDepartureSeconds].
     */
    private fun earliestCatchableRun(
        tripKey: TripKey,
        times: List<StopTime>,
        boardIndex: Int,
        earliestDepartureSeconds: Long,
        checkCancelled: () -> Unit,
    ): Pair<StopTime, List<StopTime>>? {
        checkCancelled()
        val templateBoard = times[boardIndex]
        val templateDeparture =
            templateBoard.departureTime?.secondsSinceServiceDayStart?.toLong()
        if (templateDeparture == null) {
            // Plan E Stage B: a template boarding time that interpolation
            // left null (no anchor on one side, or a backwards span) yields
            // no candidate — with a reason, not silently.
            onNullTimeSkip?.invoke(
                "skipped connection boarding with no departure time: " +
                    "trip=${tripKey.tripId} stop=${templateBoard.stopKey.stopId} " +
                    "(arrivalTime=${templateBoard.arrivalTime?.toString() ?: "null"})",
            )
            return null
        }
        val freqs = network.frequenciesByTrip[tripKey]
        if (freqs.isNullOrEmpty()) {
            return if (templateDeparture >= earliestDepartureSeconds) templateBoard to times else null
        }
        val firstDeparture =
            times.firstOrNull()?.departureTime?.secondsSinceServiceDayStart?.toLong()
        if (firstDeparture == null) {
            // Plan E Stage B: a frequency template whose first stop still
            // carries no departure after interpolation (leading gap)
            // cannot be anchored to a run start.
            onNullTimeSkip?.invoke(
                "skipped frequency template with no first departure: trip=${tripKey.tripId}",
            )
            return null
        }
        val minDeparture = times.mapNotNull { it.departureTime?.secondsSinceServiceDayStart }.minOrNull() ?: 0
        // See timeRangeSeconds: the whole run shifts by one delta.
        val timeRange = timeRangeSeconds(times)
        var bestDelta: Long? = null
        // Schedule-based rows contribute only the published template run
        // (delta 0), never a synthetic headway run.
        if (freqs.any { it.isScheduleBased } && templateDeparture >= earliestDepartureSeconds) {
            bestDelta = 0L
        }
        for (freq in freqs) {
            if (freq.isScheduleBased) continue
            checkCancelled()
            val headway = freq.headwaySeconds.toLong()
            if (headway <= 0) continue
            val windowStart = freq.startTime.secondsSinceServiceDayStart.toLong()
            val windowEnd = freq.endTime.secondsSinceServiceDayStart.toLong()
            val base = windowStart - firstDeparture
            // Smallest shift satisfying the requested departure, the run
            // window, and the non-negative-time guard.
            val lowerBound = maxOf(
                base,
                earliestDepartureSeconds - templateDeparture,
                -minDeparture.toLong(),
            )
            var steps = ceilDiv(lowerBound - base, headway)
            if (steps < 0) steps = 0
            var delta = base + steps * headway
            if (firstDeparture + delta > windowEnd) continue
            // Audit M4: same guard as expandedRuns, applied per frequency
            // before any time is constructed — ofSeconds throws outside
            // 0..MAX_SECONDS. The lower bound above keeps departures
            // non-negative, but an arrival earlier than the template's first
            // departure (dwell at the board stop) can still go negative, and
            // a late run can shift a stop past the 99:59:59 cap. A run whose
            // earliest time would go negative is advanced to the next headway
            // step — a later run shifts the same template forward, so it can
            // still be the earliest catchable one; returning null here would
            // wrongly drop a catchable run. A run already past the cap can
            // only get worse with a larger delta, so that frequency yields
            // nothing. The schedule-based delta 0 set above needs no guard:
            // template times are valid by construction.
            if (timeRange != null) {
                if (timeRange.first + delta < 0) {
                    delta += ceilDiv((-(timeRange.first + delta)).toLong(), headway) * headway
                    if (firstDeparture + delta > windowEnd) continue
                }
                if (timeRange.second + delta > GtfsServiceTime.MAX_SECONDS) continue
            }
            if (bestDelta == null || delta < bestDelta!!) bestDelta = delta
        }
        val delta = bestDelta ?: return null
        val shift = delta.toInt()
        val shifted = times.map { row ->
            row.copy(
                arrivalTime = row.arrivalTime?.let {
                    GtfsServiceTime.ofSeconds(it.secondsSinceServiceDayStart + shift)
                },
                departureTime = row.departureTime?.let {
                    GtfsServiceTime.ofSeconds(it.secondsSinceServiceDayStart + shift)
                },
            )
        }
        return shifted[boardIndex] to shifted
    }

    /** Ceiling division for a positive divisor, valid for negative dividends. */
    private fun ceilDiv(value: Long, divisor: Long): Long {
        val quotient = value / divisor
        return if (value < 0 || quotient * divisor == value) quotient else quotient + 1
    }

    /**
     * One transit leg, or null when no usable time remains for it.
     *
     * Audit M5 / Plan E: a null alighting arrival must never become a
     * zero-duration leg, and a null boarding departure must never become
     * `Instant.DISTANT_PAST`. Stage B interpolation (shared with the
     * departure board) fills interior gaps and partial rows before this
     * point; rows it leaves null — leading/trailing gaps and backwards
     * anchor spans — skip the leg instead, with a reason. Callers treat a
     * null leg as "this journey does not exist".
     */
    private fun transitLeg(
        trip: Trip,
        board: StopTime,
        alight: StopTime,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
    ): Leg.Transit? {
        val scheduledDeparture = board.departureTime?.instantOn(serviceDate, effectiveZone)
        val scheduledArrival = alight.arrivalTime?.instantOn(serviceDate, effectiveZone)
        if (scheduledDeparture == null || scheduledArrival == null) {
            onNullTimeSkip?.invoke(
                "skipped leg with null stop time: trip=${trip.key.tripId} " +
                    "board=${board.stopKey.stopId} alight=${alight.stopKey.stopId} " +
                    "serviceDate=$serviceDate " +
                    "(departureTime=${board.departureTime?.toString() ?: "null"}, " +
                    "arrivalTime=${alight.arrivalTime?.toString() ?: "null"})",
            )
            return null
        }
        val update = updates.firstOrNull { it.tripKey == trip.key }
        // Join by stop_sequence first: a loop trip serves this stop twice
        // and the first stopId match is the wrong occurrence's delay. The
        // stopId match is only a fallback for feeds that omit the field
        // entirely; when the feed sends sequences but none matches this
        // board stop, the stop has no update rather than another
        // occurrence's delay.
        val boardUpdate = update?.stopTimeUpdates?.let { stopUpdates ->
            stopUpdates.firstOrNull { it.stopSequence == board.stopSequence }
                ?: if (stopUpdates.any { it.stopSequence != null }) null
                else stopUpdates.firstOrNull { it.stopKey == board.stopKey }
        }
        val ownDelay = boardUpdate?.departureDelaySeconds ?: boardUpdate?.arrivalDelaySeconds
        // M9: when the board stop is silent, carry the delay forward from
        // the latest earlier stop on this trip that carries one. A provider
        // statement at the board stop (SKIPPED/NO_DATA/UNSCHEDULED) wins
        // over propagation, as does the board stop's own delay.
        val delay = ownDelay ?: if (boardUpdate == null ||
            boardUpdate.scheduleRelationship == StopTimeRelationship.SCHEDULED
        ) {
            carriedBoardDelay(update, board)
        } else {
            null
        }
        val status = when {
            update == null -> RealtimeStatus.NO_DATA
            update.scheduleRelationship == ScheduleRelationship.CANCELED -> RealtimeStatus.CANCELED
            // Only a scheduled trip earns a delay-derived status. Added,
            // duplicated, replacement and unscheduled trips stay on the
            // printed schedule rather than rendering as live.
            update.scheduleRelationship != ScheduleRelationship.SCHEDULED -> RealtimeStatus.SCHEDULED
            delay == null -> RealtimeStatus.NO_DATA
            delay > 180 -> RealtimeStatus.DELAYED
            delay < -180 -> RealtimeStatus.EARLY
            delay == 0 -> RealtimeStatus.ON_TIME
            else -> RealtimeStatus.DELAYED
        }
        val departure = scheduledDeparture
        val arrival = scheduledArrival
        return Leg.Transit(
            agencyId = network.routesByKey[trip.routeKey]?.agencyId,
            routeKey = trip.routeKey,
            tripKey = trip.key,
            serviceDate = serviceDate,
            fromStopKey = board.stopKey,
            toStopKey = alight.stopKey,
            departure = departure,
            arrival = arrival,
            vehicleKey = update?.vehicleKey,
            realtimeStatus = status,
            delaySeconds = delay,
            scheduledDeparture = scheduledDeparture,
            scheduledArrival = scheduledArrival,
            duration = arrival - departure,
        )
    }

    /**
     * Delay carried forward to the board stop from earlier stops on the
     * same trip (audit M9 / Plan I): the delay of the latest earlier stop
     * that carries one, or null when nothing upstream does. Each earlier
     * stop's update is joined by stop_sequence first, stopId fallback —
     * the same rule as the board join in [transitLeg] — and only a
     * SCHEDULED update contributes; a SKIPPED/NO_DATA/UNSCHEDULED
     * statement upstream leaves the carried delay unchanged. Uses the
     * trip's template stop times from the network: frequency-shifted runs
     * share the template's order and sequences, which is all the walk
     * needs. Never crosses a trip boundary — the walk runs inside this
     * trip's single [update].
     */
    private fun carriedBoardDelay(update: TripUpdate?, board: StopTime): Int? {
        if (update == null) return null
        val rows = network.stopTimesFor(update.tripKey)
        val boardIndex = rows.indexOfFirst { it.stopSequence == board.stopSequence }
            .takeIf { it >= 0 }
            ?: rows.indexOfFirst { it.stopKey == board.stopKey }
        if (boardIndex < 0) return null
        var carried: Int? = null
        for (row in rows.subList(0, boardIndex)) {
            val stopUpdate = update.stopTimeUpdates.let { stopUpdates ->
                stopUpdates.firstOrNull { it.stopSequence == row.stopSequence }
                    ?: if (stopUpdates.any { it.stopSequence != null }) null
                    else stopUpdates.firstOrNull { it.stopKey == row.stopKey }
            } ?: continue
            if (stopUpdate.scheduleRelationship != StopTimeRelationship.SCHEDULED) continue
            (stopUpdate.departureDelaySeconds ?: stopUpdate.arrivalDelaySeconds)?.let { carried = it }
        }
        return carried
    }

    /**
     * Builds a walk leg anchored at a transit instant.
     *
     * [anchorIsEnd] = true means the walk must *finish* at [anchor] (origin
     * walk): the leg's start is `anchor - duration`, so the journey is only
     * catchable. false means the walk *starts* at [anchor] (destination walk).
     */
    private fun walkLeg(
        from: GeoPoint,
        to: GeoPoint,
        anchor: Instant,
        request: TripPlanRequest,
        anchorIsEnd: Boolean = false,
    ): Leg.WalkLeg? {
        val meters = haversineMeters(from, to)
        if (meters > request.maxWalkMeters) return null
        // Walk time goes through FootWalkModel (REA R7 / GraphHopper
        // foot model): the speed itself stays caller-controlled — the
        // request default of 1.35 m/s (4.86 km/h) sits 2.9% below
        // GraphHopper's 5 km/h mean — and no steps penalty can be known
        // here, because an access/egress walk runs between arbitrary
        // points with no pathway data. The steps penalty binds only on
        // transfer walks (see transferWalkSeconds).
        val seconds = FootWalkModel.walkSeconds(meters, request.walkSpeedMetersPerSecond)
        val start = if (anchorIsEnd) anchor - seconds.seconds else anchor
        return Leg.WalkLeg(from, to, start, seconds.seconds, meters, isStraightLine = true)
    }

    private data class Stoped(val stop: Stop, val meters: Double)

    /**
     * Stops within [maxMeters], nearest first, capped at [limit].
     *
     * The cap matters more than it looks: in a dense downtown a 2 km walk reaches
     * hundreds of stops, and every stop contributes its whole set of trips to the
     * search. Taking the closest few keeps the search tractable without changing
     * results in practice, since the nearest stops dominate the best journeys.
     */
    private fun nearestStops(
        point: GeoPoint,
        maxMeters: Double,
        limit: Int,
        checkCancelled: () -> Unit,
    ): List<Stoped> {
        checkCancelled()
        val matches = ArrayList<Stoped>()
        for (stop in network.stops) {
            checkCancelled()
            val meters = haversineMeters(point, stop.location)
            if (meters <= maxMeters) {
                matches += Stoped(stop, meters)
            }
        }
        matches.sortBy { it.meters }
        return if (matches.size <= limit) matches else matches.subList(0, limit).toList()
    }

    companion object {
        private const val MAX_TWO_TRANSFER_CANDIDATES = 120

        /**
         * Minimum boarding buffer, in seconds, applied to every transfer kind
         * in `earliestConnection` (audit M10 / Plan J). A departing trip is
         * never offered until at least this long after the rider alights,
         * even for a same-stop transfer where no walking is involved:
         * alighting and boarding still take time, and a 0-second connection
         * is not catchable.
         *
         * The book's default is 180 s; the smaller same-platform value
         * (60 s) is used here because the same-stop case this floor binds on
         * is a same-platform alight-and-board move, while the book's 180 s
         * covers general inter-station transfers, which already exceed 60 s
         * through their walking time. A feed `min_transfer_time` larger
         * than this floor still wins (it is added to the walking time).
         *
         * Realtime predictions never shrink this buffer: connection
         * feasibility is decided on the static timetable only, and the
         * predicted buffer on `TransferConnection` is informational.
         */
        internal const val DEFAULT_MIN_TRANSFER_SECONDS = 60L

        /**
         * Crow-flies transfer-walk safety factor (audit M14 / Plan N).
         *
         * Every transfer walk in [earliestConnection] is a great-circle
         * distance, and the book's underestimate for crow-flies walks is
         * 40–100% — the real walk is 1.4x to 2.0x the straight-line time.
         * 1.4 is the bottom of that range: the honest minimum correction,
         * not a guess at the top. It is also the largest factor that
         * keeps Plan J's acceptance tests green, and the margin is thin
         * by construction — the S2 → S4 walk is ~82 s crow-flies, so at
         * 1.4x it costs 115 s against the tests' 120 s / 180 s / 420 s
         * catchability bounds. 2.0x (the top of the range) was considered
         * and rejected for this interim: it would charge that same walk
         * 164 s and break all three of those tests, which encode
         * catchability the feed's own `min_transfer_time` values also
         * support. If real-street evidence ever justifies a larger
         * factor, those tests must be re-derived with it, not silently
         * re-timed. The full fix — a real pedestrian graph — is a Glenn
         * decision (D5); this factor is the interim that stops the
         * planner offering transfers no rider could actually make.
         */
        internal const val TRANSFER_WALK_SAFETY_FACTOR: Double = 1.4

        /**
         * A crow-flies transfer-walk duration with the safety factor
         * applied, rounded up so the factor never rounds the walk down.
         * Zero stays zero: a same-point transfer has no walk to inflate.
         */
        internal fun factoredTransferWalkSeconds(walkSeconds: Long): Long =
            ceil(walkSeconds * TRANSFER_WALK_SAFETY_FACTOR).toLong()

        private fun minInstant(a: Instant?, b: Instant?, c: Instant? = null): Instant? {
            var best = a
            if (b != null && (best == null || b < best)) best = b
            if (c != null && (best == null || c < best)) best = c
            return best
        }
    }
}

/**
 * Pareto-optimal result selection (audit M13 / Plan M).
 *
 * Replaces earliest-arrival-only ranking (`sortedBy { arrival }.take(maxJourneys)`),
 * under which five faster 1-transfer journeys crowded a slower 0-transfer
 * direct bus out of the result set entirely.
 *
 * A journey is dominated — and pruned — only when another journey beats it
 * on the trade-off the plan protects: strictly fewer transfers, arriving no
 * later, and walking no more. The two refinements over the audit's two-axis
 * wording are deliberate, and both are pinned by tests:
 *
 * - Strictly fewer transfers, not fewer-or-equal: same-transfer-count
 *   journeys never dominate each other, so later departures of one trip
 *   stay in the results. The planner's contract is next-departure results,
 *   not a RAPTOR earliest-arrival set — the audit's two-axis wording would
 *   prune every run but the earliest of each trip, and Plan D's frequency
 *   tests assert all three runs of one trip are returned.
 * - Walking is a third axis: a rider who walks 900 m to board a direct
 *   bus has not taken the same journey as a rider who boards at the
 *   origin and transfers. Without it, every transfer journey would be
 *   pruned whenever the connecting stop is walkable from the origin,
 *   which is most of the time inside a 2 km walk area.
 *
 * The search-time top-N cutoff (`journeyCutoff`, `maxCandidates`) is
 * untouched: dominance runs at selection time only, over whatever the
 * search found. The result is capped at [maxJourneys] with at least one
 * representative per transfer count present, so a slower 0-transfer
 * direct always survives when one exists.
 */
internal fun selectParetoOptimal(
    journeys: List<JourneyOption>,
    maxJourneys: Int,
): List<JourneyOption> {
    if (journeys.isEmpty() || maxJourneys <= 0) return emptyList()
    val nonDominated = journeys.filter { candidate ->
        journeys.none { other ->
            other !== candidate &&
                other.transferCount < candidate.transferCount &&
                other.arrival <= candidate.arrival &&
                other.walkMeters <= candidate.walkMeters
        }
    }.sortedBy { it.arrival }
    if (nonDominated.size <= maxJourneys) return nonDominated
    // Cap: reserve the earliest journey of each transfer count first, then
    // fill the remaining slots by arrival. (When maxJourneys is smaller
    // than the number of transfer counts present the cap wins — there are
    // not enough slots for every count — so the earliest arrivals fill it.)
    val representatives = mutableListOf<JourneyOption>()
    val seenCounts = mutableSetOf<Int>()
    for (journey in nonDominated) {
        if (seenCounts.add(journey.transferCount)) representatives += journey
    }
    val rest = nonDominated.filter { journey -> representatives.none { it === journey } }
    val chosen = if (representatives.size > maxJourneys) {
        nonDominated.take(maxJourneys)
    } else {
        representatives + rest.take(maxJourneys - representatives.size)
    }
    return chosen.sortedBy { it.arrival }
}

/** Total walked metres across a journey's walk legs (access + egress). */
private val JourneyOption.walkMeters: Double
    get() = legs.filterIsInstance<Leg.WalkLeg>().sumOf { it.meters }

fun haversineMeters(a: GeoPoint, b: GeoPoint): Double = GeoMath.distanceMeters(a, b)

internal fun near(a: Double, b: Double, tolerance: Double = 1e-6): Boolean = abs(a - b) < tolerance

/**
 * GraphHopper foot-model values, ported as a calibration table for
 * Metro's own walk-time computation (REA R7).
 *
 * Source: GraphHopper, Apache License 2.0, HEAD
 * `4a0064b41ef0bebb212bd1e14f35f451d6ddf94d` (2026-12-07):
 * - `core/src/main/resources/com/graphhopper/custom_models/foot.json`
 *   (priority rules)
 * - `core/src/main/java/com/graphhopper/routing/util/parsers/FootAverageSpeedParser.java`
 *   (53 lines: `MEAN_SPEED = 5`, `SLOW_SPEED = 2`, steps
 *   `MEAN_SPEED - 2`)
 *
 * What was ported — the VALUES and RULES, not the parser class. The
 * parser is tied to GraphHopper's `TagParser`/`EncodedValue`/
 * `EdgeIntAccess` machinery and does not drop into KMP `commonMain`;
 * the numbers below are a clean-room port with attribution, and the
 * parser class itself was deliberately NOT copied.
 *
 * Mapping — what each GraphHopper value became in Metro:
 * - MEAN 5 km/h: the reference walking speed ([meanSpeedMps]).
 *   Metro's request default is 1.35 m/s (4.86 km/h), 2.9% below it;
 *   the default is caller-controlled and left untouched, and every
 *   walk time is computed through [walkSeconds] so this model is the
 *   single home of walk-time math.
 * - STEPS 3 km/h (`MEAN_SPEED - 2` for `highway=steps`): applied as
 *   the ratio [STEPS_SPEED_FACTOR] (3/5) to the rider's own speed,
 *   so a user-set speed is preserved while the relative penalty
 *   applies. It binds only where Metro KNOWS a walk uses steps: a
 *   transfer between two stops linked by a `pathways.txt` row with
 *   `pathway_mode` 2 (stairs) — see [usesSteps] and
 *   `StaticNetworkPlanner.transferWalkSeconds`. Access/egress walks
 *   have no pathway data (arbitrary origin/destination points), so
 *   no steps penalty can be known there.
 * - SLOW 2 km/h (`sac_scale` other than `hiking`): ported as
 *   [slowSpeedMps] for the table, but NOT applied — Metro has no
 *   hiking-trail data (no `sac_scale` equivalent in GTFS), so there
 *   is no walk it could slow.
 * - Priority factors from `foot.json` ([SIDEWALK_RESCUE_FACTOR]
 *   1.1, [SIDEPATH_FACTOR] 0.5, [MTB_FACTOR] 0.7, [FERRY_FACTOR]
 *   0.5, `NO` → [EXCLUDED_PRIORITY] 0): ported as named constants
 *   for the mapping, but NOT applied — every one of them keys off
 *   per-edge OSM data (sidewalk presence, road access, mtb rating,
 *   ferry edges) and Metro has no pedestrian graph; a straight-line
 *   radius walk has no edges to attach them to. The same reason
 *   keeps the 2,000 m walk radius (`TripPlanRequest.maxWalkMeters`):
 *   it is a search bound, not a speed, and none of the values
 *   replaces it.
 *
 * Pure arithmetic over distances, in `commonMain` so it compiles on
 * every target, with no GraphHopper dependency.
 */
object FootWalkModel {
    /** GraphHopper `FootAverageSpeedParser.MEAN_SPEED`, km/h. */
    const val MEAN_SPEED_KMH: Double = 5.0

    /** GraphHopper `FootAverageSpeedParser.SLOW_SPEED`, km/h. */
    const val SLOW_SPEED_KMH: Double = 2.0

    /** GraphHopper steps speed: `MEAN_SPEED - 2` for `highway=steps`, km/h. */
    const val STEPS_SPEED_KMH: Double = 3.0

    /** `foot.json`: a mapped sidewalk rescues an avoided road, ×1.1. Ported, not applied (no edge data). */
    const val SIDEWALK_RESCUE_FACTOR: Double = 1.1

    /** `foot.json`: `foot_road_access == USE_SIDEPATH`, ×0.5. Ported, not applied (no edge data). */
    const val SIDEPATH_FACTOR: Double = 0.5

    /** `foot.json`: `mtb_rating > 3`, ×0.7. Ported, not applied (no edge data). */
    const val MTB_FACTOR: Double = 0.7

    /** `foot.json`: `road_environment == FERRY`, ×0.5. Ported, not applied (no ferry legs). */
    const val FERRY_FACTOR: Double = 0.5

    /**
     * `foot.json`: `!foot_access || hike_rating >= 2` and
     * `foot_road_access == NO` → priority 0 (excluded). Ported, not
     * applied (no edge data; `transfers.txt` NO_TRANSFER pairs are
     * already excluded upstream in `earliestConnection`).
     */
    const val EXCLUDED_PRIORITY: Double = 0.0

    /**
     * Steps speed as a fraction of the mean speed (3/5): the
     * GraphHopper steps penalty, speed-relative, so it applies to
     * the rider's own speed rather than imposing GraphHopper's
     * absolute 3 km/h on a rider who walks faster or slower.
     */
    const val STEPS_SPEED_FACTOR: Double = 0.6

    /** Mean walking speed in m/s (5 km/h). */
    val meanSpeedMps: Double get() = MEAN_SPEED_KMH * 1_000.0 / 3_600.0

    /** Slow walking speed in m/s (2 km/h). Ported for the table; not applied (see above). */
    val slowSpeedMps: Double get() = SLOW_SPEED_KMH * 1_000.0 / 3_600.0

    /** Steps walking speed in m/s (3 km/h). */
    val stepsSpeedMps: Double get() = STEPS_SPEED_KMH * 1_000.0 / 3_600.0

    /** Whole seconds to walk [meters] at [speedMps] (truncated, never negative). */
    fun walkSeconds(meters: Double, speedMps: Double): Long =
        (meters / speedMps).toLong().coerceAtLeast(0)

    /**
     * Whole seconds to walk [meters] over steps at [speedMps]: the
     * rider's own speed slowed by [STEPS_SPEED_FACTOR] (GraphHopper
     * steps 3 km/h against mean 5 km/h). Truncated, never negative.
     */
    fun stepsWalkSeconds(meters: Double, speedMps: Double): Long =
        (meters / (speedMps * STEPS_SPEED_FACTOR)).toLong().coerceAtLeast(0)

    /**
     * True when the link between two stops is (at least partly)
     * stairs: some connecting pathway has `pathway_mode` 2 or a
     * stair count, and NO connecting pathway is step-free. The
     * step-free escape mirrors [Pathway.isStepFree]: stairs beside
     * an elevator mean the rider takes the elevator, so no steps
     * penalty. An empty list (no pathway data) is unknown, not
     * steps — the same only-explicit-evidence rule as the step-free
     * gate. An escalator alone is not steps either: it moves the
     * rider, and GraphHopper's steps rule is `highway=steps` only.
     */
    fun usesSteps(pathways: List<Pathway>): Boolean {
        if (pathways.isEmpty()) return false
        if (pathways.any { it.isStepFree }) return false
        return pathways.any { it.mode == Pathway.MODE_STAIRS || (it.stairCount ?: 0) > 0 }
    }
}
