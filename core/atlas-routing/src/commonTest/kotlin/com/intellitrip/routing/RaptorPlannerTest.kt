// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.domain.TripUpdate
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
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

    private fun stop(id: String, lon: Double, lat: Double = 44.98, wheelchairBoarding: Int? = null) =
        Stop(StopKey(feedId, id), id, "Stop $id", null, GeoPoint(lat, lon), null, 0, null, null, wheelchairBoarding)

    private fun trip(id: String, wheelchairAccessible: Int? = null) = Trip(
        TripKey(feedId, id), routeKey, serviceKey, null, 0, null, null, wheelchairAccessible,
    )

    private fun time(value: String?) = value?.let { GtfsServiceTime.parse(it) }

    private fun row(
        tripId: String,
        seq: Int,
        stopId: String,
        arrival: String?,
        departure: String?,
    ) = StopTime(
        TripKey(feedId, tripId), StopKey(feedId, stopId), seq, time(arrival), time(departure),
        null, null, null, null,
    )

    private fun network(
        stops: List<Stop>,
        trips: List<Trip>,
        times: List<StopTime>,
        frequencies: List<Frequency> = emptyList(),
    ) = RoutingNetwork(
        feedId = feedId,
        metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null),
        routes = listOf(com.intellitrip.domain.Route(routeKey, null, "R", "Route", null, 3, null, null, null, null)),
        stops = stops,
        trips = trips,
        stopTimes = times,
        frequencies = frequencies,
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
}
