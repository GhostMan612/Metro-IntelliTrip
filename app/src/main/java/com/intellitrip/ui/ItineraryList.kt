package com.intellitrip.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intellitrip.domain.JourneyOption
import com.intellitrip.domain.Leg
import com.intellitrip.domain.RealtimeStatus
import com.intellitrip.domain.Route
import com.intellitrip.domain.RouteKey
import com.intellitrip.domain.Stop
import com.intellitrip.domain.StopKey
import com.intellitrip.domain.Trip
import com.intellitrip.domain.TripKey
import com.intellitrip.ui.theme.Radii
import com.intellitrip.ui.theme.Space
import com.intellitrip.ui.theme.status
import kotlin.time.Duration

/**
 * Ranked itinerary results — the comparison list (REA pass 2, Citymapper
 * F1 + Digitransit A1/A3 — IDEAS-ONLY, fresh implementation in Metro's
 * own Compose code).
 *
 * Presentation-shape choice: the compare list, not the time-scaled
 * gallery (Öffi). Metro's planner is a 3-axis Pareto engine, so the
 * output is a ranked set of alternatives to compare side by side — time,
 * transfers, and walk — and the gallery's proportional time axis would
 * overstate the precision of Metro's straight-line walk legs. The
 * gallery stays a follow-up if routed walk geometry ever lands (D5).
 *
 * Each card is one whole option: clock times + duration, a proportional
 * mode bar (each leg's width is its share of the trip, transit segments
 * in the agency route colour, walk muted), the route numbers, transfers,
 * and walk totals. Tapping a card selects it — the same journey the map
 * draws — and the selected card expands to the leg timeline
 * ([ItineraryDetailsContent]). Sorting is by arrival for depart-after
 * and by arrival descending for arrive-by (Digitransit A1); the engine
 * order is otherwise preserved. The host owns the empty state and passes
 * its message in; the list renders nothing on its own when there is
 * nothing to compare.
 */
@Composable
fun ItineraryList(
    journeys: List<JourneyOption>,
    selectedJourneyId: String?,
    arriveBy: Boolean,
    routesByKey: Map<RouteKey, Route>,
    stopsByKey: Map<StopKey, Stop>,
    tripsByKey: Map<TripKey, Trip>,
    emptyMessage: String?,
    onSelectJourney: (String) -> Unit,
    maxResults: Int = MAX_ITINERARY_RESULTS,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (journeys.isEmpty()) {
            if (emptyMessage != null) {
                EmptyPanel(
                    title = "No trips found",
                    body = emptyMessage,
                    actionLabel = null,
                    onAction = {},
                )
            }
            return
        }
        val ranked = sortJourneysForDisplay(journeys, arriveBy).take(maxResults)
        ranked.forEach { journey ->
            ItineraryCard(
                journey = journey,
                selected = journey.id == selectedJourneyId,
                routesByKey = routesByKey,
                stopsByKey = stopsByKey,
                tripsByKey = tripsByKey,
                onSelectJourney = onSelectJourney,
            )
        }
    }
}

/** Results shown before the list stops being scannable (was PlanSheet.MAX_RESULTS). */
const val MAX_ITINERARY_RESULTS = 5

/**
 * Sort for display (Digitransit A1): arrival ascending for depart-after,
 * arrival descending for arrive-by, so the option closest to the
 * requested time is first either way. Engine order is preserved within
 * equal arrivals.
 */
internal fun sortJourneysForDisplay(
    journeys: List<JourneyOption>,
    arriveBy: Boolean,
): List<JourneyOption> =
    if (arriveBy) journeys.sortedByDescending { it.arrival } else journeys.sortedBy { it.arrival }

/** Total walk distance and duration across a journey's walk legs. */
internal fun walkTotals(journey: JourneyOption): Pair<Double, Duration> {
    var meters = 0.0
    var duration = Duration.ZERO
    journey.legs.filterIsInstance<Leg.WalkLeg>().forEach {
        meters += it.meters
        duration += it.duration
    }
    return meters to duration
}

/**
 * Worst realtime status across a journey's transit legs, for the card
 * badge: a canceled leg outranks a delayed one, and anything less than a
 * delay is not badged on the card (the timeline still states it).
 */
internal fun worstRealtimeStatus(journey: JourneyOption): RealtimeStatus? {
    val statuses = journey.legs.filterIsInstance<Leg.Transit>().map { it.realtimeStatus }
    return when {
        RealtimeStatus.CANCELED in statuses -> RealtimeStatus.CANCELED
        RealtimeStatus.DELAYED in statuses -> RealtimeStatus.DELAYED
        else -> null
    }
}

