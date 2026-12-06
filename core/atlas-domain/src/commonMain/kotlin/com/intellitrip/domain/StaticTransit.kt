package com.intellitrip.domain

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

data class Route(
    val key: RouteKey,
    val agencyId: AgencyId?,
    val shortName: String?,
    val longName: String?,
    val description: String?,
    val routeType: Int,
    val url: String?,
    val color: String?,
    val textColor: String?,
    val sortOrder: Int?,
)

data class Stop(
    val key: StopKey,
    val code: String?,
    val name: String,
    val description: String?,
    val location: GeoPoint,
    val url: String?,
    val locationType: Int?,
    val parentStation: StopKey?,
    val zoneId: String?,
    /**
     * GTFS `wheelchair_boarding` (audit M12 / Plan L): 0 = no
     * accessibility information, 1 = the stop can be boarded by a
     * wheelchair user (some accessible path exists), 2 = the stop
     * cannot be boarded by a wheelchair user. Null when the feed
     * omits the column.
     *
     * This is the field the rider actually needs — the trip-level
     * `Trip.wheelchairAccessible` says nothing about whether the
     * platform itself can be reached. A step-free plan refuses
     * boarding/alighting/transfer at a stop with this value `2`
     * (never `0`/unknown: unknown is not a ban, and never a badge:
     * only `1` on the trip, with no `2` veto from the stop, badges
     * a departure). Station-internal step-free routing still needs
     * `pathways.txt`/`levels.txt`, which this fix deliberately does
     * not parse — a stop flag alone cannot promise it.
     */
    val wheelchairBoarding: Int? = null,
)

data class Trip(
    val key: TripKey,
    val routeKey: RouteKey,
    val serviceKey: ServiceKey,
    val headsign: String?,
    val directionId: Int?,
    val blockId: String?,
    val shapeKey: ShapeKey?,
    val wheelchairAccessible: Int?,
    /**
     * GTFS `bikes_allowed` (audit M14 / Plan N): 0 = no bicycle
     * information, 1 = the vehicle can carry at least one bicycle,
     * 2 = no bicycles allowed. Null when the feed omits the column.
     *
     * Parsed and stored (including in the binary cache, v3) so the value
     * survives a cold start, but consumed by nothing yet: the app offers
     * no cycling mode (TravelMode is transit or walk-only), so there is
     * no bike-mode routing to refuse a banning trip onto. When a bike
     * mode is ever offered, it must refuse trips with this value `2`
     * instead of silently handing the rider walk legs at 1.35 m/s.
     */
    val bikesAllowed: Int? = null,
)

data class StopTime(
    val tripKey: TripKey,
    val stopKey: StopKey,
    val stopSequence: Int,
    val arrivalTime: GtfsServiceTime?,
    val departureTime: GtfsServiceTime?,
    val pickupType: Int?,
    val dropOffType: Int?,
    val timepoint: Int?,
    val shapeDistTraveled: Double?,
)

data class Calendar(
    val serviceKey: ServiceKey,
    val daysOfWeek: Set<DayOfWeek>,
    val startDate: LocalDate,
    val endDate: LocalDate,
)

data class CalendarDate(
    val serviceKey: ServiceKey,
    val date: LocalDate,
    val exceptionType: ServiceExceptionType,
)

data class Shape(
    val key: ShapeKey,
    val points: List<GeoPoint>,
)

data class Frequency(
    val tripKey: TripKey,
    val startTime: GtfsServiceTime,
    val endTime: GtfsServiceTime,
    val headwaySeconds: Int,
    val exactTimes: Int?,
) {
    /**
     * GTFS `exact_times=1` means schedule-based: the trip runs exactly at
     * its `stop_times.txt` times and the frequency window must not be
     * expanded into synthetic headway runs. `exact_times=0` (or absent)
     * means frequency-based: the template repeats every [headwaySeconds].
     *
     * This is the one place that answers the question, so the planner and
     * the departure board cannot drift apart a second time.
     */
    val isScheduleBased: Boolean get() = exactTimes == 1
}

data class Transfer(
    val fromStopKey: StopKey,
    val toStopKey: StopKey,
    val type: TransferType,
    val minTransferSeconds: Int?,
)

enum class ServiceExceptionType { ADDED, REMOVED }

enum class TransferType { RECOMMENDED, TIMED, TRANSFER, NO_TRANSFER }

data class FeedMetadata(
    val feedId: FeedId,
    val publisherName: String?,
    val publisherUrl: String?,
    val lang: String?,
    val version: String?,
    val hash: String?,
    val fetchedAt: Instant,
    val validFrom: LocalDate?,
    val validTo: LocalDate?,
    val sourceUrl: String?,
)