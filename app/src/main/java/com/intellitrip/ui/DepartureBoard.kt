package com.intellitrip.ui

import com.intellitrip.domain.AlertEffect
import com.intellitrip.domain.Frequency
import com.intellitrip.domain.GeoPoint
import com.intellitrip.domain.GeoMath
import com.intellitrip.domain.GtfsServiceTime
import com.intellitrip.domain.Route
import com.intellitrip.domain.ServiceAlert
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.Trip
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

/** What the displayed time actually proves. */
enum class DepartureStatus {
    /** Printed timetable only. */
    SCHEDULED,

    /** A fresh, stop-specific GTFS-Realtime prediction. */
    LIVE,

    /**
     * A fresh prediction earlier than the printed time by at least
     * [com.intellitrip.DepartureRealtime.EARLY_THRESHOLD_SECONDS]
     * (audit T2-m2). An early bus is a live prediction, not a schedule
     * row: the rider can still catch it, just sooner than printed.
     */
    EARLY,

    /** The provider says this trip will not serve the stop. */
    SKIPPED,

    /** The provider cancelled the trip. */
    CANCELED,
}

/**
 * One upcoming departure at a nearby stop.
 *
 * Provenance is part of the value rather than decoration. The recovery plan is
 * explicit that a fabricated ETA is worse than no ETA, so every departure says
 * whether its time came from a stop-specific prediction or from the printed
 * timetable, and [isLive] is the only thing allowed to drive the green "Live"
 * badge. A vehicle position alone is [vehicleReporting], not a prediction.
 */
data class Departure(
    val stopName: String,
    /**
     * The exact stop this departure leaves from. Names are not unique in GTFS
     * (opposite-direction platforms and station complexes share one), so the
     * board and every tap-through resolve the stop by key.
     */
    val stopKey: StopKey,
    val routeShortName: String?,
    val routeLongName: String?,
    val headsign: String?,
    val routeColor: String?,
    val scheduledTime: Instant,
    val isLive: Boolean,
    /** A vehicle is reporting this trip, even when it supplied no stop ETA. */
    val vehicleReporting: Boolean = false,
    /** Timestamp of the stop prediction that justified the displayed time. */
    val vehicleUpdatedAt: Instant?,
    val status: DepartureStatus = DepartureStatus.SCHEDULED,
    /** Age of the prediction in seconds at board build time. */
    val predictionAgeSeconds: Long? = null,
    /** Minutes until departure, computed once at build time and never negative. */
    val minutesUntil: Int,
    /** Headway in minutes when the trip is frequency-based, e.g. "every 10 min". */
    val headwayMinutes: Int? = null,
    /** Distance from the rider in meters, when known. */
    val distanceMeters: Double? = null,
    /** Straight-line walk time in minutes at 1.35 m/s, when distance is known. */
    val walkMinutes: Int? = null,
    /**
     * True when [scheduledTime] is an interpolated estimate from the shared
     * Plan E Stage B engine (a stop time the feed did not publish), or was
     * borrowed from the row's arrival time on the direct-call path. The
     * time is approximate, never a published departure.
     * Kept last so existing positional constructions keep compiling.
     */
    val isApproximate: Boolean = false,
    /**
     * True when this departure is known step-free boardable (audit M12 /
     * Plan L): the trip publishes `wheelchair_accessible == 1` and the
     * boarding stop does not publish `wheelchair_boarding == 2`. Only
     * `1` is positive evidence — `0`/unknown is never treated as
     * accessible — and a stop the feed marks unboardable vetoes the
     * badge even when the vehicle claims access. An
     * `ACCESSIBILITY_ISSUE` service alert informing this boarding
     * stop or this trip's route also vetoes it (see
     * [DepartureBoard.build]): the row renders the alert note
     * instead of the badge, never a badge the alert contradicts.
     */
    val isWheelchairAccessible: Boolean = false,
    /**
     * Headline of the `ACCESSIBILITY_ISSUE` alert that suppressed
     * the step-free badge for this departure, or null when no alert
     * did. Set only when the departure would otherwise have been
     * badged — the note explains a missing badge, it is not a
     * general alerts feed for the stop. The row renders it in place
     * of the badge chip, and the TalkBack sentence names it.
     */
    val accessibilityAlertHeadline: String? = null,
) {
    /** Present-tense wait text; "Due" when under a minute. */
    val wait: String
        get() = when {
            minutesUntil <= 0 -> "Due"
            else -> "$minutesUntil min"
        }

    /**
     * Screen-reader sentence.
     *
     * Names the route, the direction, the wait and the provenance, so a rider using
     * TalkBack gets the whole fact rather than the word "marker".
     */
    fun accessibilityLabel(): String {
        val route = routeShortName ?: routeLongName ?: "Bus"
        val where = headsign?.takeIf { it.isNotBlank() }?.let { " to $it" } ?: ""
        val kind = when (status) {
            DepartureStatus.LIVE -> "live"
            DepartureStatus.EARLY -> "early"
            DepartureStatus.CANCELED -> "canceled"
            DepartureStatus.SKIPPED -> "skipped"
            DepartureStatus.SCHEDULED ->
                if (vehicleReporting) "scheduled, vehicle reporting" else "scheduled"
        }
        val freq = headwayMinutes?.let { ", every $it min" } ?: ""
        val approx = if (isApproximate) ", approximate time" else ""
        // A suppressed badge is never announced as accessible: the
        // alert headline replaces the claim in the same sentence, so
        // a screen reader gets the contradiction, not the promise.
        val chair = when {
            accessibilityAlertHeadline != null -> ", accessibility alert: $accessibilityAlertHeadline"
            isWheelchairAccessible -> ", wheelchair accessible"
            else -> ""
        }
        return "Route $route$where, $stopName, ${wait.lowercase()}, $kind$freq$approx$chair"
    }
}

