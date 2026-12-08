package com.intellitrip

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import com.intellitrip.domain.Vehicle
import com.intellitrip.domain.VehicleKey
import com.intellitrip.domain.VehicleType
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Holds the stale-fallback contract adapted from OneBusAway's
 * `DefaultArrivalsRepository` (`LastGood` + `isStale`): a failed refresh
 * keeps the last good departures and flags them stale; a fresh load
 * clears the flag; a failure with no prior data flags nothing.
 *
 * These tests exercise [RealtimeStaleTracker] directly — it is pure
 * Kotlin with no Android types, the same precedent as [BackoffTest]
 * exercising `IntelliTripViewModel.backoffMs`. The ViewModel wiring
 * (which poll outcome calls which tracker method) is a one-line call per
 * branch in `loadLiveTransit` / `startRefreshJob`; the poll loop itself
 * is device/CI-verified, not unit-testable on this VM.
 */
class StaleFallbackTest {

    private val feedId = FeedId("test")
    private val t0: Instant = Instant.parse("2026-12-07T12:00:00Z")

    private fun vehicle(id: String) = Vehicle(
        key = VehicleKey(feedId, id),
        routeKey = RouteKey(feedId, "1"),
        tripKey = TripKey(feedId, "trip-$id"),
        position = GeoPoint(44.9, -93.1),
        bearing = null,
        speedMps = null,
        updatedAt = t0,
        vehicleType = VehicleType.BUS,
    )

    private fun tripUpdate(id: String) = TripUpdate(
        tripKey = TripKey(feedId, id),
        routeKey = RouteKey(feedId, "1"),
        vehicleKey = VehicleKey(feedId, "v-$id"),
        directionId = null,
        startDate = null,
        startTime = null,
        timestamp = t0,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = emptyList(),
    )

    @Test
    fun freshLoadsAreNotStale() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        assertFalse(tracker.isStale)
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun failureWithNoPriorDataFlagsNothing() {
        // OBA's failure-with-no-prior-data returns an error, not stale
        // content: there is nothing on screen to badge.
        val tracker = RealtimeStaleTracker()
        tracker.onVehiclesFailure()
        tracker.onTripUpdatesFailure()
        assertFalse(tracker.isStale)
        assertNull(tracker.lastGoodAt)
    }

    @Test
    fun failureAfterFreshLoadFlagsStaleAndKeepsLastGood() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        tracker.onVehiclesFailure()
        assertTrue(tracker.isStale)
        // The receipt time does not move: the badge age measures the
        // last good data, not the failed poll.
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun tripUpdatesFailureAloneFlagsStale() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        tracker.onTripUpdatesFailure()
        assertTrue(tracker.isStale)
    }

    @Test
    fun failureBeforeTripUpdatesEverLoadDoesNotFlagThemStale() {
        // A feed that never delivered has no last-good data: the board
        // shows scheduled times from the static feed, which are timetable,
        // not stale realtime. Only the feed with last-good data flags.
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onTripUpdatesFailure()
        assertFalse(tracker.isStale)
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun freshLoadAfterStaleClearsTheFlag() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        tracker.onVehiclesFailure()
        assertTrue(tracker.isStale)
        val later = t0 + 15.seconds
        tracker.onFreshVehicles(listOf(vehicle("v2")), later)
        assertFalse(tracker.isStale)
        // lastGoodAt stays the older receipt: trip updates are still
        // from t0, so the badge age still measures the stalest feed.
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun oneFeedFreshDoesNotClearTheOtherFeedsStaleBit() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        tracker.onVehiclesFailure()
        tracker.onTripUpdatesFailure()
        assertTrue(tracker.isStale)
        // Vehicles recover; trip updates are still last-good.
        tracker.onFreshVehicles(listOf(vehicle("v2")), t0 + 15.seconds)
        assertTrue(tracker.isStale)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t2")), t0 + 15.seconds)
        assertFalse(tracker.isStale)
    }

    @Test
    fun providerStaleSuccessFlagsStaleAndKeepsData() {
        // The provider served its own cached copy past the 120 s TTL:
        // the data is delivered, but it IS last-good data.
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onStaleVehicles(listOf(vehicle("v2")))
        assertTrue(tracker.isStale)
        // The receipt time is the original fresh receipt, not the
        // re-serve: the badge age measures the data.
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun lastGoodAtIsTheOlderOfTheTwoFeedsReceipts() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0 + 10.minutes)
        // The badge age must measure the stalest feed feeding the board.
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun repeatedFailuresStayStale() {
        val tracker = RealtimeStaleTracker()
        tracker.onFreshVehicles(listOf(vehicle("v1")), t0)
        tracker.onFreshTripUpdates(listOf(tripUpdate("t1")), t0)
        tracker.onVehiclesFailure()
        tracker.onVehiclesFailure()
        tracker.onTripUpdatesFailure()
        assertTrue(tracker.isStale)
        assertEquals(t0, tracker.lastGoodAt)
    }

    @Test
    fun boardStartsFresh() {
        assertFalse(AppState().departuresStale)
        assertNull(AppState().departuresLastGoodAt)
    }
}
