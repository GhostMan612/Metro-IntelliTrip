package com.intellitrip.routing

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.TripPlanRequest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers the MOTIS v6 response mapper against a realistic plan payload.
 *
 * The fixture is shaped after the live `openapi.yaml` v6 read from
 * `motis-project/motis` at HEAD `35b4b090`: RFC 3339 date-time strings,
 * `itineraries` envelope, `Place` from/to objects, `routeShortName` /
 * `tripId` on transit legs, `distance` as a bare number on walk legs.
 * The hand-rolled JSON reader is exercised here too.
 */
class MotisRoutingProviderTest {

    private val motisFeedId = FeedId("metro-transit-regional")

    private val motisRequest = TripPlanRequest(
        origin = GeoPoint(44.9765, -93.2650),
        destination = GeoPoint(44.9580, -93.1560),
        departAt = null,
        arriveBy = null,
        maxTransfers = 1,
    )

    /** Trimmed but structurally faithful MOTIS v6 plan response. */
    private val planBody = """
        {
          "requestParameters": {},
          "debugOutput": {},
          "from": {"name": "Origin", "lat": 44.9765, "lon": -93.2650},
          "to": {"name": "Destination", "lat": 44.9910, "lon": -93.1990},
          "direct": [],
          "itineraries": [
            {
              "id": "motis-it-1",
              "duration": 1800,
              "transfers": 1,
              "startTime": "2026-12-07T16:00:00Z",
              "endTime": "2026-12-07T16:30:00Z",
              "legs": [
                {
                  "mode": "WALK",
                  "startTime": "2026-12-07T16:00:00Z",
                  "endTime": "2026-12-07T16:01:00Z",
                  "scheduledStartTime": "2026-12-07T16:00:00Z",
                  "scheduledEndTime": "2026-12-07T16:01:00Z",
                  "realTime": false,
                  "scheduled": true,
                  "duration": 60,
                  "distance": 90.0,
                  "from": {"name": "Origin", "lat": 44.9765, "lon": -93.2650},
                  "to": {"name": "Stop A", "stopId": "S-A", "lat": 44.9780, "lon": -93.2620}
                },
                {
                  "mode": "BUS",
                  "startTime": "2026-12-07T16:02:00Z",
                  "endTime": "2026-12-07T16:25:00Z",
                  "scheduledStartTime": "2026-12-07T16:02:00Z",
                  "scheduledEndTime": "2026-12-07T16:25:00Z",
                  "realTime": true,
                  "scheduled": true,
                  "duration": 1380,
                  "routeId": "R-9",
                  "routeShortName": "9",
                  "routeLongName": "Route 9",
                  "agencyId": "MT",
                  "agencyName": "Metro Transit",
                  "tripId": "T-900",
                  "from": {"name": "Stop A", "stopId": "S-A", "lat": 44.9780, "lon": -93.2620},
                  "to": {"name": "Stop B", "stopId": "S-B", "lat": 44.99, "lon": -93.2}
                },
                {
                  "mode": "WALK",
                  "startTime": "2026-12-07T16:25:00Z",
                  "endTime": "2026-12-07T16:30:00Z",
                  "scheduledStartTime": "2026-12-07T16:25:00Z",
                  "scheduledEndTime": "2026-12-07T16:30:00Z",
                  "realTime": false,
                  "scheduled": true,
                  "duration": 300,
                  "distance": 140.0,
                  "from": {"name": "Stop B", "stopId": "S-B", "lat": 44.99, "lon": -93.2},
                  "to": {"name": "Destination", "lat": 44.9910, "lon": -93.1990}
                }
              ]
            }
          ],
          "previousPageCursor": "",
          "nextPageCursor": ""
        }
    """.trimIndent()

    private fun parse(body: String = planBody) =
        MotisRoutingProvider.parsePlan(body, motisRequest, motisFeedId)

    private fun provider() =
        MotisRoutingProvider(
            baseUrl = "https://api.transitous.org",
            feedId = motisFeedId,
            transport = RoutingTransport { error("no HTTP in unit test") },
        )

