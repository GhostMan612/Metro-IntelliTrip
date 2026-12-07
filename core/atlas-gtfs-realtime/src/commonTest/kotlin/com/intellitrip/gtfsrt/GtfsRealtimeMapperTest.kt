package com.intellitrip.gtfsrt

import com.intellitrip.domain.FeedId
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.TripKey
import com.intellitrip.domain.VehicleKey
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GtfsRealtimeMapperTest {

    private val feedId = FeedId("metro-transit-regional")
    private val mapper = GtfsRealtimeMapper(feedId)

    @Test
    fun mapsVehiclePositionsIntoFeedScopedKeys() {
        val vehicles = mapper.vehicles(RealtimeFixtures.vehiclePositionsFeed())
        assertEquals(1, vehicles.size)
        val vehicle = vehicles.first()
        assertEquals(VehicleKey(feedId, "bus-4242"), vehicle.key)
        assertEquals(RouteKey(feedId, "901"), vehicle.routeKey)
        assertEquals(TripKey(feedId, "1005229"), vehicle.tripKey)
        assertEquals(44.892864, vehicle.position.lat, absoluteTolerance = 0.0001)
    }

    @Test
    fun dropsEntitiesWithoutStableVehicleIdentity() {
        val vehicles = mapper.vehicles(RealtimeFixtures.vehiclePositionsFeed())
        assertTrue(vehicles.none { it.key.vehicleId.isBlank() })
    }

    @Test
    fun mapsTripUpdatesWithDelaysAndServiceTime() {
        val updates = mapper.tripUpdates(RealtimeFixtures.tripUpdatesFeed())
        assertEquals(1, updates.size)
        val update = updates.first()
        assertEquals(TripKey(feedId, "1005229"), update.tripKey)
        assertEquals(VehicleKey(feedId, "bus-4242"), update.vehicleKey)
        assertEquals(90600, update.startTime?.secondsSinceServiceDayStart)
        val stopUpdate = update.stopTimeUpdates.single()
        assertEquals(120, stopUpdate.arrivalDelaySeconds)
        assertEquals(150, stopUpdate.departureDelaySeconds)
    }

    @Test
    fun mapsLoopStopSequencesAndCanceledTrip() {
        val updates = mapper.tripUpdates(RealtimeFixtures.loopTripUpdatesFeed())
        assertEquals(1, updates.size)
        val update = updates.first()
        assertEquals(TripKey(feedId, "T1"), update.tripKey)
        assertEquals(
            com.intellitrip.domain.ScheduleRelationship.CANCELED,
            update.scheduleRelationship,
        )
        assertEquals(2, update.stopTimeUpdates.size)
        assertEquals(1, update.stopTimeUpdates[0].stopSequence)
        assertEquals(60, update.stopTimeUpdates[0].arrivalDelaySeconds)
        assertEquals(9, update.stopTimeUpdates[1].stopSequence)
        assertEquals(1500, update.stopTimeUpdates[1].arrivalDelaySeconds)
    }

    @Test
    fun mapsUnknownTripScheduleRelationshipAsScheduled() {
        val feed = RealtimeFixtures.loopTripUpdatesFeed()
        val unknown = feed.entities.single().tripUpdate!!.copy(
            trip = feed.entities.single().tripUpdate!!.trip!!.copy(scheduleRelationship = 99),
        )
        val update = mapper.tripUpdates(feed.copy(entities = listOf(RtFeedEntity(id = "tu-loop", tripUpdate = unknown)))).single()
        assertEquals(
            com.intellitrip.domain.ScheduleRelationship.SCHEDULED,
            update.scheduleRelationship,
        )
    }

    @Test
    fun mapsAlertsToFeedScopedRoutesAndStops() {
        val alerts = mapper.alerts(RealtimeFixtures.alertsFeed())
        assertEquals(1, alerts.size)
        val alert = alerts.first()
        assertEquals("Blue Line: buses replace trains", alert.headline)
        assertEquals(setOf(RouteKey(feedId, "901")), alert.affectedRoutes)
        assertNull(alert.affectsAgency)
    }

    @Test
    fun mapsAlertEffectAccessibilityIssue() {
        // Audit M12 / Plan L UI half: Alert.effect wire 11 is
        // ACCESSIBILITY_ISSUE, the one effect that suppresses the
        // board's step-free badge. The fixture alert informs route
        // 901 and stop 34, so both selectors map feed-scoped.
        val alert = mapper.alerts(RealtimeFixtures.accessibilityAlertFeed()).single()
        assertEquals("Elevator out of service", alert.headline)
        assertEquals(com.intellitrip.domain.AlertEffect.ACCESSIBILITY_ISSUE, alert.effect)
        assertEquals(setOf(RouteKey(feedId, "901")), alert.affectedRoutes)
        assertEquals(
            setOf(com.intellitrip.domain.StopKey(feedId, "34")),
            alert.affectedStops,
        )
    }

    @Test
    fun alertWithoutEffectMapsToUnknownEffect() {
        // No effect on the wire decodes as UNKNOWN_EFFECT (wire 8),
        // never as an accessibility issue: an alert that says nothing
        // about access must not suppress the badge.
        val alert = mapper.alerts(RealtimeFixtures.alertsFeed()).single()
        assertEquals(com.intellitrip.domain.AlertEffect.UNKNOWN_EFFECT, alert.effect)
    }

    @Test
    fun unknownAlertEffectNumberMapsToUnknownEffect() {
        // A future effect number the mapper does not know degrades to
        // UNKNOWN_EFFECT rather than crashing the feed.
        val feed = RealtimeFixtures.accessibilityAlertFeed().copy(
            entities = RealtimeFixtures.accessibilityAlertFeed().entities.map { entity ->
                RtFeedEntity(entity.id, alert = entity.alert?.copy(effectNumber = 99))
            },
        )
        val alert = mapper.alerts(feed).single()
        assertEquals(com.intellitrip.domain.AlertEffect.UNKNOWN_EFFECT, alert.effect)
    }

    @Test
    fun vehicleIdsFromDifferentFeedsDoNotCollide() {
        val other = GtfsRealtimeMapper(FeedId("other-feed"))
        val mine = mapper.vehicles(RealtimeFixtures.vehiclePositionsFeed())
        val theirs = other.vehicles(RealtimeFixtures.vehiclePositionsFeed())
        assertTrue(mine.first().key != theirs.first().key)
    }

    /** Trip-updates feed with every update timestamp stripped (the ~47% live case). */
    private fun timestampLessFeed(headerTimestamp: Long = RealtimeFixtures.FIXTURE_EPOCH_SECONDS) =
        RealtimeFixtures.tripUpdatesFeed().copy(
            headerTimestamp = headerTimestamp,
            entities = RealtimeFixtures.tripUpdatesFeed().entities.map { entity ->
                RtFeedEntity(entity.id, tripUpdate = entity.tripUpdate?.copy(timestamp = null))
            },
        )

    @Test
    fun timestampLessTripUpdateInheritsFeedHeaderTimestamp() {
        // M8: only ~53% of live TripUpdates carry a timestamp. The rest
        // take their age from the feed header — never from the local
        // fetch instant, which would re-stamp frozen data as fresh.
        val update = mapper.tripUpdates(timestampLessFeed()).single()
        assertEquals(
            Instant.fromEpochSeconds(RealtimeFixtures.FIXTURE_EPOCH_SECONDS),
            update.timestamp,
        )
    }

    @Test
    fun timestampLessTripUpdateWithNoHeaderStaysNull() {
        // Neither the update nor the feed carries a timestamp: the age
        // is unknowable, and DepartureRealtime must reject the update
        // rather than guess.
        val update = mapper.tripUpdates(timestampLessFeed(headerTimestamp = 0)).single()
        assertNull(update.timestamp)
    }

    @Test
    fun tripUpdateKeepsItsOwnTimestamp() {
        // An update that carries its own timestamp keeps it even when
        // the header says something else; the header is only a fallback.
        val feed = RealtimeFixtures.tripUpdatesFeed().copy(
            entities = RealtimeFixtures.tripUpdatesFeed().entities.map { entity ->
                RtFeedEntity(
                    entity.id,
                    tripUpdate = entity.tripUpdate?.copy(
                        timestamp = RealtimeFixtures.FIXTURE_EPOCH_SECONDS - 30,
                    ),
                )
            },
        )
        val update = mapper.tripUpdates(feed).single()
        assertEquals(
            Instant.fromEpochSeconds(RealtimeFixtures.FIXTURE_EPOCH_SECONDS - 30),
            update.timestamp,
        )
    }
}
