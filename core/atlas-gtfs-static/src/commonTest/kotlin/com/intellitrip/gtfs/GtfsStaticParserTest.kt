package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.ServiceExceptionType
import com.intellitrip.domain.ShapeKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TransferType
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
    fun platformCodeIsParsedFromStopsTxt() {
        // REA pass 2 itinerary leg timeline (Digitransit B3/B6): GTFS
        // platform_code names the platform/bay/track a stop sits on.
        // The live feed publishes bay letters (e.g. "A") at transit
        // centers and nothing at most stops; the value must survive
        // the parse so the timeline can show it.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon,platform_code\n" +
                "34,Chicago Ave,44.97,-93.26,A\n" +
                "39,17th St,44.96,-93.27,\n"
        }
        val feed = parse(files)
        assertEquals("A", feed.stopsByKey[StopKey(feedId, "34")]?.platformCode)
        assertEquals(null, feed.stopsByKey[StopKey(feedId, "39")]?.platformCode)
    }

    @Test
    fun platformCodeAbsentIsUnknown() {
        // The minimal feed carries no platform_code column: unknown,
        // not an invented platform — a missing column must not become
        // a platform the timeline shows.
        assertTrue(parse(GtfsFixtures.minimalFeed).stops.all { it.platformCode == null })
    }

    @Test
    fun wheelchairBoardingAbsentIsUnknown() {
        // The minimal feed carries no wheelchair_boarding column:
        // unknown, not "accessible" and not "banned" — a missing
        // column must not become either.
        assertTrue(parse(GtfsFixtures.minimalFeed).stops.all { it.wheelchairBoarding == null })
    }

    @Test
    fun pathwaysAndLevelsAreParsedFromOptionalFiles() {
        // Audit M12 / Plan L UI half: pathways.txt links stops inside
        // a station; levels.txt names the floors. Both files are
        // optional, and the pathway mode is the spec's step-free
        // signal (2 stairs, 4 escalator) — there is no
        // wheelchair_accessible column on pathways.txt in GTFS.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["pathways.txt"] = "pathway_id,from_stop_id,to_stop_id,pathway_mode,is_bidirectional,length,traversal_time,stair_count,max_slope,min_width,wheelchair_accessible\n" +
                "PW1,34,39,2,1,50,60,12,0.1,1.2,\n" +
                "PW2,39,34,5,0,40,45,,,,1\n"
            this["levels.txt"] = "level_id,level_index,level_name\n" +
                "L0,0,Street\n" +
                "L1,1,Mezzanine\n" +
                "LB,-1,Lower\n"
        }
        val feed = parse(files)
        assertEquals(2, feed.pathways.size)
        val stairs = feed.pathways.first { it.pathwayId == "PW1" }
        assertEquals(StopKey(feedId, "34"), stairs.fromStopKey)
        assertEquals(StopKey(feedId, "39"), stairs.toStopKey)
        assertEquals(2, stairs.mode)
        assertTrue(stairs.isBidirectional)
        assertEquals(60, stairs.traversalTimeSeconds)
        assertEquals(12, stairs.stairCount)
        assertEquals(0.1, stairs.maxSlope)
        assertEquals(1.2, stairs.minWidth)
        assertTrue(!stairs.isStepFree)
        val lift = feed.pathways.first { it.pathwayId == "PW2" }
        assertEquals(5, lift.mode)
        assertTrue(!lift.isBidirectional)
        assertEquals(1, lift.wheelchairAccessible)
        assertTrue(lift.isStepFree)
        assertEquals(3, feed.levels.size)
        assertEquals(0.0, feed.levels.first { it.levelId == "L0" }.index)
        assertEquals("Mezzanine", feed.levels.first { it.levelId == "L1" }.name)
        assertEquals(-1.0, feed.levels.first { it.levelId == "LB" }.index)
    }

    @Test
    fun pathwaysWithoutModeAreStepFreeByUnknownNotBanned() {
        // A pathway that publishes no mode and no stair count carries
        // no explicit ban: unknown is not a ban, the same rule as
        // stops and trips. A producer-supplied wheelchair_accessible
        // column of 2 is honored as a ban even when the mode is fine.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["pathways.txt"] = "pathway_id,from_stop_id,to_stop_id,pathway_mode,is_bidirectional,wheelchair_accessible\n" +
                "PW1,34,39,,1,\n" +
                "PW2,34,39,1,1,2\n"
        }
        val feed = parse(files)
        assertTrue(feed.pathways.first { it.pathwayId == "PW1" }.isStepFree)
        assertTrue(!feed.pathways.first { it.pathwayId == "PW2" }.isStepFree)
    }

    @Test
    fun pathwaysAndLevelsAbsentAreEmpty() {
        // The minimal feed ships neither file: no pathways, no levels,
        // and no failure — both files are optional.
        val feed = parse(GtfsFixtures.minimalFeed)
        assertTrue(feed.pathways.isEmpty())
        assertTrue(feed.levels.isEmpty())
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
    fun transferTypesFourAndFiveKeepStaySeatedIdentityAndTripIds() {
        // REA pass 2 (OTP transfers types 4/5, IDEAS-ONLY): type 4 is
        // stay-seated and type 5 is its veto — both are trip-to-trip
        // rows, and collapsing them into RECOMMENDED/TIMED planned a
        // stay-seated continuation as a walk transfer and a veto as a
        // timed connection. The type identity and the trip pair must
        // survive the parse. Types 0–3 are unchanged by this fix, and
        // a type 0–3 row that names trips keeps them too.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["trips.txt"] = "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n" +
                "901,S1,1001,Northbound,0,SH1\n" +
                "901,S1,1002,Southbound,1,SH1\n"
            this["transfers.txt"] = "from_stop_id,to_stop_id,transfer_type,from_trip_id,to_trip_id,min_transfer_time\n" +
                "34,39,4,1001,1002,\n" +
                "34,39,5,1001,1002,\n" +
                "34,39,0,,,\n" +
                "34,39,1,,,120\n" +
                "34,39,2,1001,1002,300\n" +
                "34,39,3,,,\n"
        }
        val feed = parse(files)
        assertEquals(6, feed.transfers.size)
        val staySeated = feed.transfers.first { it.type == TransferType.STAY_SEATED }
        assertEquals(TripKey(feedId, "1001"), staySeated.fromTripKey)
        assertEquals(TripKey(feedId, "1002"), staySeated.toTripKey)
        assertEquals(null, staySeated.minTransferSeconds)
        val veto = feed.transfers.first { it.type == TransferType.STAY_SEATED_NOT_ALLOWED }
        assertEquals(TripKey(feedId, "1001"), veto.fromTripKey)
        assertEquals(TripKey(feedId, "1002"), veto.toTripKey)
        val recommended = feed.transfers.first { it.type == TransferType.RECOMMENDED }
        assertEquals(null, recommended.fromTripKey)
        assertEquals(null, recommended.toTripKey)
        val timed = feed.transfers.first { it.type == TransferType.TIMED }
        assertEquals(120, timed.minTransferSeconds)
        assertEquals(null, timed.fromTripKey)
        val minTime = feed.transfers.first { it.type == TransferType.TRANSFER }
        assertEquals(300, minTime.minTransferSeconds)
        assertEquals(TripKey(feedId, "1001"), minTime.fromTripKey)
        assertEquals(TripKey(feedId, "1002"), minTime.toTripKey)
        val notAllowed = feed.transfers.first { it.type == TransferType.NO_TRANSFER }
        assertEquals(null, notAllowed.fromTripKey)
        assertEquals(null, notAllowed.toTripKey)
    }

    @Test
    fun staySeatedTransferWithoutBothTripIdsIsDropped() {
        // OTP's TransferMapper rejects a type-4 row missing either
        // trip id as an invalid transfer; the same applies to the
        // type-5 veto. A type-2 row without trip ids is a plain
        // stop-to-stop minimum time and is kept.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["transfers.txt"] = "from_stop_id,to_stop_id,transfer_type,from_trip_id,to_trip_id\n" +
                "34,39,4,1001,\n" +
                "34,39,4,,1002\n" +
                "34,39,5,1001,\n" +
                "34,39,2,,\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.transfers.size)
        assertEquals(TransferType.TRANSFER, feed.transfers.single().type)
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
    fun invalidExceptionTypeIsRejected() {
        // Audit T1-m4: exception_type 3 (and 0) used to silently become
        // ADDED. Only 1 (ADDED) and 2 (REMOVED) exist — anything else
        // fails the parse.
        for (bad in listOf("0", "3", "9")) {
            val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
                this["calendar_dates.txt"] = "service_id,date,exception_type\nS1,20260704,$bad\n"
            }
            assertFailsWith<GtfsValidationException> { parse(files) }
        }
    }

    @Test
    fun addedExceptionTypeOneIsAccepted() {
        // The 1 side of the {1, 2} rule still parses as ADDED.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["calendar_dates.txt"] = "service_id,date,exception_type\nS1,20260704,1\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.calendarDates.size)
        assertEquals(ServiceExceptionType.ADDED, feed.calendarDates.single().exceptionType)
    }

    @Test
    fun shortDateIsRejectedAsValidationError() {
        // Audit T1-m7: a short `yyyyMMdd` value must fail as a validation
        // error, not as a StringIndexOutOfBoundsException from substring.
        val shortCalendar = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["calendar.txt"] = "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n" +
                "S1,1,1,1,1,1,0,0,202601,20261231\n"
        }
        val calendarError = assertFailsWith<GtfsValidationException> { parse(shortCalendar) }
        assertTrue(calendarError.message!!.contains("202601"))
        val shortExceptionDate = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["calendar_dates.txt"] = "service_id,date,exception_type\nS1,2026070,2\n"
        }
        assertFailsWith<GtfsValidationException> { parse(shortExceptionDate) }
    }

    @Test
    fun missingAgencyCalendarAndCalendarDatesNamesAllThree() {
        // Audit T1-m7: the fallback used to report "agency.txt" when a
        // *different* file was missing — here none of the three
        // agency-like files is present, and the message must name all
        // three instead of blaming agency.txt alone.
        val files = GtfsFixtures.minimalFeed.filterKeys {
            it !in setOf("agency.txt", "calendar.txt", "calendar_dates.txt")
        }
        val error = assertFailsWith<GtfsValidationException> { parse(files) }
        assertTrue(error.message!!.contains("agency.txt"), "got: ${error.message}")
        assertTrue(error.message!!.contains("calendar.txt"), "got: ${error.message}")
        assertTrue(error.message!!.contains("calendar_dates.txt"), "got: ${error.message}")
        // Same message on the ZIP path.
        val zipError = assertFailsWith<GtfsValidationException> {
            GtfsStaticParser.parseFromZip(feedId, GtfsFixtures.zipOf(files), metadata, null)
        }
        assertTrue(zipError.message!!.contains("calendar_dates.txt"), "got: ${zipError.message}")
    }

    @Test
    fun unknownTransferTypeIsRejected() {
        // Audit T3-m2 remainder: an unknown transfer_type used to
        // silently default to RECOMMENDED. Fail closed with a validation
        // error; an absent column still means RECOMMENDED (next test).
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["transfers.txt"] = "from_stop_id,to_stop_id,transfer_type\n34,39,9\n"
        }
        assertFailsWith<GtfsValidationException> { parse(files) }
    }

    @Test
    fun absentTransferTypeDefaultsToRecommended() {
        // The GTFS default: a row with no transfer_type column is
        // RECOMMENDED, not a rejection.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["transfers.txt"] = "from_stop_id,to_stop_id\n34,39\n"
        }
        val feed = parse(files)
        assertEquals(1, feed.transfers.size)
        assertEquals(TransferType.RECOMMENDED, feed.transfers.single().type)
    }

    @Test
    fun duplicateStopSequenceIsRejected() {
        // Audit T1-m7: two stop_times rows for one trip with the same
        // stop_sequence used to parse silently, corrupting the
        // sequence-first joins downstream (audit M6). Fail closed.
        // The live feed carries no duplicates (verified 8 Dec 2026:
        // 0 in 1,035,864 rows), so this rejects malformed feeds only.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n" +
                "1001,23:45:00,23:50:00,34,1\n" +
                "1001,23:55:00,23:56:00,39,1\n"
        }
        val error = assertFailsWith<GtfsValidationException> { parse(files) }
        assertTrue(error.message!!.contains("1001"), "got: ${error.message}")
    }

    @Test
    fun hugeHourServiceTimeIsRejectedAsMalformedTime() {
        // Audit T1-m7: a 10-digit hour passed the digit check and then
        // `toInt()` threw NumberFormatException. It must fail as a
        // malformed-time error instead — never as a NumberFormatException.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n" +
                "1001,9999999999:00:00,9999999999:00:00,34,1\n"
        }
        val error = assertFailsWith<IllegalArgumentException> { parse(files) }
        assertTrue(
            error.message!!.contains("Malformed GTFS hour"),
            "expected a malformed-hour error, got: ${error.message}",
        )
    }

    @Test
    fun hourBeyondMaxServiceTimeIsRejected() {
        // A parseable but out-of-range hour (100000h > 99:59:59 max)
        // must fail the range check, not wrap around it by Int overflow.
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stop_times.txt"] = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n" +
                "1001,100000:00:00,100000:00:00,34,1\n"
        }
        val error = assertFailsWith<IllegalArgumentException> { parse(files) }
        assertTrue(error.message!!.contains("out of valid range"), "got: ${error.message}")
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