    @Test
    fun mapsItinerariesLegsAndTimes() {
        val journey = successJourneys().single()
        assertEquals("motis-it-1", journey.id)
        assertEquals(3, journey.legs.size)

        val walk = journey.legs[0]
        assertTrue(walk is Leg.WalkLeg, "first leg should be a walk, was ${walk::class.simpleName}")
        assertEquals(90.0, walk.meters, 0.01)
        assertEquals(GeoPoint(44.9765, -93.2650), walk.from)
        assertEquals(GeoPoint(44.9780, -93.2620), walk.to)
        // MOTIS legs are street-routed, not straight-line.
        assertEquals(false, walk.isStraightLine)

        val transit = journey.legs[1]
        assertTrue(transit is Leg.Transit, "second leg should be transit, was ${transit::class.simpleName}")
        assertEquals("9", transit.routeKey.routeId)
        assertEquals("T-900", transit.tripKey.tripId)
        // Stop ids must be feed-scoped, not raw.
        assertEquals(motisFeedId, transit.fromStopKey.feedId)
        assertEquals(motisFeedId, transit.toStopKey.feedId)
        assertEquals("S-A", transit.fromStopKey.stopId)
        assertEquals("MT", transit.agencyId?.value)
    }

    @Test
    fun mapsIsoTimesToInstants() {
        val journey = successJourneys().single()
        assertEquals(Instant.parse("2026-12-07T16:00:00Z"), journey.departure)
        assertEquals(Instant.parse("2026-12-07T16:30:00Z"), journey.arrival)
        val transit = journey.legs[1] as Leg.Transit
        assertEquals(Instant.parse("2026-12-07T16:02:00Z"), transit.departure)
        assertEquals(Instant.parse("2026-12-07T16:25:00Z"), transit.arrival)
        assertEquals(Instant.parse("2026-12-07T16:02:00Z"), transit.scheduledDeparture)
    }

    @Test
    fun mapsRealtimeStatusAndDelay() {
        val journey = successJourneys().single()
        val transit = journey.legs[1] as Leg.Transit
        // On time: realTime true, zero departure delay.
        assertEquals(0, transit.delaySeconds)
        assertEquals(com.intellitrip.domain.RealtimeStatus.ON_TIME, transit.realtimeStatus)
    }

    @Test
    fun delayedLegReportsDelayedWithDelaySeconds() {
        // Same shape, but the bus departs 5 minutes late against schedule.
        val delayed = planBody
            .replace("\"startTime\": \"2026-12-07T16:02:00Z\"", "\"startTime\": \"2026-12-07T16:07:00Z\"")
        val journey = successJourneys(delayed).single()
        val transit = journey.legs[1] as Leg.Transit
        assertEquals(300, transit.delaySeconds)
        assertEquals(com.intellitrip.domain.RealtimeStatus.DELAYED, transit.realtimeStatus)
    }

    @Test
    fun cancelledLegReportsCanceled() {
        val cancelled = planBody
            .replace("\"realTime\": true,", "\"realTime\": true,\n                  \"cancelled\": true,")
        val journey = successJourneys(cancelled).single()
        val transit = journey.legs[1] as Leg.Transit
        assertEquals(com.intellitrip.domain.RealtimeStatus.CANCELED, transit.realtimeStatus)
    }

