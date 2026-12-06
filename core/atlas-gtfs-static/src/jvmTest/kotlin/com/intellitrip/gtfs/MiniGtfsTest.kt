package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.ServiceCalendar
import com.intellitrip.domain.ServiceExceptionType
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.TripKey
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Offline suite for the committed synthetic `mini_gtfs.zip` fixture
 * (`src/jvmTest/resources/mini_gtfs.zip`, audit M20 / Plan S).
 *
 * Loads the fixture from the JVM test classpath and parses it through
 * [GtfsStaticParser.parseFromZip] — the production ZIP path, including
 * DEFLATE inflation. No network, no `intellitrip.gtfs.fixture` property,
 * no live feed: this suite must pass with network disabled and must keep
 * gating CI when the live-feed fetch fails (see the Plan S spec for the
 * `RealFeed*` fallback and the `gtfs-validator` CI step, which are not
 * part of this change).
 *
 * Fixture shape: 20 stops, 2 routes (901 "A" Blue Line, 5 "Chicago Ave"
 * bus), 5 trips — including overnight trip 1001 (23:45 -> 25:15) and
 * frequency trip 1003 (06:00-09:00, 900 s headway) — weekday service S1,
 * Saturday service S2, added-only service S3 on the 2026 DST transition
 * Sundays, and a REMOVED holiday override for S1 on 2026-07-03.
 */
class MiniGtfsTest {

    private val feedId = FeedId("metro-transit-regional")

    private fun loadFixture(): StaticFeed {
        val bytes = requireNotNull(
            MiniGtfsTest::class.java.getResourceAsStream("/mini_gtfs.zip")?.readBytes(),
        ) { "mini_gtfs.zip missing from the JVM test classpath (src/jvmTest/resources/)" }
        assertTrue(GtfsArchive.isZip(bytes), "mini_gtfs.zip is not a ZIP archive")
        val metadata = FeedMetadata(feedId, null, null, null, "mini-1", null, Clock.System.now(), null, null, null)
        return GtfsStaticParser.parseFromZip(feedId, bytes, metadata, null)
    }

    @Test
    fun parsesSyntheticFixture() {
        val feed = loadFixture()
        assertEquals(feedId, feed.feedId)
        assertEquals(1, feed.agencies.size)
        assertEquals(2, feed.routes.size)
        assertEquals(20, feed.stops.size)
        assertEquals(5, feed.trips.size)
        assertEquals(50, feed.stopTimes.size)
        assertEquals(2, feed.calendars.size)
        assertEquals(3, feed.calendarDates.size)
        assertEquals(2, feed.shapes.size)
        assertEquals(1, feed.frequencies.size)
        assertEquals(2, feed.transfers.size)
        assertEquals(feedId, feed.routes.first().key.feedId)
        assertEquals(feedId, feed.stops.first().key.feedId)
    }

    @Test
    fun routesCoverBothModes() {
        val feed = loadFixture()
        val byShortName = feed.routes.associateBy { it.shortName }
        assertEquals(0, byShortName["A"]?.routeType, "Blue Line must be light rail (route_type 0)")
        assertEquals(3, byShortName["5"]?.routeType, "Chicago Ave must be a bus (route_type 3)")
    }

