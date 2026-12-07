package com.intellitrip.routing

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.gtfs.GtfsArchive
import com.intellitrip.gtfs.GtfsStaticParser
import com.intellitrip.gtfs.StopTimeIndexReader
import com.intellitrip.gtfs.StopTimeIndexWriter
import com.intellitrip.gtfs.StopTimeSink
import org.junit.Assume
import org.junit.AssumptionViolatedException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Plans the real Metro Transit feed through the disk stop-time index, which is the
 * path the app actually uses. The in-memory path is covered elsewhere; if the index
 * or its reverse lookup is wrong, the app plans nothing and says so as "0 journeys",
 * which is easy to miss without this test.
 *
 * Graceful skip (M20 / Plan S): only fetch/transport failures skip — a missing
 * fixture or an [IOException] while reading it aborts via a JUnit assumption
 * (reported as SKIPPED). Once bytes arrive, archive/decode/planner failures
 * still fail the test. In CI the fixture download step remains the hard
 * acquisition gate before tests run.
 *
 * Fetch it with:
 *   curl -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip
 */
class RealFeedPlanTimeTest {

    private fun fixtureCandidates(): List<File> {
        val override = System.getProperty("intellitrip.gtfs.fixture")
        return listOfNotNull(
            override?.let { File(it) },
            File("../gtfs-metro-transit.zip"),
        )
    }

    private fun parseFeed(payload: ByteArray, stopTimeSink: StopTimeSink?): com.intellitrip.gtfs.StaticFeed {
        val feedId = FeedId("metro-transit-regional")
        val files = GtfsArchive.read(payload).toMutableMap()
        val metadata = FeedMetadata(feedId, null, null, null, null, null, Clock.System.now(), null, null, null)
        return GtfsStaticParser.parse(feedId, files, metadata, stopTimeSink)
    }

