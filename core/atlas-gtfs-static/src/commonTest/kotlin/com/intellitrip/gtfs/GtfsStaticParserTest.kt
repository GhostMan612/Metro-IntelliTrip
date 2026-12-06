package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.ShapeKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GtfsStaticParserTest {

    private val feedId = FeedId("metro-transit-regional")
    private val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null)

    private fun parse(files: Map<String, String>) = GtfsStaticParser.parse(feedId, files, metadata)

    @Test
    fun parsesMinimalFeed() {
        val feed = parse(GtfsFixtures.minimalFeed)
        assertEquals(1, feed.agencies.size)
        assertEquals(1, feed.routes.size)
        assertEquals(2, feed.stops.size)
        assertEquals(1, feed.trips.size)
        assertEquals(2, feed.stopTimes.size)
    }

    @Test
    fun bikesAllowedIsParsedFromTripsTxt() {
        // Audit M14 / Plan N: GTFS bikes_allowed 1 = the vehicle can
        // carry at least one bicycle. The value must survive the parse
        // (and the binary cache) so a future bike mode can refuse trips
        // that ban bikes (2) instead of silently handing the rider walk
        // legs at 1.35 m/s.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["trips.txt"] = "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id,bikes_allowed\n" +
                "901,S1,1001,Northbound,0,SH1,1\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.trips.single().bikesAllowed)
    }

    @Test
    fun bikesAllowedAbsentIsUnknown() {
        // The minimal feed carries no bikes_allowed column: unknown, not
        // "no bikes" — a missing column must not become a ban.
        assertTrue(parse(GtfsFixtures.minimalFeed).trips.single().bikesAllowed == null)
    }

    @Test
    fun wheelchairBoardingIsParsedFromStopsTxt() {
        // Audit M12 / Plan L: GTFS wheelchair_boarding 1 = the stop
        // can be boarded by a wheelchair user, 2 = it cannot, 0 = no
        // information. The value must survive the parse so the
        // step-free planner can refuse the 2s.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon,wheelchair_boarding\n" +
                "34,Chicago Ave,44.97,-93.26,1\n" +
                "39,17th St,44.96,-93.27,2\n" +
                "40,Third St,44.95,-93.28,0\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.stopsByKey[StopKey(feedId, "34")]?.wheelchairBoarding)
        assertEquals(2, feed.stopsByKey[StopKey(feedId, "39")]?.wheelchairBoarding)
        assertEquals(0, feed.stopsByKey[StopKey(feedId, "40")]?.wheelchairBoarding)
    }

    @Test
    fun wheelchairBoardingAbsentIsUnknown() {
        // The minimal feed carries no wheelchair_boarding column:
        // unknown, not "accessible" and not "banned" — a missing
        // column must not become either.
        assertTrue(parse(GtfsFixtures.minimalFeed).stops.all { it.wheelchairBoarding == null })
    }

    @Test
    fun feedIdRemainsStableAcrossSnapshots() {
        val feed = parse(GtfsFixtures.minimalFeed)
        assertEquals(feedId, feed.routes.first().key.feedId)
        assertEquals(feedId, feed.stops.first().key.feedId)
    }

    @Test
    fun identicalIdsInDifferentFeedsDoNotCollide() {
        val a = parse(GtfsFixtures.minimalFeed)
        val b = GtfsStaticParser.parse(
            FeedId("other-feed"),
            GtfsFixtures.minimalFeed,
            FeedMetadata(FeedId("other-feed"), null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null),
        )
        assertTrue(a.stops.first().key != b.stops.first().key)
        assertTrue(a.routes.first().key != b.routes.first().key)
    }

    @Test
    fun sharedStopKeepsSingleIdentityWithinFeed() {
        val feed = parse(GtfsFixtures.minimalFeed)
        assertEquals(StopKey(feedId, "34"), feed.stopsByKey[StopKey(feedId, "34")]?.key)
        assertEquals(1, feed.stops.count { it.key == StopKey(feedId, "34") })
    }

    @Test
    fun stopTimesPreserveTimesBeyondMidnight() {
        val feed = parse(GtfsFixtures.minimalFeed)
        val times = feed.stopTimesByTrip[TripKey(feedId, "1001")]!!
        assertEquals(GtfsServiceTime.ofSeconds(85500), times[0].arrivalTime)
        assertEquals(GtfsServiceTime.ofSeconds(90600), times[1].arrivalTime)
        assertEquals(25, times[1].arrivalTime!!.hours)
    }

    @Test
    fun stopTimesAreOrderedByStopSequence() {
        val feed = parse(GtfsFixtures.minimalFeed)
        val times = feed.stopTimesByTrip[TripKey(feedId, "1001")]!!
        assertEquals(listOf(1, 2), times.map { it.stopSequence })
    }

    @Test
    fun shapesAreOrderedBySequence() {
        val feed = parse(GtfsFixtures.minimalFeed)
        val shape = feed.shapesByKey[ShapeKey(feedId, "SH1")]
        assertNotNull(shape)
        assertEquals(44.96, shape.points.first().lat)
    }

    @Test
    fun optionalFilesMayBeAbsent() {
        val files = GtfsFixtures.minimalFeed.filterKeys {
            it !in setOf("shapes.txt", "calendar.txt", "calendar_dates.txt", "feed_info.txt", "frequencies.txt", "transfers.txt")
        }
        val feed = parse(files)
        assertTrue(feed.shapes.isEmpty())
        assertTrue(feed.calendars.isEmpty())
        assertTrue(feed.transfers.isEmpty())
    }

    @Test
    fun frequenciesPreserveExactTimes() {
        // `exact_times` decides the semantics downstream: 1 means the trip
        // runs at its published stop times, 0 means it repeats at the
        // headway. Both values — and the absent column — must survive the
        // parse so the planner and board can tell them apart.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["frequencies.txt"] = "trip_id,start_time,end_time,headway_secs,exact_times\n" +
                "1001,08:00:00,09:00:00,600,1\n" +
                "1001,10:00:00,11:00:00,900,0\n"
        }
        val feed = parse(files)
        assertEquals(2, feed.frequencies.size)
        val exact = feed.frequencies.first { it.headwaySeconds == 600 }
        val inexact = feed.frequencies.first { it.headwaySeconds == 900 }
        assertEquals(1, exact.exactTimes)
        assertTrue(exact.isScheduleBased)
        assertEquals(0, inexact.exactTimes)
        assertTrue(!inexact.isScheduleBased)
    }

    @Test
    fun frequenciesWithoutExactTimesAreFrequencyBased() {
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["frequencies.txt"] = "trip_id,start_time,end_time,headway_secs\n" +
                "1001,08:00:00,09:00:00,600\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.frequencies.size)
        assertEquals(null, feed.frequencies.single().exactTimes)
        assertTrue(!feed.frequencies.single().isScheduleBased)
    }

    @Test
    fun calendarDatesAreParsed() {
        val feed = parse(GtfsFixtures.minimalFeed)
        assertEquals(1, feed.calendarDates.size)
    }

    @Test
    fun missingRequiredFileIsRejected() {
        val files = GtfsFixtures.minimalFeed.filterKeys { it != "routes.txt" }
        assertFailsWith<GtfsValidationException> { parse(files) }
    }

    @Test
    fun unknownStopReferenceIsRejected() {
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n1001,10:00:00,10:00:00,NOPE,1\n"
        }
        assertFailsWith<GtfsValidationException> { parse(files) }
    }

    @Test
    fun invalidServiceTimeIsRejected() {
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n1001,99:99:99,99:99:99,34,1\n"
        }
        assertFailsWith<IllegalArgumentException> { parse(files) }
    }

    @Test
    fun parsesZipPayload() {
        // zipOf builds a stored-only ZIP so the common ZIP decode path runs
        // the same way it does on wasmJs.
        val zip = GtfsFixtures.zipOf(GtfsFixtures.minimalFeed)
        val feed = GtfsStaticParser.parseFromZip(feedId, zip, metadata, null)
        assertEquals(1, feed.agencies.size)
        assertEquals(1, feed.routes.size)
        assertEquals(2, feed.stops.size)
        assertEquals(1, feed.trips.size)
        assertEquals(2, feed.stopTimes.size)
        assertEquals(listOf(1, 2), feed.stopTimes.map { it.stopSequence })
    }

    @Test
    fun bomOnEveryTableParsesIdenticallyToPlainFeed() {
        val plain = parse(GtfsFixtures.minimalFeed)
        val bomParsed = parse(GtfsFixtures.bomFeed)
        assertEquals(plain.agencies, bomParsed.agencies)
        assertEquals(plain.routes, bomParsed.routes)
        assertEquals(plain.stops, bomParsed.stops)
        assertEquals(plain.trips, bomParsed.trips)
        assertEquals(plain.stopTimes, bomParsed.stopTimes)
        assertEquals(plain.calendars, bomParsed.calendars)
        assertEquals(plain.calendarDates, bomParsed.calendarDates)
        assertEquals(plain.shapes, bomParsed.shapes)
        // Same feed through the ZIP path, where the BOM arrives as raw bytes.
        val bomZipped = GtfsStaticParser.parseFromZip(feedId, GtfsFixtures.zipOf(GtfsFixtures.bomFeed), metadata, null)
        assertEquals(plain.agencies, bomZipped.agencies)
        assertEquals(plain.routes, bomZipped.routes)
        assertEquals(plain.stops, bomZipped.stops)
        assertEquals(plain.trips, bomZipped.trips)
        assertEquals(plain.stopTimes, bomZipped.stopTimes)
        assertEquals(plain.calendars, bomZipped.calendars)
        assertEquals(plain.calendarDates, bomZipped.calendarDates)
        assertEquals(plain.shapes, bomZipped.shapes)
    }

    @Test
    fun csvParseKeepsNonAsciiAndStripsBom() {
        val table = GtfsCsv.parse("\uFEFFstop_id,stop_name\n34,Café — Nicollet\n")
        assertEquals(listOf("stop_id", "stop_name"), table.header)
        assertEquals("Café — Nicollet", table.rows.single()["stop_name"])
    }

    @Test
    fun nonAsciiStopNameRoundTripsThroughParseAndBinaryCache() {
        val feed = parse(GtfsFixtures.nonAsciiFeed)
        val stop = feed.stopsByKey[StopKey(feedId, "34")]
        assertNotNull(stop)
        assertEquals("Café — Nicollet", stop.name)
        val expectedBytes = "Café — Nicollet".encodeToByteArray()
        assertTrue(expectedBytes.contentEquals(stop.name.encodeToByteArray()))
        val read = StaticFeedBinaryCache.read(StaticFeedBinaryCache.write(feed))
        assertNotNull(read)
        val reread = read.stopsByKey[StopKey(feedId, "34")]
        assertNotNull(reread)
        assertEquals("Café — Nicollet", reread.name)
        assertTrue(expectedBytes.contentEquals(reread.name.encodeToByteArray()))
    }

    @Test
    fun invalidUtf8FailsClosed() {
        val files = GtfsFixtures.minimalFeed.mapValues { it.value.encodeToByteArray() }.toMutableMap()
        files["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon\n34,Caf".encodeToByteArray() +
            byteArrayOf(0xFF.toByte()) +
            ",44.97,-93.26\n39,17th St,44.96,-93.27\n".encodeToByteArray()
        val error = assertFailsWith<IllegalArgumentException> {
            GtfsStaticParser.parse(feedId, files, metadata)
        }
        assertTrue(error.message!!.contains("UTF-8"), "expected a UTF-8 error, got: ${error.message}")
    }
}