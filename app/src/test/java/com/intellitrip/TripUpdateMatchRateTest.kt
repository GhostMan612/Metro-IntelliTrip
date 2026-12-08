package com.intellitrip

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit T2-m3: the TripUpdate→static-trip match rate logged per poll.
 * The rate itself is pure; the ViewModel only logs it (warning below
 * 80%), so these tests hold the counting and the threshold, not the log.
 */
class TripUpdateMatchRateTest {

    private val feedId = FeedId("test")

    private fun update(tripId: String) = TripUpdate(
        tripKey = TripKey(feedId, tripId),
        routeKey = RouteKey(feedId, "R1"),
        vehicleKey = null,
        directionId = null,
        startDate = null,
        startTime = null,
        timestamp = null,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = emptyList(),
    )

    @Test
    fun fullyMatchedPollIsOneHundredPercent() {
        val rate = tripUpdateMatchRate(
            listOf(update("T1"), update("T2")),
            setOf("T1", "T2", "T3"),
        )
        assertEquals(2, rate.matched)
        assertEquals(2, rate.total)
        assertEquals(100, rate.percent)
        assertFalse(rate.isBelowThreshold)
    }

    @Test
    fun unmatchedTripIdsCountAgainstTheRate() {
        val rate = tripUpdateMatchRate(
            listOf(update("T1"), update("T-ghost"), update("T-also-ghost")),
            setOf("T1", "T2"),
        )
        assertEquals(1, rate.matched)
        assertEquals(3, rate.total)
        assertEquals(33, rate.percent)
        assertTrue(rate.isBelowThreshold)
    }

    @Test
    fun exactlyEightyPercentIsNotBelowThreshold() {
        val rate = tripUpdateMatchRate(
            (1..4).map { update("T$it") } + listOf(update("T-ghost")),
            (1..4).map { "T$it" }.toSet(),
        )
        assertEquals(80, rate.percent)
        assertFalse(rate.isBelowThreshold)
    }

    @Test
    fun emptyPollReportsOneHundredPercent() {
        // Nothing to match against is not a drift signal: an empty poll
        // must not warn.
        val rate = tripUpdateMatchRate(emptyList(), setOf("T1"))
        assertEquals(0, rate.total)
        assertEquals(100, rate.percent)
        assertFalse(rate.isBelowThreshold)
    }
}
