package com.intellitrip.gtfsrt

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.DataScope
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.LatLngBounds
import com.intellitrip.domain.RadiusFilter
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class PollingGtfsRealtimeClientTest {

    private val feedId = FeedId("metro-transit-regional")
    private val urls = PollingGtfsRealtimeClient.RealtimeFeedUrls(
        vehiclePositions = "https://svc.metrotransit.org/mtgtfs/vehiclepositions.pb",
        tripUpdates = "https://svc.metrotransit.org/mtgtfs/tripupdates.pb",
        alerts = "https://svc.metrotransit.org/mtgtfs/alerts.pb",
    )

    private val now = Instant.parse("2026-10-05T00:00:00Z")

    private fun fakeDecoder(feed: RtFeedMessage) = FeedDecoder { feed }

    private fun client(
        fetcher: GtfsRealtimeFetcher,
        decoder: FeedDecoder,
        backoff: Long = 1_000,
        now: Instant = this.now,
    ) = PollingGtfsRealtimeClient(
        feedId = feedId,
        urls = urls,
        fetcher = fetcher,
        pollIntervalMillis = 1_000,
        maxBackoffMillis = backoff,
        clock = { now },
        decoder = decoder,
    )

    /**
     * Trip-updates feed whose header is [ageSeconds] old at the test
     * clock: a frozen feed (fixed header timestamp, HTTP 200).
     */
    private fun tripUpdatesFeedWithHeaderAge(ageSeconds: Long) =
        RealtimeFixtures.tripUpdatesFeed().copy(
            headerTimestamp = RealtimeFixtures.FIXTURE_EPOCH_SECONDS - ageSeconds,
        )

    @Test
    fun emitsSuccessWithFreshness() = runTest {
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
        ).vehiclePositions().first()
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.Vehicle>>>(result)
        assertEquals(1, result.data.size)
        assertEquals("gtfs-realtime", result.freshness.providerId)
        assertTrue(result.freshness.age >= Duration.ZERO)
    }

    @Test
    fun emitsNetworkFailureWithoutCrashing() = runTest {
        val result = client(
            { throw RuntimeException("offline") },
            fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
        ).vehiclePositions().first()
        assertIs<ProviderResult.NetworkFailure>(result)
    }

    @Test
    fun emitsMalformedResponseForInvalidPayload() {
        runTest {
            val result = client(
                { RealtimeFixtures.malformedPayload() },
                FeedDecoder { throw GtfsRealtimeException("malformed") },
            ).tripUpdates().first()
            assertIs<ProviderResult.MalformedResponse>(result)
        }
    }

    @Test
    fun emitsAlerts() = runTest {
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(RealtimeFixtures.alertsFeed()),
        ).alerts().first()
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.ServiceAlert>>>(result)
        assertEquals(1, result.data.size)
    }

    @Test
    fun frozenFeedEmitsStaleSuccess() = runTest {
        // M8: a frozen feed (fixed header timestamp, HTTP 200) used to
        // arrive as a plain Success. Past the TTL it is StaleSuccess —
        // the first time any production provider emits it — while the
        // data is still delivered so consumers keep the last snapshot.
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(tripUpdatesFeedWithHeaderAge(121)),
        ).tripUpdates().first()
        assertIs<ProviderResult.StaleSuccess<List<com.intellitrip.domain.TripUpdate>>>(result)
        assertEquals(1, result.data.size)
        assertEquals(121, result.freshness.age.inWholeSeconds)
    }

    @Test
    fun feedAtExactlyTtlEmitsSuccess() = runTest {
        // The TTL boundary is inclusive, matching the per-update age
        // window (0..120 s) in DepartureRealtime.resolve: an age of
        // exactly 120 s is still fresh.
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(tripUpdatesFeedWithHeaderAge(120)),
        ).tripUpdates().first()
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(result)
    }

    @Test
    fun freshTripUpdatesFeedEmitsSuccess() = runTest {
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(RealtimeFixtures.tripUpdatesFeed()),
        ).tripUpdates().first()
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(result)
        assertEquals(1, result.data.size)
        assertEquals(Duration.ZERO, result.freshness.age)
    }

    @Test
    fun missingHeaderTimestampEmitsStaleSuccess() = runTest {
        // No header timestamp means unknowable age, and unknown age is
        // not fresh — the same rule the vehicle path uses (missing
        // timestamp -> DISTANT_PAST).
        val result = client(
            { RealtimeFixtures.malformedPayload() },
            fakeDecoder(RealtimeFixtures.tripUpdatesFeed().copy(headerTimestamp = 0)),
        ).tripUpdates().first()
        assertIs<ProviderResult.StaleSuccess<List<com.intellitrip.domain.TripUpdate>>>(result)
    }

    @Test
    fun staleSuccessDoesNotBackOff() = runTest {
        // A stale feed is still a successful fetch, so polling stays on
        // the normal interval: emissions at t=0, 1_000, 2_000. Had
        // StaleSuccess counted as a failure, the second gap would have
        // doubled (t=3_000 with the 120 s backoff cap used here).
        val results = async {
            client(
                { RealtimeFixtures.malformedPayload() },
                fakeDecoder(tripUpdatesFeedWithHeaderAge(121)),
                backoff = 120_000,
            ).tripUpdates().take(3).toList()
        }
        val collected = results.await()
        assertTrue(collected.all { it is ProviderResult.StaleSuccess<*> })
        assertEquals(2_000, testScheduler.currentTime)
    }

    @Test
    fun scopeFilterLimitsVehicles() = runTest {
        val mapper = GtfsRealtimeMapper(feedId)
        val vehicles = mapper.vehicles(RealtimeFixtures.vehiclePositionsFeed())
        val bounds = LatLngBounds(GeoPoint(0.0, 0.0), GeoPoint(10.0, 10.0))
        val scope = DataScope(null, null, null, null, bounds, null, null, 30.seconds, false, false)
        assertTrue(RealtimeScopeFilter.filter(vehicles, scope).isEmpty())

        val radiusScope = DataScope(null, null, null, null, null, RadiusFilter(GeoPoint(44.89, -93.19), 5_000.0), null, 30.seconds, false, false)
        assertEquals(1, RealtimeScopeFilter.filter(vehicles, radiusScope).size)
    }
}
