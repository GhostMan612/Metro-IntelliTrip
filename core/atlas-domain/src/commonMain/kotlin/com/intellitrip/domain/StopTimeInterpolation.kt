// As Above, So Below. As Within, So Without.
// The Future Dictates the Past and the Past is Always Present.
package com.intellitrip.domain

import kotlin.math.roundToLong

/**
 * Result of [interpolateStopTimes]: the sequence-ordered rows with times
 * filled where the interpolation contract allows, plus the set of
 * `stopSequence` values whose times were interpolated rather than
 * published. Callers that present times to a rider must treat every
 * sequence in [interpolatedSequences] as approximate.
 */
data class InterpolatedStopTimes(
    val stopTimes: List<StopTime>,
    /** Stop sequences whose arrival and/or departure was interpolated. */
    val interpolatedSequences: Set<Int>,
)

/**
 * Fills missing stop times for one trip by interpolation between published
 * anchors (audit M5 / Plan E Stage B). Pure and deterministic: the same
 * input always yields the same output, so the planner and the departure
 * board — both fed from this function — can never disagree.
 *
 * Contract:
 * - Rows are processed in ascending `stopSequence` order; the returned
 *   list is in that order.
 * - All arithmetic is integer seconds since service-day start, holding
 *   GTFS times above 24:00:00 exactly, so overnight spans such as
 *   23:50:00 → 24:10:00 interpolate without wrapping.
 * - A preceding anchor reads `departureTime ?: arrivalTime`; a following
 *   anchor reads `arrivalTime ?: departureTime`.
 * - Interior gaps (rows with neither time, bounded by anchors on both
 *   sides) are filled by the first applicable tier:
 *   1. `shape_dist_traveled`, when every row in the span has a value, the
 *      values are monotonically non-decreasing, and the span distance is
 *      positive;
 *   2. cumulative stop-to-stop Haversine distance via [coordinates], when
 *      every row in the span resolves to a point and the total is positive;
 *   3. uniform stop-index spacing.
 *   Results are clamped to the anchor span and kept non-decreasing.
 * - A row publishing exactly one of arrival/departure gets the other filled
 *   from its own published time.
 * - Fail-closed cases stay null: leading and trailing gaps (no anchor on
 *   one side — no extrapolation), and gaps whose anchors go backwards in
 *   time. A zero-span gap (`t_next == t_prev`) assigns the anchor time.
 *
 * [coordinates] returns the stop location for Tier 2, or null when the
 * stop has no known location. The default never resolves, which selects
 * Tier 3 whenever Tier 1 is unavailable.
 */
fun interpolateStopTimes(
    times: List<StopTime>,
    coordinates: (StopKey) -> GeoPoint? = { null },
): InterpolatedStopTimes {
    val sorted = times.sortedBy { it.stopSequence }
    if (sorted.isEmpty()) return InterpolatedStopTimes(sorted, emptySet())

    val result = sorted.toMutableList()
    val interpolated = mutableSetOf<Int>()

    fun prevAnchorSeconds(row: StopTime): Int? =
        (row.departureTime ?: row.arrivalTime)?.secondsSinceServiceDayStart

    fun nextAnchorSeconds(row: StopTime): Int? =
        (row.arrivalTime ?: row.departureTime)?.secondsSinceServiceDayStart

    // Partial rows publish one time; the counterpart is that same time.
    // Marked interpolated: the filled field was not published.
    for (i in result.indices) {
        val row = result[i]
        when {
            row.arrivalTime != null && row.departureTime == null -> {
                result[i] = row.copy(departureTime = row.arrivalTime)
                interpolated += row.stopSequence
            }
            row.departureTime != null && row.arrivalTime == null -> {
                result[i] = row.copy(arrivalTime = row.departureTime)
                interpolated += row.stopSequence
            }
        }
    }

    val anchorIndices = sorted.indices.filter { prevAnchorSeconds(sorted[it]) != null }
    for (pairIndex in 0 until anchorIndices.lastIndex) {
        val prev = anchorIndices[pairIndex]
        val next = anchorIndices[pairIndex + 1]
        if (next - prev < 2) continue

        val tPrev = prevAnchorSeconds(sorted[prev]) ?: continue
        val tNext = nextAnchorSeconds(sorted[next]) ?: continue
        // Fail closed: a backwards span stays null rather than inventing
        // times that run against the published anchors.
        if (tNext < tPrev) continue

        if (tNext == tPrev) {
            val t = GtfsServiceTime(tPrev)
            for (k in prev + 1 until next) {
                result[k] = result[k].copy(arrivalTime = t, departureTime = t)
                interpolated += result[k].stopSequence
            }
            continue
        }

        val fractions = gapFractions(sorted, prev, next, coordinates)
        var lastAssigned = tPrev.toLong()
        for (k in prev + 1 until next) {
            val fraction = fractions[k - prev]
            val raw = tPrev + ((tNext - tPrev) * fraction).roundToLong()
            val assigned = raw
                .coerceIn(tPrev.toLong(), tNext.toLong())
                .coerceAtLeast(lastAssigned)
                .coerceAtMost(tNext.toLong())
            val t = GtfsServiceTime(assigned.toInt())
            result[k] = result[k].copy(arrivalTime = t, departureTime = t)
            interpolated += result[k].stopSequence
            lastAssigned = assigned
        }
    }

    return InterpolatedStopTimes(result, interpolated)
}

/**
 * Distance fractions for indices `prev..next` (both endpoints included),
 * selected by the tier rules in [interpolateStopTimes].
 */
private fun gapFractions(
    rows: List<StopTime>,
    prev: Int,
    next: Int,
    coordinates: (StopKey) -> GeoPoint?,
): DoubleArray {
    val span = next - prev

    // Tier 1: shape_dist_traveled.
    val distances = (prev..next).map { rows[it].shapeDistTraveled }
    if (distances.all { it != null }) {
        val dPrev = distances.first()!!
        val dNext = distances.last()!!
        val monotonic = distances.zipWithNext().all { (a, b) -> b!! >= a!! }
        if (monotonic && dNext > dPrev) {
            return DoubleArray(span + 1) { i -> (distances[i]!! - dPrev) / (dNext - dPrev) }
        }
    }

    // Tier 2: cumulative Haversine distance between consecutive stops.
    val points = (prev..next).map { coordinates(rows[it].stopKey) }
    if (points.all { it != null }) {
        val cumulative = DoubleArray(span + 1)
        for (i in 1..span) {
            cumulative[i] = cumulative[i - 1] + GeoMath.distanceMeters(points[i - 1]!!, points[i]!!)
        }
        val total = cumulative[span]
        if (total > 0.0) {
            return DoubleArray(span + 1) { cumulative[it] / total }
        }
    }

    // Tier 3: uniform stop-index spacing.
    return DoubleArray(span + 1) { it.toDouble() / span }
}