    @Test
    fun plansOnRealFeedWithinLatencyBudget() {
        val file = fixtureFileOrSkip(fixtureCandidates())
        val payload = readFixtureBytesOrSkip(file)

        // Bytes-based index API (KMP): writer finishes to a pair of byte
        // images; the reader parses from bytes without a platform channel.
        val writer = StopTimeIndexWriter()
        val feedThroughSink = parseFeed(payload, StopTimeSink { writer.write(it) })
        check(feedThroughSink.stopTimes.isEmpty()) { "sink path should not retain stop times in memory" }
        val (dataBytes, indexBytes) = writer.finish()

        val feed = parseFeed(payload, StopTimeSink { })
        run {
            val reader = StopTimeIndexReader(indexBytes, dataBytes)
            assertTrue(reader.tripCount() > 1_000, "index holds ${reader.tripCount()} trips")
            assertTrue(reader.rowCount() > 10_000, "index holds ${reader.rowCount()} rows")

            val source = object : StopTimeSource {
                override fun stopTimesFor(trip: com.intellitrip.domain.TripKey) =
                    reader.stopTimesFor(trip) { stopId -> StopKey(feed.feedId, stopId) }

                override fun tripsServing(stop: StopKey) = reader.tripsServing(stop)
            }

            val network = RoutingNetwork(
                feedId = feed.feedId,
                metadata = feed.metadata,
                routes = feed.routes,
                stops = feed.stops,
                trips = feed.trips,
                stopTimes = emptyList(),
                stopTimeSource = source,
                transfers = feed.transfers,
            )

            // Diagnose rather than guess: an empty result here means the index lookup
            // or the reverse lookup is empty, not that the planner is wrong.
            val sampleOrigin = feed.stops.minByOrNull {
                com.intellitrip.routing.haversineMeters(GeoPoint(44.9765, -93.2650), it.location)
            }!!
            val serving = network.tripsServing(sampleOrigin.key)
            println("origin stop ${sampleOrigin.key}, ${serving.size} trips serve it")
            val firstTimes = serving.firstOrNull()?.let { network.stopTimesFor(it.key) } ?: emptyList()
            println("first trip has ${firstTimes.size} stop times, first=${firstTimes.firstOrNull()?.stopKey}")
            check(serving.isNotEmpty()) { "reverse index returned no trips for ${sampleOrigin.key}" }
            check(firstTimes.isNotEmpty()) { "stop-time index returned no rows for ${serving.first().key}" }

// The exact pair and transfer budget the app uses by default (AtlasHost.DEFAULT_LAT
            // and AppState.destination), so this fails if the app itself stops planning.
            // Midday rather than "now": late at night there is no service left in the
            // window, which would make the test pass or fail by time of day.
            val zone = TimeZone.of("America/Chicago")
            val today = Clock.System.now().toLocalDateTime(zone).date
            val midday = LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, 12, 0)
                .toInstant(zone)
            // The app's own default pair, so this covers what the user actually sees.
            val request = TripPlanRequest(
                origin = GeoPoint(44.9765, -93.2650),
                destination = GeoPoint(44.9580, -93.1560),
                departAt = midday,
                arriveBy = null,
                maxTransfers = 2,
            )

            val planner = StaticNetworkPlanner(network)

            fun planJourneys(departAt: Instant?): Int =
                (kotlinx.coroutines.runBlocking { planner.plan(request.copy(departAt = departAt)) }
                    as? com.intellitrip.contracts.ProviderResult.Success)?.data?.size ?: 0

            val middayJourneys = planJourneys(midday)
            val nowJourneys = planJourneys(Clock.System.now())
            println("midday=$middayJourneys journeys, now=$nowJourneys")
            // At 23:00 "no journeys" is the correct answer, so only the midday figure is
            // load-bearing. Asserting on "now" would make this test clock-dependent.
            assertTrue(middayJourneys > 0, "disk-index plan found no journeys at midday")

            repeat(2) { attempt ->
                val started = System.nanoTime()
                val result = kotlinx.coroutines.runBlocking { planner.plan(request) }
                val elapsedMs = (System.nanoTime() - started) / 1_000_000
                val success = result as? com.intellitrip.contracts.ProviderResult.Success
                println("plan #$attempt took ${elapsedMs}ms, ${success?.data?.size ?: 0} journeys")

                assertTrue(success != null, "expected a complete result, got ${result::class.simpleName}")
                // Room for a slow emulator or cold JVM; observed is roughly 1.5-3.5s,
                // against over a minute before the search was bounded.
                assertTrue(elapsedMs < 20_000, "planning took ${elapsedMs}ms, expected under 20s")
                assertTrue(success.data.isNotEmpty(), "disk-index plan found no journeys at midday")
            }
        }
    }

    // -- M20 / Plan S focused skip-guardrail tests ---------------------------

    @Test
    fun missingFixtureSkipsViaAssumption() {
        val missing = File("does-not-exist-${System.nanoTime()}.zip")
        assertFailsWith<AssumptionViolatedException> {
            fixtureFileOrSkip(listOf(missing))
        }
    }

    @Test
    fun unreadableFixtureSkipsViaAssumption() {
        val missing = File("does-not-exist-${System.nanoTime()}.zip")
        assertFailsWith<AssumptionViolatedException> {
            readFixtureBytesOrSkip(missing)
        }
    }

    @Test
    fun corruptPayloadFailsInsteadOfSkipping() {
        val error = assertFailsWith<Exception> {
            parseFeed("this is not a zip archive".encodeToByteArray(), StopTimeSink { })
        }
        assertTrue(
            error !is AssumptionViolatedException,
            "decode failures must fail the test, not skip it",
        )
    }
}

private const val LIVE_FEED_URL = "https://svc.metrotransit.org/mtgtfs/gtfs.zip"

/**
 * Returns the first existing fixture file, or aborts the test as SKIPPED via a
 * JUnit assumption. This is the ONLY skip path for a missing fixture
 * (transport/fetch failure); see [readFixtureBytesOrSkip].
 */
internal fun fixtureFileOrSkip(candidates: List<File>): File {
    candidates.firstOrNull { it.exists() }?.let { return it }
    val tried = candidates.joinToString { it.path }
    Assume.assumeTrue(
        "SKIPPED live-feed verification: no GTFS fixture available (tried: $tried); " +
            "fetch it with: curl -o gtfs-metro-transit.zip $LIVE_FEED_URL",
        false,
    )
    error("unreachable: failed assumption aborts the test")
}

/**
 * Reads fixture bytes, converting [IOException] (missing/unreadable/vanished
 * file — a fetch/transport failure) into a JUnit assumption abort (SKIPPED).
 * Bytes that ARE read flow into archive/decode/planning untouched, so those
 * failures still fail the test (M20 guardrail).
 */
internal fun readFixtureBytesOrSkip(file: File): ByteArray = try {
    file.readBytes()
} catch (e: IOException) {
    Assume.assumeTrue(
        "SKIPPED live-feed verification: could not read fixture ${file.path} " +
            "(${e.javaClass.simpleName}: ${e.message}); fetch it with: " +
            "curl -o gtfs-metro-transit.zip $LIVE_FEED_URL",
        false,
    )
    error("unreachable: failed assumption aborts the test")
}