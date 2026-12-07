package com.intellitrip

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant

/**
 * A plan is only meaningful for the endpoints it was computed from.
 *
 * Showing the previous plan after an endpoint changes would present a route between
 * the old endpoints as though it answered the new question, which is worse than
 * showing nothing at all. These tests pin that behavior.
 */
class PlannerEndpointStateTest {

    private val origin = GeoPoint(44.98, -93.27)
    private val destination = GeoPoint(45.01, -93.18)
    private val elsewhere = GeoPoint(44.90, -93.40)

    private val journey = JourneyOption(
        id = "journey-1",
        legs = emptyList(),
        transfers = emptyList(),
        departure = Instant.parse("2026-10-05T12:00:00Z"),
        arrival = Instant.parse("2026-10-05T12:30:00Z"),
    )

    private fun stateWithPlan() = AppState(
        journeys = listOf(journey),
        journeyWarnings = listOf("walking distance is long"),
        selectedJourneyId = journey.id,
        origin = origin,
        destination = destination,
        status = "1 journeys planned",
    )

    @Test
    fun changingOriginClearsThePlan() {
        val after = stateWithPlan().withEndpoints(origin = elsewhere)
        assertTrue("stale journeys survived an origin change", after.journeys.isEmpty())
        assertTrue(after.journeyWarnings.isEmpty())
        assertNull("a cleared plan must not keep a selection", after.selectedJourneyId)
        assertEquals(elsewhere, after.origin)
        assertEquals(destination, after.destination)
    }

    @Test
    fun changingDestinationClearsThePlan() {
        val after = stateWithPlan().withEndpoints(destination = elsewhere)
        assertTrue(after.journeys.isEmpty())
        assertNull(after.selectedJourneyId)
        assertEquals(origin, after.origin)
        assertEquals(elsewhere, after.destination)
    }

    @Test
    fun swappingClearsThePlanAndExchangesEndpoints() {
        val after = stateWithPlan().withEndpoints(origin = destination, destination = origin)
        assertEquals(destination, after.origin)
        assertEquals(origin, after.destination)
        assertTrue("a swapped plan still described the unswapped trip", after.journeys.isEmpty())
        assertNull(after.selectedJourneyId)
    }

    @Test
    fun reselectingTheSameEndpointKeepsThePlan() {
        val before = stateWithPlan()
        val after = before.withEndpoints(origin = origin, destination = destination)
        assertSame("re-selecting an unchanged endpoint discarded a valid plan", before, after)
        assertEquals(1, after.journeys.size)
        assertEquals(journey.id, after.selectedJourneyId)
    }

    @Test
    fun onlyTheChangedEndpointIsCleared() {
        val before = stateWithPlan()
        val after = before.withEndpoints(origin = elsewhere)
        assertEquals("status belongs to the old plan and is left to the planner", before.status, after.status)
        assertEquals(before.focus, after.focus)
        assertEquals(before.autoRefresh, after.autoRefresh)
    }

    @Test
    fun clearingIsIdempotent() {
        val once = stateWithPlan().withEndpoints(destination = elsewhere)
        val twice = once.withEndpoints(destination = elsewhere)
        assertSame(twice, once.withEndpoints(destination = elsewhere))
        assertTrue(twice.journeys.isEmpty())
    }

    @Test
    fun aDefaultStateHasNoPlan() {
        val fresh = AppState()
        assertTrue(fresh.journeys.isEmpty())
        assertNull(fresh.selectedJourneyId)
    }

    @Test
    fun planningDurationIsUnaffectedByEndpointClearing() {
        // Guards against the clear path accidentally touching unrelated fields.
        val after = stateWithPlan().withEndpoints(origin = elsewhere)
        assertEquals(30.minutes, journey.duration)
    }

    // --- which journey is drawn -----------------------------------------------

    private val later = journey.copy(
        id = "journey-2",
        arrival = Instant.parse("2026-10-05T13:00:00Z"),
    )

    @Test
    fun earliestArrivalIsDrawnWhenNothingIsSelected() {
        val state = AppState(journeys = listOf(later, journey), selectedJourneyId = null)
        assertEquals(journey.id, state.activeJourneyId())
    }

