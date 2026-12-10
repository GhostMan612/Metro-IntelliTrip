// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.CalendarDate
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.Pathway
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceExceptionType
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.domain.Transfer
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.domain.TripUpdate
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * D5 Phase B acceptance tests for [RaptorPlanner] against the existing
 * [StaticNetworkPlanner] contract: parity on fixtures, the rounds bound,
 * closed-form frequency boarding, 3+ transfers the candidate planner caps
 * away, overnight service days, step-free masks, and the realtime
 * annotation post-pass.
 */
class RaptorPlannerTest {

    private val feedId = FeedId("feed-raptor")
    // UTC: the assertions are zone-consistent, and a fixed-offset zone keeps
    // the suite runnable in ChromeHeadless (this module's browser tests carry
    // no IANA tz database; DST behavior is covered by the service-day tests).
    private val zone = TimeZone.UTC
    private val serviceDate = kotlinx.datetime.LocalDate(2026, 10, 5)
    private val serviceKey = ServiceKey(feedId, "SVC")
    private val routeKey = RouteKey(feedId, "R1")

    private fun stop(
        id: String,
        lon: Double,
        lat: Double = 44.98,
        wheelchairBoarding: Int? = null,
        parentStation: StopKey? = null,
    ) = Stop(StopKey(feedId, id), id, "Stop $id", null, GeoPoint(lat, lon), null, 0, parentStation, null, wheelchairBoarding)

    private fun trip(
        id: String,
        wheelchairAccessible: Int? = null,
        service: ServiceKey = serviceKey,
        blockId: String? = null,
    ) = Trip(
        TripKey(feedId, id), routeKey, service, null, 0, blockId, null, wheelchairAccessible,
    )

    private fun time(value: String?) = value?.let { GtfsServiceTime.parse(it) }

    private fun row(
        tripId: String,
        seq: Int,
        stopId: String,
        arrival: String?,
        departure: String?,
        pickupType: Int? = null,
        dropOffType: Int? = null,
    ) = StopTime(
        TripKey(feedId, tripId), StopKey(feedId, stopId), seq, time(arrival), time(departure),
        pickupType, dropOffType, null, null,
    )

