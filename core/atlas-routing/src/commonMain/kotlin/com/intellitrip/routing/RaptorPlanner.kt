// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.Pathway
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceCalendar
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.StopTimeRelationship
import com.intellitrip.domain.TransferConfidence
import com.intellitrip.domain.TransferConnection
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.domain.TripUpdate
import com.intellitrip.domain.interpolateStopTimes
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Injectable timetable-row seam for [RaptorPlanner] (MP-05 / ADR-008).
 *
 * Defaults to static interpolated stop times today; future predicted-time
 * rounds can plug in here without rewriting the RAPTOR engine.
 */
internal fun interface RaptorTimeAccessor {
    fun timesFor(tripKey: TripKey): List<StopTime>
}

/**
 * Round-based RAPTOR planner over the pattern-grouped network (D5 Phase B;
 * see `docs/blueprints/MP-05-planner.md` and ADR-008).
 *
 * Unlike [StaticNetworkPlanner]'s candidate enumeration, this scans each
 * route pattern once per round: a round is one additional transit leg, so
 * journeys with 3+ transfers are found without candidate caps or a
 * search-time top-N cutoff. Frequency trips board by closed-form headway
 * arithmetic (no run materialization). Footpaths relax between rounds.
 *
 * Each origin access stop runs its own lightweight label pass over the
 * pre-compiled pattern columns so a long direct walk to a downstream stop
 * never suppresses a shorter-walk transfer chain on the walking Pareto axis.
 *
 * Kept internal and off the default path in Phase B: the app still
 * constructs [StaticNetworkPlanner] until Phase C cutover proves parity.
 *
 * @property lastRounds maximum rounds executed by any origin pass in the most
 *   recent plan; the G3 gate asserts on it (never read by production code).
 */
