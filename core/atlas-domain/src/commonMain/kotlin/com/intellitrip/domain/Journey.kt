package com.intellitrip.domain

import kotlin.time.Duration
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

data class TripPlanRequest(
    val origin: GeoPoint,
    val destination: GeoPoint,
    val departAt: Instant?,
    val arriveBy: Instant?,
    val maxTransfers: Int?,
    val walkSpeedMetersPerSecond: Double = 1.35,
    val maxWalkMeters: Double = 2_000.0,
    /**
     * Step-free mode (audit M12 / Plan L): when true, the static
     * planner never offers a trip with `wheelchairAccessible == 2`
     * and never boards, alights, or transfers at a stop with
     * `wheelchairBoarding == 2`. `0`/unknown is never a ban — most
     * feeds publish no accessibility data at all, and banning the
     * unknown would ban the network — and never a badge: only `1`
     * is positive evidence. False by default: existing behaviour
     * is unchanged until a caller (a future step-free toggle) opts
     * in. The OTP provider honours this flag with `&wheelchair=true`
     * on the plan URL (Plan L UI half); the static planner is the
     * offline path this flag governs.
     */
    val stepFree: Boolean = false,
)

/**
 * A multimodal journey. Transfer confidence lives on each [TransferConnection],
 * never on the journey as a whole (ADR-008 / journey model).
 */
data class JourneyOption(
    val id: String,
    val legs: List<Leg>,
    val transfers: List<TransferConnection>,
    val departure: Instant,
    val arrival: Instant,
) {
    val transferCount: Int get() = transfers.size
    val duration: Duration get() = arrival - departure
}

sealed interface Leg {
    val duration: Duration

    data class WalkLeg(
        val from: GeoPoint,
        val to: GeoPoint,
        val start: Instant,
        override val duration: Duration,
        val meters: Double,
        /**
         * Audit M14 / Plan N: true when [meters] is a great-circle
         * (Haversine) straight-line distance, not a routed street walk.
         * The static planner's legs are always straight-line — the app
         * has no pedestrian graph — so a rider shown this leg must be
         * told the basis (see `legSummary`). OTP legs set this false:
         * they come from OTP's street router. The full fix (on-device
         * pedestrian graph or OTP street-leg delegation) is a Glenn
         * decision (D5), not this interim.
         */
        val isStraightLine: Boolean = true,
        /**
         * Encoded-polyline geometry for this leg (`legGeometry.points`
         * from OTP 2.x; audit T3-m7). Null when the provider sent none
         * (the static planner never sets it). Carried, not decoded:
         * decoding belongs to the renderer.
         */
        val geometryEncodedPolyline: String? = null,
    ) : Leg {
        val end: Instant get() = start + duration
    }

    data class Transit(
        val agencyId: AgencyId?,
        val routeKey: RouteKey,
        val tripKey: TripKey,
        val serviceDate: LocalDate?,
        val fromStopKey: StopKey,
        val toStopKey: StopKey,
        val departure: Instant,
        val arrival: Instant,
        val vehicleKey: VehicleKey?,
        val realtimeStatus: RealtimeStatus,
        val delaySeconds: Int?,
        val scheduledDeparture: Instant?,
        val scheduledArrival: Instant?,
        override val duration: Duration,
        /**
         * Encoded-polyline geometry for this leg (`legGeometry.points`
         * from OTP 2.x; audit T3-m7). Null when the provider sent none
         * (the static planner never sets it). Carried, not decoded:
         * decoding belongs to the renderer.
         */
        val geometryEncodedPolyline: String? = null,
    ) : Leg {
        fun delaySecondsOrZero(): Int = delaySeconds ?: 0
    }

    /** A mode this build does not render as transit, such as a bike-share hop. */
    data class Other(
        val from: GeoPoint,
        val to: GeoPoint,
        val departure: Instant,
        override val duration: Duration,
        val label: String,
    ) : Leg {
        val start: Instant get() = departure
        val end: Instant get() = departure + duration
    }
}

/**
 * A single connection between an arriving leg and a departing leg. Phase 07
 * scores these objects rather than the journey.
 */
data class TransferConnection(
    val arrivingLeg: Leg.Transit,
    val departingLeg: Leg.Transit,
    val transferStop: StopKey,
    val scheduledBuffer: Duration,
    val predictedBuffer: Duration?,
    val walkingDuration: Duration?,
    val confidence: TransferConfidence,
    val rationale: String?,
)

enum class TransferConfidence { HIGH, MEDIUM, LOW, UNKNOWN, SCHEDULED_UNKNOWN }

enum class RealtimeStatus { SCHEDULED, ON_TIME, DELAYED, EARLY, CANCELED, NO_DATA }