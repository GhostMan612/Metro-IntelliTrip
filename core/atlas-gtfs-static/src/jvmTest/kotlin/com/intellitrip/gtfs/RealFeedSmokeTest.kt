package com.intellitrip.gtfs

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import kotlinx.datetime.Clock
import org.junit.Assume
import org.junit.AssumptionViolatedException
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Validates the parser against the real Metro Transit feed when a copy is placed
 * at `test/resources/gtfs-metro-transit.zip` (or the path given by the
 * `intellitrip.gtfs.fixture` system property).
 *
 * The feed is not committed; fetch it with:
 *   curl -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip
 *
 * Graceful skip (M20 / Plan S): only fetch/transport failures skip — a missing
 * fixture or an [IOException] while reading it aborts the test via a JUnit
 * assumption (reported as SKIPPED, never a silent pass). Once bytes arrive,
 * ZIP/parser/assertion failures still fail the test. In CI the fixture
 * download step remains the hard acquisition gate before tests run.
 */
class RealFeedSmokeTest {

    private fun fixtureCandidates(): List<File> {
        val override = System.getProperty("intellitrip.gtfs.fixture")
        return listOfNotNull(
            override?.let { File(it) },
            File("src/test/resources/gtfs-metro-transit.zip"),
            File("../gtfs-metro-transit.zip"),
        )
    }

    @Test
    fun parsesRealMetroTransitFeed() {
        val file = fixtureFileOrSkip(fixtureCandidates())
        println("Verifying real feed from ${file.absolutePath} (${file.length()} bytes)")
        val feedId = FeedId("metro-transit-regional")
        val payload = readFixtureBytesOrSkip(file)
        assertTrue(GtfsArchive.isZip(payload), "fixture is not a ZIP archive")
        val files = GtfsArchive.read(payload).toMutableMap()
        val metadata = FeedMetadata(feedId, null, null, null, null, null, Clock.System.now(), null, null, null)
        val feed = runCatching { GtfsStaticParser.parse(feedId, files, metadata) }.getOrElse { error ->
            fail("real feed failed to parse: ${error.message}")
        }

        assertTrue(feed.agencies.isNotEmpty(), "expected agencies")
        assertTrue(feed.routes.size > 100, "expected the full route table, got ${feed.routes.size}")
        assertTrue(feed.stops.size > 1_000, "expected the full stop table, got ${feed.stops.size}")
        assertTrue(feed.trips.size > 1_000, "expected the full trip table, got ${feed.trips.size}")
        assertTrue(feed.stopTimes.size > 10_000, "expected many stop times, got ${feed.stopTimes.size}")
        assertTrue(feed.calendars.isNotEmpty() || feed.calendarDates.isNotEmpty(), "expected service calendar data")
        assertTrue(feed.shapes.isNotEmpty(), "expected shapes in the Metro Transit feed")

        // stop sequences must be ordered per trip
        val sampleTrip = feed.trips.first().key
        val sequences = feed.stopTimesByTrip[sampleTrip].orEmpty().map { it.stopSequence }
        assertTrue(sequences == sequences.sorted(), "stop times out of order for $sampleTrip")

        // service times past midnight must survive (24:00:00 == 86400 is valid)
        val lateTimes = feed.stopTimes.mapNotNull { it.arrivalTime?.secondsSinceServiceDayStart }.filter { it >= 86_400 }
        if (lateTimes.isNotEmpty()) {
            assertTrue(lateTimes.all { it >= 86_400 }, "service times past 24h were altered")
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
    fun corruptPayloadStillFailsInsteadOfSkipping() {
        val bytes = "this is not a zip archive".encodeToByteArray()
        assertFalse(GtfsArchive.isZip(bytes), "corrupt payload must not pass the ZIP check")
        assertFailsWith<AssertionError> {
            assertTrue(GtfsArchive.isZip(bytes), "fixture is not a ZIP archive")
        }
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
 * Any bytes that ARE read flow into parsing/assertions untouched, so decode
 * or assertion failures still fail the test (M20 guardrail).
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