package com.intellitrip

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.StopTimeRelationship
import com.intellitrip.domain.StopTimeUpdate
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import com.intellitrip.ui.DepartureStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class DepartureRealtimeTest {

    private val zone = TimeZone.of("America/Chicago")
    private val feedId = FeedId("test")
    private val now = LocalDateTime(2026, 10, 5, 7, 0).toInstant(zone)
    private val scheduled = now + 600.seconds
    private val serviceDate = LocalDate(2026, 10, 5)

    private fun update(
        stopId: String = "S1",
        startDate: LocalDate? = serviceDate,
        timestamp: Instant? = now - 10.seconds,
        stopRelationship: StopTimeRelationship = StopTimeRelationship.SCHEDULED,
        departureTime: Instant? = scheduled,
        departureDelay: Int? = null,
        tripRelationship: ScheduleRelationship = ScheduleRelationship.SCHEDULED,
        startTime: String? = null,
    ) = TripUpdate(
        tripKey = TripKey(feedId, "T1"),
        routeKey = RouteKey(feedId, "R1"),
        vehicleKey = null,
        directionId = null,
        startDate = startDate,
        startTime = startTime?.let { GtfsServiceTime.parse(it) },
        timestamp = timestamp,
        scheduleRelationship = tripRelationship,
        stopTimeUpdates = listOf(
            StopTimeUpdate(
                stopKey = StopKey(feedId, stopId),
                arrivalDelaySeconds = null,
                departureDelaySeconds = departureDelay,
                departureTime = departureTime,
                scheduleRelationship = stopRelationship,
            ),
        ),
    )

    private fun resolve(
        updates: List<TripUpdate>,
        frequencyRunStartSeconds: Int? = null,
    ) = DepartureRealtime.resolve(
        updates = updates,
        tripId = "T1",
        stopId = "S1",
        serviceDate = serviceDate,
        scheduled = scheduled,
        now = now,
        fetchedAt = now - 5.seconds,
        frequencyRunStartSeconds = frequencyRunStartSeconds,
    )

    /**
     * One trip serving stop S1 twice (sequences 1 and 9), each occurrence
     * with its own departure delay — the loop/circulator shape. When
     * [sendSequences] is false both updates omit the field, as a feed
     * that never sends `stop_sequence` would.
     */
    private fun loopUpdate(sendSequences: Boolean = true) = TripUpdate(
        tripKey = TripKey(feedId, "T1"),
        routeKey = RouteKey(feedId, "R1"),
        vehicleKey = null,
        directionId = null,
        startDate = serviceDate,
        startTime = null,
        timestamp = now - 10.seconds,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = listOf(
            StopTimeUpdate(
                stopKey = StopKey(feedId, "S1"),
                arrivalDelaySeconds = null,
                departureDelaySeconds = 60,
                departureTime = null,
                stopSequence = if (sendSequences) 1 else null,
            ),
            StopTimeUpdate(
                stopKey = StopKey(feedId, "S1"),
                arrivalDelaySeconds = null,
                departureDelaySeconds = 1500,
                departureTime = null,
                stopSequence = if (sendSequences) 9 else null,
            ),
        ),
    )

    private fun resolveLoop(stopSequence: Int?, sendSequences: Boolean = true) =
        DepartureRealtime.resolve(
            updates = listOf(loopUpdate(sendSequences)),
            tripId = "T1",
            stopId = "S1",
            serviceDate = serviceDate,
            scheduled = scheduled,
            now = now,
            fetchedAt = now - 5.seconds,
            stopSequence = stopSequence,
        )

    @Test
    fun loopSecondOccurrenceGetsItsOwnDelay() {
        val result = resolveLoop(stopSequence = 9)!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled + 1500.seconds, result.time)
    }

    @Test
    fun loopFirstOccurrenceGetsItsOwnDelay() {
        val result = resolveLoop(stopSequence = 1)!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled + 60.seconds, result.time)
    }

    @Test
    fun loopOccurrenceWithNoSequenceUpdateStaysScheduled() {
        // The feed sends sequences for this trip but none for sequence 5:
        // borrowing another occurrence's delay would be the M6 bug, so
        // there is no prediction at all.
        assertNull(resolveLoop(stopSequence = 5))
    }

    @Test
    fun feedWithoutStopSequenceFallsBackToStopId() {
        val result = resolveLoop(stopSequence = 9, sendSequences = false)!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled + 60.seconds, result.time)
    }

    @Test
    fun addedTripNeverRendersAsLive() {
        val added = loopUpdate().copy(scheduleRelationship = ScheduleRelationship.ADDED)
        assertNull(
            DepartureRealtime.resolve(
                updates = listOf(added),
                tripId = "T1",
                stopId = "S1",
                serviceDate = serviceDate,
                scheduled = scheduled,
                now = now,
                fetchedAt = now - 5.seconds,
                stopSequence = 1,
            ),
        )
    }

    @Test
    fun vehicleOnlyFeedProducesNoPrediction() {
        assertNull(resolve(emptyList()))
    }

    @Test
    fun absoluteStopTimeIsALivePrediction() {
        val result = resolve(listOf(update(departureTime = now + 120.seconds)))!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(now + 120.seconds, result.time)
        assertEquals(now - 10.seconds, result.reportedAt)
    }

    @Test
    fun delayIsAppliedToTheScheduledOccurrence() {
        val result = resolve(listOf(update(departureTime = null, departureDelay = 180)))!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled + 180.seconds, result.time)
    }

    @Test
    fun predictionForAnotherServiceDateIsIgnored() {
        assertNull(resolve(listOf(update(startDate = LocalDate(2026, 10, 4)))))
    }

    @Test
    fun stalePredictionFallsBackToSchedule() {
        assertNull(resolve(listOf(update(timestamp = now - 121.seconds))))
    }

    @Test
    fun predictionForAnotherStopIsIgnored() {
        assertNull(resolve(listOf(update(stopId = "S2"))))
    }

    @Test
    fun skippedStopIsAnExplicitStateNotALiveTime() {
        val result = resolve(
            listOf(update(stopRelationship = StopTimeRelationship.SKIPPED)),
        )!!
        assertEquals(DepartureStatus.SKIPPED, result.status)
    }

    @Test
    fun canceledTripIsAnExplicitState() {
        val result = resolve(
            listOf(update(tripRelationship = ScheduleRelationship.CANCELED)),
        )!!
        assertEquals(DepartureStatus.CANCELED, result.status)
    }

    @Test
    fun frequencyPredictionMustMatchTheRunStartTime() {
        assertNull(
            resolve(
                listOf(update(startTime = "06:00:00")),
                frequencyRunStartSeconds = 7 * 3_600,
            ),
        )
        val matching = resolve(
            listOf(update(startTime = "07:00:00")),
            frequencyRunStartSeconds = 7 * 3_600,
        )
        assertEquals(DepartureStatus.LIVE, matching?.status)
    }

    /**
     * M8: ~47% of live TripUpdates carry no timestamp. Their age comes
     * from the feed header — never from the fetch instant. The helper
     * above passes fetchedAt = now - 5 s, i.e. "just fetched": if
     * resolve still stamped that, every frozen-feed case below would
     * wrongly come back LIVE.
     */
    private fun resolveTimestampLess(feedHeaderTimestamp: Instant?) =
        DepartureRealtime.resolve(
            updates = listOf(update(timestamp = null)),
            tripId = "T1",
            stopId = "S1",
            serviceDate = serviceDate,
            scheduled = scheduled,
            now = now,
            fetchedAt = now - 5.seconds,
            feedHeaderTimestamp = feedHeaderTimestamp,
        )

    @Test
    fun timestampLessUpdateWithFreshHeaderIsLive() {
        val result = resolveTimestampLess(feedHeaderTimestamp = now - 10.seconds)!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(now - 10.seconds, result.reportedAt)
    }

    @Test
    fun timestampLessUpdateWithStaleHeaderStaysScheduled() {
        // Frozen feed: the header is 121 s old, past the 120 s window.
        assertNull(resolveTimestampLess(feedHeaderTimestamp = now - 121.seconds))
    }

    @Test
    fun timestampLessUpdateWithNoHeaderStaysScheduled() {
        // Neither the update nor the feed carries a timestamp, and the
        // fresh fetchedAt must not rescue it: unknown age is not fresh.
        assertNull(resolveTimestampLess(feedHeaderTimestamp = null))
    }

    @Test
    fun timestampedUpdateKeepsItsOwnTimestampOverAStaleHeader() {
        // The update's own timestamp is the more specific provenance;
        // the feed-level TTL lives in the polling client, not here.
        val result = DepartureRealtime.resolve(
            updates = listOf(update(timestamp = now - 10.seconds)),
            tripId = "T1",
            stopId = "S1",
            serviceDate = serviceDate,
            scheduled = scheduled,
            now = now,
            fetchedAt = now - 5.seconds,
            feedHeaderTimestamp = now - 121.seconds,
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(now - 10.seconds, result.reportedAt)
    }
}
