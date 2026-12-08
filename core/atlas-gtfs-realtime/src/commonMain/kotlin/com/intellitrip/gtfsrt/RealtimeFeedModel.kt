package com.intellitrip.gtfsrt

/**
 * Portable decoded model of a GTFS-Realtime protobuf `FeedMessage`.
 *
 * The wire format (protobuf) is JVM-only: the JVM actual decodes the Java
 * protobuf bindings into this model, while the mapper/polling code operates
 * only on the model. Optional proto fields are modelled with nulls so the
 * `has*()` checks of the original implementation stay expressible.
 */

data class RtFeedMessage(
    val headerTimestamp: Long = 0,
    val entities: List<RtFeedEntity> = emptyList(),
)

data class RtFeedEntity(
    val id: String,
    val vehiclePosition: RtVehiclePosition? = null,
    val tripUpdate: RtTripUpdate? = null,
    val alert: RtAlert? = null,
)

data class RtVehiclePosition(
    val trip: RtTripDescriptor? = null,
    val vehicle: RtVehicleDescriptor? = null,
    val position: RtPosition? = null,
    /** Raw uint64; 0/absent when unset (mirrors the protobuf default). */
    val timestamp: Long = 0,
)

data class RtPosition(
    /** Null when `hasLatitude()` is false. */
    val latitude: Double? = null,
    /** Null when `hasLongitude()` is false. */
    val longitude: Double? = null,
    val bearing: Double = 0.0,
    val speed: Double = 0.0,
)

data class RtTripDescriptor(
    val tripId: String = "",
    val routeId: String = "",
    /** Null when `hasDirectionId()` is false. */
    val directionId: Int? = null,
    val startDate: String = "",
    val startTime: String = "",
    /**
     * Wire enum number for `TripDescriptor.schedule_relationship`:
     * SCHEDULED=0, ADDED=1, UNSCHEDULED=2, CANCELED=3, DUPLICATED=4,
     * REPLACEMENT=5. Absent on the wire decodes as SCHEDULED (0), the
     * proto default; unknown numbers are mapped to SCHEDULED by the mapper.
     */
    val scheduleRelationship: Int = 0,
)

data class RtVehicleDescriptor(
    val id: String = "",
)

data class RtTripUpdate(
    val trip: RtTripDescriptor? = null,
    val vehicle: RtVehicleDescriptor? = null,
    /** Null when `hasTimestamp()` is false. */
    val timestamp: Long? = null,
    val stopTimeUpdates: List<RtStopTimeUpdate> = emptyList(),
)

data class RtStopTimeUpdate(
    val stopId: String = "",
    val arrival: RtStopTimeEvent? = null,
    val departure: RtStopTimeEvent? = null,
    /** Wire enum: SCHEDULED=0, SKIPPED=1, NO_DATA=2, UNSCHEDULED=3. */
    val scheduleRelationship: Int = 0,
    /**
     * Wire field 1 (`stop_sequence`). Null when the feed omits it; the
     * consumers then fall back to joining by `stopId` alone. A trip that
     * serves one stop twice (loop/circulator) is only distinguishable by
     * this value, so a present value always wins over `stopId`.
     */
    val stopSequence: Int? = null,
)

data class RtStopTimeEvent(
    /** Null when `hasDelay()` is false. */
    val delay: Int? = null,
    /** Absolute event time (epoch seconds), null when `hasTime()` is false. */
    val time: Long? = null,
)

/**
 * GTFS-Realtime `Alert.active_period` entry (`TimeRange`: start = 1, end = 2, epoch seconds).
 *
 * Null start = no lower bound; null end = open-ended. A wire 0 reads as absent on both
 * decoders (the mapper treats 0 as open-ended, following OBA's `to == 0` rule, #990).
 */
data class RtTimeRange(
    val start: Long? = null,
    val end: Long? = null,
)

data class RtAlert(
    val headerText: RtTranslatedString = RtTranslatedString(),
    val descriptionText: RtTranslatedString = RtTranslatedString(),
    /**
     * GTFS-Realtime `Alert.active_period` (wire field 1), in wire order. Empty when the feed
     * states no window — the alert is then assumed always-active (see `isAlertActive`).
     */
    val activePeriod: List<RtTimeRange> = emptyList(),
    /** GTFS-Realtime `Alert.url` (wire field 8), first translation wins at the mapper. */
    val url: RtTranslatedString = RtTranslatedString(),
    /**
     * Raw `Alert.SeverityLevel` number.
     *
     * The official proto numbers the enum 1..4 (`UNKNOWN_SEVERITY = 1`), not
     * 0..3; the generated bindings use the same default. Keeping the wire
     * number here makes the portable decoder byte-for-byte comparable with
     * the Java bindings.
     */
    val severityLevelNumber: Int = 1,
    /**
     * Raw `Alert.Effect` number (wire field 7 — not field 5, which is
     * `informed_entity`).
     *
     * The proto numbers the enum 1..11 with `UNKNOWN_EFFECT = 8` as the
     * default, so an omitted field reads as 8 on both decoders, never 0.
     * Only 11 (`ACCESSIBILITY_ISSUE`) suppresses the board's step-free
     * badge; the mapper translates the number into [AlertEffect].
     */
    val effectNumber: Int = 8,
    val informedEntities: List<RtEntitySelector> = emptyList(),
    /**
     * Raw `Alert.Cause` number (wire field 6).
     *
     * The proto numbers the enum 1..12 with `UNKNOWN_CAUSE = 1` as the
     * default, so an omitted field reads as 1 on both decoders, never 0.
     * The mapper translates the number into [AlertCause]; an unknown
     * future number degrades to UNKNOWN_CAUSE, the same discipline as
     * [effectNumber].
     */
    val causeNumber: Int = 1,
)

data class RtTranslatedString(
    /** Translation texts, in order. The mapper uses the first entry. */
    val translations: List<String> = emptyList(),
)

data class RtEntitySelector(
    val routeId: String = "",
    val stopId: String = "",
)

/**
 * Decodes a GTFS-Realtime payload into the portable model.
 *
 * Platform implementations differ: JVM uses the generated Java protobuf
 * bindings, wasmJs uses [PortableFeedDecoder]. Both must reject malformed
 * bytes by throwing, which the polling client reports as a malformed
 * response rather than an empty feed.
 */
fun interface FeedDecoder {
    fun decode(bytes: ByteArray): RtFeedMessage
}

/** Returns the host platform's [FeedDecoder]. */
expect fun platformFeedDecoder(): FeedDecoder