/** One-sentence screen-reader equivalent of a card (Digitransit A3). */
internal fun itineraryAccessibilityLabel(
    journey: JourneyOption,
    routesByKey: Map<RouteKey, Route>,
): String {
    val routes = journey.legs.filterIsInstance<Leg.Transit>()
        .map { "Route ${routesByKey[it.routeKey]?.shortName ?: it.routeKey.routeId}" }
    val (walkMeters, walkDuration) = walkTotals(journey)
    return buildString {
        append("${journey.duration.inWholeMinutes} minutes, ")
        append("${formatterTime(journey.departure)} to ${formatterTime(journey.arrival)}")
        if (routes.isNotEmpty()) append(", ${routes.joinToString(" then ")}")
        append(
            if (journey.transferCount == 0) ", direct"
            else ", ${journey.transferCount} transfer${if (journey.transferCount > 1) "s" else ""}",
        )
        if (walkMeters > 0) {
            append(", walk ${walkMeters.toInt()} metres, ${walkDuration.inWholeMinutes} minutes")
        }
    }
}

@Composable
private fun ItineraryCard(
    journey: JourneyOption,
    selected: Boolean,
    routesByKey: Map<RouteKey, Route>,
    stopsByKey: Map<StopKey, Stop>,
    tripsByKey: Map<TripKey, Trip>,
    onSelectJourney: (String) -> Unit,
) {
    Surface(
        onClick = { onSelectJourney(journey.id) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.xs)
            .semantics(mergeDescendants = true) {
                contentDescription = itineraryAccessibilityLabel(journey, routesByKey)
            },
        shape = RoundedCornerShape(Radii.card),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
    ) {
        Column(modifier = Modifier.padding(Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = journeyHeadline(
                        journey.departure,
                        journey.arrival,
                        journey.duration.inWholeMinutes,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                when (worstRealtimeStatus(journey)) {
                    RealtimeStatus.CANCELED -> Text(
                        text = "Canceled",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.status.critical,
                    )
                    RealtimeStatus.DELAYED -> Text(
                        text = "Delayed",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.status.warning,
                    )
                    else -> Unit
                }
            }
            ModeBar(journey = journey, routesByKey = routesByKey)
            Text(
                text = summaryLine(journey, routesByKey),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Space.sm),
            )
            if (selected) {
                ItineraryDetailsContent(
                    journey = journey,
                    stopsByKey = stopsByKey,
                    routesByKey = routesByKey,
                    tripsByKey = tripsByKey,
                    modifier = Modifier.padding(top = Space.sm),
                )
                Text(
                    text = "Shown on map",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(top = Space.sm),
                )
            }
        }
    }
}

/**
 * Proportional mode bar (Digitransit A3): every leg occupies width
 * proportional to its share of the trip, transit segments in the agency
 * route colour, walk muted. Colour is never the only identifier — the
 * route numbers sit in the summary line below.
 */
@Composable
private fun ModeBar(journey: JourneyOption, routesByKey: Map<RouteKey, Route>) {
    val totalMs = journey.duration.inWholeMilliseconds.coerceAtLeast(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.sm)
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp)),
    ) {
        // A for loop, not forEach: Modifier.weight is a RowScope member
        // and the forEach lambda would lose the scope receiver.
        for (leg in journey.legs) {
            val share = (leg.duration.inWholeMilliseconds.toDouble() / totalMs)
                .coerceAtLeast(0.02)
            val color = when (leg) {
                is Leg.Transit -> parseAgencyRouteColor(routesByKey[leg.routeKey]?.color)
                    ?: MaterialTheme.colorScheme.primary
                is Leg.WalkLeg -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                is Leg.Other -> MaterialTheme.status.scheduled
            }
            Box(
                modifier = Modifier
                    .weight(share.toFloat())
                    .fillMaxHeight()
                    .background(color),
            )
        }
    }
}

private fun summaryLine(journey: JourneyOption, routesByKey: Map<RouteKey, Route>): String {
    val parts = mutableListOf<String>()
    val routes = journey.legs.filterIsInstance<Leg.Transit>()
        .map { "Route ${routesByKey[it.routeKey]?.shortName ?: it.routeKey.routeId}" }
        .distinct()
    if (routes.isNotEmpty()) parts += routes.joinToString(" · ")
    parts += if (journey.transferCount == 0) {
        "Direct"
    } else {
        "${journey.transferCount} transfer${if (journey.transferCount > 1) "s" else ""}"
    }
    val (walkMeters, walkDuration) = walkTotals(journey)
    if (walkMeters > 0) {
        parts += "Walk ${walkMeters.toInt()} m (${walkDuration.inWholeMinutes} min)"
    }
    return parts.joinToString(" · ")
}
