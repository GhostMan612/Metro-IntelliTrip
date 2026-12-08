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
        // Exactly on time: the absolute time is used and the status is
        // LIVE. (A minutes-early absolute time is EARLY since T2-m2 —
        // see ninetySecondsEarlyReturnsEarly — so this fixture must
        // not be early for the test to stay a LIVE test.)
        val result = resolve(listOf(update(departureTime = scheduled)))!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled, result.time)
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

    // ---- Audit M9 / Plan I: downstream delay propagation ----

    private val scheduled2 = now + 1200.seconds
    private val scheduled3 = now + 1800.seconds

    private val tripStops = listOf(
        DepartureRealtime.TripStop("S1", 1, scheduled),
        DepartureRealtime.TripStop("S2", 2, scheduled2),
        DepartureRealtime.TripStop("S3", 3, scheduled3),
    )

    private fun stopTimeUpdate(
        stopId: String,
        sequence: Int,
        departureDelay: Int? = null,
        departureTime: Instant? = null,
        relationship: StopTimeRelationship = StopTimeRelationship.SCHEDULED,
    ) = StopTimeUpdate(
        stopKey = StopKey(feedId, stopId),
        arrivalDelaySeconds = null,
        departureDelaySeconds = departureDelay,
        departureTime = departureTime,
        scheduleRelationship = relationship,
        stopSequence = sequence,
    )

    private fun tripUpdateWith(
        stops: List<StopTimeUpdate>,
        tripId: String = "T1",
    ) = TripUpdate(
        tripKey = TripKey(feedId, tripId),
        routeKey = RouteKey(feedId, "R1"),
        vehicleKey = null,
        directionId = null,
        startDate = serviceDate,
        startTime = null,
        timestamp = now - 10.seconds,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = stops,
    )

    private fun resolveDownstream(
        updates: List<TripUpdate>,
        tripId: String = "T1",
        stopId: String = "S2",
        scheduledAt: Instant = scheduled2,
        stopSequence: Int = 2,
        stops: List<DepartureRealtime.TripStop> = tripStops,
    ) = DepartureRealtime.resolve(
        updates = updates,
        tripId = tripId,
        stopId = stopId,
        serviceDate = serviceDate,
        scheduled = scheduledAt,
        now = now,
        fetchedAt = now - 5.seconds,
        stopSequence = stopSequence,
        tripStops = stops,
    )

    @Test
    fun downstreamStopInheritsUpstreamDelay() {
        // M9: the feed reports a delay only at S1; S2 has no update at
        // all, so it inherits the carried delay and renders LIVE (D3).
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureDelay = 300)))),
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 300.seconds, result.time)
        assertEquals(now - 10.seconds, result.reportedAt)
    }

    @Test
    fun downstreamStopInheritsUpstreamAbsoluteTime() {
        // The upstream delay is derived from its absolute time against
        // its scheduled departure: S1 due at `scheduled`, reported 300 s
        // later, carries 300 s to S2.
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureTime = scheduled + 300.seconds)))),
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 300.seconds, result.time)
    }

    @Test
    fun explicitLaterDelayOverridesCarriedDelay() {
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(
                stopTimeUpdate("S1", 1, departureDelay = 300),
                stopTimeUpdate("S2", 2, departureDelay = 60),
            ))),
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 60.seconds, result.time)
    }

    @Test
    fun explicitLaterAbsoluteTimeOverridesCarriedDelay() {
        // The explicit absolute time (60 s late) wins over the carried
        // +300 s delay. It must be within the early threshold to stay
        // a LIVE test: a minutes-early absolute is EARLY since T2-m2.
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(
                stopTimeUpdate("S1", 1, departureDelay = 300),
                stopTimeUpdate("S2", 2, departureTime = scheduled2 + 60.seconds),
            ))),
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 60.seconds, result.time)
    }

    @Test
    fun skippedDownstreamStopStaysSkippedDespiteUpstreamDelay() {
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(
                stopTimeUpdate("S1", 1, departureDelay = 300),
                stopTimeUpdate("S2", 2, relationship = StopTimeRelationship.SKIPPED),
            ))),
        )!!
        assertEquals(DepartureStatus.SKIPPED, result.status)
    }

    @Test
    fun noDataDownstreamStopStaysScheduledDespiteUpstreamDelay() {
        // An explicit NO_DATA statement at the target wins over propagation.
        assertNull(
            resolveDownstream(
                listOf(tripUpdateWith(listOf(
                    stopTimeUpdate("S1", 1, departureDelay = 300),
                    stopTimeUpdate("S2", 2, relationship = StopTimeRelationship.NO_DATA),
                ))),
            ),
        )
    }

    @Test
    fun scheduledButEmptyDownstreamStopInheritsUpstreamDelay() {
        // A SCHEDULED update carrying neither a time nor a delay says
        // nothing about the stop, so the carried delay applies — same as
        // no update at all.
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(
                stopTimeUpdate("S1", 1, departureDelay = 300),
                stopTimeUpdate("S2", 2),
            ))),
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 300.seconds, result.time)
    }

    @Test
    fun skippedUpstreamStopDoesNotClearCarriedDelay() {
        // S1 is 300 s late and S2 is skipped (no delay of its own): the
        // carried delay still reaches S3.
        val result = resolveDownstream(
            updates = listOf(tripUpdateWith(listOf(
                stopTimeUpdate("S1", 1, departureDelay = 300),
                stopTimeUpdate("S2", 2, relationship = StopTimeRelationship.SKIPPED),
            ))),
            stopId = "S3",
            scheduledAt = scheduled3,
            stopSequence = 3,
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled3 + 300.seconds, result.time)
    }

    @Test
    fun noCrossTripPropagation() {
        // A delay on T1 never leaks into T2's board: with no T2 update
        // at all, T2's downstream stop stays on the printed schedule.
        assertNull(
            resolveDownstream(
                updates = listOf(tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureDelay = 300)))),
                tripId = "T2",
            ),
        )
        // And when T2 carries its own upstream delay, that is the one
        // that propagates — not T1's.
        val result = resolveDownstream(
            updates = listOf(
                tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureDelay = 300)), tripId = "T1"),
                tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureDelay = 900)), tripId = "T2"),
            ),
            tripId = "T2",
        )!!
        assertEquals(DepartureStatus.LIVE, result.status)
        assertEquals(scheduled2 + 900.seconds, result.time)
    }

    // ---- Audit T2-m2: early arrivals ----

    @Test
    fun ninetySecondsEarlyReturnsEarly() {
        val result = resolve(listOf(update(departureTime = scheduled - 90.seconds)))!!
        assertEquals(DepartureStatus.EARLY, result.status)
        assertEquals(scheduled - 90.seconds, result.time)
    }

    @Test
    fun thirtySecondsEarlyIsStillLive() {
        // Below the 60 s threshold a slightly-early bus is on time,
        // not worth naming.
        val result = resolve(listOf(update(departureTime = scheduled - 30.seconds)))!!
        assertEquals(DepartureStatus.LIVE, result.status)
    }

    @Test
    fun exactlySixtySecondsEarlyIsEarly() {
        // The threshold is inclusive: at least 60 s early earns EARLY.
        val result = resolve(listOf(update(departureTime = scheduled - 60.seconds)))!!
        assertEquals(DepartureStatus.EARLY, result.status)
    }

    @Test
    fun earlyByDelayReturnsEarly() {
        val result = resolve(listOf(update(departureTime = null, departureDelay = -120)))!!
        assertEquals(DepartureStatus.EARLY, result.status)
        assertEquals(scheduled - 120.seconds, result.time)
    }

    @Test
    fun downstreamStopInheritsUpstreamEarliness() {
        // M9 propagation carries an early delay too: S2 inherits S1's
        // -120 s and renders EARLY, not LIVE.
        val result = resolveDownstream(
            listOf(tripUpdateWith(listOf(stopTimeUpdate("S1", 1, departureDelay = -120)))),
        )!!
        assertEquals(DepartureStatus.EARLY, result.status)
        assertEquals(scheduled2 - 120.seconds, result.time)
    }
}
