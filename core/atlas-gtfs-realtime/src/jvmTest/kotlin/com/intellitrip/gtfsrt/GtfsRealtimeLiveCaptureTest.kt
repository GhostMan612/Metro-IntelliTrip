package com.intellitrip.gtfsrt

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Opt-in read-only capture against Metro Transit's live GTFS-Realtime feeds.
 *
 * Nothing here runs in normal CI. Set `-Dintellitrip.gtfsrt.live=true` (or
 * `INTELLITRIP_GTFSRT_LIVE=1`) to fetch live `tripupdates.pb`,
 * `vehiclepositions.pb`, and `alerts.pb`, assert exact [PortableFeedDecoder]
 * vs JVM protobuf decoder parity on production wire bytes, and print structured
 * `CAPTURE ...` diagnostics covering:
 * - `TripDescriptor.start_time` presence (audit OQ-5),
 * - duplicate `trip_id` entities (audit OQ-6),
 * - `TripUpdate` timestamp presence (audit M8),
 * - `StopTimeUpdate` absolute `time` vs `delay` encoding and
 *   `schedule_relationship` breakdown (`SCHEDULED`/`SKIPPED`/`NO_DATA`/`UNSCHEDULED`),
 * - `stop_sequence` presence,
 * - static `gtfs.zip` `trip_id` match rate when `-Dintellitrip.gtfs.fixture`
 *   (or `build/gtfs-metro-transit.zip`) is present.
 */
class GtfsRealtimeLiveCaptureTest {

    @Test
    fun capturesLiveMetroTransitRealtimeFeedsAndChecksDecoderParity() {
        val enabled = System.getProperty("intellitrip.gtfsrt.live")?.equals("true", ignoreCase = true) == true ||
            System.getenv("INTELLITRIP_GTFSRT_LIVE") == "1"
        if (!enabled) {
            println("Skipping live GTFS-RT capture: set -Dintellitrip.gtfsrt.live=true or INTELLITRIP_GTFSRT_LIVE=1")
            return
        }

        val client = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(15))
            .build()

        fun fetch(url: String): ByteArray {
            val req = HttpRequest.newBuilder(URI.create(url))
                .timeout(java.time.Duration.ofSeconds(30))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build()
            val resp = client.send(req, HttpResponse.BodyHandlers.ofByteArray())
            check(resp.statusCode() in 200..299) { "$url returned HTTP ${resp.statusCode()}" }
            return resp.body()
        }

        val jvmDecoder = platformFeedDecoder()
        val tripBytes = fetch(TRIP_UPDATES_URL)
        val vehicleBytes = fetch(VEHICLE_POSITIONS_URL)
        val alertBytes = fetch(ALERTS_URL)

        val tripJvm = jvmDecoder.decode(tripBytes)
        val tripPortable = PortableFeedDecoder.decode(tripBytes)
        assertEquals(tripJvm, tripPortable, "PortableFeedDecoder must match JvmFeedDecoder on live tripupdates.pb")

        val vehicleJvm = jvmDecoder.decode(vehicleBytes)
        val vehiclePortable = PortableFeedDecoder.decode(vehicleBytes)
        assertEquals(vehicleJvm, vehiclePortable, "PortableFeedDecoder must match JvmFeedDecoder on live vehiclepositions.pb")

        val alertJvm = jvmDecoder.decode(alertBytes)
        val alertPortable = PortableFeedDecoder.decode(alertBytes)
        assertEquals(alertJvm, alertPortable, "PortableFeedDecoder must match JvmFeedDecoder on live alerts.pb")

        val nowEpoch = System.currentTimeMillis() / 1000L
        val tripUpdates = tripJvm.entities.mapNotNull { it.tripUpdate }
        val vehicles = vehicleJvm.entities.mapNotNull { it.vehiclePosition }
        val alerts = alertJvm.entities.mapNotNull { it.alert }

        assertTrue(tripBytes.isNotEmpty() && vehicleBytes.isNotEmpty() && alertBytes.isNotEmpty())

        val withEntityTimestamp = tripUpdates.count { it.timestamp != null }
        val withStartTime = tripUpdates.count { !it.trip?.startTime.isNullOrBlank() }
        val withStartDate = tripUpdates.count { !it.trip?.startDate.isNullOrBlank() }
        val tripIdCounts = tripUpdates.mapNotNull { it.trip?.tripId?.takeIf(String::isNotBlank) }
            .groupingBy { it }.eachCount()
        val duplicateTripIds = tripIdCounts.count { it.value > 1 }
        val tripRelBreakdown = tripUpdates.groupingBy { it.trip?.scheduleRelationship ?: -1 }.eachCount()

        val stopUpdates = tripUpdates.flatMap { it.stopTimeUpdates }
        val stuWithSeq = stopUpdates.count { it.stopSequence != null }
        val stuRelBreakdown = stopUpdates.groupingBy { it.scheduleRelationship }.eachCount()

        var timeOnly = 0
        var delayOnly = 0
        var bothTimeAndDelay = 0
        var neitherTimeNorDelay = 0
        for (stu in stopUpdates) {
            val hasTime = stu.arrival?.time != null || stu.departure?.time != null
            val hasDelay = stu.arrival?.delay != null || stu.departure?.delay != null
            when {
                hasTime && hasDelay -> bothTimeAndDelay++
                hasTime -> timeOnly++
                hasDelay -> delayOnly++
                else -> neitherTimeNorDelay++
            }
        }