/**
 * Nearby departures, computed from the schedule actually stored on the device.
 *
 * Two rules keep this honest:
 *
 * - Times come from the feed's stop_times via the disk index, interpreted against the
 *   feed's service day. GTFS allows hours above 24, so a trip at 25:30 belongs to the
 *   following morning and is not wrapped into "01:30 tonight".
 * - A time is only labeled live when a matching trip is reporting AND a stop-specific
 *   reported departure time exists. A vehicle position alone is not an ETA.
 */
object DepartureBoard {

    /**
     * Bound for frequency expansion. A 2h board horizon cannot legitimately
     * contain more than 120 one-minute runs; the larger cap protects against
     * malformed data without changing real results.
     */
    private const val MAX_FREQUENCY_RUNS = 300

    /**
     * Builds the board for stops near [origin].
     *
     * @param stops nearby stops, already sorted by distance.
     * @param departuresFor returns the scheduled departures at one stop.
     * @param liveTrips trip keys with a current vehicle report.
     * @param routesByKey and [tripsByKey] resolve labels.
     * @param accessibilityAlerts live GTFS-Realtime service alerts. An
     * `ACCESSIBILITY_ISSUE` alert informing a boarding stop or a trip's
     * route suppresses that departure's step-free badge and attaches
     * the alert headline instead; every other effect leaves the badge
     * alone. Alerts for other stops/routes never suppress.
     */
    fun build(
        now: Instant,
        origin: GeoPoint?,
        stops: List<Stop>,
        radiusMeters: Double,
        departuresFor: (Stop) -> List<ScheduledDeparture>,
        liveTrips: Set<String>,
        routesByKey: Map<String, Route>,
        tripsByKey: Map<String, Trip>,
        maxStops: Int = 6,
        perStop: Int = 3,
        // GTFS times are agency-local. Default to the feed's zone; callers with
        // a feed should pass the agency timezone explicitly.
        zone: TimeZone = TimeZone.of("America/Chicago"),
        headwayMinutesByTrip: Map<String, Int> = emptyMap(),
        accessibilityAlerts: List<ServiceAlert> = emptyList(),
    ): List<Departure> {
        val nearby = origin?.let { point ->
            stops.filter { abs(metersBetween(point, it.location)) <= radiusMeters }
                .sortedBy { abs(metersBetween(point, it.location)) }
                .take(maxStops)
        } ?: stops.take(maxStops)

        return nearby.flatMap { stop ->
            departuresFor(stop).asSequence()
                // Compare the *effective* time before applying the per-stop cap.
                // An index's iteration order is not a departure-time ordering,
                // and a reported update may move a trip ahead of another.
                .map { scheduled ->
                    val predicted = when (scheduled.status) {
                        DepartureStatus.CANCELED, DepartureStatus.SKIPPED -> null
                        else -> scheduled.reportedTime
                    }
                    scheduled to (predicted ?: scheduled.departure)
                }
                .filter { (_, departure) -> departure > now - 60.seconds }
                .sortedBy { (_, departure) -> departure }
                .take(perStop)
                .map { (scheduled, effectiveTime) ->
                    val trip = tripsByKey[scheduled.tripId]
                    val route = trip?.let { routesByKey[it.routeKey.routeId] }
                    val live = liveTrips.contains(scheduled.tripId)
                    val status = when {
                        scheduled.status == DepartureStatus.CANCELED -> DepartureStatus.CANCELED
                        scheduled.status == DepartureStatus.SKIPPED -> DepartureStatus.SKIPPED
                        scheduled.status == DepartureStatus.EARLY -> DepartureStatus.EARLY
                        scheduled.reportedTime != null -> DepartureStatus.LIVE
                        else -> DepartureStatus.SCHEDULED
                    }
                    // Reported time is stop-specific; vehicle presence only annotates the trip.
                    val when_ = effectiveTime
                    val dist = origin?.let { metersBetween(it, stop.location) }
                    // Audit M12 / Plan L UI half: an ACCESSIBILITY_ISSUE
                    // alert informing this boarding stop or this trip's
                    // route vetoes the badge. The headline rides on the
                    // departure so the row can say why the badge is
                    // missing instead of silently dropping it — but only
                    // when the departure would otherwise have been
                    // badged. An alert naming a stop or route this
                    // departure does not use never suppresses it.
                    val wouldBadge = trip?.wheelchairAccessible == 1 &&
                        stop.wheelchairBoarding != 2
                    val accessAlert = if (wouldBadge) {
                        accessibilityAlerts.firstOrNull { alert ->
                            alert.effect == AlertEffect.ACCESSIBILITY_ISSUE &&
                                (alert.affectedStops.contains(stop.key) ||
                                    (trip?.routeKey != null && alert.affectedRoutes.contains(trip.routeKey)))
                        }
                    } else {
                        null
                    }
                    Departure(
                        stopName = stop.name,
                        stopKey = stop.key,
                        routeShortName = route?.shortName,
                        routeLongName = route?.longName,
                        headsign = trip?.headsign,
                        routeColor = route?.color,
                        scheduledTime = when_,
                        isLive = status == DepartureStatus.LIVE,
                        isApproximate = scheduled.isApproximate,
                        // Audit M12 / Plan L: the badge is positive
                        // evidence only — trip == 1, with no == 2 veto
                        // from the boarding stop, and no contradicting
                        // accessibility alert. Unknown on either
                        // side never badges.
                        isWheelchairAccessible = wouldBadge && accessAlert == null,
                        accessibilityAlertHeadline = accessAlert?.headline,
                        vehicleReporting = live,
                        vehicleUpdatedAt = scheduled.reportedAt,
                        status = status,
                        predictionAgeSeconds = scheduled.reportedAt?.let {
                            (now - it).inWholeSeconds.coerceAtLeast(0)
                        },
                        minutesUntil = ((when_ - now).inWholeSeconds / 60).toInt(),
                        headwayMinutes = headwayMinutesByTrip[scheduled.tripId],
                        distanceMeters = dist,
                        walkMinutes = dist?.let { com.intellitrip.domain.GeoMath.walkMinutes(it) },
                    )
                }
                // Only what a rider could still board. Filter on the displayed
                // time, so a prediction that has already gone is not shown as
                // if it were still ahead.
                .filter { it.scheduledTime > now - 60.seconds }
                .sortedBy { it.scheduledTime }
                .take(perStop)
                .toList()
        }.sortedBy { it.scheduledTime }
    }

