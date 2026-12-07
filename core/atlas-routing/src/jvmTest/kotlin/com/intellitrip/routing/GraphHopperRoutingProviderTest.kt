package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.Leg
import com.intellitrip.domain.TripPlanRequest
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * Covers the GraphHopper adapter's mapping: one routed walk becomes one
 * street-routed [Leg.WalkLeg], and every engine failure degrades to
 * [ProviderResult.Unavailable] rather than a crash or a fake journey.
 *
 * The real engine ([RealGraphHopperEngine]) is NOT exercised here: it needs
 * an OSM extract or a prebuilt graph on disk, and neither ships in-repo.
 * Its wiring (`setOSMFile`, `setGraphHopperLocation`, `load` / `importOrLoad`,
 * `route(GHRequest)`, `close`) is verified against GraphHopper HEAD 4a0064b4
 * and the published 12.0-pre2 artifact by reading, not by running — see the
 * PR body. A device leg with a Twin Cities extract is the open follow-up.
 */
class GraphHopperRoutingProviderTest {

    private val request = TripPlanRequest(
        origin = GeoPoint(44.9765, -93.2650),
        destination = GeoPoint(44.9580, -93.1560),
        departAt = Instant.parse("2026-10-05T13:00:00Z"),
        arriveBy = null,
        maxTransfers = 1,
    )

    @Test
    fun routedWalkBecomesOneStreetRoutedLeg() = runBlocking {
        val provider = GraphHopperRoutingProvider(
            engine = { _, _, _, _ -> GraphHopperRoute(timeMillis = 600_000, distanceMeters = 800.0) },
        )
        assertEquals("graphhopper", provider.providerId)

        val result = provider.plan(request)
        assertTrue(result is ProviderResult.Success, "expected Success, got ${result::class.simpleName}")
        assertEquals("graphhopper", result.freshness.providerId)

        val journeys = result.data
        assertEquals(1, journeys.size)
        val journey = journeys.single()
        assertEquals(request.departAt, journey.departure)
        assertEquals(request.departAt!! + 600_000.milliseconds, journey.arrival)
        assertTrue(journey.transfers.isEmpty())

        assertEquals(1, journey.legs.size)
        val leg = journey.legs.single()
        assertTrue(leg is Leg.WalkLeg, "expected a WalkLeg, got ${leg::class.simpleName}")
        assertEquals(request.origin, leg.from)
        assertEquals(request.destination, leg.to)
        assertEquals(800.0, leg.meters)
        assertEquals(600_000.milliseconds, leg.duration)
        // The point of this provider: a street-routed walk, not a radius walk.
        assertEquals(false, leg.isStraightLine)
    }

    @Test
    fun noRouteIsUnavailable() = runBlocking {
        val provider = GraphHopperRoutingProvider(engine = { _, _, _, _ -> null })
        val result = provider.plan(request)
        assertTrue(result is ProviderResult.Unavailable, "expected Unavailable, got ${result::class.simpleName}")
    }

    @Test
    fun engineFailureIsUnavailableNotACrash() = runBlocking {
        val provider = GraphHopperRoutingProvider(
            engine = { _, _, _, _ -> throw IllegalStateException("graph not loaded") },
        )
        val result = provider.plan(request)
        assertTrue(result is ProviderResult.Unavailable, "expected Unavailable, got ${result::class.simpleName}")
    }

    @Test
    fun walkBeyondMaxWalkMetersIsUnavailable() = runBlocking {
        // 3,000 m routed walk against the request's 2,000 m limit: not
        // offered, and reported as unavailable rather than silently clipped.
        val provider = GraphHopperRoutingProvider(
            engine = { _, _, _, _ -> GraphHopperRoute(timeMillis = 2_700_000, distanceMeters = 3_000.0) },
        )
        val result = provider.plan(request)
        assertTrue(result is ProviderResult.Unavailable, "expected Unavailable, got ${result::class.simpleName}")
    }

    @Test
    fun departAtDefaultsToNow() = runBlocking {
        val before = Clock.System.now()
        val provider = GraphHopperRoutingProvider(
            engine = { _, _, _, _ -> GraphHopperRoute(timeMillis = 60_000, distanceMeters = 100.0) },
        )
        val result = provider.plan(request.copy(departAt = null))
        val after = Clock.System.now()
        assertTrue(result is ProviderResult.Success, "expected Success, got ${result::class.simpleName}")
        val journey = result.data.single()
        assertTrue(journey.departure >= before, "departure ${journey.departure} predates the call")
        assertTrue(journey.departure <= after, "departure ${journey.departure} postdates the call")
        assertEquals(journey.departure + 60_000.milliseconds, journey.arrival)
    }
}
