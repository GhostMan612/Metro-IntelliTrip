package com.intellitrip.routing

import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.TripPlanRequest
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration

/**
 * Covers the hybrid policy: local answers first, remote only fills genuine gaps, and
 * a failure is reported rather than silently absorbed.
 */
class HybridRoutingProviderTest {

    private val request = TripPlanRequest(
        origin = GeoPoint(44.9765, -93.2650),
        destination = GeoPoint(44.9580, -93.1560),
        departAt = null,
        arriveBy = null,
        maxTransfers = 1,
    )

    private fun journey(id: String) = JourneyOption(
        id = id,
        legs = emptyList(),
        transfers = emptyList(),
        departure = Instant.parse("2026-10-05T13:00:00Z"),
        arrival = Instant.parse("2026-10-05T13:30:00Z"),
    )

    private class Stub(
        private val result: com.intellitrip.contracts.ProviderResult<List<JourneyOption>>,
        override val providerId: String = "stub",
    ) : com.intellitrip.contracts.RoutingProvider {
        var calls = 0
        override suspend fun plan(request: TripPlanRequest) = result.also { calls++ }
    }

    @Test
    fun localResultsShortCircuitTheRemote() = runBlocking {
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                listOf(journey("local-1")),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "stub",
                ),
            )
        )
        val remote = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                listOf(journey("remote-1")),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "stub",
                ),
            )
        )
        val result = HybridRoutingProvider(local, remote).plan(request)
        assertEquals(1, local.calls)
        // The whole point: no user coordinates leave the device when local can answer.
        assertEquals(0, remote.calls)
        assertEquals(listOf("local-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun remoteCoversWhatLocalCannot() = runBlocking {
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.PartialResult(
                data = emptyList(),
                missing = listOf("cross-agency-unavailable"),
                freshness = com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "stub",
                ),
            )
        )
        val remote = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                listOf(journey("remote-1")),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "otp",
                ),
            )
        )
        val result = HybridRoutingProvider(local, remote).plan(request)
        assertEquals(1, remote.calls)
        assertEquals(listOf("remote-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun bothEmptyReportsBothGaps() = runBlocking {
        val fresh = com.intellitrip.contracts.FreshnessMetadata(
            Clock.System.now(), Clock.System.now(),
            Duration.ZERO, "stub",
        )
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.PartialResult(
                emptyList(), listOf("cross-agency-unavailable"), fresh,
            )
        )
        val remote = Stub(com.intellitrip.contracts.ProviderResult.Success(emptyList(), fresh))
        val result = HybridRoutingProvider(local, remote).plan(request)
        assertTrue(
            result.missingOrNull().contains("remote-routing-no-result"),
            "expected the remote gap recorded, got ${result.missingOrNull()}",
        )
    }

    @Test
    fun remoteFailureStillReturnsLocalData() = runBlocking {
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                listOf(journey("local-1")),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "stub",
                ),
            )
        )
        // A remote that throws must not take the whole plan down.
        val remote = object : com.intellitrip.contracts.RoutingProvider {
            override val providerId: String = "broken"
            override suspend fun plan(request: TripPlanRequest): com.intellitrip.contracts.ProviderResult<List<JourneyOption>> =
                throw IllegalStateException("remote down")
        }
        val result = HybridRoutingProvider(local, remote).plan(request)
        assertEquals(listOf("local-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun remoteFailureWithNoLocalDataDegradesToPartial() = runBlocking {
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.PartialResult(
                emptyList(), listOf("no-local-result"),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "stub",
                ),
            )
        )
        val remote = object : com.intellitrip.contracts.RoutingProvider {
            override val providerId: String = "broken"
            override suspend fun plan(request: TripPlanRequest): com.intellitrip.contracts.ProviderResult<List<JourneyOption>> =
                throw IllegalStateException("remote down")
        }
        val result = HybridRoutingProvider(local, remote).plan(request)
        // Not a Success: an empty success would read as "no trips exist".
        assertTrue(
            result is com.intellitrip.contracts.ProviderResult.PartialResult,
            "expected PartialResult, got ${result::class.simpleName}",
        )
        assertTrue(result.dataOrEmpty().isEmpty())
    }

    @Test
    fun remoteFallbackCanBeDisabledForStrictOfflineMode() = runBlocking {
        val fresh = com.intellitrip.contracts.FreshnessMetadata(
            Clock.System.now(), Clock.System.now(),
            Duration.ZERO, "stub",
        )
        val local = Stub(
            com.intellitrip.contracts.ProviderResult.PartialResult(
                emptyList(), listOf("no-local-result"), fresh,
            )
        )
        val remote = Stub(com.intellitrip.contracts.ProviderResult.Success(listOf(journey("r")), fresh))
        val result = HybridRoutingProvider(local, remote, remoteFallback = false).plan(request)
        assertEquals(0, remote.calls)
        assertTrue(result.dataOrEmpty().isEmpty())
    }

    // R8: the optional local fallback (GraphHopper) sits between local and
    // remote. It is on-device, so it is tried even in strict offline mode,
    // and a failing fallback must never take the remote down with it.

    private fun emptyPartial(id: String): com.intellitrip.contracts.ProviderResult<List<JourneyOption>> =
        com.intellitrip.contracts.ProviderResult.PartialResult(
            emptyList(),
            listOf("no-local-result"),
            com.intellitrip.contracts.FreshnessMetadata(
                Clock.System.now(), Clock.System.now(),
                Duration.ZERO, id,
            ),
        )

    private fun success(id: String, journeyId: String) = Stub(
        com.intellitrip.contracts.ProviderResult.Success(
            listOf(journey(journeyId)),
            com.intellitrip.contracts.FreshnessMetadata(
                Clock.System.now(), Clock.System.now(),
                Duration.ZERO, id,
            ),
        ),
        providerId = id,
    )

    @Test
    fun localFallbackCoversWhatLocalCannot() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fallback = success("graphhopper", "fallback-1")
        val remote = success("otp", "remote-1")
        val result = HybridRoutingProvider(local, remote, localFallback = fallback).plan(request)
        assertEquals(1, fallback.calls)
        // The remote is never reached: the fallback answered on-device.
        assertEquals(0, remote.calls)
        assertEquals(listOf("fallback-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun localFallbackEmptyFallsThroughToRemote() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fallback = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                emptyList(),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "graphhopper",
                ),
            ),
            providerId = "graphhopper",
        )
        val remote = success("otp", "remote-1")
        val result = HybridRoutingProvider(local, remote, localFallback = fallback).plan(request)
        assertEquals(1, remote.calls)
        assertEquals(listOf("remote-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun localFallbackGapIsRecordedWhenNothingAnswers() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fallback = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                emptyList(),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "graphhopper",
                ),
            ),
            providerId = "graphhopper",
        )
        val remote = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                emptyList(),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "otp",
                ),
            ),
            providerId = "otp",
        )
        val result = HybridRoutingProvider(local, remote, localFallback = fallback).plan(request)
        assertTrue(result is com.intellitrip.contracts.ProviderResult.PartialResult)
        assertTrue(
            result.missingOrNull().contains("graphhopper-no-result"),
            "expected the fallback gap recorded, got ${result.missingOrNull()}",
        )
        assertTrue(result.missingOrNull().contains("remote-routing-no-result"))
    }

    @Test
    fun localFallbackStaysAvailableInStrictOfflineMode() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fallback = success("graphhopper", "fallback-1")
        val remote = success("otp", "remote-1")
        val result = HybridRoutingProvider(
            local, remote, remoteFallback = false, localFallback = fallback,
        ).plan(request)
        // Strict offline gates the remote only: the on-device fallback still runs.
        assertEquals(1, fallback.calls)
        assertEquals(0, remote.calls)
        assertEquals(listOf("fallback-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun localFallbackFailureStillReachesRemote() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fallback = object : com.intellitrip.contracts.RoutingProvider {
            override val providerId: String = "graphhopper"
            override suspend fun plan(request: TripPlanRequest): com.intellitrip.contracts.ProviderResult<List<JourneyOption>> =
                throw IllegalStateException("fallback down")
        }
        val remote = success("otp", "remote-1")
        val result = HybridRoutingProvider(local, remote, localFallback = fallback).plan(request)
        assertEquals(listOf("remote-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun localResultsShortCircuitTheLocalFallbackToo() = runBlocking {
        val local = success("stub", "local-1")
        val fallback = success("graphhopper", "fallback-1")
        val remote = success("otp", "remote-1")
        val result = HybridRoutingProvider(local, remote, localFallback = fallback).plan(request)
        assertEquals(0, fallback.calls)
        assertEquals(0, remote.calls)
        assertEquals(listOf("local-1"), result.dataOrEmpty().map { it.id })
    }

    // R9: second online leg (MOTIS/Transitous). It runs only after the first
    // remote yields nothing, and is gated by the same remoteFallback flag.

    @Test
    fun secondaryRemoteCoversWhatPrimaryRemoteCannot() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val remote = Stub(
            com.intellitrip.contracts.ProviderResult.Success(
                emptyList(),
                com.intellitrip.contracts.FreshnessMetadata(
                    Clock.System.now(), Clock.System.now(),
                    Duration.ZERO, "otp",
                ),
            ),
            providerId = "otp",
        )
        val secondary = success("motis-transitous", "motis-1")
        val result = HybridRoutingProvider(local, remote, secondaryRemote = secondary).plan(request)
        assertEquals(1, remote.calls)
        assertEquals(1, secondary.calls)
        assertEquals(listOf("motis-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun secondaryRemoteNotTriedWhenPrimaryRemoteAnswers() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val remote = success("otp", "remote-1")
        val secondary = success("motis-transitous", "motis-1")
        val result = HybridRoutingProvider(local, remote, secondaryRemote = secondary).plan(request)
        assertEquals(1, remote.calls)
        assertEquals(0, secondary.calls)
        assertEquals(listOf("remote-1"), result.dataOrEmpty().map { it.id })
    }

    @Test
    fun secondaryRemoteGatedByStrictOfflineMode() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val remote = success("otp", "remote-1")
        val secondary = success("motis-transitous", "motis-1")
        val result = HybridRoutingProvider(
            local, remote, remoteFallback = false, secondaryRemote = secondary,
        ).plan(request)
        // Strict offline gates both remotes: neither is consulted.
        assertEquals(0, remote.calls)
        assertEquals(0, secondary.calls)
        assertTrue(result is com.intellitrip.contracts.ProviderResult.PartialResult)
    }

    @Test
    fun bothRemotesEmptyRecordsBothGaps() = runBlocking {
        val local = Stub(emptyPartial("stub"))
        val fresh = com.intellitrip.contracts.FreshnessMetadata(
            Clock.System.now(), Clock.System.now(),
            Duration.ZERO, "stub",
        )
        val remote = Stub(
            com.intellitrip.contracts.ProviderResult.Success(emptyList(), fresh),
            providerId = "otp",
        )
        val secondary = Stub(
            com.intellitrip.contracts.ProviderResult.Success(emptyList(), fresh),
            providerId = "motis-transitous",
        )
        val result = HybridRoutingProvider(local, remote, secondaryRemote = secondary).plan(request)
        assertTrue(result is com.intellitrip.contracts.ProviderResult.PartialResult)
        assertTrue(
            result.missingOrNull().contains("remote-routing-no-result"),
            "expected the primary remote gap recorded, got ${result.missingOrNull()}",
        )
        assertTrue(
            result.missingOrNull().contains("motis-transitous-no-result"),
            "expected the secondary remote gap recorded, got ${result.missingOrNull()}",
        )
    }
}