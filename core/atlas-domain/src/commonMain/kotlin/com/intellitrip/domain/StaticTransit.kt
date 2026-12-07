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
     * a departure). Station-internal step-free routing uses
     * `pathways.txt`/`levels.txt` ([Pathway], [Level]): a transfer
     * between two stops is refused in step-free mode when every
     * pathway connecting them is not step-free. That is still not
     * a promise of a full station-internal route — only the
     * transfer the plan actually offers is checked.
     */
    val wheelchairBoarding: Int? = null,
    /**
     * GTFS `platform_code` (stops.txt): the platform, bay, or track the
     * stop sits on (the live Metro Transit feed publishes bay letters
     * such as "A" at transit centers; most stops publish none). Null
     * when the feed omits the column. Shown in the itinerary leg
     * timeline; never invented — a stop with no published platform
     * shows none.
     */
    val platformCode: String? = null,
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
    /**
     * GTFS `from_trip_id` / `to_trip_id` (REA pass 2, OTP transfers
     * types 4/5 + block inference, IDEAS-ONLY): the specific trips a
     * transfer row scopes itself to. Null when the row names no trip
     * (a stop-to-stop row) or the feed omits the columns — the case
     * for every type 0–3 row in practice. Types 4 (stay-seated) and
     * 5 (stay-seated-not-allowed) are meaningless without them: a
     * stay-seated edge is a trip-to-trip edge, and a type-5 veto
     * names an exact trip pair, so the parser drops a type 4/5 row
     * that names no trip pair. Nothing reads these yet: the planner
     * treats [TransferType.STAY_SEATED] and
     * [TransferType.STAY_SEATED_NOT_ALLOWED] as ordinary allowed
     * transfers until the D5 Phase B boarding step gives them
     * stay-seated semantics (and block-derived edges).
     */
    val fromTripKey: TripKey? = null,
    val toTripKey: TripKey? = null,
)

enum class ServiceExceptionType { ADDED, REMOVED }

enum class TransferType {
    RECOMMENDED,
    TIMED,
    TRANSFER,
    NO_TRANSFER,
    /**
     * GTFS `transfer_type` 4, stay-seated (in-vehicle / interlined):
     * the rider stays on the vehicle from [Transfer.fromTripKey] to
     * [Transfer.toTripKey] — no walk, no slack. Parsed and carried
     * since REA pass 2; the planner does not act on it yet (D5
     * Phase B). Previously collapsed to [RECOMMENDED], which planned
     * a stay-seated continuation as an ordinary walk transfer.
     */
    STAY_SEATED,
    /**
     * GTFS `transfer_type` 5, stay-seated-not-allowed: staying seated
     * from [Transfer.fromTripKey] to [Transfer.toTripKey] is
     * prohibited — the veto side of a type-4 edge (and of
     * block-derived interlining). Parsed and carried since REA pass
     * 2; the veto itself is D5 Phase B work. Previously collapsed
     * to [TIMED], which planned a prohibition as a timed connection.
     */
    STAY_SEATED_NOT_ALLOWED,
}

/**
 * One GTFS `pathways.txt` row (audit M12 / Plan L): a step-by-step
 * link between two stops inside a station complex (platform to
 * concourse, concourse to entrance, ...).
 *
 * GTFS defines NO `wheelchair_accessible` column on pathways.txt —
 * the step-free signal is [mode] (2 = stairs, 4 = escalator) plus
 * [stairCount]. The optional [wheelchairAccessible] field is honored
 * when a producer ships that non-standard column (2 bans, as on
 * stops/trips); absent it is unknown, never a ban. See [isStepFree].
 *
 * `levels.txt` ([Level]) names the floors these endpoints sit on;
 * no routing decision reads levels yet — they are parsed, cached
 * and carried so a future station navigator can label a pathway's
 * endpoints by level.
 */
data class Pathway(
    val pathwayId: String,
    val fromStopKey: StopKey,
    val toStopKey: StopKey,
    /** GTFS `pathway_mode`: 1 walkway, 2 stairs, 3 moving sidewalk, 4 escalator, 5 elevator, 6 fare gate, 7 exit gate. Null when the feed omits it. */
    val mode: Int?,
    /** GTFS `is_bidirectional`: 1 means the pathway is traversable both ways. */
    val isBidirectional: Boolean,
    val traversalTimeSeconds: Int?,
    val stairCount: Int?,
    val maxSlope: Double?,
    val minWidth: Double?,
    /**
     * Non-standard `wheelchair_accessible` column, honored when a
     * producer ships it: 2 bans. Absent (null) is unknown, never a
     * ban — the GTFS spec carries no such column on pathways.txt.
     */
    val wheelchairAccessible: Int? = null,
) {
    companion object {
        const val MODE_WALKWAY = 1
        const val MODE_STAIRS = 2
        const val MODE_MOVING_SIDEWALK = 3
        const val MODE_ESCALATOR = 4
        const val MODE_ELEVATOR = 5
        const val MODE_FARE_GATE = 6
        const val MODE_EXIT_GATE = 7
    }

    /**
     * True when this pathway can be traversed step-free. Only explicit
     * bans count: stairs (mode 2), escalators (mode 4), any stair
     * count, or a producer-supplied `wheelchair_accessible == 2`.
     * An unknown mode, or a pathway with no accessibility data at
     * all, is step-free by this rule — banning the unknown would ban
     * every station whose feed publishes pathways without modes,
     * the same only-explicit-2-bans rule as stops and trips.
     */
    val isStepFree: Boolean get() =
        wheelchairAccessible != 2 && mode != MODE_STAIRS && mode != MODE_ESCALATOR &&
            (stairCount ?: 0) <= 0
}

/** One GTFS `levels.txt` row: a named floor of a station complex. */
data class Level(
    val levelId: String,
    /** GTFS `level_index`: 0 is the street level, negative below it. */
    val index: Double?,
    val name: String?,
)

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