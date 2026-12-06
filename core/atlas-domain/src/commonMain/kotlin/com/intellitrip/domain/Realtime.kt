package com.intellitrip.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/** GTFS-Realtime `StopTimeUpdate.ScheduleRelationship` for one stop. */
enum class StopTimeRelationship { SCHEDULED, SKIPPED, NO_DATA, UNSCHEDULED }

data class StopTimeUpdate(
    val stopKey: StopKey,
    val arrivalDelaySeconds: Int?,
    val departureDelaySeconds: Int?,
    /** Absolute provider event time, when the feed sends one instead of a delay. */
    val arrivalTime: Instant? = null,
    val departureTime: Instant? = null,
    /** Skipped/no-data stops must never be presented as a live prediction. */
    val scheduleRelationship: StopTimeRelationship = StopTimeRelationship.SCHEDULED,
    /**
     * GTFS-Realtime `stop_sequence` for this stop on this trip. Null when
     * the feed omits it; consumers then join by [stopKey] alone. When
     * present it is the only way to tell two visits to the same stop apart
     * on a loop/circulator trip, so it always wins over the stop key.
     */
    val stopSequence: Int? = null,
)

data class TripUpdate(
    val tripKey: TripKey,
    val routeKey: RouteKey,
    val vehicleKey: VehicleKey?,
    val directionId: Int?,
    val startDate: LocalDate?,
    val startTime: GtfsServiceTime?,
    /**
     * Provider timestamp for this update: the TripUpdate's own
     * timestamp when the feed sends one, else the feed header
     * timestamp (audit M8 — only ~53% of live TripUpdates carry their
     * own). Null only when the feed carries neither, in which case
     * the update's age is unknowable and consumers must treat it as
     * stale, never as fresh. Never the local fetch instant.
     */
    val timestamp: Instant?,
    val scheduleRelationship: ScheduleRelationship,
    val stopTimeUpdates: List<StopTimeUpdate>,
)

enum class ScheduleRelationship { SCHEDULED, ADDED, UNSCHEDULED, CANCELED, DUPLICATED, REPLACEMENT }

data class VehicleTypeCounts(
    val routeTypeCounts: Map<Int, Int>,
    val exactRevenue: Boolean,
)