    /**
     * The stale badge for the departure board.
     *
     * The board-level counterpart to OBA's `ArrivalsUiState.Content.isStale`:
     * when a poll failed (or the provider served its own stale copy) the
     * board keeps showing the last good departures, and this badge says so
     * instead of leaving the rider to guess why the times stopped moving.
     * Pure, so it is JVM-unit-testable ([DepartureBoardTest]).
     *
     * @param isStale true when the departures on screen are last-good data.
     * @param lastGoodAt when the last good realtime snapshot was received,
     *   or null when it is not known (the badge then carries no age).
     * @param now the instant the badge is rendered at.
     * @return the badge text, or null when the board is fresh and no badge
     *   belongs on it.
     */
    fun staleBadgeText(isStale: Boolean, lastGoodAt: Instant?, now: Instant): String? {
        if (!isStale) return null
        val ageMinutes = lastGoodAt?.let { ((now - it).inWholeSeconds / 60).coerceAtLeast(0L) }
        val age = when (ageMinutes) {
            null -> ""
            0L -> " · updated just now"
            1L -> " · updated 1 min ago"
            else -> " · updated $ageMinutes min ago"
        }
        return "Showing last good departures — live data unavailable$age"
    }

    /** One scheduled departure as stored in the feed, resolved to absolute time. */
    data class ScheduledDeparture(
        val tripId: String,
        val departure: Instant,
        /** Stop-specific realtime prediction, never a bare vehicle presence. */
        val reportedTime: Instant? = null,
        /** Provider timestamp of [reportedTime]. */
        val reportedAt: Instant? = null,
        /** Explicit skipped/canceled state supplied by the provider. */
        val status: DepartureStatus = DepartureStatus.SCHEDULED,
        /** The GTFS service date this occurrence belongs to. */
        val serviceDate: LocalDate? = null,
        /** The stop this occurrence serves. */
        val stopId: String? = null,
        /**
         * Static `stop_sequence` of this occurrence, carried so the
         * realtime join can tell two visits to the same stop apart on a
         * loop/circulator trip. Null when the caller does not know it.
         */
        val stopSequence: Int? = null,
        /** Frequency run start, used to match a stop update to its run. */
        val frequencyRunStartSeconds: Int? = null,
        /**
         * True when [departure] is an interpolated estimate from the shared
         * Plan E Stage B engine (or, on the direct-call path, borrowed from
         * the row's arrival time because the feed published no departure
         * time). An interpolated time is approximate: it is never presented
         * as a published departure.
         * Kept last so existing positional constructions keep compiling.
         */
        val isApproximate: Boolean = false,
    )

