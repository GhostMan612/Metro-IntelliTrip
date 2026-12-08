package com.intellitrip.gtfsrt

import com.google.transit.realtime.GtfsRealtime
import com.google.protobuf.InvalidProtocolBufferException

/**
 * JVM feed decoder: Java protobuf (Android-compatible GTFS-Realtime bindings)
 * converted into the portable model. Android and JVM keep the generated
 * bindings; wasmJs uses the common [PortableFeedDecoder]. A parity test
 * decodes identical official bytes with both.
 */
actual fun platformFeedDecoder(): FeedDecoder = FeedDecoder { bytes ->
    val feed = try {
        GtfsRealtime.FeedMessage.parseFrom(bytes)
    } catch (e: InvalidProtocolBufferException) {
        throw GtfsRealtimeException("Malformed GTFS-Realtime payload", e)
    }
    feed.toRtFeedMessage()
}

internal fun GtfsRealtime.FeedMessage.toRtFeedMessage(): RtFeedMessage = RtFeedMessage(
    headerTimestamp = header.timestamp,
    entities = entityList.map { entity ->
        RtFeedEntity(
            id = entity.id,
            vehiclePosition = if (entity.hasVehicle()) entity.vehicle.toRtVehiclePosition() else null,
            tripUpdate = if (entity.hasTripUpdate()) entity.tripUpdate.toRtTripUpdate() else null,
            alert = if (entity.hasAlert()) entity.alert.toRtAlert() else null,
        )
    },
)

private fun GtfsRealtime.VehiclePosition.toRtVehiclePosition(): RtVehiclePosition =
    RtVehiclePosition(
        trip = if (hasTrip()) trip.toRtTripDescriptor() else null,
        vehicle = if (hasVehicle()) vehicle.toRtVehicleDescriptor() else null,
        position = if (hasPosition()) position.toRtPosition() else null,
        timestamp = timestamp,
    )

private fun GtfsRealtime.Position.toRtPosition(): RtPosition = RtPosition(
    latitude = if (hasLatitude()) latitude.toDouble() else null,
    longitude = if (hasLongitude()) longitude.toDouble() else null,
    bearing = bearing.toDouble(),
    speed = speed.toDouble(),
)

private fun GtfsRealtime.TripDescriptor.toRtTripDescriptor(): RtTripDescriptor = RtTripDescriptor(
    tripId = tripId,
    routeId = routeId,
    directionId = if (hasDirectionId()) directionId else null,
    startDate = startDate,
    startTime = startTime,
    // Absent on the wire reads as the proto default SCHEDULED (number 0).
    scheduleRelationship = scheduleRelationship.number,
)

private fun GtfsRealtime.VehicleDescriptor.toRtVehicleDescriptor(): RtVehicleDescriptor =
    RtVehicleDescriptor(id = id)

private fun GtfsRealtime.TripUpdate.toRtTripUpdate(): RtTripUpdate = RtTripUpdate(
    trip = if (hasTrip()) trip.toRtTripDescriptor() else null,
    vehicle = if (hasVehicle()) vehicle.toRtVehicleDescriptor() else null,
    timestamp = if (hasTimestamp()) timestamp else null,
    stopTimeUpdates = stopTimeUpdateList.map { stopUpdate ->
        RtStopTimeUpdate(
            stopId = stopUpdate.stopId,
            arrival = stopUpdate.arrival.toRtStopTimeEventOrNull(),
            departure = stopUpdate.departure.toRtStopTimeEventOrNull(),
            scheduleRelationship = stopUpdate.scheduleRelationship.number,
            // `stop_sequence` is proto2-optional: an absent field reads as
            // 0 from the accessor, so only a present field carries a value.
            // A null here is what lets consumers fall back to a stopId join.
            stopSequence = if (stopUpdate.hasStopSequence()) stopUpdate.stopSequence else null,
        )
    },
)

private fun GtfsRealtime.TripUpdate.StopTimeEvent.toRtStopTimeEventOrNull(): RtStopTimeEvent? =
    // `getArrival()`/`getDeparture()` return a default instance when the
    // message field is absent. Keep the event when either a delay or an
    // absolute time is present; both are valid GTFS-Realtime encodings.
    if (hasDelay() || hasTime()) {
        RtStopTimeEvent(
            delay = if (hasDelay()) delay else null,
            time = if (hasTime()) time else null,
        )
    } else {
        null
    }

private fun GtfsRealtime.Alert.toRtAlert(): RtAlert = RtAlert(
    headerText = headerText.toRtTranslatedString(),
    descriptionText = descriptionText.toRtTranslatedString(),
    // `active_period` is wire field 1 (repeated `TimeRange`); `url` is wire field 8.
    // A `TimeRange` bound the feed omits reads as null — open-ended on that side.
    activePeriod = activePeriodList.map { range ->
        RtTimeRange(
            start = if (range.hasStart()) range.start else null,
            end = if (range.hasEnd()) range.end else null,
        )
    },
    url = url.toRtTranslatedString(),
    severityLevelNumber = severityLevel.number,
    // `effect` is wire field 7 (field 5 is `informed_entity`).
    // Absent on the wire reads as the proto default UNKNOWN_EFFECT (8).
    effectNumber = effect.number,
    // `cause` is wire field 6. Absent on the wire reads as the proto
    // default UNKNOWN_CAUSE (1).
    causeNumber = cause.number,
    informedEntities = informedEntityList.map { selector ->
        RtEntitySelector(
            routeId = selector.routeId,
            stopId = selector.stopId,
        )
    },
)

private fun GtfsRealtime.TranslatedString.toRtTranslatedString(): RtTranslatedString =
    RtTranslatedString(translations = translationList.map { it.text })
