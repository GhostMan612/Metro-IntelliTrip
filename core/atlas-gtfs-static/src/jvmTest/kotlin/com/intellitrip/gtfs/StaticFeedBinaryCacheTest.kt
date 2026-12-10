package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TransferType
import com.intellitrip.domain.TripKey
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StaticFeedBinaryCacheTest {
    @Test
    fun roundTripsMinimalFeed() {
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val feed = GtfsStaticParser.parse(
            feedId,
            GtfsFixtures.minimalFeed.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        val bytes = StaticFeedBinaryCache.write(feed)
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.stops, read.stops)
        assertEquals(feed.trips, read.trips)
        assertEquals(feed.routes, read.routes)
        assertEquals(feed.agencies, read.agencies)
        assertEquals(feed.shapes, read.shapes)
        assertEquals(feed.calendars, read.calendars)
    }

    @Test
    fun bikesAllowedSurvivesBinaryCacheRoundTrip() {
        // Audit M14 / Plan N: the binary cache is v3 because Trip gained
        // bikes_allowed; a parsed value must survive write -> read, or a
        // cold start would silently lose the bike-permission data.
        // (Plan L bumped the cache to v4 for Stop.wheelchairBoarding;
        // the version assertions below track the current version.)
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["trips.txt"] = "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id,bikes_allowed\n" +
                "901,S1,1001,Northbound,0,SH1,2\n"
        }
        val feed = GtfsStaticParser.parse(
            feedId,
            files.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals(2, feed.trips.single().bikesAllowed)
        val bytes = StaticFeedBinaryCache.write(feed)
        assertEquals(6, StaticFeedBinaryCache.VERSION)
        assertEquals(6, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.trips, read.trips)
    }

    @Test
    fun wheelchairBoardingSurvivesBinaryCacheRoundTrip() {
        // Audit M12 / Plan L: the binary cache is v4 because Stop gained
        // wheelchair_boarding; a parsed value must survive write -> read,
        // or a cold start would silently lose the stop-access data the
        // step-free planner and the board badge depend on.
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon,wheelchair_boarding\n" +
                "34,Chicago Ave,44.97,-93.26,1\n" +
                "39,17th St,44.96,-93.27,2\n"
        }
        val feed = GtfsStaticParser.parse(
            feedId,
            files.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals(1, feed.stopsByKey[StopKey(feedId, "34")]?.wheelchairBoarding)
        assertEquals(2, feed.stopsByKey[StopKey(feedId, "39")]?.wheelchairBoarding)
        val bytes = StaticFeedBinaryCache.write(feed)
        assertEquals(6, StaticFeedBinaryCache.VERSION)
        assertEquals(6, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.stops, read.stops)
    }

    @Test
    fun platformCodeSurvivesBinaryCacheRoundTrip() {
        // REA pass 2 itinerary leg timeline: the binary cache is v6
        // because Stop gained platform_code; a parsed value must survive
        // write -> read, or a cold start would silently lose the
        // platform the timeline shows for the boarding stop.
        // (The version assertions above track the current version.)
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["stops.txt"] = "stop_id,stop_name,stop_lat,stop_lon,platform_code\n" +
                "34,Chicago Ave,44.97,-93.26,A\n" +
                "39,17th St,44.96,-93.27,\n"
        }
        val feed = GtfsStaticParser.parse(
            feedId,
            files.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals("A", feed.stopsByKey[StopKey(feedId, "34")]?.platformCode)
        assertEquals(null, feed.stopsByKey[StopKey(feedId, "39")]?.platformCode)
        val bytes = StaticFeedBinaryCache.write(feed)
        assertEquals(6, StaticFeedBinaryCache.VERSION)
        assertEquals(6, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.stops, read.stops)
    }

    @Test
    fun pathwaysAndLevelsSurviveBinaryCacheRoundTrip() {
        // Audit M12 / Plan L UI half: the binary cache is v5 because
        // the feed gained pathways.txt/levels.txt; parsed values must
        // survive write -> read, or a cold start would silently lose
        // the station data the step-free transfer gate depends on.
        // (The version assertions above track the current version.)
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["pathways.txt"] = "pathway_id,from_stop_id,to_stop_id,pathway_mode,is_bidirectional,traversal_time,stair_count\n" +
                "PW1,34,39,2,1,60,12\n" +
                "PW2,39,34,5,0,45,\n"
            this["levels.txt"] = "level_id,level_index,level_name\n" +
                "L0,0,Street\n"
        }
        val feed = GtfsStaticParser.parse(
            feedId,
            files.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals(2, feed.pathways.size)
        val bytes = StaticFeedBinaryCache.write(feed)
        assertEquals(6, StaticFeedBinaryCache.VERSION)
        assertEquals(6, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.pathways, read.pathways)
        assertEquals(feed.levels, read.levels)
        assertTrue(read.pathways.first { it.pathwayId == "PW1" }.isStepFree == false)
        assertTrue(read.pathways.first { it.pathwayId == "PW2" }.isStepFree)
        // The minimal feed ships neither file: the round trip reads
        // back empty lists, not a failure.
        val minimal = GtfsStaticParser.parse(
            feedId,
            GtfsFixtures.minimalFeed.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        val minimalRead = StaticFeedBinaryCache.read(StaticFeedBinaryCache.write(minimal))
        assertNotNull(minimalRead)
        assertTrue(minimalRead.pathways.isEmpty())
        assertTrue(minimalRead.levels.isEmpty())
    }

    @Test
    fun staySeatedTransferTripIdsSurviveBinaryCacheRoundTrip() {
        // REA pass 2: the binary cache is v6 because Transfer gained
        // from/to trip ids; a parsed stay-seated row must survive
        // write -> read, or a cold start would silently lose the trip
        // pair that makes the row a stay-seated edge instead of a
        // walk transfer. (The version assertions above track the
        // current version.)
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val files = GtfsFixtures.minimalFeed.toMutableMap().apply {
            this["trips.txt"] = "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n" +
                "901,S1,1001,Northbound,0,SH1\n" +
                "901,S1,1002,Southbound,1,SH1\n"
            this["transfers.txt"] = "from_stop_id,to_stop_id,transfer_type,from_trip_id,to_trip_id\n" +
                "34,39,4,1001,1002\n" +
                "34,39,5,1001,1002\n" +
                "34,39,0,,\n"
        }
        val feed = GtfsStaticParser.parse(
            feedId,
            files.mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals(3, feed.transfers.size)
        val bytes = StaticFeedBinaryCache.write(feed)
        assertEquals(6, StaticFeedBinaryCache.VERSION)
        assertEquals(6, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.transfers, read.transfers)
        val staySeated = read.transfers.first { it.type == TransferType.STAY_SEATED }
        assertEquals(TripKey(feedId, "1001"), staySeated.fromTripKey)
        assertEquals(TripKey(feedId, "1002"), staySeated.toTripKey)
        assertEquals(TransferType.STAY_SEATED_NOT_ALLOWED, read.transfers.first { it.type == TransferType.STAY_SEATED_NOT_ALLOWED }.type)
    }

    @Test
    fun corruptCacheReadsAsNull() {
        assertNotNull(StaticFeedBinaryCache.read(StaticFeedBinaryCache.write(
            GtfsStaticParser.parse(
                FeedId("metro-transit-regional"),
                GtfsFixtures.minimalFeed.mapValues { it.value.toByteArray() }.toMutableMap(),
                FeedMetadata(FeedId("metro-transit-regional"), null, null, null, "1", "hash", Instant.DISTANT_PAST, null, null, null),
            ),
        )))
        assertEquals(null, StaticFeedBinaryCache.read(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun includeShapesFalseSkipsShapesWhilePreservingRoutingTables() {
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(feedId, null, null, null, "1", "hash", Clock.System.now(), null, null, null)
        val feedWithShape = GtfsStaticParser.parse(
            feedId,
            (GtfsFixtures.minimalFeed + mapOf(
                "shapes.txt" to "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\nSH1,44.97,-93.26,1\nSH1,44.98,-93.27,2\n",
            )).mapValues { it.value.toByteArray() }.toMutableMap(),
            metadata,
        )
        assertEquals(1, feedWithShape.shapes.size)
        val bytes = StaticFeedBinaryCache.write(feedWithShape)
        assertEquals(StaticFeedBinaryCache.VERSION, StaticFeedBinaryCache.versionOf(bytes))

        val withoutShapes = StaticFeedBinaryCache.read(bytes, includeShapes = false)
        assertNotNull(withoutShapes)
        assertEquals(emptyList(), withoutShapes.shapes)
        assertEquals(feedWithShape.stops, withoutShapes.stops)
        assertEquals(feedWithShape.trips, withoutShapes.trips)
        assertEquals(feedWithShape.routes, withoutShapes.routes)
        assertEquals(feedWithShape.calendars, withoutShapes.calendars)
        assertEquals(feedWithShape.transfers, withoutShapes.transfers)
    }
}