        val vehiclesWithPos = vehicles.count { it.position?.latitude != null && it.position.longitude != null }
        val vehiclesWithTs = vehicles.count { it.timestamp > 0L }
        val alertsWithPeriod = alerts.count { it.activePeriod.isNotEmpty() }
        val alertEffects = alerts.groupingBy { it.effectNumber }.eachCount()
        val alertCauses = alerts.groupingBy { it.causeNumber }.eachCount()

        println(
            "CAPTURE parity=PASS tripBytes=${tripBytes.size} vehicleBytes=${vehicleBytes.size} " +
                "alertBytes=${alertBytes.size}",
        )
        println(
            "CAPTURE tripUpdates count=${tripUpdates.size} headerTs=${tripJvm.headerTimestamp} " +
                "headerAgeSec=${nowEpoch - tripJvm.headerTimestamp} " +
                "withEntityTs=$withEntityTimestamp withStartDate=$withStartDate " +
                "withStartTime=$withStartTime distinctTripIds=${tripIdCounts.size} " +
                "duplicateTripIds=$duplicateTripIds tripScheduleRel=$tripRelBreakdown",
        )
        println(
            "CAPTURE stopTimeUpdates count=${stopUpdates.size} withStopSequence=$stuWithSeq " +
                "timeOnly=$timeOnly delayOnly=$delayOnly bothTimeAndDelay=$bothTimeAndDelay " +
                "neither=$neitherTimeNorDelay stopScheduleRel=$stuRelBreakdown",
        )
        println(
            "CAPTURE vehicles count=${vehicles.size} headerTs=${vehicleJvm.headerTimestamp} " +
                "headerAgeSec=${nowEpoch - vehicleJvm.headerTimestamp} " +
                "withPos=$vehiclesWithPos withTs=$vehiclesWithTs",
        )
        println(
            "CAPTURE alerts count=${alerts.size} headerTs=${alertJvm.headerTimestamp} " +
                "withActivePeriod=$alertsWithPeriod effects=$alertEffects causes=$alertCauses",
        )

        val fixture = resolveStaticFixture()
        if (fixture != null) {
            val (staticTripIds, hasFrequencies) = readStaticTripsSummary(fixture)
            val matched = tripIdCounts.keys.count { it in staticTripIds }
            val unmatched = tripIdCounts.size - matched
            val sampleUnmatched = tripIdCounts.keys.filterNot { it in staticTripIds }.take(5)
            println(
                "CAPTURE staticCrossCheck fixture=${fixture.name} staticTrips=${staticTripIds.size} " +
                    "hasFrequenciesTxt=$hasFrequencies rtDistinctTrips=${tripIdCounts.size} " +
                    "matched=$matched unmatched=$unmatched sampleUnmatched=$sampleUnmatched",
            )
        } else {
            println("CAPTURE staticCrossCheck fixture=ABSENT")
        }
    }

    private fun resolveStaticFixture(): File? {
        val override = System.getProperty("intellitrip.gtfs.fixture")
        return listOfNotNull(
            override?.let { File(it) },
            File("build/gtfs-metro-transit.zip"),
            File("../../build/gtfs-metro-transit.zip"),
            File("../gtfs-metro-transit.zip"),
        ).firstOrNull { it.exists() }
    }

    private fun readStaticTripsSummary(zipFile: File): Pair<Set<String>, Boolean> {
        ZipFile(zipFile).use { zip ->
            val hasFrequencies = zip.entries().asSequence().any {
                it.name.substringAfterLast('/') == "frequencies.txt"
            }
            val tripsEntry = zip.entries().asSequence().firstOrNull {
                it.name.substringAfterLast('/') == "trips.txt"
            } ?: return emptySet<String>() to hasFrequencies
            val tripIds = HashSet<String>(32_768)
            zip.getInputStream(tripsEntry).bufferedReader(Charsets.UTF_8).useLines { lines ->
                val iter = lines.iterator()
                if (!iter.hasNext()) return emptySet<String>() to hasFrequencies
                val header = iter.next().removePrefix("\uFEFF").split(',').map { it.trim().trim('"') }
                val tripIdCol = header.indexOf("trip_id")
                if (tripIdCol < 0) return emptySet<String>() to hasFrequencies
                while (iter.hasNext()) {
                    val line = iter.next()
                    if (line.isBlank()) continue
                    val cols = splitCsvRow(line)
                    if (tripIdCol < cols.size) {
                        val id = cols[tripIdCol].trim()
                        if (id.isNotEmpty()) tripIds += id
                    }
                }
            }
            return tripIds to hasFrequencies
        }
    }

    private fun splitCsvRow(line: String): List<String> {
        val out = ArrayList<String>(12)
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    out += sb.toString()
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private companion object {
        const val USER_AGENT = "IntelliTrip/0.1 (https://github.com/GhostMan612/Metro-IntelliTrip)"
        const val TRIP_UPDATES_URL = "https://svc.metrotransit.org/mtgtfs/tripupdates.pb"
        const val VEHICLE_POSITIONS_URL = "https://svc.metrotransit.org/mtgtfs/vehiclepositions.pb"
        const val ALERTS_URL = "https://svc.metrotransit.org/mtgtfs/alerts.pb"
    }
}
