package com.intellitrip.gtfsrt

import com.google.transit.realtime.GtfsRealtime

/** Real-protobuf fixtures (JVM only: uses the Java bindings builders). */
internal object RealtimeProtoFixtures {

    fun vehiclePositionsFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("vp-1")
                    .setVehicle(
                        GtfsRealtime.VehiclePosition.newBuilder()
                            .setTrip(
                                GtfsRealtime.TripDescriptor.newBuilder()
                                    .setTripId("1005229")
                                    .setRouteId("901")
                                    .setDirectionId(1)
                            )
                            .setPosition(
                                GtfsRealtime.Position.newBuilder()
                                    .setLatitude(44.892864f)
                                    .setLongitude(-93.19815f)
                            )
                            .setTimestamp(1_760_000_000)
                            .setVehicle(
                                GtfsRealtime.VehicleDescriptor.newBuilder()
                                    .setId("bus-4242")
                            )
                    )
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("vp-anonymous")
                    .setVehicle(
                        GtfsRealtime.VehiclePosition.newBuilder()
                            .setTrip(GtfsRealtime.TripDescriptor.newBuilder().setTripId("1005229"))
                            .setPosition(
                                GtfsRealtime.Position.newBuilder()
                                    .setLatitude(44.9f)
                                    .setLongitude(-93.2f)
                            )
                    )
            )
            .build()
            .toByteArray()

    fun tripUpdatesFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("tu-1")
                    .setTripUpdate(
                        GtfsRealtime.TripUpdate.newBuilder()
                            .setTrip(
                                GtfsRealtime.TripDescriptor.newBuilder()
                                    .setTripId("1005229")
                                    .setRouteId("901")
                                    .setDirectionId(1)
                                    .setStartDate("20261005")
                                    .setStartTime("25:10:00")
                            )
                            .setVehicle(GtfsRealtime.VehicleDescriptor.newBuilder().setId("bus-4242"))
                            .setTimestamp(1_760_000_000)
                            .addStopTimeUpdate(
                                GtfsRealtime.TripUpdate.StopTimeUpdate.newBuilder()
                                    .setStopId("34")
                                    .setArrival(
                                        GtfsRealtime.TripUpdate.StopTimeEvent.newBuilder()
                                            .setDelay(120)
                                    )
                                    .setDeparture(
                                        GtfsRealtime.TripUpdate.StopTimeEvent.newBuilder()
                                            .setDelay(150)
                                    )
                            )
                    )
            )
            .build()
            .toByteArray()

    fun alertsFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("alert-1")
                    .setAlert(
                        GtfsRealtime.Alert.newBuilder()
                            .setHeaderText(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("Blue Line: buses replace trains")
                                            .setLanguage("en")
                                    )
                            )
                            .addInformedEntity(
                                GtfsRealtime.EntitySelector.newBuilder()
                                    .setRouteId("901")
                                    .setStopId("34")
                            )
                    )
            )
            .build()
            .toByteArray()

    /**
     * An `ACCESSIBILITY_ISSUE` alert (Alert.Effect wire 11) built
     * with the generated bindings: the parity test proves the
     * portable decoder reads the same effect number off the same
     * bytes, and the mapper test proves the domain translation.
     */
    fun accessibilityAlertsFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("alert-access")
                    .setAlert(
                        GtfsRealtime.Alert.newBuilder()
                            .setHeaderText(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("Elevator out of service")
                                            .setLanguage("en")
                                    )
                            )
                            .setSeverityLevel(GtfsRealtime.Alert.SeverityLevel.WARNING)
                            .setEffect(GtfsRealtime.Alert.Effect.ACCESSIBILITY_ISSUE)
                            .addInformedEntity(
                                GtfsRealtime.EntitySelector.newBuilder()
                                    .setRouteId("901")
                                    .setStopId("34")
                            )
                    )
            )
            .build()
            .toByteArray()

    /**
     * A `WEATHER` alert (Alert.Cause wire 8) built with the
     * generated bindings: the parity test proves the portable decoder
     * reads the same cause number off the same bytes, and the mapper
     * test proves the domain translation.
     */
    fun causeAlertsFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("alert-cause")
                    .setAlert(
                        GtfsRealtime.Alert.newBuilder()
                            .setHeaderText(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("Snow delays service")
                                            .setLanguage("en")
                                    )
                            )
                            .setSeverityLevel(GtfsRealtime.Alert.SeverityLevel.WARNING)
                            .setCause(GtfsRealtime.Alert.Cause.WEATHER)
                            .addInformedEntity(
                                GtfsRealtime.EntitySelector.newBuilder()
                                    .setRouteId("901")
                                    .setStopId("34")
                            )
                    )
            )
            .build()
            .toByteArray()

    /**
     * An alert with a bounded `active_period`, a description and a URL (REA R3), built with
     * the generated bindings: the parity test proves the portable decoder reads the same
     * window, URL and description off the same bytes.
     */
    fun windowedAlertsFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("alert-windowed")
                    .setAlert(
                        GtfsRealtime.Alert.newBuilder()
                            .addActivePeriod(
                                GtfsRealtime.TimeRange.newBuilder()
                                    .setStart(1_759_900_000)
                                    .setEnd(1_760_100_000)
                            )
                            .setUrl(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("https://www.metrotransit.org/alerts")
                                            .setLanguage("en")
                                    )
                            )
                            .setHeaderText(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("Blue Line: buses replace trains")
                                            .setLanguage("en")
                                    )
                            )
                            .setDescriptionText(
                                GtfsRealtime.TranslatedString.newBuilder()
                                    .addTranslation(
                                        GtfsRealtime.TranslatedString.Translation.newBuilder()
                                            .setText("Use route 902")
                                            .setLanguage("en")
                                    )
                            )
                            .setSeverityLevel(GtfsRealtime.Alert.SeverityLevel.WARNING)
                            .addInformedEntity(
                                GtfsRealtime.EntitySelector.newBuilder()
                                    .setRouteId("901")
                                    .setStopId("34")
                            )
                    )
            )
            .build()
            .toByteArray()

    fun loopTripUpdatesFeed(): ByteArray =
        GtfsRealtime.FeedMessage.newBuilder()
            .setHeader(
                GtfsRealtime.FeedHeader.newBuilder()
                    .setGtfsRealtimeVersion("2.0")
                    .setTimestamp(1_760_000_000)
            )
            .addEntity(
                GtfsRealtime.FeedEntity.newBuilder()
                    .setId("tu-loop")
                    .setTripUpdate(
                        GtfsRealtime.TripUpdate.newBuilder()
                            .setTrip(
                                GtfsRealtime.TripDescriptor.newBuilder()
                                    .setTripId("T1")
                                    .setRouteId("R1")
                                    .setScheduleRelationship(
                                        GtfsRealtime.TripDescriptor.ScheduleRelationship.CANCELED
                                    )
                            )
                            .setTimestamp(1_760_000_000)
                            .addStopTimeUpdate(
                                GtfsRealtime.TripUpdate.StopTimeUpdate.newBuilder()
                                    .setStopId("S1")
                                    .setStopSequence(1)
                                    .setArrival(
                                        GtfsRealtime.TripUpdate.StopTimeEvent.newBuilder()
                                            .setDelay(60)
                                    )
                            )
                            .addStopTimeUpdate(
                                GtfsRealtime.TripUpdate.StopTimeUpdate.newBuilder()
                                    .setStopId("S1")
                                    .setStopSequence(9)
                                    .setArrival(
                                        GtfsRealtime.TripUpdate.StopTimeEvent.newBuilder()
                                            .setDelay(1500)
                                    )
                            )
                    )
            )
            .build()
            .toByteArray()

    fun malformedPayload(): ByteArray = "this is definitely not a protobuf feed message".toByteArray()
}