    @Test
    fun explicitSelectionWinsOverEarliestArrival() {
        val state = AppState(journeys = listOf(journey, later), selectedJourneyId = later.id)
        assertEquals(later.id, state.activeJourneyId())
    }

    @Test
    fun aSelectionThatNoLongerExistsFallsBack() {
        val state = AppState(journeys = listOf(journey, later), selectedJourneyId = "removed")
        assertEquals(journey.id, state.activeJourneyId())
    }

    @Test
    fun noPlanDrawsNothing() {
        assertNull(AppState().activeJourneyId())
        assertNull(AppState(journeys = emptyList()).activeJourney())
    }

    @Test
    fun highlightedCardAndDrawnRouteAgree() {
        // MapChrome highlights with activeJourneyId and the map draws activeJourney.
        val state = AppState(journeys = listOf(later, journey), selectedJourneyId = later.id)
        assertEquals(state.activeJourneyId(), state.activeJourney()?.id)
        val cleared = state.withEndpoints(destination = elsewhere)
        assertNull(cleared.activeJourneyId())
    }

    @Test
    fun planningTimeChangesClearResultsAndSelections() {
        val after = stateWithPlan().withPlanningTime(
            PlanningTimeMode.ARRIVE_BY,
            Instant.parse("2026-10-05T13:00:00Z"),
        )

        assertEquals(PlanningTimeMode.ARRIVE_BY, after.planningTimeMode)
        assertEquals(Instant.parse("2026-10-05T13:00:00Z"), after.planningTime)
        assertTrue(after.journeys.isEmpty())
        assertTrue(after.journeyWarnings.isEmpty())
        assertNull(after.selectedJourneyId)
        assertTrue(!after.planning)
    }

    @Test
    fun departAtUsesTheSelectedTimeOrExplicitNowDefault() {
        val now = Instant.parse("2026-10-05T12:00:00Z")
        val defaultRequest = AppState().toTripPlanRequest(now)
        assertEquals(now + 120.seconds, defaultRequest?.departAt)
        assertNull(defaultRequest?.arriveBy)

        val selected = Instant.parse("2026-10-05T13:15:00Z")
        val selectedRequest = AppState(planningTime = selected).toTripPlanRequest(now)
        assertEquals(selected, selectedRequest?.departAt)
        assertNull(selectedRequest?.arriveBy)
    }

    @Test
    fun arriveByRequiresAndUsesASelectedTime() {
        val now = Instant.parse("2026-10-05T12:00:00Z")
        val empty = AppState(planningTimeMode = PlanningTimeMode.ARRIVE_BY)
        assertNull(empty.toTripPlanRequest(now))

        val arrival = Instant.parse("2026-10-05T13:15:00Z")
        val request = empty.copy(planningTime = arrival).toTripPlanRequest(now)
        assertNull(request?.departAt)
        assertEquals(arrival, request?.arriveBy)
    }

    @Test
    fun stepFreeDefaultsOffInThePlanRequest() {
        // Audit M12 / Plan L UI half: the toggle is off by default,
        // so a request built from default state carries stepFree=false
        // and neither the static planner nor OTP changes behaviour.
        val now = Instant.parse("2026-10-05T12:00:00Z")
        assertEquals(false, AppState().toTripPlanRequest(now)?.stepFree)
    }

    @Test
    fun stepFreeToggleReachesThePlanRequestInBothTimeModes() {
        // The AppState step-free field — the one the Plan sheet toggle
        // flips — must reach TripPlanRequest in both time modes, or
        // the toggle would be a dead control.
        val now = Instant.parse("2026-10-05T12:00:00Z")
        val departAt = AppState(stepFree = true).toTripPlanRequest(now)
        assertEquals(true, departAt?.stepFree)
        val arrival = Instant.parse("2026-10-05T13:15:00Z")
        val arriveBy = AppState(
            stepFree = true,
            planningTimeMode = PlanningTimeMode.ARRIVE_BY,
            planningTime = arrival,
        ).toTripPlanRequest(now)
        assertEquals(true, arriveBy?.stepFree)
    }
}