    @Test
    fun overnightTripPreservesTimesBeyondMidnight() {
        val feed = loadFixture()
        val times = feed.stopTimesByTrip[TripKey(feedId, "1001")]!!
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), times.map { it.stopSequence })
        assertEquals(GtfsServiceTime.ofSeconds(23 * 3600 + 45 * 60), times.first().arrivalTime)
        assertEquals(GtfsServiceTime.ofSeconds(25 * 3600 + 15 * 60), times.last().arrivalTime)
        assertEquals(25, times.last().arrivalTime!!.hours, "25:15 must survive, never wrap at midnight")
    }

    @Test
    fun middayTripRunsWithinTheServiceDay() {
        val feed = loadFixture()
        val times = feed.stopTimesByTrip[TripKey(feedId, "1002")]!!
        assertEquals(GtfsServiceTime.ofSeconds(12 * 3600), times.first().arrivalTime)
        assertEquals(GtfsServiceTime.ofSeconds(12 * 3600 + 45 * 60), times.last().arrivalTime)
    }

    @Test
    fun frequenciesAreParsed() {
        val feed = loadFixture()
        assertEquals(1, feed.frequencies.size)
        val frequency = feed.frequencies.single()
        assertEquals(TripKey(feedId, "1003"), frequency.tripKey)
        assertEquals(GtfsServiceTime.ofSeconds(6 * 3600), frequency.startTime)
        assertEquals(GtfsServiceTime.ofSeconds(9 * 3600), frequency.endTime)
        assertEquals(900, frequency.headwaySeconds)
        assertEquals(0, frequency.exactTimes)
    }

    @Test
    fun transfersLinkTheSharedHub() {
        val feed = loadFixture()
        val byPair = feed.transfers.associateBy { it.fromStopKey to it.toStopKey }
        val railToBus = byPair[StopKey(feedId, "105") to StopKey(feedId, "205")]
        assertNotNull(railToBus, "expected a transfer from Blue stop 105 to bus bay 205")
        assertEquals(TransferType.TRANSFER, railToBus.type)
        assertEquals(120, railToBus.minTransferSeconds)
        val busToRail = byPair[StopKey(feedId, "205") to StopKey(feedId, "105")]
        assertNotNull(busToRail, "expected the reverse transfer from bus bay 205 to Blue stop 105")
        assertEquals(TransferType.RECOMMENDED, busToRail.type)
        assertEquals(120, busToRail.minTransferSeconds)
    }

    @Test
    fun holidayOverrideRemovesWeekdayService() {
        val feed = loadFixture()
        val calendar = ServiceCalendar(feed.calendars, feed.calendarDates)
        // 2026-07-03 is a Friday (normally S1-active) removed for Independence Day.
        assertEquals(false, calendar.isActive(ServiceKey(feedId, "S1"), LocalDate(2026, 7, 3)))
        // The following Monday runs normally.
        assertEquals(true, calendar.isActive(ServiceKey(feedId, "S1"), LocalDate(2026, 7, 6)))
        // The removal is S1-only: Saturday service still runs on 2026-07-04.
        assertEquals(true, calendar.isActive(ServiceKey(feedId, "S2"), LocalDate(2026, 7, 4)))
        // The exception row itself is parsed, not just its effect.
        val removed = feed.calendarDates.single { it.serviceKey == ServiceKey(feedId, "S1") }
        assertEquals(LocalDate(2026, 7, 3), removed.date)
        assertEquals(ServiceExceptionType.REMOVED, removed.exceptionType)
    }

    @Test
    fun addedOnlyServiceRunsOnDstTransitionSundays() {
        val feed = loadFixture()
        val calendar = ServiceCalendar(feed.calendars, feed.calendarDates)
        // S3 has no calendar.txt row: it runs only where calendar_dates ADDS it —
        // the 2026 DST spring-forward (2026-03-08) and fall-back (2026-11-01) Sundays.
        assertEquals(true, calendar.isActive(ServiceKey(feedId, "S3"), LocalDate(2026, 3, 8)))
        assertEquals(true, calendar.isActive(ServiceKey(feedId, "S3"), LocalDate(2026, 11, 1)))
        // An ordinary Sunday has no ADDED exception, so S3 does not run.
        assertEquals(false, calendar.isActive(ServiceKey(feedId, "S3"), LocalDate(2026, 3, 15)))
        val added = feed.calendarDates.filter { it.serviceKey == ServiceKey(feedId, "S3") }
        assertEquals(2, added.size)
        assertTrue(added.all { it.exceptionType == ServiceExceptionType.ADDED })
    }

    @Test
    fun shapesFollowStopOrder() {
        val feed = loadFixture()
        val blue = feed.shapes.single { it.key.shapeId == "SH1" }
        val bus = feed.shapes.single { it.key.shapeId == "SH2" }
        assertEquals(10, blue.points.size)
        assertEquals(10, bus.points.size)
        assertEquals(44.98, blue.points.first().lat, 1e-9)
        assertEquals(44.935, blue.points.last().lat, 1e-9)
    }
}
