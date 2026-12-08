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
import kotlin.test.assertNull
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
        pollIntervalMillis: Long = 1_000,
        now: Instant = this.now,
        gateClock: (() -> Duration)? = null,
    ) = PollingGtfsRealtimeClient(
        feedId = feedId,
        urls = urls,
        fetcher = fetcher,
        pollIntervalMillis = pollIntervalMillis,
        clock = { now },
        decoder = decoder,
        gateClock = gateClock,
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
        // doubled to 2_000 (t=3_000) under `nextPollDelayMs`.
        val results = async {
            client(
                { RealtimeFixtures.malformedPayload() },
                fakeDecoder(tripUpdatesFeedWithHeaderAge(121)),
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

    // ---- Audit T2-m9: ETag / If-None-Match conditional polling --------------

    /** Records every conditional request and replays the scripted handler. */
    private class ScriptedFetcher(
        private val handler: (url: String, ifNoneMatch: String?) -> ConditionalFetchResult,
    ) : GtfsRealtimeFetcher {
        val requests = mutableListOf<Pair<String, String?>>()

        override fun fetch(url: String): ByteArray =
            throw UnsupportedOperationException("conditional polling must not call fetch()")

        override suspend fun fetchConditional(
            url: String,
            ifNoneMatch: String?,
        ): ConditionalFetchResult {
            requests += url to ifNoneMatch
            return handler(url, ifNoneMatch)
        }

        fun ifNoneMatchSeen(): List<String?> = requests.map { it.second }
    }

    private fun conditionalClient(
        fetcher: GtfsRealtimeFetcher,
        decoder: FeedDecoder,
        clock: () -> Instant,
    ) = PollingGtfsRealtimeClient(
        feedId = feedId,
        urls = urls,
        fetcher = fetcher,
        pollIntervalMillis = 1_000,
        clock = clock,
        decoder = decoder,
    )

    private fun modified(bytes: String, etag: String?) =
        ConditionalFetchResult.Modified(bytes.encodeToByteArray(), etag)

    @Test
    fun conditionalPollStoresEtagSkipsDecodeOn304AndRefreshesFreshness() = runTest {
        var current = now
        var calls = 0
        val fetcher = ScriptedFetcher { _, ifNoneMatch ->
            calls++
            if (calls == 1) {
                // Advance the device clock past the feed TTL after the
                // first poll: without the 304 reaffirmation the second
                // emission would be StaleSuccess on header age alone.
                current = now.plus(130.seconds)
                modified("feed-a", "\"v1\"")
            } else {
                ConditionalFetchResult.NotModified(etag = ifNoneMatch)
            }
        }
        var decodeCount = 0
        val decoder = FeedDecoder {
            decodeCount++
            RealtimeFixtures.tripUpdatesFeed()
        }
        val results = conditionalClient(fetcher, decoder) { current }.tripUpdates().take(2).toList()

        assertEquals(listOf(null, "\"v1\""), fetcher.ifNoneMatchSeen())
        assertEquals(1, decodeCount, "a 304 must not re-decode the cached payload")
        val first = assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[0])
        val second = assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[1])
        assertEquals(first.data, second.data)
        assertEquals(now.plus(130.seconds), second.freshness.fetchedAt)
    }

    @Test
    fun modifiedWithNewEtagUpdatesStoredValidator() = runTest {
        var calls = 0
        val outcomes = listOf(
            modified("feed-a", "\"v1\""),
            modified("feed-b", "\"v2\""),
            ConditionalFetchResult.NotModified(etag = null),
        )
        val fetcher = ScriptedFetcher { _, _ -> outcomes[calls++] }
        var decodeCount = 0
        val decoder = FeedDecoder { bytes ->
            decodeCount++
            if (bytes.decodeToString() == "feed-a") {
                RealtimeFixtures.tripUpdatesFeed()
            } else {
                RealtimeFixtures.tripUpdatesFeed().copy(entities = emptyList())
            }
        }
        val results = conditionalClient(fetcher, decoder) { now }.tripUpdates().take(3).toList()

        assertEquals(listOf(null, "\"v1\"", "\"v2\""), fetcher.ifNoneMatchSeen())
        assertEquals(2, decodeCount)
        assertTrue(results.all { it is ProviderResult.Success<*> })
        val last = assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[2])
        assertTrue(last.data.isEmpty(), "third emission must be the updated (empty) cached snapshot")
    }

    @Test
    fun modifiedWithoutEtagClearsStoredValidator() = runTest {
        var calls = 0
        val outcomes = listOf(
            modified("feed-a", "\"v1\""),
            modified("feed-b", null),
            modified("feed-a", "\"v3\""),
        )
        val fetcher = ScriptedFetcher { _, _ -> outcomes[calls++] }
        val results = conditionalClient(
            fetcher,
            fakeDecoder(RealtimeFixtures.tripUpdatesFeed()),
        ) { now }.tripUpdates().take(3).toList()

        assertEquals(listOf(null, "\"v1\"", null), fetcher.ifNoneMatchSeen())
        assertTrue(results.all { it is ProviderResult.Success<*> })
    }

    @Test
    fun notModifiedWithoutCachedSnapshotFailsClosedAndClearsEtag() = runTest {
        var calls = 0
        val outcomes = listOf(
            ConditionalFetchResult.NotModified(etag = "\"orphan\""),
            modified("feed-a", "\"v1\""),
        )
        val fetcher = ScriptedFetcher { _, _ -> outcomes[calls++] }
        var decodeCount = 0
        val decoder = FeedDecoder {
            decodeCount++
            RealtimeFixtures.tripUpdatesFeed()
        }
        val results = conditionalClient(fetcher, decoder) { now }.tripUpdates().take(2).toList()

        assertIs<ProviderResult.NetworkFailure>(results[0])
        assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[1])
        // The orphan 304 dropped the validator: second poll is unconditional.
        assertEquals(listOf(null, null), fetcher.ifNoneMatchSeen())
        assertEquals(1, decodeCount)
    }

    @Test
    fun transportFailurePreservesCachedSnapshotAndEtag() = runTest {
        var calls = 0
        val fetcher = ScriptedFetcher { _, _ ->
            when (calls++) {
                0 -> modified("feed-a", "\"v1\"")
                1 -> throw RuntimeException("offline")
                else -> ConditionalFetchResult.NotModified(etag = null)
            }
        }
        var decodeCount = 0
        val decoder = FeedDecoder {
            decodeCount++
            RealtimeFixtures.tripUpdatesFeed()
        }
        val results = conditionalClient(fetcher, decoder) { now }.tripUpdates().take(3).toList()

        assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[0])
        assertIs<ProviderResult.NetworkFailure>(results[1])
        val recovered = assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[2])
        assertEquals(listOf(null, "\"v1\"", "\"v1\""), fetcher.ifNoneMatchSeen())
        assertEquals(1, decodeCount)
        val first = assertIs<ProviderResult.Success<List<com.intellitrip.domain.TripUpdate>>>(results[0])
        assertEquals(first.data, recovered.data)
    }

    @Test
    fun etagsAreIsolatedPerFeedUrl() = runTest {
        val fetcher = ScriptedFetcher { url, ifNoneMatch ->
            when (url) {
                urls.vehiclePositions ->
                    if (ifNoneMatch == "\"veh-1\"") {
                        ConditionalFetchResult.NotModified(etag = "\"veh-1\"")
                    } else {
                        modified("vehicles", "\"veh-1\"")
                    }
                urls.tripUpdates ->
                    if (ifNoneMatch == "\"trip-1\"") {
                        ConditionalFetchResult.NotModified(etag = "\"trip-1\"")
                    } else {
                        modified("trips", "\"trip-1\"")
                    }
                else -> error("unexpected url $url")
            }
        }
        val decoder = FeedDecoder { bytes ->
            if (bytes.decodeToString() == "vehicles") {
                RealtimeFixtures.vehiclePositionsFeed()
            } else {
                RealtimeFixtures.tripUpdatesFeed()
            }
        }
        val client = conditionalClient(fetcher, decoder) { now }

        client.vehiclePositions().first()
        client.tripUpdates().first()
        client.vehiclePositions().first()
        client.tripUpdates().first()

        assertEquals(
            listOf(urls.vehiclePositions, urls.tripUpdates, urls.vehiclePositions, urls.tripUpdates),
            fetcher.requests.map { it.first },
        )
        assertEquals(listOf(null, null, "\"veh-1\"", "\"trip-1\""), fetcher.ifNoneMatchSeen())
    }

    @Test
    fun etagHeaderLookupIsCaseInsensitive() {
        assertEquals("\"v1\"", conditionalEtag(mapOf("eTaG" to "\"v1\"")))
        assertEquals("\"v1\"", conditionalEtag(mapOf("ETag" to "\"v1\"")))
        assertNull(conditionalEtag(mapOf("ETag" to "  ")))
        assertNull(conditionalEtag(emptyMap()))
    }

    // ---- REA R5/R6: failure-kind-split backoff + fail-fast 429 gate --------------

    @Test
    fun nextPollDelayReturnsIntervalWithNoFailures() {
        assertEquals(10_000L, nextPollDelayMs(0, 10_000L))
        assertEquals(10_000L, nextPollDelayMs(-1, 10_000L))
        assertEquals(10_000L, nextPollDelayMs(0, 10_000L, rateLimited = true))
    }

    @Test
    fun nextPollDelayStartsTransientRetriesAtOneSecondThenDoubles() {
        assertEquals(1_000L, nextPollDelayMs(1, 10_000L))
        assertEquals(2_000L, nextPollDelayMs(2, 10_000L))
        assertEquals(4_000L, nextPollDelayMs(3, 10_000L))
    }

    @Test
    fun nextPollDelayStartsRateLimitedRetriesAtTheInterval() {
        // A 429 adds no load beyond healthy polling: the first retry waits the full
        // interval, then doubles — never the prompt 1 s transient retry.
        assertEquals(10_000L, nextPollDelayMs(1, 10_000L, rateLimited = true))
        assertEquals(20_000L, nextPollDelayMs(2, 10_000L, rateLimited = true))
        assertEquals(40_000L, nextPollDelayMs(3, 10_000L, rateLimited = true))
    }

    @Test
    fun nextPollDelayCapsAtEightTimesTheInterval() {
        // 1 s × 2^6 = 64 s at 7 failures — still under the 80 s cap; the cap binds
        // first at 8 failures (1 s × 2^7 = 128 s → 80 s).
        assertEquals(64_000L, nextPollDelayMs(7, 10_000L))
        assertEquals(80_000L, nextPollDelayMs(8, 10_000L))
        assertEquals(80_000L, nextPollDelayMs(100, 10_000L))
        assertEquals(80_000L, nextPollDelayMs(100, 10_000L, rateLimited = true))
        assertEquals(80_000L, nextPollDelayMs(Int.MAX_VALUE, 10_000L))
    }

    @Test
    fun rateLimitedFetchEmitsRateLimitedNotNetworkFailure() = runTest {
        // REA R6: a real 429 reaches the client as RateLimited (carrying the server's
        // Retry-After when sent), never as a generic NetworkFailure.
        val result = client(
            { throw RateLimitedException(5.seconds) },
            fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
        ).vehiclePositions().first()
        val limited = assertIs<ProviderResult.RateLimited>(result)
        assertEquals(5.seconds, limited.retryAfter)
    }

    @Test
    fun secondFeedFailsFastWhileGateIsClosedWithoutTouchingNetwork() = runTest {
        // REA R6: one client's three polls share one gate. A 429 on trip updates closes it;
        // a vehicle-positions poll immediately after fails fast — the fetcher is never
        // called for it — and reports RateLimited with the gate's remaining closed time.
        var fetches = 0
        val fetcher = GtfsRealtimeFetcher { url ->
            fetches++
            if (url == urls.tripUpdates) throw RateLimitedException(null)
            RealtimeFixtures.malformedPayload()
        }
        val testClient = client(fetcher, fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()))
        val tripResult = testClient.tripUpdates().first()
        assertIs<ProviderResult.RateLimited>(tripResult)
        assertEquals(1, fetches)
        val vehicleResult = testClient.vehiclePositions().first()
        val limited = assertIs<ProviderResult.RateLimited>(vehicleResult)
        assertEquals(1, fetches, "the gated poll must not touch the network")
        val retryAfter = limited.retryAfter
        assertTrue(retryAfter != null && retryAfter.isPositive())
        assertTrue(retryAfter!! <= RateLimitGate.COOLDOWN)
    }

    @Test
    fun transientFailuresRetryPromptlyThenDouble() = runTest {
        // REA R5: a dropped connection retries first after 1 s, then 2 s — the failed poll
        // may be a session's first, with nothing on screen yet.
        val results = async {
            client(
                { throw RuntimeException("offline") },
                fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
            ).vehiclePositions().take(3).toList()
        }
        val collected = results.await()
        assertTrue(collected.all { it is ProviderResult.NetworkFailure })
        assertEquals(3_000, testScheduler.currentTime)
    }

    @Test
    fun rateLimitedFailuresWaitTheIntervalBeforeRetrying() = runTest {
        // REA R5: with a 10 s poll interval, a 429 waits the full interval before the first
        // retry (t=10_000), then doubles — never the prompt 1 s transient retry.
        val results = async {
            client(
                { throw RateLimitedException(null) },
                fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
                pollIntervalMillis = 10_000,
            ).vehiclePositions().take(3).toList()
        }
        val collected = results.await()
        assertTrue(collected.all { it is ProviderResult.RateLimited })
        assertEquals(30_000, testScheduler.currentTime)
    }

    @Test
    fun rateLimitedLatchHoldsThroughLaterTransientFailures() = runTest {
        // REA R5 (OBA `pollWithBackoff`): once a 429 has happened since the last success, a
        // later non-429 failure keeps the longer backoff — a timeout doesn't mean the
        // refusal has lifted. 429 at t=0 (retry at 10 s), then a dropped connection at
        // t=10 s (retry at 20 s, not the 1 s transient retry). The gate clock is driven
        // past the cooldown on every fetch so the gate never masks the latch.
        var calls = 0
        var gateNow = Duration.ZERO
        val fetcher = GtfsRealtimeFetcher {
            calls++
            gateNow += 11.seconds
            if (calls == 1) throw RateLimitedException(null)
            throw RuntimeException("offline")
        }
        val results = async {
            client(
                fetcher,
                fakeDecoder(RealtimeFixtures.vehiclePositionsFeed()),
                pollIntervalMillis = 10_000,
                gateClock = { gateNow },
            ).vehiclePositions().take(3).toList()
        }
        val collected = results.await()
        assertIs<ProviderResult.RateLimited>(collected[0])
        assertIs<ProviderResult.NetworkFailure>(collected[1])
        assertIs<ProviderResult.NetworkFailure>(collected[2])
        assertEquals(30_000, testScheduler.currentTime)
    }
}
