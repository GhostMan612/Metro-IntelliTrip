package com.intellitrip.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.TransferConfidence
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.ui.theme.Radii
import com.intellitrip.ui.theme.Space
import com.intellitrip.ui.theme.status
import kotlinx.datetime.Instant
import kotlin.time.Duration

/**
 * Leg timeline for one journey (REA pass 2, Digitransit B2/B3/B5/B6/D1 —
 * IDEAS-ONLY, fresh implementation in Metro's own Compose code).
 *
 * One row per leg with three columns: clock time, a mode-coloured vertical
 * rail, and instructions. A transit row names the route (pill in the
 * agency route colour), the headsign, the boarding stop with its platform
 * when the feed publishes one, and the departure time marked live or
 * scheduled — the one-line `describeLeg` this replaces could say none of
 * that. Long waits between legs get their own row, and a transfer keeps
 * Metro's own confidence dot. What is deliberately absent: intermediate
 * stops (the planner does not expose them — see the PR body), occupancy
 * (no source in the static feed or GTFS-RT model), fares and CO2
 * (separate follow-ups, D6).
 *
 * Stop names, headsigns, and route colours come from the static-feed
 * lookups the caller passes in; a lookup miss falls back to the stop or
 * route id, never to an invented name.
 */
@Composable
fun ItineraryDetailsContent(
    journey: JourneyOption,
    stopsByKey: Map<StopKey, Stop>,
    routesByKey: Map<RouteKey, Route>,
    tripsByKey: Map<TripKey, Trip>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        journey.legs.forEachIndexed { index, leg ->
            LegRow(
                leg = leg,
                stopsByKey = stopsByKey,
                routesByKey = routesByKey,
                tripsByKey = tripsByKey,
                isLast = index == journey.legs.lastIndex,
            )
            // Gap row between legs: a transfer keeps Metro's confidence
            // dot; a long gap with no transfer record (e.g. after a walk
            // leg) is a "Wait N min" row instead of invisible slack.
            if (index < journey.legs.lastIndex) {
                val next = journey.legs[index + 1]
                val transfer = journey.transfers.firstOrNull { it.arrivingLeg == leg }
                if (transfer != null) {
                    GapRow {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(confidenceColor(transfer.confidence), CircleShape),
                            )
                            Text(
                                text = "Transfer ${transfer.scheduledBuffer.inWholeMinutes} min · " +
                                    transfer.confidence.name.lowercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                } else {
                    val gapMinutes = gapBetween(leg, next).inWholeMinutes
                    if (gapMinutes >= WAIT_ROW_THRESHOLD_MINUTES) {
                        GapRow {
                            Text(
                                text = "Wait $gapMinutes min",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A wait worth its own row (Digitransit B5): shorter slack stays invisible. */
internal const val WAIT_ROW_THRESHOLD_MINUTES = 5L

internal fun legStart(leg: Leg): Instant = when (leg) {
    is Leg.WalkLeg -> leg.start
    is Leg.Transit -> leg.departure
    is Leg.Other -> leg.departure
}

internal fun legEnd(leg: Leg): Instant = when (leg) {
    is Leg.WalkLeg -> leg.end
    is Leg.Transit -> leg.arrival
    is Leg.Other -> leg.end
}

/** Clock time between the end of one leg and the start of the next. */
internal fun gapBetween(previous: Leg, next: Leg): Duration =
    legStart(next) - legEnd(previous)

@Composable
private fun LegRow(
    leg: Leg,
    stopsByKey: Map<StopKey, Stop>,
    routesByKey: Map<RouteKey, Route>,
    tripsByKey: Map<TripKey, Trip>,
    isLast: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = Space.sm)) {
        // Time column: departure above arrival for transit; a single
        // start time for walk/other legs.
        Column(modifier = Modifier.width(48.dp)) {
            Text(
                text = formatterTime(legStart(leg)),
                style = MaterialTheme.typography.labelMedium,
            )
            if (leg is Leg.Transit) {
                Text(
                    text = formatterTime(leg.arrival),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Rail(color = legRailColor(leg, routesByKey), isLast = isLast)
        Column(modifier = Modifier.weight(1f).padding(start = Space.sm)) {
            when (leg) {
                is Leg.WalkLeg -> WalkInstructions(leg)
                is Leg.Transit -> TransitInstructions(leg, stopsByKey, routesByKey, tripsByKey)
                is Leg.Other -> Text(
                    text = leg.label,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The vertical line with a node circle; the line runs through every row but the last. */
@Composable
private fun Rail(color: Color, isLast: Boolean) {
    Box(modifier = Modifier.width(16.dp).fillMaxHeight()) {
        if (!isLast) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .align(Alignment.TopCenter)
                    .background(color.copy(alpha = 0.6f)),
            )
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .align(Alignment.TopCenter)
                .offset(y = 4.dp)
                .background(color, CircleShape),
        )
    }
}

/** A row between legs (wait / transfer): rail line only, no node. */
@Composable
private fun GapRow(content: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.width(48.dp))
        Box(modifier = Modifier.width(16.dp).height(20.dp)) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .align(Alignment.TopCenter)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)),
            )
        }
        Box(modifier = Modifier.weight(1f).padding(start = Space.sm)) { content() }
    }
}

/** Rail colour for a leg: agency route colour for transit, muted otherwise. */
@Composable
private fun legRailColor(leg: Leg, routesByKey: Map<RouteKey, Route>): Color =
    when (leg) {
        is Leg.Transit -> parseAgencyRouteColor(routesByKey[leg.routeKey]?.color)
            ?: MaterialTheme.colorScheme.primary
        is Leg.WalkLeg -> MaterialTheme.colorScheme.onSurfaceVariant
        is Leg.Other -> MaterialTheme.status.scheduled
    }

@Composable
private fun WalkInstructions(leg: Leg.WalkLeg) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.DirectionsWalk,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            // Audit M14 / Plan N: a straight-line walk is labelled as one.
            text = "Walk ${leg.duration.inWholeMinutes} min (${leg.meters.toInt()} m)" +
                if (leg.isStraightLine) " (straight-line)" else "",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = Space.sm),
        )
    }
}

@Composable
private fun TransitInstructions(
    leg: Leg.Transit,
    stopsByKey: Map<StopKey, Stop>,
    routesByKey: Map<RouteKey, Route>,
    tripsByKey: Map<TripKey, Trip>,
) {
    val route = routesByKey[leg.routeKey]
    val trip = tripsByKey[leg.tripKey]
    val fromStop = stopsByKey[leg.fromStopKey]
    val toStop = stopsByKey[leg.toStopKey]
    val routeColor = parseAgencyRouteColor(route?.color) ?: MaterialTheme.colorScheme.primary
    val (statusText, statusColor) = realtimeStatusText(leg)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.DirectionsBus,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Surface(
            shape = RoundedCornerShape(Radii.chip),
            color = routeColor,
            contentColor = Color.White,
            modifier = Modifier.padding(start = Space.sm),
        ) {
            Text(
                text = "Route ${route?.shortName ?: leg.routeKey.routeId}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = Space.sm, vertical = 2.dp),
                maxLines = 1,
            )
        }
        Text(
            // Headsign when the feed publishes one; otherwise the
            // alighting stop, so the direction is never a blank.
            text = trip?.headsign?.takeIf { it.isNotBlank() }
                ?: toStop?.name?.let { "to $it" }
                ?: "to ${leg.toStopKey.stopId}",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = Space.sm),
        )
    }
    Text(
        text = buildString {
            append("Board ${fromStop?.name ?: leg.fromStopKey.stopId}")
            fromStop?.platformCode?.takeIf { it.isNotBlank() }?.let { append(" · Platform $it") }
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = Space.xs),
    )
    Text(
        text = "${formatterTime(leg.departure)} · $statusText",
        style = MaterialTheme.typography.bodyMedium,
        color = statusColor,
        modifier = Modifier.padding(top = Space.xs),
    )
    // A canceled leg is stated rather than hidden: someone already on
    // their way to this platform needs to know now, not by discovering
    // the service never runs.
    if (leg.realtimeStatus == RealtimeStatus.CANCELED) {
        Text(
            text = "Canceled — this trip does not run",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.status.critical,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
    Text(
        text = "Alight ${toStop?.name ?: leg.toStopKey.stopId}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Space.xs),
    )
}

/**
 * Realtime wording for a transit leg (Digitransit D1: live vs scheduled is
 * a word, not just a colour). Returns the text and the colour it renders in.
 */
@Composable
private fun realtimeStatusText(leg: Leg.Transit): Pair<String, Color> {
    val colors = MaterialTheme.status
    return when (leg.realtimeStatus) {
        RealtimeStatus.ON_TIME -> "Live · on time" to colors.live
        RealtimeStatus.DELAYED -> "Live · delayed ${leg.delaySecondsOrZero()}s" to colors.warning
        RealtimeStatus.EARLY -> "Live · running early" to colors.warning
        RealtimeStatus.CANCELED -> "Canceled" to colors.critical
        RealtimeStatus.NO_DATA -> "Scheduled · no live data" to colors.scheduled
        RealtimeStatus.SCHEDULED -> "Scheduled" to colors.scheduled
    }
}

/**
 * Agency `route_color` hex ("RRGGBB", with or without "#") to a [Color],
 * or null when the feed publishes none or a malformed value. Colour is
 * never the only identifier — every use pairs it with the route number
 * in text. (ExploreScreen carries its own private `parseRouteColor` for its chip;
 * this one is named differently so the two do not collide, and is shared
 * by the itinerary list and timeline.)
 */
internal fun parseAgencyRouteColor(hex: String?): Color? {
    val cleaned = hex?.trim()?.removePrefix("#") ?: return null
    if (cleaned.length != 6) return null
    val value = cleaned.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or value)
}

/**
 * Transfer-confidence dot colour, as in the Plan sheet's timeline before
 * this file (green/amber/red/grey). Moved here with the timeline.
 */
internal fun confidenceColor(c: TransferConfidence): Color =
    when (c) {
        TransferConfidence.HIGH -> Color(0xFF087F65)
        TransferConfidence.MEDIUM -> Color(0xFFA96B00)
        TransferConfidence.LOW -> Color(0xFFB3261E)
        else -> Color(0xFF526478)
    }
