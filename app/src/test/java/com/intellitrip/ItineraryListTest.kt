package com.intellitrip.ui

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

/**
 * Pure-logic tests for the itinerary list/timeline helpers. No Compose
 * runtime is needed: sorting, walk totals, worst-status, and leg gaps
 * are plain functions over the domain model, kept pure so regressions
 * can be caught without an emulator.
 */
class ItineraryListTest {

    private val feedId = FeedId("test-feed")

    private fun transit(
        routeId: String,
        departure: Instant,
        arrival: Instant,
        status: RealtimeStatus = RealtimeStatus.SCHEDULED,
    ) = Leg.Transit(
        agencyId = null,
        routeKey = RouteKey(feedId, routeId),
        tripKey = TripKey(feedId, "T-$routeId"),
        serviceDate = null,
        fromStopKey = StopKey(feedId, "100"),
        toStopKey = StopKey(feedId, "200"),
        departure = departure,
        arrival = arrival,
        vehicleKey = null,
        realtimeStatus = status,
        delaySeconds = null,
        scheduledDeparture = departure,
        scheduledArrival = arrival,
        duration = arrival - departure,
    )

    private fun walk(start: Instant, minutes: Long, meters: Double) = Leg.WalkLeg(
        from = GeoPoint(44.97, -93.26),
        to = GeoPoint(44.98, -93.27),
        start = start,
        duration = minutes.minutes,
        meters = meters,
    )

    private fun journey(id: String, legs: List<Leg>): JourneyOption {
        val departure = legs.minOf { legStart(it) }
        val arrival = legs.maxOf { legEnd(it) }
        return JourneyOption(
            id = id,
            legs = legs,
            transfers = emptyList(),
            departure = departure,
            arrival = arrival,
        )
    }

    @Test
    fun departAfterSortsByArrivalAscending() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val late = journey("late", listOf(transit("5", base + 30.minutes, base + 70.minutes)))
        val early = journey("early", listOf(transit("21", base, base + 40.minutes)))
        val mid = journey("mid", listOf(transit("9", base + 10.minutes, base + 55.minutes)))
        val ranked = sortJourneysForDisplay(listOf(late, mid, early), arriveBy = false)
        assertEquals(listOf("early", "mid", "late"), ranked.map { it.id })
    }

    @Test
    fun arriveBySortsByArrivalDescending() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val late = journey("late", listOf(transit("5", base + 30.minutes, base + 70.minutes)))
        val early = journey("early", listOf(transit("21", base, base + 40.minutes)))
        val mid = journey("mid", listOf(transit("9", base + 10.minutes, base + 55.minutes)))
        val ranked = sortJourneysForDisplay(listOf(late, mid, early), arriveBy = true)
        assertEquals(listOf("late", "mid", "early"), ranked.map { it.id })
    }

    @Test
    fun walkTotalsSumWalkLegsOnly() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val j = journey(
            "j",
            listOf(
                walk(base, 5, 400.0),
                transit("5", base + 5.minutes, base + 25.minutes),
                walk(base + 25.minutes, 3, 200.0),
            ),
        )
        val (meters, duration) = walkTotals(j)
        assertEquals(600.0, meters, 0.0)
        assertEquals(8.minutes, duration)
    }

    @Test
    fun worstStatusPrefersCanceledOverDelayed() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val canceled = journey(
            "canceled",
            listOf(
                transit("5", base, base + 20.minutes, RealtimeStatus.DELAYED),
                transit("21", base + 25.minutes, base + 45.minutes, RealtimeStatus.CANCELED),
            ),
        )
        assertEquals(RealtimeStatus.CANCELED, worstRealtimeStatus(canceled))
        val delayed = journey(
            "delayed",
            listOf(transit("5", base, base + 20.minutes, RealtimeStatus.DELAYED)),
        )
        assertEquals(RealtimeStatus.DELAYED, worstRealtimeStatus(delayed))
        val onTime = journey(
            "on-time",
            listOf(transit("5", base, base + 20.minutes, RealtimeStatus.ON_TIME)),
        )
        assertNull(worstRealtimeStatus(onTime))
    }

    @Test
    fun gapBetweenLegsIsClockTime() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val first = transit("5", base, base + 30.minutes)
        val second = walk(base + 40.minutes, 5, 300.0)
        assertEquals(10.minutes, gapBetween(first, second))
        assertEquals(0.minutes, gapBetween(first, transit("21", base + 30.minutes, base + 50.minutes)))
    }

    @Test
    fun accessibilityLabelCarriesTimesRoutesAndTransfers() {
        val base = Instant.parse("2026-12-07T14:00:00Z")
        val j = journey(
            "j",
            listOf(
                walk(base, 5, 400.0),
                transit("5", base + 5.minutes, base + 35.minutes),
            ),
        )
        val label = itineraryAccessibilityLabel(j, emptyMap())
        assertTrue("Route 5" in label)
        assertTrue("direct" in label)
        assertTrue("400 metres" in label)
    }
}
