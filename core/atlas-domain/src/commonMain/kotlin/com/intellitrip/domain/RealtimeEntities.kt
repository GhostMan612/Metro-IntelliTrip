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

/**
 * GTFS-Realtime `Alert.Cause` (wire enum, audit T2-m5 remainder).
 *
 * The enum's declaration order is NOT the wire order:
 * UNKNOWN_CAUSE is wire 1, not 0. The mapper translates the raw
 * wire number, so an unknown future value degrades to
 * [UNKNOWN_CAUSE] rather than crashing the feed — the same
 * discipline as [AlertEffect].
 */
enum class AlertCause {
    UNKNOWN_CAUSE,
    OTHER_CAUSE,
    TECHNICAL_PROBLEM,
    STRIKE,
    DEMONSTRATION,
    ACCIDENT,
    HOLIDAY,
    WEATHER,
    MAINTENANCE,
    CONSTRUCTION,
    POLICE_ACTIVITY,
    MEDICAL_EMERGENCY,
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
    /** Decoded from `Alert.cause` (wire field 6); UNKNOWN_CAUSE when the feed omits it. */
    val cause: AlertCause = AlertCause.UNKNOWN_CAUSE,
    /** First `description_text` translation, when the feed sends one; null when absent. */
    val description: String? = null,
    /** First `url` translation, when the feed sends one; null when absent. */
    val url: String? = null,
    /**
     * GTFS-Realtime `active_period` (wire field 1), preserved in wire order. Empty when the feed
     * states no window — the alert is then assumed always-active (see [isAlertActive]).
     */
    val activePeriod: List<AlertActiveWindow> = emptyList(),
)

/**
 * One GTFS-Realtime `Alert.active_period` entry (`TimeRange`): null start = no lower bound,
 * null end = open-ended. A wire 0 on either side reads as null at the mapper (OBA #990: a
 * `to` of 0 means no end).
 */
data class AlertActiveWindow(
    val start: Instant?,
    val end: Instant?,
)

/**
 * A key over an alert's rider-visible content (headline, description, url, severity). Two alerts
 * that present identically to the rider share a key even if their id or active windows differ —
 * which is how republished-duplicate alerts are collapsed (OBA #1593).
 *
 * Adapted from OneBusAway Android (`models/ObaSituationExtensions.kt`, `contentKey`, Apache-2.0,
 * upstream HEAD `27c5818`, 2026-11-02): OBA's key also covers advice and reason. Metro's
 * `ServiceAlert` now carries `cause` (the reason) but the key still covers only the
 * rider-visible text + severity, so a cause-only republish does not split a group.
 * Fields are joined with a NUL separator so adjacent values
 * can't run together and collide across field boundaries.
 */
val ServiceAlert.contentKey: String
    get() = listOf(headline, description, url, severity.name)
        .joinToString("\u0000") { it.orEmpty() }

/**
 * Whether [alert] is active at [now]: [now] falls within one of its active windows, or the alert
 * carries no window information and is assumed always-active.
 *
 * Adapted from OneBusAway Android (`util/SituationUtils.kt`, `isActiveWindowForSituation`,
 * Apache-2.0, upstream HEAD `27c5818`, 2026-11-02). [now] must be the feed's header timestamp
 * whenever the windows come from a feed response, so the comparison cancels device clock skew
 * (OBA #1612); callers fall back to the device fetch instant only when the feed carries no
 * header timestamp. Pure function of its inputs — it reads no clock.
 */
fun isAlertActive(alert: ServiceAlert, now: Instant): Boolean {
    val windows = alert.activePeriod
    if (windows.isEmpty()) {
        // We assume an alert is active if it doesn't contain any active window information.
        return true
    }
    return windows.any { window ->
        // The window must have started (guards future-dated windows), and either be
        // open-ended (end == null means no end — see #990) or not yet ended.
        (window.start == null || window.start <= now) &&
            (window.end == null || now <= window.end)
    }
}

/** One active, de-duplicated alert row: the representative plus every id grouped under it. */
data class ActiveAlertGroup(
    val contentKey: String,
    val representative: ServiceAlert,
    val alertIds: Set<String>,
)

/**
 * Folds a feed's alerts into active-alert rows (OBA #1593). Filters to the active set FIRST,
 * then groups by [contentKey] so an expired duplicate can't become a group's representative and
 * suppress a still-active one. Each row carries the full set of grouped ids
 * ([ActiveAlertGroup.alertIds]) so hide state can be tracked across the feed rotating an
 * alert's id.
 *
 * Adapted from OneBusAway Android (`ui/arrivals/ArrivalsRepository.kt`, `planActiveAlerts`,
 * Apache-2.0, upstream HEAD `27c5818`, 2026-11-02). Pure grouping only — no store write — so
 * it is JVM-unit-testable with no I/O. The grouping half is consumed by the alert UI (gap #9);
 * the active-window filter half is applied today in `IntelliTripViewModel.onServiceAlerts`.
 */
fun planActiveAlerts(
    alerts: List<ServiceAlert>,
    now: Instant,
): List<ActiveAlertGroup> = alerts.filter { isAlertActive(it, now) }
    .groupBy { it.contentKey }
    .map { (contentId, group) ->
        val representative = group.first()
        ActiveAlertGroup(
            contentKey = contentId,
            representative = representative,
            alertIds = group.mapTo(mutableSetOf()) { it.id },
        )
    }

/**
 * The representative *active* service-alert id for a departure: the first of the departure's
 * referenced [alertIds] that is currently active, or null when none apply. Drives the per-row
 * alert indicator (OBA #1687 Bug 2) so a row lights up only for an alert the banner is also
 * surfacing.
 *
 * Adapted from OneBusAway Android (`ui/arrivals/ArrivalsRepository.kt`, `activeAlertFor`,
 * Apache-2.0, upstream HEAD `27c5818`, 2026-11-02). Wired when per-departure alert linkage
 * lands (gap #3); Metro departures carry no alert ids yet.
 */
fun activeAlertFor(alertIds: List<String>, activeAlertIds: Set<String>): String? =
    alertIds.firstOrNull { it in activeAlertIds }

/**
 * Maps a GTFS-Realtime `Alert.SeverityLevel` wire number onto [AlertSeverity].
 *
 * The rule is OneBusAway's `severityOf` (`ui/arrivals/ArrivalsRepository.kt`, Apache-2.0,
 * upstream HEAD `27c5818`, 2026-11-02): UNKNOWN_SEVERITY / an unknown future number is never
 * silently demoted to INFO — it maps to WARNING, like every other unstated severity. Only an
 * explicit INFO (wire 2) is INFO.
 */
fun alertSeverityOf(levelNumber: Int): AlertSeverity = when (levelNumber) {
    4 -> AlertSeverity.SEVERE
    3 -> AlertSeverity.WARNING
    2 -> AlertSeverity.INFO
    else -> AlertSeverity.WARNING
}