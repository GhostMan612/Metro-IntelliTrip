package com.intellitrip.gtfsrt

internal object RealtimeFixtures {

    /**
     * Epoch seconds of the fixed clock the polling-client tests use
     * (2026-10-05T00:00:00Z). Fixtures use it for every header and
     * entity timestamp so they read as fresh against that clock; a
     * feed built from them with an older header is a frozen feed.
     */
    const val FIXTURE_EPOCH_SECONDS = 1_791_158_400L

    fun vehiclePositionsFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "vp-1",
                vehiclePosition = RtVehiclePosition(
                    trip = RtTripDescriptor(
                        tripId = "1005229",
                        routeId = "901",
                        directionId = 1,
                    ),
                    position = RtPosition(
                        latitude = 44.892864,
                        longitude = -93.19815,
                    ),
                    timestamp = FIXTURE_EPOCH_SECONDS,
                    vehicle = RtVehicleDescriptor(id = "bus-4242"),
                ),
            ),
            RtFeedEntity(
                id = "vp-anonymous",
                vehiclePosition = RtVehiclePosition(
                    trip = RtTripDescriptor(tripId = "1005229"),
                    position = RtPosition(
                        latitude = 44.9,
                        longitude = -93.2,
                    ),
                ),
            ),
        ),
    )

    fun tripUpdatesFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "tu-1",
                tripUpdate = RtTripUpdate(
                    trip = RtTripDescriptor(
                        tripId = "1005229",
                        routeId = "901",
                        directionId = 1,
                        startDate = "20261005",
                        startTime = "25:10:00",
                    ),
                    vehicle = RtVehicleDescriptor(id = "bus-4242"),
                    timestamp = FIXTURE_EPOCH_SECONDS,
                    stopTimeUpdates = listOf(
                        RtStopTimeUpdate(
                            stopId = "34",
                            arrival = RtStopTimeEvent(delay = 120),
                            departure = RtStopTimeEvent(delay = 150),
                        ),
                    ),
                ),
            ),
        ),
    )

    fun loopTripUpdatesFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "tu-loop",
                tripUpdate = RtTripUpdate(
                    trip = RtTripDescriptor(
                        tripId = "T1",
                        routeId = "R1",
                        scheduleRelationship = 3,
                    ),
                    timestamp = FIXTURE_EPOCH_SECONDS,
                    stopTimeUpdates = listOf(
                        RtStopTimeUpdate(
                            stopId = "S1",
                            arrival = RtStopTimeEvent(delay = 60),
                            stopSequence = 1,
                        ),
                        RtStopTimeUpdate(
                            stopId = "S1",
                            arrival = RtStopTimeEvent(delay = 1500),
                            stopSequence = 9,
                        ),
                    ),
                ),
            ),
        ),
    )

    fun alertsFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "alert-1",
                alert = RtAlert(
                    headerText = RtTranslatedString(
                        translations = listOf("Blue Line: buses replace trains"),
                    ),
                    informedEntities = listOf(
                        RtEntitySelector(routeId = "901", stopId = "34"),
                    ),
                ),
            ),
        ),
    )

    /**
     * An `ACCESSIBILITY_ISSUE` alert (Alert.Effect wire 11) for the
     * elevator at stop 34 on route 901: the fixture the board's badge
     * suppression and the mapper's effect translation are tested
     * against. An alert with no effect decodes as UNKNOWN_EFFECT (8),
     * never as this value.
     */
    fun accessibilityAlertFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "alert-access",
                alert = RtAlert(
                    headerText = RtTranslatedString(
                        translations = listOf("Elevator out of service"),
                    ),
                    severityLevelNumber = 3,
                    effectNumber = 11,
                    informedEntities = listOf(
                        RtEntitySelector(routeId = "901", stopId = "34"),
                    ),
                ),
            ),
        ),
    )

    /**
     * An alert with a bounded `active_period`, a description and a URL (REA R3): the window
     * covers one hour either side of the fixture clock, so it is active at the fixture instant.
     */
    fun windowedAlertsFeed(): RtFeedMessage = RtFeedMessage(
        headerTimestamp = FIXTURE_EPOCH_SECONDS,
        entities = listOf(
            RtFeedEntity(
                id = "alert-windowed",
                alert = RtAlert(
                    headerText = RtTranslatedString(
                        translations = listOf("Blue Line: buses replace trains"),
                    ),
                    descriptionText = RtTranslatedString(
                        translations = listOf("Use route 902"),
                    ),
                    activePeriod = listOf(
                        RtTimeRange(
                            start = FIXTURE_EPOCH_SECONDS - 3_600,
                            end = FIXTURE_EPOCH_SECONDS + 3_600,
                        ),
                    ),
                    url = RtTranslatedString(
                        translations = listOf("https://www.metrotransit.org/alerts"),
                    ),
                    severityLevelNumber = 3,
                    informedEntities = listOf(
                        RtEntitySelector(routeId = "901", stopId = "34"),
                    ),
                ),
            ),
        ),
    )

    fun malformedPayload(): ByteArray = "this is definitely not a protobuf feed message".encodeToByteArray()
}
