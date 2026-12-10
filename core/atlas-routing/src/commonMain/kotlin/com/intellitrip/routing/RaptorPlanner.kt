// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.FreshnessMetadata
import com.intellitrip.contracts.ProviderResult
import com.intellitrip.contracts.RoutingProvider
import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceCalendar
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
 * Round-based RAPTOR planner over the pattern-grouped network (D5 Phase B;
 * see `docs/blueprints/MP-05-planner.md` and ADR-008).
 *
 * Unlike [StaticNetworkPlanner]'s candidate enumeration, this scans each
 * route pattern once per round: a round is one additional transit leg, so
 * journeys with 3+ transfers are found without candidate caps or a
 * search-time top-N cutoff. Frequency trips board by closed-form headway
 * arithmetic (no run materialization). Footpaths relax between rounds.
 *
 * Labels are the standard RAPTOR running-best set: `best[stop]` is the
 * earliest arrival over all rounds so far, and `achievedRound[stop]`
 * records which round produced it, so a stop reached in round 1 stays
 * boardable in round 3 and the parent chain reconstructs exactly.
 *
 * Kept internal and off the default path in Phase B: the app still
 * constructs [StaticNetworkPlanner] until Phase C cutover proves parity.
 *
 * @property lastRounds rounds executed by the most recent plan; the G3 gate
 *   asserts on it (never read by production code).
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
) : RoutingProvider {

    /** Rounds executed by the most recent plan; the G3 gate asserts on it. */
    internal var lastRounds: Int = 0
        private set

    private val effectiveZone: TimeZone get() = network.agencyZone(agencyZone)

    private val calendar = ServiceCalendar(network.calendars, network.calendarDates, network.activeServiceDates)

    private val timesMemo = HashMap<TripKey, List<StopTime>>()

    private fun timesOf(tripKey: TripKey): List<StopTime> = timesMemo.getOrPut(tripKey) {
        interpolateStopTimes(network.stopTimesFor(tripKey)) { stopKey ->
            network.stopsByKey[stopKey]?.location
        }.stopTimes
    }

    private val patternTable: PatternTable by lazy {
        PatternTable.build(network.trips, network.trips.flatMap { timesOf(it.key) })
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
        val horizonEnd = earliest + (departureWindowMinutes * 60).seconds
        val departDate = earliest.toLocalDateTime(effectiveZone).date
        val options = listOf(
            departDate.minus(1, DateTimeUnit.DAY),
            departDate,
            departDate.plus(1, DateTimeUnit.DAY),
        ).flatMap { serviceDate ->
            searchOnce(request, originStops, destinationStops, serviceDate, earliest, horizonEnd, updates, checkCancelled)
        }.distinctBy { physicalJourneyKey(it) }
        checkCancelled()
        val sorted = options.sortedBy { it.arrival }
        val arriveBy = request.arriveBy
        if (arriveBy != null) {
            val feasible = sorted.filter { it.arrival <= arriveBy }
            if (feasible.isEmpty() && sorted.isNotEmpty()) {
                return ProviderResult.PartialResult(emptyList(), listOf("arrive-by-unachievable"), freshness())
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

    // -----------------------------------------------------------------------
    // One service-date search
    // -----------------------------------------------------------------------

    private class AccessPoint(val stop: Stop, val walkSeconds: Int)

    private class BoardedRun(
        val tripKey: TripKey,
        val times: List<StopTime>,
        val delta: Int,
        val boardPos: Int,
    ) {
        fun departureAt(pos: Int): Int? {
            val row = times.getOrNull(pos) ?: return null
            val base = (row.departureTime ?: row.arrivalTime)?.secondsSinceServiceDayStart ?: return null
            return base + delta
        }
    }

    /** True when [departure] at [pos] beats the currently boarded run. */
    private fun BoardedRun?.beats(departure: Int, pos: Int): Boolean {
        if (this == null) return true
        val existing = departureAt(pos) ?: return true
        return departure < existing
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
        ) : ParentStep

        class Foot(
            val fromStop: StopKey,
            val toStop: StopKey,
            val walkSeconds: Int,
        ) : ParentStep
    }

    private class SearchState(rounds: Int) {
        /** Earliest label overall (access, transit, footpath) — used for boarding. */
        val best = HashMap<StopKey, Int>()
        val achievedRound = HashMap<StopKey, Int>()
        /**
         * Best transit arrival per round, for journey reporting: round k is a
         * journey with k legs (k-1 transfers), so one representative per
         * transfer count survives even when a later round reaches the same
         * stop at the same time (its walking profile can still differ, and
         * #42 Pareto runs over all of them at the end).
         */
        val roundArrival = Array(rounds + 1) { HashMap<StopKey, Int>() }
        val parents = Array(rounds + 1) { HashMap<StopKey, ParentStep>() }
    }

    private fun searchOnce(
        request: TripPlanRequest,
        originStops: List<Stop>,
        destinationStops: List<Stop>,
        serviceDate: LocalDate,
        earliest: Instant,
        horizonEnd: Instant,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): List<JourneyOption> {
        checkCancelled()
        val zone = effectiveZone
        val dayStart = GtfsServiceTime.instantOn(0, serviceDate, zone)
        val earliestSeconds = maxOf(0L, (earliest - dayStart).inWholeSeconds).toInt()
        val maxTransfers = request.maxTransfers ?: 1
        val rounds = maxTransfers + 1
        val state = SearchState(rounds)

        val accessByStop = LinkedHashMap<StopKey, AccessPoint>()
        for (stop in originStops) {
            if (!stepFreeAllowsStop(stop.key, request)) continue
            val walkSeconds = (haversineMeters(request.origin, stop.location) / request.walkSpeedMetersPerSecond)
                .toInt().coerceAtLeast(0)
            accessByStop[stop.key] = AccessPoint(stop, walkSeconds)
        }
        if (accessByStop.isEmpty()) return emptyList()
        for ((stopKey, access) in accessByStop) {
            // The rider is AT the stop after the access walk, so the initial
            // boardable label is the departure instant plus that walk.
            state.best[stopKey] = earliestSeconds + access.walkSeconds
            state.achievedRound[stopKey] = 0
        }

        val destinationKeys = destinationStops.map { it.key }.toSet()
        val footpaths = footpathsFor(request)
        val reachable = HashSet<StopKey>(accessByStop.keys)

        lastRounds = 0
        for (round in 1..rounds) {
            checkCancelled()
            val marked = reachable.toList()
            if (marked.isEmpty()) break
            lastRounds = round
            reachable.clear()
            val patterns = LinkedHashSet<Int>()
            for (stop in marked) {
                val ordinal = patternTable.stopOrdinal(stop)
                if (ordinal < 0) continue
                for (i in patternTable.stopPatternOffsets[ordinal] until patternTable.stopPatternOffsets[ordinal + 1]) {
                    patterns += patternTable.stopPatterns[i]
                }
            }
            for (patternId in patterns) {
                checkCancelled()
                scanPattern(patternId, round, serviceDate, request, state, reachable)
            }
            val improved = state.best.keys.filter { state.achievedRound[it] == round }.toList()
            for (stop in improved) {
                val seconds = state.best.getValue(stop)
                for (edge in footpaths[stop].orEmpty()) {
                    if (!stepFreeAllowsStop(edge.target, request)) continue
                    val candidate = seconds + edge.seconds
                    val footParent = ParentStep.Foot(stop, edge.target, edge.seconds)
                    if (candidate < (state.roundArrival[round][edge.target] ?: Int.MAX_VALUE)) {
                        state.roundArrival[round][edge.target] = candidate
                        state.parents[round][edge.target] = footParent
                    }
                    val current = state.best[edge.target] ?: Int.MAX_VALUE
                    if (candidate < current) {
                        state.best[edge.target] = candidate
                        state.achievedRound[edge.target] = round
                        state.parents[round][edge.target] = footParent
                        reachable += edge.target
                    }
                }
            }
        }

        val arrivals = buildList {
            for (round in 1..rounds) {
                for (destination in destinationKeys) {
                    val seconds = state.roundArrival[round][destination] ?: continue
                    val arrivalInstant = GtfsServiceTime.instantOn(seconds, serviceDate, zone) +
                        (haversineMeters(
                            network.stopsByKey[destination]?.location ?: request.destination,
                            request.destination,
                        ) / request.walkSpeedMetersPerSecond).toInt().seconds
                    if (arrivalInstant > horizonEnd) continue
                    add(Arrival(destination, round, arrivalInstant))
                }
            }
        }
        if (arrivals.isEmpty()) return emptyList()
        return arrivals.sortedBy { it.arrivalInstant }
            .take(maxJourneys * 3)
            .mapNotNull { arrival ->
                buildJourney(arrival, state, accessByStop, destinationStops, request, serviceDate, updates, checkCancelled)
            }
    }

    private class Arrival(val stop: StopKey, val round: Int, val arrivalInstant: Instant)

    // -----------------------------------------------------------------------
    // Pattern scan
    // -----------------------------------------------------------------------

    private fun scanPattern(
        patternId: Int,
        round: Int,
        serviceDate: LocalDate,
        request: TripPlanRequest,
        state: SearchState,
        reachable: MutableSet<StopKey>,
    ) {
        val pattern = patternTable.patterns[patternId]
        val stops = pattern.stopKeys
        var boarded: BoardedRun? = null
        for (pos in stops.indices) {
            val stop = stops[pos]
            boarded?.let { run ->
                if (pos > run.boardPos) {
                    val row = run.times.getOrNull(pos)
                    val arrival = (row?.arrivalTime ?: row?.departureTime)?.secondsSinceServiceDayStart
                    if (arrival != null) {
                        val shifted = arrival + run.delta
                        val step = ParentStep.Ride(
                            tripKey = run.tripKey,
                            boardStop = stops[run.boardPos],
                            alightStop = stop,
                            departureSeconds = run.departureAt(run.boardPos) ?: shifted,
                            arrivalSeconds = shifted,
                            boardSequence = run.times[run.boardPos].stopSequence,
                            alightSequence = row!!.stopSequence,
                        )
                        if (shifted < (state.roundArrival[round][stop] ?: Int.MAX_VALUE)) {
                            state.roundArrival[round][stop] = shifted
                            state.parents[round][stop] = step
                        }
                        if (shifted < (state.best[stop] ?: Int.MAX_VALUE)) {
                            state.best[stop] = shifted
                            state.achievedRound[stop] = round
                            state.parents[round][stop] = step
                            reachable += stop
                        }
                    }
                }
            }
            val baseLabel = state.best[stop] ?: continue
            // A same-stop transfer still needs the alighting/boarding buffer;
            // a footpath arrival already paid walk + buffer in its edge.
            val label = if (round > 1 && sameStopTransfer(state.parents[round - 1][stop], stop)) {
                baseLabel + MIN_BOARDING_BUFFER_SECONDS
            } else {
                baseLabel
            }
            val candidate = earliestBoarding(pattern, pos, label, serviceDate, request) ?: continue
            val current = boarded
            boarded = if (current == null) {
                candidate
            } else {
                val existing = current.departureAt(pos)
                val fresh = candidate.departureAt(pos)
                if (existing == null || (fresh != null && fresh < existing)) candidate else current
            }
        }
    }

    private fun sameStopTransfer(step: ParentStep?, stop: StopKey): Boolean =
        step is ParentStep.Ride && step.alightStop == stop

    /**
     * Earliest run of any active trip on [pattern] departing [pos] at or
     * after [labelSeconds]. Frequency trips are solved in closed form per
     * frequency window; schedule-based rows contribute their template run.
     */
    private fun earliestBoarding(
        pattern: RoutePattern,
        pos: Int,
        labelSeconds: Int,
        serviceDate: LocalDate,
        request: TripPlanRequest,
    ): BoardedRun? {
        var best: BoardedRun? = null
        for (tripKey in patternTable.tripKeysByPattern[pattern.patternId]) {
            val trip = network.tripsByKey[tripKey] ?: continue
            if (!calendar.isActive(trip.serviceKey, serviceDate)) continue
            if (!stepFreeAllowsTrip(trip, request)) continue
            val times = timesOf(tripKey)
            val row = times.getOrNull(pos) ?: continue
            if (row.stopKey != pattern.stopKeys[pos]) continue
            if (row.pickupType == 1) continue
            if (!stepFreeAllowsStop(row.stopKey, request)) continue
            val template = (row.departureTime ?: row.arrivalTime)?.secondsSinceServiceDayStart ?: continue
            val freqs = network.frequenciesByTrip[tripKey]
            if (freqs.isNullOrEmpty()) {
                if (template >= labelSeconds && best.beats(template, pos)) {
                    best = BoardedRun(tripKey, times, 0, pos)
                }
                continue
            }
            val firstDeparture = (times.firstOrNull()?.departureTime ?: times.firstOrNull()?.arrivalTime)
                ?.secondsSinceServiceDayStart ?: continue
            val timeRange = timeRangeSeconds(times)
            if (freqs.any { it.isScheduleBased } && template >= labelSeconds && best.beats(template, pos)) {
                best = BoardedRun(tripKey, times, 0, pos)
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
                        earliestTime = labelSeconds,
                        frequencyStartTimeAtStop = windowStart + stopOffset,
                        frequencyEndTimeAtStop = windowEnd + stopOffset,
                        headwaySeconds = headway,
                    )
                    if (average >= 0) {
                        val delta = average - template
                        val withinDomain = timeRange == null ||
                            (timeRange.first + delta >= 0 && timeRange.second + delta <= GtfsServiceTime.MAX_SECONDS)
                        if (withinDomain && best.beats(average, pos)) {
                            best = BoardedRun(tripKey, times, delta, pos)
                        }
                    }
                    continue
                }
                val base = windowStart - firstDeparture
                val needed = labelSeconds - template - base
                var n = if (needed <= 0) 0L else ceilDiv(needed.toLong(), headway.toLong())
                var count = 0
                while (count < MAX_FREQUENCY_RUNS) {
                    val delta = base + n * headway
                    val runStart = delta + firstDeparture
                    if (runStart > windowEnd) break
                    if (runStart >= windowStart) {
                        val withinDomain = timeRange == null ||
                            (timeRange.first + delta >= 0 && timeRange.second + delta <= GtfsServiceTime.MAX_SECONDS)
                        val departure = (template + delta).toInt()
                        if (withinDomain && departure >= labelSeconds && best.beats(departure, pos)) {
                            best = BoardedRun(tripKey, times, delta.toInt(), pos)
                        }
                        break
                    }
                    n++
                    count++
                }
            }
        }
        return best
    }

    private fun ceilDiv(a: Long, b: Long): Long = if (a <= 0) 0 else (a + b - 1) / b

    // -----------------------------------------------------------------------
    // Journey reconstruction
    // -----------------------------------------------------------------------

    private fun buildJourney(
        arrival: Arrival,
        state: SearchState,
        accessByStop: Map<StopKey, AccessPoint>,
        destinationStops: List<Stop>,
        request: TripPlanRequest,
        serviceDate: LocalDate,
        updates: List<TripUpdate>,
        checkCancelled: () -> Unit,
    ): JourneyOption? {
        val destinationStop = destinationStops.firstOrNull { it.key == arrival.stop } ?: return null
        val rides = ArrayList<ParentStep.Ride>()
        var round = arrival.round
        var stop = arrival.stop
        var guard = 0
        while (round >= 1 && guard++ <= state.parents.size * 2) {
            checkCancelled()
            val step = state.parents[round][stop] ?: break
            when (step) {
                is ParentStep.Ride -> {
                    rides += step
                    stop = step.boardStop
                    round = state.achievedRound[stop] ?: break
                }
                is ParentStep.Foot -> stop = step.fromStop
            }
        }
        if (rides.isEmpty()) return null
        rides.reverse()
        val access = accessByStop[rides.first().boardStop] ?: return null

        val transitLegs = rides.map { ride ->
            val trip = network.tripsByKey[ride.tripKey] ?: return null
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
            annotate(trip, boardRow, alightRow, serviceDate, updates)
        }

        val firstLeg = transitLegs.first()
        val walkOutStart = firstLeg.departure - access.walkSeconds.seconds
        val walkOut = Leg.WalkLeg(
            from = request.origin,
            to = access.stop.location,
            start = walkOutStart,
            duration = access.walkSeconds.seconds,
            meters = haversineMeters(request.origin, access.stop.location),
            isStraightLine = true,
        )

        val lastLeg = transitLegs.last()
        val egressMeters = haversineMeters(destinationStop.location, request.destination)
        val egressSeconds = (egressMeters / request.walkSpeedMetersPerSecond).toInt().coerceAtLeast(0)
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
                    (haversineMeters(from, to) / request.walkSpeedMetersPerSecond).toInt().seconds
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
            id = journeyId(serviceDate, firstLeg, connections.size),
            legs = legs,
            transfers = connections,
            departure = walkOut.start,
            arrival = walkIn.end,
        )
    }

    private fun journeyId(serviceDate: LocalDate, firstLeg: Leg.Transit, transfers: Int): String =
        "${network.feedId.value}|$serviceDate|${firstLeg.tripKey.tripId}|" +
            "${firstLeg.fromStopKey.stopId}@${firstLeg.departure.epochSeconds}|" +
            "via:${firstLeg.toStopKey.stopId}|${if (transfers == 0) "direct" else "transfer"}"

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
     * `transfers.txt` pairs, with [StaticNetworkPlanner]'s `earliestConnection`
     * buffer rules (walk at rider speed plus `min_transfer_time`, floored at
     * the minimum boarding buffer). Same-stop transfers are not edges: their
     * buffer is applied at boarding time in [scanPattern].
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
                val walk = (haversineMeters(stop.location, sibling.location) / request.walkSpeedMetersPerSecond).toInt()
                val feedMin = network.transfersByFromStop[stop.key].orEmpty()
                    .firstOrNull { it.toStopKey == sibling.key && it.type != TransferType.NO_TRANSFER }
                    ?.minTransferSeconds ?: 0
                add(stop.key, sibling.key, maxOf(walk + feedMin, MIN_BOARDING_BUFFER_SECONDS))
            }
        }
        for (transfer in network.transfers) {
            if (transfer.type == TransferType.NO_TRANSFER) continue
            val from = network.stopsByKey[transfer.fromStopKey] ?: continue
            val to = network.stopsByKey[transfer.toStopKey] ?: continue
            val walk = (haversineMeters(from.location, to.location) / request.walkSpeedMetersPerSecond).toInt()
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

    private fun timeRangeSeconds(times: List<StopTime>): Pair<Int, Int>? {
        var min: Int? = null
        var max: Int? = null
        for (row in times) {
            for (time in listOfNotNull(row.arrivalTime, row.departureTime)) {
                val seconds = time.secondsSinceServiceDayStart
                if (min == null || seconds < min) min = seconds
                if (max == null || seconds > max) max = seconds
            }
        }
        val lo = min ?: return null
        val hi = max ?: return null
        return lo to hi
    }

    private companion object {
        const val MAX_FREQUENCY_RUNS = 300
        const val MIN_BOARDING_BUFFER_SECONDS = 60
    }
}