    /**
     * Expands one stop-time row into the actual boardable occurrences near
     * [now], binding every occurrence to the service date that made it valid.
     *
     * The old board tested "is any candidate date active?" and then resolved a
     * separate wall-clock time. That could advertise a trip on a date it does
     * not run. Here the date is chosen first, and only that date's occurrence
     * is constructed.
     */
    fun occurrences(
        tripId: String,
        stopId: String,
        serviceTime: GtfsServiceTime,
        activeDates: List<LocalDate>,
        zone: TimeZone,
        now: Instant,
        frequencies: List<Frequency> = emptyList(),
        firstDepartureSeconds: Int? = null,
        horizon: Duration = 2.hours,
        /** Static `stop_sequence` of the stop-time row being expanded. */
        stopSequence: Int? = null,
        /**
         * True when [serviceTime] is an interpolated estimate from the
         * shared Plan E Stage B engine (or borrowed from the row's arrival
         * time on the direct-call path). Carried onto every occurrence so
         * the board can mark the departure approximate instead of
         * presenting an estimate as published.
         */
        isApproximate: Boolean = false,
    ): List<ScheduledDeparture> {
        val earliest = now - 60.seconds
        val latest = now + horizon
        val out = mutableListOf<ScheduledDeparture>()

        // Schedule-based rows (`exact_times=1`) run exactly at the published
        // stop times: they are never expanded into headway runs. Only
        // frequency-based rows expand (see Frequency.isScheduleBased).
        val headwayFrequencies = frequencies.filter { !it.isScheduleBased }
        val hasScheduleBasedRow = frequencies.any { it.isScheduleBased }
        val first = firstDepartureSeconds ?: serviceTime.secondsSinceServiceDayStart

        if (headwayFrequencies.isEmpty()) {
            activeDates.forEach { date ->
                val instant = onServiceDate(serviceTime, date, zone)
                if (instant >= earliest && instant <= latest) {
                    out += ScheduledDeparture(
                        tripId = tripId,
                        departure = instant,
                        serviceDate = date,
                        stopId = stopId,
                        stopSequence = stopSequence,
                        // A schedule-based trip runs once at its published
                        // times; its realtime run start is the trip's first
                        // departure, so predictions still join to it.
                        frequencyRunStartSeconds = if (hasScheduleBasedRow) first else null,
                        isApproximate = isApproximate,
                    )
                }
            }
            return out
        }

        // A schedule-based row also contributes its published template
        // occurrence; the headway rows expand below. distinctBy at the end
        // drops the duplicate when a headway run lands exactly on the
        // template time.
        if (hasScheduleBasedRow) {
            activeDates.forEach { date ->
                val instant = onServiceDate(serviceTime, date, zone)
                if (instant >= earliest && instant <= latest) {
                    out += ScheduledDeparture(
                        tripId = tripId,
                        departure = instant,
                        serviceDate = date,
                        stopId = stopId,
                        stopSequence = stopSequence,
                        frequencyRunStartSeconds = first,
                        isApproximate = isApproximate,
                    )
                }
            }
        }

        // Expand each frequency window on its own service date. The template
        // stop time is shifted by the offset from the trip's first departure,
        // exactly as the planner does.
        for (date in activeDates) {
            for (frequency in headwayFrequencies) {
                if (frequency.headwaySeconds <= 0) continue
                var runStart = frequency.startTime.secondsSinceServiceDayStart
                var count = 0
                while (runStart <= frequency.endTime.secondsSinceServiceDayStart && count < MAX_FREQUENCY_RUNS) {
                    val seconds = serviceTime.secondsSinceServiceDayStart + runStart - first
                    if (seconds >= 0) {
                        val instant = GtfsServiceTime.instantOn(seconds, date, zone)
                        if (instant > latest) break
                        if (instant >= earliest) {
                            out += ScheduledDeparture(
                                tripId = tripId,
                                departure = instant,
                                serviceDate = date,
                                stopId = stopId,
                                stopSequence = stopSequence,
                                frequencyRunStartSeconds = runStart,
                                isApproximate = isApproximate,
                            )
                        }
                    }
                    runStart += frequency.headwaySeconds
                    count++
                }
            }
        }
        // A frequency template and adjacent service dates must never double-list
        // the same physical departure.
        return out.distinctBy { Triple(it.tripId, it.serviceDate, it.departure) }
    }

