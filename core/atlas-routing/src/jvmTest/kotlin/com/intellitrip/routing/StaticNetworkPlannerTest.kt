package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Test-only transport failure, standing in for any throwable the network layer reports. */
class RoutingTransportException(message: String) : Exception(message)

class StaticNetworkPlannerTest {

    private val planner = StaticNetworkPlanner(RoutingFixtures.network, RoutingFixtures.zone)

    private fun success(): List<com.intellitrip.domain.JourneyOption> = runBlocking {
        val result = planner.plan(RoutingFixtures.request())
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        result.data
    }

    @Test
    fun producesMultimodalJourney() {
        val journeys = success()
        assertTrue(journeys.isNotEmpty())
        val journey = journeys.first()
        assertTrue(journey.legs.first() is Leg.WalkLeg)
        assertTrue(journey.legs.any { it is Leg.Transit })
        assertTrue(journey.legs.last() is Leg.WalkLeg)
    }

    @Test
    fun transitLegCarriesIdentityAndSchedule() {
        val journey = success().first { j -> j.legs.any { it is Leg.Transit && it.tripKey == RoutingFixtures.tripA1.key } }
        val transit = journey.legs.filterIsInstance<Leg.Transit>().first { it.tripKey == RoutingFixtures.tripA1.key }
        assertEquals(RoutingFixtures.routeA.key, transit.routeKey)
        assertEquals(StopKey(RoutingFixtures.feedId, "S1"), transit.fromStopKey)
        assertEquals(StopKey(RoutingFixtures.feedId, "S2"), transit.toStopKey)
        assertNotNull(transit.scheduledDeparture)
        assertEquals(10.minutes, transit.duration)
    }

    @Test
    fun journeyTimesAreConsistent() {
        val journey = success().first()
        assertTrue(journey.departure <= journey.arrival)
        assertEquals(journey.arrival - journey.departure, journey.duration)
    }

    @Test
    fun directJourneyHasNoTransfers() {
        val journey = success().first { it.id.endsWith("direct") }
        assertEquals(0, journey.transferCount)
    }

    @Test
    fun transferJourneyCarriesTransferConnection() {
        val journey = success().firstOrNull { it.id.endsWith("transfer") }
        assertNotNull(journey, "expected a transfer journey")
        assertEquals(1, journey.transferCount)
        val transfer = journey.transfers.single()
        assertEquals(StopKey(RoutingFixtures.feedId, "S2"), transfer.transferStop)
        assertNotNull(transfer.scheduledBuffer)
        // journey itself carries no confidence; the connection does
        assertEquals(0, journey.legs.count { it is Leg.WalkLeg } - 2)
    }

    @Test
    fun transferConnectionLinksArrivingAndDepartingLegs() {
        val journey = success().first { it.transfers.isNotEmpty() }
        val transfer = journey.transfers.single()
        val transitLegs = journey.legs.filterIsInstance<Leg.Transit>()
        assertTrue(transitLegs.contains(transfer.arrivingLeg))
        assertTrue(transitLegs.contains(transfer.departingLeg))
    }

    @Test
    fun realtimeUpdatesAnnotateJourney() {
        val delayed = TripUpdate(
            tripKey = RoutingFixtures.tripA1.key,
            routeKey = RoutingFixtures.routeA.key,
            vehicleKey = null,
            directionId = 0,
            startDate = null,
            startTime = null,
            timestamp = Instant.DISTANT_PAST,
            scheduleRelationship = com.intellitrip.domain.ScheduleRelationship.SCHEDULED,
            stopTimeUpdates = listOf(
                StopTimeUpdate(StopKey(RoutingFixtures.feedId, "S1"), null, 600),
            ),
        )
        val result = planner.planWithRealtime(RoutingFixtures.request(), listOf(delayed))
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val transit = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .first { it.tripKey == RoutingFixtures.tripA1.key }
        assertEquals(600, transit.delaySeconds)
        assertEquals(RealtimeStatus.DELAYED, transit.realtimeStatus)
        // realtime never rewrites the schedule
        assertNotNull(transit.scheduledDeparture)
    }