    private fun network(
        stops: List<Stop>,
        trips: List<Trip>,
        times: List<StopTime>,
        frequencies: List<Frequency> = emptyList(),
        transfers: List<Transfer> = emptyList(),
        pathways: List<Pathway> = emptyList(),
        calendarDates: List<CalendarDate> = emptyList(),
    ) = RoutingNetwork(
        feedId = feedId,
        metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null),
        routes = listOf(com.intellitrip.domain.Route(routeKey, null, "R", "Route", null, 3, null, null, null, null)),
        stops = stops,
        trips = trips,
        stopTimes = times,
        transfers = transfers,
        calendarDates = calendarDates,
        frequencies = frequencies,
        pathways = pathways,
    )

    private fun request(
        origin: GeoPoint,
        destination: GeoPoint,
        hour: Int,
        minute: Int,
        maxTransfers: Int = 1,
        stepFree: Boolean = false,
        maxWalkMeters: Double = 2_000.0,
    ) = TripPlanRequest(
        origin = origin,
        destination = destination,
        departAt = LocalDateTime(serviceDate.year, serviceDate.monthNumber, serviceDate.dayOfMonth, hour, minute)
            .toInstant(zone),
        arriveBy = null,
        maxTransfers = maxTransfers,
        maxWalkMeters = maxWalkMeters,
        stepFree = stepFree,
    )

    private fun journeys(result: ProviderResult<List<JourneyOption>>): List<JourneyOption> {
        assertIs<ProviderResult.Success<List<JourneyOption>>>(result)
        return result.data
    }

    private fun transitLegs(journey: JourneyOption) = journey.legs.filterIsInstance<Leg.Transit>()

    @Test
    fun matchesStaticPlannerOnTheFixtureNetwork() = runTest {
        // Same shape as RoutingFixtures (T1 S1->S2, T2 S2->S3, T3 S1->S3),
        // built locally in UTC so the suite also runs in ChromeHeadless.
        val network = network(
            stops = listOf(stop("S1", -93.2650), stop("S2", -93.2650), stop("S3", -93.2650)),
            trips = listOf(trip("T1"), trip("T2"), trip("T3")),
            times = listOf(
                row("T1", 1, "S1", "08:00:00", "08:00:00"), row("T1", 2, "S2", "08:10:00", "08:10:00"),
                row("T2", 1, "S2", "08:12:00", "08:12:00"), row("T2", 2, "S3", "08:25:00", "08:25:00"),
                row("T3", 1, "S1", "08:02:00", "08:02:00"), row("T3", 2, "S3", "08:30:00", "08:30:00"),
            ),
        )
        val request = request(GeoPoint(44.9778, -93.2650), GeoPoint(44.9930, -93.2650), 7, 0)
        val raptor = RaptorPlanner(network, zone)
        val legacy = StaticNetworkPlanner(network, zone)

        val raptorJourneys = journeys(raptor.plan(request))
        val legacyJourneys = journeys(legacy.plan(request))

        assertTrue(raptorJourneys.isNotEmpty(), "RAPTOR must plan the fixture network")
        assertEquals(
            legacyJourneys.minOf { it.arrival },
            raptorJourneys.minOf { it.arrival },
            "earliest arrival must match the candidate planner",
        )
        // Round-based labels keep one earliest representative per stop, so a
        // same-arrival journey with more transfers can be pruned where the
        // candidate planner enumerates it. The T2 ride itself must survive.
        assertTrue(
            raptorJourneys.any { journey -> transitLegs(journey).any { it.tripKey.tripId == "T2" } },
            "expected the T2 ride, got ${raptorJourneys.map { j -> transitLegs(j).map { it.tripKey.tripId } }}",
        )
    }

    @Test
    fun findsTransferChainWhenDownstreamStopIsOutsideWalkRadius() = runTest {
        // Stops ~5.5 km apart with a 2 km walk limit: S2 is unreachable on
        // foot from the origin, so the T1 -> T2 transfer is the only path.
        val network = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050), stop("S3", -93.100)),
            trips = listOf(trip("T1"), trip("T2")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
                row("T2", 1, "S2", null, "08:12:00"),
                row("T2", 2, "S3", "08:25:00", "08:25:00"),
            ),
        )
        val raptorJourneys = journeys(
            RaptorPlanner(network, zone)
                .plan(request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 7, 30, maxTransfers = 1)),
        )
        val chain = raptorJourneys.firstOrNull {
            transitLegs(it).map { leg -> leg.tripKey.tripId } == listOf("T1", "T2")
        }
        assertTrue(chain != null, "expected T1->T2, got ${raptorJourneys.map { j -> transitLegs(j).map { it.tripKey.tripId } }}")
        assertEquals(1, chain.transferCount)
    }

    @Test
    fun roundsNeverExceedMaxTransfersPlusOne() = runTest {
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01), stop("S3", -93.02)),
            trips = listOf(trip("T1"), trip("T2")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
                row("T2", 1, "S2", null, "08:12:00"),
                row("T2", 2, "S3", "08:25:00", "08:25:00"),
            ),
        )
        val raptor = RaptorPlanner(network, zone)
        journeys(raptor.plan(request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.02), 7, 30, maxTransfers = 2)))
        assertTrue(raptor.lastRounds in 1..3, "rounds must be <= maxTransfers + 1, was ${raptor.lastRounds}")
    }

    @Test
    fun findsJourneyWithThreeTransfersThatTheCandidatePlannerCapsAtTwo() = runTest {
        // S1 -> S2 -> S3 -> S4 -> S5, four linked trips: 3 transfers.
        val stops = listOf(
            stop("S1", -93.00), stop("S2", -93.01), stop("S3", -93.02), stop("S4", -93.03), stop("S5", -93.04),
        )
        val trips = listOf(trip("T1"), trip("T2"), trip("T3"), trip("T4"))
        val times = listOf(
            row("T1", 1, "S1", null, "08:00:00"), row("T1", 2, "S2", "08:05:00", "08:05:00"),
            row("T2", 1, "S2", null, "08:07:00"), row("T2", 2, "S3", "08:12:00", "08:12:00"),
            row("T3", 1, "S3", null, "08:14:00"), row("T3", 2, "S4", "08:19:00", "08:19:00"),
            row("T4", 1, "S4", null, "08:21:00"), row("T4", 2, "S5", "08:26:00", "08:26:00"),
        )
        val network = network(stops, trips, times)
        val request = request(GeoPoint(44.98, -93.00), GeoPoint(44.98, -93.04), 7, 30, maxTransfers = 3, maxWalkMeters = 500.0)

        val raptorJourneys = journeys(RaptorPlanner(network, zone).plan(request))
        val threeTransfer = raptorJourneys.firstOrNull { it.transferCount == 3 }
        assertTrue(threeTransfer != null, "RAPTOR must find the 3-transfer chain, got ${raptorJourneys.map { it.transferCount }}")
        assertEquals(
            listOf("T1", "T2", "T3", "T4"),
            transitLegs(threeTransfer).map { it.tripKey.tripId },
        )
        assertEquals(
            LocalDateTime(2026, 10, 5, 8, 26).toInstant(zone),
            threeTransfer.legs.filterIsInstance<Leg.Transit>().last().arrival,
        )

        // The candidate planner documents a 2-transfer cap: the same request
        // with maxTransfers = 3 yields no 3-transfer journey there.
        val legacyJourneys = journeys(StaticNetworkPlanner(network, zone).plan(request))
        assertTrue(
            legacyJourneys.none { it.transferCount == 3 },
            "candidate planner is expected to cap at 2 transfers, got ${legacyJourneys.map { it.transferCount }}",
        )
    }

    @Test
    fun frequencyTripsBoardByClosedFormHeadway() = runTest {
        // Template departs S1 at 08:00; headway 10 min from 08:00 to 09:00.
        // Planning at 08:05 must board the 08:10 run without materializing runs.
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
            ),
            frequencies = listOf(
                Frequency(
                    TripKey(feedId, "T1"),
                    GtfsServiceTime.parse("08:00:00"),
                    GtfsServiceTime.parse("09:00:00"),
                    600,
                    null,
                ),
            ),
        )
        val raptorJourneys = journeys(
            RaptorPlanner(network, zone).plan(request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.01), 8, 5, maxTransfers = 0)),
        )
        assertTrue(raptorJourneys.isNotEmpty())
        val first = raptorJourneys.first().legs.filterIsInstance<Leg.Transit>().first()
        assertEquals(LocalDateTime(2026, 10, 5, 8, 10).toInstant(zone), first.departure)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 20).toInstant(zone), first.arrival)
    }

    @Test
    fun averageCaseModeUsesHalfHeadwayBoarding() = runTest {
        // Template S1 08:00 -> S2 08:10, headway 10 min over 08:00-09:00.
        // Planning at 08:01: earliest-arrival boards the 08:10 run; the
        // average-case mode (R5 half-headway) expects 08:01 + 5 min = 08:06
        // and shifts the arrival by the same delta.
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
            ),
            frequencies = listOf(
                Frequency(
                    TripKey(feedId, "T1"),
                    GtfsServiceTime.parse("08:00:00"),
                    GtfsServiceTime.parse("09:00:00"),
                    600,
                    null,
                ),
            ),
        )
        val request = request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.01), 8, 1, maxTransfers = 0)

        val earliest = journeys(RaptorPlanner(network, zone).plan(request))
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>().first()
        assertEquals(LocalDateTime(2026, 10, 5, 8, 10).toInstant(zone), earliest.departure)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 20).toInstant(zone), earliest.arrival)

        val average = journeys(
            RaptorPlanner(network, zone, averageCaseFrequencyBoarding = true).plan(request),
        ).flatMap { it.legs }.filterIsInstance<Leg.Transit>().first()
        assertEquals(LocalDateTime(2026, 10, 5, 8, 6).toInstant(zone), average.departure)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 16).toInstant(zone), average.arrival)

        // After the entry ends at the stop, the average-case mode offers no run.
        val ended = RaptorPlanner(network, zone, averageCaseFrequencyBoarding = true)
            .plan(request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.01), 9, 5, maxTransfers = 0))
        assertTrue(journeys(ended).isEmpty(), "no boarding after the frequency window ends")
    }

    @Test
    fun overnightServiceDayDoesNotWrapBackwards() = runTest {
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "23:50:00"),
                row("T1", 2, "S2", "24:10:00", "24:10:00"),
            ),
        )
        val raptorJourneys = journeys(
            RaptorPlanner(network, zone)
                .plan(request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.01), 23, 45, maxTransfers = 0)),
        )
        assertTrue(raptorJourneys.isNotEmpty(), "overnight 23:50 -> 24:10 must plan")
        val arrival = raptorJourneys.first().legs.filterIsInstance<Leg.Transit>().last().arrival
        assertEquals(LocalDateTime(2026, 10, 6, 0, 10).toInstant(zone), arrival)
        assertTrue(arrival > LocalDateTime(2026, 10, 5, 23, 50).toInstant(zone))
    }

    @Test
    fun stepFreeModeExcludesInaccessibleTrips() = runTest {
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01)),
            trips = listOf(trip("T1", wheelchairAccessible = 2), trip("T2", wheelchairAccessible = 1)),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
                row("T2", 1, "S1", null, "08:20:00"),
                row("T2", 2, "S2", "08:30:00", "08:30:00"),
            ),
        )
        val origin = GeoPoint(44.98, -93.0)
        val dest = GeoPoint(44.98, -93.01)
        val unfiltered = journeys(RaptorPlanner(network, zone).plan(request(origin, dest, 7, 30, maxTransfers = 0)))
        assertTrue(unfiltered.any { transitLegs(it).first().tripKey.tripId == "T1" })

        val stepFree = journeys(
            RaptorPlanner(network, zone).plan(request(origin, dest, 7, 30, maxTransfers = 0, stepFree = true)),
        )
        assertTrue(stepFree.isNotEmpty())
        assertTrue(
            stepFree.none { transitLegs(it).any { leg -> leg.tripKey.tripId == "T1" } },
            "wheelchair_accessible == 2 must never be offered in step-free mode",
        )
    }

    @Test
    fun realtimeUpdateAnnotatesWithoutRewritingTheSchedule() = runTest {
        val network = network(
            stops = listOf(stop("S1", -93.0), stop("S2", -93.01)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
            ),
        )
        val delayed = TripUpdate(
            tripKey = TripKey(feedId, "T1"),
            routeKey = routeKey,
            vehicleKey = null,
            directionId = 0,
            startDate = null,
            startTime = null,
            timestamp = Instant.DISTANT_PAST,
            scheduleRelationship = ScheduleRelationship.SCHEDULED,
            stopTimeUpdates = listOf(
                StopTimeUpdate(StopKey(feedId, "S1"), null, 300, stopSequence = 1),
            ),
        )
        val raptor = RaptorPlanner(network, zone)
        val result = raptor.planWithRealtime(
            request(GeoPoint(44.98, -93.0), GeoPoint(44.98, -93.01), 7, 30, maxTransfers = 0),
            listOf(delayed),
        )
        val leg = journeys(result).flatMap { it.legs }.filterIsInstance<Leg.Transit>().first()
        assertEquals(300, leg.delaySeconds)
        assertEquals(RealtimeStatus.DELAYED, leg.realtimeStatus)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 0).toInstant(zone), leg.scheduledDeparture)
    }

    @Test
    fun walkingAxisPreservesShorterWalkTransferAlongsideDirectWalkToDownstreamStop() = runTest {
        // S1 is at the origin (~0 m walk), S2 is ~900 m east (within 2 km walk radius),
        // S3 is ~2 km east. Walking directly to S2 catches T2 (0 transfers, 08:25, ~900 m walk).
        // Riding T1 from S1 and transferring to T2 at S2 also arrives at 08:25 (1 transfer, ~0 m walk).
        // Per-origin scans keep the shorter-walk T1->T2 chain alive on the walking Pareto axis.
        val network = network(
            stops = listOf(
                stop("S1", -93.0000),
                stop("S2", -93.0114),
                stop("S3", -93.0250),
            ),
            trips = listOf(trip("T1"), trip("T2"), trip("T3")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
                row("T2", 1, "S2", null, "08:12:00"),
                row("T2", 2, "S3", "08:25:00", "08:25:00"),
                row("T3", 1, "S1", null, "08:02:00"),
                row("T3", 2, "S3", "08:30:00", "08:30:00"),
            ),
        )
        val req = request(GeoPoint(44.98, -93.0000), GeoPoint(44.98, -93.0250), 7, 0, maxTransfers = 1, maxWalkMeters = 1_500.0)
        val raptorJourneys = journeys(RaptorPlanner(network, zone).plan(req))
        val legChains = raptorJourneys.map { j -> transitLegs(j).map { it.tripKey.tripId } }

        assertTrue(listOf("T2") in legChains, "expected 0-transfer walk-to-S2 T2 ride, got $legChains")
        assertTrue(listOf("T1", "T2") in legChains, "expected shorter-walk T1->T2 transfer, got $legChains")
        assertTrue(listOf("T3") in legChains, "expected 0-transfer short-walk T3 ride, got $legChains")
    }

    @Test
    fun paretoPack9KeepsFasterTransferAndSlowerDirectWhilePruningDominated() = runTest {
        // MP-05 Gate 3: faster 1-transfer (08:22) AND slightly slower 0-transfer direct (08:30)
        // both survive; slower 1-transfer (08:35, same walk) is strictly dominated by direct and pruned.
        val network = network(
            stops = listOf(
                stop("S1", -93.000),
                stop("S2", -93.050, lat = 44.98),
                stop("S4", -93.050, lat = 44.99),
                stop("S3", -93.100),
            ),
            trips = listOf(trip("T_DIRECT"), trip("T_FAST_1"), trip("T_FAST_2"), trip("T_SLOW_1"), trip("T_SLOW_2")),
            times = listOf(
                row("T_DIRECT", 1, "S1", null, "08:00:00"),
                row("T_DIRECT", 2, "S3", "08:30:00", "08:30:00"),
                row("T_FAST_1", 1, "S1", null, "08:00:00"),
                row("T_FAST_1", 2, "S2", "08:10:00", "08:10:00"),
                row("T_FAST_2", 1, "S2", null, "08:12:00"),
                row("T_FAST_2", 2, "S3", "08:22:00", "08:22:00"),
                row("T_SLOW_1", 1, "S1", null, "08:00:00"),
                row("T_SLOW_1", 2, "S4", "08:15:00", "08:15:00"),
                row("T_SLOW_2", 1, "S4", null, "08:17:00"),
                row("T_SLOW_2", 2, "S3", "08:35:00", "08:35:00"),
            ),
        )
        val req = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 7, 45, maxTransfers = 1, maxWalkMeters = 500.0)
        val result = journeys(RaptorPlanner(network, zone).plan(req))
        val chains = result.map { j -> transitLegs(j).map { it.tripKey.tripId } }

        assertTrue(listOf("T_FAST_1", "T_FAST_2") in chains, "faster 1-transfer must survive, got $chains")
        assertTrue(listOf("T_DIRECT") in chains, "slower 0-transfer direct must survive, got $chains")
        assertTrue(listOf("T_SLOW_1", "T_SLOW_2") !in chains, "strictly dominated 1-transfer must be pruned, got $chains")
    }

    @Test
    fun closedFormFrequencyMatchesStaticPlannerAcrossMultiHourWindowAndExactTimes() = runTest {
        // MP-05 Gate 4: 16-hour window at 5-minute headway (193 runs within the 300-run bound)
        // plus an exact_times=1 schedule-based entry that must not synthesize headway runs.
        val freqNetwork = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050)),
            trips = listOf(trip("T_FREQ")),
            times = listOf(
                row("T_FREQ", 1, "S1", null, "06:00:00"),
                row("T_FREQ", 2, "S2", "06:12:00", "06:12:00"),
            ),
            frequencies = listOf(
                Frequency(
                    TripKey(feedId, "T_FREQ"),
                    GtfsServiceTime.parse("06:00:00"),
                    GtfsServiceTime.parse("22:00:00"),
                    300,
                    0,
                ),
            ),
        )
        val raptor = RaptorPlanner(freqNetwork, zone)
        val legacy = StaticNetworkPlanner(freqNetwork, zone)
        for ((h, m) in listOf(6 to 2, 12 to 33, 21 to 54)) {
            val req = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.050), h, m, maxTransfers = 0, maxWalkMeters = 500.0)
            val rBest = journeys(raptor.plan(req)).minBy { it.arrival }
            val sBest = journeys(legacy.plan(req)).minBy { it.arrival }
            assertEquals(sBest.departure, rBest.departure, "departure parity mismatch at $h:$m")
            assertEquals(sBest.arrival, rBest.arrival, "arrival parity mismatch at $h:$m")
        }

        // exact_times=1: only the 08:00 template run exists; 08:05 must not synthesize 08:10.
        val exactNetwork = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050)),
            trips = listOf(trip("T_EXACT")),
            times = listOf(
                row("T_EXACT", 1, "S1", null, "08:00:00"),
                row("T_EXACT", 2, "S2", "08:10:00", "08:10:00"),
            ),
            frequencies = listOf(
                Frequency(
                    TripKey(feedId, "T_EXACT"),
                    GtfsServiceTime.parse("08:00:00"),
                    GtfsServiceTime.parse("09:00:00"),
                    600,
                    1,
                ),
            ),
        )
        val exactReq = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.050), 8, 5, maxTransfers = 0, maxWalkMeters = 500.0)
        assertTrue(journeys(RaptorPlanner(exactNetwork, zone).plan(exactReq)).isEmpty())
        assertTrue(journeys(StaticNetworkPlanner(exactNetwork, zone).plan(exactReq)).isEmpty())
    }

    @Test
    fun dropOffProhibitedAndInaccessibleAlightingStopsAreRefused() = runTest {
        val dropOffNetwork = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050), stop("S3", -93.100)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00", pickupType = 0, dropOffType = 0),
                row("T1", 2, "S2", "08:10:00", "08:10:00", pickupType = 0, dropOffType = 1),
                row("T1", 3, "S3", "08:20:00", "08:20:00", pickupType = 0, dropOffType = 0),
            ),
        )
        val toS2 = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.050), 7, 50, maxTransfers = 0, maxWalkMeters = 200.0)
        assertTrue(journeys(RaptorPlanner(dropOffNetwork, zone).plan(toS2)).isEmpty(), "drop_off_type == 1 must refuse alighting")
        val toS3 = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 7, 50, maxTransfers = 0, maxWalkMeters = 200.0)
        assertTrue(journeys(RaptorPlanner(dropOffNetwork, zone).plan(toS3)).isNotEmpty(), "downstream drop_off_type == 0 stop must stay reachable")

        val stepFreeNetwork = network(
            stops = listOf(
                stop("S1", -93.000, wheelchairBoarding = 1),
                stop("S_BAD", -93.050, wheelchairBoarding = 2),
                stop("S_OK", -93.100, wheelchairBoarding = 1),
            ),
            trips = listOf(trip("T1", wheelchairAccessible = 1)),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S_BAD", "08:10:00", "08:10:00"),
                row("T1", 3, "S_OK", "08:20:00", "08:20:00"),
            ),
        )
        val toBadStepFree = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.050), 7, 50, maxTransfers = 0, stepFree = true, maxWalkMeters = 200.0)
        assertTrue(journeys(RaptorPlanner(stepFreeNetwork, zone).plan(toBadStepFree)).isEmpty(), "stepFree must refuse wheelchair_boarding == 2 alighting stop")
        val toOkStepFree = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 7, 50, maxTransfers = 0, stepFree = true, maxWalkMeters = 200.0)
        assertTrue(journeys(RaptorPlanner(stepFreeNetwork, zone).plan(toOkStepFree)).isNotEmpty())
    }

    @Test
    fun stepFreePathwaysRefuseStairsOnlySiblingAndAllowElevatorSibling() = runTest {
        val station = StopKey(feedId, "STN")
        val stops = listOf(
            stop("S1", -93.0000, wheelchairBoarding = 1),
            Stop(station, "STN", "Station", null, GeoPoint(44.98, -93.0505), null, 1, null, null, 1),
            stop("P1", -93.0500, wheelchairBoarding = 1, parentStation = station),
            stop("P2", -93.0510, wheelchairBoarding = 1, parentStation = station), // ~79 m from P1
            stop("S3", -93.1000, wheelchairBoarding = 1),
        )
        val stairs = Pathway(
            pathwayId = "PW_STAIRS",
            fromStopKey = StopKey(feedId, "P1"),
            toStopKey = StopKey(feedId, "P2"),
            mode = Pathway.MODE_STAIRS,
            isBidirectional = true,
            traversalTimeSeconds = null,
            stairCount = 24,
            maxSlope = null,
            minWidth = null,
        )
        val elevator = Pathway(
            pathwayId = "PW_ELEV",
            fromStopKey = StopKey(feedId, "P1"),
            toStopKey = StopKey(feedId, "P2"),
            mode = Pathway.MODE_ELEVATOR,
            isBidirectional = true,
            traversalTimeSeconds = null,
            stairCount = null,
            maxSlope = null,
            minWidth = null,
        )
        // 120 s gap (08:10 -> 08:12): flat walk ~79 m at 1.35 m/s = 58 s -> 1.4x = 82 s (catchable);
        // stairs walk ~79 m at 0.81 m/s = 97 s -> 1.4x = 136 s (NOT catchable within 120 s!).
        val tightTimes = listOf(
            row("T1", 1, "S1", null, "08:00:00"),
            row("T1", 2, "P1", "08:10:00", "08:10:00"),
            row("T2", 1, "P2", null, "08:12:00"),
            row("T2", 2, "S3", "08:25:00", "08:25:00"),
        )
        val ampleTimes = listOf(
            row("T1", 1, "S1", null, "08:00:00"),
            row("T1", 2, "P1", "08:10:00", "08:10:00"),
            row("T2", 1, "P2", null, "08:13:00"),
            row("T2", 2, "S3", "08:26:00", "08:26:00"),
        )
        val trips = listOf(trip("T1", wheelchairAccessible = 1), trip("T2", wheelchairAccessible = 1))

        val stairsOnlyAmple = network(stops, trips, ampleTimes, pathways = listOf(stairs))
        val stepFreeReq = request(GeoPoint(44.98, -93.0000), GeoPoint(44.98, -93.1000), 7, 50, maxTransfers = 1, stepFree = true, maxWalkMeters = 200.0)
        assertTrue(journeys(RaptorPlanner(stairsOnlyAmple, zone).plan(stepFreeReq)).isEmpty(), "stairs-only pathway must be refused in step-free mode")

        val stairsPlusElevatorAmple = network(stops, trips, ampleTimes, pathways = listOf(stairs, elevator))
        assertTrue(journeys(RaptorPlanner(stairsPlusElevatorAmple, zone).plan(stepFreeReq)).isNotEmpty(), "parallel elevator must allow step-free transfer")

        // Non-step-free R7 steps speed penalty + Plan N 1.4x factor on 120 s gap.
        val normalReq = stepFreeReq.copy(stepFree = false)
        val stairsOnlyTight = network(stops, trips, tightTimes, pathways = listOf(stairs))
        assertTrue(journeys(RaptorPlanner(stairsOnlyTight, zone).plan(normalReq)).isEmpty(), "stairs R7 + 1.4x penalty (136 s) must reject 120 s gap")
        val elevatorTight = network(stops, trips, tightTimes, pathways = listOf(stairs, elevator))
        assertTrue(journeys(RaptorPlanner(elevatorTight, zone).plan(normalReq)).isNotEmpty(), "elevator removes steps penalty so 82 s fits 120 s gap")
    }

    @Test
    fun crossDateOvernightTransferConnectsAcrossServiceDayBoundary() = runTest {
        val svcDay1 = ServiceKey(feedId, "DAY1")
        val svcDay2 = ServiceKey(feedId, "DAY2")
        val nextDate = LocalDate(2026, 10, 6)
        val network = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050), stop("S3", -93.100)),
            trips = listOf(trip("T1", service = svcDay1), trip("T2", service = svcDay2)),
            times = listOf(
                row("T1", 1, "S1", null, "23:50:00"),
                row("T1", 2, "S2", "24:05:00", "24:05:00"),
                row("T2", 1, "S2", null, "00:15:00"),
                row("T2", 2, "S3", "00:30:00", "00:30:00"),
            ),
            calendarDates = listOf(
                CalendarDate(svcDay1, serviceDate, ServiceExceptionType.ADDED),
                CalendarDate(svcDay2, nextDate, ServiceExceptionType.ADDED),
            ),
        )
        val req = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 23, 45, maxTransfers = 1, maxWalkMeters = 500.0)
        val result = journeys(RaptorPlanner(network, zone).plan(req))
        assertTrue(result.isNotEmpty(), "cross-date 23:50 -> 00:15 transfer must be found")
        val legs = transitLegs(result.first())
        assertEquals(listOf("T1", "T2"), legs.map { it.tripKey.tripId })
        assertEquals(serviceDate, legs[0].serviceDate)
        assertEquals(nextDate, legs[1].serviceDate)
        assertEquals(LocalDateTime(2026, 10, 6, 0, 30).toInstant(zone), legs[1].arrival)
    }

    @Test
    fun staySeatedAllowsZeroBufferContinuationAndType5VetoesIt() = runTest {
        // 15-second gap between T1 arrival (08:10:00) and T2 departure (08:10:15):
        // below the 60 s same-stop minimum boarding buffer unless stay-seated applies.
        val stops = listOf(stop("S1", -93.000), stop("S2", -93.050), stop("S3", -93.100))
        val times = listOf(
            row("T1", 1, "S1", null, "08:00:00"),
            row("T1", 2, "S2", "08:10:00", "08:10:00"),
            row("T2", 1, "S2", null, "08:10:15"),
            row("T2", 2, "S3", "08:20:00", "08:20:00"),
        )
        val req = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.100), 7, 50, maxTransfers = 1, maxWalkMeters = 500.0)

        val ordinary = network(stops, listOf(trip("T1"), trip("T2")), times)
        assertTrue(journeys(RaptorPlanner(ordinary, zone).plan(req)).isEmpty(), "15 s gap must be rejected without stay-seated")

        val explicitStaySeated = network(
            stops,
            listOf(trip("T1"), trip("T2")),
            times,
            transfers = listOf(
                Transfer(
                    fromStopKey = StopKey(feedId, "S2"),
                    toStopKey = StopKey(feedId, "S2"),
                    type = TransferType.STAY_SEATED,
                    minTransferSeconds = null,
                    fromTripKey = TripKey(feedId, "T1"),
                    toTripKey = TripKey(feedId, "T2"),
                ),
            ),
        )
        val stayResult = journeys(RaptorPlanner(explicitStaySeated, zone).plan(req))
        assertTrue(stayResult.isNotEmpty(), "TransferType.STAY_SEATED must allow 0-buffer continuation")
        assertEquals(listOf("T1", "T2"), transitLegs(stayResult.first()).map { it.tripKey.tripId })

        val blockLinked = network(stops, listOf(trip("T1", blockId = "BLK1"), trip("T2", blockId = "BLK1")), times)
        assertTrue(journeys(RaptorPlanner(blockLinked, zone).plan(req)).isNotEmpty(), "matching blockId must allow stay-seated continuation")

        val vetoed = network(
            stops,
            listOf(trip("T1", blockId = "BLK1"), trip("T2", blockId = "BLK1")),
            times,
            transfers = listOf(
                Transfer(
                    fromStopKey = StopKey(feedId, "S2"),
                    toStopKey = StopKey(feedId, "S2"),
                    type = TransferType.STAY_SEATED_NOT_ALLOWED,
                    minTransferSeconds = null,
                    fromTripKey = TripKey(feedId, "T1"),
                    toTripKey = TripKey(feedId, "T2"),
                ),
            ),
        )
        assertTrue(journeys(RaptorPlanner(vetoed, zone).plan(req)).isEmpty(), "TransferType.STAY_SEATED_NOT_ALLOWED must veto stay-seated")
    }

    @Test
    fun customTimeAccessorSeamOverridesTimetableLookups() = runTest {
        val network = network(
            stops = listOf(stop("S1", -93.000), stop("S2", -93.050)),
            trips = listOf(trip("T1")),
            times = listOf(
                row("T1", 1, "S1", null, "08:00:00"),
                row("T1", 2, "S2", "08:10:00", "08:10:00"),
            ),
        )
        val shiftedAccessor = RaptorTimeAccessor { tripKey ->
            listOf(
                row(tripKey.tripId, 1, "S1", null, "08:05:00"),
                row(tripKey.tripId, 2, "S2", "08:15:00", "08:15:00"),
            )
        }
        val req = request(GeoPoint(44.98, -93.000), GeoPoint(44.98, -93.050), 8, 2, maxTransfers = 0, maxWalkMeters = 500.0)
        assertTrue(journeys(RaptorPlanner(network, zone).plan(req)).isEmpty(), "static 08:00 trip is missed at 08:02")
        val customJourneys = journeys(RaptorPlanner(network, zone, timeAccessor = shiftedAccessor).plan(req))
        assertTrue(customJourneys.isNotEmpty(), "custom RaptorTimeAccessor 08:05 trip must be boarded at 08:02")
        val leg = transitLegs(customJourneys.first()).first()
        assertEquals(LocalDateTime(2026, 10, 5, 8, 5).toInstant(zone), leg.departure)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 15).toInstant(zone), leg.arrival)
    }
}
