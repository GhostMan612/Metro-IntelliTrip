// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.gtfs.GtfsArchive
import com.intellitrip.gtfs.GtfsStaticParser
import com.intellitrip.gtfs.StopTimeIndexReader
import com.intellitrip.gtfs.StopTimeIndexWriter
import com.intellitrip.gtfs.StopTimeSink
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assume
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D1/D5 Phase A baseline measurement on the live Metro Transit feed:
 * exact pattern counts/sizes, exact STIDX v4 bytes vs projected v5 CSR
 * bytes, and baseline `StaticNetworkPlanner` latency over a deterministic
 * OD corpus. Prints `MEASUREMENT ...` lines (asserted structurally here;
 * the verbatim numbers are recorded in ADR-008) so Phase B/C have
 * hard before/after figures.
 *
 * Skip guardrail (M20/Plan S): a missing fixture or a transport-level
 * read failure aborts via JUnit assumption (SKIPPED). Once bytes arrive,
 * parse/assert failures still fail.
 */
class LiveFeedBaselineMeasurementTest {

    private fun fixtureCandidates(): List<File> {
        val override = System.getProperty("intellitrip.gtfs.fixture")
        return listOfNotNull(
            override?.let { File(it) },
            File("../gtfs-metro-transit.zip"),
        )
    }

    private fun fixtureFileOrSkip(): File {
        val candidates = fixtureCandidates()
        candidates.firstOrNull { it.exists() }?.let { return it }
        Assume.assumeTrue(
            "SKIPPED live-feed baseline measurement: no GTFS fixture available " +
                "(tried: ${candidates.joinToString { it.path }}); fetch it with: " +
                "curl -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip",
            false,
        )
        error("unreachable: failed assumption aborts the test")
    }

    private fun readFixtureBytesOrSkip(file: File): ByteArray = try {
        file.readBytes()
    } catch (e: IOException) {
        Assume.assumeTrue(
            "SKIPPED live-feed baseline measurement: could not read fixture ${file.path} " +
                "(${e.javaClass.simpleName}: ${e.message})",
            false,
        )
        error("unreachable: failed assumption aborts the test")
    }

    private fun stats(values: List<Int>): String {
        if (values.isEmpty()) return "n/a"
        val sorted = values.sorted()
        return "min=${sorted.first()} median=${percentile(sorted, 50)} " +
            "p95=${percentile(sorted, 95)} max=${sorted.last()}"
    }

    private fun percentile(sorted: List<Int>, percent: Int): Int {
        if (sorted.isEmpty()) return 0
        val index = (ceil(sorted.size * percent / 100.0).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[index]
    }

    private fun statsMs(values: List<Long>): String {
        val sorted = values.sorted()
        fun at(p: Int): Long {
            if (sorted.isEmpty()) return 0
            return sorted[(ceil(sorted.size * p / 100.0).toInt() - 1).coerceIn(0, sorted.lastIndex)]
        }
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        }
        return "minMs=${sorted.first()} medianMs=$median p95Ms=${at(95)} maxMs=${sorted.last()}"
    }

