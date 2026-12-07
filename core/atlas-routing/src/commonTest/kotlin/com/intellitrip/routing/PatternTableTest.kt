// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ServiceKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTime
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Phase A contract tests for [PatternTable]: deterministic grouping on a
 * synthetic feed shaped like `mini_gtfs.zip` (shared patterns, a short
 * pattern, a null-first-departure trip, a timeless trip).
 */
class PatternTableTest {

    private val feedId = FeedId("feed-test")
    private val serviceKey = ServiceKey(feedId, "SVC")
    private val routeA = RouteKey(feedId, "A")
    private val routeB = RouteKey(feedId, "B")

    private fun trip(id: String, route: RouteKey) =
        Trip(TripKey(feedId, id), route, serviceKey, null, 0, null, null, null)

    private fun time(value: String?) = value?.let { GtfsServiceTime.parse(it) }

    private fun row(
        tripId: String,
        seq: Int,
        stopId: String,
        arrival: String? = null,
        departure: String? = null,
    ) = StopTime(
        tripKey = TripKey(feedId, tripId),
        stopKey = StopKey(feedId, stopId),
        stopSequence = seq,
        arrivalTime = time(arrival),
        departureTime = time(departure),
        pickupType = null,
        dropOffType = null,
        timepoint = null,
        shapeDistTraveled = null,
    )

    private fun fixture(): Pair<List<Trip>, List<StopTime>> {
        val trips = listOf(
            trip("T2", routeA),
            trip("T5", routeA),
            trip("T1", routeA),
            trip("T4", routeB),
            trip("T3", routeA),
            trip("T6", routeB),
        )
        val times = listOf(
            // T1/T2/T5 share pattern A-full: S1,S2,S3 (T5 first row timeless).
            row("T1", 1, "S1", departure = "08:00:00"),
            row("T1", 2, "S2", arrival = "08:10:00"),
            row("T1", 3, "S3", arrival = "08:20:00"),
            row("T2", 1, "S1", departure = "08:30:00"),
            row("T2", 2, "S2", arrival = "08:40:00"),
            row("T2", 3, "S3", arrival = "08:50:00"),
            row("T5", 1, "S1"),
            row("T5", 2, "S2", arrival = "09:10:00"),
            row("T5", 3, "S3", arrival = "09:20:00"),
            // T3 is A-short: S1,S3.
            row("T3", 1, "S1", departure = "08:05:00"),
            row("T3", 2, "S3", arrival = "08:25:00"),
            // T4 is B-full: same stops, different route.
            row("T4", 1, "S1", departure = "08:15:00"),
            row("T4", 2, "S2", arrival = "08:25:00"),
            row("T4", 3, "S3", arrival = "08:35:00"),
            // T6 has no stop times: excluded from every pattern.
        )
        return trips to times
    }

    @Test
    fun groupsDeterministicallyByRouteAndStopSequence() {
        val (trips, times) = fixture()
        val table = PatternTable.build(trips, times)

        assertEquals(3, table.patterns.size)
        // Ids sorted by route then stop sequence: A-full, A-short, B-full.
        assertEquals(routeA, table.patterns[0].routeKey)
        assertEquals(listOf("S1", "S2", "S3"), table.patterns[0].stopKeys.map { it.stopId })
        assertEquals(listOf("S1", "S3"), table.patterns[1].stopKeys.map { it.stopId })
        assertEquals(routeB, table.patterns[2].routeKey)
        assertEquals(listOf("S1", "S2", "S3"), table.patterns[2].stopKeys.map { it.stopId })

        // Building again from shuffled input yields identical ids.
        val rebuilt = PatternTable.build(trips.reversed(), times.reversed())
        assertEquals(
            table.patterns.map { it.routeKey to it.stopKeys },
            rebuilt.patterns.map { it.routeKey to it.stopKeys },
        )
    }

    @Test
    fun tripsWithinPatternSortByFirstDepartureWithNullsLast() {
        val (trips, times) = fixture()
        val table = PatternTable.build(trips, times)

        assertEquals(
            listOf("T1", "T2", "T5"),
            table.tripKeysByPattern[0].map { it.tripId },
        )
        assertEquals(
            listOf("T3"),
            table.tripKeysByPattern[1].map { it.tripId },
        )
        assertEquals(2, table.patternIdByTrip[TripKey(feedId, "T4")])
        assertEquals(null, table.patternIdByTrip[TripKey(feedId, "T6")])
    }

    @Test
    fun csrArraysReconstructPatternsAndReverseIndexIsComplete() {
        val (trips, times) = fixture()
        val table = PatternTable.build(trips, times)

        assertEquals(listOf("S1", "S2", "S3"), table.stopDictionary.map { it.stopId })
        for (pattern in table.patterns) {
            val slice = table.patternStopOrdinals.copyOfRange(
                table.patternStopOffsets[pattern.patternId],
                table.patternStopOffsets[pattern.patternId + 1],
            )
            assertEquals(
                pattern.stopKeys.map { table.stopOrdinal(it) },
                slice.toList(),
                "pattern ${pattern.patternId} CSR slice must decode to its stops",
            )
        }

        // S1 is served by all three patterns, S2 by the two full ones, S3 by all.
        fun patternsServing(stopId: String): List<Int> {
            val ordinal = table.stopOrdinal(StopKey(feedId, stopId))
            return table.stopPatterns.copyOfRange(
                table.stopPatternOffsets[ordinal],
                table.stopPatternOffsets[ordinal + 1],
            ).toList()
        }
        assertEquals(listOf(0, 1, 2), patternsServing("S1"))
        assertEquals(listOf(0, 2), patternsServing("S2"))
        assertEquals(listOf(0, 1, 2), patternsServing("S3"))
        assertEquals(-1, table.stopOrdinal(StopKey(feedId, "S9")))
    }

    @Test
    fun noStopTimesAreLostForGroupedTrips() {
        val (trips, times) = fixture()
        val table = PatternTable.build(trips, times)

        val groupedTrips = table.tripKeysByPattern.flatten().toSet()
        val representedRows = table.patterns.sumOf { pattern ->
            pattern.stopKeys.size * table.tripKeysByPattern[pattern.patternId].size
        }
        val sourceRows = times.count { it.tripKey in groupedTrips }
        assertEquals(sourceRows, representedRows)
        assertTrue(groupedTrips.none { it.tripId == "T6" })
    }
}