internal class RaptorPlanner(
    private val network: RoutingNetwork,
    private val agencyZone: TimeZone = TimeZone.of("America/Chicago"),
    private val maxJourneys: Int = 5,
    private val departureWindowMinutes: Long = 180,
    private val maxStopsPerEnd: Int = 12,
    override val providerId: String = "raptor",
    private val onNullTimeSkip: ((String) -> Unit)? = null,
    /**
     * Expected-case frequency boarding (R5 half-headway, see
     * [averageCaseFrequencyDepartureTime]): when true, a frequency trip's
     * boarding time is the expected wait (half a headway after the later of
     * the ready time and the window start) instead of the next timetabled
     * run. Intended for average-case analysis surfaces, not rider
     * itineraries: the value can fall between real runs. Default false
     * keeps earliest-arrival semantics exactly as before.
     */
    private val averageCaseFrequencyBoarding: Boolean = false,
    private val timeAccessor: RaptorTimeAccessor? = null,
) : RoutingProvider {

    /** Rounds executed by the most recent plan; the G3 gate asserts on it. */
    internal var lastRounds: Int = 0
        private set

    private val effectiveZone: TimeZone get() = network.agencyZone(agencyZone)

    private val calendar = ServiceCalendar(network.calendars, network.calendarDates, network.activeServiceDates)

    private val timesMemo = HashMap<TripKey, List<StopTime>>()

    private fun timesOf(tripKey: TripKey): List<StopTime> = timesMemo.getOrPut(tripKey) {
        val raw = timeAccessor?.timesFor(tripKey)
            ?: interpolateStopTimes(network.stopTimesFor(tripKey)) { stopKey ->
                network.stopsByKey[stopKey]?.location
            }.stopTimes
        if (isSortedBySequence(raw)) raw else raw.sortedBy { it.stopSequence }
    }

    private fun isSortedBySequence(rows: List<StopTime>): Boolean {
        for (i in 1 until rows.size) {
            if (rows[i].stopSequence < rows[i - 1].stopSequence) return false
        }
        return true
    }

    private class CompiledTrip(
        val trip: Trip,
        val arrivals: IntArray,
        val departures: IntArray,
        val sequences: IntArray,
        val pickupTypes: IntArray,
        val dropOffTypes: IntArray,
        val firstDeparture: Int,
        val minTime: Int,
        val maxTime: Int,
        val hasTimeRange: Boolean,
        val frequencies: List<Frequency>,
        val hasScheduleBasedFrequency: Boolean,
    )

    private class CompiledPattern(
        val pattern: RoutePattern,
        val trips: Array<CompiledTrip>,
    )

    private class CompiledIndex(
        val table: PatternTable,
        val patterns: Array<CompiledPattern>,
        val explicitStaySeated: Set<Pair<TripKey, TripKey>>,
        val staySeatedVetoes: Set<Pair<TripKey, TripKey>>,
    )

    private val compiled: CompiledIndex by lazy { buildCompiledIndex() }

    private fun buildCompiledIndex(): CompiledIndex {
        val table = PatternTable.build(network.trips, network.trips.flatMap { timesOf(it.key) })
        val patterns = Array(table.patterns.size) { patternId ->
            val pattern = table.patterns[patternId]
            val stopCount = pattern.stopKeys.size
            val compiledTrips = ArrayList<CompiledTrip>(table.tripKeysByPattern[patternId].size)
            for (tripKey in table.tripKeysByPattern[patternId]) {
                val trip = network.tripsByKey[tripKey] ?: continue
                val rows = timesOf(tripKey)
                if (rows.size != stopCount) continue
                val arrivals = IntArray(stopCount)
                val departures = IntArray(stopCount)
                val sequences = IntArray(stopCount)
                val pickupTypes = IntArray(stopCount)
                val dropOffTypes = IntArray(stopCount)
                var minTime = Int.MAX_VALUE
                var maxTime = Int.MIN_VALUE
                var stopMismatch = false
                for (i in 0 until stopCount) {
                    val row = rows[i]
                    if (row.stopKey != pattern.stopKeys[i]) {
                        stopMismatch = true
                        break
                    }
                    val arr = (row.arrivalTime ?: row.departureTime)?.secondsSinceServiceDayStart ?: NO_TIME
                    val dep = (row.departureTime ?: row.arrivalTime)?.secondsSinceServiceDayStart ?: NO_TIME
                    arrivals[i] = arr
                    departures[i] = dep
                    sequences[i] = row.stopSequence
                    pickupTypes[i] = row.pickupType ?: -1
                    dropOffTypes[i] = row.dropOffType ?: -1
                    row.arrivalTime?.secondsSinceServiceDayStart?.let { s ->
                        if (s < minTime) minTime = s
                        if (s > maxTime) maxTime = s
                    }
                    row.departureTime?.secondsSinceServiceDayStart?.let { s ->
                        if (s < minTime) minTime = s
                        if (s > maxTime) maxTime = s
                    }
                }
                if (stopMismatch) continue
                val freqs = network.frequenciesByTrip[tripKey].orEmpty()
                compiledTrips += CompiledTrip(
                    trip = trip,
                    arrivals = arrivals,
                    departures = departures,
                    sequences = sequences,
                    pickupTypes = pickupTypes,
                    dropOffTypes = dropOffTypes,
                    firstDeparture = if (stopCount > 0) departures[0] else NO_TIME,
                    minTime = minTime,
                    maxTime = maxTime,
                    hasTimeRange = minTime <= maxTime,
                    frequencies = freqs,
                    hasScheduleBasedFrequency = freqs.any { it.isScheduleBased },
                )
            }
            CompiledPattern(pattern, compiledTrips.toTypedArray())
        }
        val explicitStaySeated = HashSet<Pair<TripKey, TripKey>>()
        val staySeatedVetoes = HashSet<Pair<TripKey, TripKey>>()
        for (transfer in network.transfers) {
            val fromTrip = transfer.fromTripKey ?: continue
            val toTrip = transfer.toTripKey ?: continue
            when (transfer.type) {
                TransferType.STAY_SEATED -> explicitStaySeated += (fromTrip to toTrip)
                TransferType.STAY_SEATED_NOT_ALLOWED -> staySeatedVetoes += (fromTrip to toTrip)
                else -> Unit
            }
        }
        return CompiledIndex(table, patterns, explicitStaySeated, staySeatedVetoes)
    }

    override suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> {
        val callerContext = coroutineContext
        callerContext.ensureActive()
        return planInternal(request, emptyList()) { callerContext.ensureActive() }
    }

    /** Realtime-aware variant mirroring [StaticNetworkPlanner.planWithRealtime]. */
    suspend fun planWithRealtime(
        request: TripPlanRequest,
        updates: List<TripUpdate>,
    ): ProviderResult<List<JourneyOption>> {
        val callerContext = coroutineContext
        callerContext.ensureActive()
        return planInternal(request, updates) { callerContext.ensureActive() }
    }

    private fun planInternal(
        request: TripPlanRequest,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): ProviderResult<List<JourneyOption>> {
        lastRounds = 0
        val earliest = request.departAt ?: Clock.System.now() + 60.seconds
        val originStops = nearestStops(request.origin, request.maxWalkMeters, checkCancelled)
        val destinationStops = nearestStops(request.destination, request.maxWalkMeters, checkCancelled)
        if (originStops.isEmpty() || destinationStops.isEmpty()) {
            val missing = buildList {
                add("stops-within-walk-limit")
                if (originStops.isEmpty()) add("no-origin-stops-within-walk-limit")
                if (destinationStops.isEmpty()) add("no-destination-stops-within-walk-limit")
            }
            return ProviderResult.PartialResult(emptyList(), missing, freshness())
        }

        val accessPoints = originStops.mapNotNull { stop ->
            if (!stepFreeAllowsStop(stop.key, request)) return@mapNotNull null
            val meters = haversineMeters(request.origin, stop.location)
            val walkSeconds = FootWalkModel.walkSeconds(meters, request.walkSpeedMetersPerSecond).toInt()
            AccessPoint(stop, meters, walkSeconds)
        }
        val eligibleDestinations = destinationStops.filter { stepFreeAllowsStop(it.key, request) }
        if (accessPoints.isEmpty() || eligibleDestinations.isEmpty()) {
            return ProviderResult.Success(emptyList(), freshness())
        }

        val destinationByKey = eligibleDestinations.associateBy { it.key }
        val footpaths = footpathsFor(request)
        val allServiceKeys = network.trips.mapTo(HashSet()) { it.serviceKey }
        val departDate = earliest.toLocalDateTime(effectiveZone).date
        val searchDates = listOf(
            departDate.minus(1, DateTimeUnit.DAY),
            departDate,
            departDate.plus(1, DateTimeUnit.DAY),
        )
        val activeServicesByDate = HashMap<LocalDate, Set<ServiceKey>>(4)
        for (date in searchDates + departDate.plus(2, DateTimeUnit.DAY)) {
            activeServicesByDate[date] = calendar.servicesOn(date, allServiceKeys)
        }

        val rawOptions = ArrayList<JourneyOption>()
        for (serviceDate in searchDates) {
            val activeToday = activeServicesByDate[serviceDate].orEmpty()
            if (activeToday.isEmpty()) continue
            val nextServiceDate = serviceDate.plus(1, DateTimeUnit.DAY)
            val activeNext = activeServicesByDate[nextServiceDate].orEmpty()
            for (access in accessPoints) {
                rawOptions += searchForOrigin(
                    request = request,
                    access = access,
                    destinationByKey = destinationByKey,
                    footpaths = footpaths,
                    serviceDate = serviceDate,
                    nextServiceDate = nextServiceDate,
                    activeToday = activeToday,
                    activeNext = activeNext,
                    earliest = earliest,
                    updates = updates,
                    checkCancelled = checkCancelled,
                )
            }
        }
        checkCancelled()

        val deduped = rawOptions.distinctBy { physicalJourneyKey(it) }.sortedBy { it.arrival }
        val arriveBy = request.arriveBy
        if (arriveBy != null) {
            val feasible = deduped.filter { it.arrival <= arriveBy }
            if (feasible.isEmpty() && deduped.isNotEmpty()) {
                return ProviderResult.PartialResult(emptyList(), listOf("arrive-by-unachievable"), freshness())
            }
            return ProviderResult.Success(selectParetoOptimal(feasible, maxJourneys), freshness())
        }
        return ProviderResult.Success(selectParetoOptimal(deduped, maxJourneys), freshness())
    }

    private fun freshness(): FreshnessMetadata = FreshnessMetadata(
        sourceTimestamp = network.metadata.fetchedAt,
        fetchedAt = Clock.System.now(),
        age = (Clock.System.now() - network.metadata.fetchedAt).let { if (it.isNegative()) Duration.ZERO else it },
        providerId = providerId,
    )

    // -----------------------------------------------------------------------
    // One (serviceDate, accessStop) RAPTOR pass
    // -----------------------------------------------------------------------

    private class AccessPoint(val stop: Stop, val meters: Double, val walkSeconds: Int)

    private class BoardedRun(
        val compiledTrip: CompiledTrip,
        val delta: Int,
        val boardPos: Int,
        val boardDepartureInFrame: Int,
        val boardPrevRound: Int,
        val rideServiceDate: LocalDate,
        val anchorOffset: Int,
    ) {
        fun departureAt(pos: Int): Int {
            val base = compiledTrip.departures[pos]
            return if (base == NO_TIME) NO_TIME else base + delta
        }
    }

    /** True when [departureInFrame] at [pos] beats the currently boarded run. */
    private fun BoardedRun?.beats(departureInFrame: Int, pos: Int): Boolean {
        if (this == null) return true
        val existing = departureAt(pos)
        return existing == NO_TIME || departureInFrame < existing
    }

    private sealed interface ParentStep {
        class Ride(
            val tripKey: TripKey,
            val boardStop: StopKey,
            val alightStop: StopKey,
            val departureSeconds: Int,
            val arrivalSeconds: Int,
            val boardSequence: Int,
            val alightSequence: Int,
            val prevRound: Int,
            val rideServiceDate: LocalDate,
        ) : ParentStep

        class Foot(
            val fromStop: StopKey,
            val toStop: StopKey,
            val walkSeconds: Int,
            val fromRide: Ride,
        ) : ParentStep
    }

    private class SearchState(rounds: Int) {
        /** Earliest label overall (access, transit, footpath) — used for boarding. */
        val best = HashMap<StopKey, Int>()
        val achievedRound = HashMap<StopKey, Int>()

        /**
         * Earliest pure-transit alighting per round (never overwritten by
         * footpaths), so destination egress always starts at a real transit
         * alighting stop.
         */
        val roundTransitArrival = Array(rounds + 1) { HashMap<StopKey, Int>() }
        val roundTransitParent = Array(rounds + 1) { HashMap<StopKey, ParentStep.Ride>() }

        /** Winning parent (transit Ride or post-transit Foot) per round. */
        val parents = Array(rounds + 1) { HashMap<StopKey, ParentStep>() }
    }

    private fun searchForOrigin(
        request: TripPlanRequest,
        access: AccessPoint,
        destinationByKey: Map<StopKey, Stop>,
        footpaths: Map<StopKey, List<FootEdge>>,
        serviceDate: LocalDate,
        nextServiceDate: LocalDate,
        activeToday: Set<ServiceKey>,
        activeNext: Set<ServiceKey>,
        earliest: Instant,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): List<JourneyOption> {
        checkCancelled()
        val index = compiled
        val table = index.table
        val originOrdinal = table.stopOrdinal(access.stop.key)
        if (originOrdinal < 0) return emptyList()

        val zone = effectiveZone
        val dayStart = GtfsServiceTime.instantOn(0, serviceDate, zone)
        val nextDayStart = GtfsServiceTime.instantOn(0, nextServiceDate, zone)
        val nextDateAnchorDeltaSeconds = (nextDayStart - dayStart).inWholeSeconds.toInt()
        val windowSeconds = (departureWindowMinutes * 60L).toInt()
        val rawEarliestSeconds = (earliest - dayStart).inWholeSeconds.toInt()
        val firstLegHorizonSeconds = ((earliest + windowSeconds.seconds) - dayStart).inWholeSeconds.toInt()
        if (firstLegHorizonSeconds < 0) return emptyList()

        val maxTransfers = request.maxTransfers ?: 1
        val rounds = maxTransfers + 1
        val state = SearchState(rounds)

        val initialBoardSeconds = maxOf(0, rawEarliestSeconds + access.walkSeconds)
        state.best[access.stop.key] = initialBoardSeconds
        state.achievedRound[access.stop.key] = 0

        val reachable = HashSet<StopKey>()
        reachable += access.stop.key

        var originRounds = 0
        for (round in 1..rounds) {
            checkCancelled()
            val marked = reachable.toList()
            if (marked.isEmpty()) break
            originRounds = round
            reachable.clear()

            // Snapshot previous-round labels so intra-round pattern updates
            // never allow k+1 transit legs to sneak into round k.
            val prevBest = HashMap(state.best)
            val prevAchievedRound = HashMap(state.achievedRound)

            val patterns = LinkedHashSet<Int>()
            for (stop in marked) {
                val ordinal = table.stopOrdinal(stop)
                if (ordinal < 0) continue
                for (i in table.stopPatternOffsets[ordinal] until table.stopPatternOffsets[ordinal + 1]) {
                    patterns += table.stopPatterns[i]
                }
            }
            val transitImproved = HashSet<StopKey>()
            for (patternId in patterns) {
                checkCancelled()
                scanPattern(
                    compiledPattern = index.patterns[patternId],
                    round = round,
                    serviceDate = serviceDate,
                    nextServiceDate = nextServiceDate,
                    nextDateAnchorDeltaSeconds = nextDateAnchorDeltaSeconds,
                    activeToday = activeToday,
                    activeNext = activeNext,
                    firstLegHorizonSeconds = firstLegHorizonSeconds,
                    windowSeconds = windowSeconds,
                    request = request,
                    prevBest = prevBest,
                    prevAchievedRound = prevAchievedRound,
                    state = state,
                    transitImproved = transitImproved,
                )
            }
            reachable.addAll(transitImproved)

            // Relax footpaths only from stops newly improved by transit in this
            // round, so footpaths never chain (Foot -> Foot).
            if (round < rounds) {
                for (stop in transitImproved) {
                    val ride = state.roundTransitParent[round][stop] ?: continue
                    val arrivalInFrame = state.roundTransitArrival[round][stop] ?: continue
                    for (edge in footpaths[stop].orEmpty()) {
                        if (!stepFreeAllowsStop(edge.target, request)) continue
                        val candidate = arrivalInFrame + edge.seconds
                        val current = state.best[edge.target] ?: Int.MAX_VALUE
                        if (candidate < current) {
                            state.best[edge.target] = candidate
                            state.achievedRound[edge.target] = round
                            state.parents[round][edge.target] = ParentStep.Foot(stop, edge.target, edge.seconds, ride)
                            reachable += edge.target
                        }
                    }
                }
            }
        }
        if (originRounds > lastRounds) lastRounds = originRounds

        val journeys = ArrayList<JourneyOption>()
        for (round in 1..rounds) {
            val roundArrivals = state.roundTransitArrival[round]
            if (roundArrivals.isEmpty()) continue
            for ((destinationKey, destinationStop) in destinationByKey) {
                val secondsInFrame = roundArrivals[destinationKey] ?: continue
                val journey = buildJourney(
                    destinationStop = destinationStop,
                    round = round,
                    state = state,
                    access = access,
                    request = request,
                    updates = updates,
                    checkCancelled = checkCancelled,
                ) ?: continue
                // Guard against stale prior-day searches: first leg must depart
                // at or after the rider's arrival at the boarding stop and
                // within the departure window.
                val firstTransit = journey.legs.filterIsInstance<Leg.Transit>().firstOrNull() ?: continue
                val firstReady = earliest + access.walkSeconds.seconds
                if (firstTransit.departure < firstReady) continue
                if (firstTransit.departure > earliest + windowSeconds.seconds) continue
                if (secondsInFrame >= 0) {
                    journeys += journey
                }
            }
        }
        return journeys
    }

    // -----------------------------------------------------------------------
    // Pattern scan
    // -----------------------------------------------------------------------

    private fun scanPattern(
        compiledPattern: CompiledPattern,
        round: Int,
        serviceDate: LocalDate,
        nextServiceDate: LocalDate,
        nextDateAnchorDeltaSeconds: Int,
        activeToday: Set<ServiceKey>,
        activeNext: Set<ServiceKey>,
        firstLegHorizonSeconds: Int,
        windowSeconds: Int,
        request: TripPlanRequest,
        prevBest: Map<StopKey, Int>,
        prevAchievedRound: Map<StopKey, Int>,
        state: SearchState,
        transitImproved: MutableSet<StopKey>,
    ) {
        val pattern = compiledPattern.pattern
        val stops = pattern.stopKeys
        var boarded: BoardedRun? = null
        for (pos in stops.indices) {
            val stop = stops[pos]
            boarded?.let { run ->
                if (pos > run.boardPos) {
                    val dropOff = run.compiledTrip.dropOffTypes[pos]
                    val arrivalBase = run.compiledTrip.arrivals[pos]
                    if (dropOff != 1 && stepFreeAllowsStop(stop, request)) {
                        if (arrivalBase == NO_TIME) {
                            onNullTimeSkip?.invoke(
                                "skipped RAPTOR alighting with no arrival time: " +
                                    "trip=${run.compiledTrip.trip.key.tripId} stop=${stop.stopId} " +
                                    "serviceDate=${run.rideServiceDate}",
                            )
                        } else {
                            val shifted = arrivalBase + run.delta
                            if (shifted >= run.boardDepartureInFrame) {
                                val step = ParentStep.Ride(
                                    tripKey = run.compiledTrip.trip.key,
                                    boardStop = stops[run.boardPos],
                                    alightStop = stop,
                                    departureSeconds = run.boardDepartureInFrame - run.anchorOffset,
                                    arrivalSeconds = shifted - run.anchorOffset,
                                    boardSequence = run.compiledTrip.sequences[run.boardPos],
                                    alightSequence = run.compiledTrip.sequences[pos],
                                    prevRound = run.boardPrevRound,
                                    rideServiceDate = run.rideServiceDate,
                                )
                                if (shifted < (state.roundTransitArrival[round][stop] ?: Int.MAX_VALUE)) {
                                    state.roundTransitArrival[round][stop] = shifted
                                    state.roundTransitParent[round][stop] = step
                                }
                                if (shifted < (state.best[stop] ?: Int.MAX_VALUE)) {
                                    state.best[stop] = shifted
                                    state.achievedRound[stop] = round
                                    state.parents[round][stop] = step
                                    transitImproved += stop
                                }
                            }
                        }
                    }
                }
            }

            val baseLabel = prevBest[stop] ?: continue
            val prevRound = prevAchievedRound[stop] ?: 0
            val prevStep = if (prevRound > 0) state.parents[prevRound][stop] else null
            val arrivingRide = if (round > 1 && prevStep is ParentStep.Ride && prevStep.alightStop == stop) {
                prevStep
            } else {
                null
            }
            val normalBoardReady = if (arrivingRide != null) {
                baseLabel + MIN_BOARDING_BUFFER_SECONDS
            } else {
                baseLabel
            }

            val candidate = earliestBoarding(
                compiledPattern = compiledPattern,
                pos = pos,
                round = round,
                baseLabel = baseLabel,
                normalBoardReady = normalBoardReady,
                prevRound = prevRound,
                arrivingRide = arrivingRide,
                serviceDate = serviceDate,
                nextServiceDate = nextServiceDate,
                nextDateAnchorDeltaSeconds = nextDateAnchorDeltaSeconds,
                activeToday = activeToday,
                activeNext = activeNext,
                firstLegHorizonSeconds = firstLegHorizonSeconds,
                windowSeconds = windowSeconds,
                request = request,
            ) ?: continue

            val current = boarded
            if (current == null) {
                boarded = candidate
            } else {
                val existing = current.departureAt(pos)
                val fresh = candidate.departureAt(pos)
                if (existing == NO_TIME || (fresh != NO_TIME && fresh < existing)) {
                    boarded = candidate
                }
            }
        }
    }

    /**
     * Earliest run of any active trip on [compiledPattern] departing [pos] at
     * or after the applicable readiness time. Checks [serviceDate] in all
     * rounds and [nextServiceDate] (shifted by [nextDateAnchorDeltaSeconds]) in
     * transfer rounds (`round >= 2`) for cross-date overnight connections (#61).
     */
    private fun earliestBoarding(
        compiledPattern: CompiledPattern,
        pos: Int,
        round: Int,
        baseLabel: Int,
        normalBoardReady: Int,
        prevRound: Int,
        arrivingRide: ParentStep.Ride?,
        serviceDate: LocalDate,
        nextServiceDate: LocalDate,
        nextDateAnchorDeltaSeconds: Int,
        activeToday: Set<ServiceKey>,
        activeNext: Set<ServiceKey>,
        firstLegHorizonSeconds: Int,
        windowSeconds: Int,
        request: TripPlanRequest,
    ): BoardedRun? {
        val stop = compiledPattern.pattern.stopKeys[pos]
        if (!stepFreeAllowsStop(stop, request)) return null

        var best: BoardedRun? = null
        val checkNextDate = round >= 2 && activeNext.isNotEmpty()
        for (compiledTrip in compiledPattern.trips) {
            val trip = compiledTrip.trip
            if (!stepFreeAllowsTrip(trip, request)) continue
            if (compiledTrip.pickupTypes[pos] == 1) continue
            val template = compiledTrip.departures[pos]
            if (template == NO_TIME) continue

            if (trip.serviceKey in activeToday) {
                best = considerTripOnDate(
                    compiledTrip = compiledTrip,
                    pos = pos,
                    round = round,
                    baseLabel = baseLabel,
                    normalBoardReady = normalBoardReady,
                    prevRound = prevRound,
                    arrivingRide = arrivingRide,
                    connectionDate = serviceDate,
                    anchorOffset = 0,
                    isNextDate = false,
                    firstLegHorizonSeconds = firstLegHorizonSeconds,
                    windowSeconds = windowSeconds,
                    template = template,
                    currentBest = best,
                )
            }
            if (checkNextDate && trip.serviceKey in activeNext) {
                best = considerTripOnDate(
                    compiledTrip = compiledTrip,
                    pos = pos,
                    round = round,
                    baseLabel = baseLabel,
                    normalBoardReady = normalBoardReady,
                    prevRound = prevRound,
                    arrivingRide = arrivingRide,
                    connectionDate = nextServiceDate,
                    anchorOffset = nextDateAnchorDeltaSeconds,
                    isNextDate = true,
                    firstLegHorizonSeconds = firstLegHorizonSeconds,
                    windowSeconds = windowSeconds,
                    template = template,
                    currentBest = best,
                )
            }
        }
        return best
    }

    private fun considerTripOnDate(
        compiledTrip: CompiledTrip,
        pos: Int,
        round: Int,
        baseLabel: Int,
        normalBoardReady: Int,
        prevRound: Int,
        arrivingRide: ParentStep.Ride?,
        connectionDate: LocalDate,
        anchorOffset: Int,
        isNextDate: Boolean,
        firstLegHorizonSeconds: Int,
        windowSeconds: Int,
        template: Int,
        currentBest: BoardedRun?,
    ): BoardedRun? {
        val trip = compiledTrip.trip
        if (arrivingRide != null &&
            arrivingRide.tripKey == trip.key &&
            arrivingRide.rideServiceDate == connectionDate
        ) {
            return currentBest
        }
        val staySeated = arrivingRide != null &&
            canStaySeated(arrivingRide.tripKey, arrivingRide.rideServiceDate, trip, connectionDate)
        val requiredInFrame = if (staySeated) baseLabel else normalBoardReady
        val requiredInDate = requiredInFrame - anchorOffset
        var best = currentBest

        fun acceptCandidate(runDeltaInDate: Int, departureInDate: Int) {
            val departureInFrame = departureInDate + anchorOffset
            if (round == 1 && departureInFrame > firstLegHorizonSeconds) return
            if (isNextDate && departureInFrame - baseLabel > windowSeconds) return
            if (departureInFrame >= requiredInFrame && best.beats(departureInFrame, pos)) {
                best = BoardedRun(
                    compiledTrip = compiledTrip,
                    delta = anchorOffset + runDeltaInDate,
                    boardPos = pos,
                    boardDepartureInFrame = departureInFrame,
                    boardPrevRound = prevRound,
                    rideServiceDate = connectionDate,
                    anchorOffset = anchorOffset,
                )
            }
        }

        val freqs = compiledTrip.frequencies
        if (freqs.isEmpty()) {
            if (template >= requiredInDate) {
                acceptCandidate(0, template)
            }
            return best
        }

        val firstDeparture = compiledTrip.firstDeparture
        if (firstDeparture == NO_TIME) return best
        if (compiledTrip.hasScheduleBasedFrequency && template >= requiredInDate) {
            acceptCandidate(0, template)
        }
        for (freq in freqs) {
            if (freq.isScheduleBased) continue
            val headway = freq.headwaySeconds
            if (headway <= 0) continue
            val windowStart = freq.startTime.secondsSinceServiceDayStart
            val windowEnd = freq.endTime.secondsSinceServiceDayStart
            val stopOffset = template - firstDeparture
            if (averageCaseFrequencyBoarding) {
                val average = averageCaseFrequencyDepartureTime(
                    earliestTime = requiredInDate,
                    frequencyStartTimeAtStop = windowStart + stopOffset,
                    frequencyEndTimeAtStop = windowEnd + stopOffset,
                    headwaySeconds = headway,
                )
                if (average >= 0) {
                    val delta = average - template
                    val withinDomain = !compiledTrip.hasTimeRange ||
                        (compiledTrip.minTime + delta >= 0 && compiledTrip.maxTime + delta <= GtfsServiceTime.MAX_SECONDS)
                    if (withinDomain) {
                        acceptCandidate(delta, average)
                    }
                }
                continue
            }
            val base = windowStart - firstDeparture
            val needed = requiredInDate - template - base
            var n = if (needed <= 0) 0L else ceilDiv(needed.toLong(), headway.toLong())
            var count = 0
            while (count < MAX_FREQUENCY_RUNS) {
                val delta = base + n * headway
                val runStart = delta + firstDeparture
                if (runStart > windowEnd) break
                if (runStart >= windowStart) {
                    val withinDomain = !compiledTrip.hasTimeRange ||
                        (compiledTrip.minTime + delta >= 0 && compiledTrip.maxTime + delta <= GtfsServiceTime.MAX_SECONDS)
                    val departureInDate = (template + delta).toInt()
                    if (withinDomain && departureInDate >= requiredInDate) {
                        acceptCandidate(delta.toInt(), departureInDate)
                    }
                    break
                }
                n++
                count++
            }
        }
        return best
    }

    private fun canStaySeated(
        fromTripKey: TripKey,
        fromDate: LocalDate,
        toTrip: Trip,
        toDate: LocalDate,
    ): Boolean {
        if (fromDate != toDate || fromTripKey == toTrip.key) return false
        val pair = fromTripKey to toTrip.key
        val index = compiled
        if (pair in index.staySeatedVetoes) return false
        if (pair in index.explicitStaySeated) return true
        val fromBlock = network.tripsByKey[fromTripKey]?.blockId
        return !fromBlock.isNullOrBlank() && fromBlock == toTrip.blockId
    }

    private fun ceilDiv(a: Long, b: Long): Long = if (a <= 0) 0 else (a + b - 1) / b

    // -----------------------------------------------------------------------
    // Journey reconstruction
    // -----------------------------------------------------------------------

    private fun buildJourney(
        destinationStop: Stop,
        round: Int,
        state: SearchState,
        access: AccessPoint,
        request: TripPlanRequest,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): JourneyOption? {
        val finalRide = state.roundTransitParent[round][destinationStop.key] ?: return null
        val rides = ArrayList<ParentStep.Ride>(round)
        rides += finalRide
        var currentStop = finalRide.boardStop
        var currentRound = finalRide.prevRound
        var guard = 0
        while (currentRound >= 1 && guard++ <= state.parents.size * 2) {
            checkCancelled()
            val step = state.parents[currentRound][currentStop] ?: return null
            val ride = when (step) {
                is ParentStep.Ride -> step
                is ParentStep.Foot -> step.fromRide
            }
            rides += ride
            currentStop = ride.boardStop
            currentRound = ride.prevRound
        }
        if (currentRound != 0 || currentStop != access.stop.key) return null
        rides.reverse()

        val transitLegs = rides.map { ride ->
            val trip = network.tripsByKey[ride.tripKey] ?: return null
            if (ride.departureSeconds !in 0..GtfsServiceTime.MAX_SECONDS) return null
            if (ride.arrivalSeconds !in 0..GtfsServiceTime.MAX_SECONDS) return null
            val boardRow = StopTime(
                tripKey = ride.tripKey,
                stopKey = ride.boardStop,
                stopSequence = ride.boardSequence,
                arrivalTime = GtfsServiceTime(ride.departureSeconds),
                departureTime = GtfsServiceTime(ride.departureSeconds),
                pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
            )
            val alightRow = StopTime(
                tripKey = ride.tripKey,
                stopKey = ride.alightStop,
                stopSequence = ride.alightSequence,
                arrivalTime = GtfsServiceTime(ride.arrivalSeconds),
                departureTime = GtfsServiceTime(ride.arrivalSeconds),
                pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
            )
            annotate(trip, boardRow, alightRow, ride.rideServiceDate, updates)
        }

        val firstLeg = transitLegs.first()
        val walkOutStart = firstLeg.departure - access.walkSeconds.seconds
        val walkOut = Leg.WalkLeg(
            from = request.origin,
            to = access.stop.location,
            start = walkOutStart,
            duration = access.walkSeconds.seconds,
            meters = access.meters,
            isStraightLine = true,
        )

        val lastLeg = transitLegs.last()
        val egressMeters = haversineMeters(destinationStop.location, request.destination)
        val egressSeconds = FootWalkModel.walkSeconds(egressMeters, request.walkSpeedMetersPerSecond).toInt()
        val walkIn = Leg.WalkLeg(
            from = destinationStop.location,
            to = request.destination,
            start = lastLeg.arrival,
            duration = egressSeconds.seconds,
            meters = egressMeters,
            isStraightLine = true,
        )

        val connections = ArrayList<TransferConnection>()
        for (i in 0 until transitLegs.size - 1) {
            val arriving = transitLegs[i]
            val departing = transitLegs[i + 1]
            val walk = if (departing.fromStopKey == arriving.toStopKey) {
                Duration.ZERO
            } else {
                val from = network.stopsByKey[arriving.toStopKey]?.location
                val to = network.stopsByKey[departing.fromStopKey]?.location
                if (from != null && to != null) {
                    factoredTransferWalkSeconds(
                        meters = haversineMeters(from, to),
                        walkSpeedMps = request.walkSpeedMetersPerSecond,
                        from = arriving.toStopKey,
                        to = departing.fromStopKey,
                    ).seconds
                } else {
                    Duration.ZERO
                }
            }
            connections += TransferConnection(
                arrivingLeg = arriving,
                departingLeg = departing,
                transferStop = arriving.toStopKey,
                scheduledBuffer = departing.departure - arriving.arrival,
                predictedBuffer = null,
                walkingDuration = walk,
                confidence = TransferConfidence.SCHEDULED_UNKNOWN,
                rationale = "scheduled buffer from static timetable",
            )
        }

        val legs = buildList {
            add(walkOut)
            addAll(transitLegs)
            add(walkIn)
        }
        return JourneyOption(
            id = journeyId(rides.first().rideServiceDate, transitLegs),
            legs = legs,
            transfers = connections,
            departure = walkOut.start,
            arrival = walkIn.end,
        )
    }

    private fun journeyId(serviceDate: LocalDate, transitLegs: List<Leg.Transit>): String {
        val firstLeg = transitLegs.first()
        val via = transitLegs.joinToString(">") { "${it.tripKey.tripId}:${it.fromStopKey.stopId}-${it.toStopKey.stopId}" }
        val kind = if (transitLegs.size == 1) "direct" else "transfer"
        return "${network.feedId.value}|$serviceDate|${firstLeg.departure.epochSeconds}|$via|$kind"
    }

    /**
     * Static leg with the realtime annotation pass applied: a matching
     * TripUpdate annotates delays (sequence-first join, stopId fallback)
     * without ever rewriting the scheduled times.
     */
    private fun annotate(
        trip: Trip,
        board: StopTime,
        alight: StopTime,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
    ): Leg.Transit {
        val scheduledDeparture = board.departureTime!!.instantOn(serviceDate, effectiveZone)
        val scheduledArrival = alight.arrivalTime!!.instantOn(serviceDate, effectiveZone)
        val update = updates.firstOrNull { it.tripKey == trip.key }
        val boardUpdate = update?.stopTimeUpdates?.let { stopUpdates ->
            stopUpdates.firstOrNull { it.stopSequence == board.stopSequence }
                ?: if (stopUpdates.any { it.stopSequence != null }) null
                else stopUpdates.firstOrNull { it.stopKey == board.stopKey }
        }
        val ownDelay = boardUpdate?.departureDelaySeconds ?: boardUpdate?.arrivalDelaySeconds
        val delay = ownDelay ?: if (boardUpdate == null ||
            boardUpdate.scheduleRelationship == StopTimeRelationship.SCHEDULED
        ) {
            carriedDelay(update, board)
        } else {
            null
        }
        val status = when {
            update == null -> RealtimeStatus.NO_DATA
            update.scheduleRelationship == ScheduleRelationship.CANCELED -> RealtimeStatus.CANCELED
            update.scheduleRelationship != ScheduleRelationship.SCHEDULED -> RealtimeStatus.SCHEDULED
            delay == null -> RealtimeStatus.NO_DATA
            delay > 180 -> RealtimeStatus.DELAYED
            delay < -180 -> RealtimeStatus.EARLY
            delay == 0 -> RealtimeStatus.ON_TIME
            else -> RealtimeStatus.DELAYED
        }
        return Leg.Transit(
            agencyId = network.routesByKey[trip.routeKey]?.agencyId,
            routeKey = trip.routeKey,
            tripKey = trip.key,
            serviceDate = serviceDate,
            fromStopKey = board.stopKey,
            toStopKey = alight.stopKey,
            departure = scheduledDeparture,
            arrival = scheduledArrival,
            vehicleKey = update?.vehicleKey,
            realtimeStatus = status,
            delaySeconds = delay,
            scheduledDeparture = scheduledDeparture,
            scheduledArrival = scheduledArrival,
            duration = scheduledArrival - scheduledDeparture,
        )
    }

    private fun carriedDelay(update: TripUpdate?, board: StopTime): Int? {
        if (update == null) return null
        val rows = timesOf(update.tripKey)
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

    // -----------------------------------------------------------------------
    // Footpaths
    // -----------------------------------------------------------------------

    private class FootEdge(val target: StopKey, val seconds: Int)

    /**
     * Transfer edges for one request: station siblings and explicit
     * `transfers.txt` stop-to-stop pairs, matching [StaticNetworkPlanner]'s
     * `earliestConnection` rules:
     * - step-free pathways gate (#64),
     * - GraphHopper steps penalty ([FootWalkModel.usesSteps], REA R7),
     * - crow-flies 1.4x safety factor ([StaticNetworkPlanner.factoredTransferWalkSeconds], Plan N),
     * - `min_transfer_time` plus the 60 s minimum boarding floor (Plan J).
     *
     * Trip-scoped types (`STAY_SEATED` / `STAY_SEATED_NOT_ALLOWED`) are handled
     * at boarding time in [considerTripOnDate], not as stop-to-stop footpaths.
     */
    private fun footpathsFor(request: TripPlanRequest): Map<StopKey, List<FootEdge>> {
        val result = HashMap<StopKey, MutableList<FootEdge>>()
        fun add(from: StopKey, to: StopKey, seconds: Int) {
            if (from == to) return
            val list = result.getOrPut(from) { mutableListOf() }
            val existing = list.indexOfFirst { it.target == to }
            if (existing >= 0) {
                if (seconds < list[existing].seconds) list[existing] = FootEdge(to, seconds)
            } else {
                list += FootEdge(to, seconds)
            }
        }
        for (stop in network.stops) {
            val parent = stop.parentStation ?: continue
            val siblings = buildList {
                addAll(network.stopsByParentStation[parent].orEmpty())
                network.stopsByKey[parent]?.let { add(it) }
            }
            for (sibling in siblings) {
                if (sibling.key == stop.key) continue
                if (!stepFreeAllowsPathwayMove(stop.key, sibling.key, request.stepFree)) continue
                val walk = factoredTransferWalkSeconds(
                    meters = haversineMeters(stop.location, sibling.location),
                    walkSpeedMps = request.walkSpeedMetersPerSecond,
                    from = stop.key,
                    to = sibling.key,
                )
                val feedMin = network.transfersByFromStop[stop.key].orEmpty()
                    .firstOrNull {
                        it.toStopKey == sibling.key &&
                            it.type != TransferType.NO_TRANSFER &&
                            it.type != TransferType.STAY_SEATED &&
                            it.type != TransferType.STAY_SEATED_NOT_ALLOWED
                    }
                    ?.minTransferSeconds ?: 0
                add(stop.key, sibling.key, maxOf(walk + feedMin, MIN_BOARDING_BUFFER_SECONDS))
            }
        }
        for (transfer in network.transfers) {
            if (transfer.type == TransferType.NO_TRANSFER ||
                transfer.type == TransferType.STAY_SEATED ||
                transfer.type == TransferType.STAY_SEATED_NOT_ALLOWED
            ) {
                continue
            }
            if (!stepFreeAllowsPathwayMove(transfer.fromStopKey, transfer.toStopKey, request.stepFree)) continue
            val from = network.stopsByKey[transfer.fromStopKey] ?: continue
            val to = network.stopsByKey[transfer.toStopKey] ?: continue
            val walk = factoredTransferWalkSeconds(
                meters = haversineMeters(from.location, to.location),
                walkSpeedMps = request.walkSpeedMetersPerSecond,
                from = transfer.fromStopKey,
                to = transfer.toStopKey,
            )
            add(
                transfer.fromStopKey,
                transfer.toStopKey,
                maxOf(walk + (transfer.minTransferSeconds ?: MIN_BOARDING_BUFFER_SECONDS), MIN_BOARDING_BUFFER_SECONDS),
            )
        }
        return result
    }

    // -----------------------------------------------------------------------
    // Gates and helpers
    // -----------------------------------------------------------------------

    private fun pathwaysBetween(from: StopKey, to: StopKey): List<Pathway> =
        network.pathwaysByPair[from to to].orEmpty()

    private fun stepFreeAllowsPathwayMove(from: StopKey, to: StopKey, stepFree: Boolean): Boolean {
        if (!stepFree) return true
        val pathways = pathwaysBetween(from, to)
        if (pathways.isEmpty()) return true
        return pathways.any { it.isStepFree }
    }

    private fun factoredTransferWalkSeconds(
        meters: Double,
        walkSpeedMps: Double,
        from: StopKey,
        to: StopKey,
    ): Int {
        val base = if (FootWalkModel.usesSteps(pathwaysBetween(from, to))) {
            FootWalkModel.stepsWalkSeconds(meters, walkSpeedMps)
        } else {
            FootWalkModel.walkSeconds(meters, walkSpeedMps)
        }
        return StaticNetworkPlanner.factoredTransferWalkSeconds(base).toInt()
    }

    private fun stepFreeAllowsTrip(trip: Trip, request: TripPlanRequest): Boolean =
        !request.stepFree || trip.wheelchairAccessible != 2

    private fun stepFreeAllowsStop(stopKey: StopKey, request: TripPlanRequest): Boolean =
        !request.stepFree || network.stopsByKey[stopKey]?.wheelchairBoarding != 2

    private fun nearestStops(point: GeoPoint, maxMeters: Double, checkCancelled: () -> Unit): List<Stop> {
        val matches = ArrayList<Pair<Stop, Double>>()
        for (stop in network.stops) {
            checkCancelled()
            val meters = haversineMeters(point, stop.location)
            if (meters <= maxMeters) matches += stop to meters
        }
        return matches.sortedBy { it.second }.take(maxStopsPerEnd).map { it.first }
    }

    private fun physicalJourneyKey(journey: JourneyOption): List<Leg> =
        journey.legs.map { leg -> if (leg is Leg.Transit) leg.copy(serviceDate = null) else leg }

    private fun haversineMeters(a: GeoPoint, b: GeoPoint): Double = GeoMath.distanceMeters(a, b)

    private companion object {
        const val NO_TIME = Int.MIN_VALUE
        const val MAX_FREQUENCY_RUNS = 300
        const val MIN_BOARDING_BUFFER_SECONDS = 60
    }
}