    @Test
    fun measuresLiveFeedPatternsSizesAndPlannerLatency() {
        val file = fixtureFileOrSkip()
        val feedId = FeedId("metro-transit-regional")
        val payload = readFixtureBytesOrSkip(file)
        assertTrue(GtfsArchive.isZip(payload), "fixture is not a ZIP archive")

        val writer = StopTimeIndexWriter()
        val metadata = FeedMetadata(
            feedId, null, null, null, null, null, Clock.System.now(), null, null, null,
        )
        // Indexed parse first (streamed into the v4 writer, retains no rows),
        // then an in-memory parse for pattern grouping (the sink above is
        // what the app path uses; grouping needs the retained rows).
        GtfsStaticParser.parse(
            feedId,
            GtfsArchive.read(payload).toMutableMap(),
            metadata,
            StopTimeSink { writer.write(it) },
        )
        val (dataBytes, indexBytes) = writer.finish()
        val feed = GtfsStaticParser.parse(
            feedId,
            GtfsArchive.read(payload).toMutableMap(),
            metadata,
        )

        // --- Pattern structure -------------------------------------------
        val timesByTrip = feed.stopTimes.groupBy { it.tripKey }
        val routeByTrip = feed.trips.associate { it.key to it.routeKey }
        fun orderedStops(tripKey: TripKey): List<String> =
            timesByTrip[tripKey].orEmpty().sortedBy { it.stopSequence }.map { it.stopKey.stopId }

        val byRouteAndStops = mutableMapOf<Pair<String, List<String>>, MutableList<TripKey>>()
        val byStopsOnly = mutableMapOf<List<String>, MutableList<TripKey>>()
        for (trip in feed.trips) {
            val stops = orderedStops(trip.key)
            if (stops.isEmpty()) continue
            byRouteAndStops.getOrPut(routeByTrip.getValue(trip.key).routeId to stops) { mutableListOf() } += trip.key
            byStopsOnly.getOrPut(stops) { mutableListOf() } += trip.key
        }
        val patternLengths = byRouteAndStops.keys.map { it.second.size }
        val tripsPerPattern = byRouteAndStops.values.map { it.size }

        val table = PatternTable.build(feed.trips, feed.stopTimes)
        assertEquals(
            byRouteAndStops.size,
            table.patterns.size,
            "PatternTable grouping must match the direct grouping count",
        )

        // --- STIDX v4 exact bytes vs projected v5 CSR bytes --------------
        val distinctStops = feed.stops.map { it.key.stopId }.distinct()
        val distinctTrips = feed.trips.map { it.key.tripId }.distinct()
        val distinctRoutes = feed.routes.map { it.key.routeId }.distinct()
        val patternEdges = byRouteAndStops.keys.sumOf { (_, stops) ->
            stops.toSet().size
        }
        val rows = feed.stopTimes.size
        val stopDictBytes = distinctStops.sumOf { 4L + it.encodeToByteArray().size }
        val tripDictBytes = distinctTrips.sumOf { 4L + it.encodeToByteArray().size }
        val routeDictBytes = distinctRoutes.sumOf { 4L + it.encodeToByteArray().size }
        val patternCsrBytes = (byRouteAndStops.size + 1) * 4L + patternLengths.sum() * 4L
        val stopToPatternCsrBytes = (distinctStops.size + 1) * 4L + patternEdges * 4L
        val tripColumnBytes = rows * (4L + 4L + 4L + 1L)
        val tripPatternBytes = distinctTrips.size * 4L
        val projectedV5Bytes = stopDictBytes + tripDictBytes + routeDictBytes +
            patternCsrBytes + stopToPatternCsrBytes + tripColumnBytes + tripPatternBytes + 4096L

        println(
            "MEASUREMENT feed stops=${feed.stops.size} routes=${feed.routes.size} " +
                "trips=${feed.trips.size} stopTimes=$rows"
        )
        println(
            "MEASUREMENT patterns routeAware=${byRouteAndStops.size} stopsOnly=${byStopsOnly.size}"
        )
        println("MEASUREMENT patternStops ${stats(patternLengths)}")
        println("MEASUREMENT tripsPerPattern ${stats(tripsPerPattern)}")
        println(
            "MEASUREMENT stidxV4 dataBytes=${dataBytes.size} indexBytes=${indexBytes.size} " +
                "total=${dataBytes.size + indexBytes.size}"
        )
        println(
            "MEASUREMENT stidxV5Projected total=$projectedV5Bytes stopDict=$stopDictBytes " +
                "tripDict=$tripDictBytes routeDict=$routeDictBytes patternCsr=$patternCsrBytes " +
                "stopToPatternCsr=$stopToPatternCsrBytes tripColumns=$tripColumnBytes " +
                "tripPatternIds=$tripPatternBytes headerAllowance=4096"
        )

        // --- Baseline planner latency over a deterministic OD corpus -----
        val reader = StopTimeIndexReader(indexBytes, dataBytes)
        val source = object : StopTimeSource {
            override fun stopTimesFor(trip: TripKey) =
                reader.stopTimesFor(trip) { stopId -> StopKey(feedId, stopId) }

            override fun tripsServing(stop: StopKey) = reader.tripsServing(stop)
        }
        val network = RoutingNetwork(
            feedId = feedId,
            metadata = feed.metadata,
            routes = feed.routes,
            stops = feed.stops,
            trips = feed.trips,
            stopTimes = emptyList(),
            stopTimeSource = source,
            transfers = feed.transfers,
            calendars = feed.calendars,
            calendarDates = feed.calendarDates,
            agencies = feed.agencies,
            frequencies = feed.frequencies,
        )
        val zone = feed.agencies.firstOrNull { it.timezone != null }?.timezone
            ?: TimeZone.of("America/Chicago")
        val planner = StaticNetworkPlanner(network, zone)
        val today = Clock.System.now().toLocalDateTime(zone).date
        fun at(hour: Int, minute: Int) =
            LocalDateTime(today.year, today.monthNumber, today.dayOfMonth, hour, minute).toInstant(zone)

        val provenOrigin = GeoPoint(44.9765, -93.2650)
        val provenDest = GeoPoint(44.9580, -93.1560)
        val sortedStops = feed.stops.sortedBy { it.key.stopId }
        val firstStop = sortedStops.first().location
        val midStop = sortedStops[sortedStops.size / 2].location
        val lastStop = sortedStops.last().location

        data class CorpusCase(
            val label: String,
            val origin: GeoPoint,
            val destination: GeoPoint,
            val departAt: kotlinx.datetime.Instant,
            val maxTransfers: Int,
            val stepFree: Boolean = false,
        )

        val corpus = listOf(
            CorpusCase("proven-midday-2xfer", provenOrigin, provenDest, at(12, 0), 2),
            CorpusCase("proven-midday-1xfer", provenOrigin, provenDest, at(12, 0), 1),
            CorpusCase("proven-midday-direct", provenOrigin, provenDest, at(12, 0), 0),
            CorpusCase("proven-evening-2xfer", provenOrigin, provenDest, at(18, 0), 2),
            CorpusCase("proven-late-2xfer", provenOrigin, provenDest, at(23, 30), 2),
            CorpusCase("proven-stepfree", provenOrigin, provenDest, at(12, 0), 2, stepFree = true),
            CorpusCase("proven-morning-peak", provenOrigin, provenDest, at(7, 30), 2),
            CorpusCase("short-hop", provenOrigin, GeoPoint(44.9865, -93.2650), at(12, 0), 2),
            CorpusCase("first-to-mid", firstStop, midStop, at(12, 0), 2),
            CorpusCase("mid-to-last", midStop, lastStop, at(12, 0), 2),
        )

        val samples = mutableListOf<Long>()
        runBlocking {
            corpus.forEachIndexed { index, case ->
                val request = TripPlanRequest(
                    origin = case.origin,
                    destination = case.destination,
                    departAt = case.departAt,
                    arriveBy = null,
                    maxTransfers = case.maxTransfers,
                    stepFree = case.stepFree,
                )
                // One warmup per pair (discarded), then two timed plans.
                planner.plan(request)
                val pairSamples = mutableListOf<Long>()
                var journeys = -1
                var transfers = -1
                repeat(2) {
                    val started = System.nanoTime()
                    val result = planner.plan(request)
                    val elapsedMs = (System.nanoTime() - started) / 1_000_000
                    pairSamples += elapsedMs
                    samples += elapsedMs
                    if (journeys < 0) {
                        val data = (result as? ProviderResult.Success)?.data
                        journeys = data?.size ?: -1
                        transfers = data?.firstOrNull()?.transfers?.size ?: -1
                    }
                }
                println(
                    "MEASUREMENT pair=${case.label} journeys=$journeys transfers=$transfers " +
                        "samplesMs=$pairSamples"
                )
                if (index == 0) {
                    assertTrue(journeys > 0, "proven midday pair must plan journeys")
                }
            }
        }
        assertEquals(corpus.size * 2, samples.size)
        println("MEASUREMENT latency ${statsMs(samples)} samples=${samples.size}")

        assertTrue(byRouteAndStops.size > 1, "patterns must group")
        assertTrue(projectedV5Bytes > 0)
    }
}
