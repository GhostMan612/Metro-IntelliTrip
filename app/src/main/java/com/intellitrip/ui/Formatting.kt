package com.intellitrip.ui

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import com.intellitrip.domain.Leg

/** Shared time formatting so every surface renders times identically. */
fun formatterTime(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    return "$hour:$minute"
}

fun journeyHeadline(departure: Instant, arrival: Instant, minutes: Long): String =
    "${formatterTime(departure)} → ${formatterTime(arrival)} · ${minutes} min"

/**
 * Plan E: the board's visible time for one departure.
 *
 * Board rows show the relative wait, never a clock time, so the "~" marker
 * prefixes the wait: "~12 min" when the time is approximate, "12 min" when
 * it is published. An approximate time is an interpolated estimate from the
 * shared Stage B engine, or a time borrowed from the row's arrival time
 * because the feed published no departure. TalkBack already says
 * ", approximate time" via [Departure.accessibilityLabel]; this is the
 * visual half of the same flag. The 30s ticker in NearbyDeparturesSheet
 * rebuilds rows with `copy(minutesUntil = …)`, which preserves
 * [Departure.isApproximate], so the marker survives reticking.
 */
fun boardWaitText(departure: Departure): String =
    if (departure.isApproximate) "~${departure.wait}" else departure.wait

fun legSummary(leg: Leg): String = when (leg) {
    // Audit M14 / Plan N: a straight-line walk is labelled as one — the
    // metres are crow-flies, not a routed street walk.
    is Leg.WalkLeg -> "Walk ${leg.meters.toInt()} m" + if (leg.isStraightLine) " (straight-line)" else ""
    is Leg.Transit -> buildString {
        append("Route ${leg.routeKey.routeId}")
        leg.delaySeconds?.let { append(" (+${it}s)") }
        append(" ${formatterTime(leg.departure)}–${formatterTime(leg.arrival)}")
    }
    is Leg.Other -> "${leg.label} ${formatterTime(leg.departure)}"
}