    @Test
    fun boardStopInheritsUpstreamDelay() {
        // M9: T1 gains an earlier stop S0 (07:55) before the S1 board stop,
        // and the feed reports a delay only at S0. The S1 leg must carry
        // that delay. S0 sits ~4 km south of the origin, outside the 2 km
        // walk limit, so the journey can only board at S1 — the delay on
        // the S1 leg is propagated, never the board stop's own.
        val s0 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S0"), "S0", "Zeroth", null,
            GeoPoint(44.9400, -93.2650), null, 0, null, null,
        )
        val stops = RoutingFixtures.network.stops + s0
        val times = RoutingFixtures.stopTimes.filter { it.tripKey != RoutingFixtures.tripA1.key } +
            listOf(
                com.intellitrip.domain.StopTime(RoutingFixtures.tripA1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S0"), 1, com.intellitrip.domain.GtfsServiceTime.parse("07:55:00"), com.intellitrip.domain.GtfsServiceTime.parse("07:55:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(RoutingFixtures.tripA1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 2, com.intellitrip.domain.GtfsServiceTime.parse("08:00:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:00:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(RoutingFixtures.tripA1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 3, com.intellitrip.domain.GtfsServiceTime.parse("08:10:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:10:00"), null, null, null, null),
            )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = RoutingFixtures.network.trips,
            stopTimes = times,
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val delayed = TripUpdate(
            tripKey = RoutingFixtures.tripA1.key,
            routeKey = RoutingFixtures.routeA.key,
            vehicleKey = null,
            directionId = 0,
            startDate = null,
            startTime = null,
            timestamp = Instant.DISTANT_PAST,
            scheduleRelationship = com.intellitrip.domain.ScheduleRelationship.SCHEDULED,
            stopTimeUpdates = listOf(
                StopTimeUpdate(StopKey(RoutingFixtures.feedId, "S0"), null, 600, stopSequence = 1),
            ),
        )
        val result = p.planWithRealtime(RoutingFixtures.request(), listOf(delayed))
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val transit = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .first { it.tripKey == RoutingFixtures.tripA1.key }
        assertEquals(StopKey(RoutingFixtures.feedId, "S1"), transit.fromStopKey)
        assertEquals(600, transit.delaySeconds)
        assertEquals(RealtimeStatus.DELAYED, transit.realtimeStatus)
        // Propagation annotates the leg only: the schedule never moves.
        assertNotNull(transit.scheduledDeparture)
    }

    @Test
    fun noRealtimeLeavesStatusUnknown() {
        val transit = success().flatMap { it.legs }.filterIsInstance<Leg.Transit>().first()
        assertEquals(RealtimeStatus.NO_DATA, transit.realtimeStatus)
        assertEquals(null, transit.delaySeconds)
    }

    @Test
    fun unreachableDestinationReturnsPartialResult() {
        val request = RoutingFixtures.request().copy(destination = GeoPoint(45.50, -94.00))
        val result = runBlocking { planner.plan(request) }
        assertIs<ProviderResult.PartialResult<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.missing.isNotEmpty())
        assertNotNull(result.freshness)
    }

    @Test
    fun serviceTimesConvertAcrossMidnight() {
        val late = com.intellitrip.domain.GtfsServiceTime.parse("25:30:00")
        val instant = late.instantOn(RoutingFixtures.serviceDate, RoutingFixtures.zone)
        assertNotNull(instant)
        val local = instant.toLocalDateTime(RoutingFixtures.zone)
        // 25:30 service time lands on 01:30 the following calendar day
        assertEquals(1, local.hour)
        assertEquals(30, local.minute)
        assertEquals(RoutingFixtures.serviceDate.plus(1, DateTimeUnit.DAY), local.date)
    }

    @Test
    fun serviceTimesAnchorAtNoonMinusTwelveHoursOnDstSundays() {
        // Audit M1 / Plan A, planner surface of the same anchor. On the
        // spring-forward Sunday noon is CDT (17:00 UTC); on the fall-back
        // Sunday noon is CST (18:00 UTC). A midnight anchor would put every
        // post-transition departure one hour off.
        val springForward = LocalDate(2026, 3, 8)
        assertEquals(
            Instant.parse("2026-03-08T15:00:00Z"),
            com.intellitrip.domain.GtfsServiceTime.parse("10:00:00").instantOn(springForward, RoutingFixtures.zone),
        )
        assertEquals(
            Instant.parse("2026-03-09T06:30:00Z"),
            com.intellitrip.domain.GtfsServiceTime.parse("25:30:00").instantOn(springForward, RoutingFixtures.zone),
        )
        val fallBack = LocalDate(2026, 11, 1)
        assertEquals(
            Instant.parse("2026-11-01T16:00:00Z"),
            com.intellitrip.domain.GtfsServiceTime.parse("10:00:00").instantOn(fallBack, RoutingFixtures.zone),
        )
        assertEquals(
            Instant.parse("2026-11-02T07:30:00Z"),
            com.intellitrip.domain.GtfsServiceTime.parse("25:30:00").instantOn(fallBack, RoutingFixtures.zone),
        )
    }

    // Audit M2 / Plan B fixtures: 2026-10-02 is a Friday, 2026-10-03 a
    // Saturday (RoutingFixtures.serviceDate, 2026-10-05, is the Monday).
    private val friday = LocalDate(2026, 10, 2)
    private val saturday = LocalDate(2026, 10, 3)
    private val fridayService = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "FRI")
    private val saturdayService = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "SAT")
    private val nightTrip = com.intellitrip.domain.Trip(
        key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "N1"),
        routeKey = RoutingFixtures.routeA.key,
        serviceKey = fridayService,
        headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
    )
    private val nightTimes = listOf(
        com.intellitrip.domain.StopTime(nightTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("25:15:00"), com.intellitrip.domain.GtfsServiceTime.parse("25:15:00"), null, null, null, null),
        com.intellitrip.domain.StopTime(nightTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("25:45:00"), com.intellitrip.domain.GtfsServiceTime.parse("25:45:00"), null, null, null, null),
    )

    /** Friday-only network carrying the 25:15 overnight trip S1 -> S3. */
    private fun fridayNightNetwork() = RoutingNetwork(
        feedId = RoutingFixtures.feedId,
        metadata = RoutingFixtures.network.metadata,
        routes = RoutingFixtures.network.routes,
        stops = RoutingFixtures.network.stops,
        trips = listOf(nightTrip),
        stopTimes = nightTimes,
        calendars = listOf(
            com.intellitrip.domain.Calendar(
                serviceKey = fridayService,
                daysOfWeek = setOf(DayOfWeek.FRIDAY),
                startDate = friday.minus(1, DateTimeUnit.YEAR),
                endDate = friday.plus(1, DateTimeUnit.YEAR),
            ),
        ),
    )

    private fun saturdayAt(hour: Int, minute: Int): Instant =
        LocalDateTime(saturday.year, saturday.monthNumber, saturday.dayOfMonth, hour, minute).toInstant(RoutingFixtures.zone)

    private fun fridayAt(hour: Int, minute: Int): Instant =
        LocalDateTime(friday.year, friday.monthNumber, friday.dayOfMonth, hour, minute).toInstant(RoutingFixtures.zone)

    private val sunday = LocalDate(2026, 10, 4)

    private fun sundayAt(hour: Int, minute: Int): Instant =
        LocalDateTime(sunday.year, sunday.monthNumber, sunday.dayOfMonth, hour, minute).toInstant(RoutingFixtures.zone)

    @Test
    fun yesterdayServiceDayOvernightTripPlansAfterMidnight() {
        // Audit M2 / Plan B acceptance: the Friday-only 25:15 trip planned
        // at Sat 01:15 returns a journey with serviceDate Friday. Before
        // the fix the planner derived one service date (Saturday) from
        // departAt and the trip was invisible.
        val p = StaticNetworkPlanner(fridayNightNetwork(), RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = saturdayAt(1, 15))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertEquals(1, result.data.size, "expected the one overnight journey, got ${result.data.map { it.id }}")
        val transit = result.data.single().legs.filterIsInstance<Leg.Transit>().single()
        assertEquals(nightTrip.key, transit.tripKey)
        assertEquals(friday, transit.serviceDate)
        assertEquals(saturdayAt(1, 15), transit.departure)
        assertEquals(saturdayAt(1, 45), transit.arrival)
        assertTrue(result.data.single().id.contains("2026-10-02"), "journey id must carry the Friday service date, got ${result.data.single().id}")
    }

    @Test
    fun yesterdayServiceDayOvernightTripGoneAfterDeparture() {
        // Same trip planned at Sat 03:00, after its 01:15 departure,
        // returns none: yesterday's service day is a candidate, not a
        // free pass past the departure window.
        val p = StaticNetworkPlanner(fridayNightNetwork(), RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = saturdayAt(3, 0))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.data.isEmpty(), "departed overnight trip must not plan, got ${result.data.map { it.id }}")
    }

    @Test
    fun overnightFrequencyRunIsNotDuplicatedAcrossServiceDates() {
        // Audit M2 / Plan B acceptance: a frequency trip active on both
        // dates produces the same physical departure twice — 26:00 on
        // Friday service and 02:00 on Saturday service are one bus at
        // Sat 02:00. The planner must return it once.
        val freqTrip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "F1"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        val freqTimes = listOf(
            com.intellitrip.domain.StopTime(freqTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("00:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:30:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(freqTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("01:00:00"), com.intellitrip.domain.GtfsServiceTime.parse("01:00:00"), null, null, null, null),
        )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(freqTrip),
            stopTimes = freqTimes,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = freqTrip.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("00:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("27:00:00"),
                    headwaySeconds = 3600,
                    exactTimes = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = saturdayAt(1, 15))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        // Friday-service runs at Sat 02:00 + 03:00, Saturday-service runs
        // at Sat 02:00 + 03:00 + 04:00: five candidates, three buses.
        val departures = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .map { it.departure }
        assertEquals(
            listOf(saturdayAt(2, 0), saturdayAt(3, 0), saturdayAt(4, 0)),
            departures.sorted(),
            "each physical departure exactly once, got $departures",
        )
        // On a tie the surviving journey keeps yesterday's service date.
        val twoAm = result.data.single { it.legs.filterIsInstance<Leg.Transit>().single().departure == saturdayAt(2, 0) }
        assertEquals(friday, twoAm.legs.filterIsInstance<Leg.Transit>().single().serviceDate)
        val fourAm = result.data.single { it.legs.filterIsInstance<Leg.Transit>().single().departure == saturdayAt(4, 0) }
        assertEquals(saturday, fourAm.legs.filterIsInstance<Leg.Transit>().single().serviceDate)
    }

    @Test
    fun plannerAgreesWithBoardOnOvernightDeparture() {
        // Audit M2 / Plan B acceptance: board/planner agreement. The board
        // lists departures from the surrounding service dates
        // (DepartureBoard.occurrences); the app module is not visible from
        // this test module, so the board rule is replicated here — one
        // occurrence per active date whose instant falls in the board
        // window — and the planner's journeys must match it exactly.
        val net = fridayNightNetwork()
        val now = saturdayAt(1, 15)
        val boardOccurrences = (-1..1)
            .map { saturday.plus(it, DateTimeUnit.DAY) }
            .filter { net.isActive(fridayService, it) }
            .map { date ->
                com.intellitrip.domain.GtfsServiceTime.parse("25:15:00").instantOn(date, RoutingFixtures.zone) to date
            }
            .filter { (instant, _) -> instant >= now - 60.seconds && instant <= now + 2.hours }
        assertEquals(
            listOf(now to friday),
            boardOccurrences,
            "board fixture must show exactly the Friday 25:15 departure",
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = now)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val plannerDepartures = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .map { it.departure to it.serviceDate }
        assertEquals(boardOccurrences, plannerDepartures, "planner must return exactly what the board shows")
    }

    /** Saturday-only network carrying a 00:15 just-past-midnight trip S1 -> S3. */
    private fun saturdayNightNetwork() = RoutingNetwork(
        feedId = RoutingFixtures.feedId,
        metadata = RoutingFixtures.network.metadata,
        routes = RoutingFixtures.network.routes,
        stops = RoutingFixtures.network.stops,
        trips = listOf(
            com.intellitrip.domain.Trip(
                key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "N2"),
                routeKey = RoutingFixtures.routeA.key,
                serviceKey = saturdayService,
                headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
            ),
        ),
        stopTimes = listOf(
            com.intellitrip.domain.StopTime(com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "N2"), com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("00:15:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:15:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "N2"), com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("00:45:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:45:00"), null, null, null, null),
        ),
        calendars = listOf(
            com.intellitrip.domain.Calendar(
                serviceKey = saturdayService,
                daysOfWeek = setOf(DayOfWeek.SATURDAY),
                startDate = friday.minus(1, DateTimeUnit.YEAR),
                endDate = friday.plus(1, DateTimeUnit.YEAR),
            ),
        ),
    )

    @Test
    fun nextDayServiceDateOvernightTripPlansBeforeMidnight() {
        // Audit M2 / Plan B follow-up (+1 side): the Saturday-only 00:15
        // trip planned at Friday 23:30 returns a journey with serviceDate
        // Saturday. Before the fix the planner only asked for {Thu, Fri}
        // and the trip was invisible while the board showed it.
        val p = StaticNetworkPlanner(saturdayNightNetwork(), RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = fridayAt(23, 30))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertEquals(1, result.data.size, "expected the one next-day journey, got ${result.data.map { it.id }}")
        val transit = result.data.single().legs.filterIsInstance<Leg.Transit>().single()
        assertEquals(saturday, transit.serviceDate)
        assertEquals(saturdayAt(0, 15), transit.departure)
        assertEquals(saturdayAt(0, 45), transit.arrival)
        assertTrue(result.data.single().id.contains("2026-10-03"), "journey id must carry the Saturday service date, got ${result.data.single().id}")
    }

    /** Friday first leg + Saturday second leg: the cross-date transfer network. */
    private fun crossDateTransferNetwork(): RoutingNetwork {
        val firstTrip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "X1"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = fridayService,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        val secondTrip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "X2"),
            routeKey = RoutingFixtures.routeB.key,
            serviceKey = saturdayService,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(firstTrip, secondTrip),
            stopTimes = listOf(
                com.intellitrip.domain.StopTime(firstTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("24:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("24:30:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(firstTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 2, com.intellitrip.domain.GtfsServiceTime.parse("24:50:00"), com.intellitrip.domain.GtfsServiceTime.parse("24:50:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(secondTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 1, com.intellitrip.domain.GtfsServiceTime.parse("01:05:00"), com.intellitrip.domain.GtfsServiceTime.parse("01:05:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(secondTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("01:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("01:30:00"), null, null, null, null),
            ),
            calendars = listOf(
                com.intellitrip.domain.Calendar(
                    serviceKey = fridayService,
                    daysOfWeek = setOf(DayOfWeek.FRIDAY),
                    startDate = friday.minus(1, DateTimeUnit.YEAR),
                    endDate = friday.plus(1, DateTimeUnit.YEAR),
                ),
                com.intellitrip.domain.Calendar(
                    serviceKey = saturdayService,
                    daysOfWeek = setOf(DayOfWeek.SATURDAY),
                    startDate = friday.minus(1, DateTimeUnit.YEAR),
                    endDate = friday.plus(1, DateTimeUnit.YEAR),
                ),
            ),
        )
    }

    @Test
    fun crossDateTransferFindsNextDaySecondLeg() {
        // Audit M2 / Plan B follow-up (cross-date transfers): the
        // Friday-service first leg S1 -> S2 arrives 24:50 (Sat 00:50) and
        // the Saturday-service second leg leaves S2 at 01:05. Before the
        // fix each buildOptions run only saw its own service date, so the
        // Friday run found no onward trip and the Saturday run found no
        // first leg. Isolated to the two trips (Plan D fix-chain lesson:
        // fixture trips crowd maxJourneys = 5).
        val p = StaticNetworkPlanner(crossDateTransferNetwork(), RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = fridayAt(23, 45))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val transferJourneys = result.data.filter { it.transfers.isNotEmpty() }
        assertEquals(1, transferJourneys.size, "expected exactly one cross-date transfer journey, got ${result.data.map { it.id }}")
        val journey = transferJourneys.single()
        assertEquals(1, journey.transferCount)
        val transits = journey.legs.filterIsInstance<Leg.Transit>()
        assertEquals(2, transits.size)
        assertEquals(friday, transits[0].serviceDate)
        assertEquals(saturday, transits[1].serviceDate)
        assertEquals(saturdayAt(0, 30), transits[0].departure)
        assertEquals(saturdayAt(0, 50), transits[0].arrival)
        assertEquals(saturdayAt(1, 5), transits[1].departure)
        assertEquals(saturdayAt(1, 30), transits[1].arrival)
        assertEquals(StopKey(RoutingFixtures.feedId, "S2"), journey.transfers.single().transferStop)
        assertEquals(15.minutes, journey.transfers.single().scheduledBuffer)
    }

    @Test
    fun overnightFrequencyRunIsNotDuplicatedAcrossThreeServiceDates() {
        // Audit M2 / Plan B follow-up (+1 side): with the planner now
        // searching {Fri, Sat, Sun}, a frequency trip active on all three
        // days reaches the same physical departure from more than one
        // date. Each bus must be returned once, and the survivor keeps
        // the earliest service date (Friday) — the candidate-date
        // ordering rule. The window runs to 51:00 because a 27:00 window
        // can only overlap two service dates: the same instant needs
        // Friday-service 48:00, Saturday-service 24:00 and Sunday-service
        // 00:00, and only a window past 48:00 holds all three.
        val weekendService = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "WKD")
        val freqTrip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "F3"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = weekendService,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        val freqTimes = listOf(
            com.intellitrip.domain.StopTime(freqTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("00:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:30:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(freqTrip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("01:00:00"), com.intellitrip.domain.GtfsServiceTime.parse("01:00:00"), null, null, null, null),
        )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(freqTrip),
            stopTimes = freqTimes,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = freqTrip.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("00:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("51:00:00"),
                    headwaySeconds = 3600,
                    exactTimes = 0,
                ),
            ),
            calendars = listOf(
                com.intellitrip.domain.Calendar(
                    serviceKey = weekendService,
                    daysOfWeek = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                    startDate = friday.minus(1, DateTimeUnit.YEAR),
                    endDate = friday.plus(1, DateTimeUnit.YEAR),
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = saturdayAt(23, 0))) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        // Friday-service runs at Sat 23:00 + Sun 00:00/01:00/02:00,
        // Saturday-service runs at the same four instants, Sunday-service
        // runs at Sun 00:00/01:00/02:00: eleven candidates, four buses.
        val departures = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .map { it.departure }
        assertEquals(
            listOf(saturdayAt(23, 0), sundayAt(0, 0), sundayAt(1, 0), sundayAt(2, 0)),
            departures.sorted(),
            "each physical departure exactly once, got $departures",
        )
        // On a tie the surviving journey keeps the earliest service date.
        for (journey in result.data) {
            val transit = journey.legs.filterIsInstance<Leg.Transit>().single()
            assertEquals(friday, transit.serviceDate, "survivor must keep Friday, got ${transit.serviceDate} for ${transit.departure}")
        }
    }

    @Test
    fun walkOutEndsAtBoarding() {
        val journey = success().first { it.id.endsWith("direct") }
        val walkOut = journey.legs.first() as Leg.WalkLeg
        val transit = journey.legs.filterIsInstance<Leg.Transit>().first()
        // The origin walk must finish at boarding, not start there: a rider who
        // walks for 20 minutes cannot board the instant the walk begins.
        assertEquals(transit.departure, walkOut.end)
        assertTrue(walkOut.start <= transit.departure)
        assertTrue(journey.departure == walkOut.start)
    }

    @Test
    fun walkOutStartsBeforeBoardingWhenWalkingIsNeeded() {
        // Origin is ~110 m south of S1, so the walk takes ~80 s and must start
        // before the bus leaves.
        val req = RoutingFixtures.request().copy(origin = GeoPoint(44.9768, -93.2650))
        val result = kotlinx.coroutines.runBlocking { planner.plan(req) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val journey = result.data.first { it.id.endsWith("direct") }
        val walkOut = journey.legs.first() as Leg.WalkLeg
        val transit = journey.legs.filterIsInstance<Leg.Transit>().first()
        assertTrue(walkOut.meters > 0)
        assertEquals(transit.departure, walkOut.end)
        assertTrue(walkOut.start < transit.departure)
    }

    @Test
    fun walkingTransferIsCatchableOnlyWithEnoughBuffer() {
        // S4 is ~110 m north of S2. T2 boards at S4, not S2, so the only way
        // to S3 is via transfers.txt S2->S4. Departure at 08:12 is 120 s after
        // arrival at 08:10; walking takes ~80 s, so it is catchable.
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), "S4", "Fourth", null,
            GeoPoint(44.9870, -93.2650), null, 0, null, null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val times = RoutingFixtures.stopTimes.filter { it.tripKey != RoutingFixtures.tripB1.key } +
            listOf(
                com.intellitrip.domain.StopTime(
                    tripKey = RoutingFixtures.tripB1.key,
                    stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
                    stopSequence = 1,
                    arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"),
                    departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"),
                    pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
                ),
                com.intellitrip.domain.StopTime(
                    tripKey = RoutingFixtures.tripB1.key,
                    stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"),
                    stopSequence = 2,
                    arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:25:00"),
                    departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:25:00"),
                    pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
                ),
            )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1, RoutingFixtures.tripC1),
            stopTimes = times,
            transfers = listOf(
                com.intellitrip.domain.Transfer(
                    fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                    toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
                    type = com.intellitrip.domain.TransferType.TRANSFER,
                    minTransferSeconds = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val journey = result.data.firstOrNull { it.transfers.isNotEmpty() }
        assertNotNull(journey, "expected a walking-transfer journey, got ${result.data.map { it.id }}")
        val walking = journey.transfers.single().walkingDuration
        assertNotNull(walking)
        assertTrue(walking.inWholeSeconds > 0, "walking transfer must carry walking time, got $walking")
    }

    /**
     * Audit M10 / Plan J acceptance tests. Each builds an isolated network
     * with only T1 (S1 -> S2, arriving 08:10) and T2 (onward to S3), so the
     * transfer journey under test can never be crowded out by fixture trips
     * (the planner caps results at maxJourneys = 5).
     */
    private fun singleTransferNetwork(
        secondBoardStop: String = "S2",
        secondDeparture: String,
        secondArrival: String = "08:25:00",
        stops: List<com.intellitrip.domain.Stop> = RoutingFixtures.network.stops,
        transfers: List<com.intellitrip.domain.Transfer> = emptyList(),
    ): RoutingNetwork {
        val times = RoutingFixtures.stopTimes.filter { it.tripKey == RoutingFixtures.tripA1.key } +
            listOf(
                com.intellitrip.domain.StopTime(
                    tripKey = RoutingFixtures.tripB1.key,
                    stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, secondBoardStop),
                    stopSequence = 1,
                    arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse(secondDeparture),
                    departureTime = com.intellitrip.domain.GtfsServiceTime.parse(secondDeparture),
                    pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
                ),
                com.intellitrip.domain.StopTime(
                    tripKey = RoutingFixtures.tripB1.key,
                    stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"),
                    stopSequence = 2,
                    arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse(secondArrival),
                    departureTime = com.intellitrip.domain.GtfsServiceTime.parse(secondArrival),
                    pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
                ),
            )
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1),
            stopTimes = times,
            transfers = transfers,
        )
    }

    private fun planSingleTransfer(network: RoutingNetwork): List<com.intellitrip.domain.JourneyOption> {
        val planner = StaticNetworkPlanner(network, RoutingFixtures.zone)
        val result = runBlocking { planner.plan(RoutingFixtures.request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        return result.data
    }

    @Test
    fun sameStopDepartureAtArrivalIsNotOffered() {
        // Audit M10 / Plan J: T1 arrives at S2 at 08:10; T2 leaving S2 in
        // the same second was "catchable" under the old 0 s same-stop buffer.
        val journeys = planSingleTransfer(singleTransferNetwork(secondDeparture = "08:10:00"))
        assertTrue(
            journeys.none { it.transfers.isNotEmpty() },
            "a departure at arrival + 0 s must never be offered, got ${journeys.map { it.id }}",
        )
    }

    @Test
    fun sameStopDepartureAtDefaultBufferIsOffered() {
        // Departure exactly DEFAULT_MIN_TRANSFER_SECONDS after arrival is the
        // earliest catchable one (earliestCatchableRun admits departures at
        // or after the earliest boarding second).
        val journeys = planSingleTransfer(singleTransferNetwork(secondDeparture = "08:11:00"))
        val journey = journeys.firstOrNull { it.transfers.isNotEmpty() }
        assertNotNull(journey, "departure at arrival + default buffer must be offered, got ${journeys.map { it.id }}")
        assertEquals(
            StaticNetworkPlanner.DEFAULT_MIN_TRANSFER_SECONDS.seconds,
            journey.transfers.single().scheduledBuffer,
        )
    }

    @Test
    fun largerFeedMinTransferTimeWins() {
        // S4 is ~110 m north of S2 (walk ~82 s at 1.35 m/s). transfers.txt
        // S2 -> S4 sets min_transfer_time 300 s, so the buffer is
        // walk + 300 s (~382 s) — a departure 180 s after arrival is past
        // the default buffer but still not catchable.
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), "S4", "Fourth", null,
            GeoPoint(44.9870, -93.2650), null, 0, null, null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val transfers = listOf(
            com.intellitrip.domain.Transfer(
                fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
                type = com.intellitrip.domain.TransferType.TRANSFER,
                minTransferSeconds = 300,
            ),
        )
        val early = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:13:00", secondArrival = "08:30:00", stops = stops, transfers = transfers),
        )
        assertTrue(
            early.none { it.transfers.isNotEmpty() },
            "departure 180 s after arrival must not beat a 300 s feed min_transfer_time, got ${early.map { it.id }}",
        )
        val onTime = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:17:00", secondArrival = "08:30:00", stops = stops, transfers = transfers),
        )
        assertNotNull(
            onTime.firstOrNull { it.transfers.isNotEmpty() },
            "departure 420 s after arrival must clear walk (~82 s) + 300 s feed buffer, got ${onTime.map { it.id }}",
        )
    }

    @Test
    fun siblingStationFeedMinTransferTimeIsHonoured() {
        // S2 and S2B share parent station ST at the same coordinates, so the
        // walk is 0 s; transfers.txt S2 -> S2B sets min_transfer_time 120 s.
        // A departure at +60 s clears the default buffer but not the feed value.
        val station = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "ST"), "ST", "Central", null,
            GeoPoint(44.9860, -93.2650), null, 1, null, null,
        )
        val s2 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), "S2", "Second", null,
            GeoPoint(44.9860, -93.2650), null, 0, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "ST"), null,
        )
        val s2b = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2B"), "S2B", "Second B", null,
            GeoPoint(44.9860, -93.2650), null, 0, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "ST"), null,
        )
        val stops = listOf(RoutingFixtures.network.stops[0], s2, RoutingFixtures.network.stops[2], station, s2b)
        val transfers = listOf(
            com.intellitrip.domain.Transfer(
                fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2B"),
                type = com.intellitrip.domain.TransferType.TRANSFER,
                minTransferSeconds = 120,
            ),
        )
        val early = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S2B", secondDeparture = "08:11:00", stops = stops, transfers = transfers),
        )
        assertTrue(
            early.none { it.transfers.isNotEmpty() },
            "departure 60 s after arrival must not beat the sibling feed min_transfer_time of 120 s, got ${early.map { it.id }}",
        )
        val onTime = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S2B", secondDeparture = "08:12:00", stops = stops, transfers = transfers),
        )
        assertNotNull(
            onTime.firstOrNull { it.transfers.isNotEmpty() },
            "departure 120 s after arrival must clear the sibling feed min_transfer_time, got ${onTime.map { it.id }}",
        )
    }

    @Test
    fun transfersPairWithoutMinTransferTimeUsesDefaultBuffer() {
        // S2 -> S4 with no min_transfer_time in the feed: the buffer is
        // walk (~82 s) + the default, not walk alone. A departure 120 s
        // after arrival clears the walk but not walk + default (~142 s).
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), "S4", "Fourth", null,
            GeoPoint(44.9870, -93.2650), null, 0, null, null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val transfers = listOf(
            com.intellitrip.domain.Transfer(
                fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
                type = com.intellitrip.domain.TransferType.TRANSFER,
                minTransferSeconds = null,
            ),
        )
        val early = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:12:00", stops = stops, transfers = transfers),
        )
        assertTrue(
            early.none { it.transfers.isNotEmpty() },
            "departure 120 s after arrival must not beat walk (~82 s) + default buffer, got ${early.map { it.id }}",
        )
        val onTime = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:13:00", stops = stops, transfers = transfers),
        )
        assertNotNull(
            onTime.firstOrNull { it.transfers.isNotEmpty() },
            "departure 180 s after arrival must clear walk (~82 s) + default buffer, got ${onTime.map { it.id }}",
        )
    }

    /**
     * Audit M14 / Plan N acceptance: the transfer-walk safety factor.
     * S4 is ~110 m north of S2, so the crow-flies walk is ~82 s at
     * 1.35 m/s and `transfers.txt` sets `min_transfer_time` 0 — the walk
     * alone decides catchability. A departure 90 s after arrival was
     * catchable at the un-factored time (82 s) and is not once the 1.4x
     * factor charges ceil(82 * 1.4) = 115 s. A departure 150 s after
     * arrival still clears the factored walk and stays offered.
     */
    @Test
    fun crowFliesTransferOnlyJustCatchableIsNotOfferedAfterSafetyFactor() {
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), "S4", "Fourth", null,
            GeoPoint(44.9870, -93.2650), null, 0, null, null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val transfers = listOf(
            com.intellitrip.domain.Transfer(
                fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
                type = com.intellitrip.domain.TransferType.TRANSFER,
                minTransferSeconds = 0,
            ),
        )
        val early = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:11:30", secondArrival = "08:30:00", stops = stops, transfers = transfers),
        )
        assertTrue(
            early.none { it.transfers.isNotEmpty() },
            "departure 90 s after arrival was catchable at the un-factored crow-flies walk (~82 s) but must not beat the factored walk (~115 s), got ${early.map { it.id }}",
        )
        val onTime = planSingleTransfer(
            singleTransferNetwork(secondBoardStop = "S4", secondDeparture = "08:12:30", secondArrival = "08:30:00", stops = stops, transfers = transfers),
        )
        assertNotNull(
            onTime.firstOrNull { it.transfers.isNotEmpty() },
            "departure 150 s after arrival must clear the factored walk (~115 s), got ${onTime.map { it.id }}",
        )
    }

    @Test
    fun transferWalkSafetyFactorIsBottomOfBookRange() {
        // Audit M14 / Plan N: the book's crow-flies underestimate is
        // 40–100%, so the real walk is 1.4x–2.0x the straight-line time.
        // 1.4 is the bottom of that range and the largest factor that
        // keeps Plan J's acceptance tests green (see the companion
        // comment); pin it so changing it is a deliberate decision.
        assertTrue(
            StaticNetworkPlanner.TRANSFER_WALK_SAFETY_FACTOR == 1.4,
            "safety factor must stay at the bottom of the book's 40–100% range, got ${StaticNetworkPlanner.TRANSFER_WALK_SAFETY_FACTOR}",
        )
        assertEquals(115L, StaticNetworkPlanner.factoredTransferWalkSeconds(82))
        assertEquals(0L, StaticNetworkPlanner.factoredTransferWalkSeconds(0))
    }

    @Test
    fun plannerWalkLegsCarryStraightLineBasis() {
        // Audit M14 / Plan N: every walk leg the static planner builds is
        // a crow-flies estimate, and the leg must say so in the model.
        val journey = success().first { it.id.endsWith("direct") }
        val walkLegs = journey.legs.filterIsInstance<Leg.WalkLeg>()
        assertTrue(walkLegs.isNotEmpty(), "direct journey must carry walk legs")
        assertTrue(
            walkLegs.all { it.isStraightLine },
            "planner walk legs are crow-flies and must carry the straight-line basis",
        )
    }

    @Test
    fun arriveByFiltersLateJourneys() {
        val req = RoutingFixtures.request().copy(
            arriveBy = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 8, 35, 0)
                .toInstant(RoutingFixtures.zone),
        )
        val result = kotlinx.coroutines.runBlocking { planner.plan(req) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.data.isNotEmpty())
        assertTrue(result.data.all { it.arrival <= req.arriveBy!! })
    }

    @Test
    fun arriveByUnachievableReturnsPartialResult() {
        val req = RoutingFixtures.request().copy(
            arriveBy = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 7, 30, 0)
                .toInstant(RoutingFixtures.zone),
        )
        val result = kotlinx.coroutines.runBlocking { planner.plan(req) }
        assertIs<ProviderResult.PartialResult<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.missing.contains("arrive-by-unachievable"))
    }

    @Test
    fun twoTransferJourneyIsFoundWhenRequested() {
        // Chain: T1 S1->S2 (08:00-08:10), T2 S2->S4 (08:12-08:20), T-new S4->S3
        // (08:22-08:30). Only reachable with 2 transfers to S3 via S4.
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), "S4", "Fourth", null,
            GeoPoint(44.9890, -93.2650), null, 0, null, null,
        )
        val tripD = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "T4"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val times = RoutingFixtures.stopTimes.filter { it.tripKey != RoutingFixtures.tripB1.key } +
            listOf(
                com.intellitrip.domain.StopTime(tripKey = RoutingFixtures.tripB1.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), stopSequence = 1, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = RoutingFixtures.tripB1.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), stopSequence = 2, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:20:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:20:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = tripD.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), stopSequence = 1, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:22:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:22:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = tripD.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), stopSequence = 2, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
            )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1, tripD),
            stopTimes = times,
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val req = RoutingFixtures.request().copy(maxTransfers = 2)
        val result = kotlinx.coroutines.runBlocking { p.plan(req) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val journey = result.data.firstOrNull { it.transferCount == 2 }
        assertNotNull(journey, "expected 2-transfer journey, got ${result.data.map { it.id + ':' + it.transferCount }}")
        assertEquals(3, journey.legs.filterIsInstance<Leg.Transit>().size)
    }

    @Test
    fun frequencyTripRepeatsAtHeadway() {
        // T3 template departs S1 at 08:02. Frequency window 08:00-09:00 every
        // 10 min means runs at 08:00, 08:10, 08:20 ... Boarding at 08:07 must
        // get the 08:10 run, not miss the 08:02 template run. This is a
        // frequency-based trip (`exact_times=0`); the old fixture said `1`
        // while asserting expansion, i.e. it asserted the bug. The
        // schedule-based twin is exactTimesTripKeepsPublishedTimes below.
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1, RoutingFixtures.tripC1),
            stopTimes = RoutingFixtures.stopTimes,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = RoutingFixtures.tripC1.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("08:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("09:00:00"),
                    headwaySeconds = 600,
                    exactTimes = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val depart = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 8, 7, 0)
            .toInstant(RoutingFixtures.zone)
        val req = RoutingFixtures.request(departAt = depart)
        val result = kotlinx.coroutines.runBlocking { p.plan(req) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val journey = result.data.first { j ->
            j.legs.filterIsInstance<Leg.Transit>().any { it.tripKey == RoutingFixtures.tripC1.key }
        }
        val transit = journey.legs.filterIsInstance<Leg.Transit>().first { it.tripKey == RoutingFixtures.tripC1.key }
        val dep = transit.departure.toLocalDateTime(RoutingFixtures.zone)
        assertEquals(8, dep.hour)
        assertEquals(10, dep.minute)
        // Alighting must shift with the same run (28 min duration preserved).
        assertEquals(38, transit.arrival.toLocalDateTime(RoutingFixtures.zone).minute)
    }

    @Test
    fun exactTimesTripKeepsPublishedTimes() {
        // Same T3 fixture as frequencyTripRepeatsAtHeadway, but
        // `exact_times=1`: schedule-based, so the trip runs once at its
        // published 08:02 departure, never at synthetic 08:10/08:20
        // headway runs. Boarding at 07:50 catches the 08:02 run; boarding
        // at 08:07 finds no T3 run at all — the 08:02 run has gone and
        // there is no 08:10 run to invent.
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1, RoutingFixtures.tripC1),
            stopTimes = RoutingFixtures.stopTimes,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = RoutingFixtures.tripC1.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("08:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("09:00:00"),
                    headwaySeconds = 600,
                    exactTimes = 1,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val depart = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 7, 50, 0)
            .toInstant(RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = depart)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val t3Legs = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .filter { it.tripKey == RoutingFixtures.tripC1.key }
        assertTrue(t3Legs.isNotEmpty(), "expected the published 08:02 run")
        assertTrue(
            t3Legs.all { it.departure.toLocalDateTime(RoutingFixtures.zone).hour == 8 && it.departure.toLocalDateTime(RoutingFixtures.zone).minute == 2 },
            "exact_times=1 must depart at the published 08:02, got ${t3Legs.map { it.departure }}",
        )
        assertTrue(
            t3Legs.all { it.arrival.toLocalDateTime(RoutingFixtures.zone).minute == 30 },
            "28 min duration preserved on the published run",
        )

        val lateDepart = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 8, 7, 0)
            .toInstant(RoutingFixtures.zone)
        val lateResult = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = lateDepart)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(lateResult)
        val lateT3Legs = lateResult.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .filter { it.tripKey == RoutingFixtures.tripC1.key }
        assertTrue(
            lateT3Legs.isEmpty(),
            "exact_times=1 must not invent an 08:10 run, got ${lateT3Legs.map { it.departure }}",
        )
    }

    @Test
    fun calendarFiltersSaturdayService() {
        val weekdaySvc = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "WEEKDAY")
        val weekdayTrip = RoutingFixtures.tripA1.copy(serviceKey = weekdaySvc)
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(weekdayTrip, RoutingFixtures.tripB1, RoutingFixtures.tripC1),
            stopTimes = RoutingFixtures.stopTimes,
            calendars = listOf(
                com.intellitrip.domain.Calendar(
                    serviceKey = weekdaySvc,
                    daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                    startDate = RoutingFixtures.serviceDate.minus(1, DateTimeUnit.YEAR),
                    endDate = RoutingFixtures.serviceDate.plus(1, DateTimeUnit.YEAR),
                ),
            ),
        )
        val plannerSat = StaticNetworkPlanner(net, RoutingFixtures.zone)
        // 2026-10-03 is a Saturday.
        val saturday = LocalDate(2026, 10, 3)
        val departSat = LocalDateTime(saturday.year, saturday.monthNumber, saturday.dayOfMonth, 7, 0).toInstant(RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking {
            plannerSat.plan(RoutingFixtures.request(departAt = departSat))
        }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.data.isEmpty(), "weekday-only service must not plan on Saturday, got ${result.data.size}")
    }

    @Test
    fun calendarDateExceptionOverridesWeekday() {
        val weekdaySvc = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "WEEKDAY")
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = RoutingFixtures.network.trips,
            stopTimes = RoutingFixtures.stopTimes,
            calendars = listOf(
                com.intellitrip.domain.Calendar(
                    serviceKey = weekdaySvc,
                    daysOfWeek = setOf(DayOfWeek.MONDAY),
                    startDate = RoutingFixtures.serviceDate.minus(1, DateTimeUnit.YEAR),
                    endDate = RoutingFixtures.serviceDate.plus(1, DateTimeUnit.YEAR),
                ),
            ),
            calendarDates = listOf(
                com.intellitrip.domain.CalendarDate(
                    serviceKey = weekdaySvc,
                    date = RoutingFixtures.serviceDate,
                    exceptionType = com.intellitrip.domain.ServiceExceptionType.REMOVED,
                ),
            ),
        )
        assertTrue(!net.isActive(weekdaySvc, RoutingFixtures.serviceDate))
        val addedSvc = com.intellitrip.domain.ServiceKey(RoutingFixtures.feedId, "ADDED")
        val net2 = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = RoutingFixtures.network.trips,
            stopTimes = RoutingFixtures.stopTimes,
            calendarDates = listOf(
                com.intellitrip.domain.CalendarDate(
                    serviceKey = addedSvc,
                    date = RoutingFixtures.serviceDate,
                    exceptionType = com.intellitrip.domain.ServiceExceptionType.ADDED,
                ),
            ),
        )
        assertTrue(net2.isActive(addedSvc, RoutingFixtures.serviceDate))
    }

    @Test
    fun missingOriginStopsReportsSpecificWalkLimitReason() {
        val request = RoutingFixtures.request().copy(origin = GeoPoint(45.50, -94.00))
        val result = runBlocking { planner.plan(request) }
        val partial = assertIs<ProviderResult.PartialResult<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(partial.missing.contains("stops-within-walk-limit"))
        assertTrue(partial.missing.contains("no-origin-stops-within-walk-limit"))
    }

    @Test
    fun missingDestinationStopsReportsSpecificWalkLimitReason() {
        val request = RoutingFixtures.request().copy(destination = GeoPoint(45.50, -94.00))
        val result = runBlocking { planner.plan(request) }
        val partial = assertIs<ProviderResult.PartialResult<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(partial.missing.contains("stops-within-walk-limit"))
        assertTrue(partial.missing.contains("no-destination-stops-within-walk-limit"))
    }

    @Test
    fun transferFallbackRespectsMaxTransfersCap() {
        val s4 = com.intellitrip.domain.Stop(
            com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"),
            "S4",
            "Fourth",
            null,
            GeoPoint(44.9890, -93.2650),
            null,
            0,
            null,
            null,
        )
        val tripD = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "T4"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null,
            directionId = 0,
            blockId = null,
            shapeKey = null,
            wheelchairAccessible = null,
        )
        val stops = RoutingFixtures.network.stops + s4
        val times = RoutingFixtures.stopTimes.filter { it.tripKey != RoutingFixtures.tripB1.key } +
            listOf(
                com.intellitrip.domain.StopTime(tripKey = RoutingFixtures.tripB1.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), stopSequence = 1, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = RoutingFixtures.tripB1.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), stopSequence = 2, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:20:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:20:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = tripD.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S4"), stopSequence = 1, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:22:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:22:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
                com.intellitrip.domain.StopTime(tripKey = tripD.key, stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), stopSequence = 2, arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null),
            )
        // Remove the direct C1 leg so ONLY the 2-transfer path T1->T2->T4 connects S1 to S3.
        val transferOnlyTimes = times.filter { it.tripKey != RoutingFixtures.tripC1.key }
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1, tripD),
            stopTimes = transferOnlyTimes,
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)

        val oneTransferResult = runBlocking {
            p.plan(RoutingFixtures.request().copy(maxTransfers = 1, maxWalkMeters = 300.0))
        }
        val oneTransferSuccess = assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(oneTransferResult)
        assertTrue(oneTransferSuccess.data.isEmpty(), "1-transfer cap should not return a 2-transfer journey")

        val twoTransferResult = runBlocking {
            p.plan(RoutingFixtures.request().copy(maxTransfers = 2, maxWalkMeters = 300.0))
        }
        val twoTransferSuccess = assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(twoTransferResult)
        assertEquals(1, twoTransferSuccess.data.size)
        assertEquals(2, twoTransferSuccess.data.single().transferCount)
    }

    @Test
    fun cooperativeCancellationTerminatesMidSearch() {
        var checkpoints = 0
        var stoppedEarly = false
        val thrown = runCatching {
            planner.planWithRealtime(RoutingFixtures.request(), emptyList()) {
                checkpoints++
                if (checkpoints >= 8) {
                    stoppedEarly = true
                    throw CancellationException("canceled at checkpoint $checkpoints")
                }
            }
        }
        assertTrue(stoppedEarly)
        assertIs<CancellationException>(thrown.exceptionOrNull())
        assertEquals(8, checkpoints)
    }

    @Test
    fun arriveByBoundsCandidateExpansionAfterFeasibleDeadline() {
        val lateStops = RoutingFixtures.stops
        val lateTrips = (1..20).map { i ->
            com.intellitrip.domain.Trip(
                key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "LATE_$i"),
                routeKey = RoutingFixtures.routeA.key,
                serviceKey = RoutingFixtures.tripA1.serviceKey,
                headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
            )
        }
        val lateStopTimes = lateTrips.flatMapIndexed { idx, trip ->
            val depSecs = (8 * 3600) + ((40 + idx) * 60)
            val arrSecs = depSecs + 300
            listOf(
                com.intellitrip.domain.StopTime(trip.key, RoutingFixtures.stops[0].key, 1, com.intellitrip.domain.GtfsServiceTime.ofSeconds(depSecs), com.intellitrip.domain.GtfsServiceTime.ofSeconds(depSecs), null, null, null, null),
                com.intellitrip.domain.StopTime(trip.key, RoutingFixtures.stops[2].key, 2, com.intellitrip.domain.GtfsServiceTime.ofSeconds(arrSecs), com.intellitrip.domain.GtfsServiceTime.ofSeconds(arrSecs), null, null, null, null),
            )
        }
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = lateStops,
            trips = listOf(RoutingFixtures.tripC1) + lateTrips,
            stopTimes = RoutingFixtures.stopTimes.filter { it.tripKey == RoutingFixtures.tripC1.key } + lateStopTimes,
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        var checkpointsWithDeadline = 0
        val reqWithDeadline = RoutingFixtures.request().copy(
            arriveBy = LocalDateTime(
                RoutingFixtures.serviceDate.year,
                RoutingFixtures.serviceDate.monthNumber,
                RoutingFixtures.serviceDate.dayOfMonth,
                8, 35, 0,
            ).toInstant(RoutingFixtures.zone),
        )
        val boundedResult = p.planWithRealtime(reqWithDeadline, emptyList()) { checkpointsWithDeadline++ }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(boundedResult)
        assertEquals(1, boundedResult.data.size)

        var checkpointsUnbounded = 0
        p.planWithRealtime(RoutingFixtures.request(), emptyList()) { checkpointsUnbounded++ }
        assertTrue(
            checkpointsWithDeadline < checkpointsUnbounded,
            "expected arriveBy to stop scanning post-deadline candidates ($checkpointsWithDeadline vs $checkpointsUnbounded)",
        )
    }

    @Test
    fun twoTransferSearchCapsCandidatePoolTighterThanSingleTransfer() {
        // Place 150 early filler trips S1 -> S_AWAY (far from destination S3) at 08:01..08:25
        // and one direct trip C_LATE S1 -> S3 at 08:29. With maxTransfers=1 (cap=400),
        // C_LATE at candidate index 150 is expanded and succeeds; with maxTransfers=2
        // (cap=120), C_LATE at index 150 falls outside the tighter candidate bound.
        val awayStop = com.intellitrip.domain.Stop(
            key = StopKey(RoutingFixtures.feedId, "S_AWAY"),
            code = "S_AWAY",
            name = "Far Away",
            description = null,
            location = GeoPoint(44.9400, -93.2650),
            url = null,
            locationType = 0,
            parentStation = null,
            zoneId = null,
        )
        val fillers = (0 until 150).map { idx ->
            val depSecs = (8 * 3600) + 60 + (idx * 10)
            val arrSecs = depSecs + 60
            val trip = com.intellitrip.domain.Trip(
                key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "FILL_$idx"),
                routeKey = RoutingFixtures.routeA.key,
                serviceKey = RoutingFixtures.tripA1.serviceKey,
                headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
            )
            val rows = listOf(
                com.intellitrip.domain.StopTime(trip.key, RoutingFixtures.stops[0].key, 1, com.intellitrip.domain.GtfsServiceTime.ofSeconds(depSecs), com.intellitrip.domain.GtfsServiceTime.ofSeconds(depSecs), null, null, null, null),
                com.intellitrip.domain.StopTime(trip.key, awayStop.key, 2, com.intellitrip.domain.GtfsServiceTime.ofSeconds(arrSecs), com.intellitrip.domain.GtfsServiceTime.ofSeconds(arrSecs), null, null, null, null),
            )
            trip to rows
        }
        val lateDirectTrip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "C_LATE"),
            routeKey = RoutingFixtures.routeC.key,
            serviceKey = RoutingFixtures.tripC1.serviceKey,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        val lateDirectRows = listOf(
            com.intellitrip.domain.StopTime(lateDirectTrip.key, RoutingFixtures.stops[0].key, 1, com.intellitrip.domain.GtfsServiceTime.parse("08:29:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:29:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(lateDirectTrip.key, RoutingFixtures.stops[2].key, 2, com.intellitrip.domain.GtfsServiceTime.parse("08:40:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:40:00"), null, null, null, null),
        )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = listOf(RoutingFixtures.stops[0], awayStop, RoutingFixtures.stops[2]),
            trips = fillers.map { it.first } + lateDirectTrip,
            stopTimes = fillers.flatMap { it.second } + lateDirectRows,
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val req = RoutingFixtures.request().copy(maxWalkMeters = 300.0)
        val singlePass = runBlocking { p.plan(req.copy(maxTransfers = 1)) }
        val singleSuccess = assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(singlePass)
        assertEquals(1, singleSuccess.data.size)

        val doublePass = runBlocking { p.plan(req.copy(maxTransfers = 2)) }
        val doubleSuccess = assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(doublePass)
        assertTrue(doubleSuccess.data.isEmpty(), "expected maxTransfers=2 to cap candidates tighter than 150")
    }

    @Test
    fun preCanceledCoroutineAbortsImmediately() {
        val job = kotlinx.coroutines.Job().apply { cancel() }
        val failed = runCatching {
            runBlocking(job) {
                planner.plan(RoutingFixtures.request())
            }
        }
        assertIs<CancellationException>(failed.exceptionOrNull())
    }

    @Test
    fun timeoutCancelsAtCooperativeCheckpoint() {
        val largeStops = (0 until 2000).map { idx ->
            com.intellitrip.domain.Stop(
                com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S_$idx"),
                "S_$idx",
                "Stop $idx",
                null,
                GeoPoint(44.9778 + (idx * 0.00001), -93.2650),
                null,
                0,
                null,
                null,
            )
        }
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = largeStops,
            trips = emptyList(),
            stopTimes = emptyList(),
        )
        val slowPlanner = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val outcome = runCatching {
            runBlocking {
                withTimeout(Duration.ZERO) {
                    slowPlanner.plan(RoutingFixtures.request())
                }
            }
        }
        assertIs<TimeoutCancellationException>(outcome.exceptionOrNull())
    }

    @Test
    fun negativeDeltaFrequencyRunIsSkipped() {
        // Audit M4 / Plan D acceptance: the template's first stop arrives
        // 07:55 but departs 08:02, and the frequency window starts at
        // 00:00 — so the midnight-anchored run shifts that arrival to
        // -00:07:00 (-420 s) and GtfsServiceTime.ofSeconds throws before the old
        // post-hoc "< 0" guard could ever fire. The run must be skipped,
        // not throw, and later runs must still plan.
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            // C1 only: the fixture's T1/T2 trips would add three
            // earlier-arriving journeys (T1 direct to S2, T1 -> T2, T2
            // direct from S2 — S2 is inside the 2 km walk area at both
            // ends), filling the planner's 5-journey cap and crowding out
            // the 09:00 run, which is a maxJourneys artifact, not a Plan D
            // behavior. Same shape as overMaxFrequencyRunIsSkipped below.
            trips = listOf(RoutingFixtures.tripC1),
            stopTimes = RoutingFixtures.stopTimes.filter { it.tripKey != RoutingFixtures.tripC1.key } +
                listOf(
                    com.intellitrip.domain.StopTime(RoutingFixtures.tripC1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("07:55:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:02:00"), null, null, null, null),
                    com.intellitrip.domain.StopTime(RoutingFixtures.tripC1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), null, null, null, null),
                ),
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = RoutingFixtures.tripC1.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("00:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("09:00:00"),
                    headwaySeconds = 3600,
                    exactTimes = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val depart = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 6, 50, 0)
            .toInstant(RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = depart)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val t3Legs = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .filter { it.tripKey == RoutingFixtures.tripC1.key }
        // Runs at 07:00, 08:00 and 09:00 survive; the 00:00 run (arrival
        // -07:00) is skipped, not fatal.
        assertEquals(
            listOf(7, 8, 9).map { hour ->
                LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, hour, 0, 0)
                    .toInstant(RoutingFixtures.zone)
            },
            t3Legs.map { it.departure }.sorted(),
            "negative-delta run must be skipped and later runs kept, got ${t3Legs.map { it.departure }}",
        )
        val earliest = t3Legs.minBy { it.departure }
        assertEquals(
            LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 7, 28, 0)
                .toInstant(RoutingFixtures.zone),
            earliest.arrival,
            "28 min duration preserved on the shifted run",
        )
    }

    @Test
    fun overMaxFrequencyRunIsSkipped() {
        // Audit M4 / Plan D acceptance: the template runs 25:00 -> 26:00
        // and the frequency window runs to the 99:59:59 GTFS cap, so the
        // 99:00 run shifts the 26:00 alighting to 100:00:00 — past
        // MAX_SECONDS — and ofSeconds throws. The run must be skipped, not
        // throw, and the in-range runs must still plan. MAX_SECONDS itself
        // is not widened: 99:59:59 stays the cap.
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(RoutingFixtures.tripC1),
            stopTimes = listOf(
                com.intellitrip.domain.StopTime(RoutingFixtures.tripC1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("25:00:00"), com.intellitrip.domain.GtfsServiceTime.parse("25:00:00"), null, null, null, null),
                com.intellitrip.domain.StopTime(RoutingFixtures.tripC1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("26:00:00"), com.intellitrip.domain.GtfsServiceTime.parse("26:00:00"), null, null, null, null),
            ),
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = RoutingFixtures.tripC1.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("24:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("99:59:59"),
                    headwaySeconds = 3600,
                    exactTimes = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        // 25:00 on the Monday service date is Tuesday 01:00; plan from
        // 00:50 so the 25:00 run is the earliest catchable one.
        val depart = LocalDateTime(2026, 10, 6, 0, 50, 0).toInstant(RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = depart)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val t3Legs = result.data
            .flatMap { it.legs }
            .filterIsInstance<Leg.Transit>()
            .filter { it.tripKey == RoutingFixtures.tripC1.key }
        assertEquals(
            listOf(1, 2, 3).map { hour ->
                LocalDateTime(2026, 10, 6, hour, 0, 0).toInstant(RoutingFixtures.zone)
            },
            t3Legs.map { it.departure }.sorted(),
            "over-cap runs must be skipped and in-range runs kept, got ${t3Legs.map { it.departure }}",
        )
        val earliest = t3Legs.minBy { it.departure }
        assertEquals(LocalDateTime(2026, 10, 6, 2, 0, 0).toInstant(RoutingFixtures.zone), earliest.arrival)
    }

    @Test
    fun earliestCatchableRunSkipsNegativeShift() {
        // Audit M4 / Plan D acceptance, second ofSeconds site: the onward
        // leg of a transfer goes through earliestCatchableRun, not
        // expandedRuns. T1 arrives at S2 at 00:05; the onward frequency
        // trip's template arrives 07:55 but departs 08:02, and the
        // closed-form delta for the earliest catchable run (-07:57:00)
        // shifts that arrival to -00:02:00 — ofSeconds throws. The run must
        // not throw and must not vanish either: the next headway step
        // (1 min headway) shifts the arrival back to 00:00:00, so the
        // earliest catchable run departs 00:07 and arrives 00:35.
        val t2Times = listOf(
            com.intellitrip.domain.StopTime(RoutingFixtures.tripB1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 1, com.intellitrip.domain.GtfsServiceTime.parse("07:55:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:02:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(RoutingFixtures.tripB1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 2, com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), com.intellitrip.domain.GtfsServiceTime.parse("08:30:00"), null, null, null, null),
        )
        val t1Times = listOf(
            com.intellitrip.domain.StopTime(RoutingFixtures.tripA1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, com.intellitrip.domain.GtfsServiceTime.parse("00:02:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:02:00"), null, null, null, null),
            com.intellitrip.domain.StopTime(RoutingFixtures.tripA1.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 2, com.intellitrip.domain.GtfsServiceTime.parse("00:05:00"), com.intellitrip.domain.GtfsServiceTime.parse("00:05:00"), null, null, null, null),
        )
        val net = RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1),
            stopTimes = t1Times + t2Times,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = RoutingFixtures.tripB1.key,
                    startTime = com.intellitrip.domain.GtfsServiceTime.parse("00:00:00"),
                    endTime = com.intellitrip.domain.GtfsServiceTime.parse("09:00:00"),
                    headwaySeconds = 60,
                    exactTimes = 0,
                ),
            ),
        )
        val p = StaticNetworkPlanner(net, RoutingFixtures.zone)
        val depart = LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 0, 0, 0)
            .toInstant(RoutingFixtures.zone)
        val result = kotlinx.coroutines.runBlocking { p.plan(RoutingFixtures.request(departAt = depart)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val transfer = result.data.firstOrNull { journey ->
            val transits = journey.legs.filterIsInstance<Leg.Transit>()
            transits.size == 2 &&
                transits[0].tripKey == RoutingFixtures.tripA1.key &&
                transits[1].tripKey == RoutingFixtures.tripB1.key
        }
        assertNotNull(transfer, "expected a T1 -> T2 transfer journey, got ${result.data.map { it.id }}")
        val onward = transfer.legs.filterIsInstance<Leg.Transit>().last()
        assertEquals(
            LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 0, 7, 0)
                .toInstant(RoutingFixtures.zone),
            onward.departure,
            "earliest catchable run is the first in-range headway step, got ${onward.departure}",
        )
        assertEquals(
            LocalDateTime(RoutingFixtures.serviceDate.year, RoutingFixtures.serviceDate.monthNumber, RoutingFixtures.serviceDate.dayOfMonth, 0, 35, 0)
                .toInstant(RoutingFixtures.zone),
            onward.arrival,
        )
    }

    // Audit M5 / Plan E Stage B acceptance: a departure-only alighting row
    // gets its arrival from the shared interpolator (its own published
    // departure), so the leg exists with the published span — never a
    // zero-duration fabrication and never a silent skip. Rows the
    // interpolator leaves null (leading/trailing/backwards gaps) are the
    // ones skipped with a logged reason, on the planner surface as well
    // as the board. Fixtures are single-trip networks, so the journeys
    // under test cannot be crowded out by the shared fixture trips
    // (maxJourneys = 5).

    private fun nullTimeTrip(
        tripId: String,
        boardArrival: String?,
        boardDeparture: String?,
        alightArrival: String?,
        alightDeparture: String?,
    ): RoutingNetwork {
        val trip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, tripId),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        fun time(value: String?) = value?.let { com.intellitrip.domain.GtfsServiceTime.parse(it) }
        val times = listOf(
            com.intellitrip.domain.StopTime(trip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, time(boardArrival), time(boardDeparture), null, null, null, null),
            com.intellitrip.domain.StopTime(trip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 2, time(alightArrival), time(alightDeparture), null, null, null, null),
        )
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(trip),
            stopTimes = times,
        )
    }

    private fun s1ToS2Request() = com.intellitrip.domain.TripPlanRequest(
        origin = GeoPoint(44.9778, -93.2650),
        destination = GeoPoint(44.9860, -93.2650),
        departAt = LocalDateTime(2026, 10, 5, 7, 0).toInstant(RoutingFixtures.zone),
        arriveBy = null,
        maxTransfers = 1,
    )

    @Test
    fun departureOnlyAlightingArrivalIsInterpolatedFromDeparture() {
        // Control first: the same trip with a published arrival plans a
        // 10-minute direct leg, so the fixture would show the bug.
        val control = nullTimeTrip("T9", "08:00:00", "08:00:00", "08:10:00", "08:10:00")
        val controlResult = runBlocking { StaticNetworkPlanner(control, RoutingFixtures.zone).plan(s1ToS2Request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(controlResult)
        val controlLeg = controlResult.data
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>().singleOrNull()
        assertNotNull(controlLeg, "control fixture must plan one transit leg, got ${controlResult.data.map { it.id }}")
        assertEquals(10.minutes, controlLeg.duration)

        // Stage B: the departure-only S2 row is a partial row; the shared
        // interpolator fills its arrival from its published departure
        // (08:10), so the same 10-minute leg plans — interpolated, never
        // zero-duration, and with no null-time skip reason.
        val reasons = mutableListOf<String>()
        val planner = StaticNetworkPlanner(
            nullTimeTrip("T9", "08:00:00", "08:00:00", null, "08:10:00"),
            RoutingFixtures.zone,
            onNullTimeSkip = { reasons += it },
        )
        val result = runBlocking { planner.plan(s1ToS2Request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val leg = result.data
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>().singleOrNull()
        assertNotNull(leg, "departure-only alighting must plan via interpolation, got ${result.data.map { it.id }}")
        assertEquals(10.minutes, leg.duration)
        assertEquals(
            LocalDateTime(2026, 10, 5, 8, 10).toInstant(RoutingFixtures.zone),
            leg.arrival,
        )
        assertTrue(
            result.data.flatMap { it.legs }.filterIsInstance<Leg.Transit>().none { it.duration == Duration.ZERO },
            "no zero-duration transit leg anywhere",
        )
        assertTrue(
            reasons.none { it.contains("T9") && it.contains("null stop time") },
            "an interpolated partial row must not report a null-time skip, got $reasons",
        )
    }

    @Test
    fun bothTimesNullBoardingIsSkippedWithLoggedReason() {
        // The only trip boards at S1 with neither time published — a
        // leading gap with no preceding anchor, which interpolation
        // leaves null by contract. The planner must skip it — and say
        // why — rather than silently returning "no journeys" with no
        // trace of the feed gap.
        val reasons = mutableListOf<String>()
        val planner = StaticNetworkPlanner(
            nullTimeTrip("T9", null, null, "08:10:00", "08:10:00"),
            RoutingFixtures.zone,
            onNullTimeSkip = { reasons += it },
        )
        val result = runBlocking { planner.plan(s1ToS2Request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        assertTrue(result.data.isEmpty(), "a both-times-null boarding must plan nothing, got ${result.data.map { it.id }}")
        assertTrue(
            reasons.any { it.contains("T9") && it.contains("no departure time") },
            "the skip must be reported with a reason naming the trip, got $reasons",
        )
    }

    private fun nullArrivalTransferNetwork(secondArrival: String?): RoutingNetwork {
        val secondBoard = com.intellitrip.domain.StopTime(
            tripKey = RoutingFixtures.tripB1.key,
            stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
            stopSequence = 1,
            arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"),
            departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:12:00"),
            pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
        )
        val secondAlight = com.intellitrip.domain.StopTime(
            tripKey = RoutingFixtures.tripB1.key,
            stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"),
            stopSequence = 2,
            arrivalTime = secondArrival?.let { com.intellitrip.domain.GtfsServiceTime.parse(it) },
            departureTime = com.intellitrip.domain.GtfsServiceTime.parse("08:25:00"),
            pickupType = null, dropOffType = null, timepoint = null, shapeDistTraveled = null,
        )
        val times = RoutingFixtures.stopTimes.filter { it.tripKey == RoutingFixtures.tripA1.key } +
            listOf(secondBoard, secondAlight)
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(RoutingFixtures.tripA1, RoutingFixtures.tripB1),
            stopTimes = times,
        )
    }

    @Test
    fun departureOnlySecondLegArrivalIsInterpolatedFromDeparture() {
        // Control: the same pair of trips with a published S3 arrival
        // plans a T1 -> T2 transfer journey.
        val controlJourneys = planSingleTransfer(nullArrivalTransferNetwork("08:25:00"))
        assertTrue(
            controlJourneys.any { journey ->
                journey.transfers.isNotEmpty() &&
                    journey.legs.filterIsInstance<Leg.Transit>().any { it.tripKey == RoutingFixtures.tripB1.key }
            },
            "control fixture must plan a T1 -> T2 transfer, got ${controlJourneys.map { it.id }}",
        )

        // Stage B: with the S3 arrival null but departure published, the
        // shared interpolator fills the arrival from that departure, so
        // the transfer leg plans with its published 13-minute span
        // (08:12 -> 08:25) instead of being skipped or zero-duration.
        val journeys = planSingleTransfer(nullArrivalTransferNetwork(null))
        val secondLeg = journeys
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>()
            .firstOrNull { it.tripKey == RoutingFixtures.tripB1.key }
        assertNotNull(secondLeg, "interpolated second leg must plan, got ${journeys.map { it.id }}")
        assertEquals(13.minutes, secondLeg.duration)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 25).toInstant(RoutingFixtures.zone), secondLeg.arrival)
        assertTrue(
            journeys.flatMap { it.legs }.filterIsInstance<Leg.Transit>()
                .none { it.duration == Duration.ZERO },
            "no zero-duration transit leg anywhere",
        )
    }

    // Plan E Stage B integration: an interior both-null stop boards at the
    // shared interpolator's time (Tier 1 shape distances in this fixture),
    // and a realtime update at that stop annotates over the interpolated
    // schedule without rewriting it. The departure board runs the same
    // engine, so its S2 time is the same 08:10 (asserted board-side in
    // DepartureBoardTest).
    private fun interpolatedGapNetwork(): RoutingNetwork {
        val trip = com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "T9"),
            routeKey = RoutingFixtures.routeA.key,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null, directionId = 0, blockId = null, shapeKey = null, wheelchairAccessible = null,
        )
        fun time(value: String?) = value?.let { com.intellitrip.domain.GtfsServiceTime.parse(it) }
        val times = listOf(
            com.intellitrip.domain.StopTime(trip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"), 1, null, time("08:00:00"), null, null, null, 0.0),
            com.intellitrip.domain.StopTime(trip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), 2, null, null, null, null, null, 5.0),
            com.intellitrip.domain.StopTime(trip.key, com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"), 3, time("08:20:00"), time("08:20:00"), null, null, null, 10.0),
        )
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(trip),
            stopTimes = times,
        )
    }

    private fun s2ToS3Request() = com.intellitrip.domain.TripPlanRequest(
        origin = GeoPoint(44.9860, -93.2650),
        destination = GeoPoint(44.9950, -93.2650),
        departAt = LocalDateTime(2026, 10, 5, 7, 0).toInstant(RoutingFixtures.zone),
        arriveBy = null,
        maxTransfers = 1,
    )

    @Test
    fun interiorNullStopBoardsAtInterpolatedTime() {
        val network = interpolatedGapNetwork()
        val planner = StaticNetworkPlanner(network, RoutingFixtures.zone)
        val result = runBlocking { planner.plan(s2ToS3Request()) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val leg = result.data
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>()
            .firstOrNull { it.fromStopKey.stopId == "S2" }
        assertNotNull(leg, "interior null stop must board via interpolation, got ${result.data.map { it.id }}")
        assertEquals(com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), leg.fromStopKey)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 10).toInstant(RoutingFixtures.zone), leg.departure)
        assertEquals(LocalDateTime(2026, 10, 5, 8, 20).toInstant(RoutingFixtures.zone), leg.arrival)
        assertEquals(10.minutes, leg.duration)
        // Agreement with the shared engine the departure board uses.
        val expected = com.intellitrip.domain.interpolateStopTimes(
            network.stopTimesFor(com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "T9")),
        ) { stopKey -> network.stopsByKey[stopKey]?.location }
        assertEquals(8 * 3600 + 600, expected.stopTimes[1].departureTime?.secondsSinceServiceDayStart)
        assertTrue(2 in expected.interpolatedSequences)
    }

    @Test
    fun realtimeUpdateAnnotatesInterpolatedBoarding() {
        val network = interpolatedGapNetwork()
        val planner = StaticNetworkPlanner(network, RoutingFixtures.zone)
        val delayed = TripUpdate(
            tripKey = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "T9"),
            routeKey = RoutingFixtures.routeA.key,
            vehicleKey = null,
            directionId = 0,
            startDate = null,
            startTime = null,
            timestamp = Instant.DISTANT_PAST,
            scheduleRelationship = com.intellitrip.domain.ScheduleRelationship.SCHEDULED,
            stopTimeUpdates = listOf(
                StopTimeUpdate(com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"), null, 300, stopSequence = 2),
            ),
        )
        val result = planner.planWithRealtime(s2ToS3Request(), listOf(delayed))
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val leg = result.data
            .flatMap { it.legs }.filterIsInstance<Leg.Transit>()
            .firstOrNull { it.fromStopKey.stopId == "S2" }
        assertNotNull(leg, "realtime-annotated interpolated leg must plan, got ${result.data.map { it.id }}")
        // The interpolated schedule stays the base; realtime annotates it.
        assertEquals(LocalDateTime(2026, 10, 5, 8, 10).toInstant(RoutingFixtures.zone), leg.scheduledDeparture)
        assertEquals(300, leg.delaySeconds)
        assertEquals(com.intellitrip.domain.RealtimeStatus.DELAYED, leg.realtimeStatus)
    }

    // Audit M13 / Plan M acceptance: a slower 0-transfer direct bus must
    // survive five faster 1-transfer journeys, and a strictly dominated
    // journey must be pruned. The fixture is isolated with
    // maxWalkMeters = 300, so S2 is outside the walk area at both ends and
    // no walk-boarding can stand in for a transfer — the same isolation
    // trick as transferFallbackRespectsMaxTransfersCap.
    //
    // Times (Mon 2026-10-05, transit arrivals):
    //   TD  S1 08:00 -> S3 08:25                         0 transfers, 25 min direct
    //   TF1 S1 08:00 -> S2 08:10, TC1 S2 08:12 -> S3 08:21   1 transfer, 21 min
    //   TF2 S1 08:01 -> S2 08:13, TC2 S2 08:14 -> S3 08:22
    //   TF3 S1 08:02 -> S2 08:15, TC3 S2 08:16 -> S3 08:23
    //   TF4 S1 08:03 -> S2 08:17, TC4 S2 08:18 -> S3 08:24
    //   TF5 S1 08:04 -> S2 08:19, TC5 S2 08:20 -> S3 08:24
    //   TFX S1 08:06 -> S2 08:21, TCX S2 08:22 -> S3 08:26   dominated
    // Each TF connects to its own TC: every earlier TC run departs before
    // the later TF arrives (plus the 60 s minimum buffer), so the earliest
    // catchable connection is the paired one. TFX arrives at S2 after
    // every fast TC run has gone, so its only connection is TCX.
    private fun paretoTrip(id: String, routeKey: com.intellitrip.domain.RouteKey) =
        com.intellitrip.domain.Trip(
            key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, id),
            routeKey = routeKey,
            serviceKey = RoutingFixtures.tripA1.serviceKey,
            headsign = null,
            directionId = 0,
            blockId = null,
            shapeKey = null,
            wheelchairAccessible = null,
        )

    private fun paretoRow(tripKey: com.intellitrip.domain.TripKey, stop: String, sequence: Int, time: String) =
        com.intellitrip.domain.StopTime(
            tripKey = tripKey,
            stopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, stop),
            stopSequence = sequence,
            arrivalTime = com.intellitrip.domain.GtfsServiceTime.parse(time),
            departureTime = com.intellitrip.domain.GtfsServiceTime.parse(time),
            pickupType = null,
            dropOffType = null,
            timepoint = null,
            shapeDistTraveled = null,
        )

    private fun paretoNetwork(): RoutingNetwork {
        val direct = paretoTrip("TD", RoutingFixtures.routeC.key)
        val firstLegs = listOf(
            paretoTrip("TF1", RoutingFixtures.routeA.key),
            paretoTrip("TF2", RoutingFixtures.routeA.key),
            paretoTrip("TF3", RoutingFixtures.routeA.key),
            paretoTrip("TF4", RoutingFixtures.routeA.key),
            paretoTrip("TF5", RoutingFixtures.routeA.key),
            paretoTrip("TFX", RoutingFixtures.routeA.key),
        )
        val secondLegs = listOf(
            paretoTrip("TC1", RoutingFixtures.routeB.key),
            paretoTrip("TC2", RoutingFixtures.routeB.key),
            paretoTrip("TC3", RoutingFixtures.routeB.key),
            paretoTrip("TC4", RoutingFixtures.routeB.key),
            paretoTrip("TC5", RoutingFixtures.routeB.key),
            paretoTrip("TCX", RoutingFixtures.routeB.key),
        )
        val times = listOf(
            paretoRow(direct.key, "S1", 1, "08:00:00"),
            paretoRow(direct.key, "S3", 2, "08:25:00"),
        ) + listOf(
            "TF1" to ("08:00:00" to "08:10:00"),
            "TF2" to ("08:01:00" to "08:13:00"),
            "TF3" to ("08:02:00" to "08:15:00"),
            "TF4" to ("08:03:00" to "08:17:00"),
            "TF5" to ("08:04:00" to "08:19:00"),
            "TFX" to ("08:06:00" to "08:21:00"),
        ).flatMap { (id, leg) ->
            val key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, id)
            listOf(paretoRow(key, "S1", 1, leg.first), paretoRow(key, "S2", 2, leg.second))
        } + listOf(
            "TC1" to ("08:12:00" to "08:21:00"),
            "TC2" to ("08:14:00" to "08:22:00"),
            "TC3" to ("08:16:00" to "08:23:00"),
            "TC4" to ("08:18:00" to "08:24:00"),
            "TC5" to ("08:20:00" to "08:24:00"),
            "TCX" to ("08:22:00" to "08:26:00"),
        ).flatMap { (id, leg) ->
            val key = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, id)
            listOf(paretoRow(key, "S2", 1, leg.first), paretoRow(key, "S3", 2, leg.second))
        }
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = RoutingFixtures.network.stops,
            trips = listOf(direct) + firstLegs + secondLegs,
            stopTimes = times,
        )
    }

    @Test
    fun paretoKeepsSlowerDirectBesideFasterTransfer() {
        val p = StaticNetworkPlanner(paretoNetwork(), RoutingFixtures.zone)
        val result = runBlocking { p.plan(RoutingFixtures.request().copy(maxWalkMeters = 300.0)) }
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        val journeys = result.data
        // Six non-dominated journeys compete for five slots; the cap, not
        // dominance, drops the fifth 1-transfer journey — the direct must
        // still be among the five. Under the old earliest-arrival-only
        // ranking the direct was sixth by arrival and never returned.
        assertEquals(5, journeys.size, "top-5 cap respected, got ${journeys.map { it.id }}")
        val direct = journeys.firstOrNull { journey ->
            journey.transferCount == 0 &&
                journey.legs.filterIsInstance<Leg.Transit>().any {
                    it.tripKey == com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TD")
                }
        }
        assertNotNull(
            direct,
            "slower 0-transfer direct must survive five faster 1-transfer journeys, got ${journeys.map { it.id }}",
        )
        val directTransit = direct.legs.filterIsInstance<Leg.Transit>().single()
        val directArrival = directTransit.arrival.toLocalDateTime(RoutingFixtures.zone)
        assertEquals(8, directArrival.hour)
        assertEquals(25, directArrival.minute)
        val fastTransfer = journeys.firstOrNull { journey ->
            journey.transferCount == 1 &&
                journey.legs.filterIsInstance<Leg.Transit>().map { it.tripKey } == listOf(
                    com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TF1"),
                    com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TC1"),
                )
        }
        assertNotNull(
            fastTransfer,
            "21-min 1-transfer journey must be returned, got ${journeys.map { it.id }}",
        )
        val fastArrival = fastTransfer.legs.filterIsInstance<Leg.Transit>().last()
            .arrival.toLocalDateTime(RoutingFixtures.zone)
        assertEquals(8, fastArrival.hour)
        assertEquals(21, fastArrival.minute)
        assertTrue(
            journeys.none { journey ->
                journey.legs.filterIsInstance<Leg.Transit>().any {
                    it.tripKey == com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TFX") ||
                        it.tripKey == com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TCX")
                }
            },
            "strictly dominated journey (later arrival and more transfers than the direct) must be absent, got ${journeys.map { it.id }}",
        )
    }

    /**
     * Minimal journey for selector unit tests: one transit leg with
     * [transferCount] connections and [walkMeters] total walk. Only the
     * selector's axes (arrival, transfer count, walk) are meaningful here.
     */
    private fun selectorJourney(
        id: String,
        arrival: Instant,
        transferCount: Int,
        walkMeters: Double,
    ): com.intellitrip.domain.JourneyOption {
        val transit = Leg.Transit(
            agencyId = null,
            routeKey = RoutingFixtures.routeA.key,
            tripKey = com.intellitrip.domain.TripKey(RoutingFixtures.feedId, "TX"),
            serviceDate = null,
            fromStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S1"),
            toStopKey = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S3"),
            departure = arrival - 10.minutes,
            arrival = arrival,
            vehicleKey = null,
            realtimeStatus = RealtimeStatus.NO_DATA,
            delaySeconds = null,
            scheduledDeparture = null,
            scheduledArrival = null,
            duration = 10.minutes,
        )
        val walk = Leg.WalkLeg(
            from = GeoPoint(44.9778, -93.2650),
            to = GeoPoint(44.9778, -93.2650),
            start = arrival - 10.minutes,
            duration = ((walkMeters / 1.35).toLong()).seconds,
            meters = walkMeters,
        )
        val transfers = List(transferCount) {
            com.intellitrip.domain.TransferConnection(
                arrivingLeg = transit,
                departingLeg = transit,
                transferStop = com.intellitrip.domain.StopKey(RoutingFixtures.feedId, "S2"),
                scheduledBuffer = 60.seconds,
                predictedBuffer = null,
                walkingDuration = null,
                confidence = com.intellitrip.domain.TransferConfidence.SCHEDULED_UNKNOWN,
                rationale = null,
            )
        }
        return com.intellitrip.domain.JourneyOption(
            id = id,
            legs = listOf(walk, transit),
            transfers = transfers,
            departure = arrival - 10.minutes,
            arrival = arrival,
        )
    }

    private fun paretoAt(hour: Int, minute: Int): Instant =
        LocalDateTime(2026, 10, 5, hour, minute).toInstant(RoutingFixtures.zone)

    @Test
    fun paretoSelectionPrunesStrictlyDominatedJourney() {
        // Selector level of the acceptance: 25-min direct + 21-min
        // 1-transfer both survive; a journey later than the direct with
        // more transfers does not.
        val journeys = selectParetoOptimal(
            listOf(
                selectorJourney("direct", paretoAt(8, 25), transferCount = 0, walkMeters = 222.0),
                selectorJourney("fast-transfer", paretoAt(8, 21), transferCount = 1, walkMeters = 222.0),
                selectorJourney("dominated", paretoAt(8, 26), transferCount = 1, walkMeters = 222.0),
            ),
            maxJourneys = 5,
        )
        assertEquals(listOf("fast-transfer", "direct"), journeys.map { it.id })
    }

    @Test
    fun paretoSelectionKeepsLaterDepartureOfSameTransferCount() {
        // Later runs of one trip are next departures, not dominated
        // alternatives: same transfer count never dominates, so all three
        // runs stay (Plan D's frequency tests assert the same).
        val journeys = selectParetoOptimal(
            listOf(
                selectorJourney("run-0700", paretoAt(7, 30), transferCount = 0, walkMeters = 222.0),
                selectorJourney("run-0800", paretoAt(8, 30), transferCount = 0, walkMeters = 222.0),
                selectorJourney("run-0900", paretoAt(9, 30), transferCount = 0, walkMeters = 222.0),
            ),
            maxJourneys = 5,
        )
        assertEquals(listOf("run-0700", "run-0800", "run-0900"), journeys.map { it.id })
    }

    @Test
    fun paretoSelectionKeepsTransferWhenWalkBoardAlternativeWalksMore() {
        // Walking 900 m to board a direct bus is not the same journey as
        // boarding at the origin and transferring: the walk-board journey
        // must not prune the transfer.
        val journeys = selectParetoOptimal(
            listOf(
                selectorJourney("walk-board", paretoAt(8, 27), transferCount = 0, walkMeters = 1133.0),
                selectorJourney("transfer", paretoAt(8, 27), transferCount = 1, walkMeters = 222.0),
            ),
            maxJourneys = 5,
        )
        assertEquals(listOf("walk-board", "transfer"), journeys.map { it.id })
    }

    @Test
    fun paretoSelectionCapsWithOneRepresentativePerTransferCount() {
        // Six non-dominated journeys, five slots: the direct (the only
        // 0-transfer journey) keeps its slot and the latest 1-transfer
        // journey is the one dropped.
        val journeys = selectParetoOptimal(
            listOf(
                selectorJourney("t1", paretoAt(8, 21), transferCount = 1, walkMeters = 222.0),
                selectorJourney("t2", paretoAt(8, 22), transferCount = 1, walkMeters = 222.0),
                selectorJourney("t3", paretoAt(8, 23), transferCount = 1, walkMeters = 222.0),
                selectorJourney("t4", paretoAt(8, 24), transferCount = 1, walkMeters = 222.0),
                selectorJourney("t5", paretoAt(8, 24), transferCount = 1, walkMeters = 222.0),
                selectorJourney("direct", paretoAt(8, 25), transferCount = 0, walkMeters = 222.0),
            ),
            maxJourneys = 5,
        )
        assertEquals(5, journeys.size)
        assertEquals(listOf("t1", "t2", "t3", "t4", "direct"), journeys.map { it.id })
    }

    // ---- Audit M12 / Plan L: step-free mode ----

    /**
     * Fixture network with accessibility values overridden per trip id
     * (`wheelchairAccessible`) and per stop id (`wheelchairBoarding`).
     * Values absent from the maps keep the fixture's null (unknown).
     */
    private fun stepFreeNetwork(
        tripAccess: Map<String, Int?> = emptyMap(),
        stopBoarding: Map<String, Int?> = emptyMap(),
    ): RoutingNetwork {
        val trips = RoutingFixtures.network.trips.map { trip ->
            if (trip.key.tripId in tripAccess) trip.copy(wheelchairAccessible = tripAccess[trip.key.tripId]) else trip
        }
        val stops = RoutingFixtures.network.stops.map { stop ->
            if (stop.key.stopId in stopBoarding) stop.copy(wheelchairBoarding = stopBoarding[stop.key.stopId]) else stop
        }
        return RoutingNetwork(
            feedId = RoutingFixtures.feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = trips,
            stopTimes = RoutingFixtures.stopTimes,
        )
    }

    /** Plans [request] on [network] and returns the successful journeys. */
    private fun planOn(
        network: RoutingNetwork,
        request: com.intellitrip.domain.TripPlanRequest,
    ): List<com.intellitrip.domain.JourneyOption> = runBlocking {
        val result = StaticNetworkPlanner(network, RoutingFixtures.zone).plan(request)
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.JourneyOption>>>(result)
        result.data
    }

    private fun transitLegs(journeys: List<com.intellitrip.domain.JourneyOption>) =
        journeys.flatMap { it.legs }.filterIsInstance<Leg.Transit>()

    @Test
    fun stepFreeOffIgnoresAccessibilityBans() {
        // Control: with step-free off (the default) a banned trip and a
        // banned transfer stop are both still offered — the bans only
        // bite when a request opts in.
        val net = stepFreeNetwork(
            tripAccess = mapOf("T3" to 2),
            stopBoarding = mapOf("S2" to 2),
        )
        val journeys = planOn(net, RoutingFixtures.request())
        assertTrue(transitLegs(journeys).any { it.tripKey == RoutingFixtures.tripC1.key })
        assertTrue(journeys.any { it.id.endsWith("transfer") })
    }

    @Test
    fun stepFreeRefusesInaccessibleTrip() {
        // T3 (the direct S1 -> S3 trip) bans wheelchairs; the T1+T2
        // transfer still reaches the destination.
        val net = stepFreeNetwork(tripAccess = mapOf("T3" to 2))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(transitLegs(journeys).none { it.tripKey == RoutingFixtures.tripC1.key })
        assertTrue(journeys.any { it.id.endsWith("transfer") })
    }

    @Test
    fun stepFreeRefusesInaccessibleBoardingStop() {
        // S1 cannot be boarded step-free, but S2 (a ~900 m walk from
        // the origin) can: the rider is offered T2 from S2, never a
        // boarding at S1.
        val net = stepFreeNetwork(stopBoarding = mapOf("S1" to 2))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(journeys.isNotEmpty())
        assertTrue(transitLegs(journeys).none { it.fromStopKey == StopKey(RoutingFixtures.feedId, "S1") })
        assertTrue(transitLegs(journeys).any { it.fromStopKey == StopKey(RoutingFixtures.feedId, "S2") })
    }

    @Test
    fun stepFreeRefusesInaccessibleAlightingStop() {
        // S3 cannot be alighted at step-free, so no leg ends there —
        // but T1 alighting at S2 (inside the destination walk area)
        // still gets the rider there on foot.
        val net = stepFreeNetwork(stopBoarding = mapOf("S3" to 2))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(journeys.isNotEmpty())
        assertTrue(transitLegs(journeys).none { it.toStopKey == StopKey(RoutingFixtures.feedId, "S3") })
        assertTrue(transitLegs(journeys).any { it.toStopKey == StopKey(RoutingFixtures.feedId, "S2") })
    }

    @Test
    fun stepFreeRefusesInaccessibleTransferStop() {
        // S2 is the only interchange; banning it kills the transfer
        // journey (alighting there and boarding T2 there are both
        // refused) while the direct T3 still runs.
        val net = stepFreeNetwork(stopBoarding = mapOf("S2" to 2))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(transitLegs(journeys).any { it.tripKey == RoutingFixtures.tripC1.key })
        assertTrue(transitLegs(journeys).none {
            it.fromStopKey == StopKey(RoutingFixtures.feedId, "S2") ||
                it.toStopKey == StopKey(RoutingFixtures.feedId, "S2")
        })
        assertTrue(journeys.flatMap { it.transfers }.none {
            it.transferStop == StopKey(RoutingFixtures.feedId, "S2")
        })
    }

    @Test
    fun stepFreeRefusesInaccessibleSecondLegTrip() {
        // T2 bans wheelchairs, so the T1+T2 transfer is gone even
        // though both stops are fine; the direct T3 still runs.
        val net = stepFreeNetwork(tripAccess = mapOf("T2" to 2))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(transitLegs(journeys).any { it.tripKey == RoutingFixtures.tripC1.key })
        assertTrue(transitLegs(journeys).none { it.tripKey == RoutingFixtures.tripB1.key })
        assertTrue(journeys.none { it.id.endsWith("transfer") })
    }

    @Test
    fun stepFreeUnknownIsNotABan() {
        // GTFS 0 means "no information" and null means the feed
        // omitted the column: neither bans a trip or a stop, or a
        // feed that publishes no accessibility data would ban the
        // whole network. Only an explicit 2 bans.
        val net = stepFreeNetwork(
            tripAccess = mapOf("T3" to 0),
            stopBoarding = mapOf("S1" to 0, "S2" to 0, "S3" to 0),
        )
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(transitLegs(journeys).any { it.tripKey == RoutingFixtures.tripC1.key })
        assertTrue(journeys.any { it.id.endsWith("transfer") })
    }

    @Test
    fun stepFreeWithNoAccessibilityDataChangesNothing() {
        // The fixture publishes no accessibility data at all (every
        // value null): step-free on must return exactly the journeys
        // step-free off returns.
        val off = planOn(RoutingFixtures.network, RoutingFixtures.request())
        val on = planOn(RoutingFixtures.network, RoutingFixtures.request().copy(stepFree = true))
        assertEquals(off.map { it.id }, on.map { it.id })
    }

    // ---- Audit M12 / Plan L UI half: step-free pathway transfers ----

    /**
     * Variant of the fixture where the T1+T2 transfer moves between
     * two distinct platforms of one station: T1 alights at S2, T2
     * boards at S2X, and the two share parent station ST. The
     * [pathways] connect S2 to S2X (or, when [reversed], S2X to S2).
     */
    private fun pathwayNetwork(
        pathways: List<com.intellitrip.domain.Pathway> = emptyList(),
        // REA R7: S2X's location, so a steps-penalty test can put the
        // platform ~111 m from S2 instead of the default ~11 m.
        s2xLocation: GeoPoint = GeoPoint(44.9861, -93.2650),
        // REA R7: T2's departure from S2X, so a steps-penalty test can
        // move the departure past the factored steps walk.
        secondDeparture: String? = null,
    ): RoutingNetwork {
        val feedId = RoutingFixtures.feedId
        val parent = StopKey(feedId, "ST")
        val stops = listOf(
            RoutingFixtures.stops[0],
            RoutingFixtures.stops[1].copy(parentStation = parent),
            Stop(
                key = StopKey(feedId, "S2X"),
                code = "S2X",
                name = "Second platform",
                description = null,
                location = s2xLocation,
                url = null,
                locationType = 0,
                parentStation = parent,
                zoneId = null,
            ),
            RoutingFixtures.stops[2],
        )
        val stopTimes = RoutingFixtures.stopTimes.map { row ->
            if (row.tripKey.tripId == "T2" && row.stopKey.stopId == "S2") {
                val moved = row.copy(stopKey = StopKey(feedId, "S2X"))
                if (secondDeparture != null) {
                    val time = com.intellitrip.domain.GtfsServiceTime.parse(secondDeparture)
                    moved.copy(arrivalTime = time, departureTime = time)
                } else {
                    moved
                }
            } else {
                row
            }
        }
        return RoutingNetwork(
            feedId = feedId,
            metadata = RoutingFixtures.network.metadata,
            routes = RoutingFixtures.network.routes,
            stops = stops,
            trips = RoutingFixtures.network.trips,
            stopTimes = stopTimes,
            pathways = pathways,
        )
    }

    private fun pathway(
        from: String,
        to: String,
        mode: Int?,
        bidirectional: Boolean = false,
        wheelchairAccessible: Int? = null,
    ) = com.intellitrip.domain.Pathway(
        pathwayId = "PW-$from-$to-$mode",
        fromStopKey = StopKey(RoutingFixtures.feedId, from),
        toStopKey = StopKey(RoutingFixtures.feedId, to),
        mode = mode,
        isBidirectional = bidirectional,
        traversalTimeSeconds = null,
        stairCount = null,
        maxSlope = null,
        minWidth = null,
        wheelchairAccessible = wheelchairAccessible,
    )

    private fun hasTransferJourney(journeys: List<com.intellitrip.domain.JourneyOption>) =
        journeys.any { it.id.endsWith("transfer") }

    @Test
    fun stepFreeOffOffersTransferOverStairsPathway() {
        // Control: with step-free off, a stairs-only pathway between
        // the alighting and boarding platforms is irrelevant — the
        // transfer journey is offered exactly as before.
        val net = pathwayNetwork(pathways = listOf(pathway("S2", "S2X", 2)))
        assertTrue(hasTransferJourney(planOn(net, RoutingFixtures.request())))
    }

    @Test
    fun stepFreeRefusesTransferOverStairsPathway() {
        // GTFS pathways.txt has no wheelchair_accessible column; the
        // spec's step-free signal is pathway_mode, and mode 2 is
        // stairs. A transfer whose only connecting pathway is stairs
        // is refused in step-free mode, while the direct T3 still runs.
        val net = pathwayNetwork(pathways = listOf(pathway("S2", "S2X", 2)))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(!hasTransferJourney(journeys))
        assertTrue(transitLegs(journeys).any { it.tripKey == RoutingFixtures.tripC1.key })
    }

    @Test
    fun stepFreeRefusesTransferOverEscalatorPathway() {
        // Mode 4 is an escalator: not step-free either.
        val net = pathwayNetwork(pathways = listOf(pathway("S2", "S2X", 4)))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(!hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeAllowsTransferOverElevatorPathway() {
        // Mode 5 is an elevator: the transfer stands in step-free mode.
        val net = pathwayNetwork(pathways = listOf(pathway("S2", "S2X", 5)))
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeAllowsTransferWhenElevatorBesideStairs() {
        // Two pathways connect the platforms — stairs and an elevator.
        // The rider takes the elevator, so the transfer stands: a
        // transfer is refused only when NO connecting pathway is
        // step-free.
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2", "S2X", 2), pathway("S2", "S2X", 5)),
        )
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeRefusesTransferOverReversedBidirectionalStairsPathway() {
        // The pathway is published S2X -> S2 with is_bidirectional=1:
        // the rider traverses it S2 -> S2X, and the gate must see it
        // in that direction too.
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2X", "S2", 2, bidirectional = true)),
        )
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(!hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeAllowsTransferOverReversedOneWayPathway() {
        // The pathway is published S2X -> S2 with is_bidirectional=0:
        // it does not connect the rider's S2 -> S2X direction, so
        // there is no pathway data for the move — unknown, not a ban.
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2X", "S2", 2, bidirectional = false)),
        )
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeAllowsTransferWhenNoPathwayPublished() {
        // No pathways.txt at all: the transfer is allowed — unknown
        // is not a ban, the same rule as stops and trips.
        val net = pathwayNetwork()
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(hasTransferJourney(journeys))
    }

    @Test
    fun stepFreeRefusesTransferWhenPathwayMarksWheelchairInaccessible() {
        // A producer-supplied (non-standard) wheelchair_accessible=2
        // on a walkway pathway is honored as a ban.
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2", "S2X", 1, wheelchairAccessible = 2)),
        )
        val journeys = planOn(net, RoutingFixtures.request().copy(stepFree = true))
        assertTrue(!hasTransferJourney(journeys))
    }

    // ---- REA R7: GraphHopper foot-model values + rules ----

    @Test
    fun footWalkModelPortsGraphHopperSpeeds() {
        // GraphHopper FootAverageSpeedParser at HEAD 4a0064b4:
        // MEAN_SPEED 5, SLOW_SPEED 2, steps MEAN_SPEED - 2 = 3 km/h.
        assertEquals(5.0, FootWalkModel.MEAN_SPEED_KMH)
        assertEquals(2.0, FootWalkModel.SLOW_SPEED_KMH)
        assertEquals(3.0, FootWalkModel.STEPS_SPEED_KMH)
        assertEquals(5.0 * 1_000.0 / 3_600.0, FootWalkModel.meanSpeedMps, 1e-9)
        assertEquals(2.0 * 1_000.0 / 3_600.0, FootWalkModel.slowSpeedMps, 1e-9)
        assertEquals(3.0 * 1_000.0 / 3_600.0, FootWalkModel.stepsSpeedMps, 1e-9)
        // The steps penalty is the 3/5 ratio, not an absolute speed:
        // a 111 m walk at the request default 1.35 m/s takes 82 s
        // plain and 137 s over steps.
        assertEquals(0.6, FootWalkModel.STEPS_SPEED_FACTOR)
        assertEquals(82L, FootWalkModel.walkSeconds(111.19, 1.35))
        assertEquals(137L, FootWalkModel.stepsWalkSeconds(111.19, 1.35))
        assertEquals(0L, FootWalkModel.walkSeconds(0.0, 1.35))
        assertEquals(0L, FootWalkModel.stepsWalkSeconds(0.0, 1.35))
    }

    @Test
    fun footWalkModelPortsGraphHopperPriorityFactors() {
        // foot.json priority rules at HEAD 4a0064b4. Ported as named
        // constants for the mapping; NOT applied — every one keys off
        // per-edge OSM data Metro has no pedestrian graph for (see
        // FootWalkModel). Pin the table so a drift is deliberate.
        assertEquals(1.1, FootWalkModel.SIDEWALK_RESCUE_FACTOR)
        assertEquals(0.5, FootWalkModel.SIDEPATH_FACTOR)
        assertEquals(0.7, FootWalkModel.MTB_FACTOR)
        assertEquals(0.5, FootWalkModel.FERRY_FACTOR)
        assertEquals(0.0, FootWalkModel.EXCLUDED_PRIORITY)
    }

    @Test
    fun footWalkModelUsesStepsOnlyOnExplicitStairs() {
        val stairs = pathway("S2", "S2X", 2)
        val elevator = pathway("S2", "S2X", 5)
        val escalator = pathway("S2", "S2X", 4)
        val walkway = pathway("S2", "S2X", 1)
        assertTrue(FootWalkModel.usesSteps(listOf(stairs)))
        assertTrue(!FootWalkModel.usesSteps(emptyList()), "no pathway data is unknown, not steps")
        assertTrue(!FootWalkModel.usesSteps(listOf(elevator)))
        assertTrue(
            !FootWalkModel.usesSteps(listOf(escalator)),
            "an escalator moves the rider; GraphHopper's rule is highway=steps only",
        )
        assertTrue(!FootWalkModel.usesSteps(listOf(walkway)))
        assertTrue(
            !FootWalkModel.usesSteps(listOf(stairs, elevator)),
            "stairs beside an elevator: the rider takes the elevator",
        )
        assertTrue(FootWalkModel.usesSteps(listOf(stairs, escalator)))
        val stairsByCount = com.intellitrip.domain.Pathway(
            pathwayId = "PW-count",
            fromStopKey = StopKey(RoutingFixtures.feedId, "S2"),
            toStopKey = StopKey(RoutingFixtures.feedId, "S2X"),
            mode = 1,
            isBidirectional = false,
            traversalTimeSeconds = null,
            stairCount = 3,
            maxSlope = null,
            minWidth = null,
        )
        assertTrue(FootWalkModel.usesSteps(listOf(stairsByCount)), "a stair count is stairs even on a walkway row")
    }

    @Test
    fun stairsPathwayChargesStepsSpeedOnTransferWalk() {
        // S2X sits ~111 m north of S2. T1 alights S2 at 08:10:00, T2
        // departs S2X at 08:12:00 — a 120 s gap. The plain crow-flies
        // walk is ~82 s, factored ceil(82 * 1.4) = 115 s < 120 s, so
        // the transfer is offered and its walking duration is the
        // factored walk. Over stairs (GraphHopper 3 km/h vs 5 km/h
        // mean) the walk is ~137 s, factored 192 s > 120 s, so the
        // same timetable is NOT offered — and a 08:13:30 departure
        // (210 s gap) clears the factored steps walk again.
        val farS2x = GeoPoint(44.9870, -93.2650)
        val plainJourney = planOn(pathwayNetwork(s2xLocation = farS2x), RoutingFixtures.request())
            .firstOrNull { it.id.endsWith("transfer") }
        assertNotNull(plainJourney, "plain 115 s factored walk must clear the 120 s gap")
        assertEquals(115.seconds, plainJourney.transfers.single().walkingDuration)

        val stairs = pathwayNetwork(
            pathways = listOf(pathway("S2", "S2X", 2)),
            s2xLocation = farS2x,
        )
        assertTrue(
            planOn(stairs, RoutingFixtures.request()).none { it.id.endsWith("transfer") },
            "factored steps walk (192 s) must not clear the 120 s gap",
        )

        val late = pathwayNetwork(
            pathways = listOf(pathway("S2", "S2X", 2)),
            s2xLocation = farS2x,
            secondDeparture = "08:13:30",
        )
        assertNotNull(
            planOn(late, RoutingFixtures.request()).firstOrNull { it.id.endsWith("transfer") },
            "a 210 s gap must clear the factored steps walk (192 s)",
        )
    }

    @Test
    fun elevatorPathwayDoesNotChargeStepsSpeed() {
        // Same geometry as the stairs test, but the link is an
        // elevator: the walk stays at the rider's speed and the
        // 08:12:00 departure is offered.
        val farS2x = GeoPoint(44.9870, -93.2650)
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2", "S2X", 5)),
            s2xLocation = farS2x,
        )
        assertNotNull(
            planOn(net, RoutingFixtures.request()).firstOrNull { it.id.endsWith("transfer") },
            "an elevator link is not steps: the 115 s factored walk must clear the 120 s gap",
        )
    }

    @Test
    fun reversedBidirectionalStairsPathwayChargesStepsSpeed() {
        // The stairs pathway is published S2X -> S2 with
        // is_bidirectional=1: the rider traverses it S2 -> S2X and
        // the steps penalty must apply in that direction too.
        val farS2x = GeoPoint(44.9870, -93.2650)
        val net = pathwayNetwork(
            pathways = listOf(pathway("S2X", "S2", 2, bidirectional = true)),
            s2xLocation = farS2x,
        )
        assertTrue(
            planOn(net, RoutingFixtures.request()).none { it.id.endsWith("transfer") },
            "reversed bidirectional stairs must charge the 192 s factored steps walk",
        )
    }
}

/**
 * Transport-level behavior of the OTP adapter. Response mapping is covered by
 * OpenTripPlannerRoutingProviderTest in its own file.
 */
class OtpTransportTest {

    private val request = RoutingFixtures.request()

    @Test
    fun planUrlEncodesOriginAndDestination() {
        val provider = OpenTripPlannerRoutingProvider(
            baseUrl = "https://otp.example.org",
            feedId = RoutingFixtures.feedId,
            transport = { "" },
        )
        val url = provider.planUrl(request)
        assertTrue(url.startsWith("https://otp.example.org/otp/routers/default/plan"))
        assertTrue(url.contains("from="))
        assertTrue(url.contains("to="))
        assertTrue(url.contains("mode=TRANSIT%2CWALK"))
    }

    @Test
    fun unreachableServiceIsReportedAsNetworkFailure() {
        val provider = OpenTripPlannerRoutingProvider(
            baseUrl = "https://otp.example.org",
            feedId = RoutingFixtures.feedId,
            transport = { throw RoutingTransportException("down") },
        )
        val result = kotlinx.coroutines.runBlocking { provider.plan(request) }
        assertIs<ProviderResult.NetworkFailure>(result)
    }

    @Test
    fun providerIdIsNeutral() {
        val provider = OpenTripPlannerRoutingProvider(
            baseUrl = "https://otp.example.org",
            feedId = RoutingFixtures.feedId,
            transport = { "{}" },
        )
        assertEquals("open-trip-planner", provider.providerId)
    }
}