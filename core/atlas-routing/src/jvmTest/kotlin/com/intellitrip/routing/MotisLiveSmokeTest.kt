package com.intellitrip.routing

import com.intellitrip.contracts.ProviderResult
import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.Leg
import com.intellitrip.domain.TripPlanRequest
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Opt-in live check against a real MOTIS v6 / Transitous deployment.
 *
 * Nothing here runs in normal CI. Set `INTELLITRIP_MOTIS_ENDPOINT` (or JVM
 * property `-Dintellitrip.motis.endpoint=...`, e.g. `https://api.transitous.org`)
 * to exercise URL construction, the descriptive User-Agent header required by
 * Transitous, and [MotisRoutingProvider]'s JSON response mapper end-to-end.
 *
 * The primary assertion plans for 08:00 tomorrow in `America/Chicago` so it is
 * not clock-dependent late at night; a secondary advisory near-now probe logs
 * whether live GTFS-RT data (`realTime=true`) is currently flowing without
 * failing during overnight service lulls.
 */
class MotisLiveSmokeTest {

    @Test
    fun plansAgainstConfiguredMotisEndpoint() = runBlocking {
        val endpoint = (System.getProperty("intellitrip.motis.endpoint")
            ?: System.getenv("INTELLITRIP_MOTIS_ENDPOINT"))
            ?.trim()
            .orEmpty()
        if (endpoint.isEmpty()) {
            println("Skipping live MOTIS smoke test: INTELLITRIP_MOTIS_ENDPOINT is not set")
            return@runBlocking
        }

        val zone = TimeZone.of("America/Chicago")
        val tomorrow = Clock.System.now().plus(1.days).toLocalDateTime(zone).date
        val departAt = LocalDateTime(
            year = tomorrow.year,
            monthNumber = tomorrow.monthNumber,
            dayOfMonth = tomorrow.dayOfMonth,
            hour = 8,
            minute = 0,
        ).toInstant(zone)

        val provider = MotisRoutingProvider(
            baseUrl = endpoint,
            feedId = FeedId("metro-transit-regional"),
            transport = JvmHttpTransport(),
        )
        val request = TripPlanRequest(
            origin = GeoPoint(44.9765, -93.2650),
            destination = GeoPoint(44.9580, -93.1560),
            departAt = departAt,
            arriveBy = null,
            maxTransfers = 2,
        )
        val result = provider.plan(request)

        assertTrue(
            result is ProviderResult.Success,
            "Expected a plan result from $endpoint, got ${result::class.simpleName}",
        )
        assertTrue(
            result.data.isNotEmpty(),
            "MOTIS answered but produced no itineraries for the default Twin Cities morning trip",
        )
        assertTrue(
            result.data.all { it.legs.isNotEmpty() },
            "Every mapped journey must have at least one leg",
        )
        val firstTransit = result.data.firstNotNullOfOrNull { j ->
            j.legs.filterIsInstance<Leg.Transit>().firstOrNull()
        }
        assertTrue(
            firstTransit != null,
            "Expected at least one mapped transit leg in Twin Cities itineraries",
        )
        println(
            "MOTIS_LIVE scheduled endpoint=$endpoint journeys=${result.data.size} " +
                "firstRoute=${firstTransit.routeKey.routeId} agency=${firstTransit.agencyId?.value} " +
                "fromStop=${firstTransit.fromStopKey.stopId} toStop=${firstTransit.toStopKey.stopId} " +
                "tripId=${firstTransit.tripKey.tripId} status=${firstTransit.realtimeStatus}",
        )

        // Advisory near-now check: inspect whether live GTFS-RT annotations are active.
        val nearNow = provider.plan(request.copy(departAt = Clock.System.now().plus(5.minutes)))
        if (nearNow is ProviderResult.Success) {
            val transitLegs = nearNow.data.flatMap { it.legs.filterIsInstance<Leg.Transit>() }
            val liveLegs = transitLegs.count {
                it.realtimeStatus != com.intellitrip.domain.RealtimeStatus.SCHEDULED &&
                    it.realtimeStatus != com.intellitrip.domain.RealtimeStatus.NO_DATA
            }
            println(
                "MOTIS_LIVE nearNow journeys=${nearNow.data.size} transitLegs=${transitLegs.size} " +
                    "liveAnnotated=$liveLegs statuses=${transitLegs.groupingBy { it.realtimeStatus }.eachCount()}",
            )
        } else {
            println("MOTIS_LIVE nearNow outcome=${nearNow::class.simpleName}")
        }
    }

    private class JvmHttpTransport : RoutingTransport {
        private val client = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(15))
            .build()

        override fun get(url: String): String {
            val request = HttpRequest.newBuilder(URI.create(url))
                .timeout(java.time.Duration.ofSeconds(60))
                .header("Accept", "application/json")
                .header("User-Agent", "IntelliTrip/0.1 (https://github.com/GhostMan612/Metro-IntelliTrip)")
                .GET()
                .build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() in 200..299) {
                "MOTIS returned HTTP ${response.statusCode()}"
            }
            return response.body()
        }
    }
}
