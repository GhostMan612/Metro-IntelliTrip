package com.intellitrip.domain

import kotlinx.datetime.Instant

enum class VehicleType { BUS, RAIL, FERRY, OTHER }

data class Vehicle(
    val key: VehicleKey,
    val routeKey: RouteKey?,
    val tripKey: TripKey?,
    val position: GeoPoint,
    val bearing: Double?,
    val speedMps: Double?,
    val updatedAt: Instant,
    val vehicleType: VehicleType,
)

enum class AlertSeverity { INFO, WARNING, SEVERE }

/**
 * GTFS-Realtime `Alert.Effect` (wire enum, audit M12 / Plan L).
 *
 * The enum's declaration order is NOT the wire order:
 * UNKNOWN_EFFECT is wire 8, not 0. The mapper translates the raw
 * wire number, so an unknown future value degrades to
 * [UNKNOWN_EFFECT] rather than crashing the feed. Only
 * [ACCESSIBILITY_ISSUE] (wire 11) suppresses the board's
 * step-free badge; every other effect leaves it alone.
 */
enum class AlertEffect {
    UNKNOWN_EFFECT,
    NO_SERVICE,
    REDUCED_SERVICE,
    SIGNIFICANT_DELAYS,
    DETOUR,
    ADDITIONAL_SERVICE,
    MODIFIED_SERVICE,
    OTHER_EFFECT,
    STOP_MOVED,
    NO_EFFECT,
    ACCESSIBILITY_ISSUE,
}

data class ServiceAlert(
    val id: String,
    val headline: String,
    val severity: AlertSeverity,
    val affectedRoutes: Set<RouteKey>,
    val affectedStops: Set<StopKey>,
    val affectsAgency: AgencyId?,
    /** Decoded from `Alert.effect` (wire field 7); UNKNOWN_EFFECT when the feed omits it. */
    val effect: AlertEffect = AlertEffect.UNKNOWN_EFFECT,
)