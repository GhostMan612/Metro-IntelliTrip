package com.intellitrip.ui

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.interpolateStopTimes
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.ServiceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * The departure board is the first surface a rider reads, and the recovery plan is
 * blunt that a fabricated ETA is the least acceptable failure it can have.
 *
 * These tests hold that line: times come from the schedule, service days past
 * midnight are not wrapped into the wrong evening, and green "Live" appears only when
 * a vehicle is actually reporting.
 */
class DepartureBoardTest {

    private val zone: TimeZone = TimeZone.of("America/Chicago")
    private val feedId = FeedId("test")
    private val now: Instant = LocalDateTime(2026, 10, 5, 7, 0, 0).toInstant(zone)

    private fun stop(id: String, name: String, lat: Double, lon: Double, wheelchairBoarding: Int? = null) = Stop(
        key = StopKey(feedId, id),
        code = null,
        name = name,
        description = null,
        location = GeoPoint(lat, lon),
        url = null,
        locationType = null,
        parentStation = null,
        zoneId = null,
        wheelchairBoarding = wheelchairBoarding,
    )

    private fun route(id: String, short: String, color: String?) = Route(
        key = RouteKey(feedId, id),
        agencyId = null,
        shortName = short,
        longName = "Route $short",
        description = null,
        routeType = 0,
        url = null,
        color = color,
        textColor = null,
        sortOrder = null,
    )

    private fun trip(id: String, routeId: String, headsign: String, wheelchairAccessible: Int? = null) = Trip(
        key = TripKey(feedId, id),
        routeKey = RouteKey(feedId, routeId),
        serviceKey = ServiceKey(feedId, "SVC"),
        headsign = headsign,
        directionId = null,
        blockId = null,
        shapeKey = null,
        wheelchairAccessible = wheelchairAccessible,
    )

    private fun stopTime(
        stopKey: StopKey,
        sequence: Int,
        time: String,
        pickupType: Int? = null,
    ) = StopTime(
        tripKey = TripKey(feedId, "T1"),
        stopKey = stopKey,
        stopSequence = sequence,
        arrivalTime = GtfsServiceTime.parse(time),
        departureTime = GtfsServiceTime.parse(time),
        pickupType = pickupType,
        dropOffType = null,
        timepoint = null,
        shapeDistTraveled = null,
    )

    private fun board(
        stops: List<Stop>,
        departures: Map<String, List<DepartureBoard.ScheduledDeparture>>,
        liveTrips: Set<String> = emptySet(),
        origin: GeoPoint? = stops.firstOrNull()?.location,
        tripWheelchair: Int? = null,
        accessibilityAlerts: List<com.intellitrip.domain.ServiceAlert> = emptyList(),
    ) = DepartureBoard.build(
        now = now,
        origin = origin,
        stops = stops,
        radiusMeters = 2_000.0,
        departuresFor = { departures[it.key.stopId] ?: emptyList() },
        liveTrips = liveTrips,
        routesByKey = listOf(route("R1", "A", "0055AA")).associate { it.key.routeId to it },
        tripsByKey = listOf(trip("T1", "R1", "Westbound", wheelchairAccessible = tripWheelchair)).associate { it.key.tripId to it },
        zone = zone,
        accessibilityAlerts = accessibilityAlerts,
    )