    @Test
    fun interlinedLegsProduceNoTransfer() {
        // Two transit legs where the second stays seated on the same vehicle.
        val interlined = """
            {
              "itineraries": [
                {
                  "id": "motis-it-2",
                  "duration": 1200,
                  "transfers": 0,
                  "startTime": "2026-12-07T16:00:00Z",
                  "endTime": "2026-12-07T16:20:00Z",
                  "legs": [
                    {
                      "mode": "BUS",
                      "startTime": "2026-12-07T16:00:00Z",
                      "endTime": "2026-12-07T16:10:00Z",
                      "scheduledStartTime": "2026-12-07T16:00:00Z",
                      "scheduledEndTime": "2026-12-07T16:10:00Z",
                      "realTime": false,
                      "scheduled": true,
                      "duration": 600,
                      "routeShortName": "9",
                      "tripId": "T-900",
                      "from": {"name": "Stop A", "stopId": "S-A", "lat": 44.9780, "lon": -93.2620},
                      "to": {"name": "Stop B", "stopId": "S-B", "lat": 44.99, "lon": -93.2}
                    },
                    {
                      "mode": "BUS",
                      "startTime": "2026-12-07T16:10:00Z",
                      "endTime": "2026-12-07T16:20:00Z",
                      "scheduledStartTime": "2026-12-07T16:10:00Z",
                      "scheduledEndTime": "2026-12-07T16:20:00Z",
                      "realTime": false,
                      "scheduled": true,
                      "duration": 600,
                      "interlineWithPreviousLeg": true,
                      "routeShortName": "9",
                      "tripId": "T-900",
                      "from": {"name": "Stop B", "stopId": "S-B", "lat": 44.99, "lon": -93.2},
                      "to": {"name": "Stop C", "stopId": "S-C", "lat": 44.995, "lon": -93.19}
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val journey = successJourneys(interlined).single()
        assertEquals(2, journey.legs.size)
        assertTrue(journey.transfers.isEmpty(), "stay-seated legs must not produce a transfer")
    }

    @Test
    fun nonTransitStreetModeMapsToOtherLeg() {
        val bike = planBody.replaceFirst("\"mode\": \"WALK\"", "\"mode\": \"BIKE\"")
        val journey = successJourneys(bike).single()
        assertTrue(journey.legs[0] is Leg.Other, "BIKE leg should be Other, was ${journey.legs[0]::class.simpleName}")
        assertEquals("BIKE", (journey.legs[0] as Leg.Other).label)
    }

    @Test
    fun emptyItinerariesSucceedWithNoJourneys() {
        val result = parse("""{"itineraries": []}""")
        assertTrue(
            result is com.intellitrip.contracts.ProviderResult.Success,
            "expected Success, got ${result::class.simpleName}",
        )
        assertTrue(result.data.isEmpty())
    }

    @Test
    fun malformedJsonReportsMalformedResponse() {
        val result = parse("not json at all")
        assertTrue(
            result is com.intellitrip.contracts.ProviderResult.MalformedResponse,
            "expected MalformedResponse, got ${result::class.simpleName}",
        )
    }

    @Test
    fun planUrlTargetsV6PlanWithPlacesAndDefaults() {
        val url = provider().planUrl(motisRequest)
        assertTrue(url.startsWith("https://api.transitous.org/api/v6/plan?"), "unexpected plan URL: $url")
        assertTrue(url.contains("fromPlace=44.9765%2C-93.265"), "fromPlace missing: $url")
        assertTrue(url.contains("toPlace=44.958%2C-93.156"), "toPlace missing: $url")
        assertTrue(url.contains("arriveBy=false"), "arriveBy missing: $url")
        assertTrue(url.contains("numItineraries=5"), "numItineraries missing: $url")
        assertTrue(url.contains("pedestrianSpeed=1.35"), "pedestrianSpeed missing: $url")
        assertTrue(url.contains("maxTransfers=1"), "maxTransfers missing: $url")
        assertTrue(!url.contains("pedestrianProfile"), "step-free must not be sent unless requested: $url")
    }

    @Test
    fun planUrlSendsWheelchairProfileWhenStepFree() {
        val url = provider().planUrl(motisRequest.copy(stepFree = true))
        assertTrue(url.contains("pedestrianProfile=WHEELCHAIR"), "wheelchair profile missing: $url")
    }

    @Test
    fun planUrlSendsAnchorTimeAsRfc3339() {
        val url = provider().planUrl(
            motisRequest.copy(departAt = Instant.parse("2026-12-07T16:00:00Z")),
        )
        assertTrue(url.contains("time=2026-12-07T16%3A00%3A00Z"), "anchor time missing: $url")
    }

    @Test
    fun planUrlAcceptsCompletePlanEndpoint() {
        val provider = MotisRoutingProvider(
            baseUrl = "https://api.transitous.org/api/v6/plan",
            feedId = motisFeedId,
            transport = RoutingTransport { error("no HTTP in unit test") },
        )
        val url = provider.planUrl(motisRequest)
        assertTrue(
            url.startsWith("https://api.transitous.org/api/v6/plan?"),
            "complete endpoint must not gain a doubled path: $url",
        )
        assertTrue(!url.contains("/api/v6/plan/api/v6/plan"), "doubled plan path: $url")
    }

    /** Narrows the sealed result so the test asserts on real data, not on types. */
    private fun successJourneys(body: String = planBody): List<JourneyOption> {
        val result = parse(body)
        assertTrue(
            result is com.intellitrip.contracts.ProviderResult.Success,
            "expected Success, got ${result::class.simpleName}",
        )
        return result.data
    }
}
