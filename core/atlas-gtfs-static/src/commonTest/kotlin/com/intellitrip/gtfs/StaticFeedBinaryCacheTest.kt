package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.StopKey
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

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
        assertEquals(4, StaticFeedBinaryCache.VERSION)
        assertEquals(4, StaticFeedBinaryCache.versionOf(bytes))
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
        assertEquals(4, StaticFeedBinaryCache.VERSION)
        assertEquals(4, StaticFeedBinaryCache.versionOf(bytes))
        val read = StaticFeedBinaryCache.read(bytes)
        assertNotNull(read)
        assertEquals(feed.stops, read.stops)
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
