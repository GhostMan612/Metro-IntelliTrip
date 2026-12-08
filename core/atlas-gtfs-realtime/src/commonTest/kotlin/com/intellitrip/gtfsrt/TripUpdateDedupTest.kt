package com.intellitrip.gtfsrt

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.ScheduleRelationship
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripUpdate
import com.intellitrip.domain.VehicleKey
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * Unit tests for [collapseDuplicateTripInstances], adapted from OneBusAway's
 * `ArrivalDedupTest` (Apache-2.0, upstream HEAD `27c5818`). It reduces the feed's duplicate
 * vehicle-matched updates to one per `(tripId, startDate, startTime)` — the block-id "phantom"
 * (#1710) and the two-coach-ids-on-one-block shape (#2012) — preferring the non-phantom, then
 * the AVL-located update, then feed order, and leaves genuinely distinct trip instances alone.
 */
class TripUpdateDedupTest {

    private companion object {
        const val TRIP = "1005229"
        const val BLOCK = "B-104" // block id of TRIP; the phantom's vehicleId equals this
        const val COACH = "bus-4242" // a real coach number
        const val OTHER_COACH = "bus-4317" // a second real coach matched to the same block
        val SERVICE_DATE = LocalDate(2026, 10, 5)
        val blockIds: (String) -> String? = { tripId -> if (tripId == TRIP) BLOCK else null }
    }

    private val feedId = FeedId("metro-transit-regional")

    @Test
    fun collapsesThePhantomWhenARealSiblingSharesTheTripInstance() {
        val real = update(vehicleId = COACH)
        val phantom = update(vehicleId = BLOCK)
        assertEquals(listOf(real), listOf(real, phantom).collapseDuplicateTripInstances(blockIds))
        assertEquals(listOf(real), listOf(phantom, real).collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun prefersTheNonPhantomOverTheAvlFix() {
        // The phantom happens to carry a position and the real coach hasn't reported one yet: the
        // exact block-id rule still decides, since it identifies the stand-in rather than
        // inferring it.
        val real = update(vehicleId = COACH)
        val phantom = update(vehicleId = BLOCK)
        assertEquals(
            listOf(real),
            listOf(phantom, real).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { it in setOf(BLOCK) },
            ),
        )
    }

    @Test
    fun collapsesEvenWithNoAvlAnywhere() {
        // Neither update's coach has reported a position, but the phantom is still identifiable
        // by vehicleId == block id.
        val real = update(vehicleId = COACH)
        val phantom = update(vehicleId = BLOCK)
        assertEquals(
            listOf(real),
            listOf(real, phantom).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { false },
            ),
        )
    }

    @Test
    fun collapsesTwoOrdinaryCoachIdsOnOneBlockKeepingTheLocatedOne() {
        // The #2012 shape: neither vehicleId is the block id, so the #1710 rule can't see this
        // duplicate at all — only the reported-position signal distinguishes them.
        val located = update(vehicleId = COACH)
        val notYetLocated = update(vehicleId = OTHER_COACH)
        val positioned = setOf(COACH)
        assertEquals(
            listOf(located),
            listOf(located, notYetLocated).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { it in positioned },
            ),
        )
        assertEquals(
            listOf(located),
            listOf(notYetLocated, located).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { it in positioned },
            ),
        )
    }

    @Test
    fun collapsesWhenTheBlockIdCannotBeResolved() {
        // Crash-safety can't depend on the static feed: with no block id resolvable, nothing is
        // a phantom, so the AVL tie-break decides and the instance still yields exactly one
        // update.
        val notYetLocated = update(vehicleId = BLOCK)
        val located = update(vehicleId = COACH)
        assertEquals(
            listOf(located),
            listOf(notYetLocated, located).collapseDuplicateTripInstances(
                { null },
                hasVehiclePosition = { it == COACH },
            ),
        )
    }

    @Test
    fun fallsBackToFeedOrderWhenNeitherPreferenceDiscriminates() {
        val first = update(vehicleId = COACH)
        val second = update(vehicleId = OTHER_COACH)
        val positioned = setOf(COACH, OTHER_COACH)
        assertEquals(
            listOf(first),
            listOf(first, second).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { it in positioned },
            ),
        )
        assertEquals(
            listOf(second),
            listOf(second, first).collapseDuplicateTripInstances(
                blockIds,
                hasVehiclePosition = { it in positioned },
            ),
        )
    }

    @Test
    fun fallsBackToFeedOrderWhenNoPositionLookupIsSupplied() {
        // The default `hasVehiclePosition` reports no positions, so two ordinary coach ids tie
        // on rule 2 and feed order decides — OBA's documented safe fallback for dropping the
        // soft rule entirely.
        val first = update(vehicleId = COACH)
        val second = update(vehicleId = OTHER_COACH)
        assertEquals(listOf(first), listOf(first, second).collapseDuplicateTripInstances(blockIds))
        assertEquals(listOf(second), listOf(second, first).collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun keepsALonePhantomWhenNoSiblingSharesItsTripInstance() {
        val phantomOnly = listOf(update(vehicleId = BLOCK))
        assertEquals(phantomOnly, phantomOnly.collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun doesNotCollapseAcrossDifferentTrips() {
        val realA = update(tripId = TRIP, vehicleId = COACH)
        val phantomB = update(tripId = "1005300", vehicleId = BLOCK)
        val input = listOf(realA, phantomB)
        assertEquals(input, input.collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun doesNotCollapseTwoRunsOfOneFrequencyTrip() {
        // Metro analogue of OBA's loop-route two-visits case: the same trip at two frequency-run
        // starts is two boardable departures, not a duplicate. The phantom collapses against
        // the first run; both real runs survive.
        val first = update(vehicleId = COACH, startTime = GtfsServiceTime.parse("25:10:00"))
        val phantomFirst = update(vehicleId = BLOCK, startTime = GtfsServiceTime.parse("25:10:00"))
        val second = update(vehicleId = COACH, startTime = GtfsServiceTime.parse("25:25:00"))
        assertEquals(
            listOf(first, second),
            listOf(first, phantomFirst, second).collapseDuplicateTripInstances(blockIds),
        )
    }

    @Test
    fun doesNotCollapseTheSameTripOnTwoServiceDates() {
        val today = update(vehicleId = COACH, startDate = LocalDate(2026, 10, 5))
        val yesterday = update(vehicleId = COACH, startDate = LocalDate(2026, 10, 4))
        val input = listOf(yesterday, today)
        assertEquals(input, input.collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun duplicateFreeListIsReturnedUntouched() {
        val input = listOf(
            update(vehicleId = COACH, startTime = GtfsServiceTime.parse("25:10:00")),
            update(vehicleId = OTHER_COACH, startTime = GtfsServiceTime.parse("25:25:00")),
        )
        assertSame(input, input.collapseDuplicateTripInstances(blockIds))
    }

    @Test
    fun everySurvivingTripInstanceIsUnique() {
        val input = listOf(
            update(vehicleId = COACH, startTime = GtfsServiceTime.parse("25:10:00")),
            update(vehicleId = BLOCK, startTime = GtfsServiceTime.parse("25:10:00")),
            update(vehicleId = COACH, startTime = GtfsServiceTime.parse("25:25:00")),
            update(vehicleId = OTHER_COACH, startTime = GtfsServiceTime.parse("25:25:00")),
            update(tripId = "1005300", vehicleId = COACH, startTime = GtfsServiceTime.parse("25:25:00")),
        )
        val instances = input.collapseDuplicateTripInstances(
            blockIds,
            hasVehiclePosition = { it == COACH },
        ).map { Triple(it.tripKey.tripId, it.startDate, it.startTime) }
        assertEquals(instances.distinct(), instances)
        assertEquals(3, instances.size)
    }

    @Test
    fun emptyAndSingletonListsPassThroughUnchanged() {
        assertEquals(
            emptyList<TripUpdate>(),
            emptyList<TripUpdate>().collapseDuplicateTripInstances(blockIds),
        )
        val one = listOf(update(vehicleId = BLOCK))
        assertEquals(one, one.collapseDuplicateTripInstances(blockIds))
    }

    private fun update(
        tripId: String = TRIP,
        startDate: LocalDate? = SERVICE_DATE,
        startTime: GtfsServiceTime? = null,
        vehicleId: String?,
    ): TripUpdate = TripUpdate(
        tripKey = TripKey(feedId, tripId),
        routeKey = RouteKey(feedId, "901"),
        vehicleKey = vehicleId?.let { VehicleKey(feedId, it) },
        directionId = 1,
        startDate = startDate,
        startTime = startTime,
        timestamp = null,
        scheduleRelationship = ScheduleRelationship.SCHEDULED,
        stopTimeUpdates = emptyList(),
    )
}