    /** Constructs one occurrence on an explicit service date, preserving >24h times. */
    fun onServiceDate(serviceTime: GtfsServiceTime, serviceDate: LocalDate, zone: TimeZone): Instant =
        serviceTime.instantOn(serviceDate, zone)

    /**
     * Headway pill for one frequency-based trip at [now] (audit T3-m5).
     *
     * Selects the frequency row whose window contains the board time —
     * a peak row must not label an off-peak departure — and falls back
     * to the first non-schedule-based row only when no window matches
     * (e.g. the board is built outside every window). Schedule-based
     * rows (`exact_times=1`) never earn a pill: they run at published
     * times, not every N minutes, so they return 0 and the caller drops
     * them. The board time is read in the agency zone, and yesterday's
     * service day is considered too: a window ending past midnight
     * (e.g. 22:00–25:00) still contains 00:30. At a shared boundary
     * the earlier window wins (first match in feed order).
     */
    fun headwayMinutes(
        frequencies: List<Frequency>,
        now: Instant,
        zone: TimeZone,
    ): Int {
        val headwayRows = frequencies.filter { !it.isScheduleBased }
        if (headwayRows.isEmpty()) return 0
        val local = now.toLocalDateTime(zone)
        val nowSeconds = local.hour * 3600 + local.minute * 60 + local.second
        // Yesterday's service day can spill past midnight: the same
        // wall-clock instant is also `nowSeconds + 86400` into that day.
        val candidates = listOf(nowSeconds, nowSeconds + 24 * 3600)
        val active = headwayRows.firstOrNull { row ->
            candidates.any { seconds ->
                seconds in row.startTime.secondsSinceServiceDayStart..row.endTime.secondsSinceServiceDayStart
            }
        }
        return (active ?: headwayRows.first()).headwaySeconds / 60
    }