    @Test
    fun scheduleOnlyDepartureIsNotMarkedLive() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
        )
        val departure = result.single()
        assertFalse("no vehicle is reporting, so this must not be Live", departure.isLive)
        assertEquals("4 min", departure.wait)
        assertEquals("Westbound", departure.headsign)
        assertEquals("A", departure.routeShortName)
    }

    @Test
    fun aStopPredictionIsLiveAndUsesItsReportedTime() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val scheduled = now + 600.seconds
        val reported = now + 60.seconds
        val result = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        scheduled,
                        reportedTime = reported,
                        reportedAt = now - 10.seconds,
                    ),
                ),
            ),
            liveTrips = setOf("T1"),
        )
        val departure = result.single()
        assertTrue(departure.isLive)
        assertEquals(DepartureStatus.LIVE, departure.status)
        assertEquals(1, departure.minutesUntil)
        assertEquals(reported, departure.scheduledTime)
        assertEquals(10L, departure.predictionAgeSeconds)
    }

    @Test
    fun vehicleOnlyReportMustNotMarkAScheduledDepartureLive() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val scheduled = now + 240.seconds
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", scheduled))),
            liveTrips = setOf("T1"),
        ).single()
        assertFalse("a vehicle location is not a stop ETA", departure.isLive)
        assertEquals(DepartureStatus.SCHEDULED, departure.status)
        assertTrue(departure.vehicleReporting)
        assertEquals(scheduled, departure.scheduledTime)
        assertTrue(departure.accessibilityLabel().contains("scheduled"))
        assertTrue(departure.accessibilityLabel().contains("vehicle reporting"))
    }

    @Test
    fun canceledAndSkippedPredictionsAreExplicitStates() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val canceled = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        now + 300.seconds,
                        status = DepartureStatus.CANCELED,
                        reportedAt = now - 5.seconds,
                    ),
                ),
            ),
        ).single()
        assertEquals(DepartureStatus.CANCELED, canceled.status)
        assertFalse(canceled.isLive)
        assertTrue(canceled.accessibilityLabel().contains("canceled"))

        val skipped = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        now + 300.seconds,
                        status = DepartureStatus.SKIPPED,
                        reportedAt = now - 5.seconds,
                    ),
                ),
            ),
        ).single()
        assertEquals(DepartureStatus.SKIPPED, skipped.status)
        assertFalse(skipped.isLive)
    }

    @Test
    fun earlyPredictionPassesThroughBoard() {
        // Audit T2-m2: an EARLY resolution reaches the row with its own
        // status and TalkBack word. `isLive` stays false: it drives only
        // the green "Live" badge, and this row's badge says "Early".
        val stop = stop("S1", "First", 44.97, -93.26)
        val scheduled = now + 300.seconds
        val early = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        scheduled,
                        reportedTime = scheduled - 90.seconds,
                        reportedAt = now - 5.seconds,
                        status = DepartureStatus.EARLY,
                    ),
                ),
            ),
        ).single()
        assertEquals(DepartureStatus.EARLY, early.status)
        assertFalse(early.isLive)
        assertEquals(scheduled - 90.seconds, early.scheduledTime)
        assertTrue(early.accessibilityLabel().contains("early"))
    }

    @Test
    fun aDepartedServiceIsNotOffered() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now - 600.seconds))),
        )
        assertTrue("a service that left ten minutes ago is not boardable", result.isEmpty())
    }

    @Test
    fun resultsAreOrderedByDepartureTime() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture("T1", now + 1800.seconds),
                    DepartureBoard.ScheduledDeparture("T1", now + 300.seconds),
                    DepartureBoard.ScheduledDeparture("T1", now + 900.seconds),
                ),
            ),
        )
        assertEquals(listOf(5, 15, 30), result.map { it.minutesUntil })
    }

    @Test
    fun perStopCapKeepsTheEarliestDeparturesInsteadOfIndexOrder() {
        val platform = stop("S1", "Platform", 44.97, -93.26)
        val actual = DepartureBoard.build(
            now = now,
            origin = platform.location,
            stops = listOf(platform),
            radiusMeters = 1_000.0,
            departuresFor = {
                listOf(30, 9, 3, 17, 6).map { mins ->
                    DepartureBoard.ScheduledDeparture("T1", now + (mins * 60).seconds)
                }
            },
            liveTrips = emptySet(),
            routesByKey = emptyMap(),
            tripsByKey = emptyMap(),
            perStop = 3,
        )
        assertEquals(listOf(3, 6, 9), actual.map { it.minutesUntil })
    }

    @Test
    fun reportedDepartureChangesWhichTripsSurviveTheCap() {
        val platform = stop("S1", "Platform", 44.97, -93.26)
        val actual = DepartureBoard.build(
            now = now,
            origin = platform.location,
            stops = listOf(platform),
            radiusMeters = 1_000.0,
            departuresFor = {
                listOf(
                    DepartureBoard.ScheduledDeparture("T1", now + 1800.seconds, now + 120.seconds),
                    DepartureBoard.ScheduledDeparture("T1", now + 300.seconds),
                    DepartureBoard.ScheduledDeparture("T1", now + 600.seconds),
                )
            },
            liveTrips = setOf("T1"),
            routesByKey = emptyMap(),
            tripsByKey = emptyMap(),
            perStop = 2,
        )
        assertEquals(listOf(2, 5), actual.map { it.minutesUntil })
    }

    @Test
    fun stopsOutsideTheRadiusAreExcluded() {
        val near = stop("S1", "Near", 44.970, -93.260)
        val far = stop("S2", "Far", 45.500, -93.900)
        val result = DepartureBoard.build(
            now = now,
            origin = near.location,
            stops = listOf(near, far),
            radiusMeters = 500.0,
            departuresFor = { listOf(DepartureBoard.ScheduledDeparture("T1", now + 300.seconds)) },
            liveTrips = emptySet(),
            routesByKey = emptyMap(),
            tripsByKey = emptyMap(),
            zone = zone,
        )
        assertTrue(result.all { it.stopName == "Near" })
    }

    @Test
    fun serviceDayPastMidnightIsNotWrappedIntoTheSameEvening() {
        // 25:30 is a valid GTFS time and belongs to the following morning. Wrapping it
        // into 01:30 tonight would put a departure eight hours before the rider is
        // standing there, which is the exact class of error the plan forbids.
        val late = DepartureBoard.resolveServiceTime(GtfsServiceTime.parse("25:30:00"), now, zone)
        assertTrue(
            "expected the next day's 01:30, got $late",
            late > now + 60.seconds,
        )
        val hour = late.toLocalDateTime(zone).hour
        assertEquals(1, hour)
        assertEquals(6, late.toLocalDateTime(zone).dayOfMonth)
    }

    @Test
    fun serviceDayStartingOnThePreviousDateResolvesForward() {
        // A 03:00 service on a feed whose service day began "yesterday" is still a
        // trip the rider can board.
        val early = LocalDateTime(2026, 10, 5, 2, 0, 0).toInstant(zone)
        val resolved = DepartureBoard.resolveServiceTime(GtfsServiceTime.parse("03:00:00"), early, zone)
        assertTrue(resolved > early)
        assertEquals(3, resolved.toLocalDateTime(zone).hour)
    }

    @Test
    fun occurrencesKeepTheServiceDateForAfterMidnightTrips() {
        val serviceDate = LocalDate(2026, 10, 5)
        val afterMidnight = LocalDateTime(2026, 10, 6, 1, 0, 0).toInstant(zone)
        val occurrence = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("25:30:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = afterMidnight,
        ).single()

        assertEquals(serviceDate, occurrence.serviceDate)
        assertEquals(LocalDate(2026, 10, 6), occurrence.departure.toLocalDateTime(zone).date)
        assertEquals(1, occurrence.departure.toLocalDateTime(zone).hour)
    }

    @Test
    fun frequencyOccurrencesRetainTheirRunStart() {
        val serviceDate = LocalDate(2026, 10, 5)
        val occurrences = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("07:10:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = now,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = TripKey(feedId, "T1"),
                    startTime = GtfsServiceTime.parse("07:00:00"),
                    endTime = GtfsServiceTime.parse("07:30:00"),
                    headwaySeconds = 600,
                    exactTimes = null,
                ),
            ),
            firstDepartureSeconds = GtfsServiceTime.parse("07:00:00").secondsSinceServiceDayStart,
        )

        assertEquals(4, occurrences.size)
        assertEquals(
            listOf(7 * 3600, 7 * 3600 + 600, 7 * 3600 + 1200, 7 * 3600 + 1800),
            occurrences.map { it.frequencyRunStartSeconds },
        )
        assertTrue(occurrences.all { it.serviceDate == serviceDate })
    }

    @Test
    fun exactTimesOccurrencesUsePublishedTimesNotHeadwayRuns() {
        // `exact_times=1` is schedule-based: the trip runs once at its
        // published 07:10 stop time, never at synthetic 07:20/07:30
        // headway runs. The realtime run start stays the trip's first
        // departure, so predictions still join to this occurrence.
        val serviceDate = LocalDate(2026, 10, 5)
        val occurrences = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("07:10:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = now,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = TripKey(feedId, "T1"),
                    startTime = GtfsServiceTime.parse("07:00:00"),
                    endTime = GtfsServiceTime.parse("07:30:00"),
                    headwaySeconds = 600,
                    exactTimes = 1,
                ),
            ),
            firstDepartureSeconds = GtfsServiceTime.parse("07:00:00").secondsSinceServiceDayStart,
        )

        assertEquals(1, occurrences.size)
        val occurrence = occurrences.single()
        assertEquals(10, occurrence.departure.toLocalDateTime(zone).minute)
        assertEquals(7, occurrence.departure.toLocalDateTime(zone).hour)
        assertEquals(7 * 3600, occurrence.frequencyRunStartSeconds)
        assertEquals(serviceDate, occurrence.serviceDate)
    }

    @Test
    fun exactTimesZeroOccurrencesStillExpandAtHeadway() {
        // Same fixture with `exact_times=0`: frequency-based, so the
        // template expands to a run every 10 minutes. The `=1` and `=0`
        // rows must behave differently — that difference is the fix.
        val serviceDate = LocalDate(2026, 10, 5)
        val occurrences = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("07:10:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = now,
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = TripKey(feedId, "T1"),
                    startTime = GtfsServiceTime.parse("07:00:00"),
                    endTime = GtfsServiceTime.parse("07:30:00"),
                    headwaySeconds = 600,
                    exactTimes = 0,
                ),
            ),
            firstDepartureSeconds = GtfsServiceTime.parse("07:00:00").secondsSinceServiceDayStart,
        )

        assertEquals(4, occurrences.size)
        assertEquals(
            listOf(10, 20, 30, 40),
            occurrences.map { it.departure.toLocalDateTime(zone).minute },
        )
    }

    @Test
    fun boardableRowsAreLimitedToTheExactStopAndExcludeNoPickupRows() {
        val queriedStop = StopKey(feedId, "S1")
        val downstreamStop = StopKey(feedId, "S2")
        val expected = stopTime(queriedStop, sequence = 1, time = "07:10:00")
        val rows = listOf(
            expected,
            stopTime(downstreamStop, sequence = 2, time = "07:20:00"),
            stopTime(queriedStop, sequence = 3, time = "07:30:00", pickupType = 1),
        )

        assertEquals(listOf(expected), DepartureBoard.boardableRowsAt(rows, queriedStop))
    }

    @Test
    fun accessibilityLabelCarriesRouteDirectionAndProvenance() {
        val stop = stop("S1", "First & Main", 44.97, -93.26)
        val live = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        now + 240.seconds,
                        reportedTime = now + 180.seconds,
                        reportedAt = now - 10.seconds,
                    ),
                ),
            ),
            liveTrips = setOf("T1"),
        ).single()
        val spoken = live.accessibilityLabel()
        assertTrue(spoken, spoken.contains("Route A"))
        assertTrue(spoken, spoken.contains("Westbound"))
        assertTrue(spoken, spoken.contains("First & Main"))
        assertTrue(spoken, spoken.contains("live"))

        val scheduled = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
        ).single()
        assertTrue(
            scheduled.accessibilityLabel(),
            scheduled.accessibilityLabel().contains("scheduled"),
        )
    }

    @Test
    fun distanceIsSymmetricAndNonZero() {
        val a = GeoPoint(44.97, -93.26)
        val b = GeoPoint(44.98, -93.26)
        val d = DepartureBoard.metersBetween(a, b)
        assertTrue("expected roughly 1.1 km, got $d", d in 1_000.0..1_300.0)
        assertEquals(d, DepartureBoard.metersBetween(b, a), 0.001)
        assertEquals(0.0, DepartureBoard.metersBetween(a, a), 0.001)
    }

    @Test
    fun weekdayServiceIsInactiveOnSaturday() {
        val svc = ServiceKey(feedId, "WEEKDAY")
        val calendars = listOf(
            com.intellitrip.domain.Calendar(
                serviceKey = svc,
                daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                startDate = LocalDate(2026, 1, 1),
                endDate = LocalDate(2026, 12, 31),
            ),
        )
        // 2026-10-03 is a Saturday, 2026-10-05 is a Monday.
        assertFalse(DepartureBoard.isServiceActive(calendars, emptyList(), svc, LocalDate(2026, 10, 3)))
        assertTrue(DepartureBoard.isServiceActive(calendars, emptyList(), svc, LocalDate(2026, 10, 5)))
        val removed = listOf(
            com.intellitrip.domain.CalendarDate(svc, LocalDate(2026, 10, 5), com.intellitrip.domain.ServiceExceptionType.REMOVED),
        )
        assertFalse(DepartureBoard.isServiceActive(calendars, removed, svc, LocalDate(2026, 10, 5)))
        assertTrue(DepartureBoard.isServiceActive(emptyList(), emptyList(), svc, LocalDate(2026, 10, 3)))
    }

    @Test
    fun liveDepartureCarriesThePredictionTimestampNotTheClock() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val reported = now + 60.seconds
        val providerTimestamp = now - 15.seconds
        val result = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        "T1",
                        now + 600.seconds,
                        reportedTime = reported,
                        reportedAt = providerTimestamp,
                    ),
                ),
            ),
            liveTrips = setOf("T1"),
        ).single()
        assertEquals(providerTimestamp, result.vehicleUpdatedAt)
        assertEquals(15L, result.predictionAgeSeconds)
    }

    @Test
    fun dueIsUsedForASubMinuteWait() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 20.seconds))),
        )
        assertEquals("Due", result.single().wait)
    }

    @Test
    fun onServiceDateAnchorsAtNoonMinusTwelveHoursOnSpringForwardSunday() {
        // Audit M1 / Plan A: on Sun 8 Mar 2026 clocks jump 02:00 CST -> 03:00 CDT.
        // A midnight + Duration anchor puts every post-transition departure one
        // hour late; noon is CDT (17:00 UTC), so noon minus 12h is 05:00 UTC.
        val date = LocalDate(2026, 3, 8)
        assertEquals(
            Instant.parse("2026-03-08T15:00:00Z"),
            DepartureBoard.onServiceDate(GtfsServiceTime.parse("10:00:00"), date, zone),
        )
        assertEquals(
            Instant.parse("2026-03-09T06:30:00Z"),
            DepartureBoard.onServiceDate(GtfsServiceTime.parse("25:30:00"), date, zone),
        )
    }

    @Test
    fun onServiceDateAnchorsAtNoonMinusTwelveHoursOnFallBackSunday() {
        // Sun 1 Nov 2026: clocks fall back 02:00 CDT -> 01:00 CST. Noon is CST
        // (18:00 UTC), so noon minus 12h is 06:00 UTC.
        val date = LocalDate(2026, 11, 1)
        assertEquals(
            Instant.parse("2026-11-01T16:00:00Z"),
            DepartureBoard.onServiceDate(GtfsServiceTime.parse("10:00:00"), date, zone),
        )
        assertEquals(
            Instant.parse("2026-11-02T07:30:00Z"),
            DepartureBoard.onServiceDate(GtfsServiceTime.parse("25:30:00"), date, zone),
        )
    }

    @Test
    fun frequencyOccurrencesUseNoonAnchorOnSpringForwardSunday() {
        // The frequency-expansion path holds raw seconds, not a GtfsServiceTime;
        // it must use the same noon anchor or headway runs land an hour off.
        val serviceDate = LocalDate(2026, 3, 8)
        val occurrences = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("10:10:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = LocalDateTime(2026, 3, 8, 9, 0, 0).toInstant(zone),
            frequencies = listOf(
                com.intellitrip.domain.Frequency(
                    tripKey = TripKey(feedId, "T1"),
                    startTime = GtfsServiceTime.parse("10:00:00"),
                    endTime = GtfsServiceTime.parse("10:30:00"),
                    headwaySeconds = 600,
                    exactTimes = null,
                ),
            ),
            firstDepartureSeconds = GtfsServiceTime.parse("10:00:00").secondsSinceServiceDayStart,
        )
        assertEquals(4, occurrences.size)
        assertEquals(
            listOf("15:10:00", "15:20:00", "15:30:00", "15:40:00")
                .map { Instant.parse("2026-03-08T${it}Z") },
            occurrences.map { it.departure },
        )
    }

    @Test
    fun resolveServiceTimeUsesNoonAnchorAcrossDstSundays() {
        // 10:00 on the spring-forward Sunday is 15:00 UTC, not 16:00 UTC as a
        // midnight anchor would give; 25:30 lands the next morning at 06:30 UTC.
        val springMorning = LocalDateTime(2026, 3, 8, 9, 0, 0).toInstant(zone)
        assertEquals(
            Instant.parse("2026-03-08T15:00:00Z"),
            DepartureBoard.resolveServiceTime(GtfsServiceTime.parse("10:00:00"), springMorning, zone),
        )
        assertEquals(
            Instant.parse("2026-03-09T06:30:00Z"),
            DepartureBoard.resolveServiceTime(GtfsServiceTime.parse("25:30:00"), springMorning, zone),
        )
        val fallMorning = LocalDateTime(2026, 11, 1, 9, 0, 0).toInstant(zone)
        assertEquals(
            Instant.parse("2026-11-01T16:00:00Z"),
            DepartureBoard.resolveServiceTime(GtfsServiceTime.parse("10:00:00"), fallMorning, zone),
        )
    }

    @Test
    fun boardAndPlannerAgreeOnTheSameTripAndTime() {
        // The planner resolves a trip/time through GtfsServiceTime.instantOn;
        // the board resolves it through onServiceDate and occurrences. Both
        // surfaces must land on the same instant or one of them shows the
        // departure an hour off on a DST Sunday.
        for (date in listOf(LocalDate(2026, 3, 8), LocalDate(2026, 11, 1))) {
            for (time in listOf("10:00:00", "25:30:00")) {
                val serviceTime = GtfsServiceTime.parse(time)
                assertEquals(
                    serviceTime.instantOn(date, zone),
                    DepartureBoard.onServiceDate(serviceTime, date, zone),
                )
            }
        }
        val serviceDate = LocalDate(2026, 3, 8)
        val occurrence = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("10:00:00"),
            activeDates = listOf(serviceDate),
            zone = zone,
            now = LocalDateTime(2026, 3, 8, 9, 0, 0).toInstant(zone),
        ).single()
        assertEquals(
            GtfsServiceTime.parse("10:00:00").instantOn(serviceDate, zone),
            occurrence.departure,
        )
    }

    // Audit M5 / Plan E Stage A acceptance: a row with neither time is
    // dropped, a row with an arrival but no departure boards at the
    // arrival time marked approximate — never as a published departure.

    private fun nullTimeRow(arrival: String?, departure: String?) = StopTime(
        tripKey = TripKey(feedId, "T1"),
        stopKey = StopKey(feedId, "S1"),
        stopSequence = 1,
        arrivalTime = arrival?.let { GtfsServiceTime.parse(it) },
        departureTime = departure?.let { GtfsServiceTime.parse(it) },
        pickupType = null,
        dropOffType = null,
        timepoint = null,
        shapeDistTraveled = null,
    )

    @Test
    fun boardTimeIsNullWhenBothTimesAreNull() {
        assertNull(DepartureBoard.boardTime(nullTimeRow(null, null)))
    }

    @Test
    fun boardTimeBorrowsArrivalAsApproximate() {
        val resolved = DepartureBoard.boardTime(nullTimeRow("08:05:00", null))
        assertNotNull(resolved)
        assertEquals(GtfsServiceTime.parse("08:05:00"), resolved!!.time)
        assertTrue(resolved.isApproximate)
    }

    @Test
    fun boardTimePrefersThePublishedDeparture() {
        val resolved = DepartureBoard.boardTime(nullTimeRow("08:05:00", "08:06:00"))
        assertNotNull(resolved)
        assertEquals(GtfsServiceTime.parse("08:06:00"), resolved!!.time)
        assertFalse(resolved.isApproximate)
    }

    // Plan E Stage B: a row the shared interpolator filled is approximate
    // even though it now carries a departure time, and the board shows
    // the interpolator's exact time.

    @Test
    fun interpolatedBoardTimeIsApproximateEvenWhenDeparturePresent() {
        val resolved = DepartureBoard.boardTime(nullTimeRow("08:09:00", "08:10:00"), isInterpolated = true)
        assertNotNull(resolved)
        assertEquals(GtfsServiceTime.parse("08:10:00"), resolved!!.time)
        assertTrue(resolved.isApproximate)
    }

    @Test
    fun interpolatedGapRowUsesSharedEngineTimeMarkedApproximate() {
        // Same fixture shape as the planner integration test
        // (interiorNullStopBoardsAtInterpolatedTime): Tier 1 shape
        // distances put S2 at 08:10, and the board shows that exact time
        // marked approximate.
        val tripKey = TripKey(feedId, "T1")
        val rows = listOf(
            StopTime(tripKey, StopKey(feedId, "S1"), 1, null, GtfsServiceTime.parse("08:00:00"), null, null, null, 0.0),
            StopTime(tripKey, StopKey(feedId, "S2"), 2, null, null, null, null, null, 5.0),
            StopTime(
                tripKey, StopKey(feedId, "S3"), 3,
                GtfsServiceTime.parse("08:20:00"), GtfsServiceTime.parse("08:20:00"),
                null, null, null, 10.0,
            ),
        )
        val interpolated = interpolateStopTimes(rows)
        val s2 = interpolated.stopTimes.single { it.stopSequence == 2 }
        val resolved = DepartureBoard.boardTime(
            s2,
            isInterpolated = 2 in interpolated.interpolatedSequences,
        )
        assertNotNull(resolved)
        assertEquals(GtfsServiceTime.parse("08:10:00"), resolved!!.time)
        assertTrue(resolved.isApproximate)
    }

    @Test
    fun occurrencesCarryTheApproximateFlag() {
        val exact = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("08:00:00"),
            activeDates = listOf(LocalDate(2026, 10, 5)),
            zone = zone,
            now = now,
        )
        assertEquals(1, exact.size)
        assertFalse(exact.single().isApproximate)
        val approx = DepartureBoard.occurrences(
            tripId = "T1",
            stopId = "S1",
            serviceTime = GtfsServiceTime.parse("08:00:00"),
            activeDates = listOf(LocalDate(2026, 10, 5)),
            zone = zone,
            now = now,
            isApproximate = true,
        )
        assertEquals(1, approx.size)
        assertTrue(approx.single().isApproximate)
    }

    @Test
    fun borrowedArrivalDepartureIsMarkedApproximateOnTheBoard() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        tripId = "T1",
                        departure = now + 1800.seconds,
                        isApproximate = true,
                    ),
                ),
            ),
        )
        assertEquals(1, result.size)
        assertTrue(result.single().isApproximate)
        assertTrue(result.single().accessibilityLabel().contains("approximate"))
    }

    @Test
    fun publishedDepartureIsNotMarkedApproximateOnTheBoard() {
        val stop = stop("S1", "First", 44.97, -93.26)
        val result = board(
            listOf(stop),
            mapOf(
                "S1" to listOf(
                    DepartureBoard.ScheduledDeparture(
                        tripId = "T1",
                        departure = now + 1800.seconds,
                    ),
                ),
            ),
        )
        assertEquals(1, result.size)
        assertFalse(result.single().isApproximate)
        assertFalse(result.single().accessibilityLabel().contains("approximate"))
    }

    // ---- Audit M12 / Plan L: wheelchair badge (model flag) ----

    @Test
    fun accessibleTripAtAccessibleStopCarriesWheelchairBadge() {
        val stop = stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 1)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            tripWheelchair = 1,
        ).single()
        assertTrue(departure.isWheelchairAccessible)
        assertTrue(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    @Test
    fun unknownTripIsNeverBadgedWheelchairAccessible() {
        // The stop is known accessible, but the trip publishes nothing:
        // unknown is never treated as accessible.
        val stop = stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 1)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
        ).single()
        assertFalse(departure.isWheelchairAccessible)
        assertFalse(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    @Test
    fun unknownStopDoesNotVetoTripWheelchairBadge() {
        // Trip-level == 1 is the positive evidence; a stop that
        // publishes nothing does not veto it. (A stop that publishes
        // 2 does — see below.)
        val stop = stop("S1", "First", 44.97, -93.26)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            tripWheelchair = 1,
        ).single()
        assertTrue(departure.isWheelchairAccessible)
    }

    @Test
    fun inaccessibleStopVetoesWheelchairBadge() {
        // The vehicle claims access, but the platform cannot be
        // boarded: the badge must not promise a boarding that cannot
        // happen.
        val stop = stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 2)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            tripWheelchair = 1,
        ).single()
        assertFalse(departure.isWheelchairAccessible)
        assertFalse(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    @Test
    fun inaccessibleTripIsNeverBadgedWheelchairAccessible() {
        val stop = stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 1)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            tripWheelchair = 2,
        ).single()
        assertFalse(departure.isWheelchairAccessible)
    }

    @Test
    fun zeroIsNotWheelchairAccessible() {
        // GTFS 0 means "no information", on the trip and on the stop.
        val stop = stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 0)
        val departure = board(
            listOf(stop),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            tripWheelchair = 0,
        ).single()
        assertFalse(departure.isWheelchairAccessible)
        assertFalse(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    // ---- Audit M12 / Plan L UI half: ACCESSIBILITY_ISSUE cross-reference ----

    private fun accessAlert(
        effect: com.intellitrip.domain.AlertEffect,
        stops: Set<String> = setOf("S1"),
        routes: Set<String> = emptySet(),
    ) = com.intellitrip.domain.ServiceAlert(
        id = "a-access",
        headline = "Elevator out of service",
        severity = com.intellitrip.domain.AlertSeverity.WARNING,
        affectedRoutes = routes.map { com.intellitrip.domain.RouteKey(feedId, it) }.toSet(),
        affectedStops = stops.map { com.intellitrip.domain.StopKey(feedId, it) }.toSet(),
        affectsAgency = null,
        effect = effect,
    )

    private fun badgedBoard(
        alerts: List<com.intellitrip.domain.ServiceAlert>,
    ) = board(
        listOf(stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 1)),
        mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
        tripWheelchair = 1,
        accessibilityAlerts = alerts,
    ).single()

    @Test
    fun accessibilityIssueAlertOnBoardingStopSuppressesBadge() {
        // The badge would otherwise be shown; the alert names the
        // boarding stop, so the badge is replaced by the alert note —
        // never a badge the alert contradicts.
        val departure = badgedBoard(
            listOf(accessAlert(com.intellitrip.domain.AlertEffect.ACCESSIBILITY_ISSUE)),
        )
        assertFalse(departure.isWheelchairAccessible)
        assertEquals("Elevator out of service", departure.accessibilityAlertHeadline)
        assertTrue(departure.accessibilityLabel().contains("accessibility alert: Elevator out of service"))
        assertFalse(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    @Test
    fun accessibilityIssueAlertOnRouteSuppressesBadge() {
        // The alert names the trip's route rather than the stop: the
        // same suppression applies.
        val departure = badgedBoard(
            listOf(
                accessAlert(
                    com.intellitrip.domain.AlertEffect.ACCESSIBILITY_ISSUE,
                    stops = emptySet(),
                    routes = setOf("R1"),
                ),
            ),
        )
        assertFalse(departure.isWheelchairAccessible)
        assertEquals("Elevator out of service", departure.accessibilityAlertHeadline)
    }

    @Test
    fun otherEffectAlertDoesNotSuppressBadge() {
        // A NO_SERVICE alert is not an accessibility issue: the badge
        // stands, with no alert note attached.
        val departure = badgedBoard(
            listOf(accessAlert(com.intellitrip.domain.AlertEffect.NO_SERVICE)),
        )
        assertTrue(departure.isWheelchairAccessible)
        assertNull(departure.accessibilityAlertHeadline)
        assertTrue(departure.accessibilityLabel().contains("wheelchair accessible"))
    }

    @Test
    fun accessibilityIssueAlertForAnotherStopDoesNotSuppressBadge() {
        // The alert informs a stop this departure does not use: it
        // must not suppress a badge elsewhere.
        val departure = badgedBoard(
            listOf(
                accessAlert(
                    com.intellitrip.domain.AlertEffect.ACCESSIBILITY_ISSUE,
                    stops = setOf("S9"),
                ),
            ),
        )
        assertTrue(departure.isWheelchairAccessible)
        assertNull(departure.accessibilityAlertHeadline)
    }

    @Test
    fun accessibilityIssueAlertDoesNotAttachToUnbadgedDeparture() {
        // The trip publishes no accessibility data, so there is no
        // badge to suppress: the alert is not surfaced as a note on
        // this row. The note explains a missing badge, it is not a
        // general alerts feed for the stop.
        val departure = board(
            listOf(stop("S1", "First", 44.97, -93.26, wheelchairBoarding = 1)),
            mapOf("S1" to listOf(DepartureBoard.ScheduledDeparture("T1", now + 240.seconds))),
            accessibilityAlerts = listOf(accessAlert(com.intellitrip.domain.AlertEffect.ACCESSIBILITY_ISSUE)),
        ).single()
        assertFalse(departure.isWheelchairAccessible)
        assertNull(departure.accessibilityAlertHeadline)
    }

    // Stale badge (REA R1, OneBusAway `isStale`): the board keeps showing
    // last-good departures with a badge instead of going blank. The badge
    // text is the only thing tested here; the flag itself is owned by
    // RealtimeStaleTracker (see StaleFallbackTest).

    @Test
    fun freshBoardHasNoStaleBadge() {
        assertNull(DepartureBoard.staleBadgeText(false, null, now))
        assertNull(DepartureBoard.staleBadgeText(false, now, now))
    }

    @Test
    fun staleBoardWithoutReceiptTimeBadgesWithoutAge() {
        assertEquals(
            "Showing last good departures — live data unavailable",
            DepartureBoard.staleBadgeText(true, null, now),
        )
    }

    @Test
    fun staleBoardJustReceivedBadgesAsJustNow() {
        assertEquals(
            "Showing last good departures — live data unavailable · updated just now",
            DepartureBoard.staleBadgeText(true, now, now),
        )
    }

    @Test
    fun staleBoardBadgesAgeInMinutes() {
        val threeMinutesAgo = now - 3.minutes
        assertEquals(
            "Showing last good departures — live data unavailable · updated 3 min ago",
            DepartureBoard.staleBadgeText(true, threeMinutesAgo, now),
        )
        val oneMinuteAgo = now - 1.minutes
        assertEquals(
            "Showing last good departures — live data unavailable · updated 1 min ago",
            DepartureBoard.staleBadgeText(true, oneMinuteAgo, now),
        )
    }

    @Test
    fun staleBoardWithFutureReceiptTimeClampsAgeToJustNow() {
        // A provider clock ahead of the device must not produce a
        // negative age: the badge says "just now", never "-2 min ago".
        assertEquals(
            "Showing last good departures — live data unavailable · updated just now",
            DepartureBoard.staleBadgeText(true, now + 2.minutes, now),
        )
    }

    // Audit T3-m5: the headway pill shows the window containing the
    // board time, not the first frequency row's headway all day.
    private fun twoWindowFrequencies() = listOf(
        com.intellitrip.domain.Frequency(
            tripKey = TripKey(feedId, "T1"),
            startTime = GtfsServiceTime.parse("06:00:00"),
            endTime = GtfsServiceTime.parse("09:00:00"),
            headwaySeconds = 600,
            exactTimes = null,
        ),
        com.intellitrip.domain.Frequency(
            tripKey = TripKey(feedId, "T1"),
            startTime = GtfsServiceTime.parse("09:00:00"),
            endTime = GtfsServiceTime.parse("15:00:00"),
            headwaySeconds = 1200,
            exactTimes = null,
        ),
    )

    private fun at(hour: Int, minute: Int = 0) =
        LocalDateTime(2026, 10, 5, hour, minute, 0).toInstant(zone)

    @Test
    fun headwayPillUsesPeakWindowInTheMorning() {
        assertEquals(10, DepartureBoard.headwayMinutes(twoWindowFrequencies(), at(7, 30), zone))
    }

    @Test
    fun headwayPillUsesOffPeakWindowMidday() {
        assertEquals(20, DepartureBoard.headwayMinutes(twoWindowFrequencies(), at(10), zone))
    }

    @Test
    fun headwayPillFallsBackToFirstRowOutsideEveryWindow() {
        // 03:00 is in neither window: the old first-row behaviour is
        // the fallback, not the rule.
        assertEquals(10, DepartureBoard.headwayMinutes(twoWindowFrequencies(), at(3), zone))
    }

    @Test
    fun headwayPillIgnoresScheduleBasedRows() {
        val scheduleBased = listOf(
            com.intellitrip.domain.Frequency(
                tripKey = TripKey(feedId, "T1"),
                startTime = GtfsServiceTime.parse("06:00:00"),
                endTime = GtfsServiceTime.parse("09:00:00"),
                headwaySeconds = 600,
                exactTimes = 1,
            ),
        )
        assertEquals(0, DepartureBoard.headwayMinutes(scheduleBased, at(7, 30), zone))
    }

    @Test
    fun headwayPillSeesYesterdayWindowPastMidnight() {
        // A 22:00–25:00 window from yesterday's service day still
        // contains 00:30; without the +24h candidate it would fall
        // back to the first row instead.
        val late = listOf(
            com.intellitrip.domain.Frequency(
                tripKey = TripKey(feedId, "T1"),
                startTime = GtfsServiceTime.parse("22:00:00"),
                endTime = GtfsServiceTime.parse("25:00:00"),
                headwaySeconds = 900,
                exactTimes = null,
            ),
            com.intellitrip.domain.Frequency(
                tripKey = TripKey(feedId, "T1"),
                startTime = GtfsServiceTime.parse("06:00:00"),
                endTime = GtfsServiceTime.parse("09:00:00"),
                headwaySeconds = 600,
                exactTimes = null,
            ),
        )
        assertEquals(15, DepartureBoard.headwayMinutes(late, at(0, 30), zone))
    }
}