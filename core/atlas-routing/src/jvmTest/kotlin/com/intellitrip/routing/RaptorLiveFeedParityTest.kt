// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.FeedMetadata
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.TripPlanRequest
import com.intellitrip.gtfs.GtfsArchive
import com.intellitrip.gtfs.GtfsStaticParser
import com.intellitrip.gtfs.StopTimeIndexReader
import com.intellitrip.gtfs.StopTimeIndexWriter
import com.intellitrip.gtfs.StopTimeSink
import java.io.File
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * MP-05 Acceptance Gates 1, 2 & 8 on the live Metro Transit feed:
 * runs the 10-pair OD corpus from [LiveFeedBaselineMeasurementTest] through the
 * disk [StopTimeIndexReader] against both [StaticNetworkPlanner] and
 * [RaptorPlanner], asserting:
 * 1. Rounds bound (G3): `raptor.lastRounds <= maxTransfers + 1` on every query.
 * 2. Golden OD parity: every pair where [StaticNetworkPlanner] finds journeys
 *    also produces non-empty journeys from [RaptorPlanner], with earliest
 *    arrival at least as good as [StaticNetworkPlanner], and zero strictly
 *    dominated journeys on the #42 3-axis Pareto contract.
 * 3. Warm latency comparison (`MEASUREMENT raptorLatency ...` vs `staticLatency`).
 *
 * Graceful skip (M20 / Plan S): skips via JUnit assumption when no fixture is
 * present locally; fails hard once fixture bytes arrive.
 */
class RaptorLiveFeedParityTest {

    private fun fixtureCandidates(): List<File> {
        val override = System.getProperty("intellitrip.gtfs.fixture")
        return listOfNotNull(
            override?.let { File(it) },
            File("build/gtfs-metro-transit.zip"),
            File("../../build/gtfs-metro-transit.zip"),
            File("../gtfs-metro-transit.zip"),
        )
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

    private fun JourneyOption.walkMeters(): Double =
        legs.filterIsInstance<Leg.WalkLeg>().sumOf { it.meters }

    private fun hasStrictlyDominated(journeys: List<JourneyOption>): Boolean =
        journeys.any { candidate ->
            journeys.any { other ->
                other !== candidate &&
                    other.transferCount < candidate.transferCount &&
                    other.arrival <= candidate.arrival &&
                    other.walkMeters() <= candidate.walkMeters()
            }
        }

    @Test
    fun matchesOrBeatsStaticPlannerAcrossLiveFeedOdCorpus() {
        val file = fixtureFileOrSkip(fixtureCandidates())
        val payload = readFixtureBytesOrSkip(file)
        val feedId = FeedId("metro-transit-regional")
        val metadata = FeedMetadata(
            feedId, null, null, null, null, null, Clock.System.now(), null, null, null,
        )

        val writer = StopTimeIndexWriter()
        val feed = GtfsStaticParser.parseFromZip(
            feedId,
            payload,
            metadata,
            StopTimeSink { writer.write(it) },
        )
        val (dataBytes, indexBytes) = writer.finish()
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
            pathways = feed.pathways,
            levels = feed.levels,
        )
        val zone = feed.agencies.firstOrNull { it.timezone != null }?.timezone
            ?: TimeZone.of("America/Chicago")
        val legacy = StaticNetworkPlanner(network, zone)
        val raptor = RaptorPlanner(network, zone)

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
            val departAt: Instant,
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

        val staticSamples = mutableListOf<Long>()
        val raptorSamples = mutableListOf<Long>()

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

                // Warmup both planners once per case (also builds lazy pattern index on first pair).
                val staticWarm = (legacy.plan(request) as? ProviderResult.Success)?.data.orEmpty()
                val raptorWarm = (raptor.plan(request) as? ProviderResult.Success)?.data.orEmpty()

                assertTrue(
                    raptor.lastRounds <= case.maxTransfers + 1,
                    "${case.label}: RAPTOR rounds ${raptor.lastRounds} exceeded maxTransfers+1 (${case.maxTransfers + 1})",
                )
                assertTrue(
                    !hasStrictlyDominated(raptorWarm),
                    "${case.label}: RAPTOR returned a strictly dominated journey on the 3-axis Pareto contract",
                )

                if (index == 0) {
                    assertTrue(raptorWarm.isNotEmpty(), "proven midday pair must plan journeys in RAPTOR")
                }
                if (staticWarm.isNotEmpty()) {
                    assertTrue(
                        raptorWarm.isNotEmpty(),
                        "${case.label}: StaticNetworkPlanner found ${staticWarm.size} journey(s) but RAPTOR returned none",
                    )
                    val staticEarliest = staticWarm.minOf { it.arrival }
                    val raptorEarliest = raptorWarm.minOf { it.arrival }
                    assertTrue(
                        raptorEarliest <= staticEarliest,
                        "${case.label}: RAPTOR earliest arrival ($raptorEarliest) was slower than StaticNetworkPlanner ($staticEarliest)",
                    )
                }

                repeat(2) {
                    val sStart = System.nanoTime()
                    legacy.plan(request)
                    staticSamples += (System.nanoTime() - sStart) / 1_000_000

                    val rStart = System.nanoTime()
                    raptor.plan(request)
                    raptorSamples += (System.nanoTime() - rStart) / 1_000_000
                }

                println(
                    "MEASUREMENT raptorParity pair=${case.label} " +
                        "staticCount=${staticWarm.size} raptorCount=${raptorWarm.size} " +
                        "raptorRounds=${raptor.lastRounds} " +
                        "staticEarliest=${staticWarm.minOfOrNull { it.arrival }} " +
                        "raptorEarliest=${raptorWarm.minOfOrNull { it.arrival }}",
                )
            }
        }

        println("MEASUREMENT staticLatency ${statsMs(staticSamples)} samples=${staticSamples.size}")
        println("MEASUREMENT raptorLatency ${statsMs(raptorSamples)} samples=${raptorSamples.size}")
    }
}