    /**
     * The boardable time for one stop-time row.
     *
     * With [isInterpolated] false (the direct-call path): the published
     * departure wins exactly; a row with an arrival but no departure
     * boards at the arrival time, marked [BoardTime.isApproximate] so the
     * board never presents a borrowed time as published.
     *
     * With [isInterpolated] true: the row already passed through the
     * shared Plan E Stage B engine
     * ([com.intellitrip.domain.interpolateStopTimes]), so whichever time
     * it now carries — departure preferred — is an interpolated estimate
     * and is always marked approximate. The planner runs the same engine
     * over the same rows, so board and planner times agree while both
     * stay honest about provenance.
     *
     * A row with neither time cannot be boarded and resolves to null: the
     * caller drops it with a logged reason instead of silently.
     */
    data class BoardTime(val time: GtfsServiceTime, val isApproximate: Boolean)

    fun boardTime(
        stopTime: com.intellitrip.domain.StopTime,
        isInterpolated: Boolean = false,
    ): BoardTime? {
        if (isInterpolated) {
            val time = stopTime.departureTime ?: stopTime.arrivalTime ?: return null
            return BoardTime(time, isApproximate = true)
        }
        stopTime.departureTime?.let { return BoardTime(it, isApproximate = false) }
        val arrival = stopTime.arrivalTime ?: return null
        return BoardTime(arrival, isApproximate = true)
    }

    /**
     * The rows a rider can actually board at [stopKey].
     *
     * The stop-time index is keyed by trip, so asking it for the trips that
     * serve a stop returns every stop on each of those trips. A board must use
     * only the row at the stop it is labeling, or a downstream departure is
     * shown as if it left from the stop near the rider.
     */
    fun boardableRowsAt(
        rows: List<com.intellitrip.domain.StopTime>,
        stopKey: StopKey,
    ): List<com.intellitrip.domain.StopTime> = rows.filter { row ->
        row.stopKey == stopKey &&
            // GTFS pickup_type 1 means no boarding at this stop.
            row.pickupType != 1
    }

    /**
     * Resolves a GTFS service time to an absolute instant near [now].
     *
     * GTFS times are offsets from the start of the service day and may exceed 24h. A
     * service day can also begin on the previous calendar date, so the candidate is
     * chosen from today and the surrounding days rather than by truncating to a
     * LocalTime, which would silently move a 25:30 arrival to the wrong evening.
     */
    fun resolveServiceTime(
        serviceTime: GtfsServiceTime,
        now: Instant,
        zone: TimeZone = TimeZone.of("America/Chicago"),
    ): Instant {
        val today = now.toLocalDateTime(zone).date
        // Service days can start on the previous date, so yesterday's service day is a
        // real candidate. Only future occurrences are considered, and the earliest of
        // those wins.
        //
        // Choosing the *closest* candidate instead, without requiring it to be ahead,
        // resolved 25:30 at 07:00 to 01:30 the same morning: five and a half hours in
        // the past, and eight and a half hours away from the occurrence the rider can
        // actually board. Distance is the wrong tiebreak when one side is unusable.
        return (-1..1)
            .map { offset -> today.plus(offset, DateTimeUnit.DAY) }
            .map { date -> serviceTime.instantOn(date, zone) }
            .filter { it > now }
            .minByOrNull { (it - now).inWholeSeconds }
            ?: serviceTime.instantOn(today, zone)
    }

    /**
     * Whether [serviceKey] has service on [date]. Delegates to the shared
     * [com.intellitrip.domain.ServiceCalendar] so board and planner agree.
     */
    fun isServiceActive(
        calendars: List<com.intellitrip.domain.Calendar>,
        calendarDates: List<com.intellitrip.domain.CalendarDate>,
        serviceKey: com.intellitrip.domain.ServiceKey,
        date: LocalDate,
    ): Boolean = com.intellitrip.domain.ServiceCalendar(calendars, calendarDates)
        .isActive(serviceKey, date)

    /** Great-circle meters between two points. */
    fun metersBetween(a: GeoPoint, b: GeoPoint): Double = GeoMath.distanceMeters(a, b)
}