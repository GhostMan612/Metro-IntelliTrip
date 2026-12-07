package com.intellitrip.domain

import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plan E Stage B interpolation contract tests: tier selection, overnight
 * service-day math, and the fail-closed boundaries.
 */
class StopTimeInterpolationTest {

    private val feedId = FeedId("feed-test")
    private val tripKey = TripKey(feedId, "T1")

    private fun row(
        seq: Int,
        arrival: String? = null,
        departure: String? = null,
        dist: Double? = null,
        stopId: String = "S$seq",
    ) = StopTime(
        tripKey = tripKey,
        stopKey = StopKey(feedId, stopId),
        stopSequence = seq,
        arrivalTime = arrival?.let { GtfsServiceTime.parse(it) },
        departureTime = departure?.let { GtfsServiceTime.parse(it) },
        pickupType = null,
        dropOffType = null,
        timepoint = null,
        shapeDistTraveled = dist,
    )

    private fun secs(time: GtfsServiceTime?): Int? = time?.secondsSinceServiceDayStart

    private fun at(hour: Int, minute: Int, second: Int = 0): Int = hour * 3600 + minute * 60 + second

    @Test
    fun tier1ShapeDistanceBeatsUniformIndexMath() {
        // Anchors 08:00 -> 08:20 (1200 s). Shape distances place S2 at 10%
        // and S3 at 90% of the span; uniform index math would give 1/3, 2/3.
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:00:00", dist = 0.0),
                row(2, dist = 1.0),
                row(3, dist = 9.0),
                row(4, arrival = "08:20:00", dist = 10.0),
            )
        )
        assertEquals(at(8, 2), secs(result.stopTimes[1].departureTime))
        assertEquals(at(8, 18), secs(result.stopTimes[2].departureTime))
        // Anchors 1 (departure-only) and 4 (arrival-only) are partial rows:
        // their missing counterparts are filled and marked as well.
        assertEquals(setOf(1, 2, 3, 4), result.interpolatedSequences)
    }

    @Test
    fun tier2HaversineWhenShapeDistanceMissing() {
        // No shape distances. Coordinates: S2 sits 1/20 of the way from S1
        // to S3 along the meridian, so Tier 2 lands near the start while
        // uniform index math would land in the middle.
        val points = mapOf(
            StopKey(feedId, "S1") to GeoPoint(45.0, -93.0),
            StopKey(feedId, "S2") to GeoPoint(45.01, -93.0),
            StopKey(feedId, "S3") to GeoPoint(45.20, -93.0),
        )
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:00:00"),
                row(2),
                row(3, arrival = "08:10:00"),
            ),
            coordinates = { points[it] },
        )
        val expected = at(8, 0) + (600 * 0.01 / 0.20).roundToLong().toInt()
        assertEquals(expected, secs(result.stopTimes[1].departureTime))
        assertEquals(setOf(1, 2, 3), result.interpolatedSequences)
    }

    @Test
    fun tier2HaversineWhenShapeDistanceNonMonotonic() {
        val points = mapOf(
            StopKey(feedId, "S1") to GeoPoint(45.0, -93.0),
            StopKey(feedId, "S2") to GeoPoint(45.05, -93.0),
            StopKey(feedId, "S3") to GeoPoint(45.10, -93.0),
        )
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:00:00", dist = 0.0),
                row(2, dist = 9.0),
                row(3, arrival = "08:10:00", dist = 1.0),
            ),
            coordinates = { points[it] },
        )
        // Midway in distance -> midway in time (uniform index would agree
        // here; the assertion that matters is the Tier 1 rejection above:
        // shape fractions would be 9.0/1.0, outside [0, 1]).
        assertEquals(at(8, 5), secs(result.stopTimes[1].departureTime))
    }

    @Test
    fun tier3UniformIndexWhenCoordinatesMissingOrIdentical() {
        val rows = listOf(
            row(1, departure = "08:00:00"),
            row(2),
            row(3),
            row(4, arrival = "08:21:00"),
        )
        val noCoords = interpolateStopTimes(rows)
        assertEquals(at(8, 7), secs(noCoords.stopTimes[1].departureTime))
        assertEquals(at(8, 14), secs(noCoords.stopTimes[2].departureTime))

        val identical = interpolateStopTimes(rows) { GeoPoint(45.0, -93.0) }
        assertEquals(at(8, 7), secs(identical.stopTimes[1].departureTime))
        assertEquals(at(8, 14), secs(identical.stopTimes[2].departureTime))
    }

    @Test
    fun overnightSpanInterpolatesWithoutWrapping() {
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "23:50:00"),
                row(2),
                row(3, arrival = "24:10:00"),
            )
        )
        // 24:00:00 == 86400 service-day seconds; a wall-clock wrap would
        // produce 00:00 (or a backwards span) instead.
        assertEquals(86_400, secs(result.stopTimes[1].departureTime))
        assertEquals(86_400, secs(result.stopTimes[1].arrivalTime))
        assertTrue(result.stopTimes[1].departureTime!!.secondsSinceServiceDayStart >= at(23, 50))
    }

    @Test
    fun multipleConsecutiveNullsAndMultipleGaps() {
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:00:00"),
                row(2),
                row(3),
                row(4, arrival = "08:30:00", departure = "08:31:00"),
                row(5),
                row(6),
                row(7, arrival = "09:01:00"),
            )
        )
        // Gap 1: 08:00 (prev departure) -> 08:30 (next arrival), thirds.
        assertEquals(at(8, 10), secs(result.stopTimes[1].departureTime))
        assertEquals(at(8, 20), secs(result.stopTimes[2].departureTime))
        // Gap 2: 08:31 (prev departure) -> 09:01 (next arrival), thirds.
        assertEquals(at(8, 41), secs(result.stopTimes[4].departureTime))
        assertEquals(at(8, 51), secs(result.stopTimes[5].departureTime))
        assertEquals(setOf(1, 2, 3, 5, 6, 7), result.interpolatedSequences)
    }

    @Test
    fun leadingAndTrailingNullsStayNull() {
        val result = interpolateStopTimes(
            listOf(
                row(1),
                row(2, arrival = "08:05:00", departure = "08:06:00"),
                row(3),
                row(4, arrival = "08:15:00", departure = "08:16:00"),
                row(5),
            )
        )
        assertNull(result.stopTimes[0].departureTime)
        assertNull(result.stopTimes[0].arrivalTime)
        assertNull(result.stopTimes[4].departureTime)
        assertNull(result.stopTimes[4].arrivalTime)
        // The interior gap still interpolates: 08:06 -> 08:15 midpoint.
        assertEquals(at(8, 10, 30), secs(result.stopTimes[2].departureTime))
        assertEquals(setOf(3), result.interpolatedSequences)
    }

    @Test
    fun backwardsAnchorsLeaveGapNull() {
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:20:00"),
                row(2),
                row(3, arrival = "08:00:00"),
            )
        )
        assertNull(result.stopTimes[1].departureTime)
        // Only the partial anchor rows are marked; the gap stays null.
        assertEquals(setOf(1, 3), result.interpolatedSequences)
    }

    @Test
    fun zeroSpanAnchorsAssignAnchorTime() {
        val result = interpolateStopTimes(
            listOf(
                row(1, departure = "08:05:00"),
                row(2),
                row(3, arrival = "08:05:00"),
            )
        )
        assertEquals(at(8, 5), secs(result.stopTimes[1].departureTime))
        assertEquals(at(8, 5), secs(result.stopTimes[1].arrivalTime))
        assertEquals(setOf(1, 2, 3), result.interpolatedSequences)
    }

    @Test
    fun partialRowsFillMissingCounterpartAndAreMarked() {
        val result = interpolateStopTimes(
            listOf(
                row(1, arrival = "08:00:00"),
                row(2, departure = "08:10:00"),
            )
        )
        assertEquals(at(8, 0), secs(result.stopTimes[0].departureTime))
        assertEquals(at(8, 10), secs(result.stopTimes[1].arrivalTime))
        assertEquals(setOf(1, 2), result.interpolatedSequences)
    }

    @Test
    fun inputIsSortedByStopSequenceAndPublishedTimesUnchanged() {
        val result = interpolateStopTimes(
            listOf(
                row(3, arrival = "08:10:00"),
                row(1, departure = "08:00:00"),
                row(2),
            )
        )
        assertEquals(listOf(1, 2, 3), result.stopTimes.map { it.stopSequence })
        assertEquals(at(8, 0), secs(result.stopTimes[0].departureTime))
        assertEquals(at(8, 5), secs(result.stopTimes[1].departureTime))
        assertEquals(at(8, 10), secs(result.stopTimes[2].arrivalTime))
    }

    @Test
    fun emptyInputStaysEmpty() {
        val result = interpolateStopTimes(emptyList())
        assertTrue(result.stopTimes.isEmpty())
        assertTrue(result.interpolatedSequences.isEmpty())
    }
}
